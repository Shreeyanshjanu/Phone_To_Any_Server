<div align="center">

# ☁️ Phone to Any Server

**Turn your Android phone into a pocket server.**
Run FastAPI backends, static websites and Python 3.13 scripts directly on Android, each with its own private SQLite database.

[![Release](https://img.shields.io/github/v/release/Shreeyanshjanu/Phone_To_Any_Server?color=214AE8&label=release)](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest)
[![Website](https://img.shields.io/badge/website-live-5D7FFF)](https://shreeyanshjanu.github.io/Phone_To_Any_Server/)
[![हिंदी](https://img.shields.io/badge/वेबसाइट-हिंदी-70EFBC)](https://shreeyanshjanu.github.io/Phone_To_Any_Server/?lang=hi)
![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Python](https://img.shields.io/badge/Python-3.13-3776AB?logo=python&logoColor=white)
![Postman](https://img.shields.io/badge/Postman-63%2F63%20passing-FF6C37?logo=postman&logoColor=white)

[**⬇ Download APK**](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest/download/PhoneToAnyServer-1.0.0.apk) · [**🌐 Website**](https://shreeyanshjanu.github.io/Phone_To_Any_Server/) · [**🇮🇳 हिंदी**](https://shreeyanshjanu.github.io/Phone_To_Any_Server/?lang=hi) · [**📦 Releases**](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases)

</div>

---

## 📑 Contents

- [Quick start (just install the app)](#-quick-start-just-install-the-app)
- [Features](#-features)
- [Build from source](#-build-from-source)
- [Using the app](#-using-the-app)
- [Bundled templates and APIs](#-bundled-templates-and-apis)
- [Testing with Postman](#-testing-with-postman)
- [Architecture](#-architecture)
- [Project structure](#-project-structure)
- [Troubleshooting](#-troubleshooting)
- [Roadmap](#-roadmap)

---

## 🚀 Quick start (just install the app)

> No build tools needed. This takes about 2 minutes.

1. On your Android phone (Android 9 or newer), open the **[latest release](https://github.com/Shreeyanshjanu/Phone_To_Any_Server/releases/latest)**.
2. Download **`PhoneToAnyServer-1.0.0.apk`**.
3. Open the file. If Android asks, allow **Install unknown apps** for your browser or file manager.
4. Launch **Phone to Any Server**, tap **+**, pick **Pocket Notes API** and tap **Start worker**.
5. Tap **Open** or **/docs** to see your API running on your phone. 🎉

<details>
<summary><b>💻 Prefer installing from a computer over USB?</b></summary>

```bash
# Enable Developer options → USB debugging on the phone, connect it, accept the prompt
adb devices
adb install -r PhoneToAnyServer-1.0.0.apk
```
</details>

---

## ✨ Features

| | Feature | What it does |
|---|---|---|
| ⚡ | **FastAPI on device** | Uvicorn serves your app with interactive `/docs`, a health check, a 60 req/s limit and a 1 MiB body limit |
| 🧱 | **3 isolated workers** | Run up to three projects at once, each in its own Android process (`:worker0`–`:worker2`) with an auto-stop timer |
| 🌐 | **Static websites** | Serve any `index.html` site; `.py`, `.db` and hidden files are never served |
| 🐍 | **Python scripts** | Run background Python 3.13 tasks with live logs |
| 🗄️ | **Private SQLite per project** | Query console, schema view, backup/restore, CSV import/export |
| 📦 | **Export all data** | One tap creates a ZIP with every schema, every row (CSV), a restorable `dump.sql` and a `manifest.json` |
| 📁 | **Import and edit** | Import a `.zip`, `.py` or `.html`, edit files in the app, set `APP_*` environment variables |
| 📶 | **LAN sharing** | Optional Wi-Fi URL so other devices on your network can open your server |
| 🛡️ | **Safe by default** | ZIP path checks, blocked `ATTACH`/`PRAGMA`, secrets hidden in logs, loopback-only unless you enable LAN |
| 🌗 | **Light and dark themes** | Follows your phone's system theme |

---

## 🛠 Build from source

### Prerequisites

| Tool | Version | Notes |
|---|---|---|
| Git | any | |
| JDK | **21** | Android Studio's bundled JBR works |
| Android SDK | platform **36** | Install with Android Studio's SDK Manager |
| Python | **3.13** | Used at build time by Chaquopy |
| Node.js | 18+ | *Optional*, only for Postman/Newman tests |
| Android phone | 9+ | *Optional*, with USB debugging enabled |

### Step 1: Clone

```bash
git clone https://github.com/Shreeyanshjanu/Phone_To_Any_Server.git
cd Phone_To_Any_Server
```

### Step 2: Create the Python build environment

<details open>
<summary><b>🪟 Windows (PowerShell)</b></summary>

```powershell
python -m venv .venv
.venv\Scripts\pip install -r engine\requirements.txt
```
</details>

<details>
<summary><b>🍎 macOS / 🐧 Linux</b></summary>

```bash
python3 -m venv .venv
.venv/bin/pip install -r engine/requirements.txt
```
</details>

### Step 3: Tell Gradle where your Android SDK is

Create a file named `local.properties` in the project root. It is git-ignored, so it never gets committed.

<details open>
<summary><b>🪟 Windows</b></summary>

```properties
sdk.dir=C\:/Users/<your-user>/AppData/Local/Android/Sdk
```
> The `\:` escape is required on Windows.
</details>

<details>
<summary><b>🍎 macOS / 🐧 Linux</b></summary>

```properties
# macOS
sdk.dir=/Users/<your-user>/Library/Android/sdk
# Linux
sdk.dir=/home/<your-user>/Android/Sdk
```
</details>

### Step 4: Build, test and lint

<details open>
<summary><b>🪟 Windows</b></summary>

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug -PbuildPython=.venv\Scripts\python.exe
```
</details>

<details>
<summary><b>🍎 macOS / 🐧 Linux</b></summary>

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug -PbuildPython=.venv/bin/python
```
</details>

✅ The APK is created at `android/app/build/outputs/apk/debug/app-debug.apk`.

### Step 5: Install on your phone

```bash
adb devices                       # your phone should show as "device"
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.phonecloud/.MainActivity
```

---

## 📱 Using the app

```mermaid
flowchart LR
    A[Tap +] --> B{Template or import}
    B -->|Template| C[Pocket Notes / Portal / Site / Script]
    B -->|Import| D[.zip / .py / .html]
    C --> E[Start worker]
    D --> E
    E --> F[Open URL or /docs]
    E --> G[Logs tab]
    E --> H[Database tab]
    H --> I[Export all data ZIP]
```

1. **Create:** tap **+** and choose a template, or import your own `.zip`, `.py` or `.html`.
2. **Run:** tap **Run** or **Start worker**. You get a **loopback URL** (`http://127.0.0.1:<port>`) and, with LAN enabled in ⚙️ Settings, a **Wi-Fi URL** other devices can open.
3. **Edit:** the **Files** tab lets you open, change and create files. The project is re-inspected when you save.
4. **Watch:** the **Logs** tab shows `stdout`, errors and every request (`GET /notes · 200`).
5. **Data:** the **Database** tab runs single SQL statements, shows the schema, makes backups and imports/exports CSV.
6. **Export everything:** **Database → Export all data (ZIP)** saves all schemas and rows in one file.
7. **Configure:** the **Env** tab sets `APP_NAME=value` variables, which are hidden in logs.

<details>
<summary><b>📦 What's inside the "Export all data" ZIP?</b></summary>

| File | Contents |
|---|---|
| `schema.sql` | `CREATE` statements for every table, index, view and trigger |
| `dump.sql` | Full restorable dump: `sqlite3 new.db < dump.sql` |
| `tables/<name>.csv` | Every row of every table (BLOBs as hex, NULL as empty) |
| `manifest.json` | Table list, columns, row counts, export time |
| `README.txt` | Short guide to the files |

The export streams rows and is capped at 512 MiB uncompressed, so large databases don't crash the app.
</details>

---

## 🧩 Bundled templates and APIs

<details>
<summary><b>📝 Pocket Notes API</b>: FastAPI + SQLite CRUD</summary>

| Method | Path | Description | Success | Errors |
|---|---|---|---|---|
| `GET` | `/` | Welcome message and project name | 200 | |
| `GET` | `/notes?q=&limit=&offset=` | List notes (pinned first), search, paginate | 200 | 422 |
| `POST` | `/notes` | Create `{ "text": "...", "pinned": false }` | 201 | 422 |
| `GET` | `/notes/{id}` | Get one note | 200 | 404, 422 |
| `PATCH` | `/notes/{id}` | Update `text` and/or `pinned` | 200 | 400, 404, 422 |
| `DELETE` | `/notes/{id}` | Delete a note | 204 | 404 |
| `GET` | `/_phone/health` | Health check (added by the engine) | 200 | |
</details>

<details>
<summary><b>🔐 Auth & Data Portal</b>: login website + dynamic tables</summary>

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/` | | Web UI |
| `GET` | `/api/info` | | Project info |
| `POST` | `/api/auth/register` | | Create account (username 3–40, password 8–128) |
| `POST` | `/api/auth/login` | | Returns a bearer token and sets an HttpOnly cookie |
| `POST` | `/api/auth/logout` | ✅ | Ends the session |
| `GET` | `/api/auth/me` | ✅ | Current user |
| `GET` / `POST` | `/api/tables` | ✅ | List / create tables |
| `GET` / `POST` | `/api/tables/{table}` | ✅ | Read / insert rows |
| `DELETE` | `/api/tables/{table}/{rowid}` | ✅ | Delete a row |

Passwords are hashed with PBKDF2-SHA256 (120k iterations), sessions expire after 7 days, and table and column names are validated against SQL injection.
</details>

<details>
<summary><b>🌐 Static Website</b> and <b>🐍 Python Script</b></summary>

- **Static Website** serves `index.html` and its assets. Source files and dotfiles always return 404.
- **Python Script** runs `main.py` in a worker process and streams its output to the Logs tab.
</details>

---

## 🧪 Testing with Postman

The collection [`postman/PhoneToAnyServer.postman_collection.json`](postman/PhoneToAnyServer.postman_collection.json) has **46 requests and 63 assertions**. They cover valid requests, validation errors, authentication, SQL-injection attempts and 404s.

<details open>
<summary><b>▶ Run against your PC</b></summary>

```bash
# terminal 1 and 2
.venv/bin/python tools/run_local.py api 8001        # Windows: .venv\Scripts\python.exe
.venv/bin/python tools/run_local.py portal 8002
# terminal 3
npx newman run postman/PhoneToAnyServer.postman_collection.json
```
</details>

<details>
<summary><b>📱 Run against the server on your phone</b></summary>

1. Start **Pocket Notes API** in the app and note the port (e.g. `53001`).
2. Forward it over USB and run the tests:
```bash
adb forward tcp:9001 tcp:53001
npx newman run postman/PhoneToAnyServer.postman_collection.json \
  --folder "Pocket Notes API" --env-var notesUrl=http://127.0.0.1:9001
```
Do the same for the portal with `--folder "Auth & Data Portal" --env-var portalUrl=...`.
</details>

You can also import the collection into the Postman app (**Import → File**) and use the `notesUrl` / `portalUrl` variables.

**Latest results:** ✅ 63/63 assertions on PC · ✅ 31/31 (Notes) and 32/32 (Portal) on a physical Moto G85 5G.

---

## 🏗 Architecture

```mermaid
flowchart TB
    subgraph UI["Main process · dev.phonecloud"]
        A[Jetpack Compose UI] --> B[MainViewModel]
        B --> C[ProjectRepository]
        B --> D[WorkerSupervisor]
        C --> E[(Room: projects)]
        C --> F[PythonBridge]
        F --> G[engine/projects.py<br/>engine/database.py]
    end
    subgraph W["Worker processes · :worker0 – :worker2"]
        H[Foreground service] --> I[engine/hosting.py]
        I --> J[Uvicorn + Guard]
        J --> K[Your FastAPI / static / script]
        K --> L[(data.sqlite per project)]
    end
    D -- start / stop intents --> H
    D -- health probe /_phone/health --> J
```

| Layer | Tech |
|---|---|
| UI | Kotlin, Jetpack Compose, Material 3, Navigation |
| DI and state | Hilt, ViewModel, StateFlow, DataStore |
| Storage | Room (project list), SQLite (per-project data) |
| Embedded Python | Chaquopy 17 with Python 3.13 |
| Server | FastAPI 0.119, Starlette, Uvicorn (h11) |

---

## 🗂 Project structure

```text
Phone_To_Any_Server/
├── android/app/src/main/kotlin/dev/phonecloud/
│   ├── ui/            # Compose screens, ViewModel, light/dark theme
│   ├── data/          # Room DB, repository, settings, Python bridge
│   ├── worker/        # Worker supervisor and state store
│   └── Workers.kt     # Foreground services (one per OS process)
├── engine/src/        # hosting.py · projects.py · database.py
├── templates/         # api · portal · site · script starters
├── postman/           # Postman collection + generator
├── tools/run_local.py # Run a template on your PC with the phone's guard
└── docs/              # GitHub Pages website (English + हिंदी)
```

---

## 🩺 Troubleshooting

<details>
<summary><b><code>adb devices</code> shows "unauthorized"</b></summary>

Unlock the phone and accept **Allow USB debugging?**. If no prompt appears, go to Developer options, tap **Revoke USB debugging authorizations**, then reconnect the cable.
</details>

<details>
<summary><b>Lint error: "Windows file separators … must be escaped" in local.properties</b></summary>

Write the path as `sdk.dir=C\:/Users/<you>/AppData/Local/Android/Sdk` (forward slashes, `\:` after the drive letter).
</details>

<details>
<summary><b>Build fails at the Chaquopy / pip step</b></summary>

Make sure `-PbuildPython` points to a **Python 3.13** interpreter and that `engine/requirements.txt` installs into it without errors.
</details>

<details>
<summary><b>Another device can't open the Wi-Fi URL</b></summary>

Enable **LAN** in ⚙️ Settings, restart the worker, and make sure both devices are on the same Wi-Fi network. Some public or guest networks block traffic between devices.
</details>

<details>
<summary><b><code>git</code> says "detected dubious ownership"</b></summary>

Run a single command with `git -c safe.directory=<repo-path> <command>`, or trust the folder permanently with `git config --global --add safe.directory <repo-path>`.
</details>

---

## 🧭 Roadmap

- [ ] Signed release builds (Play Store ready)
- [ ] Update Compose, Hilt and OkHttp to their latest versions
- [ ] Pydantic v2
- [ ] Instrumented UI tests on device
- [ ] Hindi translation inside the app

---

<div align="center">

Built with Kotlin, Jetpack Compose and Chaquopy · [Website](https://shreeyanshjanu.github.io/Phone_To_Any_Server/) · [हिंदी](https://shreeyanshjanu.github.io/Phone_To_Any_Server/?lang=hi)

</div>
