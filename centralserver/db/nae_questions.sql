-- ============================================================================
-- NAE — Awareness Quiz seed (public.nae_questions)
-- ----------------------------------------------------------------------------
-- Backs the FinGuard app's Learn Center quizzes (NAE — Nudge Architecture &
-- Education). The app fetches active questions from GET /api/v1/nae/quizzes.
--
-- Matches the live schema (see documentation/docs/central_server_schema.md):
--   options        text[]  -- exactly 4 choices (CHECK array_length = 4)
--   correct_option int     -- 1-BASED (1..4). The public endpoint converts this
--                             to the app's 0-based Mcq.correctOptionIndex.
--
-- Apply in the Supabase SQL editor. Idempotent: rows are inserted only if a
-- question with the same text doesn't already exist (no schema changes made).
-- ============================================================================

-- Safety net for a fresh project (no-op if the table already exists).
create extension if not exists "pgcrypto";
create table if not exists public.nae_questions (
  id             uuid primary key default gen_random_uuid(),
  question       text    not null,
  options        text[]  not null check (array_length(options, 1) = 4),
  correct_option integer not null check (correct_option >= 1 and correct_option <= 4),
  category       text,
  difficulty     text default 'easy' check (difficulty = any (array['easy','medium','hard'])),
  language       text default 'en',
  is_active      boolean default true,
  created_at     timestamptz default timezone('utc', now())
);

-- ── Seed quizzes (India fraud-awareness). correct_option is 1-based. ─────────
insert into public.nae_questions (question, options, correct_option, category, difficulty, language, is_active)
select v.question, v.options, v.correct_option, v.category, v.difficulty, 'en', true
from (values
  (
    'You receive an SMS claiming your bank account will be blocked unless you update your KYC via a provided link. What should you do?',
    array['Click the link and quickly update KYC to avoid blocking','Forward the SMS to friends to warn them','Ignore the SMS and check your account status through the official banking app','Reply to the SMS asking for more details'],
    3, 'KYC', 'easy'
  ),
  (
    'Which of the following is the strongest indicator of a phishing email?',
    array['The email addresses you by your full name','It creates a false sense of urgency and asks for sensitive info','It comes from a well-known company like Google or Amazon','It has a professional logo and design'],
    2, 'Phishing', 'easy'
  ),
  (
    'A caller claims to be from tech support and says your computer is infected. They ask you to install AnyDesk so they can "fix" it. This is:',
    array['A legitimate support process','Vishing plus a remote-access scam','A routine security check','A software update'],
    2, 'RemoteAccess', 'medium'
  ),
  (
    'A video caller in police/CBI uniform says you are under "digital arrest" and must transfer money to a "safe account" to avoid jail. You should:',
    array['Pay immediately to avoid arrest','Share your Aadhaar and bank details to verify identity','Disconnect — there is no such thing as a digital arrest — and call 1930','Go to an ATM as instructed'],
    3, 'DigitalArrest', 'medium'
  ),
  (
    'A "bank officer" calls to say a wrong credit landed in your account and asks for the OTP to reverse it. You should:',
    array['Share the OTP so they can fix the error','Never share the OTP; banks never need it from you','Share it only if they know your name','Give the last two digits only'],
    2, 'OTP', 'easy'
  ),
  (
    'To RECEIVE money on a UPI app (GPay/PhonePe/Paytm), you need to:',
    array['Enter your UPI PIN to accept it','Do nothing — money is credited without any PIN','Scan the sender''s QR code and enter your PIN','Approve a collect request and enter your PIN'],
    2, 'UPI', 'medium'
  ),
  (
    'A buyer on OLX/Facebook Marketplace sends you a QR code and says "just scan it to receive your payment." What is happening?',
    array['Scanning will credit your account','Scanning a QR only ever debits you — it is a scam','It is a safe way to get paid','QR codes cannot move money'],
    2, 'QRScam', 'medium'
  ),
  (
    'You are offered a work-from-home job that promises high daily income but asks for a "registration fee" first. This is most likely:',
    array['A genuine opportunity','A task/work-from-home scam','A government scheme','A referral bonus'],
    2, 'TaskScam', 'easy'
  ),
  (
    'A loan app offers instant cash but demands access to your contacts and photos and charges a large upfront "processing fee." You should:',
    array['Install it — instant loans are convenient','Avoid it; predatory/fake loan apps harvest data and extort users','Pay the fee to get a better rate','Share your Aadhaar to speed it up'],
    2, 'FakeLoan', 'medium'
  ),
  (
    'Your phone suddenly shows "No Service" for hours and you stop receiving calls/SMS, soon after a data leak. This could be:',
    array['A normal network outage — ignore it','A SIM-swap attack — contact your operator immediately','A phone battery issue','A software bug'],
    2, 'SimSwap', 'hard'
  ),
  (
    'A WhatsApp message says you won ₹25 lakh in a "KBC lottery" and must pay a small "processing fee" to claim it. You should:',
    array['Pay the fee — it is small compared to the prize','Recognise it as a lottery scam and block the sender','Share your bank details to receive the prize','Call the number to verify'],
    2, 'Lottery', 'easy'
  ),
  (
    'What does the "s" in "https://" indicate about a website?',
    array['The site is owned by the government','The connection is encrypted (Secure)','The site is scam-free and trustworthy','The server is in a safe country'],
    2, 'Basics', 'easy'
  )
) as v(question, options, correct_option, category, difficulty)
where not exists (
  select 1 from public.nae_questions n where n.question = v.question
);

