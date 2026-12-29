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

function Show-PairingInstructions {
    param(
        [string]$WatchIp,
        [string]$ConnectPort,
        [string]$Reason,
        [switch]$DebugBuildFlag
    )

    $debugArg = if ($DebugBuildFlag) { ' -DebugBuild' } else { '' }
    $serial = "$WatchIp`:$ConnectPort"

    Write-Host ""
    Write-Host "=================================================================" -ForegroundColor Yellow
    Write-Host "  WIRELESS ADB PAIRING REQUIRED" -ForegroundColor Yellow
    Write-Host "=================================================================" -ForegroundColor Yellow
    if (-not [string]::IsNullOrWhiteSpace($Reason)) {
        Write-Host "Reason: $Reason" -ForegroundColor Yellow
        Write-Host ""
    }
    Write-Host "To pair your Wear OS watch with this PC:" -ForegroundColor White
    Write-Host "  1. On the watch, open Settings -> Developer options -> Wireless debugging." -ForegroundColor Gray
    Write-Host "     Make sure it is turned ON and connected to the same Wi-Fi as this PC." -ForegroundColor Gray
    Write-Host "  2. Note the main IP address & port shown on that screen (connect port)." -ForegroundColor Gray
    Write-Host "  3. Tap 'Pair new device' to get the temporary pairing port and 6-digit code." -ForegroundColor Gray
    Write-Host "     Keep that pairing dialog open on the watch until pairing finishes." -ForegroundColor Gray
    Write-Host "  4. Re-run this script with -PairPort and -PairCode (APK is already built):" -ForegroundColor White
    Write-Host ""
    Write-Host "     .\deploy-wear.ps1 $serial -PairPort <PAIR_PORT> -PairCode <6_DIGIT_CODE> -SkipBuild$debugArg" -ForegroundColor Cyan
    Write-Host ""
    Write-Host "  Or pair manually first, then deploy:" -ForegroundColor White
    Write-Host "     adb pair $WatchIp`:<PAIR_PORT> <6_DIGIT_CODE>" -ForegroundColor Cyan
    Write-Host "     .\deploy-wear.ps1 $serial -SkipBuild$debugArg" -ForegroundColor Cyan
    Write-Host "=================================================================" -ForegroundColor Yellow
    Write-Host ""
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
    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $pairOutput = & $adb pair "$watchIp`:$PairPort" $PairCode 2>&1
        $pairExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    $pairOutput | ForEach-Object { Write-Host $_ }
    if ($pairExitCode -ne 0) {
        Write-Host ""
        Write-Host "Pairing failed (exit code $pairExitCode)." -ForegroundColor Red
        Write-Host "Tip: Keep the 'Pair new device' dialog open on the watch while running adb pair," -ForegroundColor Yellow
        Write-Host "and note that the pairing port & 6-digit code change each time you reopen that dialog." -ForegroundColor Yellow
        exit $pairExitCode
    }
}

Write-Host "[2/4] Connecting to $serial..." -ForegroundColor Cyan
$prevEap = $ErrorActionPreference
try {
    $ErrorActionPreference = 'Continue'
    $connectOutput = & $adb connect $serial 2>&1
    $connectExitCode = $LASTEXITCODE
} finally {
    $ErrorActionPreference = $prevEap
}
$connectLines = @($connectOutput | ForEach-Object { "$_" })
$connectLines | ForEach-Object { Write-Host $_ }
$connectText = ($connectLines -join "`n")

$deviceLines = @(& $adb devices | ForEach-Object { "$_" })
$escapedSerial = [regex]::Escape($serial)
$isReady = [bool]($deviceLines | Where-Object { $_ -match "^$escapedSerial\s+device\b" })
$isUnauthorized = [bool]($deviceLines | Where-Object { $_ -match "^$escapedSerial\s+unauthorized\b" })
$isOffline = [bool]($deviceLines | Where-Object { $_ -match "^$escapedSerial\s+offline\b" })

if (-not $isReady -or $connectExitCode -ne 0) {
    $reason = switch ($true) {
        $isUnauthorized {
            "Watch $serial is 'unauthorized' (pairing/authorization required)."
            break
        }
        ($connectText -match 'failed to authenticate') {
            "ADB authentication failed for $serial."
            break
        }
        ($connectText -match 'connection refused|actively refused|10061|unable to connect|failed to connect|cannot connect') {
            "Could not connect to $serial (watch may not be paired with this PC yet, or the Wireless debugging port changed)."
            break
        }
        $isOffline {
            "Watch $serial is 'offline' (stale or unpaired Wireless ADB session)."
            break
        }
        default {
            "Watch $serial is not in 'device' state (adb connect exit code $connectExitCode)."
            break
        }
    }

    Write-Host "Current adb devices:" -ForegroundColor Yellow
    $deviceLines | ForEach-Object { Write-Host $_ }
    Show-PairingInstructions -WatchIp $watchIp -ConnectPort $connectPort -Reason $reason -DebugBuildFlag:$DebugBuild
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
