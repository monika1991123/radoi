#!/bin/bash
set -eu
cd "$(dirname "$0")"
umask 077
source javaenv
mkdir -p out/classes
sha256sum -c lib/jsch.sha256
# D8 needs only Java 8 classes, not the multi-release JVM variants.
python3 -B - <<'PACK'
import zipfile
with zipfile.ZipFile("lib/jsch.jar") as z, zipfile.ZipFile("out/ssh.jar","w") as out:
    for name in z.namelist():
        if name.startswith("com/") and name.endswith(".class"):out.writestr(name,z.read(name))
        if name.startswith("META-INF/LICENSE"):z.extract(name,"out/assets")
PACK
mkdir -p out/generated
J=android-34/android.jar
aapt package -J out/generated -f -A out/assets -M AndroidManifest.xml -S res -I "$J" -F out/base.apk
javac -classpath lib/jsch.jar -encoding UTF-8 -source 8 -target 8 -bootclasspath "$J:android-14/core-lambda-stubs.jar" -d out/classes src/*.java out/generated/R.java
java -cp lib/r8.jar com.android.tools.r8.D8 --thread-count 1 --min-api 26 --output out out/classes/cn/chen/radio/*.class out/ssh.jar
(cd out && zip -q base.apk classes.dex)
zipalign -f 4 out/base.apk out/aligned.apk
test -s release.p12
test -s signing.pass
java -jar android-14/lib/apksigner.jar sign --ks release.p12 --ks-pass file:signing.pass --out MorningRadio.apk out/aligned.apk
java -jar android-14/lib/apksigner.jar verify --verbose --print-certs MorningRadio.apk >out/verification.txt
grep -F "certificate SHA-256 digest: d55e6b2bca2fb62ac575d444bd898afcf0d5189322c7bd5001de3ed7479f260b" out/verification.txt
zipalign -c 4 MorningRadio.apk
sha256sum MorningRadio.apk > MorningRadio.apk.sha256
