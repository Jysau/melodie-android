#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
toolchain="${ANDROID_NDK_HOME:?Définis ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin"
for abi in ${ABIS:-arm64-v8a armeabi-v7a x86_64}; do
  case "$abi" in
    arm64-v8a) target=aarch64-linux-android; clang=aarch64-linux-android29-clang;;
    armeabi-v7a) target=armv7-linux-androideabi; clang=armv7a-linux-androideabi29-clang;;
    x86_64) target=x86_64-linux-android; clang=x86_64-linux-android29-clang;;
    *) echo "Architecture inconnue $abi" >&2; exit 2;;
  esac
  if [[ ! -x "$toolchain/$clang" ]]; then
    echo "Compilateur Android introuvable pour $abi dans $toolchain" >&2
    exit 1
  fi
  if [[ ! -d "$(rustc --target "$target" --print target-libdir)" ]]; then
    echo "Cible Rust absente. Lance rustup target add $target" >&2
    exit 1
  fi
  export RUSTFLAGS="-Clinker=$toolchain/$clang -Clink-arg=-Wl,-z,max-page-size=16384 -Lnative=$PWD/out/lib/$abi"
  cargo build --manifest-path engine/Cargo.toml --release --locked --target "$target"
  cp "engine/target/$target/release/libmelodie.so" "out/lib/$abi/"
done
