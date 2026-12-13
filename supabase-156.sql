-- ============================================================================
-- Azvi Auto Clicker v1.5.7 — Supabase migration (project ouqjtqxevvexbqicsyca)
-- Run in: Supabase Dashboard -> SQL Editor. Run order: PART 0 first (read-only
-- checks), then PART 1, PART 2, PART 3 in order. Safe to re-run: every
-- statement is idempotent (IF NOT EXISTS / DROP POLICY IF EXISTS /
-- CREATE OR REPLACE). NOTHING HERE DELETES DATA — no table drops, no row
-- deletes, no truncates anywhere in this file.
--
-- What this does: moves ALL plan / free-ride / referral / history data out of
-- Firebase and into Supabase. v1.5.7 uses Supabase Auth anonymous sign-in, so
-- every app request carries a real JWT with role "authenticated" and
-- auth.uid() = the user's uuid. Firebase is removed from the app.
--
-- ⚠️  EXISTING USERS' PLAN DATA IS NOT AUTO-MIGRATED BY THIS SQL. Plan data
-- currently lives in Firestore (users/{uid}) and this file cannot reach it.
-- After the app update the app reads Supabase only, so a driver whose plan
-- was in Firestore starts on the Supabase defaults (FREE plan, 0 free rides)
-- unless the owner copies their plan over manually (Dashboard -> Table
-- Editor -> public.users, or an admin update). Copy active plans BEFORE
-- rolling the app update out widely.
--
-- Known facts encoded here (do not change without Sk's say-so):
--   Plans: Normal ₹9/day, ₹49/week, ₹149/month; Premium ₹15/day, ₹75/week,
--          ₹200/month. Normal = 30 rides/day, Premium = unlimited.
--   Free rides: 7 per new driver. Refer & Earn: 3 free rides each side.
--   History = ONLY rides actually accepted/confirmed in Rapido (never missed
--   offers). Missed offers are never written to public.rides.
--
-- RPC SIGNATURE CHANGES vs supabase-155.sql (v1.5.5):
--   * app_hello: was (p_device, p_used, p_app_version, p_device_model,
--     p_android_version). Now (p_uid uuid, p_name text, p_mobile text,
--     p_city text, p_email text, p_device_id text). The old 1.5.5 function
--     (different argument list = a different function in Postgres) is left
--     in place on purpose — this file does not drop it, because its exact
--     argument types were never recorded. The 1.5.7 app calls only the new
--     signature. Remove the old one later only if you confirm its types.
--   * set_profile: was (p_name, p_phone, p_city). Now (p_name, p_mobile,
--     p_city). Same types (text, text, text), so CREATE OR REPLACE replaces
--     it; callers pass arguments positionally, nothing else changes.
--   * apply_referral: was (p_device, p_code). Now (p_code text). The old
--     two-argument function is left in place for the same reason as above.
--   * All three RPCs now key on auth.uid() — never on a device id or on
--     p_uid alone. p_uid is accepted for compatibility but ignored as an
--     identity: the row id is always auth.uid().
--
-- PLAN SAFETY: plan activation is an ADMIN / OWNER action, not a client
-- write. Drivers can never change plan_tier / plan_active / plan_expires_at
-- / free_rides_used / bonus_rides_* through the API: the column-level grants
-- in PART 2 give authenticated users UPDATE only on the profile columns
-- (name, mobile, city, email, monitoring_enabled, updated_at), and there is
-- no update policy at all on public.payments. Plans are activated by the
-- owner (Table Editor, or an admin-only function added later) after a
-- payment row is APPROVED. The RPCs in this file never set a plan.
-- ============================================================================

-- ============================================================== PART 0 — look (read-only)
-- Run this part first and read the output before running the rest.
-- If a table below does not exist yet, its section simply returns no rows.

-- Columns of every table this migration touches
select table_name, column_name, data_type, is_nullable, column_default
from information_schema.columns
where table_schema = 'public'
  and table_name in ('users', 'referrals', 'rides', 'location_filters', 'payments', 'downloads')
order by table_name, ordinal_position;

-- The three RPCs: arguments, SECURITY DEFINER?, can role authenticated execute?
select p.proname,
       pg_get_function_identity_arguments(p.oid) as args,
       p.prosecdef as security_definer,
       has_function_privilege('authenticated', p.oid, 'execute') as authenticated_can_execute,
       has_function_privilege('anon', p.oid, 'execute') as anon_can_execute
from pg_proc p
join pg_namespace n on n.oid = p.pronamespace
where n.nspname = 'public'
  and p.proname in ('app_hello', 'set_profile', 'apply_referral')
order by p.proname, p.oid;

-- Existing RLS policies on those tables
select tablename, policyname, cmd, roles, qual, with_check
from pg_policies
where schemaname = 'public'
  and tablename in ('users', 'referrals', 'rides', 'location_filters', 'payments', 'downloads')
order by tablename, policyname;

-- RLS enabled? (should be true on all six tables after PART 2)
select relname as table_name, relrowsecurity as rls_enabled, relforcerowsecurity as rls_forced
from pg_class
where relnamespace = 'public'::regnamespace
  and relname in ('users', 'referrals', 'rides', 'location_filters', 'payments', 'downloads')
order by relname;


-- ============================================================== PART 1 — tables (idempotent)
-- public.users — one row per driver, id = auth.users.id (uuid)
create table if not exists public.users (
  id uuid primary key,
  name text,
  mobile text,
  city text,
  short_id text unique,
  ref_code text unique,
  email text,
  plan_tier text not null default 'FREE',
  plan_active boolean not null default false,
  plan_expires_at timestamptz,
  free_rides_used int not null default 0,
  bonus_rides_available int not null default 0,
  bonus_rides_used int not null default 0,
  daily_accepted_count int not null default 0,
  daily_accepted_date text,
  referred_by_code text,
  monitoring_enabled boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Columns, for a users table created by an earlier migration (e.g. 1.5.5)
alter table public.users add column if not exists name text;
alter table public.users add column if not exists mobile text;
alter table public.users add column if not exists city text;
alter table public.users add column if not exists short_id text;
alter table public.users add column if not exists ref_code text;
alter table public.users add column if not exists email text;
alter table public.users add column if not exists plan_tier text not null default 'FREE';
alter table public.users add column if not exists plan_active boolean not null default false;
alter table public.users add column if not exists plan_expires_at timestamptz;
alter table public.users add column if not exists free_rides_used int not null default 0;
alter table public.users add column if not exists bonus_rides_available int not null default 0;
alter table public.users add column if not exists bonus_rides_used int not null default 0;
alter table public.users add column if not exists daily_accepted_count int not null default 0;
alter table public.users add column if not exists daily_accepted_date text;
alter table public.users add column if not exists referred_by_code text;
alter table public.users add column if not exists monitoring_enabled boolean not null default false;
alter table public.users add column if not exists created_at timestamptz not null default now();
alter table public.users add column if not exists updated_at timestamptz not null default now();

-- 1.5.5 used "phone" instead of "mobile": carry the value over, keep "phone"
-- (do not drop it — old app builds may still read it).
do $$
begin
  if exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'users' and column_name = 'phone') then
    execute 'update public.users set mobile = phone where mobile is null and phone is not null';
  end if;
end $$;

create unique index if not exists users_short_id_unique on public.users (short_id);
create unique index if not exists users_ref_code_unique on public.users (ref_code);

-- public.referrals — one friend code per driver (unique index on referred_user)
create table if not exists public.referrals (
  id uuid primary key default gen_random_uuid(),
  referred_user uuid,
  code text,
  friend_label text,
  bonus_rides int not null default 3,
  status text not null default 'PENDING',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.referrals add column if not exists referred_user uuid;
alter table public.referrals add column if not exists code text;
alter table public.referrals add column if not exists friend_label text;
alter table public.referrals add column if not exists bonus_rides int not null default 3;
alter table public.referrals add column if not exists status text not null default 'PENDING';
alter table public.referrals add column if not exists created_at timestamptz not null default now();
alter table public.referrals add column if not exists updated_at timestamptz not null default now();

-- If a referrals table was created by an earlier draft with "user_id" /
-- "friend_code" instead of "referred_user" / "code", carry the values over
-- and keep the old columns (do not drop them).
do $$
begin
  if exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'referrals' and column_name = 'user_id') then
    execute 'update public.referrals set referred_user = user_id where referred_user is null and user_id is not null';
  end if;
  if exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'referrals' and column_name = 'friend_code') then
    execute 'update public.referrals set code = friend_code where code is null and friend_code is not null';
  end if;
