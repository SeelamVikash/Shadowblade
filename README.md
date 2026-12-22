# Shadow Blade

[![Android CI](https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?logo=githubactions&logoColor=white)](.github/workflows/android-ci.yml)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-Native%20Canvas-7F52FF?logo=kotlin&logoColor=white)](app/src/main/java/com/shadowblade/stealth)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B.svg)](LICENSE)

An **offline-first 2D top-down stealth-action game for Android** built with pure **Kotlin + hardware-accelerated Canvas/SurfaceView** (zero third-party runtime dependencies, ~7.8 MB debug APK, 60 FPS portrait gameplay).

> **Download APK:** Open [APK](docs/downloads/ShadowBlade-v1.0.0.apk) (or enable **GitHub Pages** → Branch `main`, Folder `/docs` to host your live download page at `https://seelamvikash.github.io/Shadowblade/`). **Caution:** Self-signed release APK — *try it at your own risk*.

Sneak through compact tactical warehouses and compounds, dodge sweeping flashlight cones, eliminate guards with silent close-range melee takedowns, defeat bosses every 6th level, collect loot, and unlock 20 playable characters across **200 deterministic levels** and **6 themed worlds**.

---

## Screenshots

| Main Menu (Live Arena Backdrop) | Gameplay (3D Crates & Cones) | World Map (200 Levels) | Armory & Shop | Rewards & Missions |
| :---: | :---: | :---: | :---: | :---: |
| ![Main Menu](docs/screenshots/menu.png) | ![Gameplay](docs/screenshots/gameplay.png) | ![World Map](docs/screenshots/world_map.png) | ![Shop](docs/screenshots/shop.png) | ![Missions](docs/screenshots/missions.png) |

---

## Key Features

- **200 Deterministic Levels across 6 Worlds:** Warehouse, Industrial Base, City Street, Park / Compound, Jungle Ruins, and Desert Outpost — each with its own color palette, 3D extruded cover crates, cast drop shadows, and BFS-validated layouts.
- **Boss Every 6th Level + Final Boss (L200):** 33 Mini-Boss & World-Boss encounters (`6, 12, 18 … 198`) plus **Mech Master Omega** at Level 200, featuring 3-phase boss patterns (The Warlord, Mech Master with armored front + weak red back core, Mutant Alpha with toxic pools & regen, Enraged variants, and Omega).
- **Dynamic Boss-Approach Scaling:** Normal levels ramp smoothly between **6 and 15 enemies** as you approach each boss level.
- **Pure One-Thumb Stealth Combat:** Floating virtual joystick with corner-sliding movement, close-range auto-stab takedowns (with clean boss recoil/disengage), Grenades, Legendary skills (*Shadow Cloak*, *Double Damage*, *Dodge Roll*, *Smoke Bomb*), and Support Allies (*Engineer*, *Support*, *Demo*, *Recon*).
- **Intelligent Enemy AI:** Grid BFS pathfinding around obstacles, automatic stuck recovery, raycast flashlight vision cones (blocked by walls/crates/iron doors, **not** glass doors), 4-state FSM (`PATROL → SUSPICIOUS → ALERT → SEARCH`), squad alert propagation, **16 enemy types**, and **3 guard dog types**.
- **Overhead Life Bars & Juice:** Overhead HP/shield bar on the player, bold overhead HP bars on all Mini-Bosses & World Bosses, segmented red HP bars on multi-HP elites, procedural striding animations, 0.55s death fade-out, screen shake, hit-stop, haptics, and synthesized PCM SFX + 3 dynamic music loops.
- **100% Data-Driven & Offline-First:** All enemies, bosses, characters, upgrades, loot, difficulty formulas, and strings live under `app/src/main/assets/data/`. Atomic versioned local save (`shadowblade_save.json`), with monetization behind clean `AdService` / `IAPService` interfaces.

---

## Project Structure

```text
ShadowBlade/
├── .github/workflows/
│   └── android-ci.yml         # Automated schema validation + debug APK build
├── app/src/main/
│   ├── assets/
│   │   ├── data/              # enemies.json, bosses.json, characters.json, economy.json, loot.json, difficulty.json, strings_en.json
│   │   └── sprites/           # 116 transparent PNG sprites + sprite_manifest.json
│   └── java/com/shadowblade/stealth/
│       ├── core/              # GameData, SaveManager, SpriteBank, AudioEngine, Services
│       ├── game/              # GameModels, GameEngine, GameRenderer
│       ├── level/             # LevelGenerator (deterministic + BFS validator)
│       ├── ui/                # GameSurfaceView, UiFactory
│       └── MainActivity.kt
├── docs/screenshots/          # Verified 1080×2400 Android 16 emulator captures
├── gradle/wrapper/            # Self-contained Gradle 9.1.0 wrapper
├── tools/
│   └── validate_game.py       # Schema, sprite, boss-schedule & 200-level BFS validator
├── CONTRIBUTING.md
├── DECISIONS.md
├── MISSING_ASSETS.md
├── CHANGELOG.md
└── LICENSE
```

---

## Quick Start

### Prerequisites
- **JDK 17**
- **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0`)
- **Python 3.9+** (for validation)

### Build & Run
```bash
# 1. Configure Android SDK path (or set ANDROID_HOME)
cp local.properties.example local.properties

# 2. Validate all JSON schemas, 116 sprites, boss schedule & 200 BFS layouts
python3 tools/validate_game.py

# 3. Build Debug APK (Windows: gradlew.bat assembleDebug)
./gradlew assembleDebug

# 4. Install onto a connected Android device or emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Release Bundle (AAB)
Configure a signing config in `app/build.gradle.kts` (using a gitignored `keystore.properties`) and run:
```bash
./gradlew bundleRelease
```

---

## Customizing Content
- **Add/tune enemies, dogs, or allies:** Edit [enemies.json](app/src/main/assets/data/enemies.json).
- **Add/tune characters & skins:** Edit [characters.json](app/src/main/assets/data/characters.json).
- **Tune upgrades, missions, or achievements:** Edit [economy.json](app/src/main/assets/data/economy.json).
- **Swap in real Ads / Billing:** Replace `StubAdService` and `StubIAPService` in [Services.kt](app/src/main/java/com/shadowblade/stealth/core/Services.kt).

See [DECISIONS.md](DECISIONS.md), [CHANGELOG.md](CHANGELOG.md), and [CONTRIBUTING.md](CONTRIBUTING.md) for engineering notes and contribution guidelines.

## License
Released under the [MIT License](LICENSE).
