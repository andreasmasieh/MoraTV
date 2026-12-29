$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$SDK = "C:\Users\AndreasM\AppData\Local\Android\Sdk"
$BT = "$SDK\build-tools\36.0.0"
$JAR = "$SDK\platforms\android-37.0\android.jar"
$VC = "17"
$VN = "3.3"
$KS = "kit.keystore"
$KP = "moratvkit"

Write-Host "Building MoraTV..."
if (Test-Path "build") { Remove-Item -Recurse -Force "build" }
New-Item -ItemType Directory -Force "build/res" | Out-Null
New-Item -ItemType Directory -Force "build/classes" | Out-Null
New-Item -ItemType Directory -Force "build/dex" | Out-Null

& "$BT\aapt2.exe" compile --dir res -o build/res/res.zip
& "$BT\aapt2.exe" link -I "$JAR" -A assets --manifest AndroidManifest.xml -o build/base.apk build/res/res.zip --java build/gen --min-sdk-version 26 --target-sdk-version 35 --version-code $VC --version-name $VN --auto-add-overlay

$javaFiles = @(Get-ChildItem -Recurse -Path src, build/gen -Filter "*.java" | Select-Object -ExpandProperty FullName) + @(Get-ChildItem -Recurse -Path ../liquid-glass/src/main/java -Filter "*.java" | Select-Object -ExpandProperty FullName)
$LAMBDA = "$BT\core-lambda-stubs.jar"

javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$JAR" -classpath "$LAMBDA" -d build/classes $javaFiles

python strip_mp.py build/classes

$classFiles = Get-ChildItem -Recurse -Path build/classes -Filter "*.class" | Select-Object -ExpandProperty FullName
java -cp "$BT\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$JAR" --output build/dex $classFiles

Copy-Item "build/base.apk" "build/unsigned.apk"

python -c "import zipfile, os; zf = zipfile.ZipFile('build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED); [zf.write(os.path.join(r, f), os.path.relpath(os.path.join(r, f), 'build/dex')) for r, d, fs in os.walk('build/dex') for f in fs]; zf.close()"

& "$BT\zipalign.exe" -f -p 4 build/unsigned.apk build/aligned.apk

if (-not (Test-Path $KS)) {
    keytool -genkeypair -keystore "$KS" -storepass "$KP" -keypass "$KP" -alias moratv -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=MoraTV" 2>&1
}

java -jar "$BT\lib\apksigner.jar" sign --ks "$KS" --ks-pass "pass:$KP" --key-pass "pass:$KP" --out build/MoraTV.apk build/aligned.apk
java -jar "$BT\lib\apksigner.jar" verify build/MoraTV.apk

Write-Host "Build complete: build/MoraTV.apk"

& adb -s emulator-5554 install -r build/MoraTV.apk
Write-Host "Installed on emulator-5554!"
