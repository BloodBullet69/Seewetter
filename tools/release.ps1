# Builds the app and signs it with the family's own key. Passwords are typed into Java's own tools and stored nowhere.
param([string]$KeyFolder = (Join-Path $env:USERPROFILE 'Seewetter-Schluessel'), [string]$OutFolder = '')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$folder = $KeyFolder
$key = Join-Path $folder 'seewetter.jks'
$sdk = (Get-Content (Join-Path $repo 'local.properties') | Where-Object { $_ -match '^sdk\.dir=' }) -replace '^sdk\.dir=', '' -replace '\\\\', '\' -replace '\\:', ':'
$apksigner = Get-ChildItem (Join-Path $sdk 'build-tools') -Recurse -Filter apksigner.bat | Sort-Object FullName | Select-Object -Last 1 -ExpandProperty FullName
$keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source
if (-not $keytool) { $keytool = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Recurse -Filter keytool.exe | Select-Object -First 1 -ExpandProperty FullName }

if (-not (Test-Path $key)) {
    New-Item -ItemType Directory -Force $folder | Out-Null
    Write-Host ''
    Write-Host 'Schritt 1: neuer Schluessel. Denk dir ein Passwort aus (mindestens 6 Zeichen) und tippe es zweimal ein.' -ForegroundColor Cyan
    Write-Host 'Beim Tippen ist nichts zu sehen, das ist normal.' -ForegroundColor Cyan
    & $keytool -genkeypair -keystore $key -storetype PKCS12 -alias seewetter -keyalg RSA -keysize 4096 -validity 12000 -dname 'CN=Seewetter'
    if ($LASTEXITCODE -ne 0) { throw 'Der Schluessel wurde nicht angelegt.' }
}

Write-Host ''
Write-Host 'App wird gebaut ...' -ForegroundColor Cyan
& (Join-Path $repo 'gradlew.bat') -p $repo -q :app:assembleRelease
if ($LASTEXITCODE -ne 0) { throw 'Der Bau ist fehlgeschlagen.' }

$version = (Select-String -Path (Join-Path $repo 'app\build.gradle.kts') -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
if (-not $OutFolder) { $OutFolder = Join-Path $repo 'fertig' }
$out = Join-Path $OutFolder "Seewetter-$version.apk"
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
Write-Host ''
Write-Host 'Schritt 2: unterschreiben. Tippe das Passwort des Schluessels noch einmal ein.' -ForegroundColor Cyan
& $apksigner sign --ks $key --ks-key-alias seewetter --v4-signing-enabled false --out $out (Join-Path $repo 'app\build\outputs\apk\release\app-release-unsigned.apk')
if ($LASTEXITCODE -ne 0) { throw 'Das Unterschreiben ist fehlgeschlagen. Stimmt das Passwort?' }
& $apksigner verify --min-sdk-version 36 $out
if ($LASTEXITCODE -ne 0) { throw 'Die fertige APK ist nicht gueltig.' }

Write-Host ''
Write-Host "Fertig: $out" -ForegroundColor Green
Write-Host "Sichere den Ordner $folder und das Passwort an einem zweiten Ort. Ohne beides sind keine Updates moeglich." -ForegroundColor Yellow
