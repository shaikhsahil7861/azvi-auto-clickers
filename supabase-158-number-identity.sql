-- ============================================================================
-- supabase-158-number-identity.sql — Azvi Auto Clicker v1.5.7 (14 Dec 2026)
-- ============================================================================
-- WHY THIS FILE EXISTS
-- 1) Profile data was not storing. Root cause (proven 14 Dec): the field
--    app (1.4.5) saves profile via set_profile(p_name, p_phone, p_city), but
--    supabase-156.sql replaced that function with a p_mobile argument.
--    PostgREST resolves RPCs by argument NAMES, so every old-app profile
--    save 404'd silently — bare users rows, name/mobile/city NULL.
--    Fix below: ONE set_profile with both p_phone and p_mobile (defaults
--    null) so PostgREST named-argument matching serves old and new callers.
--    (Applied 14 Dec 2026; kept here as record + idempotent re-apply.)
-- 2) NUMBER-BASED PERMANENT IDENTITY (owner requirement): whichever mobile
--    number a driver logs in with, their data stays saved against that
--    number forever. Reinstall / new anonymous session + same number must
--    restore profile, plan, counters, rides, payments, referrals and
--    location filter. Before this file, identity was the anonymous auth
--    uid, so every reinstall orphaned the driver's data (28 duplicated
--    mobile numbers found, worst x13).
--
-- Design:
--   * normalize_mobile(): digits only, strip +91 / leading 0 -> 10-digit.
--   * users.mobile_norm: generated column = normalize(coalesce(mobile,phone)).
--   * _merge_mobile_identity(target_uid, mobile_norm): internal SECURITY
--     DEFINER merge — moves child rows (rides, payments, referrals,
--     location_filters) from every duplicate row of that number to the
--     target row, merges plan/counters conservatively (free_rides_used max,
--     bonus sums, latest plan expiry wins, blocked carries over), keeps the
--     oldest short_id/ref_code, then clears identity fields on duplicate
--     rows (shells preserved, nothing deleted).
--   * claim_mobile_identity(p_mobile, p_name, p_city): the login RPC.
--     Keyed on auth.uid(); find-or-creates the canonical row for the
--     number, merges duplicates into the current session, stores
--     name/mobile/city, returns the row JSON + "_identity" merge stats.
--     Advisory-locked per number so concurrent claims serialise.
--   * One-time merge of all existing duplicates, then a partial unique
--     index on mobile_norm (valid Indian mobiles only) so duplicates can
--     never form again.
--   * Guard triggers / RLS / column grants from 156+157 stay intact: the
--     RPC runs as owner; direct table writes remain restricted.
--
-- KNOWN RISK (owner accepted, no OTP by design): login is Name+Mobile+City
-- with no OTP, so anyone entering another driver's number would restore
-- that driver's data. Number = identity is the owner's explicit spec.
--
-- Idempotent — safe to re-run. Stages are marked for staged application.
-- ============================================================================

-- === STAGE 1: unified set_profile (record of applied fix) ===================
drop function if exists public.set_profile(text, text, text);

