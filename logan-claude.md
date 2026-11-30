# Logan's umbrella (Hoppy08)

Owner: **Logan**, GitHub `Hoppy08`, branch `logan`. Only Logan's Claude sessions edit this file.
Ayrton's sessions: read it for context; don't edit it (put notes in `ayrton-claude.md` or tell Logan).

_Last updated: 2026-11-29_

## Areas owned
- Boats: Seaworthy Boats + Collective, and the boat code in `season6-mod`.
- Volcanoes: `season6:volcano` worldgen, Disasterpiece eruptions, ash sky / ash-night code.
- The `season6-mod/` custom mod overall (build, versioning, mixin plugin), unless agreed otherwise.
- Fishing: the `angling-mod/` custom mod, Fish of Thieves (+ YACL), Biolith.
- Client pack `dist/Season6_mods.zip` (built from Logan's tested client) and the client-only mods in it.

## Current state

### Server mods in this area (`mods/`)
| Mod | Version | Side | Notes |
| --- | --- | --- | --- |
| Seaworthy Boats + Collective | 1.1 / 8.67 | both | tiered boats; Collective is its library |
| Disasterpiece | 1.1.3 | both | volcano eruptions only |
| **season6** (ours) | 1.14.0 | both | custom mod, features below. 1.8.x–1.9.0 were Ayrton's builds (explosives in, then split out). Next: 1.15.0. |
| **angling** (ours) | 1.1.0 | both | fishing rods + reel fights + Live Well, features below. Next: 1.2.0. |
| Fish of Thieves | 26.2.2.2 | both | 10 Sea of Thieves fish species × 5 variants, bait, fish plaques, banana/coconut/mango trees; its fish are only caught with angling rods |
| YACL | 3.9.7 | both | config library (Fish of Thieves needs it on the server too) |
| Biolith | 3.7.0-beta.1 | server | biome placement library: Fish of Thieves' Tropical Island biome (coconut trees). Beta; tested with Tectonic: biome generates |

Removed: Parry (CIServerModding), tested then dropped as not needed.

### `season6` mod features
1. **Seaworthy: block upgrades** (`mixin.seaworthy.BoatTierMixin`): tiers cost storage blocks (8 of any copper block / gold / iron / diamond block; netherite 4 blocks) instead of ingots. Hooks `BoatTier.getTierForMaterial` / `getTierUnit`.
2. **Seaworthy: speed table + water-only** (`seaworthy.BoatSpeedContext`, `mixin.seaworthy.*`): copper 1.3, iron 1.7, gold 2.2, diamond 3.2 (~26 b/s), netherite 5.0 (~40 b/s); vanilla boat ≈ 8 b/s. Applied only `IN_WATER` (vanilla on ice/land, else ice boats break). Speeds live in the mod, NOT the Seaworthy config: boats are steered client-side and Seaworthy doesn't sync config, so clients used their own defaults. Clients need the jar.
3. **Volcano worldgen** (`net.season6.volcano`): structure `season6:volcano`, procedural cone (basalt/blackstone/tuff, magma streams, crater lava lake, vent), built per chunk from a seed. Oceans (islands) + stony/jagged peaks, spacing 500 chunks, separation 200 (one candidate per 8000×8000-block cell, ≥3200 apart; with the biome filter, tests found 11k-21k blocks to the nearest), radius 40-75, height 60-100. JSON in `src/main/resources/data/season6/` (`worldgen/structure/volcano.json`, `worldgen/structure_set/volcano.json`, `tags/worldgen/biome/has_structure/volcano.json`). New chunks only. Sits on Tectonic terrain; carves its crater into higher ground.
4. **Volcanic ash cloud** (`net.season6.ash`, `net.season6.client.ash`, `mixin.disasterpiece.VolcanoMixin` + `SkyMixin`, `mixin.client.*`), modelled on Ayrton's Bomb mushroom cloud (explosives mod): Disasterpiece's block-display MushroomCloud is never started and its biome-painted sky (`Sky.darken`) is cancelled. Instead `VolcanoClouds` (server) starts a cloud at the opening blast, keeps it erupting while `darken()` is called, ends the eruption on the long aftermath call (or 20 s of silence), sets the end to 7:00 next morning, syncs it to clients (`VolcanoCloudPayload`, also on join/dimension change) and fades it on `/disaster stop` (`Sky.clear`). Client: ~3,000 textured puffs (`season6:ash_puff`, textures + `far_particle.fsh` copied from explosives) placed every tick by `AshCloudTimeline`: rising eruption column (orange near the vent), flat canopy spreading to ~380 blocks at ~245 above the vent, ash curtains falling from it, ground ash, glowing core. Under the canopy (`AshSky` positional environment layers + `SkyRendererMixin`): ash-grey dark sky, sky light → 0, sun/moon/stars hidden, fog end → 120, heavy ash snowfall around the camera (`season6:ash_flake` + some white_ash; not under roofs). Puffs and flakes live in their own particle groups (`AshGroups`, added to `ParticleEngine.RENDER_ORDER` by `mixin.client.ParticleEngineMixin`) so the eruption's particle flood can't refuse them (vanilla quad group: 16,384 cap, random refusals above 12,288). With an Iris shader pack (Photon ignores vanilla sky/fog/sky-light) `mixin.client.iris.CommonUniformsMixin` reports the ash darkness as `rainStrength` to the shader only → overcast/dark; vanilla rain untouched. Not saved across server restarts.
5. **Ash = night** (`ash.VolcanoClouds.covers`, `MonsterMixin`, `MobMixin`): same timeline as the client; where darkness ≥ 0.5 monsters spawn ignoring sky light and undead don't burn.
6. Rest of the eruption (cone building, lava bombs, rivers, pyroclastic flows, sounds) is Disasterpiece, except: no "clouds look blocky, install a shader" chat prompt (`ShaderCloudsMixin` cancels `ShaderClouds.prompt`), and plinian plume lightning plays only its thunder, no bolt (`VolcanoMixin` cancels `volcanicLightning`), and plinian ash fall no longer turns the ground into grey concrete powder (`VolcanoMixin` cancels `ashLayer` for PLINIAN; lag). History: block plume (≤1.3.0), particle plume (1.4.0), block plume (1.5.0–1.9.0), Ayrton-style ash cloud (1.10.0).
7. **Eruptions only at our volcanoes, plinian only** (`volcano.VolcanoSites`, `mixin.disasterpiece.DisasterControlMixin`, `SettingsMixin`, `VolcanoMixin.findPeak`): every volcano (command, menu, random) goes through `DisasterControl.spawn`; it is moved to the nearest `season6:volcano` vent within 192 blocks (`VolcanoSites.REACH`, inside simulation distance 16) and forced to `plinian`, or refused ("Volcanoes only erupt at a volcano…"). Random volcanoes only pick players within 192 blocks of a vent (`Settings.allowedAt`, replaces `random-biomes`), so no warning signs elsewhere. `findPeak` returns our vent (low ocean-island cones failed Disasterpiece's relief check: "No mountain nearby").

### `angling` mod features (`angling-mod/`, package `net.season6.angling`)
1. **Rods** (`AnglingRodItem extends FishingRodItem`, `RodType`): Freshwater (iron, 128 dur.), Reef (gold + prismarine shard, 192), Deep-Sea (diamond + shark tooth, 320; recipe only loads with Alex's Mobs), Magma (netherite scrap + blaze rods, 512, fireproof; fishes in lava). Recipe pattern = vanilla rod with the key item top-left (and bottom-left for Reef/Deep-Sea). The vanilla fishing rod is unchanged, except it never lands Fish of Thieves fish (re-rolled: `FishingHookMixin.angling$vanillaRodVanillaFish`).
2. **What bites** (`FishPicker`, data `data/angling/angling/fish/*.json`, dynamic registry `angling:fish`, server-only): on a bite with a special rod, 80% (+5%/Lure of the Deep) is one of the rod's fish if any matches here (rod, biome / not_biomes, weather, day/night, water/lava), else the rod's extras table `angling:gameplay/<rod>_extras` (vanilla junk + treasure/books; Magma: nether junk/treasure incl. rare netherite scrap / ancient debris) handed out instantly by vanilla `retrieve`. Fish of Thieves fish are `loot_filter` entries (roll `minecraft:gameplay/fishing/fish` until that species comes out: keeps FoT's biome/weather/variant rules, e.g. Stormfish only in thunderstorms). Fish whose mod isn't installed are skipped.
   - Freshwater (not ocean/beach): Small/Medium Catfish (raw catfish), Large Catfish (live, from its bucket), Terrapin/Triops/Pupfish (buckets), Mudskipper + Alligator Snapping Turtle (swamps), FoT Pondie/Wildsplash.
   - Reef: Flying Fish, Mantis Shrimp (live), Mimic Octopus (bucket) in warm/lukewarm oceans + beaches; Lobster, Comb Jelly, FoT Splashtail/Plentifin/Islehopper/Ancientscale in any ocean/beach.
   - Deep-Sea (oceans): Blobfish (common), Hammerhead + Frilled Shark (live), Orca (cold oceans), Giant Squid (deep ocean, night), Cachalot Whale (deep, w1), FoT Wrecker/Stormfish/Battlegill.
   - Magma (lava): Devilfish anywhere; Nether: Stradpole (bucket), Strider (live), Laviathan (live, 6★).
3. **Reel fight** (`Fights`, `FishingHookMixin.retrieve` HEAD): the hook stays out and its bite is frozen (`catchingFish` cancelled). Bar starts at 15%; each fresh right-click press (client edge-detects the use key, `ReelClickPayload`, max 1 counted per tick; holding doesn't count) adds 1/clicks; it drains `drain`/s (×3 while the fish thrashes, more often for higher stars); fill it before `seconds` run out. Difficulty by stars (clicks / drain / seconds): 1★ 12/.03/10, 2★ 20/.04/11, 3★ 28/.05/12, 4★ 36/.065/13, 5★ 45/.08/15, 6★ 60/.07/20 (needed ≈ 1.6 → 7 clicks/s). Win: catch + XP (2×stars + 0-4), rod -1 (-2 live). Lose: escapes, rod -3. Cancelled if you switch item, the hook breaks or you go >48 blocks away. HUD (`FightHud`, above the hotbar): name + stars, bar, time.
4. **Catches** (`Rewards`): items fly to you like vanilla (lava catches fireproof). Live catches (`entity`) are yanked out toward you; in a boat you get their `boat_items` instead (shark teeth, ink, ambergris, scutes…).
5. **Enchantments** (`data/angling/enchantment`, special rods only, in `#minecraft:non_treasure` → enchanting table / books / trades): Strong Reel (+20% per click/level), Steady Line (−15% drain, +1.5 s/level), Lure of the Deep (+5% rod fish, rare fish ×1.3/level), Trophy Hunter (15%/level: an extra fish, or trophy items on top of a live catch). Vanilla Lure, Luck of the Sea, Unbreaking, Mending, Vanishing also apply (rods added to `enchantable/*` tags).
6. **Lava** (Magma rod): `FishingHookMixin.angling$lavaIsWater` makes lava count as water for the bobber; extras/catches out of lava are invulnerable item entities so they don't burn.
7. **Live Well** (`well.LiveWellEntity`, `well.LiveWells`, `mixin.AbstractBoatMixin`): craftable tank (iron, iron / planks, water bucket, planks / 3 planks; stacks to 16). Right-click any boat or raft with a free seat → a `angling:live_well` entity rides in the back seat (chest boats have no free seat; vanilla boats, so Seaworthy tiers work). A live catch landed while STANDING on that boat (not riding) goes into the tank (entity saved as NBT, 4 max; full → yanked out as before). Sitting in the boat still gives boat items. Right-click tank (not holding a rod): contents; sneak + right-click: release the last fish 2 blocks to the boat's right, in the water; punch: take it off (only when empty). Boat broken / picked up (Seaworthy sneak-pickup) → tank drops as an item and frees its fish. Bubbles above it while it holds fish. Model = `angling:live_well` block (no block item), drawn by `client.LiveWellRenderer`.
8. Admin: `/angling roll <freshwater|reef|deep_sea|magma> [count]` simulates bites at your position (which fish, how often); server log on start: `Angling: N fish definitions {...}`.

### Config owned
- `config/serilum/seaworthyboats.json`: `sequentialUpgrades=false` (gold vs iron is a choice), armour copper .1, gold .05, iron .3, diamond .5, netherite .8, `materialsPerUpgrade=8`, `boatMaxHealth=20`, `healthPerPlank=2`, `shipyardRange=4`. Speed values here are ignored (kept equal to the mod table for reference).
- `config/disasterpiece.yml`: `random-types: [volcano]`, `random-every-minutes: 360-600` (6-10 h; a roll only erupts if a survival player is within 192 blocks of a volcano, so rare unless someone lives next to one), `random-never` without `plinian`, `random-biomes: []` (placement is the mixin's job), `twists: false` (a twist = "a second one strikes nearby", the extra mountain eruption Logan saw), `chain-reactions` on (earthquake under a volcano), block damage on. Manual: `/disaster summon earth volcano [x y z]` near a volcano (any style name → plinian). Eruption sounds use the Weather volume slider (~700 blocks).

### Client pack (`dist/Season6_mods.zip`, gitignored, shared via Google Drive)
40 jars from Logan's tested `%APPDATA%\.minecraft\mods`: every server mod that needs a client side, plus client-only Sodium 0.9.2, Iris 1.11.4, Mod Menu, ImmediatelyFast, BadOptimizations, EntityCulling, Lighty, EMF/ETF, NotEnoughAnimations, Particle Rain, Subtle Effects, Wakes, Zoomify, BetterStats, PickUpNotifier, DetailArmorBar, EclipseUI, ImmersiveUI, AmbientSounds (+CreativeCore), Sound Physics Remastered, Sounds, Simple Music Control (replaces Music Delay Reducer, no 26.2 build), and libs (Fabric Language Kotlin, fzzy_config, YACL, MRU, ShatterLib, TCDCommons). Not available for 26.2: Boss Music Mod.

### Open items
- Upload the rebuilt `dist/Season6_mods.zip` (2026-11-29: season6 1.14.0 + explosives 1.0.0 + angling 1.1.0 + Fish of Thieves, 43 jars) to Google Drive. Ayrton needs it: angling and Fish of Thieves add items/blocks/entities, so a client without them can't join.
- Not verified in-game: angling 1.1.0 Live Well (attach, store while standing on the boat, release, look of the tank model + water texture); angling 1.0.0 (reel fight feel + HUD, click rate, live catches on land vs boat items, Magma rod bobber in lava, vanilla rod never giving FoT fish, enchantments in the table), Fish of Thieves trees/biome, 1.14.0 ash snow + darkness after the eruption (with Photon: overcast via rainStrength; without shaders: night-dark), ash-night mob spawning, ash lasting until morning (1.10.0 eruption visuals tested by Logan 2026-11-29: great), random eruptions (need a survival player near a volcano), 1.7.0 boat speeds (tested by Logan 2026-11-29: OK).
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

### 2026-11-29: shared lessons → CLAUDE.md
- Workflow: headless tests from a scratch server folder (junctions to `libraries/versions/mods/config`, own `server.properties`: port 25566, `pause-when-empty-seconds=0`) so they don't block the real server or freeze when empty.
- Gotchas: shader packs ignore environment-attribute sky darkening (affects Ayrton's mushroom cloud too; Photon follows Iris `rainStrength`); 26.2 particle group cap + `RENDER_ORDER`; Disasterpiece command syntax / traits / twists.
- Custom-mods table: season6 row updated (rare volcanoes, eruption patches, ash snow).

### 2026-11-29: fishing overhaul (angling 1.0.0, + Fish of Thieves, YACL, Biolith)
- Logan: special rods per fish group, vanilla fishing unchanged, reel minigame (spam right-click to fill a timed bar, harder per fish) only for the new fish, books/junk/treasure still caught instantly, rod enchantments. Decisions: Alex's Mobs + Fish of Thieves fish; small catches = items, big ones live from land but items in a boat; Magma rod; special rods catch only their group (no cod/salmon).
- Looked first: Stardew Fishing / Better Fishing (minigame for all fishing, no rod groups), Fishing Frontier / Fishing Expansion / Fishing Paradise (loot/enchants/rods, no reel, nothing for Alex's Mobs creatures). Nothing fit → new mod `angling` (one jar per feature).
- Fish of Thieves 26.2.2.2 (needs YACL on both sides) + Biolith 3.7.0-beta.1 (server) for its Tropical Island biome; banana/mango trees come in jungles without it. FoT injects its fish into vanilla fishing loot; angling re-rolls them off the vanilla rod. FoT also patches FishingHook / FishingRodItem (bait, shoals); angling uses Inject/WrapOperation only and calls vanilla for casting/extras, so FoT bait still works on special rods. 26.2 gotcha: `ItemStack.is(Item)` is now `is(Object)` in bytecode (first boot failed on that injection).
- Headless (scratch server, 75 mods, 0 errors): `Angling: 32 fish definitions {deep_sea 9, freshwater 10, magma 4, reef 9}`; tropical_island locates (6,268 blocks); `/angling roll` ×300: river → catfish/terrapin/triops/pupfish/pondie; warm ocean reef → flying fish/lobster/comb jelly/mantis shrimp/mimic octopus/splashtail/plentifin; ocean in thunder deep-sea → stormfish + sharks; Nether lava magma → devilfish/stradpole/strider/laviathan; freshwater rod in lava → extras only. First deep-sea roll in plain/warm ocean was 100% Hammerhead (blobfish/frilled were deep-ocean only; FoT wrecker/battlegill rarely qualify) → Blobfish (w24) and Frilled Shark (w4) now any ocean: ~70% blobfish, ~30% sharks.
- Installed: server `mods/` (angling, FoT, YACL, Biolith), client (angling, FoT); zip rebuilt (43 jars).

### 2026-11-29: reel fight could never be won (angling 1.0.1)
- Logan (Reef rod, all enchants): bar reached full/green but the fish never came in. Cause: a click clamps progress to exactly 1.0, then `Fights.tick` drained before its `>= 1.0` check, so the check never passed. Fix: the win check runs at the start of the tick, before the drain.
- Server + client 1.0.0 → 1.0.1, zip rebuilt (43 jars). Not yet re-tested in game.

### 2026-11-29: Live Well for boats (angling 1.1.0)
- Logan: live deep-sea catches pulled up while standing on a boat suffocate on deck; wanted a craftable water tank for any boat to catch and carry fish in, sitting-in-boat behaviour unchanged. Nothing on Modrinth for 26.2. Kept in `angling` (part of the fishing feature, not a separate feature).
- Design: the tank is its own entity riding the boat's back seat, so it works on every boat/raft (and Seaworthy tiers) without touching boat code; `AbstractBoatMixin` keeps it in the back seat even alone. Catch → spawned as before, then saved (`Entity.save` → CompoundTag) into the tank and discarded; release = `EntityType.loadEntityRecursive` + fresh UUID. Seaworthy uses sneak + empty hand on the boat for pickup, so the tank's controls are on the tank entity itself.
- Headless (scratch server, 75 mods, 0 errors): boat summoned with a tank holding hammerhead + cod → kill boat → tank item dropped, both fish spawned in the water; a tank with an orca survived save + restart still riding its boat; seat offset checked with markers at the tank's real position (alone: 0.6 back; boat at 90°: behind the pig). Note: `data get` shows a passenger's Pos with the vehicle's x/z (vanilla saves it that way), use `execute ... at @s run summon marker`. Not testable headless: catching into the tank (needs a player standing on a boat), the model.
- Server + client 1.0.1 → 1.1.0, zip rebuilt (43 jars).

### 2026-11-29: rarer random eruptions
- Logan: 2-4 h was still too often for someone living next to a volcano. `config/disasterpiece.yml` `random-every-minutes` 120-240 → 360-600 (a roll every 6-10 h of uptime; still only erupts with a survival player within 192 blocks of a vent). Config only, takes effect on server restart.
