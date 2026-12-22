# Contributing to Shadow Blade

Thank you for contributing! Shadow Blade is a zero-dependency native Android (Kotlin) 2D stealth-action game.

## Prerequisites
- **JDK 17** (Eclipse Temurin / Adoptium recommended)
- **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0`)
- **Python 3.9+** (for `tools/validate_game.py`)

## Local Setup
1. Copy `local.properties.example` to `local.properties` and set `sdk.dir` to your local Android SDK path (or export `ANDROID_HOME`).
2. Run the data & 200-level validator:
   ```bash
   python3 tools/validate_game.py
   ```
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```

## Adding Game Content
- **New enemy / dog / ally:** Edit `app/src/main/assets/data/enemies.json` and place its transparent PNG sprite under `app/src/main/assets/sprites/`.
- **New character skin:** Edit `app/src/main/assets/data/characters.json`.
- **Balance / economy tweaks:** Edit `difficulty.json`, `economy.json`, or `loot.json`.
- Always run `python3 tools/validate_game.py` before opening a Pull Request.

## Pull Request Checklist
- [ ] `python3 tools/validate_game.py` exits with `0 errors`.
- [ ] `./gradlew assembleDebug` succeeds cleanly.
- [ ] No keystores, `local.properties`, or build outputs committed.