-- ── Financial-awareness quizzes (money literacy + safe banking) ─────────────
insert into public.nae_questions (question, options, correct_option, category, difficulty, language, is_active)
select v.question, v.options, v.correct_option, v.category, v.difficulty, 'en', true
from (values
  (
    'The popular 50/30/20 budgeting rule suggests you split your income as:',
    array['50% needs, 30% wants, 20% savings','50% wants, 30% savings, 20% needs','50% savings, 50% spending','20% needs, 80% wants'],
    1, 'Budgeting', 'easy'
  ),
  (
    'How large should an emergency fund ideally be?',
    array['One week of expenses','3 to 6 months of expenses','Ten years of income','It is not needed'],
    2, 'Savings', 'easy'
  ),
  (
    'In India, a CIBIL credit score ranges between:',
    array['0 and 100','300 and 900','1 and 1000','200 and 800'],
    2, 'Credit', 'medium'
  ),
  (
    'Which habit most improves your credit score?',
    array['Missing a few EMIs occasionally','Paying bills/EMIs on time and keeping credit use low','Taking as many loans as possible','Never checking your score'],
    2, 'Credit', 'easy'
  ),
  (
    'Your UPI PIN should be shared with:',
    array['Bank staff who call you','Close family only','No one, ever','The merchant at checkout'],
    3, 'DigitalPayments', 'easy'
  ),
  (
    'Compound interest is different from simple interest because it:',
    array['Is always lower','Earns interest on both the principal and accumulated interest','Applies only to loans','Never changes over time'],
    2, 'Investing', 'medium'
  ),
  (
    'If you keep all your money as idle cash, inflation will:',
    array['Increase its value','Have no effect','Reduce its purchasing power over time','Double it every year'],
    3, 'Basics', 'easy'
  ),
  (
    'Diversification in investing means:',
    array['Putting all your money in one stock','Spreading money across different assets to reduce risk','Keeping everything in cash','Borrowing money to invest'],
    2, 'Investing', 'medium'
  ),
  (
    'A scheme promising a guaranteed 30% return every month is most likely:',
    array['A great opportunity to invest heavily','A Ponzi scam — avoid it','A normal fixed deposit','A government savings scheme'],
    2, 'Investing', 'easy'
  ),
  (
    'Compared with a savings account, a bank fixed deposit (FD) usually:',
    array['Pays lower interest','Pays higher interest but locks funds for a term','Pays no interest','Cannot be closed early ever'],
    2, 'Banking', 'easy'
  ),
  (
    'The nominee on a bank account is the person who:',
    array['Owns the account jointly from day one','Can claim the funds if the account holder dies','Approves every transaction','Works at the bank branch'],
    2, 'Banking', 'medium'
  ),
  (
    'In a loan, "EMI" stands for:',
    array['Extra Money Interest','Equated Monthly Installment','Easy Money Investment','Electronic Money Instrument'],
    2, 'Loans', 'easy'
  ),
  (
    'Choosing a longer loan tenure generally means:',
    array['A lower monthly EMI but more total interest paid','Less total interest paid','No interest at all','A higher monthly EMI'],
    1, 'Loans', 'medium'
  ),
  (
    'The main purpose of term life insurance is to:',
    array['Give high investment returns','Provide low-cost financial protection for your family if you die','Save tax only','Guarantee a maturity bonus'],
    2, 'Insurance', 'medium'
  ),
  (
    'In budgeting, which of these is a "need" rather than a "want"?',
    array['The latest smartphone','Rent and groceries','A holiday trip','Branded shoes'],
    2, 'Budgeting', 'easy'
  ),
  (
    'Enabling two-factor authentication (2FA) on your banking login:',
    array['Only slows down your phone','Adds a second layer of security beyond the password','Shares your data with others','Is unnecessary if you have a password'],
    2, 'DigitalHygiene', 'easy'
  ),
  (
    'Doing bank transactions on free public Wi-Fi is:',
    array['Always safe','Risky — avoid sensitive transactions on it','Faster and more secure','Recommended by banks'],
    2, 'DigitalHygiene', 'medium'
  ),
  (
    'If you pay only the "minimum amount due" on your credit card each month:',
    array['Your full bill is cleared','You avoid all interest','You avoid the late fee, but the remaining balance accrues high interest','It is not allowed'],
    3, 'Credit', 'medium'
  ),
  (
    'A good practice for your banking passwords and PINs is to:',
    array['Use the same PIN everywhere','Write them on the back of your card','Use unique, strong ones and never reuse them','Share them with a trusted friend'],
    3, 'DigitalHygiene', 'easy'
  ),
  (
    'Before investing in any scheme, the most important thing to check is whether it is:',
    array['Advertised with flashy videos','Regulated/registered with SEBI, RBI or IRDAI','Popular in your WhatsApp group','Recommended by many strangers online'],
    2, 'Investing', 'medium'
  )
) as v(question, options, correct_option, category, difficulty)
where not exists (
  select 1 from public.nae_questions n where n.question = v.question
);
