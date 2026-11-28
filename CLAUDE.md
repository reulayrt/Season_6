# Minecraft Season 6 Server: Project Context

Read this before helping with this repo.

## Shared dev log: required

Two developers (Hoppy08 and Ayrton) each work with their own Claude session. `DEVLOG.md` is the shared memory between them.
- **Start of every session**: pull/fetch, then read `DEVLOG.md` in full (current state, workflow, other developer's entries) before making changes.
- **After every meaningful change** (mods, configs, custom mod, workflow decisions): append a Log entry to `DEVLOG.md` and update its "Current state" section. Commit it with the change.
- Follow the update rules at the bottom of `DEVLOG.md` (append-only log, name the developer, absolute dates).
- **These two files are the only memory for this project.** Don't save Season 6 knowledge to Claude's local auto-memory (`~/.claude/projects/*/memory/`); the other developer's Claude can't see it. Stable rules/setup → `CLAUDE.md`; state, workflow, gotchas, history → `DEVLOG.md`. Each developer's global `~/.claude/CLAUDE.md` should point here (one line: "For Season 6 work, read and update `F:\Season6\CLAUDE.md` and `DEVLOG.md`, not local memory").

## What this is

- A modded Minecraft server run by me (Hoppy08) and a Ayrton. Both of us are software engineers.
- Repo: `reulayrt/Season_6`. Holds all server files EXCEPT the world folder.
- The world is not in git (too big). We generate a fresh world for every test, so world data is disposable.
- Players include less-technical friends, so client install must stay one-click (see Client distribution).

## Platform (do not change without asking)

- Minecraft **26.2**, **Fabric** loader
- Java **25** (required for 26.x)
- Players on Windows; launcher is the official Minecraft Launcher (`%appdata%\.minecraft`)

## Client vs server mods

- **Client folder**: `%appdata%\.minecraft\mods` on each player's PC.
- **Server folder**: `mods/` in this repo.
- Each mod's `fabric.mod.json` has `"environment"`: `client` = client only, `server` = server only, `*` = both.
- Mods that add blocks, items or entities must be on BOTH sides.
- Always check `depends` in `fabric.mod.json` for Minecraft version range and library mods.
- Only install builds made for 26.2; builds for older versions crash the game.

## Mod workflow

- Test new mods directly on the server (git is the safety net): add to `mods/`, boot, check logs. If the mod has a client side, also add it to `Season6_mods.zip`.
- Back up or regenerate the world when testing mods that add content.
- Prefer datapack JSON over Java for custom content where possible (enchantments, loot tables, trims, tags and advancements are data-driven).

## Custom mod (`season6-mod/`)

All custom code lives in ONE Fabric mod, `season6` (Loom, Java 25, Minecraft 26.2 with unobfuscated Mojang names). Only write code when no existing mod fits.
- Build: `cd season6-mod && ./gradlew build` → `build/libs/season6-<version>.jar`. Copy it to server `mods/` AND the client zip (`environment: *`).
- Patches for other mods go in `net.season6.mixin.<modname>` and are gated in `Season6MixinPlugin` by `isModLoaded`, so removing the target mod doesn't crash.
- Patched mods are compiled against the exact jar in `../mods/` (see `build.gradle`). When updating a patched mod, update that path and rebuild.
- Current patches:
  - **Seaworthy Boats**: upgrades use storage blocks (any copper block, gold, iron, diamond, netherite block) instead of ingots/diamonds. Cost = Seaworthy's `materialsPerUpgrade` (8; netherite is half). Mixin on `BoatTier.getTierForMaterial` / `getTierUnit`.
  - **Seaworthy Boats**: tier speed multiplier applies only when the boat is `IN_WATER`; on ice/land boats move at vanilla speed (Seaworthy scales acceleration on every surface, which breaks ice boats at high tiers). Boat movement is client-side, so this patch must be on clients too.
  - **Volcanoes** (`net.season6.volcano`): custom structure `season6:volcano`, a procedural cone (basalt/blackstone/tuff, magma streams, crater lava lake, vent) built per chunk from a seed so chunk borders line up. Tuning is datapack JSON in `src/main/resources/data/season6/`: size range in `worldgen/structure/volcano.json`, rarity in `worldgen/structure_set/volcano.json` (spacing 128 chunks), biomes in `tags/worldgen/biome/has_structure/volcano.json` (oceans + stony/jagged peaks). New chunks only. Sits on Tectonic terrain; where terrain is higher the crater is carved into it.
  - **Disasterpiece ash** (`mixin.disasterpiece.SkyMixin`): Disasterpiece darkens the sky by painting `volcanic_ash_1..16` biomes client-side. We swap in `season6:volcanic_ash_N` (`data/season6/worldgen/biome/`, generated from Disasterpiece's with heavier white_ash snowfall, ash fog from shade 5, sky light to 0 at 16, basalt-delta ambience from 9), make the cloud 2x wider, and keep after-eruption ashfall until 7:00 the next morning (min 5 min; was 75 s).
  - **Ash = night** (`AshClouds` + `MonsterMixin`/`MobMixin`): the sky darkening is client-only, so the server tracks active ash clouds; inside one, `Monster.isDarkEnoughToSpawn` ignores sky light and `Mob.isSunBurnTick` is false.
  - Eruption plume: Disasterpiece's own block-display mushroom cloud, unmodified. (v1.4.0 tried a particle plume; reverted in v1.5.0 because the block plume looked better.)
- Disasterpiece (`config/disasterpiece.yml`) supplies eruptions: random volcanoes only, every 60-120 min, restricted to ocean/peaks biomes so they erupt from our volcanoes (it picks the highest nearby peak). Eruption sounds are in the Weather sound category (audible to ~700 blocks).
- Seaworthy design (config in `config/serilum/seaworthyboats.json`): speed scales with material value; gold = fast/fragile, iron = slower/tough; `sequentialUpgrades` off so players choose gold vs iron.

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

## How I like to work
- I'm a software engineer; skip basics, be direct.
- Before adding a mod, check its `fabric.mod.json` (environment, Minecraft range, dependencies).
- Back up / regenerate the world when testing mods that add content.
