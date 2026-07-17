// Data-access helpers. All Supabase access is funnelled through here so the
// route handlers stay thin and the storage layer is swappable.

import { getSupabase } from "./supabase";
import type {
  Account,
  DalEvent,
  LockableService,
  LockMode,
  Transaction,
  TxnChannel,
  TxnType,
  User,
} from "./types";

// Whether a lock is currently in effect, honouring auto-expiry (24h stealth lock).
export function isLockActive(a: Account): boolean {
  if (a.lock_expires_at && new Date(a.lock_expires_at).getTime() < Date.now()) {
    return false; // expired — treated as unlocked (DB clears lazily on next debit)
  }
  return a.status === "FROZEN" || a.locked_services.length > 0;
}

export class DbError extends Error {
  constructor(public code: string, message?: string) {
    super(message ?? code);
    this.name = "DbError";
  }
}

// ── Users & accounts ────────────────────────────────────────────────────────

export async function createUserWithAccount(input: {
  fullName: string;
  mobileNumber: string;
  email?: string | null;
  accountNumber: string;
  accountType?: string;
}): Promise<{ user: User; account: Account }> {
  const sb = getSupabase();

  const { data: user, error: uErr } = await sb
    .from("users")
    .insert({
      full_name: input.fullName,
      mobile_number: input.mobileNumber,
      email: input.email ?? null,
    })
    .select()
    .single();
  if (uErr) throw new DbError("USER_CREATE_FAILED", uErr.message);

  const { data: account, error: aErr } = await sb
    .from("accounts")
    .insert({
      account_number: input.accountNumber,
      user_id: (user as User).id,
      account_type: input.accountType ?? "SAVINGS",
    })
    .select()
    .single();
  if (aErr) throw new DbError("ACCOUNT_CREATE_FAILED", aErr.message);

  return { user: user as User, account: account as Account };
}

export async function getAccountByNumber(
  accountNumber: string
): Promise<Account | null> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("accounts")
    .select("*")
    .eq("account_number", accountNumber)
    .maybeSingle();
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as Account) ?? null;
}

export async function getUserById(id: string): Promise<User | null> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("users")
    .select("*")
    .eq("id", id)
    .maybeSingle();
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as User) ?? null;
}

export async function listAccounts(): Promise<Account[]> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("accounts")
    .select("*")
    .order("created_at", { ascending: false });
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as Account[]) ?? [];
}

// ── Money movement (self-contained, service-role) ───────────────────────────
// Balance updates + ledger inserts run directly through the service-role client
// (which bypasses RLS) instead of the SQL bank_credit/bank_debit/bank_transfer
// RPCs, so money movement works even when those DB functions aren't deployed.
// Business rules (locks, funds, the stealth "network-down" outage) are ported
// faithfully from db/schema.sql. Single-user demo: strict SQL-level atomicity is
// not required, but each op still reads → updates balance → writes one ledger row.

const nowIso = (): string => new Date().toISOString();
const round2 = (n: number): number => Math.round(n * 100) / 100;

// Insert one ledger row and return it.
async function insertTxn(
  accountId: string,
  type: TxnType,
  channel: TxnChannel,
  amount: number,
  balanceAfter: number,
  description?: string | null,
  counterparty?: string | null
): Promise<Transaction> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("transactions")
    .insert({
      account_id: accountId,
      type,
      channel,
      amount,
      balance_after: balanceAfter,
      description: description ?? null,
      counterparty: counterparty ?? null,
    })
    .select()
    .single();
  if (error) throw new DbError("DB_ERROR", error.message);
  return data as Transaction;
}

// Credit: always allowed (incoming money is never blocked by a lock).
export async function credit(input: {
  accountNumber: string;
  amount: number;
  channel?: TxnChannel;
  description?: string;
  counterparty?: string;
}): Promise<Transaction> {
  const sb = getSupabase();
  if (!input.amount || input.amount <= 0) {
    throw new DbError("INVALID_AMOUNT", "amount must be a positive number");
  }

  const acc = await getAccountByNumber(input.accountNumber);
  if (!acc) throw new DbError("ACCOUNT_NOT_FOUND", "Account not found");
  if (acc.status === "CLOSED") throw new DbError("ACCOUNT_CLOSED", "Account is closed");

  const newBalance = round2(Number(acc.balance) + input.amount);
  const { error: uErr } = await sb
    .from("accounts")
    .update({ balance: newBalance, updated_at: nowIso() })
    .eq("id", acc.id);
  if (uErr) throw new DbError("DB_ERROR", uErr.message);

  return insertTxn(
    acc.id,
    "CREDIT",
    input.channel ?? "INTERNAL",
    input.amount,
    newBalance,
    input.description,
    input.counterparty
  );
}

