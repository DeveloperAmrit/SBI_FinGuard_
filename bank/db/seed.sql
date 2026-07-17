-- ============================================================================
-- Demo seed data. Run AFTER schema.sql. Safe to re-run (upserts by unique key).
-- ============================================================================

insert into users (full_name, mobile_number, email)
values
  ('Ravi Kumar',  '+919000000001', 'ravi@example.com'),
  ('Anita Sharma','+919000000002', 'anita@example.com')
on conflict (mobile_number) do nothing;

-- Open accounts at zero; bank_credit below sets the opening balance so the
-- ledger and the balance stay consistent.
insert into accounts (account_number, user_id, balance, account_type)
select '30000000001', u.id, 0, 'SAVINGS'
from users u where u.mobile_number = '+919000000001'
on conflict (account_number) do nothing;

insert into accounts (account_number, user_id, balance, account_type)
select '30000000002', u.id, 0, 'SAVINGS'
from users u where u.mobile_number = '+919000000002'
on conflict (account_number) do nothing;

-- Opening-balance transactions (only credit if the account is still empty, so
-- re-running the seed does not keep topping up).
select bank_credit('30000000001', 25000.00, 'INTERNAL', 'Opening balance', 'BANK')
where (select balance from accounts where account_number = '30000000001') = 0;
select bank_credit('30000000002', 12000.00, 'INTERNAL', 'Opening balance', 'BANK')
where (select balance from accounts where account_number = '30000000002') = 0;
