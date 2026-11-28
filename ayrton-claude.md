# Ayrton's umbrella (reulayrt)

Owner: **Ayrton**, GitHub `reulayrt` ("Ayrton Reulet"), branch `ayrton`. Only Ayrton's Claude sessions edit this file.
Logan's sessions: read it for context; don't edit it (put notes in `logan-claude.md` or tell Ayrton).

_Last updated: 2026-11-28_

## Areas owned
- The initial QoL / performance / terrain server set: Alex's Mobs (+CodxLib), EasyShulkerBoxes (+PuzzlesLib, ForgeConfigAPIPort), Crops Love Rain, Lithium, Noisium, Tectonic + Lithostitched.
- `server.properties`.
- Explosives in `season6-mod` (`net.season6.explosives`): Super TNT, C4, Grenade, Bomb (in progress, see Log).

## Current state

### Server mods in this area (`mods/`)
| Mod | Version | Side | Notes |
| --- | --- | --- | --- |
| Alex's Mobs + CodxLib | 2.3.0 / 1.6.1 | both | mobs |
| EasyShulkerBoxes + PuzzlesLib + ForgeConfigAPIPort | 26.2.3 / 26.2.5 / 26.2.1 | both | QoL |
| Crops Love Rain | 3.2.2 | server | QoL |
| Lithium, Noisium | 0.25.3 / 2.8.5 | server | performance |
| Tectonic + Lithostitched | 3.0.28 / 1.8.0 | server | terrain overhaul (new chunks only) |

### Ayrton's machine
- Client `%APPDATA%\.minecraft\mods` does NOT yet have Logan's pack (no season6, Seaworthy, Collective, Disasterpiece): install the latest `Season6_mods.zip` before joining.
- `server.properties` has uncommitted local edits: hard difficulty, view-distance 64, simulation-distance 32, max-players 69, spawn-protection 0, `level-name=Season 6`, `level-type=minecraft:hard`. `minecraft:hard` is not a vanilla level type (valid: `minecraft:normal`, `flat`, `large_biomes`, `amplified`); fix before committing. View 64 / simulation 32 is very heavy.

### Claude memory rule (Ayrton's sessions)
- Season 6 knowledge lives only in the repo (`CLAUDE.md` + the developer files), never in Claude's local auto-memory (`~/.claude/projects/*/memory/`), because the other developer's Claude can't see it. Ayrton's global `~/.claude/CLAUDE.md` points every session here.

### Notes / gotchas (carried over from Season 5, same 26.2/Fabric stack)
- 26.2 datapacks: pack format **107.1**; data folders are singular (`function/`, `item_modifier/`, `tags/item/`).
- Testing tricks that worked in Season 5: a small Python bot (offline-mode protocol client that can click, sneak, run commands) for server-side behaviour tests on a throwaway offline-mode server; Loom `runClient` + `--quickPlayMultiplayer <host>` + a temporary screenshot hook for visual checks.

### Open items
- Fix `level-type` in `server.properties`, then commit it.

## Log (append-only, newest at the bottom)

### 2026-11-27/28: repo + first QoL mods
- Created repo `reulayrt/Season_6`; commit `fcdec85` added the initial server set (Alex's Mobs, EasyShulkerBoxes, Crops Love Rain, Lithium, Noisium, Tectonic, Lithostitched + libs). Merged to `master` via PR #1.

### 2026-11-28: shared memory setup, merge of master
- Ayrton's global `~/.claude/CLAUDE.md` now tells every session to read/update the repo docs instead of local Claude memory; local `F--Season6` memory only redirects here.
- Merged `origin/master` (Logan's 1.7.0 boats, per-developer docs). An earlier Ayrton commit had edited `DEVLOG.md`; it was dropped in favour of this file and its content moved here.
