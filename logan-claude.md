# Logan's umbrella (Hoppy08)

Owner: **Logan**, GitHub `Hoppy08`, branch `logan`. Only Logan's Claude sessions edit this file.
Ayrton's sessions: read it for context; don't edit it (put notes in `ayrton-claude.md` or tell Logan).

_Last updated: 2026-11-29_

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
| **season6** (ours) | 1.14.0 | both | custom mod, features below. 1.8.x–1.9.0 were Ayrton's builds (explosives in, then split out). Next: 1.15.0. |

Removed: Parry (CIServerModding), tested then dropped as not needed.

### `season6` mod features
1. **Seaworthy: block upgrades** (`mixin.seaworthy.BoatTierMixin`): tiers cost storage blocks (8 of any copper block / gold / iron / diamond block; netherite 4 blocks) instead of ingots. Hooks `BoatTier.getTierForMaterial` / `getTierUnit`.
2. **Seaworthy: speed table + water-only** (`seaworthy.BoatSpeedContext`, `mixin.seaworthy.*`): copper 1.3, iron 1.7, gold 2.2, diamond 3.2 (~26 b/s), netherite 5.0 (~40 b/s); vanilla boat ≈ 8 b/s. Applied only `IN_WATER` (vanilla on ice/land, else ice boats break). Speeds live in the mod, NOT the Seaworthy config: boats are steered client-side and Seaworthy doesn't sync config, so clients used their own defaults. Clients need the jar.
3. **Volcano worldgen** (`net.season6.volcano`): structure `season6:volcano`, procedural cone (basalt/blackstone/tuff, magma streams, crater lava lake, vent), built per chunk from a seed. Oceans (islands) + stony/jagged peaks, spacing 500 chunks, separation 200 (one candidate per 8000×8000-block cell, ≥3200 apart; with the biome filter, tests found 11k-21k blocks to the nearest), radius 40-75, height 60-100. JSON in `src/main/resources/data/season6/` (`worldgen/structure/volcano.json`, `worldgen/structure_set/volcano.json`, `tags/worldgen/biome/has_structure/volcano.json`). New chunks only. Sits on Tectonic terrain; carves its crater into higher ground.
4. **Volcanic ash cloud** (`net.season6.ash`, `net.season6.client.ash`, `mixin.disasterpiece.VolcanoMixin` + `SkyMixin`, `mixin.client.*`), modelled on Ayrton's Bomb mushroom cloud (explosives mod): Disasterpiece's block-display MushroomCloud is never started and its biome-painted sky (`Sky.darken`) is cancelled. Instead `VolcanoClouds` (server) starts a cloud at the opening blast, keeps it erupting while `darken()` is called, ends the eruption on the long aftermath call (or 20 s of silence), sets the end to 7:00 next morning, syncs it to clients (`VolcanoCloudPayload`, also on join/dimension change) and fades it on `/disaster stop` (`Sky.clear`). Client: ~3,000 textured puffs (`season6:ash_puff`, textures + `far_particle.fsh` copied from explosives) placed every tick by `AshCloudTimeline`: rising eruption column (orange near the vent), flat canopy spreading to ~380 blocks at ~245 above the vent, ash curtains falling from it, ground ash, glowing core. Under the canopy (`AshSky` positional environment layers + `SkyRendererMixin`): ash-grey dark sky, sky light → 0, sun/moon/stars hidden, fog end → 120, heavy ash snowfall around the camera (`season6:ash_flake` + some white_ash; not under roofs). Puffs and flakes live in their own particle groups (`AshGroups`, added to `ParticleEngine.RENDER_ORDER` by `mixin.client.ParticleEngineMixin`) so the eruption's particle flood can't refuse them (vanilla quad group: 16,384 cap, random refusals above 12,288). With an Iris shader pack (Photon ignores vanilla sky/fog/sky-light) `mixin.client.iris.CommonUniformsMixin` reports the ash darkness as `rainStrength` to the shader only → overcast/dark; vanilla rain untouched. Not saved across server restarts.
5. **Ash = night** (`ash.VolcanoClouds.covers`, `MonsterMixin`, `MobMixin`): same timeline as the client; where darkness ≥ 0.5 monsters spawn ignoring sky light and undead don't burn.
6. Rest of the eruption (cone building, lava bombs, rivers, pyroclastic flows, sounds) is Disasterpiece, except: no "clouds look blocky, install a shader" chat prompt (`ShaderCloudsMixin` cancels `ShaderClouds.prompt`), and plinian plume lightning plays only its thunder, no bolt (`VolcanoMixin` cancels `volcanicLightning`), and plinian ash fall no longer turns the ground into grey concrete powder (`VolcanoMixin` cancels `ashLayer` for PLINIAN; lag). History: block plume (≤1.3.0), particle plume (1.4.0), block plume (1.5.0–1.9.0), Ayrton-style ash cloud (1.10.0).
7. **Eruptions only at our volcanoes, plinian only** (`volcano.VolcanoSites`, `mixin.disasterpiece.DisasterControlMixin`, `SettingsMixin`, `VolcanoMixin.findPeak`): every volcano (command, menu, random) goes through `DisasterControl.spawn`; it is moved to the nearest `season6:volcano` vent within 192 blocks (`VolcanoSites.REACH`, inside simulation distance 16) and forced to `plinian`, or refused ("Volcanoes only erupt at a volcano…"). Random volcanoes only pick players within 192 blocks of a vent (`Settings.allowedAt`, replaces `random-biomes`), so no warning signs elsewhere. `findPeak` returns our vent (low ocean-island cones failed Disasterpiece's relief check: "No mountain nearby").

### Config owned
- `config/serilum/seaworthyboats.json`: `sequentialUpgrades=false` (gold vs iron is a choice), armour copper .1, gold .05, iron .3, diamond .5, netherite .8, `materialsPerUpgrade=8`, `boatMaxHealth=20`, `healthPerPlank=2`, `shipyardRange=4`. Speed values here are ignored (kept equal to the mod table for reference).
- `config/disasterpiece.yml`: `random-types: [volcano]`, `random-every-minutes: 120-240` (a roll only erupts if a survival player is within 192 blocks of a volcano, so in practice rare), `random-never` without `plinian`, `random-biomes: []` (placement is the mixin's job), `twists: false` (a twist = "a second one strikes nearby", the extra mountain eruption Logan saw), `chain-reactions` on (earthquake under a volcano), block damage on. Manual: `/disaster summon earth volcano [x y z]` near a volcano (any style name → plinian). Eruption sounds use the Weather volume slider (~700 blocks).

### Client pack (`dist/Season6_mods.zip`, gitignored, shared via Google Drive)
40 jars from Logan's tested `%APPDATA%\.minecraft\mods`: every server mod that needs a client side, plus client-only Sodium 0.9.2, Iris 1.11.4, Mod Menu, ImmediatelyFast, BadOptimizations, EntityCulling, Lighty, EMF/ETF, NotEnoughAnimations, Particle Rain, Subtle Effects, Wakes, Zoomify, BetterStats, PickUpNotifier, DetailArmorBar, EclipseUI, ImmersiveUI, AmbientSounds (+CreativeCore), Sound Physics Remastered, Sounds, Simple Music Control (replaces Music Delay Reducer, no 26.2 build), and libs (Fabric Language Kotlin, fzzy_config, YACL, MRU, ShatterLib, TCDCommons). Not available for 26.2: Boss Music Mod.

### Open items
- Upload the rebuilt `dist/Season6_mods.zip` (2026-11-29: season6 1.14.0 + explosives 1.0.0, 41 jars) to Google Drive. Ayrton needs it: 1.10.0 registers a new particle type (`season6:ash_puff`), so a client still on season6 1.9.0 can't join (unknown registry entry).
- Not verified in-game: 1.14.0 ash snow + darkness after the eruption (with Photon: overcast via rainStrength; without shaders: night-dark), ash-night mob spawning, ash lasting until morning (1.10.0 eruption visuals tested by Logan 2026-11-29: great), random eruptions (need a survival player near a volcano), 1.7.0 boat speeds (tested by Logan 2026-11-29: OK).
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

### 2026-11-28: Season 6 mod plan
- Added `Season6_Mod_Plan.txt` (repo root), updated from the Season 5 plan in Downloads: Season 6 work added (boats + patches, volcano terrain, Disasterpiece eruptions + ash cloud, Tectonic, sound mods, QoL/perf mods, Parry dropped), new Volcanoes section, and an empty Status column in the At a Glance table for both of us to fill in. Shared file: edit only the Status cells / your own rows to avoid conflicts.

### 2026-11-29: synced with Ayrton's explosives split (season6 1.9.0)
- Pulled master (Ayrton's PR #4). Confirmed my 1.7.0 boat speed code was committed (`85fc6f5`) and is inside season6 1.9.0: speed table 1.3/2.2/1.7/3.2/5.0, block upgrades, volcano structure, 16 ash biomes, AshClouds + ash-night mixins; no explosives inside.
- Removed the stray untracked `mods/season6-1.7.0.jar` (duplicate of 1.9.0 → crash; explosives `breaks` season6 <1.9.0). Client: 1.7.0 → 1.9.0 + explosives 1.0.0 from Ayrton's `client_mods_V3` (old jar backed up); client folder now identical to V3. Zip rebuilt.
- Boot test (throwaway world): 62 mods, 0 errors, volcano locates.

### 2026-11-29: volcanic ash cloud modelled on Ayrton's mushroom cloud (season6 1.10.0)
- Logan asked for the volcano smoke/darkness to work like Ayrton's Bomb mushroom cloud, with heavy ashfall and the dark lasting until the next morning; dropping Disasterpiece's own plume was OK.
- Replaced Disasterpiece's block-display MushroomCloud (`VolcanoMixin` redirects `DisasterManager.start` in `Volcano.openingBlast`, so the cloud is never started) and its biome-painted sky (`SkyMixin` cancels `Sky.darken`, feeds `VolcanoClouds` instead; `Sky.clear` → `stopAll`). Eruption itself (cone, bombs, lava, flows, sounds) untouched.
- New: `ash/AshCloudTimeline`, `VolcanoCloudPayload`, `VolcanoClouds` (server), `client/Season6Client`, `client/ash/{AshLayers, AshPuffParticle, VolcanoCloud, AshSky}`, `mixin/client/{ClientLevelMixin, SkyRendererMixin}`; particle `season6:ash_puff`. Structure follows the explosives mod (`CloudTimeline`/`Fallout`/`MushroomCloud`/`FxLayers`/`FalloutSky`); puff textures and `far_particle.fsh` copied from `explosives-mod` (credit Ayrton). `MonsterMixin`/`MobMixin` now use `VolcanoClouds.covers`.
- Removed: `disasterpiece/AshClouds.java` and the 16 `volcanic_ash_*` biomes (the biome-painted sky is gone).
- Built, installed in server `mods/` + `%APPDATA%\.minecraft\mods` (1.9.0 removed both sides), zip rebuilt (41 jars). Boot test: 62 mods, 0 errors; a plinian volcano spawned without mixin errors (Volcano class patched).
- Headless eruption test didn't reach the opening blast: Disasterpiece's volcano `finish()`es at once if there's no mountain nearby ("nowhere"), so summon it at a `season6:volcano` with generated chunks; and the empty server pauses after 60 s (`pause-when-empty-seconds`), freezing the eruption. A test server run from the repo also holds port 25565 + `logs/latest.log`, which blocked Logan's real server start until it was stopped. Verification moves to in-game.

### 2026-11-29: no shader prompt, no volcano lightning (season6 1.11.0)
- Logan tested 1.10.0 in game: ash cloud looks great. Two removals: Disasterpiece's chat prompt ("disaster clouds are blocky… install Complementary") no longer applies since our cloud replaces theirs → `ShaderCloudsMixin` cancels `ShaderClouds.prompt`; plinian eruptions spawned visual lightning bolts in the plume → `VolcanoMixin` cancels `Volcano.volcanicLightning` and plays the bolt's thunder + impact sounds at the same spot instead (sound kept).
- Built, server `mods/` 1.10.0 → 1.11.0; client mods folder 1.10.0 → 1.11.0, zip rebuilt (41 jars). Headless boot (port 25566): 0 errors, plinian volcano spawns with the patched class.

### 2026-11-29: no plinian ground ash (season6 1.12.0)
- Logan: the plinian eruption's "gravel" (Disasterpiece `Volcano.ashLayer`, every 5 ticks: grass/dirt/podzol/sand/coarse dirt/snow under the fallout → light grey concrete powder) is too laggy. Asked first, because plinian is the only style with the ash cloud (`openingBlast` makes the MushroomCloud only for PLINIAN); Logan chose to keep plinian and drop only the ground layer. `VolcanoMixin` cancels `ashLayer` when `style == PLINIAN` (`@Shadow` style); strombolian/shield keep theirs (their fallout is small).
- Server + client 1.11.0 → 1.12.0, zip rebuilt (41 jars). Headless boot (port 25566): 62 mods, 0 errors, plinian volcano spawns with the patched class.

### 2026-11-29: rare volcanoes, eruptions only at them, plinian only (season6 1.13.0)
- Logan: volcanoes should be rare (travel 8000 blocks without finding one), erupt very infrequently, only at volcanoes (a summon had also set off an eruption on a nearby mountain), and only the big plinian kind.
- Structure set: spacing 128 → 500 chunks, separation 64 → 200. Locate from spawn and from (±30000) points: nearest 1,077 (seed luck at spawn), 11,088, 14,591, 21,132 blocks. Old worlds keep their volcanoes as blocks, but eruptions there are refused (placement grid moved): use a new world.
- Config: `twists: false` (cause of the second eruption on a mountain), `random-every-minutes` 60-120 → 120-240, `plinian` removed from `random-never`, `random-biomes: []`.
- Code: `VolcanoSites.ventNear` (`ChunkGenerator.findNearestMapStructure`, radius 1 cell; vent = locate pos + 8, the start chunk middle), `DisasterControlMixin` (relocate + force plinian + refuse, re-calls `spawn` with a guard flag), `SettingsMixin` (`allowedAt` for VOLCANO = near a vent), `VolcanoMixin.findPeak` → our vent.
- Tested (scratch server folder with junctions to `mods/config/libraries/versions` and its own `server.properties`: port 25566, `pause-when-empty-seconds=0`, so the real server and `logs/` are untouched): summon 2,800 blocks away → refused with the message; `strombolian` / `shield` summons 70 blocks from the vent → "Spawned volcano (plinian)"; with the findPeak fix the ash cloud started at the vent (712 92 824) 47 s later; 0 errors. Before the fix the same summon silently ended ("No mountain nearby"; that island cone is only ~31 blocks above sea). Random path not tested headless (needs a survival player).
- Server + client 1.12.0 → 1.13.0, zip rebuilt (41 jars).

### 2026-11-29: ash rain + darkness after the eruption (season6 1.14.0)
- Logan: after eruptions (traits "Lahars", "Earthquake swarm": Disasterpiece `disaster-traits`, random modifiers, not eruption types) no ash rain or darkness followed. Server log was fine (clouds ended with ~18-21k ticks of ash until morning, no `/disaster stop`); so client-side:
  - Ashfall used vanilla white_ash/ash in vanilla's single quad-particle group (cap 16,384; adds randomly refused above 12,288). Disasterpiece's eruption + lahars + quake dust fill it → no ash snow; cloud puffs spawned during the flood could be refused too. Fix: own groups `season6:ash_cloud` / `season6:ash_fall` (26.2 renders only `RENDER_ORDER` groups → `ParticleEngineMixin`, MixinExtras `@ModifyExpressionValue` so it chains with Iris / Particle Rain / Subtle Effects / BadOptimizations, all of which touch ParticleEngine; none redirect that field). New particle `season6:ash_flake` (`AshFlakeParticle`: bigger flakes, sway, settle + fade, min block light 6 so visible at ash-night), ~75/tick × darkness × particle setting within ±32 blocks, plus 20 white_ash.
  - Logan plays with Iris + Photon (`config/iris.properties`), which draws its own sky/lighting: our SKY_COLOR/FOG/SKY_LIGHT_FACTOR changes don't show. Photon does follow `rainStrength`/`wetness` (45/23 uses; also `darknessFactor`/`blindness` only for fog). `CommonUniformsMixin` (`@Pseudo`, Iris `CommonUniforms.getRainStrength`, `require = 0`, gated on `iris` in the plugin) returns max(rain, ash darkness) under the cloud.
  - Server: a late `Sky.darken` after the eruption ended (plume position, y 279) made a second cloud that ended at once (`find` skips ended clouds). `feed` now ignores calls near any cloud.
- Checks: dev client (`runClient`, no Iris) reaches the title screen, particle atlas built, no mixin errors; headless server (scratch folder): summon → one cloud, ended with 24,828 ticks until morning, no duplicate, 0 errors. Not checked: how it looks with Photon (needs Logan in game). Note: `/disaster summon earth volcano <x y z>` needs a variant word before coordinates (`plinian`).
- Server + client 1.13.0 → 1.14.0, zip rebuilt (41 jars).
