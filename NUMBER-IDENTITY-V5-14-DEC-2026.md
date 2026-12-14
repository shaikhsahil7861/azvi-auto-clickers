# Azvi v5 — Number-Based Permanent Identity (14 Dec 2026)

v1.5.7 / versionCode 27 / com.azvireon.rideassist / Supabase-only.
Alert + Driver Confirm unchanged: Azvi alerts you, you confirm the ride;
the app never taps inside ride apps (zero tap/gesture call sites).

## Why
Profile data was not storing: the old login pipeline called RPCs with
non-existent argument names (404s) and fell back to direct inserts that
409'd. Identity was the anonymous auth uid, so a reinstall / dead session
meant a blank profile.

## Server contract (supabase-158, applied server-side separately)
- `POST /rest/v1/rpc/claim_mobile_identity` body `{p_mobile, p_name, p_city}`
  → canonical `public.users` row (all columns) plus
  `"_identity": {created, sources_merged, rides_moved, payments_moved}`.
  The RPC find-or-creates the row for the normalised 10-digit mobile,
  migrates plan/counters/child rows (rides/payments/referrals/
  location_filters) from any old auth uids to the current session uid,
  and stores name/mobile/city.
- Errors: `{ok:false, reason:'invalid_mobile'}` or
  `{ok:false, reason:'session_bound_to_other_number'}`.
- `POST /rest/v1/rpc/apply_referral` body `{p_code}` only.

## App flow now
1. Login (Name + Mobile + City, optional referral code): anonymous
   sign-in → `claim_mobile_identity` → account state from returned row.
   `session_bound_to_other_number` → sign out, fresh anonymous session,
   retry claim once. `invalid_mobile` → clear error, stay on login,
   entered values kept. Name/mobile/city persist in DataStore on success.
   Referral code (if entered) applies after the claim via
   `apply_referral {p_code}`; ok/reason shows on Home, never blocks login.
2. App start with stored mobile: re-claim (idempotent restore/refresh)
   before Home. No stored mobile → login screen; a blank profile is
   never inserted. Session refresh failure → fresh anonymous session +
   re-claim restores the same identity (no silent orphan).
3. Profile Save uses the same claim path; changing the number claims
   that number's identity. Failure shows inline on Profile, values kept.
4. `fetchUserRow` / `fetchLocationFilterRow` throw on HTTP errors —
   null means only "server confirmed no row".

## Plan mapping
Legacy `plan_tier 'normal'/'premium'`, `premium` + `premium_until`,
`plan` + `plan_expiry`, and new `NORMAL_DAY…PREMIUM_MONTH` / `FREE` all
normalise in `userAccountFromRow` to one tier + effective expiry.
Generic `NORMAL` (30/day) / `PREMIUM` (unlimited) represent legacy rows
whose duration was never stored; UI shows no invented price for them.

## Location filter fixes
- L1: `locationFilter.enabled` is the single source of truth (evaluator
  gate, Ride Filters switch + summary, Location Filter screen).
  `zoneFilterEnabled` is a legacy mirror only, ignored by enforcement.
- L2: custom-area check stands alone — custom-only filters enforce.
- L3: preferred/blocked/custom names also match the full raw card text
  (case-insensitive), so unlabelled address lines enforce. Blocked beats
  preferred; preferred is pickup-side, raw-text match accepted when the
  pickup side is unknown. Cards with no readable location text are
  never hidden.
- Config caches in DataStore (offline/cold-start fallback, coordinator
  seeded from cache); fetch errors keep last-known; a failed save stays
  local + pending, retries on poll, never silently reverts. Privacy
  copy corrected: preferences sync to the Azvi account (Supabase).

## Add-on fare fixes (effective fare still judges rules)
- A1 total-shown cards (₹100 + ₹10 add-on, total ₹110) → effective 110.
- A2 label-on-own-line (`Add-on` / `₹10` / `Fare ₹45`) keeps add-on.
- A3 vocabulary: bonus, incentive, additional, added, surge, अतिरिक्त.
- A4 `₹45 plus ₹10` → base 45, add-on 10 (plus is label-before-amount).
- A5 `₹45 + ₹10 add-on 2.6 km` → add-on 10, trip 2.6 km (km not swallowed).
- Reference case unchanged: ₹45 + ₹10 / 2.6 km = ₹55, 21.2/km, passes.
- History headline + post-accept banner show effective fare with
  base + add-on breakdown.

## Tests
`AzviV5Tests` covers claim parsing (row + `_identity`, error reasons),
referral payload/result, plan mapping normal/premium/FREE, evaluate()
location cases (L1/L2/L3), location cache round-trip, and fare cases
A1/A2/A3/A4/A5 + reference. Full Gradle build is CI-only
(AGP 9.1.1 / SDK 36); see delivery report for what ran locally.