create or replace function public.set_profile(
  p_name text,
  p_phone text default null,
  p_mobile text default null,
  p_city text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_row public.users%rowtype;
  v_number text := coalesce(nullif(trim(p_mobile), ''), nullif(trim(p_phone), ''));
begin
  if v_uid is null then
    raise exception 'set_profile: no authenticated user';
  end if;
  update public.users set
    name = coalesce(nullif(trim(p_name), ''), name),
    phone = coalesce(v_number, phone),
    mobile = coalesce(v_number, mobile),
    city = coalesce(nullif(trim(p_city), ''), city),
    profile_at = now(),
    updated_at = now()
  where id = v_uid
  returning * into v_row;
  if not found then
    return jsonb_build_object('ok', false, 'reason', 'no_user_row');
  end if;
  return jsonb_build_object('ok', true, 'user', to_jsonb(v_row));
end;
$$;

revoke execute on function public.set_profile(text, text, text, text) from public;
grant execute on function public.set_profile(text, text, text, text) to authenticated;

-- === STAGE 2: mobile normalization + generated column =======================
create or replace function public.normalize_mobile(p text)
returns text
language sql
immutable
as $$
  select case
    when length(d) = 12 and d like '91%' then substr(d, 3)
    when length(d) = 11 and d like '0%' then substr(d, 2)
    else d
  end
  from (select regexp_replace(coalesce(p, ''), '\D', '', 'g') as d) s;
$$;

alter table public.users
  add column if not exists mobile_norm text
  generated always as (public.normalize_mobile(coalesce(mobile, phone))) stored;

-- === STAGE 3: merge engine + claim RPC ======================================
create or replace function public._merge_mobile_identity(p_target uuid, p_norm text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sources uuid[];
  v_all uuid[];
  v_name text; v_city text; v_email text;
  v_short text; v_ref text;
  v_plan text; v_tier text; v_active boolean;
  v_exp1 timestamptz; v_exp2 timestamptz; v_premium boolean; v_prem_until timestamptz;
  v_free int; v_bonus_avail int; v_bonus_used int;
  v_daily_date text; v_daily_count int;
  v_blocked boolean; v_block_reason text;
  v_referred text; v_monitoring boolean;
  v_created timestamptz; v_profile timestamptz;
  v_first timestamptz; v_last timestamptz;
  v_device text; v_model text; v_android text; v_appver text;
  v_rides int := 0; v_rides_left int := 0; v_payments int := 0;
  v_ref_detached int := 0; v_filter_moved boolean := false;
  v_winner_device text;
  v_filter public.location_filters%rowtype;
  v_try int := 0;
begin
  perform pg_advisory_xact_lock(hashtext('azvi-mobile:' || p_norm));

  select array_agg(id) into v_sources
    from public.users
   where mobile_norm = p_norm and id <> p_target;

  -- Ensure the target row exists and carries the number. Live table has
  -- short_id NOT NULL (legacy), so generate a stable code from the number;
  -- the merge below overwrites it with the canonical code when one exists.
  if not exists (select 1 from public.users where id = p_target) then
    loop
      v_try := v_try + 1;
      v_ref := 'AZVI' || upper(substr(md5(p_norm || ':' || v_try::text), 1, 6));
      exit when not exists (
        select 1 from public.users
         where ref_code = v_ref or short_id = v_ref);
    end loop;
    insert into public.users (id, mobile, phone, short_id, ref_code)
    values (p_target, p_norm, p_norm, v_ref, v_ref)
    on conflict (id) do nothing;
    v_ref := null;
    v_try := 0;
  end if;

  if v_sources is null then
    update public.users
       set mobile = p_norm, phone = p_norm, updated_at = now()
     where id = p_target and mobile_norm is distinct from p_norm;
    return jsonb_build_object('sources_merged', 0, 'rides_moved', 0,
      'rides_left', 0, 'payments_moved', 0, 'referrals_detached', 0,
      'filter_moved', false);
  end if;

  v_all := v_sources || p_target;

  -- Lock all involved rows in id order (deadlock-safe).
  perform 1 from public.users where id = any(v_all) order by id for update;

  -- ---- merged scalar values across target + sources ----
  select name into v_name from public.users
   where id = any(v_all) and nullif(trim(name), '') is not null
   order by updated_at desc nulls last limit 1;
  select city into v_city from public.users
   where id = any(v_all) and nullif(trim(city), '') is not null
   order by updated_at desc nulls last limit 1;
  select email into v_email from public.users
   where id = any(v_all) and nullif(trim(email), '') is not null
   order by updated_at desc nulls last limit 1;
  select short_id, ref_code into v_short, v_ref from public.users
   where id = any(v_all) and ref_code is not null
   order by created_at asc nulls last limit 1;
  select plan, plan_tier, plan_active, plan_expires_at, plan_expiry,
         premium, premium_until
    into v_plan, v_tier, v_active, v_exp1, v_exp2, v_premium, v_prem_until
    from public.users
   where id = any(v_all)
   order by (select max(x) from unnest(
              array[plan_expires_at, premium_until, plan_expiry]) x)
              desc nulls last,
            (coalesce(plan_active, false) or coalesce(premium, false)) desc,
            created_at asc nulls last
   limit 1;
  select coalesce(max(free_rides_used), 0),
         coalesce(sum(bonus_rides_available), 0),
         coalesce(sum(bonus_rides_used), 0),
         coalesce(bool_or(blocked), false),
         coalesce(bool_or(monitoring_enabled), false),
         min(created_at), max(profile_at), min(first_seen), max(last_seen)
    into v_free, v_bonus_avail, v_bonus_used, v_blocked, v_monitoring,
         v_created, v_profile, v_first, v_last
    from public.users where id = any(v_all);
  select block_reason into v_block_reason from public.users
   where id = any(v_all) and coalesce(blocked, false)
   order by updated_at desc nulls last limit 1;
  select daily_accepted_date, max(daily_accepted_count)
    into v_daily_date, v_daily_count
    from public.users
   where id = any(v_all) and daily_accepted_date is not null
   group by daily_accepted_date
   order by daily_accepted_date desc limit 1;
  select referred_by_code into v_referred from public.users
   where id = any(v_all) and referred_by_code is not null
   order by created_at asc nulls last limit 1;
  select device_id, device_model, android_version, app_version
    into v_device, v_model, v_android, v_appver
    from public.users
   where id = any(v_all) and device_id is not null
   order by last_seen desc nulls last, updated_at desc nulls last limit 1;

  -- ---- clear identity on sources first (unique short_id/ref_code) ----
  -- short_id is NOT NULL on the live table: tombstone it from the uid
  -- (guaranteed unique) instead of nulling. Shell rows are preserved.
  update public.users
     set mobile = null, phone = null,
         short_id = 'OLD-' || replace(id::text, '-', ''),
         ref_code = null,
         updated_at = now()
   where id = any(v_sources);

  -- Generate a stable referral code if none exists anywhere.
  if v_ref is null then
    loop
      v_try := v_try + 1;
      v_ref := 'AZVI' || upper(substr(md5(p_norm || ':' || v_try::text), 1, 6));
      exit when not exists (
        select 1 from public.users
         where (ref_code = v_ref or short_id = v_ref) and id <> p_target);
    end loop;
    v_short := v_ref;
  end if;

  -- ---- write merged identity onto target ----
  update public.users set
    name = coalesce(v_name, name),
    city = coalesce(v_city, city),
    email = coalesce(v_email, email),
    mobile = p_norm,
    phone = p_norm,
    short_id = coalesce(v_short, short_id),
    ref_code = coalesce(v_ref, ref_code),
    plan = v_plan,
    plan_tier = coalesce(v_tier, plan_tier),
    plan_active = coalesce(v_active, false),
    plan_expires_at = v_exp1,
    plan_expiry = v_exp2,
    premium = coalesce(v_premium, false),
    premium_until = v_prem_until,
    free_rides_used = greatest(coalesce(free_rides_used, 0), v_free),
    bonus_rides_available = v_bonus_avail,
    bonus_rides_used = v_bonus_used,
    daily_accepted_date = coalesce(v_daily_date, daily_accepted_date),
    daily_accepted_count = coalesce(v_daily_count, daily_accepted_count, 0),
    blocked = v_blocked,
    block_reason = case when v_blocked then v_block_reason else block_reason end,
    referred_by_code = coalesce(referred_by_code, v_referred),
    monitoring_enabled = v_monitoring,
    device_id = coalesce(device_id, v_device),
    device_model = coalesce(device_model, v_model),
    android_version = coalesce(android_version, v_android),
    app_version = coalesce(app_version, v_appver),
    created_at = coalesce(v_created, created_at),
    profile_at = coalesce(v_profile, profile_at),
    first_seen = coalesce(v_first, first_seen),
    last_seen = greatest(coalesce(last_seen, '-infinity'::timestamptz),
                         coalesce(v_last, '-infinity'::timestamptz)),
    updated_at = now()
  where id = p_target;

  -- ---- migrate child rows ----
  with moved as (
    update public.rides r set user_id = p_target
     where r.user_id = any(v_sources)
       and not exists (select 1 from public.rides r2
                        where r2.user_id = p_target
                          and r.client_ride_id is not null
                          and r2.client_ride_id = r.client_ride_id)
    returning 1)
  select count(*) into v_rides from moved;
  select count(*) into v_rides_left from public.rides
   where user_id = any(v_sources);

  with moved as (
    update public.payments set uid = p_target where uid = any(v_sources)
    returning 1)
  select count(*) into v_payments from moved;
  update public.payments set user_id = p_target
   where user_id = any(v_sources);

  -- Referral attribution (this driver referred others) follows identity.
  update public.referrals set referrer_uid = p_target
   where referrer_uid = any(v_sources);
  -- Own referral (this driver used a friend's code): exactly one row may
  -- sit under the target (unique uid + unique referred_user). Earliest wins;
  -- losers are detached (uid/referred_user nulled), rows preserved.
  select device_id into v_winner_device
    from public.referrals
   where referred_user = any(v_all) or uid = any(v_all)
   order by created_at asc nulls last limit 1;
  if v_winner_device is not null then
    with detached as (
      update public.referrals
         set referred_user = null, uid = null
       where (referred_user = any(v_all) or uid = any(v_all))
         and device_id <> v_winner_device
      returning 1)
    select count(*) into v_ref_detached from detached;
    update public.referrals
       set referred_user = p_target, uid = p_target
     where device_id = v_winner_device;
  end if;

  -- Location filter: newest wins, lives under target.
  select * into v_filter from public.location_filters
   where user_id = any(v_all)
   order by updated_at desc nulls last limit 1;
  if found then
    v_filter_moved := v_filter.user_id <> p_target;
    delete from public.location_filters where user_id = any(v_sources);
    insert into public.location_filters
      (user_id, enabled, city, preferred_areas, blocked_areas,
       custom_areas, towards_direction, towards_max_km, updated_at)
    values (p_target, v_filter.enabled, v_filter.city,
            v_filter.preferred_areas, v_filter.blocked_areas,
            v_filter.custom_areas, v_filter.towards_direction,
            v_filter.towards_max_km, v_filter.updated_at)
    on conflict (user_id) do update set
      enabled = excluded.enabled, city = excluded.city,
      preferred_areas = excluded.preferred_areas,
      blocked_areas = excluded.blocked_areas,
      custom_areas = excluded.custom_areas,
      towards_direction = excluded.towards_direction,
      towards_max_km = excluded.towards_max_km,
      updated_at = excluded.updated_at;
  end if;

  return jsonb_build_object(
    'sources_merged', array_length(v_sources, 1),
    'rides_moved', v_rides, 'rides_left', v_rides_left,
    'payments_moved', v_payments,
    'referrals_detached', v_ref_detached,
    'filter_moved', v_filter_moved);
end;
$$;

revoke execute on function public._merge_mobile_identity(uuid, text) from public;

create or replace function public.claim_mobile_identity(
  p_mobile text, p_name text, p_city text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_norm text;
  v_existing_norm text;
  v_created boolean;
  v_stats jsonb;
  v_row public.users%rowtype;
begin
  if v_uid is null then
    raise exception 'claim_mobile_identity: no authenticated user';
  end if;
  v_norm := public.normalize_mobile(p_mobile);
  if v_norm !~ '^[6-9][0-9]{9}$' then
    return jsonb_build_object('ok', false, 'reason', 'invalid_mobile');
  end if;

  perform pg_advisory_xact_lock(hashtext('azvi-mobile:' || v_norm));

  select mobile_norm into v_existing_norm
    from public.users where id = v_uid;
  if v_existing_norm ~ '^[6-9][0-9]{9}$' and v_existing_norm <> v_norm then
    -- This session row is another number's canonical record. The app must
    -- start a fresh anonymous session and claim again.
    return jsonb_build_object('ok', false,
      'reason', 'session_bound_to_other_number');
  end if;

  v_created := not exists (
    select 1 from public.users where mobile_norm = v_norm);

  v_stats := public._merge_mobile_identity(v_uid, v_norm);

  update public.users set
    name = coalesce(nullif(trim(p_name), ''), name),
    city = coalesce(nullif(trim(p_city), ''), city),
    mobile = v_norm,
    phone = v_norm,
    profile_at = now(),
    last_seen = now(),
    updated_at = now()
  where id = v_uid
  returning * into v_row;

  return to_jsonb(v_row) || jsonb_build_object(
    '_identity', v_stats || jsonb_build_object('created', v_created));
end;
$$;

revoke execute on function public.claim_mobile_identity(text, text, text) from public;
grant execute on function public.claim_mobile_identity(text, text, text) to authenticated;

-- === STAGE 4: merge all existing duplicates, then unique index ==============
do $$
declare
  r record;
  v_target uuid;
begin
  for r in
    select mobile_norm
      from public.users
     where mobile_norm ~ '^[6-9][0-9]{9}$'
     group by mobile_norm
    having count(*) > 1
  loop
    select id into v_target
      from public.users
     where mobile_norm = r.mobile_norm
     order by (coalesce(plan_active, false) or coalesce(premium, false)) desc,
              (select max(x) from unnest(
                 array[plan_expires_at, premium_until, plan_expiry]) x)
                 desc nulls last,
              coalesce(free_rides_used, 0) desc,
              created_at asc nulls last
     limit 1;
    perform public._merge_mobile_identity(v_target, r.mobile_norm);
  end loop;
end;
$$;

create unique index if not exists users_mobile_norm_unique
  on public.users (mobile_norm)
  where mobile_norm ~ '^[6-9][0-9]{9}$';

notify pgrst, 'reload schema';

-- ============================================================================
-- AFTER RUNNING — quick checks
--   1. select mobile_norm, count(*) from public.users
--      where mobile_norm ~ '^[6-9][0-9]{9}$'
--      group by 1 having count(*) > 1;            -- must return 0 rows
--   2. Fresh install login with an existing number -> same plan/counters/
--      history return; users row count does not grow a duplicate.
--   3. Old app (1.4.5) profile save works again (set_profile p_phone).
-- ============================================================================
