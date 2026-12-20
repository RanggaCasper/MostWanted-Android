$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'C:\dev\toolchain\jdk'
$env:Path = "C:\dev\toolchain\jdk\bin;$env:Path"
$root = 'C:\Users\Admin\AppData\Local\Temp\opencode\ds4vibe'
$bt = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
$androidJar = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-35\android.jar"
$jdk = 'C:\dev\toolchain\jdk\bin'
$ndkBin = 'C:\dev\toolchain\android-sdk\ndk\27.2.12479018\toolchains\llvm\prebuilt\windows-x86_64\bin'
$clang = "$ndkBin\aarch64-linux-android35-clang++.cmd"
Remove-Item "$root\classes", "$root\dex", "$root\gen" -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item "$root\base.apk", "$root\app-unaligned.apk", "$root\app-aligned.apk", "$root\app.apk" -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$root\classes", "$root\dex" | Out-Null

# Native library (paths inside the APK must be lib/<abi>/lib*.so)
New-Item -ItemType Directory -Force "$root\lib\arm64-v8a" | Out-Null
$soFile = "$root\lib\arm64-v8a\libds4send.so"
& $clang -shared -fPIC -O2 -Wall -static-libstdc++ "-Wl,-z,max-page-size=16384" -o "$soFile" "$root\jni\ds4send.cpp" -llog
if ($LASTEXITCODE -ne 0) { throw "clang fallo: $LASTEXITCODE" }
& "$ndkBin\llvm-readelf.exe" -d $soFile 2>$null | Select-String -Pattern 'NEEDED' | ForEach-Object { $_.Line.Trim() }

& "$bt\aapt2.exe" link -o "$root\base.apk" -I $androidJar --manifest "$root\AndroidManifest.xml" --java "$root\gen" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link fallo: $LASTEXITCODE" }
$javaFiles = Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$jdk\javac.exe" -source 8 -target 8 -bootclasspath $androidJar -classpath $androidJar -d "$root\classes" $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac fallo: $LASTEXITCODE" }
$classes = Get-ChildItem "$root\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$bt\d8.bat" --lib $androidJar --min-api 31 --output "$root\dex" @classes
if ($LASTEXITCODE -ne 0) { throw "d8 fallo: $LASTEXITCODE" }
Copy-Item "$root\base.apk" "$root\app-unaligned.apk" -Force
Push-Location "$root\dex"
& "$jdk\jar.exe" -uf "$root\app-unaligned.apk" classes.dex
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "jar fallo: $LASTEXITCODE" }
Pop-Location
Push-Location "$root"
& "$jdk\jar.exe" -uf "$root\app-unaligned.apk" lib\arm64-v8a\libds4send.so
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "jar lib fallo: $LASTEXITCODE" }
Pop-Location
& "$bt\zipalign.exe" -f 4 "$root\app-unaligned.apk" "$root\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign fallo: $LASTEXITCODE" }
& "$bt\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out "$root\app.apk" "$root\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner fallo: $LASTEXITCODE" }
Write-Output "APK OK: $root\app.apk"
