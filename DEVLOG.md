# Season 6 Shared Dev Log

Shared context between developers (Hoppy08, Ayrton) and their Claude Code sessions.
**Claude: read this whole file at the start of a session, and append an entry to the Log after every change** (rules at the bottom).
Stable rules and setup live in `CLAUDE.md`; this file is the living state + history.

---

## Current state (keep this section up to date; replace, don't append)

_Last updated: 2026-11-28 by Ayrton's session_

### Platform
- Minecraft 26.2, Fabric Loader **0.20.1** (server and clients), Fabric API 0.161.0+26.2, Java 25.
- Server launch: `java -Xms32G -Xmx32G -jar fabric-server-launch.jar nogui` (machine has ~62 GB). `start.bat` still says `-Xmx24G` (not yet updated).
- Client must use the **Fabric Loader 0.20.1 / 26.2** launcher profile. NOT the "Iris & Sodium for 26.2" profile (it loads mods from `.minecraft\iris-reserved\26.2`, so the server says "requires Fabric API").

### Server mods (`mods/`)
| Mod | Version | Why / notes |
| --- | --- | --- |
| Fabric API | 0.161.0+26.2 | base |
| Alex's Mobs + CodxLib | 2.3.0 / 1.6.1 | mobs (Ayrton's initial set) |
| EasyShulkerBoxes + PuzzlesLib + ForgeConfigAPIPort | 26.2.3 / 26.2.5 / 26.2.1 | QoL (Ayrton's initial set) |
| Crops Love Rain | 3.2.2 | QoL, server-side (Ayrton's initial set) |
| Lithium, Noisium | 0.25.3 / 2.8.5 | performance, server-side |
| Tectonic + Lithostitched | 3.0.28 / 1.8.0 | terrain overhaul, server-side (new chunks only) |
| Seaworthy Boats + Collective | 1.1 / 8.67 | tiered boats (both sides) |
| Disasterpiece | 1.1.3 | volcano eruptions (both sides) |
| **season6** (ours) | 1.5.0 | custom mod, see below (both sides) |

Removed: Parry (CIServerModding), tested then dropped as not needed.

### Client pack (`dist/Season6_mods.zip`, 40 jars, built from Hoppy's tested `%APPDATA%\.minecraft\mods`)
Everything above that needs a client side, plus client-only: Sodium 0.9.2, Iris 1.11.4, Mod Menu, ImmediatelyFast, BadOptimizations, EntityCulling, Lighty, EMF/ETF, NotEnoughAnimations, Particle Rain, Subtle Effects, Wakes, Zoomify, BetterStats, PickUpNotifier, DetailArmorBar, EclipseUI, ImmersiveUI, AmbientSounds (+CreativeCore), Sound Physics Remastered, Sounds, Simple Music Control (replaces Music Delay Reducer, no 26.2 build), plus their libs (Fabric Language Kotlin, fzzy_config, YACL, MRU, ShatterLib, TCDCommons). Server-only mods are left out of the zip.
Not available for 26.2: Boss Music Mod (latest 1.21.7).

### Custom mod `season6-mod/` → `season6-<ver>.jar`
One Fabric mod for all our code (details in CLAUDE.md "Custom mod"). Current features:
1. **Seaworthy: block upgrades**: tiers cost 8 storage blocks (any copper block, gold/iron/diamond block; netherite 4 blocks) instead of ingots.
2. **Seaworthy: water-only speed**: tier speed applies only `IN_WATER`; on ice/land boats are vanilla (prevents absurd ice-boat speeds). Boat movement is client-side, so clients need the jar.
3. **Volcano worldgen**: structure `season6:volcano`, procedural cone (basalt/blackstone/tuff, magma streams, crater lava lake, vent). Oceans (as islands) + stony/jagged peaks, ~1 per 2048 blocks, radius 40-75, height 60-100. Tuned in JSON under `src/main/resources/data/season6/`. New chunks only.
4. **Disasterpiece ash/sky**: replaces its `volcanic_ash_1..16` sky biomes with ours (`season6:volcanic_ash_N`: snow-like white_ash, ash fog, sky light → 0), ash cloud 2x wider, post-eruption ash lasts until 7:00 next morning.
5. **Ash = night**: server tracks ash clouds (`AshClouds`); under one, monsters spawn ignoring sky light and undead don't burn.
6. Eruption plume is Disasterpiece's own giant-block mushroom cloud + explosions (unmodified). A particle replacement was tried in 1.4.0 and reverted in 1.5.0; Hoppy prefers the block version.

### Key config (in git)
- `config/serilum/seaworthyboats.json`: `sequentialUpgrades=false`; speeds copper 1.5, iron 2.0, gold 2.75 (gold fast/fragile, iron slow/tough), diamond 5.0, netherite 8.0; armour copper .1, gold .05, iron .3, diamond .5, netherite .8; `materialsPerUpgrade=8`.
- `config/disasterpiece.yml`: `random-types: [volcano]`, `random-every-minutes: 60-120`, `random-biomes: [volcano=ocean|peaks]`, block damage on. Manual: `/disaster summon earth volcano [strombolian|shield|plinian] [x y z]`.

### Open items / ideas
- Volcano slopes are steep for the chosen size; maybe widen radius to 60-110 after seeing them in-game.
- "Ash = night all afternoon" difficulty needs in-game feedback.
- Not verified in-game yet: ash-night mob spawning, ash lasting until morning.
- `start.bat` memory, `.gitignore` for runtime noise (`logs/`, `usercache.json`, `.mixin.out/`, `world*/`).
- `server.properties` on Ayrton's machine has uncommitted edits (hard difficulty, view-distance 64, simulation-distance 32, max-players 69, `level-name=Season 6`, `level-type=minecraft:hard`). Note `minecraft:hard` is not a vanilla level type (valid: `minecraft:normal`, `flat`, `large_biomes`, `amplified`); check it before committing.

---

## How we work (workflow agreements)

- **Existing mods first.** For any feature, search Modrinth for a 26.2 Fabric mod and vet it before writing code. Custom code only when nothing fits; even then prefer patching an existing mod (mixin) over rebuilding it.
- **Vet every jar**: read `fabric.mod.json` (`environment`, `depends` minecraft/fabricloader/fabric-api, library deps) before installing.
- **Test directly on the server** (no single-player step; git is the safety net): drop into `mods/`, boot, read the log.
- **Headless boot tests use a throwaway world**, never the real `world/`: `java -Xmx8G -jar fabric-server-launch.jar --universe <scratch dir> --world <name> nogui`, feed commands on stdin (`locate`, `forceload`, `execute if block`, marker entities + `data get` for heights), then `stop`. Kill old markers between runs (`kill @e[type=marker]`).
- **Patching other mods**: inspect with `javap -c -p -cp <jar> <class>`; mixins live in `net.season6.mixin.<modid>` and are gated by `Season6MixinPlugin` (`isModLoaded`). Patched jars are `compileOnly files('../mods/...')` in `build.gradle`; when a patched mod updates, update that path, rebuild, retest.
- **Version bumps**: bump `season6-mod/gradle.properties` `version`, build, replace the old jar in server `mods/` AND client mods (both are locked while the server/game is running; stop them first).
- **Distribution (dev phase)**: only Hoppy08 and Ayrton play. After any client-side change, rebuild `dist/Season6_mods.zip` (gitignored) from the tested client mods folder; it's shared via Google Drive. Install = empty `.minecraft\mods`, extract zip, use the Fabric 0.20.1 profile.
- **Restart** the server for any mod/config change.

## Gotchas learned
- Fabric's `javapath\java.exe` is a launcher shim: one server shows as two java processes.
- Windows locks loaded jars: swaps fail while the server/client runs.
- A leftover hidden client `javaw.exe` can lock `.minecraft\libraries` and break the Fabric installer: end it in Task Manager → Details.
- `meta.fabricmc.net` occasionally times out; just retry.
- Shaders (e.g. Photon) ignore the brightness slider; adjust in the shader's settings.
- Disasterpiece eruption sounds are in the **Weather** volume category (heard to ~700 blocks).
- 26.2 specifics: `Items.COPPER_BLOCK` is a `WeatheringCopperCollection` (use `.asList()`); `CompoundTag.getInt` returns Optional (use `getIntOr`); names are unobfuscated Mojang names (`Identifier`, not `ResourceLocation`).
- 26.2 datapacks: pack format **107.1**; data folders are singular (`function/`, `item_modifier/`, `tags/item/`). (Carried over from Season 5.)
- Testing tricks that worked in Season 5 (same 26.2/Fabric stack): a small Python bot (offline-mode protocol client that can click, sneak, run commands) for server-side behaviour tests on a throwaway offline-mode server; Loom `runClient` + `--quickPlayMultiplayer <host>` + a temporary screenshot hook for visual checks without a manual client.

---

## Log (append-only, newest at the bottom)

Format: `### YYYY-MM-DD: <who> (<session>): <title>` then what changed, why, how it was tested, follow-ups.

### 2026-11-27/28: Ayrton: repo + first QoL mods
- Created repo `reulayrt/Season_6`; commit `fcdec85` added the initial server set (Alex's Mobs, EasyShulkerBoxes, Crops Love Rain, Lithium, Noisium, Tectonic, Lithostitched + libs). Merged to `master` via PR #1.

### 2026-11-28: Hoppy08 (Claude Code): Season 6 setup, boats, volcanoes
- **CLAUDE.md** rewritten for Season 6 (Season 5 roadmap and mod state dropped; platform, client/server rules, distribution kept).
- **Parry**: installed CIServerModding Parry (server-side), then removed at Hoppy's request.
- **Seaworthy Boats + Collective** installed. Custom mod `season6` created (template: FabricMC example mod, 26.2 branch). Patches: upgrades with blocks; tier speed only in water. Speeds/armour retuned several times by feel (final values above); `sequentialUpgrades` off so gold vs iron is a choice.
- **Client fixes**: removed duplicate Iris/Sodium jars; launcher profile issue (Iris profile uses `iris-reserved`); client Fabric Loader upgraded to 0.20.1 (Fabric Language Kotlin and MRU need ≥0.19.5).
- **Sound mods** reviewed: already had AmbientSounds, Sound Physics Remastered, Sounds, PickUpNotifier; added Simple Music Control (Music Delay Reducer has no 26.2 build); Boss Music Mod unavailable.
- **Volcanoes**: Disasterpiece installed for eruptions (volcano only, 60-120 min, ocean/peaks biomes). Custom `season6:volcano` structure for terrain. Verified on throwaway worlds: Tectonic stony peak (base ~105 → summit ~196, crater lava ~183) and lukewarm-ocean island (floor ~20 → rim ~130, lava ~116).
- **Ash** (v1.3.0): heavier ash-sky biomes, wider and longer cloud.
- **Plume/ash-night** (v1.4.0): particle plume replaces block clouds; ash lasts until next morning; mobs spawn / don't burn under ash. Server-tested (all mixins apply, 0 block displays during a plinian eruption); in-game visuals not yet confirmed.
- Added `.gitignore` (`dist/`), `dist/Season6_mods.zip`, this DEVLOG.

### 2026-11-28: Hoppy08 (Claude Code): revert particle plume (season6 1.5.0)
- Hoppy preferred the original giant-block plume and explosions over the 1.4.0 particle plume. Removed `MushroomCloudMixin` and `VolcanoMixin`; plume is Disasterpiece's default again (original size).
- Kept: ash-sky biomes, 2x cloud, ash until next morning, ash-night mob spawning / no sun burn.
- Built clean; jar swap + zip rebuild queued to run once server and client are closed.

### 2026-11-28: Ayrton (Claude Code): CLAUDE.md + DEVLOG.md are the only shared memory
- Decision: all Season 6 knowledge goes in these two repo files, not Claude's local auto-memory (invisible to the other dev). Added the rule to CLAUDE.md "Shared dev log".
- Ayrton's `~/.claude/CLAUDE.md` now points every session at these files; local `F--Season6` memory just redirects here. **Hoppy08: add the same one-liner to your `~/.claude/CLAUDE.md`** (see CLAUDE.md) and move anything in your local Season 6 memory into these files.
- Ayrton's local memory had no Season 6 entries; moved the still-valid 26.2 notes from Season 5 memory into "Gotchas learned". Replaced the stale "nothing committed since fcdec85" item (merged in PR #2) with a note on the uncommitted `server.properties` edits.

---

## Rules for updating this file (for every Claude session)
1. **Start of session**: `git pull` (or fetch + read the other branch) and read this file fully, including entries by the other developer, before changing anything.
2. **After every meaningful change** (mod added/removed/updated, config changed, custom mod version bump, workflow decision): append a Log entry and update "Current state" to match. Keep entries short: what, why, how tested, follow-ups.
3. Name the developer whose session it was. Use absolute dates.
4. Never rewrite or delete other people's Log entries; "Current state" can be edited by anyone to stay accurate.
5. Commit DEVLOG.md together with the change it describes, so the other side gets both on pull. To avoid merge conflicts, only append at the bottom of the Log.
