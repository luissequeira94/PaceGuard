<#
.SYNOPSIS
Builds (optional) and deploys the PaceGuard Wear OS APK over Wireless ADB.

.DESCRIPTION
Connects to a Wear OS watch via Wireless ADB, pushes wear-debug.apk to
/data/local/tmp/paceguard-wear.apk (avoiding flaky Wi-Fi streamed installs),
runs pm install -r, cleans up the temporary APK, and launches PaceGuard.

.PARAMETER Target
Watch IP:PORT (e.g. 192.168.1.18:35603) or watch IP when -Port is provided.

.PARAMETER Port
Optional wireless debugging connect port when Target is an IP address only.

.PARAMETER SkipBuild
Skip running gradlew.bat :wear:assembleDebug and deploy the existing APK.

.PARAMETER PairPort
Optional wireless debugging pairing port to run `adb pair` before connecting.

.PARAMETER PairCode
Optional 6-digit pairing code used with -PairPort. Prompted if omitted.

.PARAMETER NoLaunch
Do not automatically open PaceGuard on the watch after installation.

.EXAMPLE
.\deploy-wear.ps1 192.168.1.18:35603

.EXAMPLE
.\deploy-wear.ps1 192.168.1.18 35603 -SkipBuild

.EXAMPLE
.\deploy-wear.ps1 192.168.1.18:35603 -PairPort 41234 -PairCode 123456
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [string]$Target,

    [Parameter(Position = 1)]
    [string]$Port,

    [switch]$SkipBuild,

    [switch]$DebugBuild,

    [string]$PairPort,

    [string]$PairCode,

    [switch]$NoLaunch
)

$ErrorActionPreference = 'Stop'

