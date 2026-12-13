# Login fix — 12 Dec 2026 (v1.5.6 source, com.azvireon.rideassist)

> **Superseded for v1.5.7 (13 Dec 2026):** the Firebase anonymous sign-in and
> Firestore profile described below are replaced by Supabase Auth anonymous
> sign-in + PostgREST (`public.users`). The login screen itself is unchanged
> (Name + Mobile Number + City only). See `MIGRATION-13-DEC-2026.md`.

**Sk's change:** remove the Google login option. The login pages are now
Name + Mobile Number + City only — no Google sign-in, no email, no password.

## What changed (6 files only)

| File | Change |
|---|---|
| `ui/AuthScreen.kt` | Rewritten. The sign-in / create-account modes, email, password, confirm-password and referral-code fields, the "OR" divider and the "Sign in with Google" button are all gone. The screen now has exactly three fields — Name, Mobile Number, City — plus a Continue button (`strings.continueLabel`, localised). Logo, welcome text, support button, Terms/Privacy links and the "BY AZVIREON TECHNOLOGIES · v1.5.6" footer are unchanged. New signature: `AuthScreen(strings, onContinue, onOpenTerms, onOpenPrivacy)`. |
| `data/AuthHelper.kt` | Google code removed: `attemptAutoSignIn()`, `onGoogleSignInClicked()` and the `findActivity()` helper are gone, with all Google/Credential imports. New `ensureAnonymousSignIn()` signs in anonymously with Firebase when there is no current user. `signOutUser()` is unchanged (Firebase sign-out + clearing credential state). |
| `viewmodel/AzviViewModels.kt` | `signInWithGoogle()` replaced by `signInAnonymously()` (no Context, no cancel callback — anonymous sign-in has no user-facing UI to cancel). `initializeAccountProfile()` takes new optional `name` / `city` params and passes them to `ensureUserAccount()`. |
| `data/AzviRepository.kt` | `ensureUserAccount()` takes optional `name` / `city`. They are stored on account creation and updated (only when non-blank) on later launches, same pattern as email/mobile. |
| `data/FirestoreModels.kt` | `UserAccountDoc` gains `name` and `city` fields (both default `""`). |
| `MainActivity.kt` | Google auto-sign-in on launch removed (returning users are already covered by the `AuthStateListener` + the initial `Firebase.auth.currentUser` check). The AuthScreen call now passes `onContinue`, which stores the three typed values as pending hints and calls `signInAnonymously()`. `AuthenticatedAzviApp` takes `initialName` / `initialCity` instead of `initialReferral` (referral code is no longer collected at login); `initializeAccountProfile` receives them. No email is collected at login — `userEmail` is now always `""` (anonymous Firebase users have no email); no fake email is invented anywhere. |

## New login flow

1. Fresh install → login form: Name, Mobile Number, City + Continue.
2. Validation: Name 2+ characters; Mobile exactly 10 digits (spaces and a leading +91 / 91 / 0 are stripped first); City 2+ characters. Failures show an inline error under the form; nothing proceeds until all three pass.
3. On Continue: Firebase anonymous sign-in (if not already signed in), then the profile (name, mobile, city) is saved to Firestore `users/{uid}` via `ensureUserAccount()`; only then Home opens. If saving fails, the error is shown and the user stays on the login page.
4. Returning users (`Firebase.auth.currentUser != null`) go straight to Home — the login form is not shown again.
5. No OTP, no phone-auth, no email, no password.

## Deliberately NOT changed

- Version: versionCode **26** / versionName **"1.5.6"**; applicationId `com.azvireon.rideassist` — untouched.
- Add-on fare fix (effective fare = base + add-on) — untouched and still present.
- Ride-alert / confirmation-only accept flow, rules, Location Filter, plans, Refer & Earn, Settings, History — untouched.
- The `strings.signIn` / `strings.createAccount` keys in `LocalizedStrings.kt` are now unused by AuthScreen but were left in place — all languages must keep identical keys.

## How Sk builds the APK (Android Studio)

1. Unzip this zip (project files are at the zip root).
2. Android Studio → **Open** → the unzipped root folder (NOT `azvi-1.5/android` — this tree has no such path).
3. Let Gradle sync finish (Gradle **9.3.1**, SDK **36**).
4. **Build → Build App Bundle(s) / APK(s) → Build APK(s)** for a debug APK, or **Generate Signed App Bundle / APK → APK → release** with a NEW keystore he creates himself (keep it safe).
5. If the phone still has the old build installed, uninstall it first (different signature).
6. Test on a real phone: fresh install → fill Name / Mobile / City → Continue → Home opens; relaunch → straight in without the login form; Firestore `users/<uid>` should show `name`, `mobile`, `city`.

## Not verified on this VM

No Gradle build was attempted here, and no compile / on-device check was possible — Sk must sync in Android Studio and check on a real phone (step 6 above).
