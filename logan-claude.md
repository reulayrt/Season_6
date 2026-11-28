# Logan's umbrella (Hoppy08)

Owner: **Logan**, GitHub `Hoppy08`, branch `logan`. Only Logan's Claude sessions edit this file.
Ayrton's sessions: read it for context; don't edit it (put notes in `ayrton-claude.md` or tell Logan).

_Last updated: 2026-11-28_

## Areas owned
- Boats: Seaworthy Boats + Collective, and the boat code in `season6-mod`.
- Volcanoes: `season6:volcano` worldgen, Disasterpiece eruptions, ash sky / ash-night code.
- The `season6-mod/` custom mod overall (build, versioning, mixin plugin), unless agreed otherwise.
- Client pack `dist/Season6_mods.zip` (built from Logan's tested client) and the client-only mods in it.

## Current state

### Server mods in this area (`mods/`)
| Mod | Version | Side | Notes |
| --- | --- | --- | --- |
| Seaworthy Boats + Collective | 1.1 / 8.67 | both | tiered boats; Collective is its library |
| Disasterpiece | 1.1.3 | both | volcano eruptions only |
| **season6** (ours) | 1.7.0 | both | custom mod, features below |

Removed: Parry (CIServerModding), tested then dropped as not needed.

### `season6` mod features
1. **Seaworthy: block upgrades** (`mixin.seaworthy.BoatTierMixin`): tiers cost storage blocks (8 of any copper block / gold / iron / diamond block; netherite 4 blocks) instead of ingots. Hooks `BoatTier.getTierForMaterial` / `getTierUnit`.
2. **Seaworthy: speed table + water-only** (`seaworthy.BoatSpeedContext`, `mixin.seaworthy.*`): copper 1.3, iron 1.7, gold 2.2, diamond 3.2 (~26 b/s), netherite 5.0 (~40 b/s); vanilla boat ≈ 8 b/s. Applied only `IN_WATER` (vanilla on ice/land, else ice boats break). Speeds live in the mod, NOT the Seaworthy config: boats are steered client-side and Seaworthy doesn't sync config, so clients used their own defaults. Clients need the jar.
3. **Volcano worldgen** (`net.season6.volcano`): structure `season6:volcano`, procedural cone (basalt/blackstone/tuff, magma streams, crater lava lake, vent), built per chunk from a seed. Oceans (islands) + stony/jagged peaks, spacing 128 chunks (~1 per 2048 blocks), radius 40-75, height 60-100. JSON in `src/main/resources/data/season6/` (`worldgen/structure/volcano.json`, `worldgen/structure_set/volcano.json`, `tags/worldgen/biome/has_structure/volcano.json`). New chunks only. Sits on Tectonic terrain; carves its crater into higher ground.
4. **Disasterpiece ash sky** (`mixin.disasterpiece.SkyMixin`): swaps its `volcanic_ash_1..16` sky biomes for `season6:volcanic_ash_N` (`data/season6/worldgen/biome/`: heavy white_ash snowfall, ash fog from shade 5, sky light → 0 at 16, basalt-delta ambience from 9); cloud 2x wider; post-eruption ash lasts until 7:00 next morning (min 5 min).
5. **Ash = night** (`disasterpiece.AshClouds`, `MonsterMixin`, `MobMixin`): server tracks active ash clouds; under one, monsters spawn ignoring sky light and undead don't burn.
6. Eruption plume: Disasterpiece's own giant-block mushroom cloud + explosions, unmodified (particle version tried in 1.4.0, reverted in 1.5.0 at Logan's preference).

### Config owned
- `config/serilum/seaworthyboats.json`: `sequentialUpgrades=false` (gold vs iron is a choice), armour copper .1, gold .05, iron .3, diamond .5, netherite .8, `materialsPerUpgrade=8`, `boatMaxHealth=20`, `healthPerPlank=2`, `shipyardRange=4`. Speed values here are ignored (kept equal to the mod table for reference).
- `config/disasterpiece.yml`: `random-types: [volcano]`, `random-every-minutes: 60-120`, `random-biomes: [volcano=ocean|peaks]`, block damage on. Manual: `/disaster summon earth volcano [strombolian|shield|plinian] [x y z]`. Eruption sounds use the Weather volume slider (~700 blocks).

