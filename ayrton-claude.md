# Ayrton's umbrella (reulayrt)

Owner: **Ayrton**, GitHub `reulayrt` ("Ayrton Reulet"), branch `ayrton`. Only Ayrton's Claude sessions edit this file.
Logan's sessions: read it for context; don't edit it (put notes in `logan-claude.md` or tell Ayrton).

_Last updated: 2026-11-28_

## Areas owned
- The initial QoL / performance / terrain server set: Alex's Mobs (+CodxLib), EasyShulkerBoxes (+PuzzlesLib, ForgeConfigAPIPort), Crops Love Rain, Lithium, Noisium, Tectonic + Lithostitched.
- Anti-grief rules: No Enderman Grief, NoCropTrample, and the custom `no_elytra_mending` mod (`no_elytra_mending-mod/`).
- `server.properties`.
- The **`explosives` mod** (`explosives-mod/`, jar `explosives-<v>.jar`): `net.season6.explosives` (common), `.client` (effects), `.mixin` (+ `.mixin.client`), `assets/explosives`, `data/explosives`, `tools/make_explosive_assets.py`.

## Current state

### Server mods in this area (`mods/`)
| Mod | Version | Side | Notes |
| --- | --- | --- | --- |
| Alex's Mobs + CodxLib | 2.3.0 / 1.6.1 | both | mobs |
| EasyShulkerBoxes + PuzzlesLib + ForgeConfigAPIPort | 26.2.3 / 26.2.5 / 26.2.1 | both | QoL |
| Crops Love Rain | 3.2.2 | server | QoL |
| Lithium, Noisium | 0.25.3 / 2.8.5 | server | performance |
| Tectonic + Lithostitched | 3.0.28 / 1.8.0 | server | terrain overhaul (new chunks only) |
| No Enderman Grief (Jodek, MIT) | 3.1.1 | server | data only: empties `#minecraft:enderman_holdable`, so endermen pick up nothing. Other mob griefing (creepers etc.) unchanged; `mobGriefing` stays on |
| NoCropTrample (Murqin, MIT) | 1.5-26.2 | server | cancels farmland → dirt when an entity lands/jumps on it (players and mobs, crops and empty farmland). Water, lava, pistons, drying out still work. `config/nocroptrample.json` (all three `prevent*` true); `/nocroptrample` (ops) |
| **no_elytra_mending** (ours) | 1.0.0 | server | `Enchantment.canEnchant` / `isSupportedItem` say no for Mending on an elytra (anvil, `/enchant`, loot). Elytras that already have Mending keep it. Creative players bypass anvil checks (vanilla) |

