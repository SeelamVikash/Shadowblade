# Missing Assets & Fallbacks (`MISSING_ASSETS.md`)

All 116 core painted sprites (10 playable characters, 5 allies, 8 bonus skins, 11 regular enemies, 5 elite enemies, 3 bosses, 3 dogs, 12 pickups, 6 crates/chests, 10 doors/interactables, 12 ground tiles, 11 props, 9 plants/trees, 5 VFX, and 6 world preview cards) were extracted directly from the supplied PNG asset packs into `app/src/main/assets/sprites/`.

The following items use crisp procedural vector/bitmap rendering inside the game engine:

- **Multi-frame 8-direction walk/run/shoot/die sprite animations**: Single crisp top-down portraits are rotated smoothly to face movement/aim direction with procedural walk bob, lunge-stab smear arc, hit flash, muzzle flash, recoil, death fade/splatter, and cloak shimmer. (The source concept sheets packed tiny 18px animation frames with text overlays; rotating the sharp 128×128 portraits yields much cleaner visuals at 1080×2400.)
- **Enraged Boss & Omega Variants**: Rendered from the Warlord / Mech Master sprites with glowing crimson/cyan outline aura, pulsing energy ring, scale boost, and boss phase VFX.
- **Security Cameras & Spike Traps**: Crisp procedural vector graphics (animated sweeping camera lens + cycling metal spikes) so timing telegraphs remain razor-sharp.
- **Audio SFX & Music**: Synthesized dynamically by `AudioEngine.kt` (no external MP3/OGG files required).
- **UI Buttons, HUD Bars, Floating Joystick, Minimap**: Rendered natively in hardware-accelerated Canvas matching the dark navy/purple, bright green primary, gold highlight theme.
