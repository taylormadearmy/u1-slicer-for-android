$ErrorActionPreference = 'Stop'
$root = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString('N'))
$calls = [Collections.Generic.List[string]]::new()
function adb {
    $global:LASTEXITCODE = 0
    $command = $args -join ' '
    $calls.Add($command)
    switch -Wildcard ($command) {
        '*getprop ro.serialno' { 'mock' }
        '*pm path*' { 'package:/mock.apk' }
        '*am instrument*' {
            'INSTRUMENTATION_STATUS_CODE: 0'
            'INSTRUMENTATION_CODE: -1'
        }
        '*shell sha256sum*' { "$hash  archive" }
        '*run-as*sha256sum*' { 'corrupt  -' }
    }
}
try {
    foreach ($strict in @($true, $false)) {
        $calls.Clear()
        & "$PSScriptRoot/run-instrumented-shard.ps1" -Device mock -ResultsDir "$root/$strict" -RequireBridgeParity:$strict
        if (($calls[-1] -match ' -e requireBridgeParity true ') -ne $strict) { throw 'Incorrect parity flag' }
    }
    New-Item -ItemType Directory -Path "$root/files" | Out-Null
    'sample' | Set-Content "$root/files/state"
    & tar -cf "$root/data.tar" -C $root files
    if ($LASTEXITCODE) { throw 'Cannot create mock backup' }
    $hash = (Get-FileHash "$root/data.tar").Hash.ToLowerInvariant()
    $calls.Clear()
    try {
        & "$PSScriptRoot/restore-reconciliation-device-data.ps1" -Device 5A101JEBF24790 -BackupPath "$root/data.tar" -ExpectedSha256 $hash -EvidenceDir "$root/check"
        throw 'Restore accepted a corrupt stream'
    } catch {
        if ($_.Exception.Message -notlike 'App cannot read*') { throw }
    }
    if (($calls -match 'pm clear').Count -or $calls[-1] -notmatch 'shell rm -f /data/local/tmp/u1-restore-') {
        throw 'Failed restore must remove its temporary archive and preserve the app'
    }
    Write-Host 'PASS strict parity forwarding and failed restore cleanup with mock ADB'
} finally {
    if ((Split-Path $root -Parent) -eq ([IO.Path]::GetTempPath()).TrimEnd('\') -and (Test-Path -LiteralPath $root)) {
        Remove-Item -LiteralPath $root -Recurse -Force
    }
}
