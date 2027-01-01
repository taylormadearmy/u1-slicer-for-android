param(
    [string]$Device = "43211JEKB16931",
    [string]$AppId = "com.u1.slicer.orca",
    [string]$AssetsDir = "app/src/androidTest/assets",
    [string]$ResultsDir = "C:/tmp/e2e-results",
    [string]$ArtifactDir = "",
    [int]$StartAt = 1,
    [int]$EndAt = 0,
    [ValidateSet('U1', 'Bambu', 'Both')]
    [string]$Suite = 'U1',
    [ValidateSet('A1_MINI', 'A1', 'P1P', 'P1S', 'P2S', 'X1C', 'X1E', 'H2D')]
    [string]$BambuTarget = 'H2D',
    [switch]$KeepExistingResults,
    [switch]$NoInstall,
    [switch]$IncludePrinterWizardUpload,
    [switch]$UseInstalledApksForWizard,
    [string]$AgentDeviceCommand = $env:U1_AGENT_DEVICE_COMMAND
)

$ErrorActionPreference = "Stop"
if ($Device -ne "5A101JEBF24790") { throw "This reconciliation regression run requires the approved Pixel 9a." }

function Write-Step($Message) {
    $stamp = Get-Date -Format "HH:mm:ss"
    Write-Host "[$stamp] $Message"
}

function Invoke-Adb {
    param([Parameter(Position = 0, ValueFromRemainingArguments = $true)][string[]]$Args)
    # Windows PowerShell treats adb's successful progress output on stderr as an error.
    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & adb -s $Device @Args 2>&1 | ForEach-Object { $_.ToString() }
    } finally {
        $ErrorActionPreference = $previousPreference
    }
}

function Get-SafeName([string]$Name) {
    return ($Name -replace '[^A-Za-z0-9._-]+', '_').Trim("_")
}

function Capture-Screenshot([string]$Path) {
    if ($AgentDeviceCommand) {
        & $AgentDeviceCommand screenshot $Path | Out-Host
        if ($LASTEXITCODE -ne 0) { throw 'Device-panel screenshot failed.' }
        return
    }
    Invoke-Adb shell input keyevent KEYCODE_WAKEUP | Out-Null
    Invoke-Adb shell wm dismiss-keyguard | Out-Null
    Start-Sleep -Seconds 1
    $captureArgs = @("shell", "screencap", "-p", "/sdcard/ss.png")
    Invoke-Adb @captureArgs | Out-Null
    Invoke-Adb pull /sdcard/ss.png $Path | Out-Null
}

function Get-TestCmdLog([int]$Last = 160) {
    return & adb -s $Device logcat -s TestCmd -d | Select-Object -Last $Last
}

function Broadcast([string]$Action, [string[]]$ExtraArgs = @()) {
    $args = @("shell", "am", "broadcast", "-a", "$($AppId).$Action") + $ExtraArgs + @("-p", $AppId)
    Invoke-Adb @args | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "ADB broadcast $Action failed with exit code $LASTEXITCODE" }
}

function Dump-State {
    Broadcast "DUMP_STATE"
    Start-Sleep -Milliseconds 600
    return Get-TestCmdLog
}

function Get-ScenarioPid {
    return ((Invoke-Adb shell pidof $AppId) -join '').Trim()
}

function Test-ScenarioProcess {
    return $script:ScenarioAppPid -and (Get-ScenarioPid) -eq $script:ScenarioAppPid
}

function Start-ScenarioApp {
    $script:ScenarioAppPid = $null
    Invoke-Adb logcat -c | Out-Null
    if ($AgentDeviceCommand) {
        & $AgentDeviceCommand open $AppId --relaunch | Out-Host
        if ($LASTEXITCODE -ne 0) { throw 'Device-panel app launch failed.' }
    } else {
        Invoke-Adb shell am force-stop $AppId | Out-Null
        Invoke-Adb shell am start -n "$AppId/com.u1.slicer.MainActivity" | Out-Null
    }
    Start-Sleep -Seconds 8
    $script:ScenarioAppPid = Get-ScenarioPid
    if (!$script:ScenarioAppPid) {
        Write-Step 'Reopening after the APK upgrade reset'
        if ($AgentDeviceCommand) {
            & $AgentDeviceCommand open $AppId | Out-Host
            if ($LASTEXITCODE -ne 0) { throw 'Device-panel app relaunch failed.' }
        } else {
            Invoke-Adb shell am start -n "$AppId/com.u1.slicer.MainActivity" | Out-Null
        }
        Start-Sleep -Seconds 4
        $script:ScenarioAppPid = Get-ScenarioPid
    }
    return ![string]::IsNullOrWhiteSpace($script:ScenarioAppPid)
}

