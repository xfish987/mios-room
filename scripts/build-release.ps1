param([switch]$LocalSigning)
$ErrorActionPreference = 'Stop'

function Read-SecretText([string]$prompt) {
    $secure = Read-Host $prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

$names = @('MIOS_RELEASE_STORE_FILE', 'MIOS_RELEASE_STORE_PASSWORD', 'MIOS_RELEASE_KEY_ALIAS', 'MIOS_RELEASE_KEY_PASSWORD')
try {
    if ($LocalSigning) {
        $signingRoot = Join-Path $env:LOCALAPPDATA 'MiosRoom/signing'
        $store = Join-Path $signingRoot 'mios-room-release.p12'
        $alias = 'mios-room-release'
        $secure = Import-Clixml -LiteralPath (Join-Path $signingRoot 'password.clixml')
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
        try { $storePassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr); $keyPassword = $storePassword }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
    } else {
    $store = Read-Host 'Long-term release keystore path'
    if (-not (Test-Path -LiteralPath $store -PathType Leaf)) { throw 'Keystore file does not exist.' }
    $alias = Read-Host 'Release key alias'
    $storePassword = Read-SecretText 'Keystore password'
    $keyPassword = Read-SecretText 'Key password'
    }
    [Environment]::SetEnvironmentVariable($names[0], (Resolve-Path -LiteralPath $store).Path, 'Process')
    [Environment]::SetEnvironmentVariable($names[1], $storePassword, 'Process')
    [Environment]::SetEnvironmentVariable($names[2], $alias, 'Process')
    [Environment]::SetEnvironmentVariable($names[3], $keyPassword, 'Process')
    $storePassword = $null
    $keyPassword = $null
    & .\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleRelease :app:lintRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Release build or verification failed.' }
    $apk = '.\app\build\outputs\apk\release\app-release.apk'
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk
    $sdkLine = Get-Content .\local.properties | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if (-not $sdkLine) { throw 'Android SDK path is missing from local.properties.' }
    $sdkRoot = $sdkLine -replace '^sdk\.dir=', '' -replace '\\:', ':'
    $apksigner = Join-Path $sdkRoot 'build-tools\36.0.0\apksigner.bat'
    & $apksigner verify --verbose --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    $metadata = Get-Content -Raw -LiteralPath '.\app\build\outputs\apk\release\output-metadata.json' | ConvertFrom-Json
    $version = $metadata.elements[0].versionName
    $deliveryRoot = Join-Path (Get-Location) 'release'
    New-Item -ItemType Directory -Path $deliveryRoot -Force | Out-Null
    $delivery = Join-Path $deliveryRoot "mios-room-$version-release.apk"
    Copy-Item -LiteralPath $apk -Destination $delivery -Force
    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $delivery).Hash.ToLowerInvariant()
    "$hash  mios-room-$version-release.apk" | Set-Content -LiteralPath (Join-Path $deliveryRoot "mios-room-$version-release.apk.sha256") -Encoding ascii
    Write-Output "Signed APK saved: $delivery"
}
finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $null, 'Process') }
    $storePassword = $null
    $keyPassword = $null
}
