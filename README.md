<div align="center">

<img src="./docs/icon.png" width="128" alt="OptiCache Icon" />

# OptiCache

**Hyper-Optimized Android Settings Cache Cleaner (No Root)**  
*Built & Signed by [AshkanTheFirst](https://github.com/AshkanTheFirst)*

[![Android CI](https://github.com/AshkanTheFirst/OptiCache/actions/workflows/android-ci.yml/badge.svg)](https://github.com/AshkanTheFirst/OptiCache/actions/workflows/android-ci.yml)
[![Latest Release](https://img.shields.io/github/v/release/AshkanTheFirst/OptiCache?color=00759A&label=Release)](https://github.com/AshkanTheFirst/OptiCache/releases/latest)
[![License: All Rights Reserved](https://img.shields.io/badge/License-All%20Rights%20Reserved-red.svg)](#copyright--license)
![Min SDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-3DDC84.svg)
![Release Size](https://img.shields.io/badge/Release%20APK-1.43%20MB-blue.svg)

</div>

---

## Download

Grab the latest cryptographically signed release APK from **[GitHub Releases](https://github.com/AshkanTheFirst/OptiCache/releases/tag/v1.1.1)**:

- **Direct download**: [`app-release.apk` (`v1.1.1`, `1.43 MB`)](https://github.com/AshkanTheFirst/OptiCache/releases/download/v1.1.1/app-release.apk)
- **SHA-256**: `5630c5d4ff7fb367568c4588f5b1d1e5c84a7f5b0f18f2cbe091cc067ba6b241`

---

## Overview

**OptiCache** automates clearing application caches directly through Android's system **Settings → App Info → Storage → Clear cache** workflow without root access, engineered from the ground up to be dramatically faster, lighter, and safer than bloated cleaners.

### Key Optimizations
- **Parallel `StorageStatsManager` Pre-Scan**: Scans all installed apps concurrently (`Dispatchers.IO.limitedParallelism(6)`), sorts largest caches first, and defaults to a **`> 32 KB`** filter (`CacheThreshold.REAL`) to skip empty `16 KB` ext4 directory stubs.
- **Event-Driven Accessibility State Machine**: Reacts directly to `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED` with capped throttling (no debounce starvation), a 200 ms fallback polling loop, and configurable `Turbo` / `Balanced` / `Safe` speed profiles.
- **Strict Target Verification (`matchAppHeader` + `FLAG_ACTIVITY_CLEAR_TASK`)**: Forces Settings to drop stale tasks and verifies the displayed app title before clicking or marking an app cleared, preventing skipped apps and cross-app misclicks.
- **Calculation-Aware Verification**: Detects `"Computing..."` / `"Calculating..."` states so temporarily disabled buttons are never misread as empty caches, and waits briefly after clearing large caches (`>= 20 MB`) to avoid IPC stalls.
- **Strict Anti-Data-Loss Guard (`SettingsNodeMatcher`)**: Explicit blacklist (`FORBIDDEN_KEYWORDS`) prevents clicking `Clear data`, `Clear storage`, `Manage storage`, `Uninstall`, or `Force stop` across AOSP, Samsung, Xiaomi MIUI/HyperOS, Huawei EMUI, and ColorOS in multiple languages (English, Persian, Arabic, Turkish, Russian, etc.).
- **Zero Idle Drain**: `CacheCleanerAccessibilityService` exits in O(1) whenever cleaning is inactive.
- **Lightweight Bottom Overlay HUD**: Pure Android `WindowManager` progress pill positioned at the bottom so Settings headers and `Clear cache` buttons stay unobstructed, with an instant **Stop** button and zero Compose window overhead.
- **Bilingual RTL/LTR Material 3 UI**: Instant toggle between English (`EN`) and Persian (`فا`), per-app whitelist pinning, live bound-service verification, and R8-shrunk release builds (`~1.43 MB`).

---

## Setup

1. Install `app-release.apk` (Android 8.0+ / API 26+).
2. Open **OptiCache** and grant:
   - **Usage Stats Access** — reads exact cache sizes so empty apps are skipped.
   - **Accessibility Service** — automates tapping *Clear cache* inside Settings (active only during a clean).
   - **Display over other apps** *(optional)* — shows the floating progress pill and Stop button.
3. Review selected apps (pin any app to exclude it) and tap **Clean Selected Cache**.

---

## Verified On Real Hardware

Tested on **Samsung SM-J710F (Android 8.1.0)**:
- Parallel scan of 46 apps completes in **~200–800 ms**.
- Real-world batch clean cleared **~729+ MB** verified cache across Chrome (`188 MiB`), YouTube (`178 MiB`), Telegram (`165 MiB`), Gallery (`53.7 MiB`), Rubika (`52.3 MiB`), WhatsApp, Play Store, and more with **0 timeouts** and **0 skipped apps** on the final pass.

---

## Cryptographic & Author Signature

Official release APKs built by GitHub Actions are cryptographically signed with **AshkanTheFirst**'s private release keystore stored in GitHub Actions Encrypted Secrets.

- **Signer DN**: `CN=AshkanTheFirst, OU=OptiCache, O=AshkanTheFirst, C=IR`
- **Certificate SHA-256**: `8cc30b73f08a006681c54f1cbf4ba8f0723ccd8ffed292cca48ff9eb6933ed54`

---

## Copyright & License

**Copyright © 2026 [AshkanTheFirst](https://github.com/AshkanTheFirst). All Rights Reserved.**

This repository is public for transparency and portfolio demonstration only.  
**No open-source license is granted.** Copying, modifying, redistributing, or republishing the source code or builds without written permission from **AshkanTheFirst** is strictly prohibited. See [LICENSE](./LICENSE).