# Azvi Auto Clicker v1.5.7 — Firebase → Supabase migration (13 Dec 2026)

Version: **1.5.7 (versionCode 27)**. Base: v1.5.6 login-fix source (`azvi-v156-pkg-source`).
**Source only — no APK was built, downloaded, or handed over in this migration.**

## What changed

| Area | Before (v1.5.6) | After (v1.5.7) |
|---|---|---|
| Sign-in | Firebase anonymous sign-in | Supabase Auth anonymous sign-in: `POST /auth/v1/signup` with an **empty JSON body `{}`** (verified against Supabase docs, 13 Dec 2026). Returns `access_token` + `refresh_token` + `user.id`. Refresh: `POST /auth/v1/token?grant_type=refresh_token`. |
| User id | Firebase uid | Supabase auth uid (`auth.uid()`); `public.users.id` = auth uid |
| Profile / plans / rides / referrals / location filter | Firestore (`users/{uid}`, subcollections) + live listeners | Supabase Postgres via PostgREST (`public.users`, `public.rides`, `public.referrals`, `public.location_filters`, `public.payments`) — plain OkHttp, no new SDK |
| Payments | (website Razorpay; UTR handled manually) | `public.payments` table added: UTR + plan + amount, status starts `pending`; activation stays a backend step after verification |
| Session | Firebase SDK kept the user signed in | Access + refresh token stored in private `SharedPreferences` (`supabase_auth`); expired tokens refresh automatically; returning drivers go straight to Home |
| Dependencies | Firebase BOM, `firebase-auth`, `firebase-firestore`, google-services plugin, `google-services.json`, `androidx.credentials` + `googleid` (Google sign-in leftovers) | All removed. Kept: Secrets Gradle plugin + `.env` mechanism (now for `SUPABASE_URL` / `SUPABASE_ANON_KEY`) |

### Files changed / added / removed

**Added**
- `app/src/main/java/com/example/data/SupabaseAuth.kt` — GoTrue anonymous sign-in, token refresh, session store, pure session-parse helpers
- `app/src/main/java/com/example/data/SupabaseModels.kt` — PostgREST models (same type names as before: `UserAccountDoc`, `AcceptedRideDoc`, `ReferralRecordDoc`), a tiny pure-Kotlin JSON encoder/decoder (`JsonLite`), and pure payload/row-mapping functions
- `app/src/main/java/com/example/data/SupabaseErrorHelper.kt` — replaces the Firestore error helper
- `app/src/test/java/com/example/SupabaseMigrationTests.kt` — 21 new unit tests, no network
- `supabase-156.sql` — the SQL Sk runs in the Supabase dashboard (PART 0 checks, tables, RLS + admin policies, RPC definitions)
- `MIGRATION-13-DEC-2026.md` — this file

**Changed**
- `app/src/main/java/com/example/data/SupabaseBridge.kt` — rewritten: single PostgREST gateway; **every call now sends the real user JWT** as `Authorization: Bearer <access_token>` (this closes the old gap where RPCs were called with an empty token); 401 → refresh once → retry; RPC pipeline (`app_hello` → `set_profile` → `apply_referral`) kept, with direct-insert fallbacks
- `app/src/main/java/com/example/data/AzviRepository.kt` — rewritten on Supabase; same public API for the ViewModel
- `app/src/main/java/com/example/data/AuthHelper.kt` — Supabase anonymous sign-in / sign-out (no `CredentialManager`, no Google)
- `app/src/main/java/com/example/viewmodel/AzviViewModels.kt` — Supabase sign-in (needs `Context` for the session store), real-JWT sync call, `refreshAccount()` added, Firestore error handling removed
- `app/src/main/java/com/example/MainActivity.kt` — session from stored Supabase uid; repository built from `BuildConfig.SUPABASE_URL` / `SUPABASE_ANON_KEY`; **re-fetch on Home resume**
- `app/src/main/java/com/example/ui/AuthScreen.kt` — comment only (login flow unchanged)
- `app/build.gradle.kts` — versionCode 27, versionName `1.5.7`; Firebase + google-services + credentials + googleid dependencies removed
- `gradle/libs.versions.toml`, `build.gradle.kts`, `gradle.properties` — Firebase / google-services entries removed
- `.env.example` — `SUPABASE_URL` / `SUPABASE_ANON_KEY` **placeholders only** (no real key exists in this tree)
- `README.md`, `LOGIN-FIX-12-DEC-2026.md` — short pointer notes to this file

**Removed**
- `app/google-services.json`, `firebase.json`, `firebase-blueprint.json`, `firestore.rules`, `firestore.test.js`, `app/src/main/res/values/firebase_applet_config.xml`
- `app/src/main/java/com/example/data/FirestoreModels.kt`, `app/src/main/java/com/example/data/FirestoreErrorHelper.kt`

## Polling instead of realtime — stated plainly

**There are no realtime listeners in v1.5.7.** Firestore `snapshots()` are gone and
no `supabase-kt` Realtime was added (it was not verified to compile here).
Instead the app uses **short polling**:

