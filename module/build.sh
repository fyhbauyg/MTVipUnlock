#!/usr/bin/env bash
# Manual APK build: aapt2 -> javac -> d8 -> zip META-INF/xposed -> zipalign -> apksigner
set -e
export MSYS2_ARG_CONV_EXCL='*'

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MOD="$ROOT/module"
TOOLS="$ROOT/tools"
SDK="$LOCALAPPDATA/Android/Sdk"
BT="$SDK/build-tools/37.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
API_JAR="$TOOLS/api-classes.jar"
API82_JAR="$TOOLS/api-82.jar"

W_MOD=$(cygpath -w "$MOD"); W_BT=$(cygpath -w "$BT"); W_PLAT=$(cygpath -w "$PLATFORM")
W_API=$(cygpath -w "$API_JAR"); W_TOOLS=$(cygpath -w "$TOOLS"); W_API82=$(cygpath -w "$API82_JAR")

rm -rf "$MOD/build"; mkdir -p "$MOD/build/classes" "$MOD/build/dex" "$MOD/build/res"

echo "== 1. aapt2 compile =="
"$BT/aapt2.exe" compile --dir "$W_MOD\\res" -o "$W_MOD\\build\\res"

echo "== 2. aapt2 link =="
FLATS=""
for f in "$MOD"/build/res/*.flat; do
  [ -f "$f" ] && FLATS="$FLATS $(cygpath -w "$f")"
done
"$BT/aapt2.exe" link -o "$W_MOD\\build\\base.apk" -I "$W_PLAT" \
  --manifest "$W_MOD\\AndroidManifest.xml" --min-sdk-version 29 --target-sdk-version 36 \
  --version-code 1 --version-name 1.0 $FLATS

echo "== 3. javac =="
cd "$MOD/java"
set -e
javac -nowarn -encoding UTF-8 -source 11 -target 11 -classpath "$W_PLAT;$W_API;$W_API82" \
  -d "$W_MOD\\build\\classes" $(find . -name "*.java")
ls "$MOD/build/classes/com/yg/mtvip/"

echo "== 4. d8 =="
cd "$MOD/build/classes"
W_D8=$(cygpath -w "$BT/lib/d8.jar")
java -cp "$W_D8" com.android.tools.r8.D8 --min-api 29 --lib "$W_PLAT" --output "$W_MOD\\build\\dex" $(find . -name "*.class")

echo "== 5. package =="
cd "$MOD/build"
MODW="$W_MOD" python - <<'PY'
import zipfile, os
mod = os.environ['MODW']
os.chdir(mod + '\\build')
zin = zipfile.ZipFile('base.apk')
zout = zipfile.ZipFile('packed.apk', 'w', zipfile.ZIP_DEFLATED)
for item in zin.infolist():
    zout.writestr(item, zin.read(item.filename))
zout.writestr('classes.dex', open('dex/classes.dex', 'rb').read())
meta = os.path.join(mod, 'meta')
for base, _, files in os.walk(meta):
    for f in files:
        full = os.path.join(base, f)
        zout.writestr(os.path.relpath(full, meta).replace(os.sep, '/'), open(full, 'rb').read())
zout.close()
print('packed -> packed.apk')
PY

echo "== 6. zipalign + sign =="
"$BT/zipalign.exe" -f 4 "$W_MOD\\build\\packed.apk" "$W_MOD\\build\\aligned.apk"
if [ ! -f "$TOOLS/mtvip.jks" ]; then
  keytool -genkeypair -keystore "$W_TOOLS\\mtvip.jks" -alias mtvip -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass mtvip123 -keypass mtvip123 -dname "CN=MTVIP, OU=RE, O=YG" 2>&1 | tail -1
fi
"$BT/apksigner.bat" sign --ks "$W_TOOLS\\mtvip.jks" --ks-pass pass:mtvip123 --key-pass pass:mtvip123 \
  --out "$W_MOD\\MTVipUnlock-v1.0.apk" "$W_MOD\\build\\aligned.apk"
"$BT/apksigner.bat" verify "$W_MOD\\MTVipUnlock-v1.0.apk" && echo "SIGN_OK"
ls -la "$MOD/MTVipUnlock-v1.0.apk"