function Wait-State {
    param(
        [string]$Pattern,
        [int]$TimeoutSeconds,
        [string]$Label
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $log = Dump-State
        $joined = $log -join "`n"
        if (!(Test-ScenarioProcess)) {
            Write-Step "$Label failed: app process changed during the scenario"
            return 'PROCESS_CHANGED: scenario state was lost'
        }
        $lastDumpMarker = $joined.LastIndexOf("=== DUMP_STATE ===")
        $latestState = if ($lastDumpMarker -ge 0) { $joined.Substring($lastDumpMarker) } else { $joined }
        # Callers also extract plate selection and the output path from this result.
        # Older dumps may contain a success from before a plate change or error.
        if ($latestState -match $Pattern -or $latestState -match "State: Error") {
            return $latestState
        }
        Write-Step "$Label still pending..."
        Start-Sleep -Seconds 5
    }
    return "TIMEOUT: $Label"
}

function Wait-LogPattern {
    param(
        [string]$Pattern,
        [int]$TimeoutSeconds,
        [string]$Label
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $log = Dump-State
        $joined = $log -join "`n"
        if (!(Test-ScenarioProcess)) {
            Write-Step "$Label failed: app process changed during the scenario"
            return 'PROCESS_CHANGED: scenario state was lost'
        }
        if ($joined -match $Pattern) {
            return $joined
        }
        Write-Step "$Label still pending..."
        Start-Sleep -Seconds 5
    }
    return "TIMEOUT: $Label"
}

function Wait-LoadReady {
    param(
        $Scenario
    )

    if ($Scenario.Plate -ne $null) {
        return Wait-State "State: ModelLoaded|State: SliceComplete|ShowPlateSelector: true" $Scenario.LoadTimeoutSeconds "load $($Scenario.Name)"
    }

    return Wait-State "State: ModelLoaded|State: SliceComplete" $Scenario.LoadTimeoutSeconds "load $($Scenario.Name)"
}

function Get-GcodeChecks([string]$GcodePath) {
    $checks = [ordered]@{}
    $checks["gcodePath"] = $GcodePath
    $checks["T4_T9"] = (Invoke-Adb shell run-as $AppId grep -cE '^T[4-9]' $GcodePath | Select-Object -First 1).Trim()
    for ($i = 0; $i -le 9; $i++) {
        $count = (Invoke-Adb shell run-as $AppId grep -cE "^T$i" $GcodePath | Select-Object -First 1).Trim()
        $checks["T$i"] = $count
    }
    $checks["filament_type"] = ((Invoke-Adb shell run-as $AppId awk /filament_type/ $GcodePath) -join " | ")
    $checks["filament_used"] = ((Invoke-Adb shell run-as $AppId grep filament.used $GcodePath) -join " | ")
    $checks["printer_model"] = ((Invoke-Adb shell run-as $AppId grep printer_model $GcodePath) -join " | ")
    $foreignMacros = 0
    foreach ($pattern in @('__U1_SLICER', 'Snapmaker.*U1', 'PRINT_START', 'PRINT_END')) {
        $countOutput = @(Invoke-Adb shell run-as $AppId grep -c $pattern $GcodePath)
        $count = if ($countOutput.Count -gt 0) { ([string]$countOutput[0]).Trim() } else { "0" }
        if ($count -match '^\d+$') { $foreignMacros += [int]$count }
    }
    $checks["foreign_machine_macros"] = "$foreignMacros"
    return $checks
}

$bambuPrinterModels = @{
    A1_MINI = 'Bambu Lab A1 mini'
    A1      = 'Bambu Lab A1'
    P1P     = 'Bambu Lab P1P'
    P1S     = 'Bambu Lab P1S'
    P2S     = 'Bambu Lab P2S'
    X1C     = 'Bambu Lab X1 Carbon'
    X1E     = 'Bambu Lab X1E'
    H2D     = 'Bambu Lab H2D'
}

