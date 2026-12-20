#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cargo test --manifest-path crates/melodie-id3/Cargo.toml --locked --offline
mkdir -p engine/target
if [[ -z "${TEST_COVER:-}" ]]; then
  export TEST_COVER="$PWD/engine/target/fixture.jpg"
  ffmpeg -y -v error -f lavfi -i color=c=indigo:s=64x64 -frames:v 1 -threads 1 "$TEST_COVER"
fi
cargo test --manifest-path engine/Cargo.toml --locked
python3 tests/check_mp3.py engine/target "$TEST_COVER"
bash build.sh
PYTHONDONTWRITEBYTECODE=1 PYTHONPATH="$PWD/out/modules.zip" python3 tests/imports.py
tools="${BT:-${ANDROID_HOME:?ANDROID_HOME manquant}/build-tools/35.0.0}"
"$tools/zipalign" -c -P 16 4 Melodie.apk
java -jar "$tools/lib/apksigner.jar" verify --verbose Melodie.apk
python3 scripts/check_package.py Melodie.apk
