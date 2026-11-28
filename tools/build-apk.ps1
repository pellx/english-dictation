param(
    [string]$Version = "1.1.0"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$android = Join-Path $root "android"

if (-not $env:ANDROID_HOME -and -not $env:ANDROID_SDK_ROOT) {
    $defaultSdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    if (Test-Path $defaultSdk) { $env:ANDROID_HOME = $defaultSdk }
}
$sdk = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $env:ANDROID_HOME }
if (-not $sdk) { throw "Set ANDROID_HOME or ANDROID_SDK_ROOT to your Android SDK." }

Copy-Item (Join-Path $root "index.html") (Join-Path $android "app\src\main\assets\index.html") -Force
Push-Location $android
try {
    & (Join-Path $android "gradlew.bat") --no-daemon assembleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed." }
} finally {
    Pop-Location
}

$unsigned = Join-Path $android "app\build\outputs\apk\release\app-release-unsigned.apk"
$releaseDir = Join-Path $root "release"
New-Item -ItemType Directory -Path $releaseDir -Force | Out-Null
$localSigningFile = Join-Path $android ".signing\keystore.properties"
$externalSigningFile = Join-Path $env:LOCALAPPDATA "EnglishDictation\signing-v1\keystore.properties"
$signingFile = if (Test-Path $localSigningFile) { $localSigningFile } else { $externalSigningFile }
if (-not (Test-Path $signingFile)) {
    $target = Join-Path $releaseDir "English-Dictation-$Version-unsigned.apk"
    Copy-Item $unsigned $target -Force
    Write-Host "Unsigned APK: $target"
    Write-Host "Configure %LOCALAPPDATA%\EnglishDictation\signing-v1\keystore.properties to produce an installable signed APK."
    exit 0
}

$signing = @{}
Get-Content $signingFile | ForEach-Object {
    if ($_ -and -not $_.StartsWith("#")) {
        $key, $value = $_ -split "=", 2
        $signing[$key] = $value
    }
}
$buildTools = Get-ChildItem (Join-Path $sdk "build-tools") -Directory |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $buildTools) { throw "Android build-tools were not found in $sdk." }
$zipalign = Join-Path $buildTools.FullName "zipalign.exe"
$apksigner = Join-Path $buildTools.FullName "apksigner.bat"
$aligned = Join-Path $releaseDir "English-Dictation-aligned.apk"
$target = Join-Path $releaseDir "English-Dictation-$Version.apk"
$keystore = Join-Path (Split-Path -Parent $signingFile) $signing.storeFile

& $zipalign -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "APK alignment failed." }
$env:DICTATION_STORE_PASSWORD = $signing.storePassword
$env:DICTATION_KEY_PASSWORD = $signing.keyPassword
try {
    & $apksigner sign --ks $keystore --ks-key-alias $signing.keyAlias `
        --ks-pass env:DICTATION_STORE_PASSWORD --key-pass env:DICTATION_KEY_PASSWORD `
        --out $target $aligned
    if ($LASTEXITCODE -ne 0) { throw "APK signing failed." }
    & $apksigner verify --verbose --print-certs $target
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed." }
} finally {
    Remove-Item Env:DICTATION_STORE_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:DICTATION_KEY_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item $aligned -Force -ErrorAction SilentlyContinue
}
Write-Host "Signed APK: $target"
