# ALERT + DRIVER CONFIRM MODE — v1.5.7 source v4 (14 Dec 2026)

**Azvi alerts you. You confirm the ride.**

## Goal

Alert the driver instantly when an eligible ride offer appears, so no
good ride is missed. The driver always makes the final tap himself.
The app must NEVER tap Accept or any button inside Rapido/Ola/Uber
(or Bharat Taxi/Porter/inDrive).

## How it works

1. **Offer detection (read-only)** — `AzviAccessibilityService` reads
   visible text on enabled ride-app screens and parses fare, trip
   distance and pickup distance (`RideOfferParser`). Reading only:
   no clicking, no tapping, no gestures in the ride app. The service
   contains no click/gesture/node-action code at all, and
   `azvi_accessibility_config.xml` sets `canPerformGestures="false"`.
   Banking/UPI/payment screens are never read.
2. **Rules engine** — defaults: min fare **Rs 40**, min **Rs 20/km**,
   max pickup **1.5 km** (driver-editable in Ride Filters). An offer
   that fails the rules stays silent: no alert, no count.
3. **Full-screen alert** (only when rules pass) — loud alarm sound +
   strong vibration + screen wake (sound/vibration toggles in
   Settings), fare / Rs-per-km / pickup distance / drop area in very
   large text, **CONFIRM** (green) and **SKIP** (grey) big buttons.
   The alert auto-dismisses when the offer expires or is taken
   (screen-expiry + 30 s hard timeout). Without overlay permission,
   the same full-screen alert shows in-app as a fallback.
4. **Driver confirm** — CONFIRM only brings the ride app to the
   foreground (`RideAppLauncher`, launcher intent) so the driver taps
   Accept himself. SKIP dismisses the alert and monitoring resumes.
5. **History + counting** — a ride enters History and the daily
   counter ONLY after the ride app's accepted-trip screen is detected
   (read-only text heuristics in `domain/AcceptedRideDetection.kt`)
   following the driver's own Accept tap, within a 2-minute window,
   exactly once per offer (dedupe by offer id). Missed/skipped/expired
   offers never appear in History. Honest limit: detection is
   text-based; if a platform words its accepted screen differently,
   the ride is not logged rather than guessed. Rides accepted without
   tapping CONFIRM on the Azvi alert are not logged (no offer data).
6. **Limits + settings** — Normal plan: 30 confirmed rides/day.
   Premium: unlimited. Settings: rules (Ride Filters), alert sound,
   alert vibration, platform toggles Rapido/Ola/Uber/Bharat
   Taxi/Porter/inDrive (Rapido ON by default, others OFF).
7. **Safety** — no automated tapping anywhere, no hidden overlay
   trickery, in-app text: "Azvi alerts you. You confirm the ride."
   (Home, Settings, alert; English exact, Hindi/Marathi translated,
   other languages inherit English).

## Removed in v4 (was v3)

- `performDriverConfirmedAcceptTap` and every programmatic tap in ride
  apps (cached Accept node click, bounds tap, gesture dispatch).
- Teach Accept screen/settings/persistence and its tap fallback.
- Accept-speed / jitter / Safe-Mode remnants (already removed in v3;
  verified absent).
- History-on-tap-performed recording; replaced by
  History-on-accepted-state-detected.

## Platforms

Toggles + package mapping for all six platforms. Offer parsing is one
generic text parser applied to whichever enabled platform is on
screen — there are no per-platform screen templates, and no platform's
live offer screen has been verified on a device yet.

Package ids: Rapido `com.rapido.rider`, Ola driver
`com.olacabs.oladriver` (+ customer), Uber driver `com.ubercab.driver`,
inDrive `sinet.startup.inDriver` — well-known ids. Porter driver
`in.theporter.android.driverapp` (+ customer `com.porter.android`) —
best-known id. Bharat Taxi `com.bharattaxi.driver` — assumed id,
unverified; if the real package differs, detection/launch for Bharat
Taxi will not trigger until corrected.