end $$;

create unique index if not exists referrals_referred_user_once on public.referrals (referred_user);
create index if not exists referrals_code_idx on public.referrals (code);

-- public.rides — ACCEPTED rides ONLY. Never insert a missed / skipped offer here.
-- A ride is written only after Rapido shows it as accepted (accepted-trip
-- screen / Orders). History in the app reads this table and nothing else.
create table if not exists public.rides (
  id uuid primary key default gen_random_uuid(),
  user_id uuid,
  offer_id text,
  platform text,
  ride_type text,
  base_fare_rupees numeric,
  add_on_fare_rupees numeric not null default 0,
  effective_fare_rupees numeric,
  pickup_km numeric,
  trip_km numeric,
  rs_per_km numeric,
  rs_per_hour numeric,
  pickup_area text,
  drop_area text,
  confirmed_at timestamptz,
  created_at timestamptz not null default now()
);

alter table public.rides add column if not exists user_id uuid;
alter table public.rides add column if not exists offer_id text;
alter table public.rides add column if not exists platform text;
alter table public.rides add column if not exists ride_type text;
alter table public.rides add column if not exists base_fare_rupees numeric;
alter table public.rides add column if not exists add_on_fare_rupees numeric not null default 0;
alter table public.rides add column if not exists effective_fare_rupees numeric;
alter table public.rides add column if not exists pickup_km numeric;
alter table public.rides add column if not exists trip_km numeric;
alter table public.rides add column if not exists rs_per_km numeric;
alter table public.rides add column if not exists rs_per_hour numeric;
alter table public.rides add column if not exists pickup_area text;
alter table public.rides add column if not exists drop_area text;
alter table public.rides add column if not exists confirmed_at timestamptz;
alter table public.rides add column if not exists created_at timestamptz not null default now();

