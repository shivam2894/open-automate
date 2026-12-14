param(
    [string]$AgentVersion = "1.0.0",
    [string]$ProtocolVersion = "1.0",
    [switch]$BuildJar
)

$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$LocalAgentDir = Resolve-Path (Join-Path $ScriptDir "..\..")
$RepoRoot = Resolve-Path (Join-Path $LocalAgentDir "..")
$DistDir = Join-Path $LocalAgentDir "dist"
$WorkDir = Join-Path $LocalAgentDir "target\packaging"
$InputDir = Join-Path $WorkDir "input"
$RuntimeDir = Join-Path $WorkDir "runtime"
$JarPath = Join-Path $LocalAgentDir "target\openautomate-local-agent.jar"

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\jpackage.exe"))) {
    throw "JAVA_HOME must point to JDK 21+ with jpackage.exe and jlink.exe"
}

if ($BuildJar -or -not (Test-Path $JarPath)) {
    Push-Location $RepoRoot
    try {
        mvn -pl local-agent -am package -DskipTests
    } finally {
        Pop-Location
    }
}

if (Test-Path $InputDir) { Remove-Item -Recurse -Force $InputDir }
if (Test-Path $RuntimeDir) { Remove-Item -Recurse -Force $RuntimeDir }
New-Item -ItemType Directory -Force -Path $InputDir, $DistDir | Out-Null
Copy-Item $JarPath (Join-Path $InputDir "openautomate-local-agent.jar")

$GuiDir = Join-Path $RepoRoot "local-agent-gui"
if ((Test-Path (Join-Path $GuiDir "dist")) -and (Test-Path (Join-Path $GuiDir "dist-electron"))) {
    $GuiOut = Join-Path $InputDir "gui"
    New-Item -ItemType Directory -Force -Path $GuiOut | Out-Null
    Copy-Item -Recurse -Force (Join-Path $GuiDir "dist") (Join-Path $GuiOut "dist")
    Copy-Item -Recurse -Force (Join-Path $GuiDir "dist-electron") (Join-Path $GuiOut "dist-electron")
    Copy-Item -Force (Join-Path $GuiDir "package.json") (Join-Path $GuiOut "package.json")
}

$JlinkModules = "java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.net.http,java.prefs,java.scripting,java.sql,jdk.jfr,jdk.unsupported,jdk.crypto.ec,jdk.zipfs"
& (Join-Path $env:JAVA_HOME "bin\jlink.exe") `
    --add-modules $JlinkModules `
    --strip-debug `
    --no-man-pages `
    --no-header-files `
    --compress=zip-6 `
    --output $RuntimeDir

$MsiOut = Join-Path $WorkDir "windows-msi-out"
$WinAppOut = Join-Path $WorkDir "windows-app"
if (Test-Path $MsiOut) { Remove-Item -Recurse -Force $MsiOut }
if (Test-Path $WinAppOut) { Remove-Item -Recurse -Force $WinAppOut }
New-Item -ItemType Directory -Force -Path $MsiOut, $WinAppOut | Out-Null

$IconPath = Join-Path $GuiDir "build\icon.ico"
$IconOpts = @()
if (Test-Path $IconPath) {
    $IconOpts = @("--icon", $IconPath)
}

