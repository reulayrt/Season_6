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
- Prefer datapack JSON over Java for custom content where possible (enchantments, loot tables, trims, tags, advancements, worldgen are data-driven).
- Back up or regenerate the world when testing mods that add content.

## Custom mods: one jar per mod

Each custom mod is its own Fabric project, mod id and jar, so `mods/` shows which jar holds what (Loom, Java 25, Minecraft 26.2, unobfuscated Mojang names). Feature lists live in the owning developer's file.

| Folder | Mod id → jar | Contains | Owner |
| --- | --- | --- | --- |
| `season6-mod/` | `season6` → `season6-<v>.jar` | Seaworthy boat patches, volcano worldgen, volcanic ash cloud for Disasterpiece eruptions (column, canopy, dark sky + ashfall until morning, ash night) | Logan |
| `explosives-mod/` | `explosives` → `explosives-<v>.jar` | Super TNT, C4, Grenade, Bomb, explosion effects, mushroom cloud | Ayrton |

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
- 26.2 code: `Items.COPPER_BLOCK` is a `WeatheringCopperCollection` (use `.asList()`); `CompoundTag.getInt` returns Optional (use `getIntOr`); `Identifier`, not `ResourceLocation`.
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
