#!/usr/bin/env bash
# Build the Rust core for the host and Android ABIs.
#
# Usage:
#   rust/build.sh host [out-dir]
#   rust/build.sh android [out-dir]
#
# Android ABIs default to arm64-v8a,armeabi-v7a,x86_64; set RUST_ABIS to add
# x86 or restrict the set. Output layout:
#   host:    <out-dir>/libsilicon_{core,smb}.so
#   android: <out-dir>/<abi>/libsilicon_{core,smb}.so
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODE="${1:-host}"
OUT_DIR="${2:-}"

if [ -x "$HOME/.cargo/bin/cargo" ]; then
    export PATH="$HOME/.cargo/bin:$PATH"
fi

ANDROID_API=21

find_ndk() {
    if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -d "$ANDROID_NDK_HOME" ]; then
        echo "$ANDROID_NDK_HOME"
        return
    fi
    local sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
    if [ -n "$sdk" ] && [ -d "$sdk/ndk" ]; then
        find "$sdk/ndk" -mindepth 1 -maxdepth 1 -type d | sort | tail -n 1
        return
    fi
    echo "error: ANDROID_NDK_HOME or ANDROID_SDK_ROOT with ndk/ must be set" >&2
    exit 1
}

build_host() {
    cd "$SCRIPT_DIR"
    cargo build --release --package silicon_core_jni --package silicon_smb
    local dst="${OUT_DIR:-$SCRIPT_DIR/target/host}"
    mkdir -p "$dst"
    cp "$SCRIPT_DIR/target/release/libsilicon_core.so" "$dst/libsilicon_core.so"
    cp "$SCRIPT_DIR/target/release/libsilicon_smb.so" "$dst/libsilicon_smb.so"
}

build_android() {
    local ndk
    ndk="$(find_ndk)"
    local tc="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
    if [ ! -d "$tc" ]; then
        echo "error: NDK toolchain directory not found: $tc" >&2
        exit 1
    fi

    local abis="${RUST_ABIS:-arm64-v8a,armeabi-v7a,x86_64}"
    local dst_root="${OUT_DIR:-$SCRIPT_DIR/target/android-jniLibs}"
    rm -rf "$dst_root"
    mkdir -p "$dst_root"

    cd "$SCRIPT_DIR"

    IFS=',' read -ra abi_list <<< "$abis"
    for abi in "${abi_list[@]}"; do
        local triple="" clang="" env_key=""
        case "$abi" in
            arm64-v8a)
                triple="aarch64-linux-android"
                clang="$tc/aarch64-linux-android${ANDROID_API}-clang"
                env_key="CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
                ;;
            armeabi-v7a)
                triple="armv7-linux-androideabi"
                clang="$tc/armv7a-linux-androideabi${ANDROID_API}-clang"
                env_key="CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER"
                ;;
            x86_64)
                triple="x86_64-linux-android"
                clang="$tc/x86_64-linux-android${ANDROID_API}-clang"
                env_key="CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER"
                ;;
            x86)
                triple="i686-linux-android"
                clang="$tc/i686-linux-android${ANDROID_API}-clang"
                env_key="CARGO_TARGET_I686_LINUX_ANDROID_LINKER"
                ;;
            *)
                echo "error: unknown ABI '$abi'" >&2
                exit 1
                ;;
        esac
        if [ ! -x "$clang" ]; then
            echo "error: NDK linker not found: $clang" >&2
            exit 1
        fi
        env "$env_key=$clang" \
            "CC_${triple//-/_}=$clang" \
            "CXX_${triple//-/_}=${clang}++" \
            "AR_${triple//-/_}=$tc/llvm-ar" \
            cargo build --release --target "$triple" --package silicon_core_jni --package silicon_smb
        mkdir -p "$dst_root/$abi"
        cp "$SCRIPT_DIR/target/$triple/release/libsilicon_core.so" \
            "$dst_root/$abi/libsilicon_core.so"
        cp "$SCRIPT_DIR/target/$triple/release/libsilicon_smb.so" \
            "$dst_root/$abi/libsilicon_smb.so"
    done
}

case "$MODE" in
    host) build_host ;;
    android) build_android ;;
    *)
        echo "usage: $0 host|android [out-dir]" >&2
        exit 1
        ;;
esac
