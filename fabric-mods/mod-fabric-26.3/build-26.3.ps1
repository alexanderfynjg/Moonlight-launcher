$ErrorActionPreference = "Stop"

$modRoot = $PSScriptRoot
$mcRoot  = "C:\Users\Administrator\AppData\Roaming\.minevex-client"
$mcJar   = Join-Path $mcRoot "versions\26.3\26.3.jar"
$mmJar   = (Get-ChildItem (Join-Path $mcRoot "profiles\pvp-26-3\mods") -Filter "modmenu*.jar" | Select-Object -First 1 -ExpandProperty FullName)
$fapiJar = (Get-ChildItem (Join-Path $mcRoot "profiles\pvp-26-3\mods") -Filter "fabric-api*26.3*.jar" | Select-Object -First 1 -ExpandProperty FullName)
$libsDir = Join-Path $mcRoot "libraries"
$j25Bin  = "C:\Program Files\Microsoft\jdk-25.0.4.101-hotspot\bin"
$javac   = Join-Path $j25Bin "javac.exe"
$jarExe  = Join-Path $j25Bin "jar.exe"

$buildDir = Join-Path $modRoot "build"
$fapiDir  = Join-Path $buildDir "fapi-jars"
$clsDir   = Join-Path $buildDir "classes"
if (Test-Path $clsDir) { Remove-Item -Recurse -Force $clsDir }
New-Item -ItemType Directory -Force $fapiDir, $clsDir | Out-Null

# Ensure icon is copied from mod-fabric-1.21.11
$iconSrc = "c:\minevex\minevex-client\mod-fabric-1.21.11\src\main\resources\assets\minevex-client\icon.png"
$iconDst = Join-Path $modRoot "src\main\resources\assets\minevex-client\icon.png"
New-Item -ItemType Directory -Force (Split-Path -Parent $iconDst) | Out-Null
if (Test-Path $iconSrc) { Copy-Item -Force $iconSrc $iconDst }

# Extract nested Fabric API 26.3 jars if needed
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z = [System.IO.Compression.ZipFile]::OpenRead($fapiJar)
try {
  foreach ($e in $z.Entries) {
    if ($e.FullName -like "META-INF/jars/*.jar") {
      $out = Join-Path $fapiDir (Split-Path -Leaf $e.FullName)
      if (-not (Test-Path $out)) { [System.IO.Compression.ZipFileExtensions]::ExtractToFile($e, $out, $true) }
    }
  }
} finally { $z.Dispose() }

$cpJars = New-Object System.Collections.Generic.List[string]
$cpJars.Add($mcJar)
$cpJars.Add($mmJar)
Get-ChildItem $fapiDir -Filter "*.jar" | ForEach-Object { $cpJars.Add($_.FullName) }
Get-ChildItem $libsDir -Recurse -Filter "*.jar" | Where-Object { $_.Name -notlike "*natives*" } | ForEach-Object { $cpJars.Add($_.FullName) }
$cp = ($cpJars -join ";")

$javaFiles = @(Get-ChildItem (Join-Path $modRoot "src\main\java") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName)
$argFile = Join-Path $buildDir "javac.args"
$argsLines = New-Object System.Collections.Generic.List[string]
$argsLines.Add("--release")
$argsLines.Add("25")
$argsLines.Add("-encoding")
$argsLines.Add("UTF-8")
$argsLines.Add("-cp")
$argsLines.Add('"' + $cp.Replace('\', '/') + '"')
$argsLines.Add("-d")
$argsLines.Add('"' + $clsDir.Replace('\', '/') + '"')
foreach ($jf in $javaFiles) { $argsLines.Add('"' + $jf.Replace('\', '/') + '"') }
[System.IO.File]::WriteAllLines($argFile, $argsLines, (New-Object System.Text.UTF8Encoding($false)))
Write-Output "[1/3] Compiling Minevex Client Core 26.3 ($($javaFiles.Count) files, JDK 25)..."
& $javac "@$argFile"
if ($LASTEXITCODE -ne 0) { throw "javac mod-fabric-26.3 failed" }

Write-Output "[2/3] Copying resources & packaging minevex-client-mod-1.0.0+26.3.jar..."
Copy-Item -Recurse -Force (Join-Path $modRoot "src\main\resources\*") $clsDir
$outJar = Join-Path $buildDir "minevex-client-mod-1.0.0+26.3.jar"
& $jarExe cf $outJar -C $clsDir .
if ($LASTEXITCODE -ne 0) { throw "jar packaging failed" }

Write-Output "[3/3] Copying to PC & Mobile resources..."
$pcDst  = "c:\minevex\minevex-client\src-tauri\resources\minevex-client-mod-26.3.jar"
$mobDst = "c:\minevex\minevex-mobile\assets\components\minevex\minevex-client-mod-26.3.jar"
Copy-Item -Force $outJar $pcDst
Copy-Item -Force $outJar $mobDst

$item = Get-Item $outJar
Write-Output "MOD_263_OK=1 SIZE=$($item.Length)"
