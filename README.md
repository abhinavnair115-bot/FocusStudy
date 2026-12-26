# FocusStudy (Android)

Native Android student productivity app built with **Kotlin**, **Jetpack Compose**, **Material 3**, **SQLite**, **AccessibilityService**, optional **UsageStatsManager**, and the **Gemini Interactions API**.

## Features

1. **Screen Time Tracker (`Today` tab)**
   - **Works with or without `PACKAGE_USAGE_STATS`:**
     - If **Android Usage Access** is granted, reads retroactive OS usage via `UsageStatsManager.queryEvents()`.
     - If Android restricts Usage Access on a sideloaded APK, automatically tracks real foreground app durations locally in SQLite using `FocusBlockerService` (`TYPE_WINDOW_STATE_CHANGED` + `ACTION_SCREEN_OFF` flush).
   - Daily screen time goal bar, Top Apps breakdown, and 7-day bar chart comparing Screen Time vs. Focused Study Time.

2. **Date-Oriented Chapter & Topic Scheduler (`Planner` tab)**
   - Organize **Subjects → Chapters → Topics** with estimated minutes, difficulty (`Easy`/`Medium`/`Hard`), and a **target completion date** per subject.
   - `StudyScheduler` distributes incomplete topics sequentially across dates from today through each subject's deadline, weighting by urgency and respecting your daily study budget.
   - 14-day calendar strip, per-subject progress bars, daily required minutes indicator, behind-schedule alerts, and one-tap **Rebalance**.

3. **Inbuilt Gemini AI Study Search (`Gemini AI` tab)**
   - Calls the current Gemini Interactions REST API (`POST https://generativelanguage.googleapis.com/v1beta/interactions`) with model **`gemini-helium`** and optional **`google_search` grounding**.
   - Study modes: **Explain Simply**, **Step-by-Step**, **Quiz Me**, **Summary Notes**.
   - Renders validated clickable source citations (`https`/`http` only), supports multi-turn follow-ups via `previous_interaction_id`, and stores search history offline in SQLite.
   - Your Gemini API key is encrypted at rest using **Android Keystore (`AES/GCM/NoPadding`)**.

4. **Focus Timer & Privacy-Minimal App Blocker (`Focus` tab)**
   - Real-time app blocker built with a privacy-minimal `AccessibilityService` (`canRetrieveWindowContent="false"`, `typeWindowStateChanged` only — never reads typed text, passwords, messages, or screen contents).
   - Blocks selected apps during active **Focus Sessions** (foreground timer service) or once an app exceeds its configured **daily minute limit**.
   - Always exempts System UI, Settings, Launchers, and Phone/Emergency apps so you are never locked out of your device.

## Security & Privacy Highlights (v1.0.1)

- **Encrypted API key storage:** `SecureKeyStore` uses hardware-backed Android Keystore `AES/GCM/NoPadding` (no plaintext key in `SharedPreferences`, no `BuildConfig` API key baked into APKs).
- **Backups disabled:** `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `data_extraction_rules.xml` exclude preferences and database from cloud backups and device transfers.
- **HTTPS-only networking:** `network_security_config.xml` blocks cleartext HTTP on all supported versions (API 26+); `GeminiStudyService` disables redirects, enforces a 2 MB response cap, validates `https`/`http` citation URLs, and sanitizes/truncates errors.
- **Least-privilege CI:** GitHub Actions build job uses `contents: read` only; `contents: write` is scoped strictly to the tag-release job. Optional `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` secrets enable production signing.

## Download & Install

Download the latest compact APK (~1.1 MB, R8-shrunk) from [GitHub Releases](https://github.com/abhinavnair115-bot/FocusStudy/releases/latest).

1. Open the APK on your Android phone (or install via `adb install`).
2. In the **Focus** tab, enable **FocusStudy App Blocker (Accessibility)** — this powers both app blocking **and** local screen-time / daily-limit tracking even when Android blocks Usage Access.
   - *Android 13+ note:* If a permission toggle says "Restricted setting", open **Settings → Apps → FocusStudy → ⋮ (top right) → Allow restricted settings** (or tap **Open App Info** inside the Focus tab).
   - *Usage Access is now optional* — if you also want retroactive OS history from before FocusStudy was installed, grant Usage Access after allowing restricted settings.
3. Add your Gemini API key via the **Settings** icon inside the app.

## Build from Source

```bash
# Release build signed with your own keystore via env vars:
KEYSTORE_FILE=/path/to/release.jks KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  gradle assembleRelease

# Local dev/test compact APK (opt-in debug signing):
gradle assembleRelease -PuseDebugSign=true
```

## Developer Details

- **By Abhinav R Nair**
- **Powered By Antigravity**
