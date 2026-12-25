# Phone to Any Server

[![Website](https://img.shields.io/badge/website-live-5D7FFF)](https://shreeyanshjanu.github.io/Phone_To_Any_Server/)
[![Download APK](https://img.shields.io/badge/download-APK-70EFBC)](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest)

**Live site:** https://shreeyanshjanu.github.io/Phone_To_Any_Server/ (हिंदी: https://shreeyanshjanu.github.io/Phone_To_Any_Server/?lang=hi)
**Download the app:** [latest APK](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest/download/PhoneToAnyServer-0.1.0-debug.apk) (Android 9+)

Android app (Kotlin + Jetpack Compose + Hilt + Room) that hosts FastAPI apps, static websites and Python 3.13 scripts directly on the phone using embedded Python (Chaquopy).


## Getting started

### Prerequisites
- Git
- JDK 21 (Android Studio's bundled JBR works)
- Android SDK with platform 36 (install via Android Studio)
- Python 3.13 (used at build time by Chaquopy)
- Node.js 18+ (optional, for running the Postman tests with Newman)
- An Android 9+ phone with USB debugging enabled (optional, for device testing)

### 1. Clone
```
git clone https://github.com/Shreeyanshjanu/Phone_To_Any_Server.git
cd Phone_To_Any_Server
```

### 2. Python build environment
Windows:
```
python -m venv .venv
.venv\Scripts\pip install -r engine\requirements.txt
```
macOS / Linux:
```
python3 -m venv .venv
.venv/bin/pip install -r engine/requirements.txt
```

### 3. Point Gradle at your Android SDK
Create `local.properties` in the project root (it is git-ignored):
```
sdk.dir=C\:/Users/<you>/AppData/Local/Android/Sdk
```
On macOS/Linux use e.g. `sdk.dir=/Users/<you>/Library/Android/sdk`.

### 4. Build and test
Windows:
```
gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug -PbuildPython=.venv\Scripts\python.exe
```
macOS / Linux:
```
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug -PbuildPython=.venv/bin/python
```
The APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.

### 5. Install on a phone
Enable Developer options and USB debugging, connect the phone, accept the "Allow USB debugging" prompt, then:
```
adb devices
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
Or skip building and install the [prebuilt APK](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest).

### 6. Use it
1. Tap **+** and pick a template (Pocket Notes API, Auth & Data Portal, Static Website, Python Script) or import a `.zip`, `.py` or `.html`.
2. Tap **Run**. The app shows a loopback URL and, with LAN enabled in Settings, a Wi-Fi URL other devices can open.
3. Use the **Files**, **Logs**, **Database** and **Env** tabs to edit code, watch output, query SQLite and set `APP_*` variables.
4. **Database > Export all data (ZIP)** downloads every schema and every row in one file.

## Architecture
- `android/app/src/main/kotlin/dev/phonecloud/`
  - `ui/` - Compose screens (`PhoneCloudApp.kt`), `MainViewModel`, light/dark `Theme.kt`
  - `data/` - Room project DB, `ProjectRepository`, DataStore settings, `PythonBridge`
  - `worker/` + `Workers.kt` - 3 foreground-service worker slots, each in its own OS process (`:worker0-2`), with session deadline and health probing
- `engine/src/` - Python side: `hosting.py` (uvicorn + request guard: 60 req/s, 1 MiB body, static file filtering, `/_phone/health`), `projects.py` (safe ZIP import, project detection, env validation), `database.py` (bounded SQLite console, backup/restore, CSV)
- `templates/` - bundled starters: Pocket Notes API, Auth & Data Portal, Static Website, Python Script
- `postman/` - Postman collection (46 requests, 63 assertions) + generator script
- `tools/run_local.py` - run a template on the PC with the same guard used on the phone

## Build and install (quick reference)
```
gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug -PbuildPython=<path>\.venv\Scripts\python.exe
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
Requires JDK 21, Android SDK 36, Python 3.13 on the build machine.

## API testing
Local:
```
.venv\Scripts\python.exe tools\run_local.py api 8001
.venv\Scripts\python.exe tools\run_local.py portal 8002
npx newman run postman\PhoneToAnyServer.postman_collection.json
```
On the phone: start a project, then `adb forward tcp:9001 tcp:<port shown in app>` and run with `--env-var notesUrl=http://127.0.0.1:9001` (or `portalUrl`). Import the same collection into Postman to use it interactively.

## Database
Each project gets a private SQLite file (`PHONE_DB` env var) under the app's internal storage. No external database or credentials needed.

## Website
The project site lives in `docs/` and is served by GitHub Pages from the `docs` folder of the default branch.
