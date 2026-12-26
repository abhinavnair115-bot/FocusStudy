# FocusStudy (Android)

Native Android student productivity app built with **Kotlin**, **Jetpack Compose**, **Material 3**, **SQLite**, **UsageStatsManager**, **AccessibilityService**, and the **Gemini Interactions API**.

## Features

1. **Screen Time Tracker (`Today` tab)**
   - Tracks real daily foreground app usage via `UsageStatsManager.queryEvents()`.
   - Daily screen time goal bar + 7-day bar chart comparing Screen Time vs. Focused Study Time.
   - Automatic app categorization (`Study`, `Social`, `Video`, `Games`, `Other`).
   - Clear permission prompt launching `Settings.ACTION_USAGE_ACCESS_SETTINGS` when Usage Access is not yet granted.

2. **Date-Oriented Chapter & Topic Scheduler (`Planner` tab)**
   - Organize **Subjects → Chapters → Topics** with estimated minutes, difficulty (`Easy`/`Medium`/`Hard`), and a **target completion date** per subject.
   - `StudyScheduler` automatically distributes incomplete topics sequentially across dates from today through each subject's deadline, weighting by urgency and respecting your daily study budget.
   - 14-day calendar strip, per-subject progress bars, daily required minutes indicator, behind-schedule alerts, and one-tap **Rebalance**.

3. **Inbuilt Gemini AI Study Search (`Gemini AI` tab)**
   - Calls the current Gemini Interactions REST API (`POST https://generativelanguage.googleapis.com/v1beta/interactions`) with model **`gemini-helium`** and optional **`google_search` grounding**.
   - Study modes: **Explain Simply**, **Step-by-Step**, **Quiz Me**, **Summary Notes**.
   - Renders clickable source citations (`url_citation` annotations), supports multi-turn follow-ups via `previous_interaction_id`, saves search history offline in SQLite, and lets you jump directly from any scheduled topic into AI search.
   - Enter your Gemini API key inside the in-app **Settings** dialog (stored privately on-device) or optionally in `local.properties` as `GEMINI_API_KEY=...` (git-ignored).

4. **Focus Timer & App Blocker (`Focus` tab)**
   - Real-time app blocker built with a privacy-minimal `AccessibilityService` (`canRetrieveWindowContent="false"`, `typeWindowStateChanged` only — never reads typed text, passwords, messages, or screen contents).
   - Pick distracting apps from your real installed launchable apps list.
   - Blocks selected apps during active **Focus Sessions** (backed by a foreground timer service) or once an app exceeds its configured **daily minute limit**.
   - Always exempts System UI, Settings, Launchers, and Phone/Emergency apps so you are never locked out of your device.

## Pre-built Compact APK (~1.1 MB)

Download the latest signed APK from [GitHub Releases](https://github.com/abhinavnair115-bot/FocusStudy/releases/latest), or build locally:

```bash
gradle assembleRelease   # app/build/outputs/apk/release/app-release.apk (~1.1 MB, R8 shrunk)
```

### Install on Android
1. Download `FocusStudy-v1.0.0.apk` to your Android phone and open it to install (or run `adb install app/build/outputs/apk/release/app-release.apk`).
2. **Grant Usage Access** when prompted in the `Today` tab so real screen time and daily app limits work.
3. **Enable App Blocker (Accessibility)** in the `Focus` tab.
   - *Android 13+ note for sideloaded APKs:* if the Accessibility toggle is grayed out, open **Settings → Apps → FocusStudy → ⋮ (top right) → Allow restricted settings**, then return to Accessibility settings and turn on **FocusStudy App Blocker**.
4. **Add your Gemini API key** via the gear/key icon to enable live grounded AI study search.

## Build from Source

```bash
gradle assembleRelease
# or for an unminified debug build:
gradle assembleDebug
```

Open the `FocusStudyApp` directory in Android Studio to customize or configure your own release keystore.