// Debit: blocked if the account is frozen, the channel is locked, or funds are
// insufficient. A locked STEALTH account raises NETWORK_DOWN (fake outage).
export async function debit(input: {
  accountNumber: string;
  amount: number;
  channel?: TxnChannel;
  description?: string;
  counterparty?: string;
}): Promise<Transaction> {
  const sb = getSupabase();
  if (!input.amount || input.amount <= 0) {
    throw new DbError("INVALID_AMOUNT", "amount must be a positive number");
  }

  let acc = await getAccountByNumber(input.accountNumber);
  if (!acc) throw new DbError("ACCOUNT_NOT_FOUND", "Account not found");
  if (acc.status === "CLOSED") throw new DbError("ACCOUNT_CLOSED", "Account is closed");

  // Lazily clear an expired DAL lock (e.g. the 24h stealth lock) before enforcing.
  if (acc.lock_expires_at && new Date(acc.lock_expires_at).getTime() < Date.now()) {
    await sb
      .from("accounts")
      .update({
        status: "ACTIVE",
        locked_services: [],
        lock_mode: "NONE",
        lock_expires_at: null,
        updated_at: nowIso(),
      })
      .eq("id", acc.id);
    acc = { ...acc, status: "ACTIVE", locked_services: [], lock_mode: "NONE", lock_expires_at: null };
  }

  const channel = input.channel ?? "INTERNAL";
  const locked =
    acc.status === "FROZEN" ||
    acc.locked_services.includes("ALL") ||
    acc.locked_services.includes(channel);
  if (locked) {
    // STEALTH → fake network outage (no FinGuard fingerprint); otherwise a visible block.
    throw acc.lock_mode === "STEALTH"
      ? new DbError("NETWORK_DOWN", "Bank servers are unreachable")
      : new DbError("SERVICE_LOCKED", `${channel} is locked by FinGuard DAL`);
  }

  if (Number(acc.balance) < input.amount) {
    throw new DbError("INSUFFICIENT_FUNDS", "Insufficient funds");
  }

  const newBalance = round2(Number(acc.balance) - input.amount);
  const { error: uErr } = await sb
    .from("accounts")
    .update({ balance: newBalance, updated_at: nowIso() })
    .eq("id", acc.id);
  if (uErr) throw new DbError("DB_ERROR", uErr.message);

  return insertTxn(
    acc.id,
    "DEBIT",
    channel,
    input.amount,
    newBalance,
    input.description,
    input.counterparty
  );
}

// Transfer: debit(sender) then credit(receiver). Verifies the destination and
// blocks self-transfer up front so a failure can't debit without a matching credit.
export async function transfer(input: {
  from: string;
  to: string;
  amount: number;
  channel?: TxnChannel;
  description?: string;
}): Promise<Transaction> {
  if (input.from === input.to) {
    throw new DbError("SAME_ACCOUNT", "Cannot transfer to the same account");
  }
  const dest = await getAccountByNumber(input.to);
  if (!dest) throw new DbError("ACCOUNT_NOT_FOUND", "Destination account not found");

  const channel = input.channel ?? "IMPS";
  const debitTxn = await debit({
    accountNumber: input.from,
    amount: input.amount,
    channel,
    description: input.description ?? `Transfer to ${input.to}`,
    counterparty: input.to,
  });
  await credit({
    accountNumber: input.to,
    amount: input.amount,
    channel,
    description: input.description ?? `Transfer from ${input.from}`,
    counterparty: input.from,
  });
  return debitTxn;
}

export async function listTransactions(
  accountId: string,
  limit = 50
): Promise<Transaction[]> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("transactions")
    .select("*")
    .eq("account_id", accountId)
    .order("created_at", { ascending: false })
    .limit(limit);
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as Transaction[]) ?? [];
}