create index if not exists rides_user_id_idx on public.rides (user_id);
create index if not exists rides_user_created_idx on public.rides (user_id, created_at desc);

-- public.location_filters — one row per driver (user_id is the primary key)
create table if not exists public.location_filters (
  user_id uuid primary key,
  enabled boolean not null default false,
  city text,
  preferred_areas text[],
  blocked_areas text[],
  custom_areas jsonb not null default '[]'::jsonb,
  towards_direction text,
  towards_max_km numeric,
  updated_at timestamptz not null default now()
);

alter table public.location_filters add column if not exists enabled boolean not null default false;
alter table public.location_filters add column if not exists city text;
alter table public.location_filters add column if not exists preferred_areas text[];
alter table public.location_filters add column if not exists blocked_areas text[];
alter table public.location_filters add column if not exists custom_areas jsonb;
alter table public.location_filters add column if not exists towards_direction text;
alter table public.location_filters add column if not exists towards_max_km numeric;
alter table public.location_filters add column if not exists updated_at timestamptz not null default now();
-- If an earlier draft created custom_areas as text[], convert it to jsonb
-- (the app stores custom areas as a JSON list of {name, point_label, radius_km}).
do $$
begin
  if exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'location_filters'
               and column_name = 'custom_areas' and data_type = 'ARRAY') then
    execute 'alter table public.location_filters alter column custom_areas type jsonb using to_jsonb(custom_areas)';
  end if;
end $$;

-- public.payments — UTR payment submissions. status: pending / approved / rejected.
-- Drivers insert pending rows only; only the owner approves (see PART 2 — there
-- is deliberately NO update policy for regular users on this table).
create table if not exists public.payments (
  id uuid primary key default gen_random_uuid(),
  user_id uuid,
  utr text,
  plan text,
  amount numeric,
  status text not null default 'pending',
  created_at timestamptz not null default now(),
  approved_at timestamptz
);

alter table public.payments add column if not exists user_id uuid;
alter table public.payments add column if not exists utr text;
alter table public.payments add column if not exists plan text;
alter table public.payments add column if not exists amount numeric;
alter table public.payments add column if not exists status text not null default 'pending';
alter table public.payments add column if not exists created_at timestamptz not null default now();
alter table public.payments add column if not exists approved_at timestamptz;

create index if not exists payments_user_id_idx on public.payments (user_id);
create index if not exists payments_status_idx on public.payments (status);

