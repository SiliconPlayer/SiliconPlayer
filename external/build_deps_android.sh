#!/bin/bash
set -e

# -----------------------------------------------------------------------------
# Configuration
# -----------------------------------------------------------------------------
ANDROID_API=21 # minSdk

# Build deps with the app's pinned NDK (ndkVersion in app/build.gradle.kts).
SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
NDK_VERSION="$(sed -n 's/.*ndkVersion[^"]*"\([^"]*\)".*/\1/p' "$REPO_ROOT/app/build.gradle.kts" | head -n1)"
[ -n "$NDK_VERSION" ] || NDK_VERSION="29.0.14206865"

ndk_revision() {
    sed -n 's/^Pkg\.Revision = //p' "$1/source.properties" 2>/dev/null | head -n1 | tr -d ' \r'
}

ndk_candidates() {
    local dirs=()
    [ -n "${ANDROID_NDK_HOME:-}" ] && dirs+=("$ANDROID_NDK_HOME")
    [ -n "${ANDROID_HOME:-}" ] && dirs+=("$ANDROID_HOME/ndk/$NDK_VERSION" "$ANDROID_HOME/ndk/"*)
    [ -n "${ANDROID_SDK_ROOT:-}" ] && dirs+=("$ANDROID_SDK_ROOT/ndk/$NDK_VERSION" "$ANDROID_SDK_ROOT/ndk/"*)
    dirs+=("$HOME/Android/Sdk/ndk/$NDK_VERSION" "$HOME/Android/Sdk/ndk/"*
           "/opt/android-sdk/ndk/$NDK_VERSION" "/opt/android-sdk/ndk/"*
           "/opt/android-ndk")
    local d
    for d in "${dirs[@]}"; do
        [ -f "$d/source.properties" ] && [ -x "$d/ndk-build" ] && echo "$d"
    done
}

resolve_ndk_home() {
    local want="$1" d rev
    while IFS= read -r d; do
        rev="$(ndk_revision "$d")"
        [ "$rev" = "$want" ] && { echo "$d"; return 0; }
    done <<< "$(ndk_candidates)"
    return 1
}
if ANDROID_NDK_HOME_RESOLVED="$(resolve_ndk_home "$NDK_VERSION")"; then
    export ANDROID_NDK_HOME="$ANDROID_NDK_HOME_RESOLVED"
else
    echo "Error: NDK $NDK_VERSION (app/build.gradle.kts ndkVersion) not found. Scanned:"
    ndk_candidates | while IFS= read -r d; do echo "  $d ($(ndk_revision "$d"))"; done
    echo "Install it under \$ANDROID_HOME/ndk or export ANDROID_NDK_HOME to it."
    exit 1
fi

echo "Using NDK: $ANDROID_NDK_HOME"

# Host detection (linux-x86_64, darwin-x86_64, etc)
HOST_TAG="linux-x86_64"
if [[ "$OSTYPE" == "darwin"* ]]; then
    HOST_TAG="darwin-x86_64"
fi

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"
SYSROOT="$TOOLCHAIN/sysroot"
export PATH="$TOOLCHAIN/bin:$PATH"

# Build log/noise controls for external dependencies.
NPROC="$(nproc 2>/dev/null || getconf _NPROCESSORS_ONLN || echo 4)"
DEP_WARN_FLAGS="-w"
DEP_OPT_FLAGS="$DEP_WARN_FLAGS -Ofast"

# Architecture independent variables
# Default ABI pool for "all" targets.
# Keep x86 support available when explicitly requested, but exclude it from "all".
DEFAULT_ABIS=("arm64-v8a" "armeabi-v7a" "x86_64")
SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )"
ABSOLUTE_PATH="$SCRIPT_DIR"
MBEDTLS_DIR="$ABSOLUTE_PATH/mbedtls"

source "$SCRIPT_DIR/build_deps_common.sh"


# -----------------------------------------------------------------------------
# Function: Build uFMOD
# -----------------------------------------------------------------------------
build_ufmod() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/ufmod_c"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "uFMOD source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    local TARGET_CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"

    echo "Building uFMOD for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR/obj" "$INSTALL_DIR/lib" "$INSTALL_DIR/include"

    local SOURCES=(
        "$PROJECT_PATH/src/ufmod_load.c"
        "$PROJECT_PATH/src/ufmod_play.c"
        "$PROJECT_PATH/src/ufmod_mix.c"
        "$PROJECT_PATH/src/ufmod_core.c"
    )
    local objects=()
    local source object
    for source in "${SOURCES[@]}"; do
        object="$BUILD_DIR/obj/$(basename "${source%.c}").o"
        "$TARGET_CC" -fPIC -I"$PROJECT_PATH/include" -I"$PROJECT_PATH/src" $DEP_OPT_FLAGS \
            -DUFMOD_RUNTIME_QUIRKS=1 -c "$source" -o "$object"
        objects+=("$object")
    done

    "$AR" rcs "$INSTALL_DIR/lib/libufmod.a" "${objects[@]}"
    cp "$PROJECT_PATH/include/ufmod.h" "$PROJECT_PATH/include/ufmod_config.h" \
       "$INSTALL_DIR/include/"
    touch "$INSTALL_DIR/lib/.ufmod_build_stamp"
}

# -----------------------------------------------------------------------------
# Function: Build libsoxr (optional, if source is present)
# -----------------------------------------------------------------------------
build_libsoxr() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/libsoxr"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libsoxr source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    echo "Building libsoxr for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON \
        -DBUILD_TESTS=OFF \
        -DBUILD_EXAMPLES=OFF \
        -DWITH_OPENMP=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libsoxr.so" ]; then
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name libsoxr.so | head -n 1)"
        if [ -n "$built_lib" ]; then
            mkdir -p "$INSTALL_DIR/lib"
            cp "$built_lib" "$INSTALL_DIR/lib/libsoxr.so"
        fi
    fi
}

# -----------------------------------------------------------------------------
# Function: Build mbedTLS (required for FFmpeg HTTPS/TLS)
# -----------------------------------------------------------------------------
build_mbedtls() {
    local ABI=$1
    local PROJECT_PATH="$MBEDTLS_DIR"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local MBEDTLS_STAMP="$INSTALL_DIR/lib/.mbedtls_build_stamp"
    local MBEDTLS_STAMP_EXPECTED="v3.6.0-api$ANDROID_API"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "mbedTLS source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libmbedtls.a" ] && [ -f "$INSTALL_DIR/include/mbedtls/ssl.h" ] && \
       [ -f "$MBEDTLS_STAMP" ] && [ "$(cat "$MBEDTLS_STAMP" 2>/dev/null)" = "$MBEDTLS_STAMP_EXPECTED" ]; then
        echo "mbedTLS already built for $ABI -> skipping"
        return 0
    fi

    echo "Building mbedTLS for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="-fPIC $DEP_OPT_FLAGS" \
        -DCMAKE_BUILD_TYPE=Release \
        -DENABLE_PROGRAMS=OFF \
        -DENABLE_TESTING=OFF \
        -DUSE_SHARED_MBEDTLS_LIBRARY=OFF \
        -DUSE_STATIC_MBEDTLS_LIBRARY=ON \
        -DMBEDTLS_FATAL_WARNINGS=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    echo "$MBEDTLS_STAMP_EXPECTED" > "$MBEDTLS_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build FFmpeg
# -----------------------------------------------------------------------------
build_ffmpeg() {
    local ABI=$1
    echo "Building FFmpeg for $ABI..."

    local BUILD_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local SOXR_CFLAGS=""
    local SOXR_LDFLAGS=""
    local SOXR_EXTRA_LIBS=""
    local SOXR_ENABLE_FLAG=""
    local MBEDTLS_CFLAGS=""
    local MBEDTLS_LDFLAGS=""
    local MBEDTLS_EXTRA_LIBS=""
    local MBEDTLS_ENABLE_FLAG=""
    local FFMPEG_EXTRA_CFLAGS="-fPIC $DEP_OPT_FLAGS"
    local FFMPEG_AUDIO_DECODERS=""
    local FFMPEG_AUDIO_DEMUXERS=""
    local FFMPEG_VIDEO_CONTAINER_DEMUXERS=""
    local FFMPEG_ENABLED_DEMUXERS=""
    local FFMPEG_AUDIO_PARSERS=""
    local FFMPEG_PROTOCOLS=""

    mkdir -p "$BUILD_DIR"

    cd "$ABSOLUTE_PATH/ffmpeg"

    # Always clean
    make clean >/dev/null 2>&1 || true
    make distclean >/dev/null 2>&1 || true

    # Configure flags
    EXTRA_FLAGS=""
    if [ "$ABI" = "x86" ] || [ "$ABI" = "x86_64" ]; then
        EXTRA_FLAGS="--disable-asm"
    fi
    if [ "$ABI" = "arm64-v8a" ]; then
        # Disable ASM for arm64 to avoid relocation R_AARCH64_ADR_PREL_PG_HI21 errors
        # in tx_float_neon.S when linking static lib into shared lib.
        EXTRA_FLAGS="--disable-asm"
    fi

    # Audio-native demuxers.
    FFMPEG_AUDIO_DECODERS="aac,aac_fixed,aac_latm,ac3,ac3_fixed,alac,als,amrnb,amrwb,ape,atrac1,atrac3,atrac3p,atrac9,cook,dca,eac3,flac,gsm,gsm_ms,mp1,mp1float,mp2,mp2float,mp3,mp3float,mp3on4,mp3on4float,opus,qdm2,qoa,ralf,shorten,tak,truehd,tta,vorbis,wavpack,wmalossless,wmapro,wmav1,wmav2,pcm_alaw,pcm_mulaw,pcm_s8,pcm_s16be,pcm_s16le,pcm_s24be,pcm_s24le,pcm_s32be,pcm_s32le,pcm_u8,pcm_u16be,pcm_u16le,pcm_f32be,pcm_f32le,pcm_f64be,pcm_f64le"
    FFMPEG_AUDIO_DEMUXERS="aac,ac3,aiff,amr,ape,caf,concat,dsf,ffmetadata,flac,hls,mp3,ogg,qcp,rso,sdp,truehd,tta,vag,voc,w64,wav,wv,xa,xwma"
    # Video/container demuxers that may carry playable audio streams.
    FFMPEG_VIDEO_CONTAINER_DEMUXERS="anm,argo_asf,argo_brp,asf,avi,bethsoftvid,bfi,bink,binka,bmv,c93,ea,ea_cdata,flic,filmstrip,idcin,idf,iv8,ivf,kvag,lmlm4,lxf,matroska,mca,mcc,moflex,mov,mpegps,mpegts,mpegvideo,mxf,mxg,nc,nistsphere,nsv,nut,pmp,pp_bnk,pva,rcwt,redspark,rl2,rm,roq,rpl,rsd,smacker,sol,svag,thp,tiertexseq,tmv,ty,vivo,vmd,vpk,wsaud,wsvqa,wtv,xmv,yop,yuv4mpegpipe"
    FFMPEG_ENABLED_DEMUXERS="$FFMPEG_AUDIO_DEMUXERS${FFMPEG_VIDEO_CONTAINER_DEMUXERS:+,$FFMPEG_VIDEO_CONTAINER_DEMUXERS}"
    FFMPEG_AUDIO_PARSERS="aac,aac_latm,ac3,adx,amr,ape,atrac3,cook,dca,flac,gsm,mpegaudio,opus,tak,vorbis,wavpack"
    FFMPEG_PROTOCOLS="android_content,cache,concat,crypto,data,fd,file,http,https,httpproxy,pipe,subfile,tcp,tls,udp,udplite,unix"

    export ASFLAGS="-fPIC"

    if [ -f "$BUILD_DIR/lib/libsoxr.so" ] && [ -f "$BUILD_DIR/include/soxr.h" ]; then
        echo "libsoxr detected for $ABI -> enabling FFmpeg libsoxr support"
        SOXR_ENABLE_FLAG="--enable-libsoxr"
        SOXR_CFLAGS="-I$BUILD_DIR/include"
        SOXR_LDFLAGS="-L$BUILD_DIR/lib"
        SOXR_EXTRA_LIBS="-lsoxr -lm"
        FFMPEG_EXTRA_CFLAGS="$FFMPEG_EXTRA_CFLAGS $SOXR_CFLAGS"
    else
        echo "libsoxr not available for $ABI -> FFmpeg will use built-in swr resampler only"
    fi

    if [ -f "$BUILD_DIR/lib/libmbedtls.a" ] && [ -f "$BUILD_DIR/include/mbedtls/ssl.h" ]; then
        echo "mbedTLS detected for $ABI -> enabling FFmpeg HTTPS/TLS support"
        MBEDTLS_ENABLE_FLAG="--enable-mbedtls --enable-version3"
        MBEDTLS_CFLAGS="-I$BUILD_DIR/include"
        MBEDTLS_LDFLAGS="-L$BUILD_DIR/lib"
        MBEDTLS_EXTRA_LIBS="-lmbedtls -lmbedx509 -lmbedcrypto -lp256m -leverest"
        FFMPEG_EXTRA_CFLAGS="$FFMPEG_EXTRA_CFLAGS $MBEDTLS_CFLAGS"
    else
        echo "mbedTLS not available for $ABI -> FFmpeg HTTPS/TLS protocols will be unavailable"
    fi

    ./configure \
        --target-os=android \
        --arch=$ARCH \
        --cpu=$CPU \
        --cc="$CC" \
        --cxx="$CXX" \
        --ar="$AR" \
        --strip="$STRIP" \
        --nm="$NM" \
        --prefix="$BUILD_DIR" \
        --enable-cross-compile \
        --sysroot="$SYSROOT" \
        --disable-static \
        --enable-shared \
        --enable-pic \
        --disable-doc \
        --disable-programs \
        --disable-avdevice \
        --disable-swscale \
        --disable-avfilter \
        --disable-filters \
        --enable-network \
        --disable-indevs \
        --disable-outdevs \
        --disable-hwaccels \
        --disable-bsfs \
        --disable-decoders \
        --disable-demuxers \
        --disable-parsers \
        --disable-protocols \
        --disable-everything \
        --disable-encoders \
        --disable-muxers \
        --enable-decoder="$FFMPEG_AUDIO_DECODERS" \
        --enable-demuxer="$FFMPEG_ENABLED_DEMUXERS" \
        --enable-parser="$FFMPEG_AUDIO_PARSERS" \
        --enable-protocol="$FFMPEG_PROTOCOLS" \
        --enable-swresample \
        $SOXR_ENABLE_FLAG \
        $MBEDTLS_ENABLE_FLAG \
        --enable-jni \
        --extra-cflags="$FFMPEG_EXTRA_CFLAGS" \
        --extra-ldflags="$SOXR_LDFLAGS $MBEDTLS_LDFLAGS -Wl,-z,max-page-size=16384" \
        --extra-libs="$SOXR_EXTRA_LIBS $MBEDTLS_EXTRA_LIBS" \
        $EXTRA_FLAGS || { echo "Error: FFmpeg configure failed!"; exit 1; }

    make -s -j"$NPROC"
    make -s install

    cd ..
}