// Every transaction across all accounts (admin view). Joins the owning account's
// number so the admin console can show which account each row belongs to.
export type AdminTransaction = Transaction & { account_number: string | null };

export async function listAllTransactions(limit = 200): Promise<AdminTransaction[]> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("transactions")
    .select("*, accounts(account_number)")
    .order("created_at", { ascending: false })
    .limit(limit);
  if (error) throw new DbError("DB_ERROR", error.message);
  return ((data as Array<Record<string, unknown>>) ?? []).map((r) => {
    const { accounts, ...txn } = r as { accounts?: { account_number?: string } };
    return {
      ...(txn as unknown as Transaction),
      account_number: accounts?.account_number ?? null,
    };
  });
}

// ── OTP storage ─────────────────────────────────────────────────────────────

export async function insertOtp(input: {
  accountNumber: string;
  mobileNumber: string;
  codeHash: string;
  purpose: string;
  expiresAt: Date;
}): Promise<void> {
  const sb = getSupabase();
  const { error } = await sb.from("otp_codes").insert({
    account_number: input.accountNumber,
    mobile_number: input.mobileNumber,
    code_hash: input.codeHash,
    purpose: input.purpose,
    expires_at: input.expiresAt.toISOString(),
  });
  if (error) throw new DbError("DB_ERROR", error.message);
}

export interface OtpRow {
  id: string;
  account_number: string;
  mobile_number: string;
  code_hash: string;
  purpose: string;
  expires_at: string;
  consumed: boolean;
  attempts: number;
}

export async function getLatestOtp(
  accountNumber: string,
  purpose: string
): Promise<OtpRow | null> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("otp_codes")
    .select("*")
    .eq("account_number", accountNumber)
    .eq("purpose", purpose)
    .eq("consumed", false)
    .order("created_at", { ascending: false })
    .limit(1)
    .maybeSingle();
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as OtpRow) ?? null;
}

export async function markOtpConsumed(id: string): Promise<void> {
  const sb = getSupabase();
  const { error } = await sb
    .from("otp_codes")
    .update({ consumed: true })
    .eq("id", id);
  if (error) throw new DbError("DB_ERROR", error.message);
}

export async function bumpOtpAttempts(id: string, attempts: number): Promise<void> {
  const sb = getSupabase();
  await sb.from("otp_codes").update({ attempts }).eq("id", id);
}

// ── DAL service locks ───────────────────────────────────────────────────────

export async function setAccountLock(input: {
  accountNumber: string;
  services: LockableService[];
  freezeAll: boolean;
  mode: LockMode; // NONE when unlocking, HARD (visible) or STEALTH (fake outage)
  expiresAt?: Date | null; // auto-clear time (e.g. 24h for stealth); null = manual
}): Promise<Account> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("accounts")
    .update({
      status: input.freezeAll ? "FROZEN" : "ACTIVE",
      locked_services: input.services,
      lock_mode: input.mode,
      lock_expires_at: input.expiresAt ? input.expiresAt.toISOString() : null,
      updated_at: new Date().toISOString(),
    })
    .eq("account_number", input.accountNumber)
    .select()
    .single();
  if (error) throw new DbError("DB_ERROR", error.message);
  return data as Account;
}

export async function logDalEvent(input: {
  accountId: string | null;
  accountNumber: string;
  action: "LOCK" | "UNLOCK";
  source: string;
  services: string[];
  signalType?: string | null;
  reason?: string | null;
}): Promise<void> {
  const sb = getSupabase();
  await sb.from("dal_events").insert({
    account_id: input.accountId,
    account_number: input.accountNumber,
    action: input.action,
    source: input.source,
    services: input.services,
    signal_type: input.signalType ?? null,
    reason: input.reason ?? null,
  });
}

export async function listDalEvents(
  accountNumber: string,
  limit = 20
): Promise<DalEvent[]> {
  const sb = getSupabase();
  const { data, error } = await sb
    .from("dal_events")
    .select("*")
    .eq("account_number", accountNumber)
    .order("created_at", { ascending: false })
    .limit(limit);
  if (error) throw new DbError("DB_ERROR", error.message);
  return (data as DalEvent[]) ?? [];
}
