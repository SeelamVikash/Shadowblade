# Changelog

## v1.0.0 (2026-12-21)
- Sliced **116 transparent PNG sprites** + world cards + tiles + VFX from the 5 supplied game asset sheets (`2.88 MB` total).
- Built complete native Android (Kotlin, SDK 36, minSdk 26) project **Shadow Blade** with zero third-party runtime dependencies.
- Implemented data-driven JSON configs (`enemies`, `bosses`, `characters`, `economy`, `loot`, `difficulty`, `strings_en`).
- Implemented one-thumb floating joystick, auto lunge-stab with 40ms hit-stop, screen shake, floating numbers, cash magnet bursts, haptics, and procedural PCM audio/music synthesis.
- Implemented vision-cone raycasting (blocked by walls/iron doors/crates, NOT glass doors), full 4-state AI FSM, 16 enemy types, 3 dog types, and 3-phase world bosses (Warlord, Mech Master, Mutant Alpha, Enraged variants, and Omega L200).
- Implemented deterministic 200-level generator across 6 worlds with BFS connectivity validation, boss every 6th level + L200, breather levels, and L1–L10 tutorial ramp.
- Implemented Main Menu, 200-level World Map, 5-tab Shop (Regular/Premium/Legendary/Upgrades/Allies), 7-day Daily Rewards, Daily Missions, 26 Achievements, Settings, Pause, Victory, and Fail overlays.
- Verified schemas, sprite manifest integrity, boss schedule, and 200-level BFS reachability via `tools/validate_game.py` (`min reachable far slots = 173`, `0 errors`).
- Verified live on Android 16 (`medium_phone`, `1080×2400`) emulator with zero crashes:
  - Fixed Android 16 `onCreate` `DecorView` null crash by calling `applyFullscreen()` after `setContentView(root)`.
  - Fixed Android 16 predictive-back navigation closing the app by setting `android:enableOnBackInvokedCallback="false"`.
  - Vertically centered Main Menu, fixed single-line Shop tab pills, aligned tutorial tip banner beside the `BOMB` button, and reset `Paint.strokeWidth` after bullet trails.
  - Polished 15 enemy/boss/skin/prop/orb sprites, removed card borders from 10 character portraits + `police.png`/`medic.png`/`hacker.png`/bush slivers, and inset-cropped all 12 floor tiles for seamless rendering.
  - Final built APK: `ShadowBlade/app/build/outputs/apk/debug/app-debug.apk` (`3.93 MB`).
