$ErrorActionPreference = 'Stop'
$signingRoot = Join-Path $env:LOCALAPPDATA 'MiosRoom/signing'
$keyStore = Join-Path $signingRoot 'mios-room-release.p12'
$passwordFile = Join-Path $signingRoot 'password.clixml'
$keyTool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
if (-not (Test-Path -LiteralPath $keyTool)) { $keyTool = (Get-Command keytool.exe).Source }
if (Test-Path -LiteralPath $signingRoot) { throw 'Signing directory already exists. Never overwrite an existing signing identity.' }
New-Item -ItemType Directory -Path $signingRoot -Force | Out-Null
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
& icacls.exe $signingRoot /inheritance:r /grant:r "${identity}:(OI)(CI)F" 'SYSTEM:(OI)(CI)F' | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Cannot protect signing directory.' }
$bytes = New-Object byte[] 48
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$password = [Convert]::ToBase64String($bytes)
try {
    ConvertTo-SecureString -String $password -AsPlainText -Force | Export-Clixml -LiteralPath $passwordFile
    $env:MIOS_NEW_RELEASE_PASSWORD = $password
    & $keyTool -genkeypair -keystore $keyStore -storetype PKCS12 -alias 'mios-room-release' -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Mio's room, OU=Android, O=Mio's room, C=CN" '-storepass:env' MIOS_NEW_RELEASE_PASSWORD '-keypass:env' MIOS_NEW_RELEASE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'Signing key generation failed.' }
    & $keyTool -list -v -keystore $keyStore -alias 'mios-room-release' '-storepass:env' MIOS_NEW_RELEASE_PASSWORD | Set-Content -LiteralPath (Join-Path $signingRoot 'certificate.txt') -Encoding utf8
    if ($LASTEXITCODE -ne 0) { throw 'Signing key verification failed.' }
    $backupRoot = Join-Path (Split-Path $PSScriptRoot -Parent) 'release/signing-backup'
    New-Item -ItemType Directory -Path $backupRoot -Force | Out-Null
    & icacls.exe $backupRoot /inheritance:r /grant:r "${identity}:(OI)(CI)F" 'SYSTEM:(OI)(CI)F' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Cannot protect backup directory.' }
    Copy-Item -LiteralPath $keyStore,$passwordFile -Destination $backupRoot
    'Password uses Windows DPAPI: only this Windows account on this installation can decrypt it. Keep the keystore and export the password to your password manager before migrating Windows. This is a local duplicate, not an offline backup.' | Set-Content -LiteralPath (Join-Path $backupRoot 'RECOVERY.txt') -Encoding utf8
    Write-Output "Long-term signing identity saved: $signingRoot"
    Write-Output "Local protected duplicate saved: $backupRoot"
} finally {
    Remove-Item Env:MIOS_NEW_RELEASE_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    [Array]::Clear($bytes, 0, $bytes.Length)
}
