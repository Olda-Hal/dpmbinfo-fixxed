#!/usr/bin/env bash
# Zkompiluje Rust core pro Android (arm64-v8a + x86_64) a nakopiruje .so do jniLibs.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$HOME/.cargo/bin:$PATH"
NDK_BIN="/home/olda/Android/Sdk/ndk/30.0.16248370/toolchains/llvm/prebuilt/linux-x86_64/bin"
export PATH="$NDK_BIN:$PATH"
export CC_aarch64_linux_android="$NDK_BIN/aarch64-linux-android26-clang"
export AR_aarch64_linux_android="$NDK_BIN/llvm-ar"
export CC_x86_64_linux_android="$NDK_BIN/x86_64-linux-android26-clang"
export AR_x86_64_linux_android="$NDK_BIN/llvm-ar"
ABIS=("${@:-arm64 x86_64}")
[ $# -eq 0 ] && ABIS=(arm64 x86_64)
for abi in "${ABIS[@]}"; do
  case "$abi" in
    arm64|arm64-v8a) t=aarch64-linux-android; d=arm64-v8a ;;
    x86_64) t=x86_64-linux-android; d=x86_64 ;;
    *) echo "unknown abi $abi" >&2; exit 1 ;;
  esac
  echo "== cargo build $t"
  (cd "$ROOT/core" && cargo build --release --target "$t")
  mkdir -p "$ROOT/app/src/main/jniLibs/$d"
  cp "$ROOT/core/target/$t/release/libdpmb_core.so" "$ROOT/app/src/main/jniLibs/$d/libdpmb_core.so"
done
