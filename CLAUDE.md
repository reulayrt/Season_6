# Minecraft Season 6 Server: Project Context

Shared, stable rules for this repo. Read this before helping.

## Developer files: required

Two developers each work with their own Claude session. Each owns ONE file with everything under their umbrella (areas owned, current state, open items, log):
- **Logan** (GitHub `Hoppy08`, branch `logan`): `logan-claude.md`
- **Ayrton** (GitHub `reulayrt` / "Ayrton Reulet", branch `ayrton`): `ayrton-claude.md`

Rules:
1. **Who am I working for?** Check `git config user.name` (or the current branch). Hoppy08 / `logan` → Logan; reulayrt / Ayrton Reulet / `ayrton` → Ayrton. If unclear, ask.
2. **Start of session**: `git pull` / fetch, then read BOTH developer files (imported below) so you know what the other person changed and how.
3. **Only edit your developer's file.** Never edit the other developer's file. This keeps merges conflict-free.
4. **After every meaningful change** (mod added/removed/updated, config changed, custom-mod version bump, workflow decision): append a dated entry to the Log in your developer's file and update its "Current state" / "Open items". Commit it with the change.
5. Edit this `CLAUDE.md` only for shared, stable rules both developers agree on (platform, workflow, gotchas). Keep it small.
6. Shared resources touched by both (server `mods/`, the custom mod folders `*-mod/`, `dist/Season6_mods.zip`): record what you changed in your own file, and check the other file before changing something they own.

@logan-claude.md
@ayrton-claude.md

## What this is

- A modded Minecraft server run by Logan (Hoppy08) and Ayrton. Both are software engineers.
- Repo: `reulayrt/Season_6`. Holds all server files EXCEPT the world folder.
- The world is not in git (too big). We generate a fresh world for every test, so world data is disposable. Keep `level-name=world`; `world/` is gitignored, so each developer has their own local world.
- Players include less-technical friends, so client install must stay one-click (see Client distribution).

## Platform (do not change without asking)

- Minecraft **26.2**, **Fabric** Loader **0.20.1** (server and clients), Fabric API 0.161.0+26.2
- Java **25** (required for 26.x)
- Players on Windows; launcher is the official Minecraft Launcher (`%appdata%\.minecraft`)
- Server launch: `java -Xms32G -Xmx32G -jar fabric-server-launch.jar nogui` (machine has ~62 GB).
- Clients must use the **Fabric Loader 0.20.1 / 26.2** launcher profile, NOT "Iris & Sodium for 26.2" (that one loads mods from `.minecraft\iris-reserved\26.2`, so the server says "requires Fabric API").

## Client vs server mods

- **Client folder**: `%appdata%\.minecraft\mods` on each player's PC.
- **Server folder**: `mods/` in this repo.
- Each mod's `fabric.mod.json` has `"environment"`: `client` = client only, `server` = server only, `*` = both.
- Mods that add blocks, items or entities must be on BOTH sides.
- Always check `depends` in `fabric.mod.json` for Minecraft version range and library mods.
- Only install builds made for 26.2; builds for older versions crash the game.
- Mods that run client-side logic (e.g. boat movement) read the CLIENT's config; most mods don't sync config from the server.

## Workflow (agreed)

- **Existing mods first.** For any feature, search Modrinth for a 26.2 Fabric mod and vet it before writing code. Custom code only when nothing fits; even then prefer patching an existing mod (mixin) over rebuilding it.
- **Vet every jar**: read `fabric.mod.json` (`environment`, `depends` minecraft/fabricloader/fabric-api, library deps) before installing.
- **Test directly on the server** (no single-player step; git is the safety net): drop into `mods/`, boot, read the log. Restart the server for any mod/config change.
- **Headless boot tests use a throwaway world**, never the real `world/`: `java -Xmx8G -jar fabric-server-launch.jar --universe <scratch dir> --world <name> nogui`, feed commands on stdin (`locate`, `forceload`, `execute if block`, marker entities + `data get` for heights), then `stop`. `kill @e[type=marker]` between runs.
  - Run it from a **scratch server folder**, not the repo root: copy `fabric-server-launch.jar`, `fabric-server-launcher.properties`, `server.jar`, `eula.txt`, junction `libraries/ versions/ mods/ config/` to the repo (`New-Item -ItemType Junction`), and give it its own `server.properties` with `server-port=25566`, `pause-when-empty-seconds=0`, `online-mode=false`. From the repo root a test server takes port 25565 and locks `logs/latest.log` (the real server then fails with "FAILED TO BIND TO PORT"), and with no players the server pauses after 60 s, freezing anything you're testing (disasters, timers).
