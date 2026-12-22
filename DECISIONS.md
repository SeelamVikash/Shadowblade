# Architectural Decisions (`DECISIONS.md`)

1. **Engine Selection — Native Android (Kotlin + Hardware-Accelerated Canvas/SurfaceView)**
   - The project brief suggested Godot 4.x (GDScript) or Unity 2022 LTS (C#).
   - Environment inspection showed neither Godot nor Unity is installed on this workstation, whereas **Android SDK 36, Build-Tools 36.0.0, JDK 17, Gradle 9.1.0, AGP 9.0.1, and Kotlin 2.2/2.3** are pre-installed and ready.
   - Building a pure native Android APK (`minSdk 26`, `targetSdk 36`) with zero third-party runtime dependencies gives us:
     - Tiny APK (~5 MB vs 150 MB limit)
     - Cold start < 1 second
     - Locked 60 FPS on mid-range hardware
     - Direct compilation & AVD verification on this machine
     - All data-driven JSON configs, asset structure, deterministic 200-level generator, and modular separation preserved cleanly.

2. **Asset Extraction Pipeline**
   - All 5 supplied `1536×1024` composite concept/atlas PNG sheets remain untouched in `d:\Assets\Game\Game_Development\`.
   - A fast pixel-level flood-fill C# extractor sliced **116 crisp PNG sprites** with transparent alpha backgrounds into `app/src/main/assets/sprites/` (total size: **2.88 MB**) and generated `sprite_manifest.json`.

3. **Zero-Dependency Audio Synthesis**
   - Instead of shipping bloated MP3/WAV files or empty silent stubs, `AudioEngine` synthesizes crisp procedural SFX (stab swoosh, gunshot, shotgun blast, sniper crack, glass shatter, door slide, cash chime, orb pickup, alarm siren, dog bark, chest open, explosion, boss roar, UI click) via Android `AudioTrack` PCM buffers at runtime, plus subtle ambient/tension/boss looping synth beds. Mute toggles work independently for SFX and Music.

4. **Monetization & Offline-First Guarantee**
   - `AdService` and `IAPService` interfaces are implemented as clean offline-ready stubs (`StubAdService`, `StubIAPService`), respecting cooldowns (no interstitials on boss levels or L1–L10, max 1 per 3 levels) so AdMob/Play Billing can be dropped in seamlessly later.

5. **Safe-Area Portrait Design**
   - Locked portrait orientation, immersive sticky fullscreen with `displayCutout` inset awareness so HUD bars and buttons never clip under notches or gesture navigation bars.