function Resolve-AdbPath {
    param([string]$RepoRoot)

    $candidates = New-Object System.Collections.Generic.List[string]

    $localProps = Join-Path $RepoRoot 'local.properties'
    if (Test-Path $localProps) {
        $sdkLine = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($sdkLine) {
            $rawDir = ($sdkLine -split '=', 2)[1].Trim()
            $unescapedDir = $rawDir -replace '\\:', ':' -replace '\\\\', '\'
            if ($unescapedDir) {
                $candidates.Add((Join-Path $unescapedDir 'platform-tools\adb.exe'))
            }
        }
    }

    if ($env:LOCALAPPDATA) {
        $candidates.Add((Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'))
    }
    if ($env:ANDROID_HOME) {
        $candidates.Add((Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'))
    }
    if ($env:ANDROID_SDK_ROOT) {
        $candidates.Add((Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe'))
    }

    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) {
            return $candidate
        }
    }

    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    return $null
}

$repoRoot = $PSScriptRoot
$adb = Resolve-AdbPath -RepoRoot $repoRoot
if (-not $adb) {
    Write-Error "Could not locate adb.exe. Set ANDROID_HOME or ensure Android SDK platform-tools is installed."
    exit 1
}

if ([string]::IsNullOrWhiteSpace($Target)) {
    $Target = (Read-Host 'Watch IP:PORT (e.g. 192.168.1.18:35603)').Trim()
} else {
    $Target = $Target.Trim()
}

if ([string]::IsNullOrWhiteSpace($Target)) {
    Write-Error "Target IP:PORT is required."
    exit 1
}

if ($Target -match '^([^:]+):(\d+)$') {
    $watchIp = $Matches[1]
    $connectPort = $Matches[2]
} elseif (-not [string]::IsNullOrWhiteSpace($Port)) {
    $watchIp = $Target
    $connectPort = $Port.Trim()
} else {
    $Port = (Read-Host "Wireless debugging port for $Target").Trim()
    if ([string]::IsNullOrWhiteSpace($Port)) {
        Write-Error "Port is required."
        exit 1
    }
    $watchIp = $Target
    $connectPort = $Port
}

if ($connectPort -notmatch '^\d+$') {
    Write-Error "Invalid port '$connectPort'."
    exit 1
}

$serial = "$watchIp`:$connectPort"
if ($DebugBuild) {
    $gradleTask = ':wear:assembleDebug'
    $apkPath = Join-Path $repoRoot 'wear\build\outputs\apk\debug\wear-debug.apk'
} else {
    $gradleTask = ':wear:assembleRelease'
    $apkPath = Join-Path $repoRoot 'wear\build\outputs\apk\release\wear-release.apk'
}

if (-not $SkipBuild) {
    Write-Host "[1/4] Building $gradleTask..." -ForegroundColor Cyan
    Push-Location $repoRoot
    try {
        & (Join-Path $repoRoot 'gradlew.bat') $gradleTask
        if ($LASTEXITCODE -ne 0) {
            Write-Error "Gradle build failed (exit code $LASTEXITCODE)."
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
} else {
    Write-Host "[1/4] Skipping build (-SkipBuild)." -ForegroundColor DarkGray
}

if (-not (Test-Path $apkPath)) {
    Write-Error "APK not found at $apkPath. Run without -SkipBuild first."
    exit 1
}

$apkSizeMb = [math]::Round((Get-Item $apkPath).Length / 1MB, 2)
Write-Host "APK ready: $apkPath ($apkSizeMb MB)" -ForegroundColor Gray

if (-not [string]::IsNullOrWhiteSpace($PairPort)) {
    if ($PairPort -notmatch '^\d+$') {
        Write-Error "Invalid pairing port '$PairPort'."
        exit 1
    }
    if ([string]::IsNullOrWhiteSpace($PairCode)) {
        $PairCode = (Read-Host "6-digit pairing code for $watchIp`:$PairPort").Trim()
    }
    Write-Host "Pairing with $watchIp`:$PairPort..." -ForegroundColor Cyan
    & $adb pair "$watchIp`:$PairPort" $PairCode
    if ($LASTEXITCODE -ne 0) {
        Write-Error "adb pair failed (exit code $LASTEXITCODE)."
        exit $LASTEXITCODE
    }
}

Write-Host "[2/4] Connecting to $serial..." -ForegroundColor Cyan
$connectOutput = & $adb connect $serial 2>&1
$connectOutput | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) {
    Write-Error "adb connect failed (exit code $LASTEXITCODE)."
    exit $LASTEXITCODE
}

$deviceLines = & $adb devices
$isReady = $deviceLines | Where-Object { $_ -match "^$([regex]::Escape($serial))\s+device\b" }
if (-not $isReady) {
    Write-Host "Current adb devices:" -ForegroundColor Yellow
    $deviceLines | ForEach-Object { Write-Host $_ }
    Write-Error "Watch $serial is not in 'device' state. Check Developer Options -> Wireless debugging on the watch."
    exit 1
}

$remoteApk = '/data/local/tmp/paceguard-wear.apk'
Write-Host "[3/4] Pushing & installing APK to $serial (keep watch screen awake)..." -ForegroundColor Cyan
try {
    & $adb -s $serial push $apkPath $remoteApk
    if ($LASTEXITCODE -ne 0) {
        Write-Error "adb push failed (exit code $LASTEXITCODE)."
        exit $LASTEXITCODE
    }

    & $adb -s $serial shell pm install -r $remoteApk
    if ($LASTEXITCODE -ne 0) {
        Write-Error "pm install failed (exit code $LASTEXITCODE)."
        exit $LASTEXITCODE
    }

    Write-Host "Optimizing on-device ART profile..." -ForegroundColor DarkCyan
    & $adb -s $serial shell cmd package compile -m speed-profile -f dev.paceguard.app 2>$null | Out-Null
} finally {
    & $adb -s $serial shell rm -f $remoteApk 2>$null | Out-Null
}

if (-not $NoLaunch) {
    Write-Host "[4/4] Launching PaceGuard on $serial..." -ForegroundColor Cyan
    & $adb -s $serial shell am start -n dev.paceguard.app/dev.paceguard.app.wear.WearMainActivity
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "Installed successfully, but auto-launch exited with code $LASTEXITCODE."
    }
} else {
    Write-Host "[4/4] Skipping app launch (-NoLaunch)." -ForegroundColor DarkGray
}

Write-Host "Done! PaceGuard deployed to $serial." -ForegroundColor Green