-- public.downloads — WEBSITE APK download-click counter only (NOT app installs).
-- No user id, no login: the website button inserts one row per click.
create table if not exists public.downloads (
  id uuid primary key default gen_random_uuid(),
  source text,
  created_at timestamptz not null default now()
);

alter table public.downloads add column if not exists source text;
alter table public.downloads add column if not exists created_at timestamptz not null default now();


-- ============================================================== PART 2 — RLS + grants
-- Enable RLS on all six tables first (policies below do nothing without it).
alter table public.users            enable row level security;
alter table public.referrals        enable row level security;
alter table public.rides            enable row level security;
alter table public.location_filters enable row level security;
alter table public.payments         enable row level security;
alter table public.downloads        enable row level security;

-- Admin helper used by every admin policy below. A user is an admin when the
-- app_metadata on their Supabase Auth user has "is_admin": true.
-- HOW SK SETS IT (verify in dashboard — this path could not be confirmed
-- from here): Supabase Dashboard -> Authentication -> Users -> open the
-- admin user's row -> edit app_metadata -> add "is_admin": true -> save.
-- The admin user still signs in with the normal app flow; their JWT then
-- carries app_metadata.is_admin = "true" and the policies below let them
-- read every row. There is no separate admin login and no key in this file.

-- ---- users: own row only ----
drop policy if exists "users: own row select" on public.users;
create policy "users: own row select" on public.users
  for select to authenticated using (id = auth.uid());
drop policy if exists "users: own row insert" on public.users;
create policy "users: own row insert" on public.users
  for insert to authenticated with check (id = auth.uid());
drop policy if exists "users: own row update" on public.users;
create policy "users: own row update" on public.users
  for update to authenticated using (id = auth.uid()) with check (id = auth.uid());
-- No delete policy: drivers cannot delete their row.

-- ---- referrals: own rows only, no update/delete ----
drop policy if exists "referrals: select own" on public.referrals;
create policy "referrals: select own" on public.referrals
  for select to authenticated using (referred_user = auth.uid());
drop policy if exists "referrals: insert own" on public.referrals;
create policy "referrals: insert own" on public.referrals
  for insert to authenticated with check (referred_user = auth.uid());

-- ---- rides: own rows only, no update/delete ----
drop policy if exists "rides: select own" on public.rides;
create policy "rides: select own" on public.rides
  for select to authenticated using (user_id = auth.uid());
drop policy if exists "rides: insert own" on public.rides;
create policy "rides: insert own" on public.rides
  for insert to authenticated with check (user_id = auth.uid());

-- ---- location_filters: own row only ----
drop policy if exists "location_filters: select own" on public.location_filters;
create policy "location_filters: select own" on public.location_filters
  for select to authenticated using (user_id = auth.uid());
drop policy if exists "location_filters: insert own" on public.location_filters;
create policy "location_filters: insert own" on public.location_filters
  for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "location_filters: update own" on public.location_filters;
create policy "location_filters: update own" on public.location_filters
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- ---- payments: select + insert own pending rows only; users CANNOT update ----
drop policy if exists "payments: select own" on public.payments;
create policy "payments: select own" on public.payments
  for select to authenticated using (user_id = auth.uid());
drop policy if exists "payments: insert own pending" on public.payments;
create policy "payments: insert own pending" on public.payments
  for insert to authenticated
  with check (user_id = auth.uid() and status = 'pending');
-- No update/delete policy for drivers: a driver can never approve their own
-- payment or change its status/amount. The owner approves in the Dashboard
-- (Table Editor) or with the server-side admin key from a trusted server — never
-- from the app, and never with a key written in this file.

-- ---- downloads: insert for anyone (anon + authenticated), select for admins only ----
drop policy if exists "downloads: insert any" on public.downloads;
create policy "downloads: insert any" on public.downloads
  for insert to anon, authenticated with check (true);
-- No select policy for regular users: only the admin policy below can read it.

-- ---- admin read-all (select) on every table ----
drop policy if exists "users: admin read all" on public.users;
create policy "users: admin read all" on public.users
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');
drop policy if exists "referrals: admin read all" on public.referrals;
create policy "referrals: admin read all" on public.referrals
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');
drop policy if exists "rides: admin read all" on public.rides;
create policy "rides: admin read all" on public.rides
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');
drop policy if exists "location_filters: admin read all" on public.location_filters;
create policy "location_filters: admin read all" on public.location_filters
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');
drop policy if exists "payments: admin read all" on public.payments;
create policy "payments: admin read all" on public.payments
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');
drop policy if exists "downloads: admin read all" on public.downloads;
create policy "downloads: admin read all" on public.downloads
  for select to authenticated
  using ((auth.jwt() -> 'app_metadata' ->> 'is_admin') = 'true');

