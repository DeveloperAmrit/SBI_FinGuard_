-- ============================================================================
-- SBI FinGuard — Bank service schema (Supabase / Postgres)
-- ----------------------------------------------------------------------------
-- Apply in the Supabase SQL editor (or `psql`) once per project.
-- Business rules (insufficient funds, frozen account, service locks) are
-- enforced INSIDE the money-movement functions so debits/transfers are atomic.
-- ============================================================================

create extension if not exists "pgcrypto";

-- ── Enums ───────────────────────────────────────────────────────────────────
do $$ begin
  create type account_status as enum ('ACTIVE', 'FROZEN', 'CLOSED');
exception when duplicate_object then null; end $$;

do $$ begin
  create type txn_type as enum ('CREDIT', 'DEBIT');
exception when duplicate_object then null; end $$;

-- Channels a debit can flow through. DAL can lock any subset of these.
-- 'ALL' in locked_services blocks every debit channel.
do $$ begin
  create type txn_channel as enum ('UPI', 'NETBANKING', 'CARD', 'IMPS', 'ATM', 'INTERNAL');
exception when duplicate_object then null; end $$;

do $$ begin
  create type dal_source as enum ('ASE', 'POE', 'CHATBOT', 'ADMIN', 'USER');
exception when duplicate_object then null; end $$;

-- ── users ───────────────────────────────────────────────────────────────────
create table if not exists users (
  id            uuid primary key default gen_random_uuid(),
  full_name     text        not null,
  mobile_number text        not null unique,       -- associated number, OTP target
  email         text,
  created_at    timestamptz not null default now()
);

-- ── accounts ────────────────────────────────────────────────────────────────
create table if not exists accounts (
  id              uuid primary key default gen_random_uuid(),
  account_number  text           not null unique,      -- app logs in with this
  user_id         uuid           not null references users(id) on delete cascade,
  ifsc            text           not null default 'SBIN0000001',
  account_type    text           not null default 'SAVINGS',
  balance         numeric(14,2)  not null default 0 check (balance >= 0),
  status          account_status not null default 'ACTIVE',
  -- Services frozen by the DAL. Subset of txn_channel labels, or 'ALL'.
  locked_services text[]         not null default '{}',
  created_at      timestamptz    not null default now(),
  updated_at      timestamptz    not null default now()
);
create index if not exists idx_accounts_user on accounts(user_id);

-- DAL lock presentation + auto-expiry (added for the stealth "network-down" mode).
-- lock_mode: 'NONE' | 'HARD' (visible Protection Mode) | 'STEALTH' (fake outage).
-- lock_expires_at: when the lock auto-clears (e.g. 24h for the digital-arrest
-- stealth lock). NULL = until explicitly released. Idempotent so re-running is safe.
alter table accounts add column if not exists lock_mode text not null default 'NONE';
alter table accounts add column if not exists lock_expires_at timestamptz;

-- ── transactions ────────────────────────────────────────────────────────────
create table if not exists transactions (
  id             uuid primary key default gen_random_uuid(),
  account_id     uuid          not null references accounts(id) on delete cascade,
  type           txn_type      not null,
  channel        txn_channel   not null default 'INTERNAL',
  amount         numeric(14,2) not null check (amount > 0),
  balance_after  numeric(14,2) not null,
  description    text,
  counterparty   text,                                 -- other account / merchant
  created_at     timestamptz   not null default now()
);
create index if not exists idx_txn_account on transactions(account_id, created_at desc);

-- ── otp_codes ───────────────────────────────────────────────────────────────
-- Stores a HASH of the OTP only. Cleared on verify / expiry.
create table if not exists otp_codes (
  id             uuid primary key default gen_random_uuid(),
  account_number text        not null,
  mobile_number  text        not null,
  code_hash      text        not null,
  purpose        text        not null default 'LOGIN',
  expires_at     timestamptz not null,
  consumed       boolean     not null default false,
  attempts       int         not null default 0,
  created_at     timestamptz not null default now()
);
create index if not exists idx_otp_account on otp_codes(account_number, created_at desc);

-- ── dal_events ──────────────────────────────────────────────────────────────
-- Audit log of every service freeze / release requested by the FinGuard DAL.
create table if not exists dal_events (
  id             uuid primary key default gen_random_uuid(),
  account_id     uuid        references accounts(id) on delete set null,
  account_number text        not null,
  action         text        not null,                 -- 'LOCK' | 'UNLOCK'
  source         dal_source  not null,                 -- who raised the signal
  services       text[]      not null default '{}',    -- services affected
  signal_type    text,                                  -- e.g. DIGITAL_ARREST
  reason         text,
  created_at     timestamptz not null default now()
);
create index if not exists idx_dal_account on dal_events(account_number, created_at desc);

