param(
    [string]$AgentExe = "$env:LOCALAPPDATA\OpenAutomate Local Agent\OpenAutomate Local Agent.exe"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $AgentExe)) {
    throw "Agent executable not found at: $AgentExe"
}

$TaskName = "OpenAutomateLocalAgent"
$Action = New-ScheduledTaskAction -Execute $AgentExe -Argument "start"
$Trigger = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
# Interactive logon ensures headed Playwright browsers and Windows Credential Manager work properly
$Principal = New-ScheduledTaskPrincipal -UserId $env:USERNAME -LogonType Interactive -RunLevel Limited
$Settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1)

Register-ScheduledTask -TaskName $TaskName -Action $Action -Trigger $Trigger -Principal $Principal -Settings $Settings -Force | Out-Null
Start-ScheduledTask -TaskName $TaskName
Write-Host "Registered and started interactive user task: $TaskName"