& (Join-Path $env:JAVA_HOME "bin\jpackage.exe") `
    --type app-image `
    --name "OpenAutomate Local Agent" `
    --app-version $AgentVersion `
    --vendor "OpenAutomate" `
    --description "OpenAutomate Personal Local Agent Runtime" `
    --input $InputDir `
    --main-jar "openautomate-local-agent.jar" `
    --main-class "org.springframework.boot.loader.launch.JarLauncher" `
    --runtime-image $RuntimeDir `
    @IconOpts `
    --dest $WinAppOut

$Arch = if ([Environment]::Is64BitOperatingSystem) { "x86_64" } else { "x86" }
$TargetMsi = Join-Path $DistDir "openautomate-local-agent-$AgentVersion-windows-$Arch.msi"

if ($env:USE_ELECTRON_BUILDER -ne "false" -and (Test-Path (Join-Path $GuiDir "node_modules\electron-builder"))) {
    Write-Host "Packaging native Electron + Java Windows .msi via electron-builder..."
    $ReleaseDir = Join-Path $GuiDir "release"
    if (Test-Path $ReleaseDir) { Remove-Item -Recurse -Force $ReleaseDir }
    Push-Location $GuiDir
    try {
        npm run pack:win
    } finally {
        Pop-Location
    }
    $BuiltMsi = Get-ChildItem -Path $ReleaseDir -Filter *.msi | Select-Object -First 1
    if (-not $BuiltMsi) {
        throw "electron-builder did not produce a .msi installer"
    }
    Move-Item -Force $BuiltMsi.FullName $TargetMsi
} else {
    # Per-user MSI avoids elevation prompts and keeps %LOCALAPPDATA%\OpenAutomate\LocalAgent per-user
    & (Join-Path $env:JAVA_HOME "bin\jpackage.exe") `
        --type msi `
        --name "OpenAutomate Local Agent" `
        --app-version $AgentVersion `
        --vendor "OpenAutomate" `
        --description "OpenAutomate Personal Local Agent Runtime" `
        --input $InputDir `
        --main-jar "openautomate-local-agent.jar" `
        --main-class "org.springframework.boot.loader.launch.JarLauncher" `
        --runtime-image $RuntimeDir `
        @IconOpts `
        --win-per-user-install `
        --win-dir-chooser `
        --win-menu `
        --win-shortcut `
        --dest $MsiOut

    $BuiltMsi = Get-ChildItem -Path $MsiOut -Filter *.msi | Select-Object -First 1
    if (-not $BuiltMsi) {
        throw "jpackage did not produce a .msi installer"
    }
    Move-Item -Force $BuiltMsi.FullName $TargetMsi
}

$ReleaseChannel = if ($env:RELEASE_CHANNEL) { $env:RELEASE_CHANNEL } else { "DEVELOPMENT" }
$RequireSigning = ($ReleaseChannel -eq "STABLE") -or ($ReleaseChannel -eq "RELEASE_CANDIDATE" -and $env:ALLOW_UNSIGNED_RC -ne "true")

if ($RequireSigning -and [string]::IsNullOrWhiteSpace($env:WINDOWS_CERT_THUMBPRINT)) {
    throw "Signing is mandatory for RELEASE_CHANNEL=$ReleaseChannel, but WINDOWS_CERT_THUMBPRINT is not set."
}

$Signed = $false
if (Test-Path "$TargetMsi.signed") { Remove-Item -Force "$TargetMsi.signed" }
if (Test-Path "$TargetMsi.signing_failed") { Remove-Item -Force "$TargetMsi.signing_failed" }

if ($env:WINDOWS_CERT_THUMBPRINT) {
    $ExpectedThumbprint = ($env:WINDOWS_CERT_THUMBPRINT -replace '\s+', '').ToUpperInvariant()
    Write-Host "Signing MSI with certificate thumbprint $ExpectedThumbprint..."
    $TimestampUrl = if ($env:WINDOWS_TIMESTAMP_URL) { $env:WINDOWS_TIMESTAMP_URL } else { "http://timestamp.digicert.com" }
    & signtool.exe sign /sha1 $ExpectedThumbprint /fd SHA256 /tr $TimestampUrl /td SHA256 $TargetMsi
    if ($LASTEXITCODE -ne 0) {
        New-Item -ItemType File -Force -Path "$TargetMsi.signing_failed" | Out-Null
        throw "signtool.exe failed with exit code $LASTEXITCODE for $TargetMsi"
    }
    $sig = Get-AuthenticodeSignature -FilePath $TargetMsi
    $actualThumbprint = if ($sig.SignerCertificate) { ($sig.SignerCertificate.Thumbprint -replace '\s+', '').ToUpperInvariant() } else { "" }
    if ($sig.Status -ne 'Valid' -or $actualThumbprint -ne $ExpectedThumbprint -or -not $sig.TimeStamperCertificate) {
        New-Item -ItemType File -Force -Path "$TargetMsi.signing_failed" | Out-Null
        throw "Authenticode signature verification failed for $TargetMsi (Status=$($sig.Status), Thumbprint=$actualThumbprint, Expected=$ExpectedThumbprint, Timestamped=$($null -ne $sig.TimeStamperCertificate))"
    }
    $Signed = $true
    New-Item -ItemType File -Force -Path "$TargetMsi.signed" | Out-Null
} else {
    Write-Host "INFO: WINDOWS_CERT_THUMBPRINT not set - building unsigned Windows development MSI."
}

$Hash = (Get-FileHash -Path $TargetMsi -Algorithm SHA256).Hash.ToLowerInvariant()
Set-Content -Path "$TargetMsi.sha256" -Value "$Hash  $(Split-Path -Leaf $TargetMsi)"

Write-Host "Windows MSI ready at: $TargetMsi (signed=$Signed, sha256=$Hash)"
