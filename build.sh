#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BT="${BT:-${ANDROID_HOME:-}/build-tools/35.0.0}"
SDK="${SDK:-${ANDROID_HOME:-}/platforms/android-35/android.jar}"
export ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"
mkdir -p out/{classes,dex}
if [ ! -e out/modules.zip ] || [ prepare.py -nt out/modules.zip ] || [ sources.json -nt out/modules.zip ]; then
  python3 prepare.py $ABIS
fi
for abi in $ABIS; do
  if [ ! -f "out/$abi.zip" ] || [ ! -f "out/lib/$abi/libmp3lame.so" ]; then
    python3 prepare.py $ABIS
    break
  fi
done
bash rust.sh
rm -rf out/classes/fr
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -I "$SDK" --manifest AndroidManifest.xml -A assets -o out/pre.apk out/res.zip
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -bootclasspath "$SDK:$BT/core-lambda-stubs.jar" -d out/classes src/*.java
java -Xmx1g -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 29 --lib "$SDK" --output out/dex $(find out/classes -name '*.class')
python3 - $ABIS <<'PY'
from pathlib import Path
import sys, zipfile
with zipfile.ZipFile('out/pre.apk', 'a') as apk:
    apk.write('out/dex/classes.dex', 'classes.dex', zipfile.ZIP_DEFLATED)
    apk.write('LICENSE', 'assets/licenses/LICENSE', zipfile.ZIP_DEFLATED)
    for notice in sorted(Path('mentions').rglob('*')):
        if notice.is_file() and not notice.is_symlink() and notice.suffix in ('', '.txt', '.0', '.1'):
            apk.write(notice, 'assets/licenses/' + notice.as_posix(), zipfile.ZIP_DEFLATED)
    for name in ['modules.zip']+[a+'.zip' for a in sys.argv[1:]]:
        apk.write('out/'+name, 'assets/'+name)
    for abi in sys.argv[1:]:
        for so in ['libpython.so','libqjs.so','libmp3lame.so','libmelodie.so']:
            name='lib/'+abi+'/'+so
            apk.write('out/'+name, name, zipfile.ZIP_DEFLATED)
PY
"$BT/zipalign" -f -P 16 4 out/pre.apk out/aligned.apk
umask 077
if [ ! -f out/identity.p12 ]; then
  openssl rand -hex 24 > out/pass
  keytool -genkeypair -dname "CN=Melodie Audio" -keyalg RSA -keysize 3072 -validity 10000 -storepass:file out/pass -keystore out/identity.p12 -alias melodie
fi
java -jar "$BT/lib/apksigner.jar" sign --ks out/identity.p12 --ks-pass file:out/pass --out Melodie.apk out/aligned.apk
java -jar "$BT/lib/apksigner.jar" verify --verbose Melodie.apk
