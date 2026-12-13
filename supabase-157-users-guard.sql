-- ============================================================================
-- supabase-157-users-guard.sql — Azvi Auto Clicker v1.5.7 (13 Dec 2026)
-- ============================================================================
-- WHY THIS FILE EXISTS
-- On 13 Dec 2026 the installed v1.5.7 APK failed to save the driver profile:
--   "Supabase save profile failed (HTTP 403): code 42501,
--    permission denied for table users"
-- and the Recharge screen stuck on User ID "Connecting...".
--
-- Root cause: the app INSERT into public.users sent plan / counter /
-- timestamp columns (plan_tier, plan_active, free_rides_used,
-- bonus_rides_available, bonus_rides_used, daily_accepted_count,
-- daily_accepted_date, created_at, updated_at) that role `authenticated`
-- may not insert — supabase-156.sql deliberately grants INSERT/UPDATE on
-- profile columns only, so a driver can never set their own plan or bonus.
-- The counter PATCH after a confirmed ride (daily_accepted_count,
-- daily_accepted_date, free_rides_used, bonus_rides_used) and the
-- referred_by_code PATCH hit the same grant wall.
--
-- This file is the server-side fix that was APPLIED to the Supabase project
-- (ouqjtqxevvexbqicsyca) on 13 Dec 2026 ~23:55 IST. It is kept in the source
-- tree as the record of that change and so a fresh project can be set up
-- identically. It is idempotent — safe to re-run.
--
-- Design: grant the columns the app legitimately writes, but neutralise
-- abuse with a guard trigger. When the writing role is `authenticated`
-- (i.e. the app, via PostgREST):
--   * INSERT: plan/counter/blocked/premium columns are FORCED to safe
--     defaults and timestamps to now(), whatever the client sent — a
--     modified client still cannot create itself a premium row.
--   * UPDATE: plan / bonus-available / blocked / premium columns are frozen
--     to their old values; free_rides_used, bonus_rides_used and
--     daily_accepted_count may only stay the same or increase by exactly 1
--     (daily count may reset to 0/1 when daily_accepted_date changes to a
--     new day) — counters can never be reset to regain free rides.
-- Admin / service-role / SQL-editor writes (current_user <> 'authenticated')
-- are untouched, so plan copying and manual activation keep working.
-- The app payload was also trimmed to granted profile columns only
-- (userUpsertPayload in SupabaseModels.kt) as defense-in-depth.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- Guard function: one function, BEFORE INSERT and BEFORE UPDATE triggers.
-- ----------------------------------------------------------------------------
create or replace function public.users_guard()
returns trigger
language plpgsql
as $$
begin
  -- Only app traffic (PostgREST role `authenticated`) is guarded.
  -- service_role / postgres (admin, SQL editor, webhooks) pass through.
  if current_user <> 'authenticated' then
    return new;
  end if;

  if tg_op = 'INSERT' then
    -- Force safe starting values, ignoring whatever the client sent.
    new.plan_tier             := 'FREE';
    new.plan_active           := false;
    new.plan_expires_at       := null;
    new.free_rides_used       := 0;
    new.bonus_rides_available := 0;
    new.bonus_rides_used      := 0;
    new.daily_accepted_count  := 0;
    new.daily_accepted_date   := null;
    new.blocked               := false;
    new.premium               := false;
    new.created_at            := now();
    new.updated_at            := now();
    return new;
  end if;

  -- UPDATE: freeze server-controlled columns to their old values.
  new.plan_tier             := old.plan_tier;
  new.plan_active           := old.plan_active;
  new.plan_expires_at       := old.plan_expires_at;
  new.bonus_rides_available := old.bonus_rides_available;
  new.blocked               := old.blocked;
  new.premium               := old.premium;
  new.created_at            := old.created_at;

  -- Counters: stay the same or increase by exactly 1 — never reset,
  -- never jump. (The app patches +1 after each confirmed accepted ride.)
  if new.free_rides_used is distinct from old.free_rides_used
     and new.free_rides_used is distinct from old.free_rides_used + 1 then
    new.free_rides_used := old.free_rides_used;
  end if;

  if new.bonus_rides_used is distinct from old.bonus_rides_used
     and new.bonus_rides_used is distinct from old.bonus_rides_used + 1 then
    new.bonus_rides_used := old.bonus_rides_used;
  end if;

  -- Daily count: +1 steps on the same day; may reset to 0/1 only when the
  -- date key changes to a new day.
  if new.daily_accepted_date is distinct from old.daily_accepted_date then
    if new.daily_accepted_count not in (0, 1) then
      new.daily_accepted_count := 1;
    end if;
  elsif new.daily_accepted_count is distinct from old.daily_accepted_count
     and new.daily_accepted_count is distinct from old.daily_accepted_count + 1 then
    new.daily_accepted_count := old.daily_accepted_count;
  end if;

  return new;
end;
$$;

drop trigger if exists users_guard_insert on public.users;
create trigger users_guard_insert
  before insert on public.users
  for each row execute function public.users_guard();

drop trigger if exists users_guard_update on public.users;
create trigger users_guard_update
  before update on public.users
  for each row execute function public.users_guard();

-- ----------------------------------------------------------------------------
-- Column grants for the columns the app writes. The guard trigger above is
-- what makes these safe: values are forced/clamped server-side.
-- (Profile-column grants from supabase-156.sql stay as they are.)
-- ----------------------------------------------------------------------------
grant insert (plan_tier, plan_active, free_rides_used, bonus_rides_available,
              bonus_rides_used, daily_accepted_count, daily_accepted_date,
              created_at, updated_at)
  on public.users to authenticated;

grant update (referred_by_code, daily_accepted_count, daily_accepted_date,
              free_rides_used, bonus_rides_used)
  on public.users to authenticated;

-- ============================================================================
-- AFTER RUNNING — quick checks
--   1. App login (Name + Mobile + City) -> row appears in public.users with
--      plan_tier 'FREE', counters 0; Recharge shows the real User ID.
--   2. As authenticated, UPDATE own row set plan_tier='PREMIUM_MONTH'
--      -> value stays 'FREE' (frozen by the guard).
--   3. As authenticated, UPDATE own row set free_rides_used = 0 after it
--      reached 7 -> value stays 7 (no free-ride reset).
-- ============================================================================
