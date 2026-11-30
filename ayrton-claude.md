# Ayrton's umbrella (reulayrt)

Owner: **Ayrton**, GitHub `reulayrt` ("Ayrton Reulet"), branch `ayrton`. Only Ayrton's Claude sessions edit this file.
Logan's sessions: read it for context; don't edit it (put notes in `logan-claude.md` or tell Ayrton).

_Last updated: 2026-11-29_

## Areas owned
- The initial QoL / performance / terrain server set: Alex's Mobs (+CodxLib), EasyShulkerBoxes (+PuzzlesLib, ForgeConfigAPIPort), Crops Love Rain, Lithium, Noisium, Tectonic + Lithostitched.
- Anti-grief rules: No Enderman Grief, NoCropTrample, and the custom `no_elytra_mending` mod (`no_elytra_mending-mod/`).
- `server.properties`.
- The **`explosives` mod** (`explosives-mod/`, jar `explosives-<v>.jar`): `net.season6.explosives` (common), `.client` (effects), `.mixin` (+ `.mixin.client`), `assets/explosives`, `data/explosives`, `tools/make_explosive_assets.py`.
- The **`backpack` mod** (`backpack-mod/`, jar `backpack-<v>.jar`): `net.season6.backpack`, `.client`, `.mixin` (+ `.mixin.client`), `assets/backpack`. Ported from the Season 5 mod (`F:\Season5\mod-source`, `season5.backpack`).
- The **`wide_hotbar` mod** (`wide_hotbar-mod/`, jar `wide_hotbar-<v>.jar`): `net.season6.wide_hotbar`, `.client`, `.mixin` (+ `.mixin.client`), `assets/wide_hotbar`.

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
- **backpack 1.0.0** (Ayrton). `mods/backpack-1.0.0.jar`. `environment: *`: required on the server, optional on clients (no registry entries, so clients without it can still join).
- **wide_hotbar 1.0.0** (Ayrton). `mods/wide_hotbar-1.0.0.jar`. `environment: *`: needed on both sides for 15 slots; a client without it can still join and keeps 9 slots (same handshake idea as the backpack).
- **season6** is Logan's again (1.14.0 on master; see `logan-claude.md`). History: Ayrton built 1.8.0/1.8.1 (explosives inside season6) and 1.9.0 (explosives taken out). Never keep two season6 jars side by side (duplicate mod crash).
- `explosives` declares `breaks: season6 <1.9.0`, so an old season6 jar (which still contains the explosives) can't load next to it.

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

### Backpack (backpack 1.0.0)
Port of the Season 5 mod's backpack (`F:\Season5\mod-source`, package `season5.backpack`), same behaviour, renamed to the Season 6 conventions (`net.season6.backpack`, `backpack$` prefix, channel `backpack:hello_v1`, save key `backpack_items`, lang `container.backpack.backpack`). The Season 5 world isn't carried over, so there's no data migration.
- Every player has a personal 27-slot backpack, saved in their player data (`backpack_items`).
- Open it as a chest window with `/backpack`, `/bp`, or **sneak + F** (swap-hands key; the swap is cancelled). Works for vanilla clients too.
- **Overflow pickup** (`ItemEntityMixin`, `@WrapOperation` on `Inventory.add` in `ItemEntity.playerTouch`): items that don't fit in the inventory go into the backpack.
- **Death**: backpack contents drop like the inventory (Curse of Vanishing items vanish); kept with `keepInventory`; carried over on respawn / End exit (`ServerPlayerMixin.restoreFrom`).
- **Panel** (modded clients only): the 27 slots are appended to the player's `InventoryMenu` after vanilla's slot 45 (menu slots 46..72), drawn as a chest-style panel above the E screen (`InventoryScreenMixin`; the window moves down 37 px, recipe book + button follow). Shift-click moves backpack ↔ inventory; armour/shields still equip first; with a full backpack it falls back to vanilla inventory ↔ hotbar. During login the server sends `backpack:hello_v1` only to clients that registered the channel, and both sides add the slots only then, so vanilla clients (or mismatched versions) keep the vanilla menu. Bump the channel name if the slot layout ever changes.
- Creative inventory: the "Survival Inventory" tab hides the backpack slots and shift-click stays vanilla; creative players use `/backpack`.
- Other mods hooking the same places coexist: Collective `@Inject`s at the same `Inventory.add` call, PuzzlesLib wraps `playerTouch`, ImmersiveUI/ShatterLib only change per-slot rendering in `AbstractContainerScreen`.

