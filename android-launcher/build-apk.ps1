$ErrorActionPreference = "Stop"
$root = "c:\minevex\minevex-mobile"
$sdkRoot = Join-Path $root ".android-sdk"
$cmdDir = Join-Path $sdkRoot "cmdline-tools\latest"
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
$env:PATH = "$env:JAVA_HOME\bin;" + $env:PATH
$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot

$androidJar = Join-Path $sdkRoot "platforms\android-34\android.jar"
$buildTools = Join-Path $sdkRoot "build-tools\34.0.0"

$keystore = if ($env:MINEVEX_KEYSTORE_PATH) { $env:MINEVEX_KEYSTORE_PATH } else { Join-Path $root "release.jks" }
$ksPass = $env:MINEVEX_KEYSTORE_PASS; if (-not $ksPass) { throw "Set MINEVEX_KEYSTORE_PASS env var before signing." }
$ksAlias = "minevex"

$build = Join-Path $root "build"
if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force (Join-Path $build "gen"), (Join-Path $build "classes"), (Join-Path $build "dex"), (Join-Path $build "native\lib\arm64-v8a") | Out-Null

$aapt2 = Join-Path $buildTools "aapt2.exe"
$d8 = Join-Path $buildTools "d8.bat"
$zipalign = Join-Path $buildTools "zipalign.exe"
$apksigner = Join-Path $buildTools "apksigner.bat"

Write-Output "[1/5] Compiling Android resources & assets..."
& $aapt2 compile --dir (Join-Path $root "res") -o (Join-Path $build "res.zip")
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

& $aapt2 link -I $androidJar `
  --manifest (Join-Path $root "AndroidManifest.xml") `
  --java (Join-Path $build "gen") `
  -o (Join-Path $build "unsigned.apk") `
  (Join-Path $build "res.zip") `
  --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Output "[2/5] Compiling Java sources..."
$javaFiles = @(Get-ChildItem (Join-Path $root "src"), (Join-Path $build "gen") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
& "$env:JAVA_HOME\bin\javac.exe" -source 8 -target 8 -parameters -cp $androidJar -d (Join-Path $build "classes") $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Output "[3/5] Converting bytecode to DEX..."
$classesJar = Join-Path $build "classes.jar"
& "$env:JAVA_HOME\bin\jar.exe" cf $classesJar -C (Join-Path $build "classes") .
if ($LASTEXITCODE -ne 0) { throw "jar cf classes.jar failed" }
& $d8 --release --min-api 24 --lib $androidJar --output (Join-Path $build "dex") $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Output "[4/5] Packaging assets (POSIX paths), classes.dex & ARM64 native execution libraries..."
& "$env:JAVA_HOME\bin\jar.exe" uf (Join-Path $build "unsigned.apk") -C $root assets
if ($LASTEXITCODE -ne 0) { throw "jar uf assets failed" }

& "$env:JAVA_HOME\bin\jar.exe" uf (Join-Path $build "unsigned.apk") -C (Join-Path $build "dex") classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar uf classes.dex failed" }

Copy-Item -Force (Join-Path $root "jniLibs\arm64-v8a\*.so") (Join-Path $build "native\lib\arm64-v8a\")
# Store .so entries UNCOMPRESSED: Android 15/16 16KB-page backcompat mode requires
# uncompressed, 4KB zip-aligned ELF entries (jar uf deflates them, which breaks
# loading on 16KB-page devices). zipalign below then aligns each stored entry.
# (.NET ZipArchive on this machine ignores NoCompression, hence Python zipfile.)
$apkPath = Join-Path $build "unsigned.apk"
if (-not (Get-Command python -ErrorAction SilentlyContinue)) { throw "python is required for stored native-lib packaging" }
$storeScript = @'
import zipfile, glob, os, sys
apk, natives = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', compression=zipfile.ZIP_DEFLATED) as z:
    existing = {i.filename for i in z.infolist()}
    for path in sorted(glob.glob(os.path.join(natives, '*.so'))):
        name = 'lib/arm64-v8a/' + os.path.basename(path)
        if name in existing:
            continue
        zi = zipfile.ZipInfo(name)
        zi.compress_type = zipfile.ZIP_STORED
        with open(path, 'rb') as f, z.open(zi, 'w', force_zip64=True) as out:
            out.write(f.read())
'@
$storeScript | python - $apkPath (Join-Path $build "native\lib\arm64-v8a")
if ($LASTEXITCODE -ne 0) { throw "stored native lib packaging failed" }

# Guard against Windows backslash asset paths (which Android AssetManager cannot read)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$verifyZip = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $build "unsigned.apk"))
try {
  $badPaths = @($verifyZip.Entries | Where-Object { $_.FullName -like "*\*" })
  if ($badPaths.Count -gt 0) {
    throw "APK contains $($badPaths.Count) backslash zip entries (e.g. $($badPaths[0].FullName))"
  }
  if (-not $verifyZip.GetEntry("assets/components/lwjgl3/lwjgl-glfw-classes.jar")) {
    throw "APK missing assets/components/lwjgl3/lwjgl-glfw-classes.jar"
  }
  if (-not $verifyZip.GetEntry("assets/components/minevex/minevex-client-mod-1.21.11.jar")) {
    throw "APK missing assets/components/minevex/minevex-client-mod-1.21.11.jar"
  }
} finally {
  $verifyZip.Dispose()
}

& $zipalign -p -f 4 (Join-Path $build "unsigned.apk") (Join-Path $build "aligned.apk")
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

# Automatically derive versionName from AndroidManifest.xml and enforce match with LauncherStore.APP_VERSION
$manifestXml = Get-Content (Join-Path $root "AndroidManifest.xml") -Raw
if ($manifestXml -notmatch 'android:versionName="([^"]+)"') { throw "Could not read versionName from AndroidManifest.xml" }
$appVer = $Matches[1]
$storeJava = Get-Content (Join-Path $root "src\site\minevex\launcher\LauncherStore.java") -Raw
if ($storeJava -notmatch ('APP_VERSION\s*=\s*"' + [regex]::Escape($appVer) + '"')) {
  throw "LauncherStore.APP_VERSION does not match AndroidManifest.xml versionName ($appVer)!"
}

Write-Output "[5/5] Signing & verifying APK v2/v3 for v$appVer..."
$outApk = Join-Path $build ("Minevex-Launcher-" + $appVer + "-Android.apk")
& $apksigner sign --ks $keystore --ks-pass "pass:$ksPass" --ks-key-alias $ksAlias --key-pass "pass:$ksPass" `
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
  --out $outApk (Join-Path $build "aligned.apk")
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

& $apksigner verify --verbose $outApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

$hosted = "c:\minevex\public\downloads\Minevex-Launcher-" + $appVer + "-Android.apk"
New-Item -ItemType Directory -Force (Split-Path $hosted) | Out-Null
Copy-Item -Force $outApk $hosted
$item = Get-Item $hosted
$hash = (Get-FileHash $hosted -Algorithm SHA256).Hash.ToLower()
Write-Output "APK_238_FILE: $($item.FullName)"
Write-Output "APK_238_SIZE: $($item.Length)"
Write-Output "APK_238_SHA256: $hash"