### Client pack (`dist/Season6_mods.zip`, gitignored, shared via Google Drive)
40 jars from Logan's tested `%APPDATA%\.minecraft\mods`: every server mod that needs a client side, plus client-only Sodium 0.9.2, Iris 1.11.4, Mod Menu, ImmediatelyFast, BadOptimizations, EntityCulling, Lighty, EMF/ETF, NotEnoughAnimations, Particle Rain, Subtle Effects, Wakes, Zoomify, BetterStats, PickUpNotifier, DetailArmorBar, EclipseUI, ImmersiveUI, AmbientSounds (+CreativeCore), Sound Physics Remastered, Sounds, Simple Music Control (replaces Music Delay Reducer, no 26.2 build), and libs (Fabric Language Kotlin, fzzy_config, YACL, MRU, ShatterLib, TCDCommons). Not available for 26.2: Boss Music Mod.

### Open items
- season6 1.7.0 built but not installed yet (server/client were running); zip still has 1.4.0 until the swap runs. Then commit `mods/season6-1.7.0.jar` (remove 1.4.0) and upload the zip.
- Not verified in-game: 1.7.0 boat speeds, ash-night mob spawning, ash lasting until morning.
- Watch chunk-loading lag at netherite boat speed on unexplored ocean.
- Volcano slopes are steep; maybe widen radius to 60-110 after seeing them in-game.
- `start.bat` still `-Xmx24G` (we run 32G); `.gitignore` runtime noise (`logs/`, `usercache.json`, `ops.json`, `.mixin.out/`, `world*/`).

## Log (append-only, newest at the bottom)

### 2026-11-28: Season 6 setup, boats, volcanoes
- CLAUDE.md rewritten for Season 6 (Season 5 roadmap/mod state dropped).
- Parry installed then removed. Seaworthy Boats + Collective installed; `season6` mod created from the FabricMC example mod (26.2 branch): block upgrades, water-only speed.
- Client fixes: duplicate Iris/Sodium removed; Iris launcher profile loads from `iris-reserved` (use the Fabric profile); client Fabric Loader → 0.20.1 (Kotlin/MRU need ≥0.19.5).
- Sound mods reviewed; added Simple Music Control.
- Disasterpiece installed (volcano only). `season6:volcano` worldgen; verified on throwaway worlds: Tectonic stony peak (base ~105 → summit ~196, crater lava ~183) and lukewarm-ocean island (floor ~20 → rim ~130, lava ~116).
- 1.3.0 heavier ash sky; 1.4.0 particle plume + ash until morning + ash-night mobs (server-tested: mixins apply, 0 block displays).

### 2026-11-28: revert particle plume (season6 1.5.0)
- Logan preferred Disasterpiece's giant-block plume. Removed `MushroomCloudMixin` / `VolcanoMixin`. Kept ash sky, 2x cloud, ash until morning, ash-night mobs.

### 2026-11-28: boat speed bug (season6 1.6.0, never installed)
- Every Seaworthy speed tweak had only changed the server config; clients steer boats with their own (default) config. Moved the speed table into the mod so server and clients match.

### 2026-11-28: much faster boats (season6 1.7.0)
- After trying netherite 2.5x: copper 1.3, iron 1.7, gold 2.2, diamond 3.2, netherite 5.0. Built; swap + zip rebuild queued until server/client close.

### 2026-11-28: split shared docs
- With Ayrton: `DEVLOG.md` replaced by per-developer files (`logan-claude.md`, `ayrton-claude.md`) to avoid merge conflicts; shared stable rules stay in `CLAUDE.md`.
