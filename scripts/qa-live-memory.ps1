$ErrorActionPreference = 'Stop'
$adb = 'C:\Users\admin\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$serial = 'emulator-5554'
$appId = 'room.mios.app'
$remote = '/data/local/tmp/mios-live-credentials.json'
$deviceFile = 'files/qa-live-credentials.json'
$tempFile = Join-Path $env:TEMP ('mios-live-' + [guid]::NewGuid().ToString('N') + '.json')

function Read-SecretText([string]$prompt) {
    $secure = Read-Host $prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

try {
    $chat = Read-SecretText 'DeepSeek API key'
    $embedding = Read-SecretText 'Zhipu API key'
    $json = @{ chat = $chat; embedding = $embedding } | ConvertTo-Json -Compress
    [IO.File]::WriteAllText($tempFile, $json, [Text.UTF8Encoding]::new($false))
    $chat = $null
    $embedding = $null
    $json = $null
    & $adb -s $serial push $tempFile $remote | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not stage private test credentials on emulator.' }
    & $adb -s $serial shell run-as $appId cp $remote $deviceFile
    if ($LASTEXITCODE -ne 0) { throw 'Could not move credentials into app-private storage.' }
    & $adb -s $serial shell rm $remote
    Remove-Item -LiteralPath $tempFile -Force
    & .\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=room.mios.LiveMemoryApiTest' --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Live API instrumentation test failed.' }
}
finally {
    $cleanupOutput = & $adb -s $serial shell run-as $appId rm -f $deviceFile 2>&1
    $cleanupOutput = & $adb -s $serial shell rm -f $remote 2>&1
    if (Test-Path -LiteralPath $tempFile) { Remove-Item -LiteralPath $tempFile -Force }
}
