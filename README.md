# Ojiuro — Android

Native Android port of **Ojiuro**, the ancient African Mancala-family strategy game.

- **Play in browser:** https://poseidon.org.uk/ojiuro-web/
- **Windows download:** https://poseidon.org.uk/ojiuro-v4.0/
- **Android APK:** https://poseidon.org.uk/ojiuro-mobile/Ojiuro.apk
- **itch.io:** https://gregjava.itch.io/ojiuro

## Features

- 2–4 players, human or AI (five difficulty tiers)
- Daily Puzzle, Weekly Challenge
- Online multiplayer with Elo ratings
- 7 languages: English, Français, Español, Hausa, Igbo, Yorùbá, Esan
- Move preview, hint, tutorial, replay
- Commentary audio (EN/FR/ES) — `res/raw/comm_*`

## Build in Android Studio

1. Unzip, then **File → Open** and choose the `OjiuroAndroid` folder.
2. Let Gradle sync (it downloads the Android tools the first time). Accept the prompt to create the Gradle wrapper or use the bundled Gradle if asked.
3. Plug in a phone with USB debugging on, or start an emulator, and press Run. **Android 8.0 (API 26) or newer.**
4. For the Play Store: **Build → Generate Signed App Bundle / APK**, and keep the signing key safe. Raise `versionCode` in `app/build.gradle` for every upload.

To create a signed release you need a `keystore.properties` at the repo root (copy `keystore.properties.example` and fill in `storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Never commit that file.

## The test APK

`Ojiuro-debug.apk` is signed with a throwaway debug key. Uninstall it before installing a properly signed build. It was built with different tools from Android Studio, so judge the final app by the Android Studio build.

## What is shared with the desktop game

- `app/src/main/java/ojiuro/` (not the `mobile` folder) is your game logic. When you change a rule or the AI on desktop, copy the same file here. A few lines differ: `List.of(...)` is written `Arrays.asList` / `Collections.emptyList` in `Board`, `DailyPuzzle` and `WeeklyChallenge`, because Android 8 has no `List.of`.
- `app/src/main/java/net/` is the networking, rewritten to use `HttpURLConnection`.
- `app/src/main/java/ojiuro/mobile/` is the Android screens.

## Server

Uses the same server as desktop (`net/ServerConfig.java`), so phone and computer players can share a room. No server or relay change is needed for Android. Keep `version.json`'s `min_client_version` no higher than `ojiuro/Version.java`.

## Screens

The menu button (or a swipe from the left edge) opens the drawer. Turn the phone for the landscape board; the phone's auto-rotate must be on.

## Sounds

The desktop game's pickup, drop, capture, error and victory sounds are in `app/src/main/res/raw`. Replace a file (same name, `.mp3`) to change a sound. `roundend.mp3` is the first 1.8 seconds of `victory.mp3`.

The `comm_*` files are the match commentary (English, French, Spanish) — see `ojiuro/mobile/Commentary.java`.

## Tutorial, replay, help

All in the drawer. Replay shows the current round's moves on a second board. "Report a bug" opens the player's mail app and includes the latest crash log, which is otherwise kept only on the phone.

## Online updates

Moves arrive through the Railway relay (`net/WebSocketTransport.java`); if the relay cannot be reached the app polls the server instead.

## Not in the Android app

The desktop's turn banner and winner animation, and "Check for updates" (Google Play updates installed apps).

## Before publishing on Google Play

- The project targets API 36. Let Android Studio install that SDK when asked.
- A signed app bundle and your own signing key.
- A web page where players can ask for their account to be deleted (Play asks for this as well as the button in the app), and the Data safety form.
- New personal developer accounts must first run a closed test with 12 testers for 14 days.

## Stack

- Android SDK 36, minSdk 26 (Android 8.0), Java 17
- Shared rules engine (`ojiuro/` package) mirrored from the desktop build
- Server: PHP 8 + SQLite (`poseidon.org.uk/ojiuro-api/`)
- WebSocket relay: Node.js on Railway (`ojiuro-ws-relay`)