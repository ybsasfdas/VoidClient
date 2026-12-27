<#
.SYNOPSIS
  Copies your existing OneClient setup (clusters, mods including Polydium + Sodium + Iris,
  resourcepacks, shaders, Polydium Vulkan SPIR-V cache, accounts, and Java 25) into
  VoidClient's isolated folder (%APPDATA%\Void\VoidClient) without modifying OneClient.
  Also applies VoidClient's 240 Hz smoothness + Polydium Vulkan config tuning.

.PARAMETER TrimOverheadMods
  Disables duplicate/debug-only mods in VoidClient's 1.21.11 Fabric copy
  (CrashPatch duplicate of NotEnoughCrashes, StackDeobfuscatorFabric, mixintrace)
  and re-enables Ixeris for lower input latency.

.PARAMETER Force
  Overwrite existing VoidClient folder if it already exists.
#>
param(
    [switch]$TrimOverheadMods,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'

$source = Join-Path $env:APPDATA "Polyfrost\OneClient"
$dest   = Join-Path $env:APPDATA "Void\VoidClient"

if (-not (Test-Path $source)) {
    Write-Error "OneClient data folder not found at $source"
}

if ((Test-Path $dest) -and -not $Force) {
    Write-Host "VoidClient folder already exists at $dest" -ForegroundColor Yellow
    Write-Host "Re-run with -Force to refresh it, or launch VoidClient directly." -ForegroundColor Yellow
    exit 0
}

Write-Host "Migrating OneClient -> VoidClient (OneClient will NOT be modified)..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $dest | Out-Null

# Copy data folders cleanly using robocopy (fast, handles deep paths, skips live IPC locks/logs)
$folders = @("clusters", ".minecraft", "metadata")
foreach ($folder in $folders) {
    $srcPath = Join-Path $source $folder
    $dstPath = Join-Path $dest $folder
    if (Test-Path $srcPath) {
        Write-Host "  Copying $folder..." -ForegroundColor Gray
        & robocopy $srcPath $dstPath /E /COPY:DAT /R:1 /W:1 /NFL /NDL /NJH /NJS /NC /NS /NP /XD "logs" "crash-reports" | Out-Null
        if ($LASTEXITCODE -gt 7) {
            throw "robocopy failed for $folder with exit code $LASTEXITCODE"
        }
    }
}

foreach ($file in @("auth.json", "user_data.db", "user_data.db-wal", "user_data.db-shm")) {
    $srcFile = Join-Path $source $file
    if (Test-Path $srcFile) {
        Copy-Item $srcFile (Join-Path $dest $file) -Force
    }
}

# Write VoidClient-tuned settings.json (preserves seen_onboarding / ToS flags from OneClient)
$settingsSrc = Join-Path $source "settings.json"
$settingsDst = Join-Path $dest "settings.json"
if (Test-Path $settingsSrc) {
    $s = Get-Content $settingsSrc -Raw | ConvertFrom-Json
} else {
    $s = [PSCustomObject]@{}
}

function Set-JsonProp($obj, [string]$name, $value) {
    if ($obj.PSObject.Properties[$name]) {
        $obj.$name = $value
    } else {
        $obj | Add-Member -NotePropertyName $name -NotePropertyValue $value
    }
}

Set-JsonProp $s "auto_update" $false
Set-JsonProp $s "crash_reporting" $false
Set-JsonProp $s "launch_behaviour" "hide_while_playing"
Set-JsonProp $s "open_game_log_on_launch" $false
Set-JsonProp $s "live_log_lines" 4000
Set-JsonProp $s "theme" "dark"
Set-JsonProp $s "void_renderer" "polydium_vulkan"
Set-JsonProp $s "void_gc_profile" "smooth_240hz"
Set-JsonProp $s "void_windows_boost" $true
Set-JsonProp $s "void_polydium_frames_in_flight" 2
Set-JsonProp $s "void_win_priority" "above_normal"
Set-JsonProp $s "void_avoid_core0" $false
Set-JsonProp $s "void_show_quick_play_on_home" $false

# Set 4096 MB default heap if unset (ideal for Java 25 Gen ZGC on 16 GB RAM)
if ($s.PSObject.Properties["global_game_settings"] -and $null -eq $s.global_game_settings.mem_max) {
    $s.global_game_settings.mem_max = 4096
}

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($settingsDst, ($s | ConvertTo-Json -Depth 12), $utf8NoBom)

# Tune Polydium (Sodium + Vulkan merged), Sodium, C2ME, and options.txt inside VoidClient\.minecraft
$mcDir = Join-Path $dest ".minecraft"
$cores = [Environment]::ProcessorCount
$workers = [Math]::Max(2, [Math]::Min(4, [int]($cores / 4)))

$polydiumDir = Join-Path $mcDir "polydium"
New-Item -ItemType Directory -Force -Path $polydiumDir | Out-Null
[System.IO.File]::WriteAllText((Join-Path $polydiumDir "graphics-api"), "vulkan", $utf8NoBom)
[System.IO.File]::WriteAllText((Join-Path $polydiumDir "expected-backend"), "vulkan", $utf8NoBom)
[System.IO.File]::WriteAllText((Join-Path $polydiumDir "discrete-gpu"), "true", $utf8NoBom)

$sodiumPath = Join-Path $mcDir "config\sodium-options.json"
if (Test-Path $sodiumPath) {
    $soc = Get-Content $sodiumPath -Raw | ConvertFrom-Json
    if ($soc.performance) {
        $soc.performance.chunk_builder_threads = $workers
        $soc.performance.chunk_build_defer_mode = "ALWAYS"
        $soc.performance.animate_only_visible_textures = $true
        $soc.performance.use_entity_culling = $true
        $soc.performance.use_fog_occlusion = $true
        $soc.performance.use_block_face_culling = $true
        $soc.performance.use_no_error_g_l_context = $true
    }
    if ($soc.advanced) {
        $soc.advanced.cpu_render_ahead_limit = 1
        $soc.advanced.use_advanced_staging_buffers = $true
    }
    [System.IO.File]::WriteAllText($sodiumPath, ($soc | ConvertTo-Json -Depth 10), $utf8NoBom)
}

$c2mePath = Join-Path $mcDir "config\c2me.toml"
if (Test-Path $c2mePath) {
    $c2me = Get-Content $c2mePath -Raw
    $c2me = [regex]::Replace($c2me, '(?m)^(\s*)globalExecutorParallelism\s*=.*$', "`${1}globalExecutorParallelism = $workers")
    $c2me = [regex]::Replace($c2me, '(?m)^(\s*)threadPoolPriorityPreset\s*=.*$', '`${1}threadPoolPriorityPreset = "LOW"')
    [System.IO.File]::WriteAllText($c2mePath, $c2me, $utf8NoBom)
}

$optionsPath = Join-Path $mcDir "options.txt"
if (Test-Path $optionsPath) {
    $opt = Get-Content $optionsPath -Raw
    $opt = [regex]::Replace($opt, '(?m)^prioritizeChunkUpdates:.*$', 'prioritizeChunkUpdates:0')
    $opt = [regex]::Replace($opt, '(?m)^enableVsync:.*$', 'enableVsync:false')
    $opt = [regex]::Replace($opt, '(?m)^entityShadows:.*$', 'entityShadows:false')
    $opt = [regex]::Replace($opt, '(?m)^maxFps:260\r?$', 'maxFps:240')
    [System.IO.File]::WriteAllText($optionsPath, $opt, $utf8NoBom)
}

# Tune OneConfig v1 active configs (VoidClient violet theme, no sponsored servers/telemetry, Polydium 240 Hz)
foreach ($tPath in @("$mcDir\config\themes.json", "$mcDir\oneconfig\backup\themes.json")) {
    if (Test-Path $tPath) {
        $th = Get-Content $tPath -Raw | ConvertFrom-Json
        Set-JsonProp $th "activeTheme" "Polyfrosted Dark"
        Set-JsonProp $th "pageOpacity" 86.0
        Set-JsonProp $th "sidebarOpacity" 78.0
        Set-JsonProp $th "glowOpacity" 28.0
        $th.accentColor = [PSCustomObject]@{ value = @(139, 92, 246, 255); class = "org.polyfrost.compose.render.PolyColor" }
        [System.IO.File]::WriteAllText($tPath, ($th | ConvertTo-Json -Depth 10), $utf8NoBom)
    }
}
foreach ($pPath in @("$mcDir\config\polyplus.json", "$mcDir\oneconfig\backup\polyplus.json")) {
    if (Test-Path $pPath) {
        $pp = Get-Content $pPath -Raw | ConvertFrom-Json
        Set-JsonProp $pp "sponsoredServers" $false
        Set-JsonProp $pp "performanceTelemetry" $false
        Set-JsonProp $pp "crashReports" $false
        [System.IO.File]::WriteAllText($pPath, ($pp | ConvertTo-Json -Depth 10), $utf8NoBom)
    }
}
foreach ($mPath in @("$mcDir\config\polyplus-mainmenu.json", "$mcDir\oneconfig\backup\polyplus-mainmenu.json")) {
    if (Test-Path $mPath) {
        $mm = Get-Content $mPath -Raw | ConvertFrom-Json
        Set-JsonProp $mm "mainMenuFpsLimit" 240
        [System.IO.File]::WriteAllText($mPath, ($mm | ConvertTo-Json -Depth 10), $utf8NoBom)
    }
}
foreach ($pdPath in @("$mcDir\config\polydium.json", "$mcDir\oneconfig\backup\polydium.json")) {
    if (Test-Path $pdPath) {
        $pd = Get-Content $pdPath -Raw | ConvertFrom-Json
        Set-JsonProp $pd "framesInFlight" 2
        Set-JsonProp $pd "earlyAcquire" $true
        Set-JsonProp $pd "occlusionCulling" $true
        Set-JsonProp $pd "guiItemBake" $true
        Set-JsonProp $pd "particleParallelExtract" $true
        Set-JsonProp $pd "preciseFrameLimiter" $true
        [System.IO.File]::WriteAllText($pdPath, ($pd | ConvertTo-Json -Depth 10), $utf8NoBom)
    }
}

# Install VoidCore v2.0 (always-enabled VoidClient branding pack + zero-clutter defaults)
$vcSrc = Join-Path $PSScriptRoot "voidcore-2.0.0+1.21.11.jar"
$modsTarget = Join-Path $dest "clusters\1.21.11 Fabric\mods"
if ((Test-Path $vcSrc) -and (Test-Path $modsTarget)) {
    Get-ChildItem $modsTarget -Filter "voidcore-*.jar" -ErrorAction SilentlyContinue | Remove-Item -Force
    Copy-Item $vcSrc (Join-Path $modsTarget "voidcore-2.0.0+1.21.11.jar") -Force
}

if ($TrimOverheadMods) {
    $modsDir = Join-Path $dest "clusters\1.21.11 Fabric\mods"
    if (Test-Path $modsDir) {
        foreach ($pat in @("CrashPatch-*.jar", "StackDeobfuscatorFabric-*.jar", "mixintrace-*.jar")) {
            Get-ChildItem $modsDir -Filter $pat -ErrorAction SilentlyContinue | ForEach-Object {
                Rename-Item $_.FullName "$($_.FullName).disabled" -Force
                Write-Host "  Disabled overhead mod: $($_.Name)" -ForegroundColor DarkGray
            }
        }
        Get-ChildItem $modsDir -Filter "Ixeris-*.jar.disabled" -ErrorAction SilentlyContinue | ForEach-Object {
            $enabled = $_.FullName -replace '\.disabled$', ''
            Rename-Item $_.FullName $enabled -Force
            Write-Host "  Re-enabled Ixeris for lower input latency: $(Split-Path $enabled -Leaf)" -ForegroundColor Green
        }
    }
}

Write-Host ""
Write-Host "VoidClient data folder is ready at: $dest" -ForegroundColor Green
Write-Host "  - Polydium (Sodium + Vulkan merged): enabled (discrete GPU forced)" -ForegroundColor Green
Write-Host "  - Java 25 Profile: Smooth 240 Hz (Generational ZGC + Compact Object Headers, 4096 MB)" -ForegroundColor Green
Write-Host "  - Sodium / C2ME: $workers chunk workers, render-ahead 1, threaded chunk updates" -ForegroundColor Green
Write-Host "  - Windows Smoothness Boost: Above Normal priority, EcoQoS off, 1 ms timer" -ForegroundColor Green