-- ---- grants (RLS policies are the real gate; grants only let the role reach the table) ----
-- users: drivers may write profile columns ONLY — never plan / free-ride /
-- bonus / daily-count columns. Those change only via RPC (SECURITY DEFINER)
-- or an admin action. The insert column list matches what app_hello's
-- fallback upsert needs; id is included so the upsert can set id = auth.uid().
grant select on public.users to authenticated;
grant insert (id, name, mobile, city, email, short_id, ref_code, referred_by_code, monitoring_enabled)
  on public.users to authenticated;
grant update (name, mobile, city, email, monitoring_enabled, updated_at)
  on public.users to authenticated;
revoke delete on public.users from authenticated;

grant select, insert on public.referrals to authenticated;
revoke update, delete on public.referrals from authenticated;

grant select, insert on public.rides to authenticated;
revoke update, delete on public.rides from authenticated;

grant select, insert, update on public.location_filters to authenticated;
revoke delete on public.location_filters from authenticated;

grant select, insert on public.payments to authenticated;
revoke update, delete on public.payments from authenticated;

-- downloads: anyone may insert (website click counter, no login); only admins
-- may read it (via the admin policy above — the grant alone grants nothing
-- without a matching policy).
grant insert on public.downloads to anon, authenticated;
grant select on public.downloads to authenticated;
revoke update, delete on public.downloads from anon, authenticated;


-- ============================================================== PART 3 — RPCs (SECURITY DEFINER)
-- All three run as the function owner, so they bypass RLS — that is what
-- lets them credit referral bonuses and upsert the user row safely. They
-- still key everything on auth.uid(), never on a client-supplied id.
-- Executable by role "authenticated" ONLY (revoked from public/anon below).