-- ============================================================================
-- Money movement — atomic, rule-enforcing functions
-- ============================================================================

-- Credit: always allowed (money coming in is never blocked by a lock).
create or replace function bank_credit(
  p_account      text,
  p_amount       numeric,
  p_channel      txn_channel default 'INTERNAL',
  p_description  text default null,
  p_counterparty text default null
) returns transactions
language plpgsql
as $$
declare
  v_acc accounts;
  v_txn transactions;
begin
  if p_amount is null or p_amount <= 0 then
    raise exception 'INVALID_AMOUNT';
  end if;

  select * into v_acc from accounts where account_number = p_account for update;
  if not found then raise exception 'ACCOUNT_NOT_FOUND'; end if;
  if v_acc.status = 'CLOSED' then raise exception 'ACCOUNT_CLOSED'; end if;

  update accounts
     set balance = balance + p_amount, updated_at = now()
   where id = v_acc.id
   returning balance into v_acc.balance;

  insert into transactions(account_id, type, channel, amount, balance_after, description, counterparty)
  values (v_acc.id, 'CREDIT', p_channel, p_amount, v_acc.balance, p_description, p_counterparty)
  returning * into v_txn;

  return v_txn;
end;
$$;

-- Debit: blocked if account frozen, the channel is locked, or funds insufficient.
create or replace function bank_debit(
  p_account      text,
  p_amount       numeric,
  p_channel      txn_channel default 'INTERNAL',
  p_description  text default null,
  p_counterparty text default null
) returns transactions
language plpgsql
as $$
declare
  v_acc accounts;
  v_txn transactions;
begin
  if p_amount is null or p_amount <= 0 then
    raise exception 'INVALID_AMOUNT';
  end if;

  select * into v_acc from accounts where account_number = p_account for update;
  if not found then raise exception 'ACCOUNT_NOT_FOUND'; end if;
  if v_acc.status = 'CLOSED' then raise exception 'ACCOUNT_CLOSED'; end if;

  -- Lazily clear an expired DAL lock (e.g. the 24h stealth lock) before enforcing.
  if v_acc.lock_expires_at is not null and v_acc.lock_expires_at < now() then
    update accounts
       set status = 'ACTIVE', locked_services = '{}',
           lock_mode = 'NONE', lock_expires_at = null, updated_at = now()
     where id = v_acc.id;
    v_acc.status := 'ACTIVE';
    v_acc.locked_services := '{}';
    v_acc.lock_mode := 'NONE';
  end if;

  -- DAL lock enforcement. In STEALTH mode we raise NETWORK_DOWN so the caller can
  -- fake a network/server outage (digital-arrest protection) instead of a visible
  -- "FinGuard blocked this" message.
  if v_acc.status = 'FROZEN'
     or 'ALL' = any(v_acc.locked_services)
     or p_channel::text = any(v_acc.locked_services) then
    if v_acc.lock_mode = 'STEALTH' then
      raise exception 'NETWORK_DOWN';
    else
      raise exception 'SERVICE_LOCKED';
    end if;
  end if;

  if v_acc.balance < p_amount then
    raise exception 'INSUFFICIENT_FUNDS';
  end if;

  update accounts
     set balance = balance - p_amount, updated_at = now()
   where id = v_acc.id
   returning balance into v_acc.balance;

  insert into transactions(account_id, type, channel, amount, balance_after, description, counterparty)
  values (v_acc.id, 'DEBIT', p_channel, p_amount, v_acc.balance, p_description, p_counterparty)
  returning * into v_txn;

  return v_txn;
end;
$$;

-- Transfer: atomic debit(sender) + credit(receiver) in one transaction.
create or replace function bank_transfer(
  p_from        text,
  p_to          text,
  p_amount      numeric,
  p_channel     txn_channel default 'IMPS',
  p_description text default null
) returns transactions
language plpgsql
as $$
declare
  v_debit transactions;
begin
  if p_from = p_to then raise exception 'SAME_ACCOUNT'; end if;
  -- Debit first (enforces locks + funds), then credit the counterparty.
  v_debit := bank_debit(p_from, p_amount, p_channel,
                        coalesce(p_description, 'Transfer to ' || p_to), p_to);
  perform bank_credit(p_to, p_amount, p_channel,
                      coalesce(p_description, 'Transfer from ' || p_from), p_from);
  return v_debit;
end;
$$;