# -----------------------------------------------------------------------------
# Function: Build libopenmpt
# -----------------------------------------------------------------------------
build_libopenmpt() {
    local ABI=$1
    echo "Building libopenmpt for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libopenmpt"
    local OPENMPT_LIB="$INSTALL_DIR/lib/$ABI/libopenmpt.so"
    local OPENMPT_HEADER="$INSTALL_DIR/include/libopenmpt/libopenmpt.h"
    local OPENMPT_STAMP="$INSTALL_DIR/lib/.libopenmpt_build_stamp"
    local OPENMPT_STAMP_EXPECTED="api=$ANDROID_API"

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$OPENMPT_LIB" ] && [ -f "$OPENMPT_HEADER" ] && \
       [ -f "$OPENMPT_STAMP" ] && [ "$(cat "$OPENMPT_STAMP" 2>/dev/null)" = "$OPENMPT_STAMP_EXPECTED" ]; then
        echo "libopenmpt already built for $ABI -> skipping"
        return 0
    fi

    mkdir -p "$INSTALL_DIR"
    mkdir -p "$INSTALL_DIR"

    # Always Copy Android.mk/Application.mk to root to ensure we have latest source list
    echo "Copying Android.mk to libopenmpt root..."
    cp "$PROJECT_PATH/build/android_ndk/Android.mk" "$PROJECT_PATH/"
    cp "$PROJECT_PATH/build/android_ndk/Application.mk" "$PROJECT_PATH/"

    # Ensure shared library build
    sed -i 's/BUILD_STATIC_LIBRARY/BUILD_SHARED_LIBRARY/g' "$PROJECT_PATH/Android.mk"

    # Use ndk-build
    "$ANDROID_NDK_HOME/ndk-build" \
        -C "$PROJECT_PATH" \
        NDK_PROJECT_PATH="$PROJECT_PATH" \
        NDK_APPLICATION_MK="$PROJECT_PATH/Application.mk" \
        APP_BUILD_SCRIPT="$PROJECT_PATH/Android.mk" \
        APP_ABI="$ABI" \
        APP_PLATFORM="android-$ANDROID_API" \
        APP_CFLAGS="$DEP_OPT_FLAGS" \
        APP_CPPFLAGS="$DEP_OPT_FLAGS" \
        NDK_LIBS_OUT="$INSTALL_DIR/lib" \
        NDK_OUT="$PROJECT_PATH/obj/$ABI" \
        MPT_WITH_MINIMP3=1 \
        MPT_WITH_STBVORBIS=1 \
        -j"$NPROC"

    # ndk-build puts shared libs directly in NDK_LIBS_OUT/$ABI/; verify it exists.
    if [ ! -f "$INSTALL_DIR/lib/$ABI/libopenmpt.so" ]; then
        mkdir -p "$INSTALL_DIR/lib/$ABI"
        cp "$PROJECT_PATH/obj/$ABI/local/$ABI/libopenmpt.so" "$INSTALL_DIR/lib/$ABI/" || echo "Failed to copy libopenmpt.so"
    fi

    # Copy headers manually since ndk-build might not install them nicely
    # libopenmpt headers are in libopenmpt/ directory
    mkdir -p "$INSTALL_DIR/include/libopenmpt"
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt.h" "$INSTALL_DIR/include/libopenmpt/"
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt.hpp" "$INSTALL_DIR/include/libopenmpt/"
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt_config.h" "$INSTALL_DIR/include/libopenmpt/"
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt_version.h" "$INSTALL_DIR/include/libopenmpt/"
    # Also stream callbacks?
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt_stream_callbacks_file.h" "$INSTALL_DIR/include/libopenmpt/" || true
    cp "$ABSOLUTE_PATH/libopenmpt/libopenmpt/libopenmpt_stream_callbacks_fd.h" "$INSTALL_DIR/include/libopenmpt/" || true

    mkdir -p "$INSTALL_DIR/lib"
    printf '%s\n' "$OPENMPT_STAMP_EXPECTED" > "$OPENMPT_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build libxmp
# -----------------------------------------------------------------------------
build_libxmp() {
    local ABI=$1
    echo "Building libxmp for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libxmp"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libxmp source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    # Clang accepts the __symver__ attribute but emits no versioned symbol;
    # force the inline-asm .symver path instead.
    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED=ON \
        -DBUILD_STATIC=OFF \
        -DBUILD_LITE=OFF \
        -DHAVE_ATTRIBUTE_SYMVER=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

# -----------------------------------------------------------------------------
# Function: Build libayfly
# -----------------------------------------------------------------------------
build_ayfly() {
    local ABI=$1
    echo "Building libayfly for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/ayfly"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CONFIGURE_HOST=""

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libayfly source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for libayfly: $ABI"
            return 1
            ;;
    esac

    if [ ! -f "$PROJECT_PATH/configure" ]; then
        if ! command -v autoreconf >/dev/null 2>&1; then
            echo "Error: libayfly needs autotools bootstrap, but 'autoreconf' is missing."
            return 1
        fi

        echo "Bootstrapping libayfly with autoreconf..."
        (cd "$PROJECT_PATH" && autoreconf -vfi) || {
            echo "Error: libayfly autoreconf failed."
            return 1
        }
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/ayfly"

    (
        cd "$BUILD_DIR"
        # The GUI and audio drivers need wxWidgets and SDL; only the core
        # library is used here.
        # AYFly players rely on signed char semantics ((char) casts for
        # sample-loop and volume clamping); ARM ABIs default to unsigned.
        "$PROJECT_PATH/configure" \
            --host="$CONFIGURE_HOST" \
            --without-gui \
            --without-audio \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="-fPIC -fsigned-char $DEP_OPT_FLAGS" \
            CXXFLAGS="-fPIC -fsigned-char $DEP_OPT_FLAGS"

        # The converter and dumper programs (always built by the top level
        # Makefile) are not needed, so only recurse into the library.
        make --no-print-directory V=0 -j"$NPROC" -C src/libayfly
    )

    local static_lib
    static_lib="$(find "$BUILD_DIR" -type f -name 'libayfly.a' | head -n 1)"
    if [ -z "$static_lib" ]; then
        echo "Error: libayfly static archive not found after build."
        return 1
    fi

    # ayfly only builds a static archive; link a shared library from it.
    mkdir -p "$BUILD_DIR/.so_work"
    cd "$BUILD_DIR/.so_work"
    "$TOOLCHAIN/bin/llvm-ar" x "$static_lib"
    "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" -shared \
        -o "$BUILD_DIR/libayfly.so" \
        -Wl,-soname -Wl,libayfly.so \
        -fPIC $DEP_OPT_FLAGS \
        ./*.o
    cd - >/dev/null
    cp "$BUILD_DIR/libayfly.so" "$INSTALL_DIR/lib/libayfly.so"

    # Consumers have to define DISABLE_AUDIO and UNICODE/_UNICODE to match
    # how the library itself is compiled here.
    cp "$PROJECT_PATH/src/libayfly/ayfly.h" \
       "$PROJECT_PATH/src/libayfly/ayflyString.h" \
       "$PROJECT_PATH/src/libayfly/Filter3.h" \
       "$PROJECT_PATH/src/libayfly/ay.h" \
       "$PROJECT_PATH/src/libayfly/AbstractAudio.h" \
       "$INSTALL_DIR/include/ayfly/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/libayfly/z80ex/include/"*.h "$INSTALL_DIR/include/ayfly/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build libvgm
# -----------------------------------------------------------------------------
build_libvgm() {
    local ABI=$1
    echo "Building libvgm for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libvgm"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libvgm source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DLIBRARY_TYPE=SHARED \
        -DBUILD_LIBAUDIO=OFF \
        -DBUILD_LIBEMU=ON \
        -DBUILD_LIBPLAYER=ON \
        -DBUILD_TESTS=OFF \
        -DBUILD_PLAYER=OFF \
        -DBUILD_VGM2WAV=OFF \
        -DUSE_SANITIZERS=OFF \
        -DUTIL_CHARSET_CONV=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    # Some libvgm revisions do not install all headers consistently.
    # Ensure required public headers exist in prebuilt include tree.
    mkdir -p "$INSTALL_DIR/include/vgm/player" "$INSTALL_DIR/include/vgm/utils" "$INSTALL_DIR/include/vgm/emu"
    cp "$PROJECT_PATH/player/"*.h "$INSTALL_DIR/include/vgm/player/" 2>/dev/null || true
    cp "$PROJECT_PATH/player/"*.hpp "$INSTALL_DIR/include/vgm/player/" 2>/dev/null || true
    cp "$PROJECT_PATH/utils/"*.h "$INSTALL_DIR/include/vgm/utils/" 2>/dev/null || true
    cp "$PROJECT_PATH/emu/"*.h "$INSTALL_DIR/include/vgm/emu/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build libgme
# -----------------------------------------------------------------------------
build_libgme() {
    local ABI=$1
    echo "Building libgme for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libgme"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libgme source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON \
        -DGME_BUILD_SHARED=ON \
        -DGME_BUILD_STATIC=OFF \
        -DGME_BUILD_TESTING=OFF \
        -DGME_BUILD_EXAMPLES=OFF \
        -DGME_ZLIB=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

# -----------------------------------------------------------------------------
# Function: Build lazyusf2
# -----------------------------------------------------------------------------
build_lazyusf2() {
    local ABI=$1
    echo "Building lazyusf2 for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/lazyusf2"
    local LIB_OUTPUT=""

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "lazyusf2 source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/lazyusf2"

    echo "lazyusf2: using Makefile build for ABI ($ABI)."
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true

        case "$ABI" in
            "arm64-v8a")
                make -s -j"$NPROC" liblazyusf.a \
                    CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
                    AR="$TOOLCHAIN/bin/llvm-ar" \
                    CPU="AArch64" \
                    ARCH="64" \
                    OPTFLAGS="$DEP_OPT_FLAGS" \
                    OBJS_RECOMPILER_64="" \
                    OPTS_AArch64="" \
                    ROPTS_AArch64="-DARCH_MIN_ARM_NEON"
                ;;
            "armeabi-v7a")
                make -s -j"$NPROC" liblazyusf.a \
                    CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
                    AR="$TOOLCHAIN/bin/llvm-ar" \
                    CPU="arm" \
                    ARCH="32" \
                    OPTFLAGS="$DEP_OPT_FLAGS" \
                    FLAGS_32="-fPIC" \
                    OBJS_RECOMPILER_32="" \
                    OPTS_arm="" \
                    ROPTS_arm=""
                ;;
            "x86")
                make -s -j"$NPROC" liblazyusf.a \
                    CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
                    AR="$TOOLCHAIN/bin/llvm-ar" \
                    CPU="x86" \
                    ARCH="32" \
                    OPTFLAGS="$DEP_OPT_FLAGS" \
                    FLAGS_32="-fPIC -msse -mmmx -msse2" \
                    OBJS_RECOMPILER_32="" \
                    OPTS_x86="" \
                    ROPTS_x86="-DARCH_MIN_SSE2"
                ;;
            "x86_64")
                make -s -j"$NPROC" liblazyusf.a \
                    CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
                    AR="$TOOLCHAIN/bin/llvm-ar" \
                    CPU="x86_64" \
                    ARCH="64" \
                    OPTFLAGS="$DEP_OPT_FLAGS" \
                    FLAGS_64="-fPIC" \
                    OBJS_RECOMPILER_64="" \
                    OPTS_x86_64="" \
                    ROPTS_x86_64="-DARCH_MIN_SSE2"
                ;;
            *)
                echo "Unsupported ABI for lazyusf2: $ABI"
                return 1
                ;;
        esac
    )

    LIB_OUTPUT="$PROJECT_PATH/liblazyusf.a"

    if [ -z "$LIB_OUTPUT" ] || [ ! -f "$LIB_OUTPUT" ]; then
        echo "Error: lazyusf2 static library not found after build."
        return 1
    fi
    cp "$LIB_OUTPUT" "$INSTALL_DIR/lib/liblazyusf2.a"
    cp "$LIB_OUTPUT" "$INSTALL_DIR/lib/liblazyusf.a"

    while IFS= read -r header_path; do
        local rel_path
        rel_path="${header_path#"$PROJECT_PATH"/}"
        mkdir -p "$INSTALL_DIR/include/lazyusf2/$(dirname "$rel_path")"
        cp "$header_path" "$INSTALL_DIR/include/lazyusf2/$rel_path"
    done < <(find "$PROJECT_PATH" -type f -name '*.h')
}

# -----------------------------------------------------------------------------
# Function: Build psflib
# -----------------------------------------------------------------------------
build_psflib() {
    local ABI=$1
    echo "Building psflib for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/psflib"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "psflib source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/psflib"

    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        make -s -j"$NPROC" libpsflib.a \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            CFLAGS="-c -fPIC $DEP_OPT_FLAGS"
        # Link object files into a shared library.
        local objs=()
        while IFS= read -r obj; do
            objs+=("$obj")
        done < <(find "$PROJECT_PATH" -maxdepth 1 -name '*.o' | sort)
        "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" -shared \
            -o "$PROJECT_PATH/libpsflib.so" \
            -Wl,-soname -Wl,libpsflib.so \
            -fPIC $DEP_OPT_FLAGS \
            "${objs[@]}"
    )

    if [ ! -f "$PROJECT_PATH/libpsflib.so" ]; then
        echo "Error: psflib shared library not found after build."
        return 1
    fi

    cp "$PROJECT_PATH/libpsflib.so" "$INSTALL_DIR/lib/libpsflib.so"
    cp "$PROJECT_PATH/psflib.h" "$INSTALL_DIR/include/"
    cp "$PROJECT_PATH/psf2fs.h" "$INSTALL_DIR/include/"
    cp "$PROJECT_PATH/psflib.h" "$INSTALL_DIR/include/psflib/"
    cp "$PROJECT_PATH/psf2fs.h" "$INSTALL_DIR/include/psflib/"
}

# -----------------------------------------------------------------------------
# Function: Build vio2sf
# -----------------------------------------------------------------------------
build_vio2sf() {
    local ABI=$1
    echo "Building vio2sf for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/2sf/vio2sf/src/vio2sf"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "vio2sf source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    # libvio2sf is typically used together with psflib, so ensure psflib exists.
    if [ ! -f "$INSTALL_DIR/lib/libpsflib.so" ]; then
        build_psflib "$ABI"
    fi

    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/vio2sf/desmume"

    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        make -s -j"$NPROC" libvio2sf.a \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            CFLAGS="-c -fPIC $DEP_OPT_FLAGS" \
            CXXFLAGS="-c -fPIC $DEP_OPT_FLAGS" \
            OPTS="-O3 -I. -DBARRAY_DECORATE=TWOSF -DRESAMPLER_DECORATE=TWOSF $DEP_OPT_FLAGS"
        # Link object files into a shared library.
        local objs=()
        while IFS= read -r obj; do
            objs+=("$obj")
        done < <(find "$PROJECT_PATH" -name '*.o' | sort)
        "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" -shared \
            -o "$PROJECT_PATH/libvio2sf.so" \
            -Wl,-soname -Wl,libvio2sf.so \
            -fPIC $DEP_OPT_FLAGS \
            "${objs[@]}"
    )

    if [ ! -f "$PROJECT_PATH/libvio2sf.so" ]; then
        echo "Error: vio2sf shared library not found after build."
        return 1
    fi

    cp "$PROJECT_PATH/libvio2sf.so" "$INSTALL_DIR/lib/libvio2sf.so"
    cp "$PROJECT_PATH/desmume/"*.h "$INSTALL_DIR/include/vio2sf/desmume/"
}

# -----------------------------------------------------------------------------
# Function: Build libsndfile (SF3 Vorbis samples)
# -----------------------------------------------------------------------------
# Furnace vendors libsndfile 1.2.2 and links it statically into libfurnace, so
# nothing reaches the prebuilts. FluidSynth needs it as a shared library to
# decode SF3 SoundFonts, with the vendored Ogg/Vorbis baked in.
build_libsndfile() {
    local ABI=$1
    local VENDORED="$ABSOLUTE_PATH/furnace/extern"
    local PROJECT_PATH="$VENDORED/libsndfile-modified"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_ROOT="$ABSOLUTE_PATH/furnace/build_libsndfile_${ABI}"
    local PREFIX="$BUILD_ROOT/prefix"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libsndfile source not found at $PROJECT_PATH (skipping)."
        return 0
    fi
    if [ ! -d "$VENDORED/libogg" ] || [ ! -d "$VENDORED/libvorbis" ]; then
        echo "Vendored Ogg/Vorbis missing next to libsndfile (skipping)."
        return 0
    fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsndfile.so" ]; then
        echo "libsndfile already built for $ABI -> skipping"
        return 0
    fi

    echo "Building libsndfile for $ABI..."
    rm -rf "$BUILD_ROOT"
    mkdir -p "$PREFIX" "$INSTALL_DIR/lib" "$INSTALL_DIR/include"

    # The toolchain pins find_* to the NDK sysroot; prefix-relative find_package
    # calls for the vendored codecs need to see our scratch prefix too.
    local TOOLCHAIN=(-DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"
                     -DCMAKE_POLICY_VERSION_MINIMUM=3.5
                     -DANDROID_ABI="$ABI"
                     -DANDROID_PLATFORM="android-$ANDROID_API"
                     -DCMAKE_FIND_ROOT_PATH_MODE_INCLUDE=BOTH
                     -DCMAKE_FIND_ROOT_PATH_MODE_LIBRARY=BOTH)

    cmake -Wno-dev -S "$VENDORED/libogg" -B "$BUILD_ROOT/ogg" "${TOOLCHAIN[@]}" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTING=OFF -DINSTALL_DOCS=OFF \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_INSTALL_PREFIX="$PREFIX" || return 1
    cmake --build "$BUILD_ROOT/ogg" -j"$NPROC" || return 1
    cmake --install "$BUILD_ROOT/ogg" || return 1

    cmake -Wno-dev -S "$VENDORED/libvorbis" -B "$BUILD_ROOT/vorbis" "${TOOLCHAIN[@]}" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTING=OFF \
        -DCMAKE_PREFIX_PATH="$PREFIX" -DOGG_ROOT="$PREFIX" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_INSTALL_PREFIX="$PREFIX" || return 1
    cmake --build "$BUILD_ROOT/vorbis" -j"$NPROC" || return 1
    # Furnace's vendored libvorbis comments out its .pc generation but still
    # installs those files, so stage the artifacts by hand instead.
    mkdir -p "$PREFIX/lib" "$PREFIX/include"
    for archive in libvorbis libvorbisenc; do
        local built
        built="$(find "$BUILD_ROOT/vorbis" -name "${archive}.a" | head -n 1)"
        if [ -z "$built" ]; then
            echo "Error: ${archive}.a not found after build."
            return 1
        fi
        cp "$built" "$PREFIX/lib/"
    done
    cp -r "$VENDORED/libvorbis/include/vorbis" "$PREFIX/include/" || return 1

    # libsndfile ties FLAC/Vorbis/Opus to one flag, so all three vendored
    # codecs are built (statically) to get SF3's Vorbis samples.
    cmake -Wno-dev -S "$VENDORED/flac" -B "$BUILD_ROOT/flac" "${TOOLCHAIN[@]}" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTING=OFF -DBUILD_CXXLIBS=OFF \
        -DBUILD_PROGRAMS=OFF -DBUILD_EXAMPLES=OFF -DBUILD_DOCS=OFF \
        -DINSTALL_MANPAGES=OFF -DWITH_OGG=OFF \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_INSTALL_PREFIX="$PREFIX" || return 1
    cmake --build "$BUILD_ROOT/flac" -j"$NPROC" --target FLAC || return 1
    cmake --install "$BUILD_ROOT/flac" || return 1

    cmake -Wno-dev -S "$VENDORED/opus" -B "$BUILD_ROOT/opus" "${TOOLCHAIN[@]}" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=OFF -DOPUS_BUILD_TESTING=OFF -DOPUS_BUILD_PROGRAMS=OFF \
        -DOPUS_BUILD_SHARED_LIBRARY=OFF \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS -DFLOAT_APPROX" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DFLOAT_APPROX -DNDEBUG" \
        -DCMAKE_INSTALL_PREFIX="$PREFIX" || return 1
    cmake --build "$BUILD_ROOT/opus" -j"$NPROC" || return 1
    cmake --install "$BUILD_ROOT/opus" || return 1

    cmake -Wno-dev -S "$PROJECT_PATH" -B "$BUILD_ROOT/sndfile" "${TOOLCHAIN[@]}" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=ON -DBUILD_TESTING=OFF -DBUILD_PROGRAMS=OFF \
        -DENABLE_EXTERNAL_LIBS=ON -DENABLE_MPEG=OFF \
        -DCMAKE_DISABLE_FIND_PACKAGE_mp3lame=ON \
        -DCMAKE_DISABLE_FIND_PACKAGE_mpg123=ON \
        -DFLAC_ROOT="$PREFIX" \
        -DFLAC_INCLUDE_DIR="$PREFIX/include" \
        -DFLAC_LIBRARY="$PREFIX/lib/libFLAC.a" \
        -DOPUS_INCLUDE_DIR="$PREFIX/include" \
        -DOPUS_LIBRARY="$PREFIX/lib/libopus.a" \
        -DCMAKE_PREFIX_PATH="$PREFIX" \
        -DVorbis_ROOT="$PREFIX" \
        -DVorbis_Vorbis_INCLUDE_DIR="$PREFIX/include" \
        -DVorbis_Vorbis_LIBRARY="$PREFIX/lib/libvorbis.a" \
        -DVorbis_Enc_INCLUDE_DIR="$PREFIX/include" \
        -DVorbis_Enc_LIBRARY="$PREFIX/lib/libvorbisenc.a" \
        -DOGG_INCLUDE_DIR="$PREFIX/include" \
        -DOGG_LIBRARY="$PREFIX/lib/libogg.a" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_LINKER_FLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR" || return 1
    cmake --build "$BUILD_ROOT/sndfile" -j"$NPROC" || return 1
    cmake --install "$BUILD_ROOT/sndfile" || return 1

    if [ ! -f "$INSTALL_DIR/lib/libsndfile.so" ]; then
        echo "Error: libsndfile.so not found after build."
        return 1
    fi
    rm -rf "$PREFIX"
    echo "libsndfile built for $ABI."
}

# -----------------------------------------------------------------------------
# Function: Build FluidSynth
# -----------------------------------------------------------------------------
build_fluidsynth() {
    local ABI=$1
    echo "Building FluidSynth for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/fluidsynth"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "FluidSynth source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -Dosal=cpp11 \
        -Denable-alsa=OFF \
        -Denable-aufile=OFF \
        -Denable-dbus=OFF \
        -Denable-ipv6=OFF \
        -Denable-jack=OFF \
        -Denable-ladspa=OFF \
        -Denable-libinstpatch=OFF \
        -Denable-libsndfile=ON \
        -Denable-midishare=OFF \
        -Denable-network=OFF \
        -Denable-oss=OFF \
        -Denable-dsound=OFF \
        -Denable-wasapi=OFF \
        -Denable-waveout=OFF \
        -Denable-winmidi=OFF \
        -Denable-sdl3=OFF \
        -Denable-pulseaudio=OFF \
        -Denable-pipewire=OFF \
        -Denable-readline=OFF \
        -Denable-threads=ON \
        -Denable-openmp=OFF \
        -Denable-native-dls=OFF \
        -Denable-limiter=OFF \
        -DCMAKE_PREFIX_PATH="$INSTALL_DIR" \
        -DSndFile_DIR="$INSTALL_DIR/lib/cmake/SndFile" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" --target libfluidsynth -j"$NPROC"

    if [ -f "$BUILD_DIR/src/libfluidsynth.so" ]; then
        cp "$BUILD_DIR/src/libfluidsynth.so" "$INSTALL_DIR/lib/"
    else
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name 'libfluidsynth.so' | head -n 1)"
        if [ -n "$built_lib" ]; then
            mkdir -p "$INSTALL_DIR/lib"
            cp "$built_lib" "$INSTALL_DIR/lib/"
        fi
    fi

    mkdir -p "$INSTALL_DIR/include/fluidsynth"
    cp "$PROJECT_PATH/include/fluidsynth/"*.h "$INSTALL_DIR/include/fluidsynth/" 2>/dev/null || true
    cp "$BUILD_DIR/include/fluidsynth/"*.h "$INSTALL_DIR/include/fluidsynth/" 2>/dev/null || true
    cp "$BUILD_DIR/include/fluidsynth.h" "$INSTALL_DIR/include/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build libresid
# -----------------------------------------------------------------------------
build_libresid() {
    local ABI=$1
    echo "Building libresid for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/resid"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CONFIGURE_HOST=""

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libresid source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libresid.so" ] && \
       [ -f "$INSTALL_DIR/include/resid/sid.h" ] && \
       [ -f "$INSTALL_DIR/include/resid/siddefs.h" ]; then
        echo "libresid already built for $ABI -> skipping"
        return 0
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for libresid: $ABI"
            return 1
            ;;
    esac

    if [ ! -f "$PROJECT_PATH/configure" ]; then
        if ! command -v autoreconf >/dev/null 2>&1; then
            echo "Error: libresid needs autotools bootstrap, but 'autoreconf' is missing."
            return 1
        fi

        echo "Bootstrapping libresid with autoreconf..."
        (cd "$PROJECT_PATH" && autoreconf -vfi) || {
            echo "Error: libresid autoreconf failed."
            return 1
        }
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/resid"

    (
        cd "$BUILD_DIR"
        "$PROJECT_PATH/configure" \
            --host="$CONFIGURE_HOST" \
            --disable-arch \
            --enable-silent-rules \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="-fPIC $DEP_OPT_FLAGS" \
            CXXFLAGS="-fPIC $DEP_OPT_FLAGS"

        make --no-print-directory V=0 -j"$NPROC"
    )

    # resid only builds a static archive; manually link a shared library.
    local static_lib
    static_lib="$(find "$BUILD_DIR" -type f -name 'libresid.a' | head -n 1)"
    if [ -z "$static_lib" ]; then
        echo "Error: libresid static archive not found after build."
        return 1
    fi
    mkdir -p "$BUILD_DIR/.so_work"
    cd "$BUILD_DIR/.so_work"
    "$TOOLCHAIN/bin/llvm-ar" x "$static_lib"
    "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" -shared \
        -o "$BUILD_DIR/libresid.so" \
        -Wl,-soname -Wl,libresid.so \
        -fPIC $DEP_OPT_FLAGS \
        ./*.o
    cd -
    cp "$BUILD_DIR/libresid.so" "$INSTALL_DIR/lib/libresid.so"

    cp "$PROJECT_PATH/"*.h "$INSTALL_DIR/include/resid/" 2>/dev/null || true
    cp "$BUILD_DIR/"*.h "$INSTALL_DIR/include/resid/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build libresidfp
# -----------------------------------------------------------------------------
build_libresidfp() {
    local ABI=$1
    echo "Building libresidfp for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libresidfp"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CONFIGURE_HOST=""

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libresidfp source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libresidfp.so" ] && \
       [ -f "$INSTALL_DIR/include/residfp/residfp.h" ] && \
       [ -f "$INSTALL_DIR/lib/pkgconfig/libresidfp.pc" ]; then
        echo "libresidfp already built for $ABI -> skipping"
        return 0
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for libresidfp: $ABI"
            return 1
            ;;
    esac

    if [ ! -f "$PROJECT_PATH/configure" ]; then
        if ! command -v autoreconf >/dev/null 2>&1; then
            echo "Error: libresidfp needs autotools bootstrap, but 'autoreconf' is missing."
            return 1
        fi

        echo "Bootstrapping libresidfp with autoreconf..."
        (cd "$PROJECT_PATH" && autoreconf -vfi) || {
            echo "Error: libresidfp autoreconf failed."
            return 1
        }
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    (
        cd "$BUILD_DIR"
        "$PROJECT_PATH/configure" \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --enable-shared \
            --disable-static \
            --enable-silent-rules \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="-fPIC $DEP_OPT_FLAGS" \
            CXXFLAGS="-fPIC $DEP_OPT_FLAGS"

        make --no-print-directory V=0 -j"$NPROC"
        make --no-print-directory V=0 install
    )

    if [ ! -f "$INSTALL_DIR/lib/libresidfp.so" ]; then
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name 'libresidfp.so' | head -n 1)"
        if [ -z "$built_lib" ]; then
            echo "Error: libresidfp shared library not found after build."
            return 1
        fi
        mkdir -p "$INSTALL_DIR/lib"
        cp "$built_lib" "$INSTALL_DIR/lib/"
    fi
}

# -----------------------------------------------------------------------------
# Function: Build libsidplayfp
# -----------------------------------------------------------------------------
build_libsidplayfp() {
    local ABI=$1
    echo "Building libsidplayfp for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libsidplayfp"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CONFIGURE_HOST=""

    local SIDPLAYFP_STAMP="$INSTALL_DIR/lib/.libsidplayfp_build_stamp"
    local SIDPLAYFP_STAMP_EXPECTED="api=$ANDROID_API;compat=export-sidemu-v2"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libsidplayfp source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsidplayfp.so" ] && \
       [ -f "$SIDPLAYFP_STAMP" ] && \
       [ "$(cat "$SIDPLAYFP_STAMP" 2>/dev/null)" = "$SIDPLAYFP_STAMP_EXPECTED" ]; then
        echo "libsidplayfp already built for $ABI -> skipping"
        return 0
    fi

    # Build libresidfp first when available so sidplayfp can enable RESIDFP.
    if [ -d "$ABSOLUTE_PATH/libresidfp" ]; then
        build_libresidfp "$ABI"
    fi
    if [ -d "$ABSOLUTE_PATH/resid" ]; then
        build_libresid "$ABI"
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for libsidplayfp: $ABI"
            return 1
            ;;
    esac

    if [ ! -f "$PROJECT_PATH/configure" ]; then
        if ! command -v autoreconf >/dev/null 2>&1; then
            echo "Error: libsidplayfp needs autotools bootstrap, but 'autoreconf' is missing."
            return 1
        fi

        if [ ! -d "$PROJECT_PATH/src/builders/exsid-builder/driver/m4" ] || \
           [ ! -f "$PROJECT_PATH/src/builders/usbsid-builder/driver/src/USBSID.cpp" ]; then
            echo "Error: libsidplayfp submodule dependencies are missing."
            echo "Run:"
            echo "  git -C \"$PROJECT_PATH\" submodule update --init --recursive"
            return 1
        fi

        echo "Bootstrapping libsidplayfp with autoreconf..."
        (cd "$PROJECT_PATH" && autoreconf -vfi) || {
            echo "Error: libsidplayfp autoreconf failed."
            echo "Hint: verify submodules are initialized:"
            echo "  git -C \"$PROJECT_PATH\" submodule update --init --recursive"
            return 1
        }
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    (
        cd "$BUILD_DIR"
        PKG_CONFIG_PATH="$INSTALL_DIR/lib/pkgconfig" \
        PKG_CONFIG_LIBDIR="$INSTALL_DIR/lib/pkgconfig" \
        RESIDFP_CFLAGS="-I$INSTALL_DIR/include" \
        RESIDFP_LIBS="-L$INSTALL_DIR/lib -lresidfp" \
        "$PROJECT_PATH/configure" \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --enable-shared \
            --disable-static \
            --disable-tests \
            --enable-tests=no \
            --enable-testsuite=no \
            --enable-silent-rules \
            --with-usbsid=no \
            --with-exsid=no \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="-fPIC $DEP_OPT_FLAGS" \
            CXXFLAGS="-fPIC $DEP_OPT_FLAGS"

        make --no-print-directory V=0 -j"$NPROC"
        make --no-print-directory V=0 install
    )

    if [ -f "$INSTALL_DIR/lib/libsidplayfp.so" ]; then
        :
    else
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name 'libsidplayfp.so' | head -n 1)"
        if [ -z "$built_lib" ]; then
            echo "Error: libsidplayfp shared library not found after build."
            return 1
        fi
        mkdir -p "$INSTALL_DIR/lib"
        cp "$built_lib" "$INSTALL_DIR/lib/"
    fi

    printf '%s\n' "$SIDPLAYFP_STAMP_EXPECTED" > "$SIDPLAYFP_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build cRSID shared library
# -----------------------------------------------------------------------------
build_crsid() {
    local ABI=$1
    echo "Building cRSID for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/cRSID"
    local LIBCRSID_DIR="$PROJECT_PATH/libcRSID"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local TARGET_CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "cRSID source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$LIBCRSID_DIR/libcRSID.c" ] || [ ! -f "$LIBCRSID_DIR/libcRSID.h" ] || \
       [ ! -f "$LIBCRSID_DIR/Config.h" ] || [ ! -f "$LIBCRSID_DIR/Optimize.h" ]; then
        echo "Error: cRSID library sources not found in $LIBCRSID_DIR."
        return 1
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/crsid"

    "$TARGET_CC" -c "$LIBCRSID_DIR/libcRSID.c" \
        -o "$BUILD_DIR/libcRSID.o" \
        -I"$LIBCRSID_DIR" \
        -fPIC $DEP_OPT_FLAGS \
        -DCRSID_LIBRARY

    "$TARGET_CC" -shared \
        -o "$INSTALL_DIR/lib/libcRSID.so" \
        -Wl,-soname -Wl,libcRSID.so \
        "$BUILD_DIR/libcRSID.o"

    cp "$LIBCRSID_DIR/libcRSID.h" "$INSTALL_DIR/include/crsid/"
    cp "$LIBCRSID_DIR/Config.h" "$INSTALL_DIR/include/crsid/"
    cp "$LIBCRSID_DIR/Optimize.h" "$INSTALL_DIR/include/crsid/"
}

# -----------------------------------------------------------------------------
# Function: Build sc68 stack (unice68 + file68 + libsc68)
# -----------------------------------------------------------------------------
build_sc68() {
    local ABI=$1
    echo "Building sc68 for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/sc68"
    local CONFIGURE_HOST=""
    local AS68_TOOL="$PROJECT_PATH/as68/as68"
    local SC68_STAMP="$INSTALL_DIR/lib/.sc68_build_stamp"
    local SC68_STAMP_EXPECTED="api=$ANDROID_API;compat=api21-stdio-v1"
    local SC68_CFLAGS="-fPIC $DEP_OPT_FLAGS"
    local SC68_CXXFLAGS="-fPIC $DEP_OPT_FLAGS"

    if [ "$ANDROID_API" -le 21 ]; then
        SC68_CFLAGS="$SC68_CFLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1 -Dstdin=__sF+0"
        SC68_CXXFLAGS="$SC68_CXXFLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1 -Dstdin=__sF+0"
    fi

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "sc68 source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsc68.so" ] && \
       [ -f "$INSTALL_DIR/lib/libfile68.so" ] && \
       [ -f "$INSTALL_DIR/lib/libunice68.so" ] && \
       [ -f "$INSTALL_DIR/include/sc68/sc68.h" ] && [ -f "$SC68_STAMP" ] && \
       [ "$(cat "$SC68_STAMP" 2>/dev/null)" = "$SC68_STAMP_EXPECTED" ]; then
        echo "sc68 already built for $ABI -> skipping"
        return 0
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for sc68: $ABI"
            return 1
            ;;
    esac

    if ! command -v autoreconf >/dev/null 2>&1; then
        echo "Error: sc68 build needs autotools bootstrap, but 'autoreconf' is missing."
        return 1
    fi
    if ! command -v hexdump >/dev/null 2>&1; then
        echo "Error: sc68 build needs 'hexdump' to generate trap68.h."
        return 1
    fi

    mkdir -p "$PROJECT_PATH/unice68/m4" "$PROJECT_PATH/file68/m4" "$PROJECT_PATH/libsc68/m4"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/unice68/vcversion.sh"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/file68/vcversion.sh"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/libsc68/vcversion.sh"
    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include"

    (
        cd "$PROJECT_PATH/as68"
        cc -std=gnu89 -O2 \
            -DPACKAGE_VERSION='"build-deps"' \
            -DPACKAGE_URL='"https://sourceforge.net/p/sc68"' \
            -o as68 as68.c error.c expression.c opcode.c word.c
    )

    (
        cd "$PROJECT_PATH/unice68"
        make distclean >/dev/null 2>&1 || true
        rm -rf autom4te.cache
        mkdir -p autom4te.cache
        autoreconf -vfi -I "$PROJECT_PATH/aclocal68"
        ./configure \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --enable-shared \
            --disable-static \
            --disable-unice68-cli \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="$SC68_CFLAGS" \
            CXXFLAGS="$SC68_CXXFLAGS"
        make -s -j"$NPROC"
        make -s install
    )

    (
        cd "$PROJECT_PATH/file68"
        make distclean >/dev/null 2>&1 || true
        rm -rf autom4te.cache
        mkdir -p autom4te.cache
        autoreconf -vfi -I "$PROJECT_PATH/aclocal68"
        PKG_CONFIG_PATH="$INSTALL_DIR/lib/pkgconfig" \
        PKG_CONFIG_LIBDIR="$INSTALL_DIR/lib/pkgconfig" \
        ./configure \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --enable-shared \
            --disable-static \
            --enable-replay-rom=yes \
            --enable-file68-data=no \
            --enable-file=yes \
            --enable-fd=yes \
            --enable-mem=yes \
            --enable-registry=no \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="$SC68_CFLAGS" \
            CXXFLAGS="$SC68_CXXFLAGS"
        make -s -j"$NPROC"
        make -s install
    )

    (
        cd "$PROJECT_PATH/libsc68"
        make distclean >/dev/null 2>&1 || true
        rm -rf autom4te.cache
        mkdir -p autom4te.cache
        autoreconf -vfi -I "$PROJECT_PATH/aclocal68"
        PKG_CONFIG_PATH="$INSTALL_DIR/lib/pkgconfig" \
        PKG_CONFIG_LIBDIR="$INSTALL_DIR/lib/pkgconfig" \
        ./configure \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --enable-shared \
            --disable-static \
            --enable-dialog=no \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            RANLIB="$TOOLCHAIN/bin/llvm-ranlib" \
            STRIP="$TOOLCHAIN/bin/llvm-strip" \
            CFLAGS="$SC68_CFLAGS" \
            CXXFLAGS="$SC68_CXXFLAGS"

        if grep -Eq '^TWEAK:[[:space:]]*=[[:space:]]*$' asm/version.s; then
            sed -i 's/^TWEAK:[[:space:]]*=.*/TWEAK:\t= 0/' asm/version.s
        fi

        "$AS68_TOOL" asm/trapfunc.s -o trapfunc.bin >/dev/null
        hexdump -ve '1/1 "%d,\n"' trapfunc.bin > sc68/trap68.h
        rm -f trapfunc.bin

        make -s -j"$NPROC"
        make -s install
    )

    printf '%s\n' "$SC68_STAMP_EXPECTED" > "$SC68_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build libbinio
# -----------------------------------------------------------------------------
build_libbinio() {
    local ABI=$1
    echo "Building libbinio for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libbinio"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CMAKE_SOURCE="$PROJECT_PATH"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libbinio source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$CMAKE_SOURCE/CMakeLists.txt" ]; then
        local nested_cmakelists
        nested_cmakelists="$(find "$PROJECT_PATH" -mindepth 2 -maxdepth 3 -type f -name CMakeLists.txt | head -n 1)"
        if [ -n "$nested_cmakelists" ]; then
            CMAKE_SOURCE="$(dirname "$nested_cmakelists")"
            echo "libbinio: using nested CMake source root: $CMAKE_SOURCE"
        fi
    fi

    if [ ! -f "$CMAKE_SOURCE/CMakeLists.txt" ]; then
        echo "Error: libbinio source at $PROJECT_PATH does not contain CMakeLists.txt."
        echo "Ensure submodules are initialized:"
        echo "  git -C \"$ABSOLUTE_PATH\" submodule update --init --recursive"
        return 1
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$CMAKE_SOURCE" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON \
        -Dlibbinio_BUILD_SHARED_LIBS=ON \
        -Dlibbinio_BUILD_DOCUMENTATION=OFF \
        -Dlibbinio_INCLUDE_PACKAGING=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ -f "$INSTALL_DIR/lib/liblibbinio.so" ] && [ ! -f "$INSTALL_DIR/lib/libbinio.so" ]; then
        cp "$INSTALL_DIR/lib/liblibbinio.so" "$INSTALL_DIR/lib/libbinio.so"
    fi

    if [ ! -f "$INSTALL_DIR/lib/libbinio.so" ] && [ ! -f "$INSTALL_DIR/lib/liblibbinio.so" ]; then
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name 'lib*binio.so' | head -n 1)"
        if [ -z "$built_lib" ]; then
            echo "Error: libbinio shared library not found after build."
            return 1
        fi
        mkdir -p "$INSTALL_DIR/lib"
        cp "$built_lib" "$INSTALL_DIR/lib/libbinio.so"
    fi

    if [ ! -f "$INSTALL_DIR/include/binio.h" ]; then
        mkdir -p "$INSTALL_DIR/include"
        cp "$CMAKE_SOURCE/src/"*.h "$INSTALL_DIR/include/" 2>/dev/null || true
        cp "$BUILD_DIR/src/generated/include/binio.h" "$INSTALL_DIR/include/" 2>/dev/null || true
    fi
}

# -----------------------------------------------------------------------------
# Function: Build adplug
# -----------------------------------------------------------------------------
build_adplug() {
    local ABI=$1
    echo "Building adplug for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/adplug"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "adplug source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$PROJECT_PATH/CMakeLists.txt" ]; then
        echo "Error: adplug source at $PROJECT_PATH does not contain CMakeLists.txt."
        echo "Ensure submodules are initialized:"
        echo "  git -C \"$ABSOLUTE_PATH\" submodule update --init --recursive"
        return 1
    fi

    if [ ! -f "$INSTALL_DIR/lib/libbinio.so" ]; then
        build_libbinio "$ABI"
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON \
        -Dadplug_BUILD_SHARED_LIBS=ON \
        -DADPLUG_PRECOMPILED_HEADERS=OFF \
        -Dlibadplug_BUILD_DOCUMENTATION=OFF \
        -Dadplug_INCLUDE_TEST=OFF \
        -Dadplug_INCLUDE_PACKAGING=ON \
        -DCMAKE_PREFIX_PATH="$INSTALL_DIR" \
        -Dlibbinio_DIR="$INSTALL_DIR/lib/cmake/libbinio" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libadplug.so" ]; then
        local built_lib
        built_lib="$(find "$BUILD_DIR" -type f -name 'libadplug.so' | head -n 1)"
        if [ -z "$built_lib" ]; then
            echo "Error: adplug shared library not found after build."
            return 1
        fi
        mkdir -p "$INSTALL_DIR/lib"
        cp "$built_lib" "$INSTALL_DIR/lib/libadplug.so"
    fi

    mkdir -p "$INSTALL_DIR/include/adplug"
    cp "$PROJECT_PATH/src/"*.h "$INSTALL_DIR/include/adplug/" 2>/dev/null || true
    cp "$BUILD_DIR/src/generated/include/adplug/version.h" "$INSTALL_DIR/include/adplug/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build libzakalwe
# -----------------------------------------------------------------------------
build_libzakalwe() {
    local ABI=$1
    echo "Building libzakalwe for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libzakalwe"
    local ZAKALWE_STAMP="$INSTALL_DIR/lib/.libzakalwe_build_stamp"
    local ZAKALWE_STAMP_EXPECTED="api=$ANDROID_API;compat=api21-stdio-v2"
    local ZAKALWE_CFLAGS="-fPIC $DEP_OPT_FLAGS"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libzakalwe source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$ANDROID_API" -le 21 ]; then
        ZAKALWE_CFLAGS="$ZAKALWE_CFLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1"
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libzakalwe.so" ] && \
       [ -f "$INSTALL_DIR/include/zakalwe/string.h" ] && [ -f "$ZAKALWE_STAMP" ] && \
       [ "$(cat "$ZAKALWE_STAMP" 2>/dev/null)" = "$ZAKALWE_STAMP_EXPECTED" ]; then
        echo "libzakalwe already built for $ABI -> skipping"
        return 0
    fi

    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/zakalwe"

    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true

        CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
        CFLAGS="$ZAKALWE_CFLAGS" \
        ./configure

        # configure hardcodes CFLAGS; override on the make command line.
        make --no-print-directory V=0 -j"$NPROC" \
            AR="$TOOLCHAIN/bin/llvm-ar" \
            CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            CFLAGS="$ZAKALWE_CFLAGS -I include -g -pthread -D_DEFAULT_SOURCE" \
            static_pack.o
    )

    if [ ! -f "$PROJECT_PATH/static_pack.o" ]; then
        echo "Error: libzakalwe object payload not found after build."
        return 1
    fi

    # static_pack.o is a static archive (ar cr), not a real object.
    # Extract objects and link them into a shared library.
    mkdir -p "$PROJECT_PATH/.so_work"
    cd "$PROJECT_PATH/.so_work"
    "$TOOLCHAIN/bin/llvm-ar" x "$PROJECT_PATH/static_pack.o"
    "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" -shared \
        -o "$INSTALL_DIR/lib/libzakalwe.so" \
        -Wl,-soname -Wl,libzakalwe.so \
        -fPIC $ZAKALWE_CFLAGS \
        ./*.o
    cd -
    cp "$PROJECT_PATH/include/zakalwe/"*.h "$INSTALL_DIR/include/zakalwe/" 2>/dev/null || true
    printf '%s\n' "$ZAKALWE_STAMP_EXPECTED" > "$ZAKALWE_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build bencodetools
# -----------------------------------------------------------------------------
build_bencodetools() {
    local ABI=$1
    echo "Building bencodetools for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/bencodetools"
    local BENCODE_STAMP="$INSTALL_DIR/lib/.bencodetools_build_stamp"
    local BENCODE_STAMP_EXPECTED="api=$ANDROID_API;compat=api21-stdio-v1"
    local BENCODE_CFLAGS="-fPIC $DEP_OPT_FLAGS"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "bencodetools source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$ANDROID_API" -le 21 ]; then
        BENCODE_CFLAGS="$BENCODE_CFLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1"
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libbencodetools.so" ] && \
       [ -f "$INSTALL_DIR/include/bencodetools/bencode.h" ] && [ -f "$BENCODE_STAMP" ] && \
       [ "$(cat "$BENCODE_STAMP" 2>/dev/null)" = "$BENCODE_STAMP_EXPECTED" ]; then
        echo "bencodetools already built for $ABI -> skipping"
        return 0
    fi

    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/bencodetools"

    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true

        CFLAGS="$BENCODE_CFLAGS" \
        LDFLAGS="-L$INSTALL_DIR/lib" \
        ./configure \
            --prefix="$INSTALL_DIR" \
            --without-python \
            --c-compiler="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"

        make --no-print-directory V=0 -j"$NPROC" compile-c
    )

    if [ ! -f "$PROJECT_PATH/bencode.o" ]; then
        echo "Error: bencodetools object payload not found after build."
        return 1
    fi

    "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" -shared \
        -o "$INSTALL_DIR/lib/libbencodetools.so" \
        -Wl,-soname -Wl,libbencodetools.so \
        "$PROJECT_PATH/bencode.o"
    cp "$PROJECT_PATH/include/bencodetools/"*.h "$INSTALL_DIR/include/bencodetools/" 2>/dev/null || true
    printf '%s\n' "$BENCODE_STAMP_EXPECTED" > "$BENCODE_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build vasm host tool (required by UADE score build)
# -----------------------------------------------------------------------------
build_vasm_host() {
    echo "Building vasm host tool..."

    local PROJECT_PATH="$ABSOLUTE_PATH/vasm"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "Error: vasm source not found at $PROJECT_PATH."
        return 1
    fi

    if [ "$FORCE_CLEAN" -eq 1 ]; then
        (
            cd "$PROJECT_PATH"
            make --no-print-directory clean >/dev/null 2>&1 || true
        )
    fi

    if [ -x "$PROJECT_PATH/vasmm68k_mot" ]; then
        echo "vasm host tool already built -> skipping"
        return 0
    fi

    (
        cd "$PROJECT_PATH"
        make --no-print-directory -j"$NPROC" CPU=m68k SYNTAX=mot
    )

    if [ ! -x "$PROJECT_PATH/vasmm68k_mot" ]; then
        echo "Error: vasm build succeeded but vasmm68k_mot is missing."
        return 1
    fi
}

# -----------------------------------------------------------------------------
# Function: Build uade (libuade shared)
# -----------------------------------------------------------------------------
build_uade() {
    local ABI=$1
    echo "Building uade for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/uade"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CONFIGURE_HOST=""
    local UADE_DEPS_PREFIX="$BUILD_DIR/uade_deps_prefix"
    local HOST_VASM_WRAPPER_DIR="$BUILD_DIR/.host-tools"
    local HOST_VASM_WRAPPER="$HOST_VASM_WRAPPER_DIR/vasm.vasmm68k-mot"
    local HOST_NATIVE_CC=""
    local UADE_LIB="$INSTALL_DIR/lib/libuade.so"
    local UADE_HEADER="$INSTALL_DIR/include/uade/uade.h"
    local UADE_CORE="$INSTALL_DIR/lib/uade/uadecore"
    local UADE_STAMP="$INSTALL_DIR/lib/.uade_build_stamp"
    local UADE_STAMP_EXPECTED="api=$ANDROID_API"

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$UADE_LIB" ] && [ -f "$UADE_HEADER" ] && [ -f "$UADE_CORE" ] && \
       [ -f "$UADE_STAMP" ] && [ "$(cat "$UADE_STAMP" 2>/dev/null)" = "$UADE_STAMP_EXPECTED" ]; then
        echo "uade already built for $ABI -> skipping"
        return 0
    fi

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "uade source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$PROJECT_PATH/configure" ]; then
        echo "Error: uade source at $PROJECT_PATH does not contain configure."
        return 1
    fi

    if command -v gcc >/dev/null 2>&1; then
        HOST_NATIVE_CC="$(command -v gcc)"
    elif command -v cc >/dev/null 2>&1; then
        HOST_NATIVE_CC="$(command -v cc)"
    else
        echo "Error: no host C compiler found (gcc/cc) for UADE helper tools."
        return 1
    fi

    # UADE build depends on host vasm + libzakalwe + bencode-tools.
    build_vasm_host || return 1

    # UADE libuade build depends on libzakalwe + bencode-tools.
    # Auto-build dependencies when missing, or when clean mode is requested.
    if [ "$FORCE_CLEAN" -eq 1 ] || [ ! -f "$INSTALL_DIR/lib/libzakalwe.so" ] || \
       [ ! -f "$INSTALL_DIR/include/zakalwe/string.h" ]; then
        build_libzakalwe "$ABI"
    fi
    if [ "$FORCE_CLEAN" -eq 1 ] || [ ! -f "$INSTALL_DIR/lib/libbencodetools.so" ] || \
       [ ! -f "$INSTALL_DIR/include/bencodetools/bencode.h" ]; then
        build_bencodetools "$ABI"
    fi
    if [ ! -f "$INSTALL_DIR/lib/libzakalwe.so" ] || [ ! -f "$INSTALL_DIR/include/zakalwe/string.h" ] || \
       [ ! -f "$INSTALL_DIR/lib/libbencodetools.so" ] || [ ! -f "$INSTALL_DIR/include/bencodetools/bencode.h" ]; then
        echo "Error: uade dependencies still missing for $ABI after attempted build."
        return 1
    fi

    case "$ABI" in
        "arm64-v8a")
            CONFIGURE_HOST="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            CONFIGURE_HOST="arm-linux-androideabi"
            ;;
        "x86_64")
            CONFIGURE_HOST="x86_64-linux-android"
            ;;
        "x86")
            CONFIGURE_HOST="i686-linux-android"
            ;;
        *)
            echo "Unsupported ABI for uade: $ABI"
            return 1
            ;;
    esac

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/uade"
    mkdir -p "$UADE_DEPS_PREFIX/lib" "$UADE_DEPS_PREFIX/include"
    mkdir -p "$HOST_VASM_WRAPPER_DIR"

    # UADE configure looks for shared-lib names when resolving prefixes.
    ln -sfn "$INSTALL_DIR/lib/libzakalwe.so" "$UADE_DEPS_PREFIX/lib/libzakalwe.so"
    ln -sfn "$INSTALL_DIR/lib/libbencodetools.so" "$UADE_DEPS_PREFIX/lib/libbencodetools.so"
    ln -sfn "$INSTALL_DIR/include/zakalwe" "$UADE_DEPS_PREFIX/include/zakalwe"
    ln -sfn "$INSTALL_DIR/include/bencodetools" "$UADE_DEPS_PREFIX/include/bencodetools"

    cat > "$HOST_VASM_WRAPPER" <<EOF
#!/usr/bin/env bash
exec "$ABSOLUTE_PATH/vasm/vasmm68k_mot" "\$@"
EOF
    chmod +x "$HOST_VASM_WRAPPER"

    (
        cd "$BUILD_DIR"
        PATH="$HOST_VASM_WRAPPER_DIR:$PATH" \
        CC="$HOST_NATIVE_CC" \
        CXX="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
        AR="$TOOLCHAIN/bin/llvm-ar" \
        CFLAGS="-fPIC $DEP_OPT_FLAGS" \
        LDFLAGS="-L$INSTALL_DIR/lib" \
        "$PROJECT_PATH/configure" \
            --srcdir="$PROJECT_PATH" \
            --host="$CONFIGURE_HOST" \
            --prefix="$INSTALL_DIR" \
            --pkg-config=false \
            --without-uade123 \
            --without-uadesimple \
            --without-uadefs \
            --without-write-audio \
            --without-avx2 \
            --bencode-tools-prefix="$UADE_DEPS_PREFIX" \
            --libzakalwe-prefix="$UADE_DEPS_PREFIX" \
            --target-cc="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
            --target-ar="$TOOLCHAIN/bin/llvm-ar" \
            --target-objcopy="$TOOLCHAIN/bin/llvm-objcopy"

        PATH="$HOST_VASM_WRAPPER_DIR:$PATH" make --no-print-directory V=0 -j"$NPROC" staticlibuade uadecore score
    )

    if [ ! -f "$BUILD_DIR/src/frontends/common/libuade.a" ]; then
        echo "Error: uade static library not found after build."
        return 1
    fi

    # Wrap the static archive into a shared library.
    "$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" -shared \
        -o "$INSTALL_DIR/lib/libuade.so" \
        -Wl,-soname -Wl,libuade.so \
        -fPIC \
        -Wl,--whole-archive "$BUILD_DIR/src/frontends/common/libuade.a" -Wl,--no-whole-archive \
        -L"$INSTALL_DIR/lib" -lzakalwe -lbencodetools
    cp "$BUILD_DIR/src/frontends/include/uade/"*.h "$INSTALL_DIR/include/uade/" 2>/dev/null || true

    if [ ! -f "$BUILD_DIR/src/uadecore" ]; then
        echo "Error: uadecore binary not found after build."
        return 1
    fi
    if [ ! -f "$BUILD_DIR/amigasrc/score/score" ]; then
        echo "Error: UADE score binary not found after build."
        return 1
    fi

    mkdir -p "$INSTALL_DIR/lib/uade" "$INSTALL_DIR/share/uade"
    cp "$BUILD_DIR/src/uadecore" "$INSTALL_DIR/lib/uade/uadecore"
    cp "$BUILD_DIR/amigasrc/score/score" "$INSTALL_DIR/share/uade/score"
    cp "$PROJECT_PATH/uaerc" "$INSTALL_DIR/share/uade/uaerc"
    cp "$PROJECT_PATH/eagleplayer.conf" "$INSTALL_DIR/share/uade/eagleplayer.conf"
    rm -rf "$INSTALL_DIR/share/uade/players"
    cp -R "$PROJECT_PATH/players" "$INSTALL_DIR/share/uade/players"

    mkdir -p "$INSTALL_DIR/lib"
    printf '%s\n' "$UADE_STAMP_EXPECTED" > "$UADE_STAMP"
}

# -----------------------------------------------------------------------------
# Function: Build hivelytracker replayer (libhivelytracker shared)
# -----------------------------------------------------------------------------
build_hivelytracker() {
    local ABI=$1
    echo "Building hivelytracker for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/hivelytracker"
    local REPLAYER_DIR="$PROJECT_PATH/Replayer_Windows"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local TARGET_CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "hivelytracker source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$REPLAYER_DIR/hvl_replay.c" ] || [ ! -f "$REPLAYER_DIR/hvl_tables.c" ] || \
       [ ! -f "$REPLAYER_DIR/hvl_replay.h" ] || [ ! -f "$REPLAYER_DIR/hvl_tables.h" ]; then
        echo "Error: hivelytracker replayer sources not found in $REPLAYER_DIR."
        return 1
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libhivelytracker.so" ] && \
       [ -f "$INSTALL_DIR/include/hivelytracker/hvl_replay.h" ] && \
       [ -f "$INSTALL_DIR/include/hivelytracker/hvl_tables.h" ]; then
        echo "hivelytracker already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/hivelytracker"

    # Upstream headers rely on tentative globals in headers; keep common-symbol
    # behavior to avoid duplicate-definition link issues with modern clang.
    # Hively uses "typedef char int8" and requires signed semantics for waveform math.
    # Android NDK defaults plain char to unsigned on ARM, so force signed char here.
    "$TARGET_CC" -c "$REPLAYER_DIR/hvl_replay.c" \
        -o "$BUILD_DIR/hvl_replay.o" \
        -fPIC -fcommon -fsigned-char $DEP_OPT_FLAGS
    "$TARGET_CC" -c "$REPLAYER_DIR/hvl_tables.c" \
        -o "$BUILD_DIR/hvl_tables.o" \
        -fPIC -fcommon -fsigned-char $DEP_OPT_FLAGS

    "$TARGET_CC" -shared -o "$INSTALL_DIR/lib/libhivelytracker.so" \
        -Wl,-soname -Wl,libhivelytracker.so \
        "$BUILD_DIR/hvl_replay.o" \
        "$BUILD_DIR/hvl_tables.o"

    cp "$REPLAYER_DIR/hvl_replay.h" "$INSTALL_DIR/include/hivelytracker/"
    cp "$REPLAYER_DIR/hvl_tables.h" "$INSTALL_DIR/include/hivelytracker/"
}

# -----------------------------------------------------------------------------
# Function: Build klystrack replay engine (libklystrack shared)
# -----------------------------------------------------------------------------
build_klystrack() {
    local ABI=$1
    echo "Building klystrack for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/klystrack"
    local KLYSTRON_PATH="$PROJECT_PATH/klystron"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local SDL_SHIM_DIR="$BUILD_DIR/sdl_compat"
    local TARGET_CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"
    local KLYSTRACK_COMMON_FLAGS="-fPIC $DEP_OPT_FLAGS"

    if [ "$ANDROID_API" -le 21 ]; then
        KLYSTRACK_COMMON_FLAGS="$KLYSTRACK_COMMON_FLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1 -Dstdin=__sF+0"
    fi

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "klystrack source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    # Do not auto-clone missing deps; fail fast so they can be provisioned explicitly.
    if [ ! -f "$KLYSTRON_PATH/src/lib/ksnd.c" ] || [ ! -d "$KLYSTRON_PATH/src/snd" ]; then
        echo "Error: missing required klystrack dependency 'klystron' at $KLYSTRON_PATH."
        echo "Please populate external/klystrack/klystron first, then rerun build_deps."
        return 1
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libklystrack.so" ] && \
       [ -f "$INSTALL_DIR/include/klystrack/ksnd.h" ]; then
        echo "klystrack already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$SDL_SHIM_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/klystrack"

    # Build against a local SDL compatibility surface so CI does not depend on host SDL headers.
    cat > "$SDL_SHIM_DIR/SDL.h" <<'EOF'
#ifndef SILICONPLAYER_KLYSTRACK_SDL_H
#define SILICONPLAYER_KLYSTRACK_SDL_H

#include <stddef.h>
#include <stdint.h>

typedef uint8_t Uint8;
typedef int8_t Sint8;
typedef uint16_t Uint16;
typedef int16_t Sint16;
typedef uint32_t Uint32;
typedef int32_t Sint32;
typedef uint64_t Uint64;
typedef int64_t Sint64;

typedef struct SDL_mutex SDL_mutex;
typedef struct SDL_RWops SDL_RWops;
typedef struct SDL_Surface SDL_Surface;
typedef struct SDL_Texture SDL_Texture;
typedef struct SDL_Window SDL_Window;
typedef struct SDL_Renderer SDL_Renderer;
typedef struct SDL_Cursor SDL_Cursor;
typedef Uint32 SDL_TimerID;

typedef struct SDL_Keysym {
    Uint32 scancode;
    Uint32 sym;
    Uint16 mod;
    Uint32 unused;
} SDL_Keysym;

typedef struct SDL_KeyboardEvent {
    Uint32 type;
    Uint32 timestamp;
    Uint32 windowID;
    Uint8 state;
    Uint8 repeat;
    Uint8 padding2;
    Uint8 padding3;
    SDL_Keysym keysym;
} SDL_KeyboardEvent;

typedef struct SDL_Rect {
    int x;
    int y;
    int w;
    int h;
} SDL_Rect;

typedef struct SDL_Event SDL_Event;

typedef struct SDL_AudioSpec {
    int freq;
    Uint16 format;
    Uint8 channels;
    Uint8 silence;
    Uint16 samples;
    Uint16 padding;
    Uint32 size;
    void (*callback)(void *userdata, Uint8 *stream, int len);
    void *userdata;
} SDL_AudioSpec;

#define AUDIO_S16SYS 0x8010

Uint32 SDL_GetTicks(void);
void SDL_Delay(Uint32 ms);
SDL_mutex* SDL_CreateMutex(void);
void SDL_DestroyMutex(SDL_mutex* mutex);
int SDL_LockMutex(SDL_mutex* mutex);
int SDL_UnlockMutex(SDL_mutex* mutex);
size_t SDL_RWread(SDL_RWops* context, void* ptr, size_t size, size_t maxnum);
Sint64 SDL_RWseek(SDL_RWops* context, Sint64 offset, int whence);
Sint64 SDL_RWtell(SDL_RWops* context);
int SDL_RWclose(SDL_RWops* context);
SDL_RWops* SDL_RWFromMem(void* mem, int size);
SDL_RWops* SDL_RWFromFP(void* fp, int autoclose);
SDL_RWops* SDL_RWFromFile(const char* file, const char* mode);
SDL_RWops* SDL_AllocRW(void);
const char* SDL_GetError(void);
int SDL_OpenAudio(void* desired, void* obtained);
void SDL_PauseAudio(int pauseOn);
void SDL_CloseAudio(void);

#endif
EOF

    cat > "$SDL_SHIM_DIR/SDL_rwops.h" <<'EOF'
#ifndef SILICONPLAYER_KLYSTRACK_SDL_RWOPS_H
#define SILICONPLAYER_KLYSTRACK_SDL_RWOPS_H

#include "SDL.h"

typedef struct SDL_RWops SDL_RWops;

#endif
EOF

    cat > "$SDL_SHIM_DIR/SDL_endian.h" <<'EOF'
#ifndef SILICONPLAYER_KLYSTRACK_SDL_ENDIAN_H
#define SILICONPLAYER_KLYSTRACK_SDL_ENDIAN_H

#include "SDL.h"

static inline Uint16 SDL_Swap16(Uint16 value) {
    return (Uint16)((value << 8) | (value >> 8));
}

static inline Uint32 SDL_Swap32(Uint32 value) {
    return ((value & 0x000000FFu) << 24) |
           ((value & 0x0000FF00u) << 8) |
           ((value & 0x00FF0000u) >> 8) |
           ((value & 0xFF000000u) >> 24);
}

#if defined(__BYTE_ORDER__) && (__BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__)
#define SDL_SwapLE16(X) ((Uint16)(X))
#define SDL_SwapLE32(X) ((Uint32)(X))
#else
#define SDL_SwapLE16(X) SDL_Swap16((Uint16)(X))
#define SDL_SwapLE32(X) SDL_Swap32((Uint32)(X))
#endif

#endif
EOF

    # Build SDL shim implementation with stub functions for klystrack.
    cat > "$SDL_SHIM_DIR/SDL_shim.c" <<'EOF'
#include "SDL.h"
#include <stdlib.h>
#include <pthread.h>

struct SDL_mutex {
    pthread_mutex_t mutex;
};

SDL_mutex *SDL_CreateMutex(void) {
    SDL_mutex *m = (SDL_mutex *)malloc(sizeof(SDL_mutex));
    if (m) {
        pthread_mutex_init(&m->mutex, NULL);
    }
    return m;
}

void SDL_DestroyMutex(SDL_mutex *m) {
    if (m) {
        pthread_mutex_destroy(&m->mutex);
        free(m);
    }
}

int SDL_LockMutex(SDL_mutex *m) {
    if (!m) return -1;
    return pthread_mutex_lock(&m->mutex);
}

int SDL_UnlockMutex(SDL_mutex *m) {
    if (!m) return -1;
    return pthread_mutex_unlock(&m->mutex);
}

int SDL_OpenAudio(void *desired, void *obtained) {
    return -1;
}

void SDL_CloseAudio(void) {
}

void SDL_PauseAudio(int pause_on) {
}
EOF
    "$TARGET_CC" -c "$SDL_SHIM_DIR/SDL_shim.c" -o "$BUILD_DIR/SDL_shim.o" \
        -I"$SDL_SHIM_DIR" -fPIC $DEP_OPT_FLAGS

    local common_flags
    # klystrack's replay sources need standalone mode to avoid editor globals, plus libm symbols and M_PI.
    common_flags="$KLYSTRACK_COMMON_FLAGS -include math.h -DM_PI=3.14159265358979323846 -DSTANDALONE_COMPILE -DNOSDL_MIXER -DSTEREOOUTPUT -DUSESDLMUTEXES -I$SDL_SHIM_DIR -I$KLYSTRON_PATH/src"

    local src
    for src in "$KLYSTRON_PATH"/src/snd/*.c "$KLYSTRON_PATH"/src/lib/ksnd.c; do
        local obj
        obj="$BUILD_DIR/$(basename "$src" .c).o"
        "$TARGET_CC" -c "$src" -o "$obj" $common_flags
    done

    "$TARGET_CC" -shared -o "$INSTALL_DIR/lib/libklystrack.so" \
        -Wl,-soname -Wl,libklystrack.so \
        "$BUILD_DIR"/*.o

    cp "$KLYSTRON_PATH/src/lib/ksnd.h" "$INSTALL_DIR/include/klystrack/"
}

# -----------------------------------------------------------------------------
# Function: Build Furnace headless engine (libfurnace shared)
# -----------------------------------------------------------------------------
build_furnace() {
    local ABI=$1
    echo "Building furnace (headless) for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/furnace"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local CMAKE_FILE="$PROJECT_PATH/CMakeLists.txt"
    local MOBILE_FLAG_OLD="if (ANDROID AND NOT TERMUX)"
    local MOBILE_FLAG_NEW="if (ANDROID AND NOT TERMUX AND BUILD_GUI)"
    local BUILT_LIB=""
    local FURNACE_C_FLAGS="$DEP_OPT_FLAGS"
    local FURNACE_CXX_FLAGS="$DEP_OPT_FLAGS"
    local FURNACE_LINKER_FLAGS="-lc"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "furnace source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$CMAKE_FILE" ]; then
        echo "Error: furnace source at $PROJECT_PATH does not contain CMakeLists.txt."
        echo "Ensure submodules are initialized:"
        echo "  git -C \"$ABSOLUTE_PATH\" submodule update --init --recursive"
        return 1
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libfurnace.so" ]; then
        echo "furnace already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/furnace"

    # API 21 bionic does not provide fortify checked stdio/write symbols used
    # by newer headers. Force non-fortify calls and map stdio streams to __sF.
    if [ "$ANDROID_API" -le 21 ]; then
        # Use shell-safe macro expressions (no parentheses) to avoid /bin/sh
        # parse errors in generated compile command lines.
        FURNACE_C_FLAGS="$FURNACE_C_FLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1"
        FURNACE_CXX_FLAGS="$FURNACE_CXX_FLAGS -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0 -Dstderr=__sF+2 -Dstdout=__sF+1"
    fi

    # Furnace defines IS_MOBILE on Android and then expects SDL2. For headless
    # builds we patch this define guard in source once (idempotent).
    if grep -Fq "$MOBILE_FLAG_NEW" "$CMAKE_FILE"; then
        echo "furnace mobile define already headless-safe."
    elif grep -Fq "$MOBILE_FLAG_OLD" "$CMAKE_FILE"; then
        sed -i "s/if (ANDROID AND NOT TERMUX)/if (ANDROID AND NOT TERMUX AND BUILD_GUI)/" "$CMAKE_FILE"
        echo "Patched furnace CMakeLists for headless Android build."
    else
        echo "Warning: furnace mobile define pattern not found; continuing without patch."
    fi

    # puNES osc taps fire only on sequencer events, so per-channel scopes
    # zoom into a sparse staircase. Write channel outputs every tick instead
    # (values only change on events anyway). Idempotent via marker.
    local APU_FILE="$PROJECT_PATH/src/engine/platform/sound/nes/apu.cpp"
    if grep -Fq "dense osc taps" "$APU_FILE"; then
        echo "furnace puNES dense osc taps already applied."
    elif grep -Fq "rem-=advance;" "$APU_FILE"; then
        awk '
            /^[[:space:]]*rem-=advance;[[:space:]]*$/ && !done {
                print ""
                print "    // dense osc taps: record channel outputs every tick, not just on"
                print "    // sequencer events, so per-channel scopes survive zooming"
                print "    a->oscBuf[0]->putSample(postTS,a->muted[0]?0:(a->S1.output<<11));"
                print "    a->oscBuf[1]->putSample(postTS,a->muted[1]?0:(a->S2.output<<11));"
                print "    a->oscBuf[2]->putSample(postTS,a->muted[2]?0:(a->TR.output<<11));"
                print "    a->oscBuf[3]->putSample(postTS,a->muted[3]?0:(a->NS.output<<11));"
                print "    a->oscBuf[4]->putSample(postTS,a->muted[4]?0:(a->DMC.output<<8));"
                done=1
            }
            { print }
        ' "$APU_FILE" > "$APU_FILE.tmp" && mv "$APU_FILE.tmp" "$APU_FILE"
        echo "Patched furnace puNES osc taps for per-channel scope."
    else
        echo "Warning: puNES apu.cpp pattern not found; continuing without patch."
    fi

    if ! cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$FURNACE_C_FLAGS" \
        -DCMAKE_CXX_FLAGS="$FURNACE_CXX_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$FURNACE_C_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$FURNACE_CXX_FLAGS -DNDEBUG" \
        -DCMAKE_SHARED_LINKER_FLAGS="$FURNACE_LINKER_FLAGS" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_GUI=OFF \
        -DUSE_SDL2=OFF \
        -DUSE_SNDFILE=ON \
        -DWITH_LOCALE=OFF \
        -DUSE_MOMO=OFF \
        -DUSE_RTMIDI=OFF \
        -DUSE_BACKWARD=OFF \
        -DWITH_OGG=OFF \
        -DWITH_MPEG=OFF \
        -DWITH_JACK=OFF \
        -DWITH_PORTAUDIO=OFF \
        -DWITH_RENDER_SDL=OFF \
        -DWITH_RENDER_OPENGL=OFF \
        -DWITH_RENDER_OPENGL1=OFF \
        -DWITH_RENDER_DX11=OFF \
        -DWITH_RENDER_DX9=OFF \
        -DWITH_RENDER_METAL=OFF \
        -DUSE_GLES=OFF \
        -DUSE_FREETYPE=OFF \
        -DWITH_DEMOS=OFF \
        -DWITH_INSTRUMENTS=OFF \
        -DWITH_WAVETABLES=OFF \
        -DNO_INTRO=ON \
        -DWARNINGS_ARE_ERRORS=OFF; then
        return 1
    fi

    if ! cmake --build "$BUILD_DIR" --target furnace -j"$NPROC"; then
        return 1
    fi

    BUILT_LIB="$BUILD_DIR/libfurnace.so"
    if [ ! -f "$BUILT_LIB" ]; then
        BUILT_LIB="$(find "$BUILD_DIR" -type f -name 'libfurnace.so' | head -n 1)"
    fi
    if [ -z "$BUILT_LIB" ] || [ ! -f "$BUILT_LIB" ]; then
        echo "Error: furnace shared library not found after build."
        return 1
    fi

    cp "$BUILT_LIB" "$INSTALL_DIR/lib/libfurnace.so"

    mkdir -p "$INSTALL_DIR/include/furnace/engine" "$INSTALL_DIR/include/furnace/audio"
    cp "$PROJECT_PATH/src/"*.h "$INSTALL_DIR/include/furnace/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/engine/"*.h "$INSTALL_DIR/include/furnace/engine/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/audio/"*.h "$INSTALL_DIR/include/furnace/audio/" 2>/dev/null || true
}

# -----------------------------------------------------------------------------
# Function: Build projectM
# -----------------------------------------------------------------------------
build_projectm() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/projectm"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "projectm source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ -f "$INSTALL_DIR/lib/libprojectM-4.so" ] && [ -f "$INSTALL_DIR/lib/.libprojectm_build_stamp" ]; then
        echo "projectm already built for $ABI -> skipping"
        return 0
    fi

    echo "Building projectm for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DBUILD_SHARED_LIBS=ON \
        -DENABLE_GLES=ON \
        -DENABLE_SYSTEM_GLM=OFF \
        -DENABLE_SYSTEM_PROJECTM_EVAL=OFF \
        -DENABLE_PLAYLIST=OFF \
        -DENABLE_DEBUG_POSTFIX=OFF \
        -DENABLE_BOOST_FILESYSTEM=OFF \
        -DBUILD_TESTING=OFF \
        -DBUILD_DOCS=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libprojectM-4.so" ]; then
        local BUILT_LIB
        BUILT_LIB="$(find "$BUILD_DIR" -type f -name "libprojectM-4.so" | head -n 1)"
        if [ -z "$BUILT_LIB" ] || [ ! -f "$BUILT_LIB" ]; then
            echo "Error: projectm shared library not found after build."
            return 1
        fi
        cp "$BUILT_LIB" "$INSTALL_DIR/lib/libprojectM-4.so"
    fi

    touch "$INSTALL_DIR/lib/.libprojectm_build_stamp"
}

# -----------------------------------------------------------------------------
# Function: Build dnfamitracker
# -----------------------------------------------------------------------------
build_dnfamitracker() {
    local ABI=$1
    echo "Building dnfamitracker for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/dnfamitracker"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "dnfamitracker source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libdnfamitracker.a" ] && \
       [ -f "$INSTALL_DIR/include/dnfamitracker/FTMPlayer.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" dnfamitracker "$PROJECT_PATH"; then
        echo "dnfamitracker already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/dnfamitracker"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS -Wno-format-security" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -Wno-format-security -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_LIB=ON \
        -DBUILD_CLI=OFF \
        -DBUILD_GUI=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" --target dnfamitracker -j"$NPROC"

    local BUILT_LIB="$BUILD_DIR/libdnfamitracker.a"
    local SAMPLERATE_LIB="$BUILD_DIR/Source/libsamplerate/src/libsamplerate.a"
    if [ ! -f "$BUILT_LIB" ]; then
        echo "Error: libdnfamitracker.a not found after build."
        return 1
    fi

    cp "$BUILT_LIB" "$INSTALL_DIR/lib/libdnfamitracker.a"
    if [ -f "$SAMPLERATE_LIB" ]; then
        cp "$SAMPLERATE_LIB" "$INSTALL_DIR/lib/libsamplerate.a"
        local MERGE_DIR="$BUILD_DIR/mri_merge"
        rm -rf "$MERGE_DIR" && mkdir -p "$MERGE_DIR"
        (
            cd "$MERGE_DIR"
            "$AR" x "$BUILT_LIB"
            "$AR" x "$SAMPLERATE_LIB"
            "$AR" rcs "$INSTALL_DIR/lib/libdnfamitracker.a" *.o
            "$RANLIB" "$INSTALL_DIR/lib/libdnfamitracker.a"
        )
    fi

    mkdir -p "$INSTALL_DIR/include/dnfamitracker"
    cp -r "$PROJECT_PATH/Source/"* "$INSTALL_DIR/include/dnfamitracker/"
    find "$INSTALL_DIR/include/dnfamitracker" \( -name "*.cpp" -o -name "*.c" \) -delete 2>/dev/null || true
    cp "$PROJECT_PATH/Source/libsamplerate/include/samplerate.h" "$INSTALL_DIR/include/dnfamitracker/" 2>/dev/null || true
    dep_write_source_stamp "$INSTALL_DIR" dnfamitracker "$PROJECT_PATH"
}

# -----------------------------------------------------------------------------
# Function: Build libupse
# -----------------------------------------------------------------------------
build_libupse() {
    local ABI=$1
    echo "Building libupse for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/libupse"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libupse source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libupse.so" ] && \
       [ -f "$INSTALL_DIR/include/upse/upse.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" libupse "$PROJECT_PATH"; then
        echo "libupse already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libupse.so" ]; then
        echo "Error: libupse shared library not found after build."
        return 1
    fi
    dep_write_source_stamp "$INSTALL_DIR" libupse "$PROJECT_PATH"
}

# -----------------------------------------------------------------------------
# Function: Build viogsf
# -----------------------------------------------------------------------------
build_viogsf() {
    local ABI=$1
    echo "Building viogsf for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/viogsf"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "viogsf source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libviogsf.so" ] && \
       [ -f "$INSTALL_DIR/include/viogsf/gsf_loader.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" viogsf "$PROJECT_PATH"; then
        echo "viogsf already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libviogsf.so" ]; then
        echo "Error: viogsf shared library not found after build."
        return 1
    fi
    dep_write_source_stamp "$INSTALL_DIR" viogsf "$PROJECT_PATH"
}

# -----------------------------------------------------------------------------
# Function: Build nezplugpp
# -----------------------------------------------------------------------------
build_nezplugpp() {
    local ABI=$1
    echo "Building nezplugpp for $ABI..."

    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PROJECT_PATH="$ABSOLUTE_PATH/nezplugpp"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "nezplugpp source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libnezplugpp.so" ] && \
       [ -f "$INSTALL_DIR/include/nezplugpp/nezplug.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" nezplugpp "$PROJECT_PATH"; then
        echo "nezplugpp already built for $ABI -> skipping"
        return 0
    fi

    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="$DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libnezplugpp.so" ]; then
        echo "Error: nezplugpp shared library not found after build."
        return 1
    fi
    dep_write_source_stamp "$INSTALL_DIR" nezplugpp "$PROJECT_PATH"
}

# -----------------------------------------------------------------------------
# Function: Build libmysofa (SOFA HRTF reader, shared)
# -----------------------------------------------------------------------------
build_libmysofa() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/libmysofa"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libmysofa source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libmysofa.so" ] && \
       [ -f "$INSTALL_DIR/include/mysofa.h" ]; then
        echo "libmysofa already built for $ABI -> skipping"
        return 0
    fi

    echo "Building libmysofa for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="-fPIC $DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_TESTS=OFF \
        -DBUILD_SHARED_LIBS=ON \
        -DBUILD_STATIC_LIBS=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libmysofa.so" ]; then
        echo "Error: libmysofa shared library not found after build."
        return 1
    fi
}

# -----------------------------------------------------------------------------
# Function: Build libspatialaudio (Ambisonics / binaural renderer, shared)
# -----------------------------------------------------------------------------
build_libspatialaudio() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/libspatialaudio"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local MYSOFA_LIB="$INSTALL_DIR/lib/libmysofa.so"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "libspatialaudio source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -f "$MYSOFA_LIB" ]; then
        echo "Error: libmysofa missing at $MYSOFA_LIB (build libmysofa first)."
        return 1
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libspatialaudio.so" ] && \
       [ -f "$INSTALL_DIR/include/spatialaudio/SpeakersBinauralizer.h" ]; then
        echo "libspatialaudio already built for $ABI -> skipping"
        return 0
    fi

    echo "Building libspatialaudio for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_C_FLAGS="-fPIC $DEP_OPT_FLAGS" \
        -DCMAKE_CXX_FLAGS="-fPIC $DEP_OPT_FLAGS" \
        -DCMAKE_C_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_CXX_FLAGS_RELEASE="$DEP_OPT_FLAGS -DNDEBUG" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=ON \
        -DBUILD_TESTING=OFF \
        -DHAVE_MIT_HRTF=ON \
        -DCMAKE_DISABLE_FIND_PACKAGE_PkgConfig=ON \
        -DMYSOFA_LIBRARIES="$MYSOFA_LIB" \
        -DMYSOFA_INCLUDE_DIRS="$INSTALL_DIR/include" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"

    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$INSTALL_DIR/lib/libspatialaudio.so" ]; then
        echo "Error: libspatialaudio shared library not found after build."
        return 1
    fi
}

# -----------------------------------------------------------------------------
# Function: Build pffft (Steam Audio FFT backend, static)
# -----------------------------------------------------------------------------
build_pffft() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/pffft"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PFFFT_DIR="$INSTALL_DIR/pffft"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "pffft source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$PFFFT_DIR/lib/libpffft.a" ] && \
       [ -f "$PFFFT_DIR/include/pffft.h" ]; then
        echo "pffft already built for $ABI -> skipping"
        return 0
    fi

    echo "Building pffft for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$PFFFT_DIR"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DINSTALL_PFFFT=ON \
        -DCMAKE_INSTALL_PREFIX="$PFFFT_DIR"

    cmake --build "$BUILD_DIR" --target PFFFT -j"$NPROC"
    cmake --install "$BUILD_DIR"

    if [ ! -f "$PFFFT_DIR/lib/libpffft.a" ]; then
        echo "Error: libpffft.a not found after build."
        return 1
    fi
}

# -----------------------------------------------------------------------------
# Function: Build Steam Audio (libphonon, shared)
# -----------------------------------------------------------------------------
build_steamaudio() {
    local ABI=$1
    local PROJECT_PATH="$ABSOLUTE_PATH/steam-audio"
    local INSTALL_DIR="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt/$ABI"
    local PFFFT_DIR="$INSTALL_DIR/pffft"
    local BUILD_DIR="$PROJECT_PATH/build_android_${ABI}"
    local FLATC="$ABSOLUTE_PATH/flatbuffers/build_host/flatc"
    local MYSOFA_LIB="$INSTALL_DIR/lib/libmysofa.so"
    local ZLIB_LIB="$SYSROOT/usr/lib/$SYSROOT_TRIPLE/$ANDROID_API/libz.so"

    if [ ! -d "$PROJECT_PATH" ]; then
        echo "steam-audio source not found at $PROJECT_PATH (skipping)."
        return 0
    fi

    if [ ! -x "$FLATC" ]; then
        echo "Error: flatc host tool missing (build flatbuffers first)."
        return 1
    fi

    if [ ! -f "$PFFFT_DIR/lib/libpffft.a" ]; then
        echo "Error: pffft missing at $PFFFT_DIR (build pffft first)."
        return 1
    fi

    if [ ! -f "$MYSOFA_LIB" ]; then
        echo "Error: libmysofa missing at $MYSOFA_LIB (build libmysofa first)."
        return 1
    fi

    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libphonon.so" ] && \
       [ -f "$INSTALL_DIR/include/phonon/phonon.h" ]; then
        echo "steam-audio already built for $ABI -> skipping"
        return 0
    fi

    echo "Building steam-audio for $ABI..."
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/phonon"

    cmake -Wno-dev -Wno-deprecated \
        -S "$PROJECT_PATH/core" \
        -B "$BUILD_DIR" \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM="android-$ANDROID_API" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_CXX_FLAGS="-fdelayed-template-parsing" \
        -DBUILD_SHARED_LIBS=ON \
        -DSTEAMAUDIO_BUILD_TESTS=OFF \
        -DSTEAMAUDIO_BUILD_SAMPLES=OFF \
        -DSTEAMAUDIO_BUILD_BENCHMARKS=OFF \
        -DSTEAMAUDIO_BUILD_DOCS=OFF \
        -DSTEAMAUDIO_ENABLE_EMBREE=OFF \
        -DSTEAMAUDIO_ENABLE_RADEONRAYS=OFF \
        -DSTEAMAUDIO_ENABLE_TRUEAUDIONEXT=OFF \
        -DSTEAMAUDIO_ENABLE_IPP=OFF \
        -DSTEAMAUDIO_ENABLE_MKL=OFF \
        -DPFFFT_INCLUDE_DIR="$PFFFT_DIR/include" \
        -DPFFFT_LIBRARY="$PFFFT_DIR/lib/libpffft.a" \
        -DMySOFA_INCLUDE_DIR="$INSTALL_DIR/include" \
        -DMySOFA_LIBRARY="$MYSOFA_LIB" \
        -DFlatBuffers_INCLUDE_DIR="$ABSOLUTE_PATH/flatbuffers/include" \
        -DFlatBuffers_EXECUTABLE="$FLATC" \
        -DZLIB_INCLUDE_DIR="$SYSROOT/usr/include" \
        -DZLIB_LIBRARY="$ZLIB_LIB" \
        -DCMAKE_INSTALL_PREFIX="$BUILD_DIR/install"

    cmake --build "$BUILD_DIR" --target phonon -j"$NPROC"
    cmake --install "$BUILD_DIR"

    local installed_lib
    installed_lib="$(find "$BUILD_DIR/install" -type f -name 'libphonon.so' | head -n 1)"
    if [ -z "$installed_lib" ]; then
        echo "Error: libphonon.so not found after build."
        return 1
    fi
    cp "$installed_lib" "$INSTALL_DIR/lib/libphonon.so"
    cp "$BUILD_DIR/install/include/phonon.h" "$INSTALL_DIR/include/phonon/"
    cp "$BUILD_DIR/install/include/phonon_interfaces.h" "$INSTALL_DIR/include/phonon/"
    cp "$BUILD_DIR/install/include/phonon_version.h" "$INSTALL_DIR/include/phonon/"
}

# -----------------------------------------------------------------------------
# Argument Parsing
# -----------------------------------------------------------------------------
usage() {
    echo "Usage: $0 <abi|all> <lib|all[,lib2,...]> [clean]"
    echo "  ABI: all, all_legacy, arm64-v8a, armeabi-v7a, x86_64, x86"
    echo "  Prefixed forms: android, android_all, android_arm64-v8a, android_armeabi-v7a, android_x86_64, android_x86, android_legacy"
    echo "  LIB: $(all_libs_csv)"
    echo "  clean (optional): force rebuild (bypass already-built skip checks)"
    echo "  Aliases: $LIB_ALIASES_HINT"
}

case "${1:-}" in
    -h|--help)
        usage
        exit 0
        ;;
esac
case "${2:-}" in
    -h|--help)
        usage
        exit 0
        ;;
esac

if [ "$#" -eq 1 ]; then
    echo "Error: missing second argument."
    usage
    exit 1
fi

if [ "$#" -gt 3 ]; then
    echo "Error: too many arguments."
    usage
    exit 1
fi

normalize_abi_name() {
    local abi="$1"
    case "$abi" in
        android|android_all|android-all|all)
            echo "all"
            ;;
        android_legacy|android-legacy|all_legacy)
            echo "all_legacy"
            ;;
        android_arm64|android-arm64|android_arm64-v8a|android-arm64-v8a|arm64|arm64-v8a)
            echo "arm64-v8a"
            ;;
        android_armv7|android-armv7|android_armeabi-v7a|android-armeabi-v7a|armv7|armeabi-v7a)
            echo "armeabi-v7a"
            ;;
        android_x86_64|android-x86_64|x86_64)
            echo "x86_64"
            ;;
        android_x86|android-x86|x86)
            echo "x86"
            ;;
        *)
            echo "$abi"
            ;;
    esac
}

TARGET_ABI="$(normalize_abi_name "${1:-all}")"
TARGET_LIB=${2:-all}
FORCE_CLEAN=0

if [ "$#" -eq 3 ]; then
    case "$3" in
        clean|--clean)
            FORCE_CLEAN=1
            ;;
        *)
            echo "Error: invalid third argument '$3'. Expected 'clean'."
            usage
            exit 1
            ;;
    esac
fi

target_has_lib() {
    local wanted
    wanted="$(normalize_lib_name "$1")"

    if [ "$TARGET_LIB" = "all" ]; then
        return 0
    fi

    IFS=',' read -r -a requested_libs <<< "$TARGET_LIB"
    for raw in "${requested_libs[@]}"; do
        local item
        item="$(echo "$raw" | xargs)"
        item="$(normalize_lib_name "$item")"
        if [ "$item" = "$wanted" ]; then
            return 0
        fi
    done
    return 1
}

is_valid_abi() {
    local abi="$1"
    case "$abi" in
        all|all_legacy|arm64-v8a|armeabi-v7a|x86_64|x86)
            return 0
            ;;
        *)
            return 1
            ;;
    esac
}

if ! is_valid_abi "$TARGET_ABI"; then
    echo "Error: invalid ABI '$TARGET_ABI'."
    usage
    exit 1
fi

if [ "$TARGET_LIB" != "all" ]; then
    IFS=',' read -r -a requested_libs <<< "$TARGET_LIB"
    for raw in "${requested_libs[@]}"; do
        item="$(echo "$raw" | xargs)"
        item="$(normalize_lib_name "$item")"
        if ! is_valid_lib "$item"; then
            echo "Error: invalid lib '$raw'."
            usage
            exit 1
        fi
    done
fi

# -----------------------------------------------------------------------------
# Clean: Remove build artifacts for the targeted ABI(s) and lib(s)
# -----------------------------------------------------------------------------
clean_target_artifacts() {
    local PREBUILT_BASE="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt"
    local abi_list=()
    local lib_list=()

    # Resolve ABI list
    case "$TARGET_ABI" in
        all)           abi_list=("${DEFAULT_ABIS[@]}") ;;
        all_legacy)    abi_list=("${DEFAULT_ABIS[@]}" "x86") ;;
        arm64-v8a|armeabi-v7a|x86_64|x86) abi_list=("$TARGET_ABI") ;;
    esac

    # Resolve lib list
    if [ "$TARGET_LIB" = "all" ]; then
        lib_list=("${ALL_DEPENDENCY_LIBS[@]}")
    else
        IFS=',' read -r -a requested <<< "$TARGET_LIB"
        for raw in "${requested[@]}"; do
            item="$(echo "$raw" | xargs)"
            lib_list+=("$(normalize_lib_name "$item")")
        done
    fi

    echo "Clean mode: removing build artifacts for: ${lib_list[*]}"

    for lib in "${lib_list[@]}"; do
        local PROJ=""
        local CMAKE=0

        case "$lib" in
            libsoxr)         PROJ="$ABSOLUTE_PATH/libsoxr"; CMAKE=1 ;;
            mbedtls)         PROJ="$MBEDTLS_DIR"; CMAKE=1 ;;
            ffmpeg)          PROJ="$ABSOLUTE_PATH/ffmpeg" ;;
            libopenmpt)      PROJ="$ABSOLUTE_PATH/libopenmpt" ;;
            libxmp)          PROJ="$ABSOLUTE_PATH/libxmp"; CMAKE=1 ;;
            libayfly)        PROJ="$ABSOLUTE_PATH/ayfly"; CMAKE=1 ;;
            ufmod)           PROJ="$ABSOLUTE_PATH/ufmod_c" ;;
            libvgm)          PROJ="$ABSOLUTE_PATH/libvgm"; CMAKE=1 ;;
            libgme)          PROJ="$ABSOLUTE_PATH/libgme"; CMAKE=1 ;;
            libresid)        PROJ="$ABSOLUTE_PATH/resid"; CMAKE=1 ;;
            libresidfp)      PROJ="$ABSOLUTE_PATH/libresidfp"; CMAKE=1 ;;
            libsidplayfp)    PROJ="$ABSOLUTE_PATH/libsidplayfp"; CMAKE=1 ;;
            crsid)           PROJ="$ABSOLUTE_PATH/cRSID"; CMAKE=1 ;;
            lazyusf2)        PROJ="$ABSOLUTE_PATH/lazyusf2" ;;
            psflib)          PROJ="$ABSOLUTE_PATH/psflib" ;;
            vio2sf)          PROJ="$ABSOLUTE_PATH/2sf/vio2sf/src/vio2sf" ;;
            fluidsynth)      PROJ="$ABSOLUTE_PATH/fluidsynth"; CMAKE=1 ;;
            libsndfile|sndfile) PROJ="$ABSOLUTE_PATH/furnace/extern/libsndfile-modified"; CMAKE=1 ;;
            sc68)            PROJ="$ABSOLUTE_PATH/sc68" ;;
            libbinio)        PROJ="$ABSOLUTE_PATH/libbinio"; CMAKE=1 ;;
            adplug)          PROJ="$ABSOLUTE_PATH/adplug"; CMAKE=1 ;;
            libzakalwe)      PROJ="$ABSOLUTE_PATH/libzakalwe" ;;
            bencodetools)    PROJ="$ABSOLUTE_PATH/bencodetools" ;;
            vasm)            PROJ="$ABSOLUTE_PATH/vasm" ;;
            uade)            PROJ="$ABSOLUTE_PATH/uade"; CMAKE=1 ;;
            hivelytracker)   PROJ="$ABSOLUTE_PATH/hivelytracker"; CMAKE=1 ;;
            klystrack)       PROJ="$ABSOLUTE_PATH/klystrack"; CMAKE=1 ;;
            furnace)         PROJ="$ABSOLUTE_PATH/furnace"; CMAKE=1 ;;
            projectm)        PROJ="$ABSOLUTE_PATH/projectm"; CMAKE=1 ;;
            dnfamitracker)   PROJ="$ABSOLUTE_PATH/dnfamitracker"; CMAKE=1 ;;
            libupse)         PROJ="$ABSOLUTE_PATH/libupse"; CMAKE=1 ;;
            viogsf)          PROJ="$ABSOLUTE_PATH/viogsf"; CMAKE=1 ;;
            nezplugpp)       PROJ="$ABSOLUTE_PATH/nezplugpp"; CMAKE=1 ;;
            libmysofa)       PROJ="$ABSOLUTE_PATH/libmysofa"; CMAKE=1 ;;
            libspatialaudio) PROJ="$ABSOLUTE_PATH/libspatialaudio"; CMAKE=1 ;;
            pffft)           PROJ="$ABSOLUTE_PATH/pffft"; CMAKE=1 ;;
            flatbuffers)     PROJ="$ABSOLUTE_PATH/flatbuffers"; CMAKE=1 ;;
            steamaudio)      PROJ="$ABSOLUTE_PATH/steam-audio"; CMAKE=1 ;;
        esac

        # Clean CMake build_android_* directories
        if [ "$CMAKE" -eq 1 ] && [ -n "$PROJ" ] && [ -d "$PROJ" ]; then
            if [ "$TARGET_LIB" = "all" ]; then
                rm -rf "$PROJ/build_android_"*
            else
                for a in "${abi_list[@]}"; do
                    rm -rf "$PROJ/build_android_$a"
                done
            fi
        fi

        # Clean in-place build artifacts (Makefile / autotools / ndk-build)
        case "$lib" in
            ffmpeg)
                [ -d "$PROJ" ] && (cd "$PROJ" && make distclean >/dev/null 2>&1 || true) ;;
            lazyusf2|psflib|vio2sf|libzakalwe|bencodetools)
                [ -d "$PROJ" ] && (cd "$PROJ" && make clean >/dev/null 2>&1 || true) ;;
            sc68)
                if [ -d "$PROJ" ]; then
                    for sub in unice68 file68 libsc68; do
                        (cd "$PROJ/$sub" && make distclean >/dev/null 2>&1 || true)
                        rm -rf "$PROJ/$sub/autom4te.cache" 2>/dev/null || true
                    done
                    rm -f "$PROJ/as68/as68" 2>/dev/null || true
                fi ;;
            libopenmpt)
                for a in "${abi_list[@]}"; do
                    rm -rf "$PROJ/obj/$a" 2>/dev/null || true
                done
                [ "$TARGET_LIB" = "all" ] && rm -rf "$PROJ/obj/"* 2>/dev/null || true
                # Also restore Android.mk if it was modified by our build
                if [ -f "$PROJ/build/android_ndk/Android.mk" ]; then
                    cp "$PROJ/build/android_ndk/Android.mk" "$PROJ/Android.mk" 2>/dev/null || true
                fi ;;
            vasm)
                [ -d "$PROJ" ] && (cd "$PROJ" && make clean >/dev/null 2>&1 || true)
                rm -f "$PROJ/vasmm68k_mot" 2>/dev/null || true ;;
        esac

        # Clean installed output from prebuilt directory
        for a in "${abi_list[@]}"; do
            local inst="$PREBUILT_BASE/$a"
            [ ! -d "$inst" ] && continue

            case "$lib" in
                libsoxr)
                    rm -f "$inst/lib/libsoxr.so" 2>/dev/null || true
                    rm -rf "$inst/include/soxr"* 2>/dev/null || true ;;
                mbedtls)
                    rm -f "$inst/lib"/libmbed*.a "$inst/lib"/libp256m.a "$inst/lib"/libeverest.a 2>/dev/null || true
                    rm -rf "$inst/include/mbedtls" "$inst/include/psa" "$inst/include/everest" 2>/dev/null || true
                    rm -f "$inst/lib/.mbedtls_build_stamp" 2>/dev/null || true ;;
                ffmpeg)
                    rm -f "$inst/lib"/libav{codec,format,util,device,filter,swresample,swscale}.so 2>/dev/null || true
                    for inc in libavcodec libavformat libavutil libswresample; do
                        rm -rf "$inst/include/$inc" 2>/dev/null || true
                    done ;;
                libopenmpt)
                    rm -f "$inst/lib/$a/libopenmpt.so" "$inst/lib/libopenmpt.so" 2>/dev/null || true
                    rm -rf "$inst/include/libopenmpt" 2>/dev/null || true
                    rm -f "$inst/lib/.libopenmpt_build_stamp" 2>/dev/null || true ;;
                libvgm)    rm -f "$inst/lib/libvgm.so" 2>/dev/null || true; rm -rf "$inst/include/libvgm" 2>/dev/null || true ;;
                libgme)    rm -f "$inst/lib/libgme.so" 2>/dev/null || true; rm -rf "$inst/include/libgme" 2>/dev/null || true ;;
                libxmp)    rm -f "$inst/lib/libxmp.so" 2>/dev/null || true; rm -f "$inst/include/xmp.h" 2>/dev/null || true ;;
                ayfly)     rm -f "$inst/lib/libayfly.so" "$inst/lib/libayfly.a" 2>/dev/null || true; rm -rf "$inst/include/ayfly" 2>/dev/null || true ;;
                ufmod)     rm -f "$inst/lib/libufmod.a" 2>/dev/null || true; rm -f "$inst/include/ufmod.h" "$inst/include/ufmod_config.h" 2>/dev/null || true; rm -f "$inst/lib/.ufmod_build_stamp" 2>/dev/null || true ;;
                libresid)  rm -f "$inst/lib/libresid.so" 2>/dev/null || true; rm -rf "$inst/include/resid" 2>/dev/null || true ;;
                libresidfp) rm -f "$inst/lib/libresidfp.so" 2>/dev/null || true; rm -rf "$inst/include/libresidfp" 2>/dev/null || true ;;
                libsidplayfp) rm -f "$inst/lib/libsidplayfp.so" 2>/dev/null || true; rm -rf "$inst/include/libsidplayfp" 2>/dev/null || true ;;
                crsid)     rm -f "$inst/lib/libcRSID.so" 2>/dev/null || true; rm -rf "$inst/include/crsid" 2>/dev/null || true ;;
                lazyusf2)  rm -f "$inst/lib/liblazyusf2.a" "$inst/lib/liblazyusf.a" 2>/dev/null || true; rm -rf "$inst/include/lazyusf2" 2>/dev/null || true ;;
                psflib)    rm -f "$inst/lib/libpsflib.so" 2>/dev/null || true; rm -rf "$inst/include/psflib" 2>/dev/null || true ;;
                vio2sf)    rm -f "$inst/lib/libvio2sf.so" 2>/dev/null || true; rm -rf "$inst/include/vio2sf" 2>/dev/null || true ;;
                fluidsynth) rm -f "$inst/lib/libfluidsynth.so" 2>/dev/null || true; rm -rf "$inst/include/fluidsynth" 2>/dev/null || true ;;
                libsndfile|sndfile) rm -f "$inst/lib/libsndfile.so"* 2>/dev/null || true; rm -f "$inst/include/sndfile.h" 2>/dev/null || true ;;
                sc68)      rm -f "$inst/lib/libsc68.so" "$inst/lib/libfile68.so" "$inst/lib/libunice68.so" 2>/dev/null || true; rm -rf "$inst/include/sc68" "$inst/include/file68" "$inst/include/unice68" 2>/dev/null || true; rm -f "$inst/lib/.sc68_build_stamp" 2>/dev/null || true ;;
                libbinio)  rm -f "$inst/lib/libbinio.so" 2>/dev/null || true; rm -rf "$inst/include/libbinio" 2>/dev/null || true ;;
                adplug)    rm -f "$inst/lib/libadplug.so" 2>/dev/null || true; rm -rf "$inst/include/adplug" 2>/dev/null || true ;;
                libzakalwe) rm -f "$inst/lib/libzakalwe.so" 2>/dev/null || true; rm -rf "$inst/include/zakalwe" 2>/dev/null || true; rm -f "$inst/lib/.libzakalwe_build_stamp" 2>/dev/null || true ;;
                bencodetools) rm -f "$inst/lib/libbencodetools.so" 2>/dev/null || true; rm -rf "$inst/include/bencodetools" 2>/dev/null || true; rm -f "$inst/lib/.bencodetools_build_stamp" 2>/dev/null || true ;;
                uade)      rm -f "$inst/lib/libuade.so" 2>/dev/null || true; rm -rf "$inst/include/uade" 2>/dev/null || true ;;
                hivelytracker) rm -f "$inst/lib/libhivelytracker.so" 2>/dev/null || true; rm -rf "$inst/include/hivelytracker" 2>/dev/null || true ;;
                klystrack) rm -f "$inst/lib/libklystrack.so" 2>/dev/null || true; rm -rf "$inst/include/klystrack" 2>/dev/null || true ;;
                furnace)   rm -f "$inst/lib/libfurnace.so" 2>/dev/null || true; rm -rf "$inst/include/furnace" 2>/dev/null || true ;;
                projectm)  rm -f "$inst/lib/libprojectM-4.so" "$inst/lib/libprojectM-4.so."* "$inst/lib/.libprojectm_build_stamp" 2>/dev/null || true; rm -rf "$inst/include/projectM-4" 2>/dev/null || true ;;
                dnfamitracker) rm -f "$inst/lib/libdnfamitracker.a" "$inst/lib/libsamplerate.a" "$inst/lib/.dnfamitracker_gitrev" 2>/dev/null || true; rm -rf "$inst/include/dnfamitracker" 2>/dev/null || true ;;
                libupse) rm -f "$inst/lib/libupse.so" "$inst/lib/.libupse_gitrev" 2>/dev/null || true; rm -rf "$inst/include/upse" 2>/dev/null || true ;;
                viogsf) rm -f "$inst/lib/libviogsf.so" "$inst/lib/.viogsf_gitrev" 2>/dev/null || true; rm -rf "$inst/include/viogsf" 2>/dev/null || true ;;
                nezplugpp) rm -f "$inst/lib/libnezplugpp.so" "$inst/lib/.nezplugpp_gitrev" 2>/dev/null || true; rm -rf "$inst/include/nezplugpp" 2>/dev/null || true ;;
                libmysofa) rm -f "$inst/lib/libmysofa.so"* 2>/dev/null || true; rm -f "$inst/include/mysofa.h" "$inst/include/mysofa_export.h" 2>/dev/null || true ;;
                libspatialaudio) rm -f "$inst/lib/libspatialaudio.so"* 2>/dev/null || true; rm -rf "$inst/include/spatialaudio" 2>/dev/null || true ;;
                pffft) rm -rf "$inst/pffft" 2>/dev/null || true ;;
                flatbuffers) rm -rf "$ABSOLUTE_PATH/flatbuffers/build_host" 2>/dev/null || true ;;
                steamaudio) rm -f "$inst/lib/libphonon.so" 2>/dev/null || true; rm -rf "$inst/include/phonon" 2>/dev/null || true ;;
            esac
        done
    done

    # For "all" libs, nuke the entire prebuilt tree
    if [ "$TARGET_LIB" = "all" ]; then
        echo "Clean mode: removing entire prebuilt output directory..."
        rm -rf "$PREBUILT_BASE" 2>/dev/null || true
    fi

    echo "Clean complete."
}

if [ "$FORCE_CLEAN" -eq 1 ]; then
    clean_target_artifacts
fi

# Resolve effective ABI list for this invocation.
ABIS=("${DEFAULT_ABIS[@]}")
case "$TARGET_ABI" in
    x86)
        ABIS=("x86")
        ;;
    all_legacy)
        ABIS=("arm64-v8a" "armeabi-v7a" "x86_64" "x86")
        ;;
esac

# -----------------------------------------------------------------------------
# Pre-build setup (Apply patches once)
# -----------------------------------------------------------------------------
if target_has_lib "libsidplayfp"; then
    ensure_system_dependencies
fi

if target_has_lib "libsidplayfp"; then
    apply_libsidplayfp_patches
fi

if target_has_lib "vasm"; then
    build_vasm_host
fi

if target_has_lib "flatbuffers"; then
    build_flatbuffers_host
fi

if target_has_lib "steamaudio"; then
    apply_steamaudio_patches
fi

# -----------------------------------------------------------------------------
# Function: Ensure prebuilt shared libs reference libm (Android 5.x compat)
# -----------------------------------------------------------------------------
# Since API 23 libm is merged into libc, so libs built without an explicit
# libm dependency load fine on 6.0+ but fail dlopen relocation on 5.x.
# Runs only if patchelf is available.
ensure_libm_dt_needed() {
    command -v patchelf >/dev/null 2>&1 || return 0
    local PREBUILT_BASE="$ABSOLUTE_PATH/../app/src/main/cpp/prebuilt"
    local MATH_RE='^(sin|cos|tan|sinf|cosf|tanf|asin|acos|atan|atan2|atan2f|sqrt|sqrtf|pow|powf|log|logf|log10|exp|expf|fmod|fmodf|floor|floorf|ceil|ceilf|round|roundf|hypot|hypotf|ldexp|frexp|copysign|fmax|fmin|fmaxf|fminf|trunc|truncf|acosf|asinf|log2|log2f|exp2|exp2f|cbrt|remainderf)$'
    local abi so und hits
    for abi in arm64-v8a armeabi-v7a x86_64 x86; do
        [ -d "$PREBUILT_BASE/$abi/lib" ] || continue
        for so in "$PREBUILT_BASE/$abi/lib"/*.so; do
            grep -q 'NEEDED.*libm\.so' <(readelf -d "$so" 2>/dev/null) && continue
            und=$(readelf --dyn-syms --wide "$so" 2>/dev/null | awk '$7=="UND"{print $8}' | cut -d@ -f1 | sort -u)
            hits=$(echo "$und" | grep -cE "$MATH_RE" || true)
            if [ "$hits" -gt 0 ]; then
                echo "patchelf: adding DT_NEEDED libm.so to $(basename "$so") ($abi)"
                patchelf --add-needed libm.so "$so"
            fi
        done
    done
}

# -----------------------------------------------------------------------------
# Main Loop
# -----------------------------------------------------------------------------
processed_abis=0
for ABI in "${ABIS[@]}"; do
    if [ "$TARGET_ABI" != "all" ] && [ "$TARGET_ABI" != "all_legacy" ] && [ "$TARGET_ABI" != "$ABI" ]; then
        continue
    fi
    processed_abis=$((processed_abis + 1))

    echo "========================================"
    echo "Processing ABI: $ABI"
    echo "========================================"

    # Setup Architecture specific flags
    case $ABI in
        "arm64-v8a")
            ARCH="aarch64"
            CPU="armv8-a"
            TRIPLE="aarch64-linux-android"
            SYSROOT_TRIPLE="aarch64-linux-android"
            ;;
        "armeabi-v7a")
            ARCH="arm"
            CPU="armv7-a"
            TRIPLE="armv7a-linux-androideabi"
            SYSROOT_TRIPLE="arm-linux-androideabi"
            ;;
        "x86_64")
            ARCH="x86_64"
            CPU="x86-64"
            TRIPLE="x86_64-linux-android"
            SYSROOT_TRIPLE="x86_64-linux-android"
            ;;
        "x86")
            ARCH="x86"
            CPU="i686"
            TRIPLE="i686-linux-android"
            SYSROOT_TRIPLE="i686-linux-android"
            ;;
    esac

    CC_BIN="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"
    CXX_BIN="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++"

    export CC="$CC_BIN -fPIC"
    export CXX="$CXX_BIN -fPIC"
    export AR="$TOOLCHAIN/bin/llvm-ar"
    export LD="$TOOLCHAIN/bin/ld"
    export RANLIB="$TOOLCHAIN/bin/llvm-ranlib"
    export STRIP="$TOOLCHAIN/bin/llvm-strip"
    export NM="$TOOLCHAIN/bin/llvm-nm"

    echo "CC is set to: $CC"
    echo "Dependency flags: $DEP_OPT_FLAGS"

    if target_has_lib "libsoxr"; then
        build_libsoxr "$ABI"
    fi

    if target_has_lib "mbedtls"; then
        build_mbedtls "$ABI"
    fi

    if target_has_lib "ffmpeg"; then
        build_ffmpeg "$ABI"
    fi

    if target_has_lib "libopenmpt"; then
        build_libopenmpt "$ABI"
    fi

    if target_has_lib "libxmp"; then
        build_libxmp "$ABI"
    fi

    if target_has_lib "libayfly"; then
        build_ayfly "$ABI"
    fi

    if target_has_lib "ufmod"; then
        build_ufmod "$ABI"
    fi

    if target_has_lib "libvgm"; then
        build_libvgm "$ABI"
    fi

    if target_has_lib "libgme"; then
        build_libgme "$ABI"
    fi

    if target_has_lib "libresidfp"; then
        build_libresidfp "$ABI"
    fi

    if target_has_lib "libresid"; then
        build_libresid "$ABI"
    fi

    if target_has_lib "libsidplayfp"; then
        build_libsidplayfp "$ABI"
    fi

    if target_has_lib "crsid"; then
        build_crsid "$ABI"
    fi

    if target_has_lib "lazyusf2"; then
        build_lazyusf2 "$ABI"
    fi

    if target_has_lib "psflib"; then
        build_psflib "$ABI"
    fi

    if target_has_lib "vio2sf"; then
        build_vio2sf "$ABI"
    fi

    if target_has_lib "libsndfile"; then
        build_libsndfile "$ABI"
    fi

    if target_has_lib "fluidsynth"; then
        build_fluidsynth "$ABI"
    fi

    if target_has_lib "sc68"; then
        build_sc68 "$ABI"
    fi

    if target_has_lib "libbinio"; then
        build_libbinio "$ABI"
    fi

    if target_has_lib "adplug"; then
        build_adplug "$ABI"
    fi

    if target_has_lib "libzakalwe"; then
        build_libzakalwe "$ABI"
    fi

    if target_has_lib "bencodetools"; then
        build_bencodetools "$ABI"
    fi

    if target_has_lib "uade"; then
        build_uade "$ABI"
    fi

    if target_has_lib "hivelytracker"; then
        build_hivelytracker "$ABI"
    fi

    if target_has_lib "klystrack"; then
        build_klystrack "$ABI"
    fi

    if target_has_lib "furnace"; then
        build_furnace "$ABI"
    fi

    if target_has_lib "projectm"; then
        build_projectm "$ABI"
    fi

    if target_has_lib "dnfamitracker"; then
        build_dnfamitracker "$ABI"
    fi

    if target_has_lib "libupse"; then
        build_libupse "$ABI"
    fi

    if target_has_lib "viogsf"; then
        build_viogsf "$ABI"
    fi

    if target_has_lib "nezplugpp"; then
        build_nezplugpp "$ABI"
    fi

    if target_has_lib "libmysofa"; then
        build_libmysofa "$ABI"
    fi

    if target_has_lib "libspatialaudio"; then
        build_libspatialaudio "$ABI"
    fi

    if target_has_lib "pffft"; then
        build_pffft "$ABI"
    fi

    if target_has_lib "steamaudio"; then
        build_steamaudio "$ABI"
    fi
done

if [ "$processed_abis" -eq 0 ]; then
    echo "Error: no ABI was processed for TARGET_ABI='$TARGET_ABI'."
    exit 1
fi

ensure_libm_dt_needed

echo "Build complete!"
