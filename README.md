# Phone to Any Server

Android app (Kotlin + Jetpack Compose + Hilt + Room) that hosts FastAPI apps, static websites and Python 3.13 scripts directly on the phone using embedded Python (Chaquopy).

## Architecture
- `android/app/src/main/kotlin/dev/phonecloud/`
  - `ui/` - Compose screens (`PhoneCloudApp.kt`), `MainViewModel`, light/dark `Theme.kt`
  - `data/` - Room project DB, `ProjectRepository`, DataStore settings, `PythonBridge`
  - `worker/` + `Workers.kt` - 3 foreground-service worker slots, each in its own OS process (`:worker0-2`), with session deadline and health probing
- `engine/src/` - Python side: `hosting.py` (uvicorn + request guard: 60 req/s, 1 MiB body, static file filtering, `/_phone/health`), `projects.py` (safe ZIP import, project detection, env validation), `database.py` (bounded SQLite console, backup/restore, CSV)
- `templates/` - bundled starters: Pocket Notes API, Auth & Data Portal, Static Website, Python Script
- `postman/` - Postman collection (46 requests, 63 assertions) + generator script
- `tools/run_local.py` - run a template on the PC with the same guard used on the phone

## Build and install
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