-- ---- app_hello: first-contact upsert, returns the user's row as JSON ----
-- Called on every app start after anonymous sign-in. Creates the row on
-- first run (short_id/ref_code generated from the uid), updates name/mobile/
-- city/email on later runs only when a non-null value is passed, and never
-- touches plan / free-ride / bonus columns.
create or replace function public.app_hello(
  p_uid uuid,
  p_name text,
  p_mobile text,
  p_city text,
  p_email text,
  p_device_id text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_short text;
  v_row public.users%rowtype;
begin
  if v_uid is null then
    raise exception 'app_hello: no authenticated user (auth.uid() is null)';
  end if;

  -- Short, uppercase code derived from the uid (8 chars). Deterministic, so
  -- re-running never changes a driver's code. p_uid / p_device_id are
  -- accepted for compatibility and are NOT used as identity.
  v_short := upper(substr(replace(v_uid::text, '-', ''), 1, 8));

  insert into public.users (id, name, mobile, city, email, short_id, ref_code)
  values (v_uid, p_name, p_mobile, p_city, p_email, v_short, v_short)
  on conflict (id) do update set
    name       = coalesce(excluded.name, public.users.name),
    mobile     = coalesce(excluded.mobile, public.users.mobile),
    city       = coalesce(excluded.city, public.users.city),
    email      = coalesce(excluded.email, public.users.email),
    short_id   = coalesce(public.users.short_id, excluded.short_id),
    ref_code   = coalesce(public.users.ref_code, excluded.ref_code),
    updated_at = now()
  returning * into v_row;

  return to_jsonb(v_row);
end;
$$;

-- ---- set_profile: update the caller's own name / mobile / city ----
create or replace function public.set_profile(
  p_name text,
  p_mobile text,
  p_city text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_row public.users%rowtype;
begin
  if v_uid is null then
    raise exception 'set_profile: no authenticated user (auth.uid() is null)';
  end if;

  update public.users
  set name       = coalesce(p_name, name),
      mobile     = coalesce(p_mobile, mobile),
      city       = coalesce(p_city, city),
      updated_at = now()
  where id = v_uid
  returning * into v_row;

  if not found then
    return jsonb_build_object('ok', false, 'reason', 'no_user_row',
      'hint', 'call app_hello first');
  end if;

  return jsonb_build_object('ok', true, 'user', to_jsonb(v_row));
end;
$$;

-- ---- apply_referral: one friend code per driver, +3 rides to BOTH sides ----
-- Idempotent: if the caller already has a referrals row, nothing is credited
-- again — the second call just reports already_applied. Both credits happen
-- in the same transaction as the insert, so a failure credits nobody.
-- Returns JSON: {ok, reason?, bonus_rides?, referrer_short_id?}.
--   ok=true              -> credited both sides (or already credited before)
--   reason=invalid_code -> no user has ref_code = p_code
--   reason=self_referral -> the code is the caller's own ref_code
--   reason=already_applied -> caller already used a code once
create or replace function public.apply_referral(
  p_code text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_code text := upper(trim(coalesce(p_code, '')));
  v_referrer_id uuid;
  v_referrer_short text;
  v_existing public.referrals%rowtype;
begin
  if v_uid is null then
    raise exception 'apply_referral: no authenticated user (auth.uid() is null)';
  end if;

  -- Already used a code? Never credit twice.
  select * into v_existing from public.referrals where referred_user = v_uid;
  if found then
    return jsonb_build_object('ok', false, 'reason', 'already_applied',
      'code', v_existing.code, 'bonus_rides', v_existing.bonus_rides);
  end if;

  if v_code = '' then
    return jsonb_build_object('ok', false, 'reason', 'invalid_code');
  end if;

  select id, short_id into v_referrer_id, v_referrer_short
  from public.users where ref_code = v_code;

  if v_referrer_id is null then
    return jsonb_build_object('ok', false, 'reason', 'invalid_code');
  end if;

  if v_referrer_id = v_uid then
    return jsonb_build_object('ok', false, 'reason', 'self_referral');
  end if;

  -- Record the referral as CREDITED (the credits below run in this same
  -- transaction). The unique index on referrals(referred_user) is the backstop:
  -- a racing second call fails the insert instead of double-crediting.
  insert into public.referrals (referred_user, code, friend_label, bonus_rides, status)
  values (v_uid, v_code, v_referrer_short, 3, 'CREDITED');

  -- +3 bonus rides to BOTH sides (Refer & Earn: 3 free rides each side).
  update public.users
  set bonus_rides_available = bonus_rides_available + 3,
      updated_at = now()
  where id in (v_referrer_id, v_uid);

  -- Remember who referred this driver (used by the app's Refer screen).
  update public.users
  set referred_by_code = v_code, updated_at = now()
  where id = v_uid;

  return jsonb_build_object('ok', true, 'reason', 'credited',
    'bonus_rides', 3, 'referrer_short_id', v_referrer_short);
end;
$$;

-- Grants: RPCs are for signed-in app users ONLY. Revoke from public first
-- (functions are executable by public by default), then grant to authenticated.
-- anon gets nothing — anonymous (not signed-in) callers cannot call these.
do $$
declare f record;
begin
  for f in select p.oid::regprocedure as sig from pg_proc p
           join pg_namespace n on n.oid = p.pronamespace
           where n.nspname = 'public'
             and p.proname in ('app_hello', 'set_profile', 'apply_referral')
  loop
    execute format('revoke execute on function %s from public', f.sig);
    execute format('grant execute on function %s to authenticated', f.sig);
  end loop;
end $$;

-- ============================================================== AFTER RUNNING — quick checks
-- Re-run the PART 0 queries: all six tables should list their columns,
-- the three functions should show security_definer = true and
-- authenticated_can_execute = true / anon_can_execute = false, and the
-- policies above should appear under pg_policies. Then, in the app:
--   1. Anonymous sign-in -> rpc app_hello -> row appears in public.users
--      with a short_id/ref_code (8 uppercase chars).
--   2. rpc apply_referral with a friend's ref_code -> both users gain
--      +3 bonus_rides_available; calling it again returns already_applied
--      and credits nothing more.
--   3. A driver CANNOT update plan_tier/plan_active on their own row
--      (column grant blocks it) and CANNOT update a payments row.
--   4. Website APK button -> one row in public.downloads (source =
--      'website-apk-button'); a signed-in driver still cannot SELECT it.
-- Remember: copy active Firestore plans into public.users manually before
-- the v1.5.7 rollout — this file does not migrate them (see header).
