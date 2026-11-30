# RideConnect Android App

**RideConnect** is a real-time group ride tracker and navigation Android app built with **Kotlin**, **Jetpack Compose**, **Mapbox Maps SDK v11**, and **Firebase**. Designed for motorcycle and cycling squads to plan pit stops, stay synced on the road, and navigate safely together.

## Key Features

- **3D Mapbox v11 Live Navigation**: Tilted 3D cockpit camera perspective (`pitch: 52°`), heading-up orientation, free-pan/scale gesture detection, and an animated floating `"FOCUS RIDER"` / `"BACK TO ME"` re-centering button.
- **Turn-by-Turn Navigation Banner**: Google-Maps-style top cockpit banner displaying the upcoming maneuver icon, countdown distance, and road instruction.
- **Rider Cockpit HUD**: Live digital speedometer gauge (`KM/H`) with speed-reactive color rings, ETA + arrival clock, road distance remaining, and elapsed ride timer.
- **Dual-Layer Route Display**: High-contrast Google-Maps-style navigation polyline (`#0D47A1` navy casing + `#2979FF` electric blue core).
- **Multi-Stop Waypoints & Smart Arrival Detection**:
  - Leaders can add multiple sequential stops with purpose tags (`⛽ Fuel`, `☕ Break`, `🍽️ Lunch`, `🥞 Breakfast`, `📍 Regroup`, `📸 Photo`) or custom names.
  - Automatically detects arrival within 80 meters, switches the pin to a green checkmark (`✓`), notifies the squad via Firebase, shows a celebration banner, and auto-reroutes toward the next stop.
- **Rider Map Labels & Tap-to-Locate**:
  - Live labels under each bike (`YOU`, `👑 <Leader>`, `<Rider>`, or `🚨 SOS`).
  - Tap any rider in the **Rider Status** sheet to smoothly fly the camera directly to them and follow their movement.
- **Efficient Delta Sync & Safety**:
  - Powered by Firebase Realtime Database `ChildEventListener` for low-bandwidth delta updates, foreground GPS tracking (`RideTrackingService`), group chat, deep-link ride joins, and one-tap **Emergency SOS** alerts.

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose, Material 3, StateFlow & Coroutines
- **Maps & Routing**: Mapbox Maps SDK v11, Mapbox Directions API (with OSRM fallback), Photon / Google Places search
- **Backend & Persistence**: Firebase Authentication, Firebase Realtime Database (`ChildEventListener`), Firebase Storage, Room local database, Firebase Crashlytics
- **Architecture**: MVVM + Foreground Location Service

## Project structure

- `android_app/`: Android (Kotlin + Jetpack Compose) application source.
- `stitch_rideconnect_group_tracker/`: exported design HTML screens.

## Local setup

1. Open `android_app/` in Android Studio.
2. Configure Firebase for Android:
   - Add your package `com.rideconnect.app`.
   - Download `google-services.json` and place it at `android_app/app/google-services.json`.
3. Configure Mapbox & API secrets:
   - Copy `android_app/secrets.properties.example` to `android_app/secrets.properties` (gitignored).
   - Set `MAPBOX_ACCESS_TOKEN` (your `pk...` public token) and `MAPBOX_DOWNLOADS_TOKEN` (your `sk...` secret downloads token with `DOWNLOADS:READ`) inside `android_app/secrets.properties`.
4. Place search & routing:
   - Place search uses Photon / Google Places.
   - Live turn-by-turn routing uses Mapbox Directions API with public OSRM server fallback.
5. Sync Gradle files in Android Studio.

## Security checklist before launch

- Ensure `.gitignore` keeps `google-services.json`, `secrets.properties`, and keystore files out of git.
- Never hardcode `sk.` or `pk.` Mapbox tokens in `gradle.properties`, `settings.gradle.kts`, or Kotlin source files.
- Deploy strict Firebase Realtime Database & Storage rules:
  - Realtime Database rules: `android_app/firebase.database.rules.json`
  - Storage rules: `android_app/storage.rules`
- In Firebase Console or via Firebase CLI (`firebase deploy --only database,storage`), deploy the rules.

## Notes

- The app uses Mapbox Maps SDK v11 for rich vector map rendering, 3D camera tilting, and dynamic symbol layers.
- Do not hardcode secret tokens in public repositories; always keep them in `secrets.properties` or environment variables.

## Launch checklist

### 1. Secrets and config

- Confirm `android_app/app/google-services.json` matches the Firebase project you will ship.

### 2. Firebase deployment

- Deploy Realtime Database rules from `android_app/firebase.database.rules.json` and Storage rules from `android_app/storage.rules`.
- Confirm the deployed RTDB rules include the complete secure ride structure:
  - `rides/{rideId}/meta` (private rides restricted to owner/members/invitees; `waypoints` writable by members)
  - `rides/{rideId}/members` (supports public ride self-join & private invite-only join)
  - `rides/{rideId}/invites`
  - `rides/{rideId}/riders`
  - `rides/{rideId}/chat`
  - `userInvites/{uid}/{rideId}`
  - `emailIndex`
- Confirm users can only read/write their own profile data (`users/{uid}`).

### 3. Multi-account app testing

Use at least 2 real Firebase accounts.

- Account A logs in and starts a ride.
- Account A invites Account B by email.
- Account B logs in and joins using the ride id.
- Confirm Account B can join only when invited (for private rides) or with the ride id (for public rides).
- Confirm a non-invited account is rejected from private rides.
- Confirm both riders appear on the map.
- Confirm pending invites show readable labels instead of raw UIDs.
- Confirm SOS is disabled until a ride is active.
- Confirm SOS updates the active rider state when triggered.
- Confirm returning signed-in users go directly to the main app instead of login.

### 4. Failure-path testing

- Deny location permission and verify the app remains usable.
- Turn network off and verify login / join / start ride failures are understandable.
- Try password reset from the login screen.
- Try logout from settings and confirm the next app open requires login.
- Try starting a ride with an unknown invite email and confirm the error is clear.

### 5. Release build prep

- Increase `versionCode` and `versionName` in `android_app/app/build.gradle.kts`.
- Create and store a release keystore safely.
- Build an `AAB` release artifact from Android Studio.
- Test the release build, not only the debug APK.
- Review app name, icons, screenshots, and privacy copy before publishing.

### 6. Store readiness

- Add a privacy policy, especially because the app handles live location.
- Prepare Play Store listing text and screenshots.
- Document what ride/location data is stored and who can access it.
- Decide whether background tracking is needed before launch; if yes, add the required service/permission flow before release.