function Run-Scenario($Scenario, [int]$Index, [int]$Total) {
    $file = $Scenario.File
    $safe = "{0:00}-{1}" -f $Index, (Get-SafeName $Scenario.Name)
    $extension = [System.IO.Path]::GetExtension($file)
    $deviceFile = "$safe$extension"
    $resultFile = Join-Path $ResultsDir "$safe.txt"
    $logFile = Join-Path $ArtifactDir "$safe-TestCmd.log"
    $prepareShot = Join-Path $ArtifactDir "$safe-prepare.png"
    $summaryShot = Join-Path $ArtifactDir "$safe-after-slice.png"
    $hostPath = Join-Path $AssetsDir $file

    Write-Step "[$Index/$Total] START $($Scenario.Name)"
    if (!(Test-Path $hostPath)) {
        "SCENARIO: $($Scenario.Name)`nOVERALL: FAIL`nmissing asset: $hostPath" | Set-Content $resultFile
        Write-Step "[$Index/$Total] FAIL missing asset"
        return $false
    }

    if (!(Start-ScenarioApp)) {
        "SCENARIO: $($Scenario.Name)`nOVERALL: FAIL`napp process missing after launch" | Set-Content $resultFile
        Write-Step "[$Index/$Total] FAIL app process missing after launch"
        return $false
    }

    if ($Scenario.Suite -eq 'Bambu') {
        Broadcast "SET_BAMBU_TARGET" @("--es", "model", $Scenario.Target)
        Start-Sleep -Seconds 2
    } elseif ($Scenario.Suite -eq 'U1') {
        Broadcast "SET_U1_TARGET"
        Start-Sleep -Seconds 2
    }

    Invoke-Adb shell "run-as $AppId mkdir -p files" | Out-Null
    Invoke-Adb shell "run-as $AppId sh -c 'rm -rf files/transient files/embedded_*.3mf files/sanitized_*.3mf files/output.gcode'" | Out-Null
    Invoke-Adb push $hostPath "/data/local/tmp/$deviceFile" | Out-Null
    Invoke-Adb shell "run-as $AppId cp /data/local/tmp/$deviceFile files/$deviceFile" | Out-Null
    $copied = (Invoke-Adb shell "run-as $AppId ls -l files/$deviceFile" 2>&1) -join "`n"
    if ($copied -notmatch [regex]::Escape($deviceFile)) {
        "SCENARIO: $($Scenario.Name)`nOVERALL: FAIL`ncopy to app-private storage failed: $copied" | Set-Content $resultFile
        Write-Step "[$Index/$Total] FAIL app-private copy"
        return $false
    }

    Broadcast "LOAD_FILE" @("--es", "path", $deviceFile)
    $loadLog = Wait-LoadReady $Scenario
    Capture-Screenshot $prepareShot

    $plateSelectorReady = $loadLog -match "ShowPlateSelector: true"
    $loadOk = $loadLog -match "State: ModelLoaded|State: SliceComplete" -or ($Scenario.Plate -ne $null -and $plateSelectorReady)
    # A 3MF can carry a single PrusaSlicer plate in its metadata without the app exposing
    # a plate picker. Select only when the UI would actually offer selection; otherwise
    # selecting during the normal direct load races a second native load (Buzz -> Korok).
    $plateOk = $Scenario.Plate -eq $null -or ($loadOk -and -not $plateSelectorReady)
    if ($plateSelectorReady -and $Scenario.Plate -ne $null) {
        Write-Step "[$Index/$Total] selecting plate $($Scenario.Plate)"
        Broadcast "SELECT_PLATE" @("--ei", "plate", "$($Scenario.Plate)")
        $loadLog = Wait-State "State: ModelLoaded|State: SliceComplete" $Scenario.LoadTimeoutSeconds "plate $($Scenario.Plate) $($Scenario.Name)"
        $plateOk = $loadLog -match "State: ModelLoaded|State: SliceComplete"
        $loadOk = $plateOk
        Capture-Screenshot (Join-Path $ArtifactDir "$safe-plate-$($Scenario.Plate).png")
    }

    $gcodeChecks = $null
    $rawGcodeChecks = $null
    $sliceOk = $false
    $gcodePath = ""
    $exportPath = ""
    $smartPaintOk = $true
    if ($loadOk -and $Scenario.SmartPaint) {
        Broadcast "SET_COLORS" @("--es", "colors", "'#FF0000,#00FF00,#0000FF,#FFFFFF'")
        if ($Scenario.PriorRemap) {
            Broadcast "SET_COLOUR_REMAP" @("--ei", "index", "0", "--ei", "slot", "3")
            $seedLog = Wait-State "SmartPaintAccepted: .* remaps=1" 15 "seed previous file remap"
            $smartPaintOk = $seedLog -match "remaps=1"
        }
        Broadcast "START_SMART_PAINT"
        $paintLog = Wait-State "SmartPaintResult: true triangles=[1-9]" 60 "Smart Paint segmentation"
        $smartPaintOk = $smartPaintOk -and $paintLog -match "SmartPaintResult: true triangles=[1-9]"
        Capture-Screenshot (Join-Path $ArtifactDir "$safe-smart-paint.png")
        if ($smartPaintOk) {
            Broadcast "ACCEPT_SMART_PAINT"
            $acceptLog = Wait-State "SmartPaintAccepted: true triangles=[1-9][0-9]* remaps=0" 30 "Smart Paint accept and reload"
            $smartPaintOk = $acceptLog -match "SmartPaintAccepted: true triangles=[1-9][0-9]* remaps=0"
            Capture-Screenshot $prepareShot
        }
        $loadOk = $loadOk -and $smartPaintOk
    }
    if ($loadOk -and $Scenario.Kind -eq "slice") {
        Write-Step "[$Index/$Total] slicing $($Scenario.Name)"
        Broadcast "SLICE"
        $sliceLog = Wait-State "State: SliceComplete" $Scenario.SliceTimeoutSeconds "slice $($Scenario.Name)"
        $sliceOk = $sliceLog -match "State: SliceComplete"
        if ($sliceLog -match "gcodePath=([^,\)]+)") {
            $gcodePath = $Matches[1]
            $rawGcodeChecks = Get-GcodeChecks $gcodePath
            Broadcast "EXPORT_GCODE"
            $exportLog = Wait-LogPattern "EXPORT_GCODE: success\s+path=" 180 "export $($Scenario.Name)"
            if ($exportLog -match "EXPORT_GCODE: success\s+path=([^ \r\n]+)") {
                $exportPath = $Matches[1]
                $gcodeChecks = Get-GcodeChecks $exportPath
            }
        }
        # The debug slice broadcast bypasses the normal button's navigation.
        # Capture the result screen after exporting, while the job is still active.
        if ($sliceOk -and !$Scenario.SmartPaint) {
            Broadcast "NAVIGATE" @("--es", "screen", "preview")
            Start-Sleep -Seconds 3
        }
        Capture-Screenshot $summaryShot
    } else {
        $sliceLog = $loadLog
        Capture-Screenshot $summaryShot
    }

    (Get-TestCmdLog 260) | Set-Content $logFile

    $targetOk = $true
    $machineMacrosOk = $true
    if ($Scenario.Suite -eq 'Bambu' -and $gcodeChecks -ne $null) {
        $targetOk = $gcodeChecks["printer_model"] -match [regex]::Escape($bambuPrinterModels[$Scenario.Target])
        $machineMacrosOk = [int]$gcodeChecks["foreign_machine_macros"] -eq 0
    }
    $toolRangeOk = if ($Scenario.Suite -eq 'Bambu') {
        # Bambu H2D and multi-material profiles legitimately emit extended
        # tool slots; the U1 smoke corpus requires the legacy T0..T3 range.
        $true
    } else {
        $gcodeChecks -ne $null -and $gcodeChecks["T4_T9"] -eq "0"
    }
    $sliceChecksOk = $sliceOk -and $gcodeChecks -ne $null -and
        $toolRangeOk -and $targetOk -and $machineMacrosOk
    if ($Scenario.SmartPaint -and $gcodeChecks -ne $null) {
        $usedPaintTools = @(0..3 | Where-Object { [int]$gcodeChecks["T$_"] -gt 0 }).Count
        $sliceChecksOk = $sliceChecksOk -and $usedPaintTools -ge 2
        Broadcast "NAVIGATE" @("--es", "screen", "preview")
        Start-Sleep -Seconds 3
        Capture-Screenshot (Join-Path $ArtifactDir "$safe-preview.png")
    }
    # Local exports can succeed even if reselecting the same fixture detached its transport.
    $uploadAvailable = $sliceLog -match 'Capabilities: [^\r\n]*supportsUpload=true'
    $status = if ($loadOk -and $uploadAvailable -and ($Scenario.Kind -ne "slice" -or $sliceChecksOk)) { "PASS" } else { "FAIL" }
    $lines = @(
        "SCENARIO: $($Scenario.Name)",
        "DATE: $(Get-Date -Format s)",
        "FILE: $file",
        "SUITE: $($Scenario.Suite)",
        "BAMBU_TARGET: $($Scenario.Target)",
        "PLATE: $($Scenario.Plate)",
        "KIND: $($Scenario.Kind)",
        "PREPARE_SCREENSHOT: $prepareShot",
        "AFTER_SLICE_SCREENSHOT: $summaryShot",
        "LOG: $logFile",
        "---",
        "load: $(if ($loadOk) { 'PASS' } else { 'FAIL' })",
        "uploadAvailable: $(if ($uploadAvailable) { 'PASS' } else { 'FAIL' })",
        "smartPaintAccept: $(if (!$Scenario.SmartPaint) { 'N/A' } elseif ($smartPaintOk) { 'PASS' } else { 'FAIL' })",
        "plateSelect: $(if ($Scenario.Plate -eq $null) { 'N/A' } elseif ($plateOk) { 'PASS' } else { 'FAIL' })",
        "slice: $(if ($Scenario.Kind -ne 'slice') { 'N/A' } elseif ($sliceOk) { 'PASS' } else { 'FAIL' })",
        "targetIdentity: $(if ($Scenario.Suite -ne 'Bambu' -or $targetOk) { 'PASS' } else { 'FAIL' })",
        "foreignMachineMacros: $(if ($Scenario.Suite -ne 'Bambu' -or $machineMacrosOk) { 'PASS' } else { 'FAIL' })",
        "rawGcodePath: $gcodePath",
        "exportGcodePath: $exportPath"
    )
    if ($rawGcodeChecks -ne $null) {
        foreach ($key in $rawGcodeChecks.Keys) {
            $lines += "raw_${key}: $($rawGcodeChecks[$key])"
        }
    }
    if ($gcodeChecks -ne $null) {
        foreach ($key in $gcodeChecks.Keys) {
            $lines += "export_${key}: $($gcodeChecks[$key])"
        }
    }
    $lines += "OVERALL: $status"
    $lines | Set-Content $resultFile

    Write-Step "[$Index/$Total] $status $($Scenario.Name)"
    return $status -eq "PASS"
}

