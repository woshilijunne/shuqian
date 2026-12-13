param([string]$OutputDirectory = "")

$ErrorActionPreference = "Stop"
$ProjectRoot = $PSScriptRoot
$ToolchainRoot = $env:SHUQIAN_TOOLCHAIN
$KeyStore = $env:SHUQIAN_KEYSTORE
$KeyAlias = if ($env:SHUQIAN_KEY_ALIAS) { $env:SHUQIAN_KEY_ALIAS } else { "shuqian" }
$KeyStorePass = $env:SHUQIAN_KEYSTORE_PASS
$KeyPass = if ($env:SHUQIAN_KEY_PASS) { $env:SHUQIAN_KEY_PASS } else { $KeyStorePass }
$Python = if ($env:SHUQIAN_PYTHON) { $env:SHUQIAN_PYTHON } else { "python" }

if (-not $ToolchainRoot) { throw "Set SHUQIAN_TOOLCHAIN to the Android toolchain directory." }
if (-not $KeyStore) { throw "Set SHUQIAN_KEYSTORE to the signing keystore." }
if (-not $KeyStorePass) { throw "Set SHUQIAN_KEYSTORE_PASS in the environment." }
if (-not (Test-Path -LiteralPath $ToolchainRoot)) { throw "Android toolchain directory was not found." }
if (-not (Test-Path -LiteralPath $KeyStore)) { throw "Signing keystore was not found." }

$AndroidTools = Join-Path $ToolchainRoot "android-14"
$JavaBin = Join-Path $ToolchainRoot "jdk-17.0.21.1+2\bin"
$AndroidJar = Join-Path $ToolchainRoot "plat\android-34\android.jar"
$Aapt2 = Join-Path $AndroidTools "aapt2.exe"
$Javac = Join-Path $JavaBin "javac.exe"
$Java = Join-Path $JavaBin "java.exe"
$D8Jar = Join-Path $AndroidTools "lib\d8.jar"
$Zipalign = Join-Path $AndroidTools "zipalign.exe"
$ApkSigner = Join-Path $AndroidTools "lib\apksigner.jar"
$SourceDir = Join-Path $ProjectRoot "src\com\checkin\hub"
$ResourceDir = Join-Path $ProjectRoot "res"
$ManifestPath = Join-Path $ProjectRoot "AndroidManifest.xml"
[xml]$Manifest = Get-Content -LiteralPath $ManifestPath -Raw -Encoding UTF8
$VersionName = $Manifest.DocumentElement.GetAttribute("versionName", "http://schemas.android.com/apk/res/android")
if (-not $VersionName) { throw "Missing android:versionName in AndroidManifest.xml." }
$OutputRoot = if ($OutputDirectory) { $OutputDirectory } elseif ($env:SHUQIAN_OUT) { $env:SHUQIAN_OUT } else { Join-Path $ProjectRoot "out-$VersionName" }
$OutputRoot = [System.IO.Path]::GetFullPath($OutputRoot)
if (Test-Path -LiteralPath $OutputRoot) { throw "Output directory already exists; choose a new output path." }

function Invoke-BuildTool([string]$FilePath, [string[]]$Arguments) {
    & $FilePath @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Build step failed: $([System.IO.Path]::GetFileName($FilePath))" }
}

$ClassesDir = Join-Path $OutputRoot "classes"
$DexDir = Join-Path $OutputRoot "dex"
New-Item -ItemType Directory -Path $ClassesDir, $DexDir -Force | Out-Null
$ResourcesZip = Join-Path $OutputRoot "resources.zip"
$BaseApk = Join-Path $OutputRoot "base.apk"
$UnsignedApk = Join-Path $OutputRoot "unsigned.apk"
$AlignedApk = Join-Path $OutputRoot "aligned.apk"
$FinalApk = Join-Path $OutputRoot "shuqian-$VersionName.apk"

Write-Output "[1/7] Compile Android resources"
Invoke-BuildTool $Aapt2 @("compile", "--dir", $ResourceDir, "-o", $ResourcesZip)

Write-Output "[2/7] Compile Java sources"
$JavaFiles = @(Get-ChildItem -LiteralPath $SourceDir -Filter "*.java" | Sort-Object Name | ForEach-Object FullName)
if ($JavaFiles.Count -eq 0) { throw "No Java sources were found." }
$JavacArgs = @("-encoding", "UTF-8", "-source", "17", "-target", "17", "-classpath", $AndroidJar, "-d", $ClassesDir) + $JavaFiles
Invoke-BuildTool $Javac $JavacArgs

Write-Output "[3/7] Convert Java classes to DEX"
$ClassFiles = @(Get-ChildItem -LiteralPath $ClassesDir -Recurse -Filter "*.class" | ForEach-Object FullName)
$D8Args = @("-cp", $D8Jar, "com.android.tools.r8.D8", "--lib", $AndroidJar, "--output", $DexDir, "--min-api", "26") + $ClassFiles
Invoke-BuildTool $Java $D8Args

Write-Output "[4/7] Link Android package resources"
$LinkArgs = @("link", "-o", $BaseApk, "-I", $AndroidJar, "--manifest", $ManifestPath, "--min-sdk-version", "26", "--target-sdk-version", "34", "--auto-add-overlay", "-R", $ResourcesZip)
Invoke-BuildTool $Aapt2 $LinkArgs

Write-Output "[5/7] Package DEX into APK"
$PythonCode = @'
import os, sys, zipfile
out = sys.argv[1]
with zipfile.ZipFile(os.path.join(out, "base.apk"), "r") as source:
    with zipfile.ZipFile(os.path.join(out, "unsigned.apk"), "w", zipfile.ZIP_DEFLATED) as target:
        for entry in source.infolist():
            target.writestr(entry, source.read(entry.filename))
        target.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
'@
Invoke-BuildTool $Python @("-c", $PythonCode, $OutputRoot)

Write-Output "[6/7] Align APK"
Invoke-BuildTool $Zipalign @("-f", "-p", "4", $UnsignedApk, $AlignedApk)

Write-Output "[7/7] Sign and verify APK"
$SignArgs = @("-jar", $ApkSigner, "sign", "--ks", $KeyStore, "--ks-key-alias", $KeyAlias, "--ks-pass", "env:SHUQIAN_KEYSTORE_PASS", "--key-pass", "env:SHUQIAN_KEY_PASS", "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--out", $FinalApk, $AlignedApk)
Invoke-BuildTool $Java $SignArgs
Invoke-BuildTool $Java @("-jar", $ApkSigner, "verify", "--verbose", $FinalApk)
Write-Output "Built APK: $FinalApk"