- Prefer datapack JSON over Java for custom content where possible (enchantments, loot tables, trims, tags, advancements, worldgen are data-driven).
- Back up or regenerate the world when testing mods that add content.

## Custom mods: one jar per mod

Each custom mod is its own Fabric project, mod id and jar, so `mods/` shows which jar holds what (Loom, Java 25, Minecraft 26.2, unobfuscated Mojang names). Feature lists live in the owning developer's file.

| Folder | Mod id → jar | Contains | Owner |
| --- | --- | --- | --- |
| `season6-mod/` | `season6` → `season6-<v>.jar` | Seaworthy boat patches, volcano worldgen (rare, ~8000 blocks apart), Disasterpiece patches (eruptions only at our volcanoes, plinian only), volcanic ash cloud (column, canopy, dark sky + ash snow until morning, ash night) | Logan |
| `explosives-mod/` | `explosives` → `explosives-<v>.jar` | Super TNT, C4, Grenade, Bomb, explosion effects, mushroom cloud | Ayrton |
| `angling-mod/` | `angling` → `angling-<v>.jar` | Special fishing rods (Freshwater, Reef, Deep-Sea, Magma) for Alex's Mobs + Fish of Thieves fish, reel-fight minigame, rod enchantments, Live Well boat tank; fish defined in `data/angling/angling/fish/*.json` | Logan |
| `no_elytra_mending-mod/` | `no_elytra_mending` → `no_elytra_mending-<v>.jar` | Mending can't be applied to an elytra (server only) | Ayrton |
| `backpack-mod/` | `backpack` → `backpack-<v>.jar` | 27-slot personal backpack (`/backpack`, `/bp`, sneak + F, overflow pickup, drops on death); on modded clients a panel above the inventory screen and beside or above every other screen that shows the inventory (chests, furnaces, crafting table, anvil, enchanting, brewing, villager trading, horse...; shift-click and villager payment use it) (port of the Season 5 backpack) | Ayrton |
| `wide_hotbar-mod/` | `wide_hotbar` → `wide_hotbar-<v>.jar` | 15-slot hotbar (6 extra real slots right of slot 9) + 6 tool slots above its left end (tools only: `#wide_hotbar:tool_slot`), wider HUD with hearts/armour above the tool row and food at the right end, panels in the inventory, creative and every other screen that shows the inventory, keys 1 = tool slot 1, 2..0 = hotbar 1-9, status effect list kept clear of its panels; clients without the jar keep 9 slots | Ayrton |
| `stacking-mod/` | `stacking` → `stacking-<v>.jar` | Stacked filled buckets where vanilla would replace the whole stack (powder snow, Alex's Mobs cosmic cod, Fish of Thieves plaque), `#stacking:filled_buckets` tag, potions of Healing / Harming stack to 1 (`#stacking:single_instant_potions`); stack sizes themselves are Sensible Stackables' `config/sensible_stackables/config.toml` | Ayrton |
| `potion_time-mod/` | `potion_time` → `potion_time-<v>.jar` | Drinking a potion or a splash potion from a player / dispenser adds its time to the same effect at the same level, capped at 2 hours (server only; mob, beacon, lingering effects keep vanilla rules) | Ayrton |
| `no_speed_fov-mod/` | `no_speed_fov` → `no_speed_fov-<v>.jar` | The Speed effect no longer widens the FOV; sprinting and other FOV changes stay (client only) | Ayrton |
| `railworks-mod/` | `railworks` → `railworks-<v>.jar` | Faster minecarts (improved minecart physics for every cart, 60 b/s cap, speed-based drag, Momentum I-IV enchantment) and trains (locomotive, boiler car, tender, cargo car, passenger car, chain coupling, station rail) | Logan |
| `lumen-mod/` | `lumen` → `lumen-<v>.jar` | Programmable lights: LED panels/strips, Nanoleaf-style tiles, bulbs + string lights, moving heads, lasers, strobes, fog machines; any colour, synced patterns + stage motion, Light Remote, light groups (16 per console; the remote links to a console, so neighbouring consoles never clash), Light Console (light shows: cues per group on a beat grid, BPM sync; can follow a Phonon speaker's song), Beat Machine (step sequencer with live-synthesized drums / bass / stabs / FX pads, synced to a nearby console) | Logan |
| `beacons-mod/` | `beacons` → `beacons-<v>.jar` | Beacon pyramids up to 8 layers of iron / gold / emerald / diamond, scored by material × layer size with bonuses for switching and completing the cycle, range up to 512 (two cycles, diamond / gold / emerald / iron bottom up) (applied even where the beacon's chunk isn't ticking), `/beacons info <pos>` (server only) | Logan |
| `hellhound-mod/` | `hellhound` → `hellhound-<v>.jar` | Hellhound: fire-immune Nether wolf (wolf subclass) in packs of 3-5 in nether wastes / crimson / warped forests (own pack spawner, not biome spawn lists), neutral to players like wolves (attack when hit), wild ones hunt hoglins and baby piglins, echoey pack howls (own sound, chorus), every bite sets on fire (Fire Aspect I), tamed with blaze rods, bred with porkchops, wears any wolf armor (vanilla + Pet Armor) | Logan |
| `mosquito_swat-mod/` | `mosquito_swat` → `mosquito_swat-<v>.jar` | Swinging your arm (or hitting it) knocks an attached Alex's Mobs Crimson Mosquito off you with a normal full-damage hit from the held item, little knockback so it stays in reach (enchanted knockback kept), no latching on again for 3 s (server only) | Logan |
| `dragons-mod/` | `dragons` → `dragons-<v>.jar` | Dragon boss fights: Glacius, Dragon of Frost, Vorgrath, the Ashen Tyrant and Mythrax, Lord of Dragons, then the Ender Dragon Ascendant, Devourer of Stars (the vanilla Ender Dragon's super form), each in its own arena dimension (permanent night), reached through a golden fog gate at a remote lair (worldgen, one lair per dragon in the whole world, each in its own direction, 10,000-13,000+ blocks out (Vorgrath's in the Nether at ÷ 8): Glacius in snowy biomes, maps from master librarians, 15%; Vorgrath in the Nether, maps from piglin bartering, 1 in 200; Mythrax on a storm island alone in the ocean, the map dropped by an elder guardian killed by a player; the Ascendant's gate stands on the End's main island once the vanilla Ender Dragon has died (the vanilla fight is unchanged) and opens only for a player who has beaten the other three, anyone may follow), 2 phases of ground + air attacks (custom frost particles and a rendered frost-breath jet with a hiss; Glacius' timed frost tempests (sweeping breath passes that raise rime spikes, perching on a pillar top to breathe frost down) and her long-winter phase change (an ice cocoon in a blizzard, a dead stillness, the shattering, an aurora over phase 2); Vorgrath's fire as real timed fire blocks, a rendered flame jet and flame sprites; in her arena Fire Resistance only halves fire and lava damage and you still catch fire; her phase change channels fire in from the pillars and the lava moat, then bursts; Vorgrath's timed sky sieges (circling fireballs, strafe runs, head-down wall cling) and lava floor (open cracks, floods, phase-2 eruptions that throw players up and blow new lava holes); potion effects on bosses last 10 s max; players can build forts and dig the floor in arenas, never the walls, up to 5 blocks above the floor; explosions, Ayrton's explosives included, break only the same blocks; Mythrax is the fast one: yellow lightning drawn by the mod (never vanilla's bolt), a lightning breath beam, dashes and blinks, strikes from the sky on marked spots, static charge that arcs between players standing close, lightning rods that catch strikes, a rainstorm with lightning at sea round his sea-rock arena, his phase change a lightning riff at 150 BPM (strikes on the beat, a drum fill round the spires' rods); the Ascendant fights with the void on an island adrift in it: black holes that drag everyone in (each client pulls its own player), rift steps, portals it hurtles through (wormholes round its pillars, portal runs breathing across the island, portal barrages of void stars), falling stars, void tears through the floor, the eclipse, the rim torn away at its phase change, a deep void drone as its theme; six pillars round its island carry crystals that heal it, and striking one starts that pillar's trial while the dragon can't be hurt: waves of mobs during the fight (its attacks hit them too) or a timed parkour (blinking platforms, void gusts, checkpoints) / target course out in the void while it circles the runners and tears space open beside them, groups sharing kills and targets; boss titles sized to fit the screen), scales with up to 5 players (bigger groups have the advantage), downed/revive, players who leave a running fight can walk back in through the gate (miss the kill, miss the egg), wipe = back outside with nothing lost, one egg per player per kill (plus that dragon's cape from the `capes` mod, looked up by id; the Ascendant gives the Dark Matter Cape, the vanilla Ender Dragon nothing extra; a player's first Ascendant kill always gives its legendary egg): eggs hatch (kept warm by their element) into baby dragon pets that fly round you like a bird (landing beside you when you stand still), with genes (colours, looks, stats like horses), their own XP and a skill tree of moves by element plus a Breath branch (strafing runs, breath from the air, lingering breath, a mini boss siege) (sneak + right-click; a reset costs a Nether Star), breeding (golden apples); common Fire Drakes, 5% the boss's legendary young, one legendary guaranteed after beating all three; box model + keyframe animations generated by `tools/` (node), roars / growls / death cries and Mythrax's lightning sounds built there from public-domain animal, thunder and fire recordings (NPS, USFWS, Wikimedia Commons), hurt cries at most every 4-6 s; boss music from a separate resource pack added at launch (no song files in git) | Logan |
| `capes-mod/` | `capes` → `capes-<v>.jar` | Capes in their own equipment slot (index 85 of the player's `InventoryMenu`, after backpack + wide_hotbar, mixin priority 1200; worn cape in the `capes:worn` attachment), 22 capes with buffs by rarity (common to mythic) found in chest loot everywhere (vanilla and modded chests, more and rarer in end cities, bastions, ancient cities...), the three dragon capes from boss kills (Glacius: resistance, Vorgrath: strength, Mythrax: speed) and the Dark Matter Cape from the Ender Dragon Ascendant (all of their buffs + haste, regeneration), every cape cut to its own shape (narrow at the neck, its own hem: icicles, flame tongues, a lightning zigzag...; 15% longer and 25% wider than vanilla's), animated dragon capes (ice-blue mist, engulfing fire over burning cracks, lightning veins, a nebula with the End's starfield) with Rocket League-style trails while running (a drawn lightning bolt and a ribbon of space behind the Stormcloak and Dark Matter); textures, shapes, overlays and particles generated by `tools/make_assets.js` (node) | Logan |

- **New feature = new mod.** Don't add a new feature to an existing custom mod. Create `<modid>-mod/` at the repo root (copy the Gradle scaffold from an existing one: `gradlew*`, `gradle/wrapper/`, `settings.gradle`, `build.gradle`, `gradle.properties`, `.gitignore`) and add a row to the table above. In it:
  - mod id = jar name = resource namespace (`explosives` → `explosives-1.0.0.jar`, `explosives:bomb`, `assets/explosives/`, `data/explosives/`);
  - Java package `net.season6.<modid>` (with `.client`, `.mixin` under it), mixin config `<modid>.mixins.json`, mixin handler prefix `<modid>$`;
  - its own `version` in its `gradle.properties`, starting at 1.0.0.
- **Changing an existing mod to integrate with a new one is fine** (e.g. a hook in `season6` for a new mod). Keep each jar loadable on its own: gate cross-mod code with `FabricLoader.isModLoaded` / a mixin plugin, and declare `depends` / `recommends` / `breaks` in `fabric.mod.json`.
- **Moving content between mods changes its IDs.** Add Fabric's `Registry.addAlias(oldId, newId)` for moved blocks/items/entities so saved worlds keep them, and `breaks` the old version of the mod it left (see `Explosives.java`).
- Build: `cd <modid>-mod && ./gradlew build` → `build/libs/<modid>-<version>.jar`. Bump that mod's `version` first. Copy the jar to server `mods/` AND client mods / the zip (`environment: *` for anything with blocks/items/entities); remove that mod's old jar on both sides. Two jars of the same mod = duplicate-mod crash.
- Versions are per mod. Only coordinate a bump when both of you change the same mod (say which version you're taking in your file).
- Patches for other mods go in `net.season6.<modid>.mixin.<target modid>` (`season6` keeps its existing `net.season6.mixin.<target modid>`) and are gated by `isModLoaded` in that mod's mixin plugin, so removing the target mod doesn't crash.
- Inspect other mods with `javap -c -p -cp <jar> <class>`. Patched mods are `compileOnly files('../mods/...')` in that project's `build.gradle`; when a patched mod updates, update that path, rebuild, retest.

## Gotchas learned
- Fabric's `javapath\java.exe` is a launcher shim: one server shows as two java processes.
- Windows locks loaded jars: swapping mods fails while the server/client runs. Stop them first.
- A leftover hidden client `javaw.exe` can lock `.minecraft\libraries` and break the Fabric installer: end it in Task Manager → Details.
- `meta.fabricmc.net` occasionally times out; just retry.
- Shaders (e.g. Photon) ignore the brightness slider; adjust in the shader's settings.
- 26.2 dimension types place the sun / moon / stars by environment attributes (`timelines`); a custom dimension with `"timelines": []` and no `minecraft:visual/sun_angle` shows noon, and Iris / Photon follow that attribute (not `fixed_time`). Permanent night: `sun_angle` 180, `moon_angle` 0 (180 hides the moon), `star_angle` 180 in the dimension type's `attributes` (see `dragons-mod` arena dimension types).
- Shader packs draw their own sky and lighting: environment-attribute changes (`SKY_COLOR`, `FOG_COLOR`, `SKY_LIGHT_FACTOR`, as used by the mushroom cloud / ash cloud darkness) don't show with Photon. Photon follows weather: Iris's `rainStrength` (`CommonUniforms.getRainStrength`; season6's `mixin.client.iris.CommonUniformsMixin` raises it under the ash cloud, shader only). Logan plays with Photon.
- Photon also draws `RenderTypes.lightning()` geometry in its own fixed colour (white), ignoring vertex colours; `entityTranslucentEmissive` and beacon beams keep ours. lumen switches its additive glows to emissive translucent while `IrisApi.getInstance().isShaderPackInUse()` (by reflection, `client.ShaderPacks`). The dev client can run Iris + Sodium + Photon: copy the jars into `<mod>/run/mods`, the pack into `run/shaderpacks`, and `iris.properties` into `run/config`.
- Custom particle / render pipelines under an Iris shader pack: Iris has no program for them ("Missing program <pipeline> in override list" in the log) and with Photon they draw nothing, so fall back to vanilla's layer while a pack is on. If that check runs at most once a second (`now - lastCheck > 1000`), don't start `lastCheck` at `Long.MIN_VALUE`: the subtraction overflows negative and the check never runs (dragons `SoftLayer` up to 1.6.0, explosives `FxLayers` up to 1.0.0, season6 `AshLayers` up to 1.14.0). Vanilla's translucent layer under Photon is drawn under Photon's own clouds and fades with its fog, so very high or far particles (the ash canopy) can vanish. A custom particle group in `RENDER_ORDER` renders fine under Iris.
- 26.2 particles: each `ParticleRenderType` group holds at most 16,384 particles and refuses new ones at random above 12,288; all vanilla-style quad particles share one group, so a big effect (Disasterpiece eruption, explosions) can starve others. A custom `ParticleRenderType` gets its own group but only renders if added to `ParticleEngine.RENDER_ORDER` (see season6 `AshGroups` + `mixin.client.ParticleEngineMixin`; Iris, Particle Rain, Subtle Effects and BadOptimizations also patch `ParticleEngine`, so use MixinExtras `@ModifyExpressionValue`, not `@Redirect`).
- Disasterpiece: `/disaster summon <category> <type> <variant> [x y z]`; coordinates need a variant word first. "Lahars", "Earthquake swarm" etc. are traits (`disaster-traits`), not types; `twists` = "a second one strikes nearby".
- Mods that append slots to the player's `InventoryMenu` (backpack: 46..72, wide_hotbar: 73..84) or to other menus (both mods, after the player inventory of every menu that shows it) must add them in the same order on client and server; mixin config order isn't fixed, so order them with mixin `priority` (backpack default 1000, wide_hotbar 1100). Only append after a menu's last own slot: `CrafterMenu` adds its result slot after the inventory, and menus' shift-click code uses fixed slot numbers (chests and horse chests use `slots.size()`).
- Many 26.2 container screens (chests, beacon, brewing stand, enchanting, grindstone, villager, horse, crafter, anvil name box, recipe-book button) place things at `(width - imageWidth) / 2` instead of `leftPos`/`topPos`: moving the window needs those reads patched too (list in `ayrton-claude.md`, Notes).
- Stack sizes come from Sensible Stackables (`uncapStackSize = true`, everything that stacked to 64 is 128; vanilla caps item counts at 99 everywhere else). The server syncs them to clients; changing `uncapStackSize` makes each client restart once on its next join. Don't hard-code 64 or 99 as a stack limit in our mods; `/item replace` still only takes counts up to 99.
- Mixin `@At("TAIL")` is the method's last `return`: an early `return` skips it (e.g. `AbstractContainerScreen.extractTooltip` returns early for empty slots). Use HEAD, or check the bytecode with `javap -c`.
- 26.2 code: `Items.COPPER_BLOCK` is a `WeatheringCopperCollection` (use `.asList()`); `CompoundTag.getInt` returns Optional (use `getIntOr`); `Identifier`, not `ResourceLocation`.
- 26.2 minecarts: vanilla's improved physics (`NewMinecartBehavior`, the `minecart_improvements` experiment) is chosen per cart by `AbstractMinecart.useExperimentalMovement`; railworks forces it on for every cart. Under it the powered-rail boost (+0.06 b/t) and the slowdown (×0.997 ridden / ×0.975 empty) apply at most once per tick, and the cap is `getMaxSpeed`. The server sends each cart's `lerpSteps` (sub-tick positions) to clients, then clears them. `data get` shows a passenger's Pos with its vehicle's x/z; use `execute ... at @s run summon marker` for the real position.
- 26.2 block-entity rendering: `BlockEntityRenderer<T, S extends BlockEntityRenderState>` (extract a state, then `submit`); custom quads via `SubmitNodeCollector.submitCustomGeometry(pose, RenderType, (pose, vertexConsumer) -> ...)`, block models via `BlockModelResolver.update` + `BlockModelRenderState.submit`, beacon-style beams via `BeaconRenderer.submitBeaconBeam`. Translucent render types are depth-sorted per polygon, so overlapping translucent faces (e.g. a frame under a glow) cover each other at random: draw the background opaque (`entitySolid`) and don't overlap. Logan's machine can run the dev-client screenshot check too (see the lumen 1.0.0 log in `logan-claude.md`).
- Custom audio without sound files (lumen `client.audio`, same as Phonon): a sound instance implementing Fabric's `FabricSoundInstance` returns its own `AudioStream` from `getAudioStream`, with a placeholder `Sound` (stream = true) from `resolve` / `getSound`. Mono 16-bit for positional sound; return direct buffers (`BufferUtils.createByteBuffer`, the engine doesn't free them); `read` may return less than asked (the engine queues 4 buffers) and `null` ends the sound.
- Seeded noise in node tools: `seed = (seed * 1103515245 + 12345) >>> 0` overflows doubles (the product is past 2^53), so the generator falls into short cycles and its "noise" is a comb of tones (+28 dB peaks): dragons' 1.10.0 zaps buzzed with it. Use `Math.imul` or mulberry32 (dragons `tools/audio.js` `rng`). Same trap: rebuilding a biquad per block with fresh state clicks at the block rate (a buzz); keep the state and retune.
- Overriding another mod's data file (e.g. a recipe) from our mod: the same path in our jar's `data/` can lose to theirs (lumen's `data/phonon/recipe/speaker.json` did). Put it in a built-in pack instead: `resourcepacks/<name>/` (+ `pack.mcmeta`, min_format [107, 1] / max_format 107 in 26.2) registered with `ResourceLoader.registerBuiltinPack(id, modContainer, PackActivationType.ALWAYS_ENABLED)`; it loads after mod data. Test with a vanilla Crafter on the scratch server.
- Scripted dev-client tests: in 26.2 `tp @s <pos> facing <pos>` aims from the feet, not the eyes (aim 1.62 lower to look at a point); chat output (`data get`, `execute if`) of a client with hidden chat isn't logged anywhere, so read results back from the server console in a second headless run. A client with hidden chat (`chatVisibility:2`) is sent no system chat at all, so a test hook that waits for a chat line never fires: use `chatVisibility:0` there. An idle dev client is capped at 30 FPS (`inactivityFpsLimit:"afk"`), so don't read FPS from it. Client → server custom payloads are capped at 32 KiB: send edits in small packets (lumen console: one cue per packet).
- Fabric connection events in 26.2: `ServerPlayConnectionEvents.JOIN` fires inside `PlayerList.placeNewPlayer` before the player is added to its level, so teleporting them to another dimension there leaves a stale copy registered ("UUID of added entity already exists", that client then stops receiving teleports): defer it to the next server tick. `DISCONNECT` runs on a network thread, not the server thread: for game state, hook `PlayerList.remove` HEAD instead (server thread, before the player is saved; dragons `mixin.PlayerListMixin`).
- `/damage` passes the command source's level to `hurtServer` (the console's is the overworld), not the target's: a damage hook that checks the dimension should use the entity's own `level()`.
- 26.2 `FlyingMoveControl` (parrots, bees, allays) sets full climb or full sink by which side of its target height the mob is, and air damps vertical speed only 2% a tick, so a flyer following a moving target bobs up and down; it also snaps the heading up to 90° a tick. For natural flight write a move control with momentum (dragons `pet.PetFlight`). A move control obeys whoever gave the last order: goals (and their navigation) give theirs during `serverAiStep`, so code that steers from `aiStep` afterwards must hold the `MOVE` goal flag, or the goals' next order wins.
- `.gitignore` rules for root folders must be anchored (`/world/`, `/phonon/`): an unanchored `world/` also ignored a Java package named `world` (dragons' lair code went uncommitted from 1.0.0 to 1.6.0). After adding a source folder, check `git status --ignored` shows nothing under `*-mod/src`.
- Pushing needs collaborator access on `reulayrt/Season_6`; a 403 means the account isn't a collaborator (or the cached token lacks repo scope).

## Client distribution

**Current (development):** only Hoppy08 and Ayrton play. After any mod change, rebuild `dist/Season6_mods.zip` (gitignored) from the tested client mods folder (`%APPDATA%\.minecraft\mods\*.jar`, flat), check it covers every server mod that needs a client side, and they upload it to Google Drive. The install-script flow below is for later, when friends join.

**Later (friends):** friends download 3 files into Downloads and double-click the `.bat`:
1. `Season6_mods.zip`: all client jars (flat or in a subfolder; both work).
2. `install-mods.bat`
3. `install-mods.ps1`

The script finds the user's AppData and Downloads folders, unzips to temp, moves EVERYTHING currently in `.minecraft\mods` to `.minecraft\mods_backup\<timestamp>` (purge, not delete), then copies in all jars from the zip. It refuses to run if Java/Minecraft is running.

Not yet automated: Fabric Loader install. Each friend runs the Fabric installer once for 26.2. Possible future: run `java -jar fabric-installer.jar client -dir "%APPDATA%\.minecraft" -mcversion 26.2` from the script; the blocker is finding a Java runtime (the launcher's bundled one lives in a runtime folder).

These script files are not in the repo yet. Suggest committing them to `client-install/`.

### install-mods.bat
```bat
@echo off
REM Double-click this file to install the mods. Keep it in the same folder as install-mods.ps1.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-mods.ps1"
echo.
pause
```

### install-mods.ps1
```powershell
# Installs the Season 6 modpack:
#   1. Clears the .minecraft\mods folder (old jars are moved to mods_backup\<date-time>, not deleted)
#   2. Unzips Season6_mods.zip from Downloads into the now-empty mods folder

$ZipName = 'Season6_mods'   # name of the zip, without .zip

$UserName  = $env:USERNAME
$AppData   = [Environment]::GetFolderPath('ApplicationData')
$McDir     = Join-Path $AppData '.minecraft'
$ModsDir   = Join-Path $McDir 'mods'
$BackupDir = Join-Path $McDir ('mods_backup\' + (Get-Date -Format 'yyyy-MM-dd_HH-mm-ss'))

try {
    $Downloads = (New-Object -ComObject Shell.Application).NameSpace('shell:Downloads').Self.Path
} catch {
    $Downloads = Join-Path $env:USERPROFILE 'Downloads'
}

Write-Host ""
Write-Host "Hi $UserName! Installing Season 6 mods..." -ForegroundColor Cyan

if (-not (Test-Path $McDir)) {
    Write-Host "Couldn't find a .minecraft folder. Run Minecraft once, then try again." -ForegroundColor Red
    exit 1
}
if (Get-Process -Name javaw, java -ErrorAction SilentlyContinue) {
    Write-Host "Minecraft looks like it's running. Close it first, then run this again." -ForegroundColor Red
    exit 1
}

$zip = Get-ChildItem -Path $Downloads -Filter "$ZipName*.zip" -File |
       Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $zip) {
    Write-Host "Couldn't find $ZipName.zip in $Downloads" -ForegroundColor Red
    exit 1
}

Write-Host "  Zip:  $($zip.FullName)"
Write-Host "  To:   $ModsDir"
Write-Host ""

$Temp = Join-Path $env:TEMP ("Season6_mods_" + [guid]::NewGuid())
try {
    Expand-Archive -LiteralPath $zip.FullName -DestinationPath $Temp -Force
} catch {
    Write-Host "Couldn't unzip the file. It may be incomplete - try downloading it again." -ForegroundColor Red
    exit 1
}

$jars = @(Get-ChildItem -Path $Temp -Filter '*.jar' -File -Recurse)
if ($jars.Count -eq 0) {
    Write-Host "The zip doesn't contain any .jar files." -ForegroundColor Red
    Remove-Item $Temp -Recurse -Force
    exit 1
}

New-Item -ItemType Directory -Force -Path $ModsDir | Out-Null
$old = @(Get-ChildItem -Path $ModsDir -Force)
if ($old.Count -gt 0) {
    New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
    $old | Move-Item -Destination $BackupDir -Force
    Write-Host "  Cleared mods folder ($($old.Count) item(s) backed up)" -ForegroundColor DarkYellow
    Write-Host ""
}

foreach ($jar in $jars) {
    Copy-Item -LiteralPath $jar.FullName -Destination $ModsDir -Force
    Write-Host "  [installed] $($jar.Name)" -ForegroundColor Green
}

Remove-Item $Temp -Recurse -Force

Write-Host ""
Write-Host "Done! $($jars.Count) mod(s) installed." -ForegroundColor Cyan
if ($old.Count -gt 0) { Write-Host "Old mods are in: $BackupDir" -ForegroundColor DarkYellow }
Write-Host "Launch Minecraft with the Fabric 26.2 profile." -ForegroundColor Cyan
```

The script has not been run on a real Windows machine yet; test it before sharing.

## How we like to work
- We are software engineers; skip basics, be direct.
- Before adding a mod, check its `fabric.mod.json` (environment, Minecraft range, dependencies).
- Back up / regenerate the world when testing mods that add content.