- Every `observe*` flow re-fetches immediately, then every **30 seconds** while the screen is open.
- `requestRefresh()` forces an immediate re-fetch; it is called on **Home resume** (`LifecycleEventEffect(ON_RESUME)`) and from the Recharge retry.
- Consequence: a plan activated on the website appears in the app within ~30 s at most (usually at once, when Home resumes). That is the known trade-off of this build.

## What did NOT change (kept exactly)

- Login: **Name + Mobile Number + City only** — no Google, no email/password, no OTP.
- Plans: Normal ₹9/day, ₹49/week, ₹149/month (30 rides/day); Premium ₹15/day, ₹75/week, ₹200/month (unlimited); **7 free rides**.
- Refer & Earn: **3 free rides each side** (recorded as `PENDING` until the backend verifies and credits them).
- History: **only Rapido-confirmed rides** — a ride is recorded only after the driver taps Confirm on the alert; missed offers are never inserted.
- **Confirmation-only acceptance**: alert + driver-confirmed tap only. No automatic acceptance, no 0 ms auto-tap, no wording promising automatic acceptance — anywhere in code, UI, or docs.
- 12 languages, location filter, inDrive toggle.

## Setup steps Sk must do himself (in the Supabase dashboard)

1. **Enable anonymous sign-ins** — Dashboard → Authentication → Sign In / Providers → turn **ON "Anonymous sign-ins"**. Without this, login fails with HTTP 422 `anonymous_provider_disabled`. (This is NOT on by default — do not assume it is.)
2. **Run `supabase-156.sql`** in Dashboard → SQL Editor (PART 0 read-only checks first, then PART 1 → PART 2 → PART 3; idempotent, safe to re-run). It creates all six tables (`users`, `referrals`, `rides`, `location_filters`, `payments`, `downloads`), enables RLS (own rows only; drivers can never write plan columns), adds admin read-all policies (gated on `app_metadata.is_admin`), and DEFINES the RPCs `app_hello` / `set_profile` / `apply_referral` (the referral RPC credits +3 bonus rides to both sides, idempotently).
3. **Check the RPCs key on `auth.uid()`** — `app_hello` / `set_profile` / `apply_referral` must tie the row to `auth.uid()`, not only to the device id (see the note at the end of `supabase-156.sql` and PART 0 of `supabase-155.sql`). If they key on device id only, a driver on a second phone gets a second row.
4. **Put the real values in `.env`** — copy `.env.example` to `.env` and replace the placeholders with the real values from Project Settings → API (`SUPABASE_URL=https://ouqjtqxevvexbqicsyca.supabase.co`, `SUPABASE_ANON_KEY=<real anon key>`). Never use the `service_role` key in the app. The placeholders in this tree are not real keys.
5. **Backend note (unchanged from before):** plan activation after a website/Razorpay payment, UTR approval, and the +3/+3 referral bonus credit are backend steps — the app only records the UTR/referral as `pending`/`PENDING`.
6. **Firebase console (optional clean-up):** the old Firebase project is no longer used by the app. Do not delete it until the data migration below is decided.

## Known limits

- **Existing users' plans are NOT auto-migrated.** Plans, free-ride counts, and history currently live in Firestore; after this update the app reads **Supabase only**. A driver who updates will start with a fresh Supabase profile (7 free rides) unless their Firestore plan is copied into `public.users` first (a one-time backend/script copy — not part of this source change). Tell drivers before rolling the update out.
- **No multi-table transaction** for "record ride + update counters": PostgREST does two sequential calls. If the second fails, the ride row still exists and the counters catch up on the next confirmed ride / refresh.
- **Polling delay:** plan activation can take up to ~30 s to appear (see above).
- **Anonymous users are permanent rows** in `auth.users` — every install creates one. That is how Supabase anonymous sign-in works; the dashboard Security Advisor flags it (lint 0012).
- **Not verified on a real phone / no APK built here.** Build in Android Studio with a `.env` containing the real Supabase values, then test: fresh install → Name/Mobile/City → Continue → Home; relaunch → straight in; `public.users` shows the new row; a confirmed ride appears in History; a website plan activation appears within ~30 s.
- The old Firebase login fix notes in `LOGIN-FIX-12-DEC-2026.md` describe v1.5.6 and are superseded by this file for v1.5.7.

## Fix after the first CI build (13 Dec 2026, ~17:20 IST)
- CI run 49105260480 (build #6) **FAILED** at `:app:compileDebugKotlin`: `HistoryScreen.kt:127` — `Unresolved reference 'toDate' on receiver of type 'String'`. One Firestore leftover: `confirmedAt` is now a Supabase ISO-8601 string, not a Firestore Timestamp, so `.toDate()` no longer exists.
- Fix: `HistoryScreen.kt` now parses the ISO string with `SimpleDateFormat` (patterns `...SSSXXX` / `...XXX` — `XXX`, not `X`, because `X` drops the minutes of a `+05:30` offset; 6-digit fractions are trimmed to milliseconds first). Unparseable value falls back to the raw string; blank/null still shows "Just now". Verified against sample timestamps in a standalone Java harness (UTC, Z, +05:30, 6-digit fraction, garbage).
- This was the only `toDate` / `Timestamp` reference left in the source. After pushing this file, CI re-runs automatically; a green run produces the `azvi-debug-apk` artifact.
