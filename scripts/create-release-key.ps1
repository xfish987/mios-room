$ErrorActionPreference = 'Stop'
$keyStore = Join-Path (Get-Location) 'release/mios-room-release.jks'
$keyTool = 'C:\Program Files\Microsoft\jdk-21.0.12.8-hotspot\bin\keytool.exe'
$alias = 'mios-room-release'
$envName = 'MIOS_NEW_RELEASE_PASSWORD'

if (Test-Path -LiteralPath $keyStore) { throw 'Release keystore already exists; refusing to replace the signing identity.' }
if (-not (Test-Path -LiteralPath $keyTool)) { throw 'JDK keytool was not found.' }

$secure = Read-Host 'Set and retain the long-term release keystore password' -AsSecureString
if ($secure.Length -lt 16) { throw 'Use a password with at least 16 characters.' }
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    [Environment]::SetEnvironmentVariable($envName, [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr), 'Process')
    & $keyTool -genkeypair -keystore $keyStore -storetype PKCS12 -alias $alias -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Mio's room, OU=Android, O=Mio's room, C=US" "-storepass:env" $envName "-keypass:env" $envName
    if ($LASTEXITCODE -ne 0) { throw 'Release keystore generation failed.' }
}
finally {
    [Environment]::SetEnvironmentVariable($envName, $null, 'Process')
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
}

& $keyTool -list -keystore $keyStore -storetype PKCS12 -alias $alias -v
if ($LASTEXITCODE -ne 0) { throw 'Generated keystore could not be verified.' }