### Wide hotbar (wide_hotbar 1.0.0)
Ayrton asked for a 15-slot hotbar, drawn wider (same slot size) rather than squeezed into the old width, also in creative. Nothing on Modrinth for 26.2 does that: BiggerHotbar, LongHotbar, Double Hotbar and HotterBar are client-side tricks that borrow inventory rows (9 at a time) by swapping items. So it's a new mod with 6 real extra slots.
- **Storage**: 6 new slots in the player's `Inventory`, inventory indices **43..48** (vanilla: 0..35 items, 36..42 equipment). Hotbar positions 1-15 = indices 0..8, 43..48. `Inventory.selected` holds the index, so code doing `getItem(getSelectedSlot())` works; `getContainerSize()` is 49, so `/clear`, curse of vanishing, keepInventory copy (`replaceWith`) and `Container` iteration include them. Saved in player data as `wide_hotbar_items`; `SelectedItemSlot` can be 43..48. Drop on death like the inventory.
- `InventoryMixin` (core): get/set/remove for 43..48; `Inventory.isHotbarSlot` is true for 43..48 (global: vanilla's held-slot packet handler, pick block, creative screen and other mods then accept them); vanilla's `items.get/set(selected)` in `getSelectedItem`/`setSelectedItem`/`addAndPickItem`/`pickSlot`/`add` are redirected (`@WrapOperation`, no cancels, so the Sounds mod's hotbar sound still plays). Only for players with the client mod: pickups fill slots 1-9, then 10-15, then the main inventory (then the backpack); pick block searches 1-15 first and uses the next empty of all 15 slots.
- **Server packets**: `handleSetCarriedItem` accepts 43..48 (vanilla: "tried to set an invalid carried item"); `handleSetCreativeModeSlot` accepts the extra InventoryMenu slots (vanilla: 1..45 only); `AbstractContainerMenu.doClick` does the SWAP (hotbar key over a slot) for buttons 43..48 (vanilla: 0..8, 40).
- **Handshake**: channel `wide_hotbar:hello_v1`, like the backpack. Without it (vanilla client, old version) the player keeps 9 slots and nothing is put into 10-15; a saved selection 43..48 loads as slot 1.
- **InventoryMenu slot order**: both mods append slots at the end of the `InventoryMenu` constructor, and client and server must append in the same order. `InventoryMenuMixin` has `priority = 1100`, so it runs after the backpack's (default 1000): backpack = menu slots 46..72, hotbar 10-15 = 73..78 (46..51 without the backpack). The backpack hard-codes 46..72, so anything else that appends slots to `InventoryMenu` must come after both (priority > 1100).
- **HUD** (`WideHotbarHud`, replaces Fabric's `VanillaHudElements.HOTBAR` when the handshake is on, else vanilla): 302 px bar (vanilla 182) built from pieces of vanilla's `hud/hotbar` sprite (so resource packs apply), same 20 px slots, items via vanilla `Hud.extractSlot` (pop animation, counts, durability). Offhand slot and attack indicator move out with the bar's ends; hearts, food, XP bar and armour stay where vanilla puts them. Immersive UI's sliding selection box only knows 9 slots (it computes x from `getSelectedSlot()` itself), so our bar draws its own box and slides it when Immersive UI is installed and its `enableHotbarSelectorAnimation` is on (read by reflection).
- **Selecting**: scroll wheel cycles all 15; keys 1-9 vanilla; new key mappings "Hotbar Slot 10..15" (Controls → Inventory) default `0`, `-`, `=`, and 13-15 unbound. The same keys swap with slots 10-15 over a slot in any container screen, like 1-9.
- **Screens**: survival inventory (E) and creative show slots 10-15 in a chest-style panel attached to the right of the window on the hotbar row. If a 6-wide row doesn't fit on screen (e.g. recipe book open at a high GUI scale) it becomes 3x2, then 2x3, then one column, filled left to right, top to bottom, last row on the hotbar row. Slot positions are set every frame (`Slot.x/y` made mutable by `SlotAccessor`). Creative item tabs: 6 extra slots in the `ItemPickerMenu`; after every click the client pushes changed InventoryMenu slots to the server (vanilla only pushes 1-9 after a drag); shift-click on a hotbar slot clears it (vanilla found the hotbar as "the last 9 slots"). Creative "Survival Inventory" tab: the wrapped extra slots are moved onto the panel each frame (the backpack mod hides everything from menu slot 46 on at -2000, which is fine for its own slots). Chests and other containers don't show slots 10-15 (use E), but the 10-15 keys swap into them there.
- Not covered: shift-click from the main inventory only moves into slots 1-9 (vanilla); the creative saved-toolbars (C/X + number) save 9 slots.

### Ayrton's machine
- Ayrton plays with the launcher profile **"Season 6 (Fabric + mods)"**, game dir `%APPDATA%\.minecraft-season6` (NOT `%APPDATA%\.minecraft`, whose mods folder is an old incomplete set). That folder has the full pack (older season6 jars in `mods_backup\`).
- `server.properties` (committed in `32ffc61`): hard difficulty, view-distance 32, simulation-distance 16, max-players 69, spawn-protection 0, entity-broadcast-range 1000%, chat/command spam threshold 1, motd "Season 6", `level-name=world`. Only the auto-written timestamp line changes when the server runs.
- World folder is `world/` (gitignored). Each developer runs their own local world; it is never shared through git.

### Claude memory rule (Ayrton's sessions)
- Season 6 knowledge lives only in the repo (`CLAUDE.md` + the developer files), never in Claude's local auto-memory (`~/.claude/projects/*/memory/`), because the other developer's Claude can't see it. Ayrton's global `~/.claude/CLAUDE.md` points every session here.

### Notes / gotchas
- 26.2 datapacks: pack format **107.1**; data folders are singular (`function/`, `item_modifier/`, `tags/item/`). (Season 5)
- **Lithium replaces the exposure raycast inside vanilla `ServerExplosion`** (`world.explosions.entity_raycast`). Vanilla TNT on this server then does less damage in some setups (target just above a floor: 6-7 instead of 29.4). Our tiers call vanilla's original `getSeenPercent`; in open air they're exactly 2x/4x TNT.
- 26.2 entity collision: `Entity.move` only zeroes/bounces collided velocity on the authoritative side (`restituteMovementAfterCollisions`, `getEntityBounciness`); detect collisions by comparing intended vs actual displacement.
- 26.2 client: camera is `gameRenderer.mainCamera()`; HUD toggle is `gui.hud.toggle()`; `/execute if` prints `Test passed. Count: N`.
- Headless tests: `/forceload add` takes at most 256 chunks per command; entities in chunks that aren't loaded/ticking (player teleported away, chunk freshly force-loaded) don't tick, so a lit explosive there just waits. Chunk generation stalls the server thread, so console commands batch up: sync on a `say <marker>` line.
- Visual checks that worked: minimal server copy (Fabric API + the custom jars only, flat, offline) + Loom `runClient --args="--quickPlayMultiplayer localhost:<port>"`, run in the mod's own folder (e.g. `explosives-mod`), + a temporary client hook that sends commands and calls `Screenshot.grab` on a tick schedule (removed after testing). A visible game window opens; keep hands off it. Production client jars work in the dev client (26.x is unobfuscated): copy the pack into `run/mods` (minus fabric-api, which Loom provides) to test against the real client set. `run/options.txt` needs `onboardAccessibility:false` or quick-play never starts. 26.2 client names: `gui.setScreen` / `gui.screen()`, `gameMode.handleContainerInput(..., ContainerInput.QUICK_MOVE, ...)`, `gameRenderer.mainRenderTarget()`.

### Open items
- Logan (owns the zip): add `backpack-1.0.0.jar` and `wide_hotbar-1.0.0.jar` to `dist/Season6_mods.zip` (both optional for joining: without backpack there's no panel in the E screen, only `/backpack`; without wide_hotbar the player has 9 slots).
- Wide hotbar, still to see in real play: how the 302 px bar and the panel look at Ayrton's GUI scale 5 (screenshots were at the dev window's scale 2), the Immersive UI-style sliding box, multiplayer (other players seeing the item held in 10-15).
- In-game check with real players: jumping on crops as a player (only mobs were tested headless), anvil with a Mending book + elytra (only `/enchant` was tested headless; both use `canEnchant`), the backpack's creative inventory tab (untested in Season 6), grenade throw feel, how dark it gets under the cloud with Iris shaders on, Bomb balance (one bomb = 8 grenades = 32 C4 = 1,152 diamonds + a nether star).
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

### 2026-11-29: backpack mod (backpack 1.0.0), CLAUDE.md conflict fix
- Rebased `ayrton` on master (Logan's angling + volcano work). The rebase left conflict markers in `CLAUDE.md`'s custom-mod table, and they were committed and pushed in `f874535`. Fixed: the table now has season6, explosives, angling, no_elytra_mending and backpack.
- Ported the Season 5 backpack into its own mod `backpack` (`backpack-mod/`, see "Backpack" above). Mixin targets were checked against every Season 6 server and client mod first (Collective, PuzzlesLib, Alex's Mobs, Lithium, ImmersiveUI, ShatterLib, CreativeCore, EclipseUI): no conflicts.
- Tested with a throwaway server (scratch folder, port 25566, all Season 6 server mods plus backpack) and a Loom dev client running the full `.minecraft-season6` client pack (minus fabric-api), scripted by a temporary tick hook (removed afterwards). All checks passed, 0 errors:
  - Handshake: the client menu has 73 slots.
  - Overflow: with the inventory full of stone, `/give` diamonds + golden apples landed in backpack slots 0-1, and `data get entity @s backpack_items` showed them.
  - Shift-click: backpack → inventory (blocked while the inventory is full) and inventory → backpack both work; an iron chestplate still equips.
  - `/backpack` and sneak + F open a 27-slot chest window, and F doesn't swap hands.
  - Death: the backpack's diamonds and golden apples dropped, the Curse of Vanishing sword didn't, and the backpack was empty after respawn.
  - Restart: 7 emeralds in the backpack survived `/stop` and a new server start.
  - Screenshots: the panel renders above the inventory with ImmersiveUI/EclipseUI/Sodium/Iris loaded.
- The dev client's `run/` needs `options.txt` with `onboardAccessibility:false`. With a fresh `run/`, the accessibility onboarding screen blocks `--quickPlayMultiplayer` (the client sits on the title screen forever). The explosives `run/options.txt` works.
- Installed: server `mods/backpack-1.0.0.jar`; `.minecraft-season6\mods` + `backpack-1.0.0.jar`. Also removed a stale `season6-1.9.0.jar` that sat next to `season6-1.14.0.jar` there (duplicate mod crash), backed up to `mods_backup\2026-11-29_21-15-41`.
- Piping `stop` into the server console logs "An unexpected error occurred while trying to execute that command" after the save. It already happened before the backpack (2026-11-27 log) and is harmless.

### 2026-11-29: 15-slot hotbar (wide_hotbar 1.0.0)
- Ayrton: hotbar with 15 slots instead of 9, drawn wider with the same box size (not 15 squeezed into the old width), also in creative. Modrinth had only client-side mods that borrow inventory rows by swapping items (BiggerHotbar, LongHotbar, Double Hotbar, HotterBar), so new mod `wide_hotbar` (`wide_hotbar-mod/`), 6 real extra slots; design in "Wide hotbar" above.
- Checked every server and client jar for code touching the same places: ImmersiveUI's hotbar selector animation (`Hud.extractItemHotbar`, recomputes x from `getSelectedSlot()`, so our HUD draws and slides its own box), Sounds (`setSelectedSlot`/`pickSlot` RETURN, kept working by not cancelling those), Fabric's HUD wrapper and scroll event, TRansition `InventoryUtil` (unused helpers), Alex's Mobs + PickUpNotifier `getFreeSlot` (only compare with -1), Collective's FakePlayer handler (subclass, unaffected).
- Tested with the scratch server (all server mods + backpack + wide_hotbar, fresh world `hbtest`) and a Loom dev client with the full `.minecraft-season6` pack, scripted by a temporary tick hook (removed). 0 errors in every server and client log:
  - Handshake: client menu 79 slots, backpack at 46, hotbar 10 at 73 (order identical on both sides).
  - Pickups: with 1-9 full, `/give` diamonds landed in 10 and stacked (5 + 2), emeralds in 11; `data get entity @s wide_hotbar_items` matched.
  - Selecting: key `0` → 10, `-` → 11; server `SelectedItemSlot` 43 and `execute if items entity @s weapon.mainhand diamond` passed; scroll 9→10, 15→1, 1→15, 15→14.
  - Using: placed cobblestone from slot 12 (count 10 → 9, block there), Q dropped one.
  - Pick block (survival): selects slot 13 holding the block; an item in the main inventory moved into the empty slot 15 and got selected. Creative pick block put a new block into slot 10 and selected it.
  - E screen: slot 15 → main inventory by clicks, back with the slot-15 key (SWAP 48). Panel on the hotbar row (screenshot); with the recipe book open at GUI width 427 it became one column and fit; clicking the panel border doesn't count as outside (no item dropped).
  - Death: 7 diamonds in slot 10 dropped as one 7-stack (same as 7 emeralds in vanilla slot 1), golden apples dropped, a Curse of Vanishing sword didn't, slots empty after respawn. keepInventory kept them.
  - Creative item tab: click an item into 10, slot-11 key on an item → full stack, shift-click clears 10, dragging a stack over 12 and 13 split it 32/32, all confirmed by server `data get`; creative "Survival Inventory" tab: moved 12 → main inventory, server agreed. Creative panel was 3x2 at that width (screenshot).
  - Restart: emeralds in 10, diamonds in 11 and slot 11 selected survived `/stop` + start.
  - Client without backpack and wide_hotbar (explosives-mod dev client + the pack minus both jars): joined, saved selection 43 loaded as slot 1, the item saved in slot 10 stayed in the save (and `/clear` reached it), new pickups went to the main inventory, `/bp` opened the backpack, stayed connected. That also covers the backpack's vanilla-client case.
  - Default keys `0`, `-`, `=` aren't used by any of the 83 key mappings in the pack or in Ayrton's options.
- Installed: server `mods/wide_hotbar-1.0.0.jar`; `.minecraft-season6\mods\wide_hotbar-1.0.0.jar`.
