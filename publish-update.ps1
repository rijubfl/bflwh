# Builds BFL Warehouse and publishes it to D:\Publish\bflwh_apk:
#   bflwh_<ver>.apk  - the app, e.g. bflwh_106.apk for 1.6 (same naming as earlier releases)
#   version.json        - version code/name, SHA-256 and release notes
# Then upload both on bflwms: Admin > PDA (publish new version). The PDAs download it from
# https://bflwms.bflgroup.ae/bflwh/ and offer the update on next app start (or within 1 hour).
#
# Remember to bump versionCode/versionName in app\build.gradle.kts first - PDAs only update
# when versionCode is higher than the installed one.
#
# Usage: publish-update.bat ["release notes"] [-Mandatory] [-NoBuild]
param(
    [string]$Notes = "",
    [switch]$Mandatory,
    [switch]$NoBuild,
    [string]$OutDir = "D:\Publish\bflwh_apk"
)
$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$apkDir = Join-Path $root "app\build\outputs\apk\debug"

if (-not $NoBuild) {
    Write-Host "=== Building APK ===" -ForegroundColor Cyan
    & (Join-Path $root "gradlew.bat") -p $root :app:assembleDebug
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
}

$meta = Get-Content (Join-Path $apkDir "output-metadata.json") -Raw | ConvertFrom-Json
$el = $meta.elements[0]
$apk = Join-Path $apkDir $el.outputFile

New-Item -ItemType Directory -Force $OutDir | Out-Null
$versionPath = Join-Path $OutDir "version.json"
if (Test-Path $versionPath) {
    $old = Get-Content $versionPath -Raw | ConvertFrom-Json
    if ([int]$el.versionCode -le [int]$old.versionCode) {
        Write-Warning "versionCode $($el.versionCode) is not higher than the last published $($old.versionCode) - PDAs will NOT see this as an update. Bump versionCode in app\build.gradle.kts."
    }
}

# 1.6 -> 106, 1.12 -> 112 (matches bflwh_103.apk / bflwh_104.apk)
$parts = ([string]$el.versionName).Split('.')
$tag = if ($parts.Count -ge 2) { "{0}{1:00}" -f [int]$parts[0], [int]$parts[1] } else { [string]$el.versionName }
$apkName = "bflwh_$tag.apk"

Copy-Item $apk (Join-Path $OutDir $apkName) -Force
$file = Get-Item (Join-Path $OutDir $apkName)
$sha = (Get-FileHash $file.FullName -Algorithm SHA256).Hash.ToLower()

$version = [ordered]@{
    versionCode = [int]$el.versionCode
    versionName = [string]$el.versionName
    apk         = "bflwh.apk"   # name on the server (bflwms serves it as /bflwh/bflwh.apk)
    sha256      = $sha
    size        = $file.Length
    notes       = $Notes
    mandatory   = [bool]$Mandatory
    published   = (Get-Date).ToString("yyyy-MM-dd HH:mm")
}
$utf8 = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllText($versionPath, ($version | ConvertTo-Json), $utf8)

Write-Host ""
Write-Host "Published to $OutDir" -ForegroundColor Green
Write-Host "  $apkName  - version $($el.versionName) (code $($el.versionCode)), $([math]::Round($file.Length / 1MB, 1)) MB"
Write-Host "  version.json"
Write-Host "Upload both on bflwms: Admin > PDA > Publish new version."