### Custom mod versions (on the `ayrton` branch)
- **explosives 1.0.0** (Ayrton's own mod; versions are Ayrton's to bump). `mods/explosives-1.0.0.jar`.
- **no_elytra_mending 1.0.0** (Ayrton). `mods/no_elytra_mending-1.0.0.jar`. Server-only (`environment: server`), not in the client zip.
- **season6 1.9.0**: built by Ayrton only to take the explosives out; otherwise identical to 1.8.1 (Logan's 1.7.0 boats/volcano/ash code, untouched). `mods/season6-1.9.0.jar`; 1.8.1 removed. Logan: season6 is yours again; take 1.10.0+ for your next change, and don't add `season6-1.7.0.jar` (two season6 jars = duplicate mod crash). History: Ayrton used 1.8.0/1.8.1 for explosives-inside-season6.
- `explosives` declares `breaks: season6 <1.9.0`, so an old season6 jar (which still contains the explosives) can't load next to it.
- Client zip still needs both jars (see Open items).

### Explosives (explosives 1.0.0)
TNT stays vanilla. Each tier is TNT scaled by numbers (not "several TNT side by side"):

| Block / item | Recipe | Power ("radius") | Damage | Fuse | Blocks |
| --- | --- | --- | --- | --- | --- |
| Super TNT (diamond-blue TNT) | TNT pattern, diamonds instead of sand (5 gunpowder + 4 diamonds) | 8 | 2x TNT | 4 s | drop like TNT (gamerule) |
| C4 (tan brick, detonator, antenna, red LED; beeps) | 9 Super TNT (3x3) | 16 | 4x TNT | 4 s | drop like TNT |
| Grenade (item, thrown like a snowball) | 4 C4 in any 2x2 | 32 | 8x TNT | 5 s after the throw | vaporized |
| Bomb (finned casing, radiation badge; beeps faster) | 8 Grenades in a ring around a nether star | 128 | 32x TNT | 10 s | vaporized |

- **Damage**: vanilla's TNT damage formula at the same relative distance (distance / reach), times the multiplier, so it is exactly 2x/4x/8x/32x TNT; reach is 2 x power like vanilla (Bomb hurts out to 256 blocks). Knockback, blast protection, exposure raycasts are vanilla. Because vanilla adds +1 damage even fully behind cover inside the reach, the Bomb does at least 32 (x1.5 on hard) to everything within 256 blocks unless armour stops it.
- **Blocks** (`BigExplosion`): same per-block costs as vanilla rays (air 0.75/block, solid = resistance + 1.05), computed for every block in reach instead of 1352 rays, so big blasts make round craters, obsidian/bedrock still stop them, water absorbs them. Strength per direction is power x 0.95..1.35 (vanilla's 0.7..1.3 per ray behaves like ~1.2 because many rays cross each block). Grenade/Bomb spread over ticks with an 18-22 ms/tick budget and break blocks outward as a shockwave; vaporized blocks skip per-block neighbour updates, then the crater edge gets one update pass (water flows in, sand falls). Containers still spill; explosives in range chain-prime.
- **Ignition**: blocks extend `TntBlock`, so flint & steel, fire charge, redstone, fire spread, flaming arrows/projectiles, other explosions, dispensers all work. `TntBlockMixin` reroutes the static prime to keep our block state + fuse; lit ones are vanilla `PrimedTnt` carrying our block state (saved with the entity), and `PrimedTntMixin` swaps in our explosion.
- **Effects** (client, `ExplosionEffects`): escalating flash, fireballs, shockwave dust rings, sparks, smoke columns, screen flash, camera shake that arrives with the blast wave, layered vanilla sounds delayed at the speed of sound. Custom particles use pipelines with `shaders/core/far_particle.fsh` (fog as if 4x closer) so huge smoke is visible past render distance; falls back to vanilla layers when an Iris shader pack is active.
- **Mushroom cloud** (Bomb only, `MushroomCloud` + shared `CloudTimeline`): rises 30 s until the cap tops out 512 blocks above the bomb, hangs, thins out from 90 s, gone at 120 s. Under it (radius ~200) the sky/fog go smoky dark, sky light factor → 0 (night lighting), sun/moon/stars hidden (`ClientLevelMixin`, `SkyRendererMixin`); server side `Fallout` makes it night for monster spawning and stops undead burning (`FalloutMonsterMixin`, `FalloutMobMixin`). The darkness follows the viewer's position (standing under it), it is not a per-block shadow visible from outside. Clouds re-sync to players who join or change dimension.
- IDs are `explosives:super_tnt`, `explosives:c4`, `explosives:bomb`, `explosives:grenade` (item + entity). Up to season6 1.8.1 they were `season6:*`; `Explosives.init` registers Fabric registry aliases from the old IDs, so worlds saved with 1.8.x keep placed blocks, items and lit explosives.
- Assets: `explosives-mod/tools/make_explosive_assets.py` (pure Python, no Pillow) generates all textures (Super TNT = vanilla TNT palette swapped to diamond colours, read from the Loom cache jar) and the C4/Bomb block models. Rerun after editing it.

### Ayrton's machine
- Ayrton plays with the launcher profile **"Season 6 (Fabric + mods)"**, game dir `%APPDATA%\.minecraft-season6` (NOT `%APPDATA%\.minecraft`, whose mods folder is an old incomplete set). That folder has the full pack; `season6-1.9.0.jar` + `explosives-1.0.0.jar` installed 2026-11-28 (older season6 jars in `mods_backup\`).
- `server.properties` has uncommitted local edits: hard difficulty, view-distance 64, simulation-distance 32, max-players 69, spawn-protection 0, entity-broadcast-range 1000%, chat/command spam threshold 1, motd "Season 6". `level-type` is back to `minecraft:normal` and `level-name` is `world` (same as committed). View 64 / simulation 32 is very heavy.
- World folder is `world/` (gitignored). Each developer runs their own local world; it is never shared through git.

### Claude memory rule (Ayrton's sessions)
- Season 6 knowledge lives only in the repo (`CLAUDE.md` + the developer files), never in Claude's local auto-memory (`~/.claude/projects/*/memory/`), because the other developer's Claude can't see it. Ayrton's global `~/.claude/CLAUDE.md` points every session here.

### Notes / gotchas
- 26.2 datapacks: pack format **107.1**; data folders are singular (`function/`, `item_modifier/`, `tags/item/`). (Season 5)
- **Lithium replaces the exposure raycast inside vanilla `ServerExplosion`** (`world.explosions.entity_raycast`). Vanilla TNT on this server then does less damage in some setups (target just above a floor: 6-7 instead of 29.4). Our tiers call vanilla's original `getSeenPercent`; in open air they're exactly 2x/4x TNT.
- 26.2 entity collision: `Entity.move` only zeroes/bounces collided velocity on the authoritative side (`restituteMovementAfterCollisions`, `getEntityBounciness`); detect collisions by comparing intended vs actual displacement.
- 26.2 client: camera is `gameRenderer.mainCamera()`; HUD toggle is `gui.hud.toggle()`; `/execute if` prints `Test passed. Count: N`.
- Headless tests: `/forceload add` takes at most 256 chunks per command; entities in chunks that aren't loaded/ticking (player teleported away, chunk freshly force-loaded) don't tick, so a lit explosive there just waits. Chunk generation stalls the server thread, so console commands batch up: sync on a `say <marker>` line.
- Visual checks that worked: minimal server copy (Fabric API + the custom jars only, flat, offline) + Loom `runClient --args="--quickPlayMultiplayer localhost:<port>"`, run in the mod's own folder (e.g. `explosives-mod`), + a temporary client hook that sends commands and calls `Screenshot.grab` on a tick schedule (removed after testing). A visible game window opens; keep hands off it.

### Open items
- Logan (owns the zip): rebuild `dist/Season6_mods.zip` with `season6-1.9.0.jar` + `explosives-1.0.0.jar` (remove every other season6 jar). Clients without `explosives` can't join (unknown registry entries).
- In-game check with real players: jumping on crops as a player (only mobs were tested headless), anvil with a Mending book + elytra (only `/enchant` was tested headless; both use `canEnchant`), grenade throw feel, how dark it gets under the cloud with Iris shaders on, Bomb balance (one bomb = 8 grenades = 32 C4 = 1,152 diamonds + a nether star).
- Decide whether to commit the local `server.properties` edits (shared file: agree with Logan first).
- Logan's open item about `.gitignore` runtime noise (`logs/`, `usercache.json`, `ops.json`, `.mixin.out/`) is still open; only `world/` was added.

## Log (append-only, newest at the bottom)

### 2026-11-27/28: repo + first QoL mods
- Created repo `reulayrt/Season_6`; commit `fcdec85` added the initial server set (Alex's Mobs, EasyShulkerBoxes, Crops Love Rain, Lithium, Noisium, Tectonic, Lithostitched + libs). Merged to `master` via PR #1.

### 2026-11-28: shared memory setup, merge of master
- Ayrton's global `~/.claude/CLAUDE.md` now tells every session to read/update the repo docs instead of local Claude memory; local `F--Season6` memory only redirects here.
- Merged `origin/master` (Logan's 1.7.0 boats, per-developer docs). An earlier Ayrton commit had edited `DEVLOG.md`; it was dropped in favour of this file and its content moved here.

### 2026-11-28: explosives (season6 1.8.0)
- No existing 26.2 mod fit (custom blocks with exact damage scaling + custom effects + mushroom cloud), so added to `season6`: Super TNT, C4, Grenade, Bomb (table above). Version 1.8.0; jar in `mods/`, 1.4.0 removed.
- Tested on a throwaway copy of the server (all server mods, Tectonic world):
  - Damage at relative distance 0.375: TNT 29.4375, Super TNT 58.875, C4 117.75 (exact 2x/4x; vanilla power-8 TNT gives 57.875).
  - Crater in solid dirt (blocks cleared from center): TNT 3, Super TNT 5.3, C4 11.
  - Ignition: redstone, flaming arrow (plain arrow doesn't), dispenser, chain reaction all prime the right tier; Bomb fuse 200.
  - Grenade: arcs, lands, rolls to a stop, explodes at 5.0 s.
  - Bomb on a Tectonic mountain top: 108,106 blocks over 100 ticks (scan 676 ms, destroy 190 ms, edges 98 ms total), server stayed at 5-7 ms avg tick, P99 91 ms.
  - 0 errors in log.
- Visual check with the dev client: all models/textures render; C4/grenade/Bomb effects; mushroom cloud visible from 620 blocks; under the cloud it's night-dark with the sun hidden; outside it's normal daylight; cloud fades out by 2 min.
- Joining with a client still on season6 1.4.0 fails with "Received 12 registry entries that are unknown to this client" (the new blocks/items/entity/particles). Fixed on Ayrton's client by installing 1.8.0 in `.minecraft-season6\mods`. Everyone needs 1.8.0.

### 2026-11-28: Bomb recipe uses grenades (season6 1.8.1)
- Bomb is now 8 Grenades in a ring around a nether star (was 8 C4). Recipe-book unlock triggers on holding a Grenade. Cost: 1,152 diamonds + nether star.
- Verified on the test server with a vanilla Crafter: grenade ring + star crafts a Bomb, the old C4 ring crafts nothing, 0 errors. 1.8.1 installed in server `mods/` and Ayrton's `.minecraft-season6\mods` (1.8.0 backed up). Recipes come from the server and registries didn't change, so a 1.8.0 client can still join, but everyone should use 1.8.1.

### 2026-11-28: world folder renamed, `world/` gitignored
- Setting `level-name=Season 6` had made the server generate `Season 6/` in the repo root, which git doesn't ignore. Renamed it to `world/`, set `level-name=world` again, and added `world/` to `.gitignore`, so each developer keeps their own local world and it never gets committed. Note for Logan: if you ever change `level-name`, ignore that folder too.

### 2026-11-28: explosives split into their own mod (explosives 1.0.0, season6 1.9.0)
- Agreed rule (now in `CLAUDE.md`, "Custom mods: one jar per mod"): every new custom feature is its own mod in its own `<modid>-mod/` folder and jar; existing mods may be changed to integrate with it.
- Moved all explosives code, assets, data and the asset tool from `season6-mod/` to the new `explosives-mod/` (mod id `explosives`, package `net.season6.explosives`, `explosives.mixins.json`). IDs changed `season6:*` → `explosives:*`, with registry aliases for the old ones. season6 1.9.0 = 1.8.1 minus explosives (no client entrypoint any more).
- Tested on a throwaway server (all server mods): a world saved with season6 1.8.1 (placed Super TNT/C4/Bomb, chest of explosives, a lit C4 entity) reopened with season6 1.9.0 + explosives 1.0.0 → all came back as `explosives:*` with facing kept; grenade-ring recipe crafts a Bomb; redstone primes Super TNT; grenade explodes on its fuse; 0 errors/warnings. Dev client (minimal server): blocks/grenade textured, C4/grenade/Bomb effects, mushroom cloud and darkness under it all render; no missing-resource lines in the client log.
- Installed: server `mods/` (season6-1.8.1 removed) and `.minecraft-season6\mods` (1.8.1 backed up to `mods_backup\2026-11-28_20-02-52`).

### 2026-11-28: no enderman grief, no crop trampling, no Mending on elytras
- Modrinth first: No Enderman Grief 3.1.1 and NoCropTrample 1.5-26.2 fit (jars vetted: fabric.mod.json, tag file, mixin bytecode, config defaults). Nothing existed for elytra Mending → new custom mod `no_elytra_mending` 1.0.0 in its own `no_elytra_mending-mod/` (first mod made under the one-jar-per-mod rule). No vanilla setting does any of this without side effects (`mobGriefing=false` would also stop creepers, villagers farming, etc.).
- All three are server-side only; clients and the zip don't change.
- Tested on the throwaway server (all server mods), then again without the three jars as a baseline:

| Check | With mods | Without (baseline) |
| --- | --- | --- |
| grass in `#enderman_holdable` | no | yes |
| cows dropped 5 blocks on wheat / carrots / empty farmland (plus a zombie dropped 10 blocks on the wheat) | all stay farmland, crops intact | all trampled |
| water / lava flowing into wheat | breaks it | breaks it |
| `/enchant` Mending on elytra | "Elytra cannot support that enchantment" | applied |
| Unbreaking on elytra, Mending on pickaxe | applied | applied |

- 10 endermen penned on grass for 60 s picked up nothing either way (not a sensitive test); the tag check is what matters (vanilla `EnderMan` take-block goal requires that tag). 0 errors/warnings with the mods.
- Installed in server `mods/` + `config/nocroptrample.json` (defaults).
