#!/usr/bin/env bash
# Compila la APK sin Gradle y le asigna un número de serie, como en «Bajo y piano».
#   En local:   ANDROID_HOME=/ruta/al/sdk android/build.sh      (GYM_BASE=http://… para la versión de pruebas; PIERDE=10 pierde el 10 % de las respuestas de la página)
#   En GitHub:  lo lanza .github/workflows/version.yml (BUILD_NUMBER y la clave vienen de allí)
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:?Define ANDROID_HOME}"; BT="$SDK/build-tools/35.0.0"; JAR="$SDK/platforms/android-35/android.jar"
CI="${CI:-false}"; N="${BUILD_NUMBER:-1}"; REPO="${APP_REPO:-${GITHUB_REPOSITORY:-}}"
SERIAL="RG-$(date +%y%m%d)-$(printf %04d "$N")"; VERSION_NAME="1.0.$N"
REAL=https://cng.poliwincloud.com; BASE="${GYM_BASE:-$REAL}"; PRUEBA=false; [ "$BASE" = "$REAL" ] || PRUEBA=true
if [ "$CI" = true ] && [ "$PRUEBA" = true ] && [ -z "${SOLO_PRUEBA:-}" ]; then echo "Una versión publicada no puede ser de pruebas." >&2; exit 1; fi
EXE=""; BAT=""; case "$(uname -s)" in MINGW*|MSYS*) EXE=.exe; BAT=.bat; SEP=";";; *) SEP=":";; esac

rm -rf build assets && mkdir -p build/classes build/dex build/gen assets res/values
cat > res/values/generado.xml <<X
<?xml version="1.0" encoding="utf-8"?>
<resources><string name="app_repo" translatable="false">$REPO</string><string name="gym_base" translatable="false">$BASE</string><bool name="prueba">$PRUEBA</bool><integer name="pierde">${PIERDE:-0}</integer></resources>
X
sed "s|<meta name=\"app-version\"[^>]*>|<meta name=\"app-version\" content=\"$VERSION_NAME\" data-serial=\"$SERIAL\" data-code=\"$N\" data-repo=\"$REPO\">|" ../index.html > assets/index.html
grep -q "data-code=\"$N\"" assets/index.html || { echo "No encuentro la etiqueta app-version en index.html" >&2; exit 1; }
cp ../motor/reserva.js assets/
"$BT/aapt2$EXE" compile --dir res -o build/res.zip
"$BT/aapt2$EXE" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets --java build/gen --min-sdk-version 28 --target-sdk-version 35 \
  --version-code "$N" --version-name "$VERSION_NAME ($SERIAL)" build/res.zip
javac -encoding UTF-8 -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$JAR$SEP$BT/core-lambda-stubs.jar" -d build/classes $(find src build/gen -name '*.java')
"$BT/d8$BAT" --release --min-api 28 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build && "${JAVA_HOME:+$JAVA_HOME/bin/}jar" uf unsigned.apk -C dex classes.dex)
"$BT/zipalign$EXE" -f -p 4 build/unsigned.apk build/aligned.apk

# Siempre la misma clave, o Android no instalará la actualización encima
KS=firma.jks; PASS="${KS_PASS:-}"
if [ "$CI" != true ] && [ -z "$PASS" ]; then KS=pruebas.jks; PASS=pruebas; [ -f $KS ] || keytool -genkeypair -keystore $KS -alias reservas -keyalg RSA -keysize 2048 -validity 10000 -storepass $PASS -keypass $PASS -dname "CN=Pruebas" >/dev/null 2>&1; fi
[ -f "$KS" ] && [ -n "$PASS" ] || { echo "Falta la clave de firma." >&2; exit 1; }
OUT="../ReservasGym-$SERIAL.apk"; export PASS
"$BT/apksigner$BAT" sign --ks "$KS" --ks-key-alias reservas --ks-pass env:PASS --out "$OUT" build/aligned.apk
"$BT/apksigner$BAT" verify "$OUT"
printf 'SERIAL=%s\nVERSION_NAME=%s\nVERSION_CODE=%s\nAPK=%s\n' "$SERIAL" "$VERSION_NAME" "$N" "$(cd .. && pwd)/ReservasGym-$SERIAL.apk" > build/release.env
echo "APK lista: ReservasGym-$SERIAL.apk"