if (!(Test-Path $ResultsDir)) {
    New-Item -ItemType Directory -Path $ResultsDir -Force | Out-Null
}
if (!$KeepExistingResults) {
    Get-ChildItem $ResultsDir -Filter "??-*.txt" -ErrorAction SilentlyContinue | Remove-Item -Force
    Remove-Item (Join-Path $ResultsDir "printer-wizard-add-slice-upload.txt") -Force -ErrorAction SilentlyContinue
}

if ([string]::IsNullOrWhiteSpace($ArtifactDir)) {
    $ArtifactDir = Join-Path (Resolve-Path ".") ("e2e-artifacts/batch-" + (Get-Date -Format "yyyyMMdd-HHmmss"))
}
New-Item -ItemType Directory -Path $ArtifactDir -Force | Out-Null
Set-Content (Join-Path $ResultsDir "current-artifact-dir.txt") $ArtifactDir

$scenarios = @(
    @{ Name="3DBenchy STL"; File="3DBenchy.stl"; Plate=$null; Kind="slice"; LoadTimeoutSeconds=120; SliceTimeoutSeconds=900 },
    @{ Name="tetrahedron STL"; File="tetrahedron.stl"; Plate=$null; Kind="slice"; LoadTimeoutSeconds=60; SliceTimeoutSeconds=300 },
    @{ Name="calib cube dual colour"; File="calib-cube-10-dual-colour-merged.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=120; SliceTimeoutSeconds=900 },
    @{ Name="colored 3DBenchy"; File="colored_3DBenchy (1).3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="H2C multi color Benchy"; File="3DBenchy-H2C-Multi-Color.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Dragon Scale infinity plate 3"; File="Dragon Scale infinity.3mf"; Plate=3; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Dragon Scale 1 plate 2 colours"; File="Dragon Scale infinity-1-plate-2-colours.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Dragon Scale new plate"; File="Dragon Scale infinity-1-plate-2-colours-new-plate.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="flippy flappy mini plate 4"; File="flippy+flappy+mini.3mf"; Plate=4; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="flippy flappy mini painted"; File="flippy+flappy+mini-with-plate-painted.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Shashibo plate 5"; File="Shashibo-h2s-textured.3mf"; Plate=5; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Button for S trousers"; File="Button-for-S-trousers.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Buzz multipart"; File="Buzz_Multipart_3MF_Bambu.3mf"; Plate=9; Kind="slice"; LoadTimeoutSeconds=600; SliceTimeoutSeconds=3600 },
    @{ Name="Korok mask 4 colour"; File="PrusaSlicer-printables-Korok_mask_4colour.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=240; SliceTimeoutSeconds=1800 },
    @{ Name="Flarewing dragon 4 filament"; File="Flarewing-Dragon_100%_4FilamentMulticolor_v1.1.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=600; SliceTimeoutSeconds=10800 },
    @{ Name="foldy coaster"; File="foldy+coaster (1).3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=240; SliceTimeoutSeconds=1800 },
    @{ Name="slip slide spin fidget plate 3"; File="slip slide spin fidget.3mf"; Plate=3; Kind="slice"; LoadTimeoutSeconds=240; SliceTimeoutSeconds=1800 },
    @{ Name="u1 auxiliary fan cover"; File="u1-auxiliary-fan-cover-hex_mw.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1200 },
    @{ Name="old legacy 3mf"; File="old.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="die single colour"; File="die-single-colour.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=900 },
    @{ Name="Goat gray"; File="Goat ( Gray ).3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1200 },
    @{ Name="Leo supports"; File="Leo_test_Supports.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=180; SliceTimeoutSeconds=1800 },
    @{ Name="Sensory twist ball"; File="SENSORY+TWIST+BALL+FIDGETS+optimised.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=300; SliceTimeoutSeconds=2400 },
    @{ Name="hanging pre cut colour"; File="hanging+pre+cut+colour+3mf.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=300; SliceTimeoutSeconds=2400 },
    @{ Name="spiderman hanging pre cut"; File="spiderman-hanging-pre-cut.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=300; SliceTimeoutSeconds=2400 },
    @{ Name="skywing seawing silkwing"; File="skywing-seawing-silkwing.3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=300; SliceTimeoutSeconds=2400 },
    @{ Name="F1 calendar"; File="2026+F1+CALENDAR+-+DATES+&+TRACK+NAMES+(P_X+SERIES).3mf"; Plate=1; Kind="slice"; LoadTimeoutSeconds=900; SliceTimeoutSeconds=7200 }
)

$scenarios | ForEach-Object { $_.Suite = 'U1'; $_.Target = '' }
$bambuScenarios = @($scenarios[0..6] | ForEach-Object {
    $copy = $_.Clone()
    $copy.Name = "Bambu $BambuTarget - $($_.Name)"
    $copy.Suite = 'Bambu'
    $copy.Target = $BambuTarget
    $copy
})
$runScenarios = switch ($Suite) {
    'U1'    { $scenarios }
    'Bambu' { $bambuScenarios }
    'Both'  { @($scenarios + $bambuScenarios) }
}

Write-Step "Batch manual E2E starting: suite=$Suite target=$BambuTarget scenarios=$($runScenarios.Count), artifacts=$ArtifactDir"
Invoke-Adb get-state | Out-Host
Invoke-Adb shell getprop ro.product.model | Out-Host

if (!$NoInstall) {
    Write-Step "Building debug APK via Gradle"
    & .\gradlew.bat --no-daemon :app:assembleDebug
    Write-Step "Installing debug APK on $Device"
    Invoke-Adb install -r "app/build/outputs/apk/debug/app-debug.apk" | Out-Host
}

if ($AgentDeviceCommand) {
    & $AgentDeviceCommand settings permission grant notifications --app $AppId | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'Device-panel notification permission failed.' }
} else {
    Invoke-Adb shell pm grant $AppId android.permission.POST_NOTIFICATIONS 2>$null
}

$passed = 0
$failed = 0
$last = if ($EndAt -gt 0) { [Math]::Min($EndAt, $runScenarios.Count) } else { $runScenarios.Count }
for ($i = $StartAt; $i -le $last; $i++) {
    $ok = Run-Scenario $runScenarios[$i - 1] $i $runScenarios.Count
    if ($ok) { $passed++ } else { $failed++ }
}

# Always include the Smart Paint round-trip checks in U1 smoke and full batches.
if ($Suite -in @('U1', 'Both')) {
    $paintScenarios = @(
        @{ Name="Smart Paint Benchy round trip"; PriorRemap=$false },
        @{ Name="Smart Paint Benchy after file colour remap"; PriorRemap=$true }
    )
    foreach ($paintScenario in $paintScenarios) {
        $paintScenario.File = '3DBenchy.stl'
        $paintScenario.Plate = $null
        $paintScenario.Kind = 'slice'
        $paintScenario.Suite = 'U1'
        $paintScenario.Target = ''
        $paintScenario.SmartPaint = $true
        $paintScenario.LoadTimeoutSeconds = 120
        $paintScenario.SliceTimeoutSeconds = 900
        $paintIndex = $runScenarios.Count + 1 + [array]::IndexOf($paintScenarios, $paintScenario)
        $ok = Run-Scenario $paintScenario $paintIndex ($runScenarios.Count + 2)
        if ($ok) { $passed++ } else { $failed++ }
    }
}

if ($IncludePrinterWizardUpload -and $Suite -in @('U1', 'Both')) {
    $wizardResult = Join-Path $ResultsDir "printer-wizard-add-slice-upload.txt"
    Write-Step "[batch add-on] START printer wizard add, slice, and upload only"
    $wizardExit = 0
    if ($UseInstalledApksForWizard) {
        try {
            $wizardResults = Join-Path $ResultsDir 'wizard-instrumented'
            & (Join-Path $PSScriptRoot 'run-instrumented-shard.ps1') -Device $Device `
                -ClassFilter 'com.u1.slicer.slicing.PrinterWizardToSliceTest' -ResultsDir $wizardResults
            $wizardSummary = Get-Content (Join-Path $wizardResults "shard-0-$Device.json") -Raw | ConvertFrom-Json
            if ($wizardSummary.passed -ne 1) { throw 'Exactly one wizard method must pass.' }
        } catch {
            $wizardExit = 1
            Write-Warning $_.Exception.Message
        }
    } else {
        & (Join-Path $PSScriptRoot "run-connected-with-progress.ps1") `
            -Device $Device `
            -ClassFilter "com.u1.slicer.slicing.PrinterWizardToSliceTest"
        $wizardExit = $LASTEXITCODE
    }
    if ($wizardExit -eq 0) {
        "SCENARIO: printer wizard add, slice, and upload only`nOVERALL: PASS" | Set-Content $wizardResult
        $passed++
        Write-Step "[batch add-on] PASS printer wizard add, slice, and upload only"
    } else {
        "SCENARIO: printer wizard add, slice, and upload only`nOVERALL: FAIL`nrunner exit: $wizardExit" | Set-Content $wizardResult
        $failed++
        Write-Step "[batch add-on] FAIL printer wizard add, slice, and upload only"
    }
}

$summary = Join-Path $ResultsDir ("batch-manual-e2e-" + (Get-Date -Format "yyyy-MM-dd-HHmmss") + ".txt")
Get-ChildItem $ResultsDir -Filter "*.txt" |
    Where-Object { $_.Name -like '??-*.txt' -or $_.Name -eq 'printer-wizard-add-slice-upload.txt' } |
    Sort-Object Name |
    ForEach-Object { Get-Content $_.FullName; ""; } |
    Set-Content $summary

Write-Step "Batch complete: passed=$passed failed=$failed summary=$summary"
if ($failed -gt 0) { exit 1 }
exit 0

