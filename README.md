<div align="center">

<img src="./docs/icon.png" width="128" alt="OptiCache Icon" />

# OptiCache

**Hyper-Optimized Android Settings Cache Cleaner (No Root)**  
*Built & Signed by [AshkanTheFirst](https://github.com/AshkanTheFirst)*

[![Android CI](https://github.com/AshkanTheFirst/OptiCache/actions/workflows/android-ci.yml/badge.svg)](https://github.com/AshkanTheFirst/OptiCache/actions/workflows/android-ci.yml)
[![License: All Rights Reserved](https://img.shields.io/badge/License-All%20Rights%20Reserved-red.svg)](#copyright--license)
![Min SDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-3DDC84.svg)
![Release Size](https://img.shields.io/badge/Release%20APK-~1.3%20MB-blue.svg)

</div>

---

## Overview

**OptiCache** automates clearing application caches directly through Android's system **Settings → App Info → Storage → Clear cache** workflow without root access, engineered from the ground up to be drastically faster, lighter, and safer than bloated cleaners.

### Key Optimizations
- **Parallel `StorageStatsManager` Pre-Scan**: Scans all installed apps concurrently (`Dispatchers.IO.limitedParallelism(6)`), filtering out zero-cache apps before opening Settings and sorting largest caches first.
- **Event-Driven Accessibility State Machine**: Reacts directly to `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED` with configurable `Turbo` / `Balanced` / `Safe` profiles, per-app watchdog timeouts, and instant detection when `Clear cache` becomes disabled.
- **Strict Anti-Data-Loss Guard (`SettingsNodeMatcher`)**: Explicit blacklist (`FORBIDDEN_KEYWORDS`) prevents clicking `Clear data`, `Clear storage`, `Manage storage`, `Uninstall`, or `Force stop` across AOSP, Samsung One UI, Xiaomi MIUI/HyperOS, Huawei EMUI, and ColorOS in multiple languages (English, Persian, Arabic, etc.).
- **Zero Idle Drain**: `CacheCleanerAccessibilityService` returns in O(1) whenever cleaning is inactive.
- **Ultra-Lightweight Native Overlay HUD**: Pure Android `WindowManager` progress pill with an instant **Stop** button and zero Compose window overhead.
- **Bilingual RTL/LTR Material 3 UI**: Instant toggle between Persian (`فا`) and English (`EN`), app whitelist pinning, and R8-shrunk release builds (~1.3 MB).

---

## Cryptographic & Author Signature

Official release APKs built by GitHub Actions are cryptographically signed with **AshkanTheFirst**'s private release keystore stored in GitHub Actions Encrypted Secrets.

---

## Copyright & License

**Copyright © 2026 [AshkanTheFirst](https://github.com/AshkanTheFirst). All Rights Reserved.**

This repository is public for transparency and portfolio demonstration only.  
**No open-source license is granted.** Copying, modifying, redistributing, or republishing the source code or builds without written permission from **AshkanTheFirst** is strictly prohibited. See [LICENSE](./LICENSE).
