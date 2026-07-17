# Central Server — Database Schema (reference)

> Supabase/Postgres schema for the **Central Server (CS/CSM)**. Provided for
> context. **Not meant to be run as-is** — table order and some constraints may
> not be valid for direct execution. Use it to understand column names/types the
> Go handlers (`centralserver/backend/handlers/*.go`) and the app talk to.

Notes relevant to the app:

- **`nae_questions`** backs the Learn Center quizzes (NAE). `options` is a
  **`text[]` of exactly 4** choices; `correct_option` is **1-based (1–4)**. The
  app's `Mcq.correctOptionIndex` is **0-based**, so the public endpoint
  `GET /api/v1/nae/quizzes` returns `correctOptionIndex = correct_option - 1`.
  Seed content: `centralserver/db/nae_questions.sql`.
- **`nae_stories`** backs Learn "shorts" (YouTube/Instagram/Twitter), with
  `url`, `source`, `duration_seconds`, `title`, etc.
- **`frauds_described`** is where the chatbot's complaints land
  (`POST /api/v1/complaints`).
- **`suspicious_*`** are the community threat lists ASE Layer 3 checks via
  `POST /api/v1/verify_identity`.

```sql
-- WARNING: This schema is for context only and is not meant to be run.
-- Table order and constraints may not be valid for execution.
CREATE TABLE public.users (
  id uuid NOT NULL,
  name text NOT NULL,
  gender USER-DEFINED,
  age integer CHECK (age >= 0 AND age <= 150),
  email text UNIQUE,
  mobile_number text NOT NULL UNIQUE,
  locality USER-DEFINED,
  platform text,
  account_number text,
  ifsc_code text,
  pan_id text UNIQUE,
  address jsonb,
  accessibility jsonb,
  education jsonb,
  friends_and_family jsonb,
  branch jsonb,
  cards jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT users_pkey PRIMARY KEY (id),
  CONSTRAINT users_id_fkey FOREIGN KEY (id) REFERENCES auth.users(id)
);
CREATE TABLE public.user_devices (
  id text NOT NULL,
  user_id uuid,
  device_name text,
  platform text,
  is_biometric_enabled boolean DEFAULT false,
  biometric_type text,
  is_trusted boolean DEFAULT false,
  is_active boolean DEFAULT true,
  app_version text,
  last_login timestamp with time zone,
  last_biometric_login timestamp with time zone,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT user_devices_pkey PRIMARY KEY (id),
  CONSTRAINT user_devices_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id)
);
CREATE TABLE public.suspicious_urls (
  id text NOT NULL,
  url text NOT NULL UNIQUE,
  domain text,
  connection_id text,
  risk_score integer DEFAULT 0,
  risk_level text,
  category text,
  status text DEFAULT 'active'::text,
  report_count integer DEFAULT 1,
  created_by uuid,
  first_reported_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  last_seen_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  metadata jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT suspicious_urls_pkey PRIMARY KEY (id),
  CONSTRAINT suspicious_urls_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id)
);
CREATE TABLE public.suspicious_numbers (
  id text NOT NULL,
  mobile_number text NOT NULL UNIQUE,
  country_code text,
  telecom_provider text,
  connection_id text,
  risk_score integer DEFAULT 0,
  risk_level text,
  category text,
  status text DEFAULT 'active'::text,
  report_count integer DEFAULT 1,
  created_by uuid,
  first_reported_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  last_seen_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  metadata jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT suspicious_numbers_pkey PRIMARY KEY (id),
  CONSTRAINT suspicious_numbers_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id)
);
CREATE TABLE public.suspicious_emails (
  id text NOT NULL,
  email text NOT NULL UNIQUE,
  domain text,
  connection_id text,
  risk_score integer DEFAULT 0,
  risk_level text,
  category text,
  status text DEFAULT 'active'::text,
  report_count integer DEFAULT 1,
  created_by uuid,
  first_reported_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  last_seen_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  metadata jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT suspicious_emails_pkey PRIMARY KEY (id),
  CONSTRAINT suspicious_emails_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id)
);
CREATE TABLE public.suspicious_profiles (
  id text NOT NULL,
  platform text NOT NULL,
  username text,
  profile_url text UNIQUE,
  profile_platform_id text,
  display_name text,
  connection_id text,
  risk_score integer DEFAULT 0,
  risk_level text,
  category text,
  status text DEFAULT 'active'::text,
  report_count integer DEFAULT 1,
  created_by uuid,
  first_reported_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  last_seen_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  metadata jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT suspicious_profiles_pkey PRIMARY KEY (id),
  CONSTRAINT suspicious_profiles_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id)
);
CREATE TABLE public.suspicious_apks (
  id text NOT NULL,
  app_name text NOT NULL,
  package_name text UNIQUE,
  apk_version text,
  apk_hash text UNIQUE,
  apk_size bigint,
  developer_name text,
  developer_email text,
  provider_name text,
  source_store text,
  source_url text,
  signing_certificate_hash text,
  signature_issuer text,
  permissions jsonb,
  target_android_version text,
  min_android_version text,
  connection_id text,
  risk_score integer DEFAULT 0,
  risk_level text,
  category text,
  malware_family text,
  status text DEFAULT 'active'::text,
  report_count integer DEFAULT 1,
  created_by uuid,
  first_reported_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  last_seen_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  metadata jsonb,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT suspicious_apks_pkey PRIMARY KEY (id),
  CONSTRAINT suspicious_apks_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id)
);
CREATE TABLE public.frauds_described (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  user_id uuid,
  device_id text,
  ipv4_address inet,
  amount numeric,
  user_statement jsonb,
  context jsonb,
  evidence jsonb,
  criminal_info jsonb,
  fraud_connection_id text,
  case_status text DEFAULT 'pending'::text CHECK (case_status = ANY (ARRAY['pending'::text, 'under_review'::text, 'confirmed'::text, 'resolved'::text, 'rejected'::text, 'false_positive'::text])),
  severity text DEFAULT 'medium'::text CHECK (severity = ANY (ARRAY['low'::text, 'medium'::text, 'high'::text, 'critical'::text])),
  time_of_fraud timestamp with time zone,
  time_of_report timestamp with time zone DEFAULT timezone('utc'::text, now()),
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  updated_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT frauds_described_pkey PRIMARY KEY (id),
  CONSTRAINT frauds_described_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id),
  CONSTRAINT frauds_described_device_id_fkey FOREIGN KEY (device_id) REFERENCES public.user_devices(id)
);
CREATE TABLE public.nae_questions (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  question text NOT NULL,
  options ARRAY NOT NULL CHECK (array_length(options, 1) = 4),
  correct_option integer NOT NULL CHECK (correct_option >= 1 AND correct_option <= 4),
  category text,
  difficulty text DEFAULT 'easy'::text CHECK (difficulty = ANY (ARRAY['easy'::text, 'medium'::text, 'hard'::text])),
  language text DEFAULT 'en'::text,
  is_active boolean DEFAULT true,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT nae_questions_pkey PRIMARY KEY (id)
);
CREATE TABLE public.nae_stories (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  url text NOT NULL,
  source text NOT NULL CHECK (source = ANY (ARRAY['youtube'::text, 'instagram'::text, 'twitter'::text])),
  duration_seconds integer CHECK (duration_seconds >= 0),
  title text,
  description text,
  thumbnail_url text,
  category text,
  language text DEFAULT 'en'::text,
  risk_level text CHECK (risk_level = ANY (ARRAY['low'::text, 'medium'::text, 'high'::text])),
  is_active boolean DEFAULT true,
  created_at timestamp with time zone DEFAULT timezone('utc'::text, now()),
  CONSTRAINT nae_stories_pkey PRIMARY KEY (id)
);
```
