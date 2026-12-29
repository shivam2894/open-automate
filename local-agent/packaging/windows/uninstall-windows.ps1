param(
    [switch]$PurgeData
)

$ErrorActionPreference = "SilentlyContinue"
$TaskName = "OpenAutomateLocalAgent"

Stop-ScheduledTask -TaskName $TaskName
Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false

$StateDir = Join-Path $env:LOCALAPPDATA "OpenAutomate\LocalAgent"
if ($PurgeData) {
    if (Test-Path $StateDir) { Remove-Item -Recurse -Force $StateDir }
    Write-Host "Removed scheduled task and purged state directory: $StateDir"
} else {
    Write-Host "Removed scheduled task. Preserved user state and pairing metadata at: $StateDir"
}
