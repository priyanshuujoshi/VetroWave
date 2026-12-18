# Contributing to VetroWave Mobile

Thank you for helping improve **VetroWave Mobile**! Follow these guidelines to keep contributions clean, focused, and aligned with the project.

## Proposing Changes
- For major UI redesigns, new playback features, or architectural changes, open a GitHub Issue first to align on design and scope.
- Straightforward bug fixes, translations, documentation improvements, and focused PRs can be submitted directly.

## Pull Request Workflow
1. Fork **priyanshuujoshi/VetroWave** and branch from `main` (e.g., `fix/karaoke-cache` or `feat/theme-preset`).
2. Keep pull requests focused on a single feature or bug fix without unrelated formatting churn.
3. Describe clearly what changed, why it was changed, and how you tested it (device/Android version and unit tests).

## Development Setup
- **JDK**: Java 17 (Temurin 17 recommended).
- **Android SDK**: `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`.
- **CMake & Android NDK**: CMake `3.22.1+` + NDK for native audio DSP components (`app/src/main/cpp`).

## Build & Test Commands
From the repository root:

```powershell
# Debug / test build
.\gradlew.bat :app:assembleProdDebug

# Unit tests
.\gradlew.bat :shared:jvmTest :app:testProdDebugUnitTest

# Release build (requires keystore.properties + vetrowave release keystore)
.\gradlew.bat :app:assembleProdRelease
```

## Code Quality
- Follow idiomatic Kotlin, Compose Multiplatform, and Material 3 / Liquid Glass conventions used across the project.
- Add unit tests for playback, sync, cryptography, and audio processing changes.
- Verify no new test regressions before opening a PR.

## License
**VetroWave Mobile** is free software licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE). All contributions must be compatible with **GPL-3.0**.
