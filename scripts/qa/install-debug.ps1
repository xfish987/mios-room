# Builds the debug APK, re-signs it with the local release key (so `adb install -r` keeps the
# release install's data) and launches it. Debug is the only build that enables WebView
# debugging, which is what the CDP helpers in this folder attach to.
param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')
if (-not $SkipBuild) {
    & .\gradlew.bat --no-daemon :app:assembleDebug --console=plain | Select-Object -Last 4
    if ($LASTEXITCODE -ne 0) { throw 'Debug build failed.' }
}
$signingRoot = Join-Path $env:LOCALAPPDATA 'MiosRoom/signing'
$secure = Import-Clixml -LiteralPath (Join-Path $signingRoot 'password.clixml')
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try { $env:MIOS_STORE_PASS = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
$apksigner = Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools\36.0.0\apksigner.bat'
$apk = 'app\build\outputs\apk\debug\app-debug.apk'
$signed = 'app\build\outputs\apk\debug\app-debug-releasekey.apk'
& $apksigner sign --ks (Join-Path $signingRoot 'mios-room-release.p12') --ks-key-alias mios-room-release --ks-pass env:MIOS_STORE_PASS --key-pass env:MIOS_STORE_PASS --out $signed $apk
$env:MIOS_STORE_PASS = $null
if ($LASTEXITCODE -ne 0) { throw 'Signing failed.' }
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r $signed
& $adb shell am force-stop room.mios.app
& $adb shell am start -n room.mios.app/room.mios.MainActivity | Out-Null
Write-Output 'installed'
