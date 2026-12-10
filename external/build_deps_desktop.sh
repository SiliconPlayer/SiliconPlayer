#!/bin/bash
set -e

SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )"
ABSOLUTE_PATH="$SCRIPT_DIR"

source "$SCRIPT_DIR/build_deps_common.sh"

DESKTOP_DIR="$ABSOLUTE_PATH/../desktop"
PREBUILT_BASE="$DESKTOP_DIR/prebuilt"

usage() {
    echo "Usage: $0 <arch|all> <lib|all[,lib2,...]> [clean]"
    echo "  ARCH: main (x86_64, aarch64), legacy (armv7, x86), x86_64, aarch64, x86, armv7"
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

if [ "$#" -eq 0 ]; then
    usage
    exit 1
fi

RAW_ARCH="$1"
TARGET_LIB="${2:-all}"
FORCE_CLEAN=0

if [ "$#" -ge 3 ]; then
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

case "$RAW_ARCH" in
    main|desktop|all)
        TARGET_ARCHES=("x86_64" "aarch64")
        ;;
    legacy|desktop_legacy)
        TARGET_ARCHES=("armv7" "x86")
        ;;
    x86_64|desktop_x86_64)
        TARGET_ARCHES=("x86_64")
        ;;
    aarch64|arm64|armv8|desktop_aarch64|desktop_arm64|desktop_armv8)
        TARGET_ARCHES=("aarch64")
        ;;
    x86|i686|desktop_x86|desktop_i686)
        TARGET_ARCHES=("x86")
        ;;
    armv7|armhf|desktop_armv7|desktop_armhf)
        TARGET_ARCHES=("armv7")
        ;;
    *)
        echo "Error: unknown architecture '$RAW_ARCH'"
        usage
        exit 1
        ;;
esac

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

configure_desktop_toolchain() {
    local TARGET_ARCH=$1
    INSTALL_DIR="$PREBUILT_BASE/$TARGET_ARCH"
    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include"

    case "$TARGET_ARCH" in
        x86_64)
            CC="${CC_x86_64:-${CC:-gcc}}"
            CXX="${CXX_x86_64:-${CXX:-g++}}"
            AR="${AR_x86_64:-${AR:-ar}}"
            RANLIB="${RANLIB_x86_64:-${RANLIB:-ranlib}}"
            STRIP="${STRIP_x86_64:-${STRIP:-strip}}"
            ARCH_FLAGS="-m64"
            CMAKE_ARCH_FLAGS="-DCMAKE_SYSTEM_PROCESSOR=x86_64"
            AUTOTOOLS_HOST=""
            ;;
        aarch64)
            local CROSS_PREFIX="aarch64-linux-gnu-"
            CC="${CC_aarch64:-${CROSS_PREFIX}gcc}"
            CXX="${CXX_aarch64:-${CROSS_PREFIX}g++}"
            AR="${AR_aarch64:-${CROSS_PREFIX}ar}"
            RANLIB="${RANLIB_aarch64:-${CROSS_PREFIX}ranlib}"
            STRIP="${STRIP_aarch64:-${CROSS_PREFIX}strip}"
            ARCH_FLAGS=""
            CMAKE_ARCH_FLAGS="-DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=aarch64 -DCMAKE_C_COMPILER=$CC -DCMAKE_CXX_COMPILER=$CXX"
            AUTOTOOLS_HOST="--host=aarch64-linux-gnu"
            ;;
        x86)
            CC="${CC_x86:-gcc}"
            CXX="${CXX_x86:-g++}"
            AR="${AR_x86:-ar}"
            RANLIB="${RANLIB_x86:-ranlib}"
            STRIP="${STRIP_x86:-strip}"
            ARCH_FLAGS="-m32"
            CMAKE_ARCH_FLAGS="-DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=i686 -DCMAKE_C_COMPILER=$CC -DCMAKE_CXX_COMPILER=$CXX -DCMAKE_C_FLAGS=-m32 -DCMAKE_CXX_FLAGS=-m32"
            AUTOTOOLS_HOST="--host=i686-linux-gnu"
            ;;
        armv7)
            local CROSS_PREFIX="arm-linux-gnueabihf-"
            CC="${CC_armv7:-${CROSS_PREFIX}gcc}"
            CXX="${CXX_armv7:-${CROSS_PREFIX}g++}"
            AR="${AR_armv7:-${CROSS_PREFIX}ar}"
            RANLIB="${RANLIB_armv7:-${CROSS_PREFIX}ranlib}"
            STRIP="${STRIP_armv7:-${CROSS_PREFIX}strip}"
            ARCH_FLAGS="-march=armv7-a -mfpu=neon -mfloat-abi=hard"
            CMAKE_ARCH_FLAGS="-DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=armv7 -DCMAKE_C_COMPILER=$CC -DCMAKE_CXX_COMPILER=$CXX"
            AUTOTOOLS_HOST="--host=arm-linux-gnueabihf"
            ;;
    esac

    CFLAGS="-fPIC $ARCH_FLAGS $DEP_OPT_FLAGS"
    CXXFLAGS="-fPIC $ARCH_FLAGS $DEP_OPT_FLAGS"
    CMAKE_COMMON_FLAGS="-Wno-dev -DCMAKE_POLICY_VERSION_MINIMUM=3.5 $CMAKE_ARCH_FLAGS -DCMAKE_BUILD_RPATH=\$ORIGIN -DCMAKE_INSTALL_RPATH=\$ORIGIN"
    export LD_RUN_PATH='$ORIGIN'
    printf -- '-Wl,-rpath,$ORIGIN\n' > "$INSTALL_DIR/rpath.args"
    printf -- '-Wl,-rpath,$ORIGIN/..\n' > "$INSTALL_DIR/rpath-parent.args"
}

verify_desktop_rpaths() {
    local install_dir="$1"
    local so runpath needed bad=0
    for so in "$install_dir"/lib/*.so*; do
        [ -f "$so" ] && [ ! -L "$so" ] || continue
        runpath="$(readelf -d "$so" 2>/dev/null | sed -n 's/.*(\(RUNPATH\|RPATH\)).*\[\(.*\)\]/\2/p')"
        while IFS= read -r needed; do
            [ -e "$install_dir/lib/$needed" ] || continue
            case "$runpath" in *'$ORIGIN'*) continue ;; esac
            echo "Error: $(basename "$so") needs $needed but RUNPATH is '$runpath'"
            bad=1
        done < <(readelf -d "$so" 2>/dev/null | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p')
    done
    return $bad
}

clean_target_artifacts() {
    echo "Cleaning desktop target artifacts for: $TARGET_LIB..."
    local lib_list=()
    if [ "$TARGET_LIB" = "all" ]; then
        lib_list=("${ALL_DEPENDENCY_LIBS[@]}")
    else
        IFS=',' read -r -a raw_libs <<< "$TARGET_LIB"
        for raw in "${raw_libs[@]}"; do
            lib_list+=("$(normalize_lib_name "$(echo "$raw" | xargs)")")
        done
    fi

    for lib in "${lib_list[@]}"; do
        local PROJ=""
        case "$lib" in
            libsoxr)         PROJ="$ABSOLUTE_PATH/libsoxr" ;;
            mbedtls)         PROJ="$MBEDTLS_DIR" ;;
            ffmpeg)          PROJ="$ABSOLUTE_PATH/ffmpeg" ;;
            libopenmpt)      PROJ="$ABSOLUTE_PATH/libopenmpt" ;;
            libxmp)          PROJ="$ABSOLUTE_PATH/libxmp" ;;
            libayfly)        PROJ="$ABSOLUTE_PATH/ayfly" ;;
            ufmod)           PROJ="$ABSOLUTE_PATH/ufmod_c" ;;
            libvgm)          PROJ="$ABSOLUTE_PATH/libvgm" ;;
            libgme)          PROJ="$ABSOLUTE_PATH/libgme" ;;
            libresid)        PROJ="$ABSOLUTE_PATH/resid" ;;
            libresidfp)      PROJ="$ABSOLUTE_PATH/libresidfp" ;;
            libsidplayfp)    PROJ="$ABSOLUTE_PATH/libsidplayfp" ;;
            crsid)           PROJ="$ABSOLUTE_PATH/cRSID" ;;
            lazyusf2)        PROJ="$ABSOLUTE_PATH/lazyusf2" ;;
            psflib)          PROJ="$ABSOLUTE_PATH/psflib" ;;
            vio2sf)          PROJ="$ABSOLUTE_PATH/2sf/vio2sf/src/vio2sf" ;;
            fluidsynth)      PROJ="$ABSOLUTE_PATH/fluidsynth" ;;
            sc68)            PROJ="$ABSOLUTE_PATH/sc68" ;;
            libbinio)        PROJ="$ABSOLUTE_PATH/libbinio" ;;
            adplug)          PROJ="$ABSOLUTE_PATH/adplug" ;;
            libzakalwe)      PROJ="$ABSOLUTE_PATH/libzakalwe" ;;
            bencodetools)    PROJ="$ABSOLUTE_PATH/bencodetools" ;;
            vasm)            PROJ="$ABSOLUTE_PATH/vasm" ;;
            uade)            PROJ="$ABSOLUTE_PATH/uade" ;;
            hivelytracker)   PROJ="$ABSOLUTE_PATH/hivelytracker" ;;
            klystrack)       PROJ="$ABSOLUTE_PATH/klystrack" ;;
            furnace)         PROJ="$ABSOLUTE_PATH/furnace" ;;
            projectm)        PROJ="$ABSOLUTE_PATH/projectm" ;;
            dnfamitracker)   PROJ="$ABSOLUTE_PATH/dnfamitracker" ;;
            libupse)         PROJ="$ABSOLUTE_PATH/libupse" ;;
            viogsf)          PROJ="$ABSOLUTE_PATH/viogsf" ;;
            nezplugpp)       PROJ="$ABSOLUTE_PATH/nezplugpp" ;;
            libmysofa)       PROJ="$ABSOLUTE_PATH/libmysofa" ;;
            libspatialaudio) PROJ="$ABSOLUTE_PATH/libspatialaudio" ;;
            pffft)           PROJ="$ABSOLUTE_PATH/pffft" ;;
            flatbuffers)     PROJ="$ABSOLUTE_PATH/flatbuffers" ;;
            steamaudio)      PROJ="$ABSOLUTE_PATH/steam-audio" ;;
        esac

        [ -n "$PROJ" ] && rm -rf "$PROJ/build_desktop_${ARCH}" 2>/dev/null || true

        case "$lib" in
            libsoxr) rm -f "$INSTALL_DIR/lib/libsoxr.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/soxr"* 2>/dev/null || true ;;
            mbedtls) rm -f "$INSTALL_DIR/lib"/libmbed*.a 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/mbedtls" 2>/dev/null || true ;;
            ffmpeg) rm -f "$INSTALL_DIR/lib"/libav*.so* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include"/libav* 2>/dev/null || true ;;
            libopenmpt) rm -f "$INSTALL_DIR/lib/libopenmpt.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/libopenmpt" 2>/dev/null || true ;;
            libvgm) rm -f "$INSTALL_DIR/lib/libvgm"*.so* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/libvgm" 2>/dev/null || true ;;
            libgme) rm -f "$INSTALL_DIR/lib/libgme.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/gme" 2>/dev/null || true ;;
            libxmp) rm -f "$INSTALL_DIR/lib/libxmp.so"* 2>/dev/null || true; rm -f "$INSTALL_DIR/include/xmp.h" 2>/dev/null || true ;;
            ayfly) rm -f "$INSTALL_DIR/lib/libayfly.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/ayfly" 2>/dev/null || true ;;
            ufmod) rm -f "$INSTALL_DIR/lib/libufmod.a" 2>/dev/null || true; rm -f "$INSTALL_DIR/include/ufmod"*.h 2>/dev/null || true ;;
            libresid) rm -f "$INSTALL_DIR/lib/libresid.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/resid" 2>/dev/null || true ;;
            libresidfp) rm -f "$INSTALL_DIR/lib/libresidfp.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/residfp" 2>/dev/null || true ;;
            libsidplayfp) rm -f "$INSTALL_DIR/lib/libsidplayfp.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/sidplayfp" 2>/dev/null || true ;;
            crsid) rm -f "$INSTALL_DIR/lib/libcRSID.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/crsid" 2>/dev/null || true ;;
            lazyusf2) rm -f "$INSTALL_DIR/lib/liblazyusf"*.a 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/lazyusf2" 2>/dev/null || true ;;
            psflib) rm -f "$INSTALL_DIR/lib/libpsflib.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/psflib" 2>/dev/null || true ;;
            vio2sf) rm -f "$INSTALL_DIR/lib/libvio2sf.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/vio2sf" 2>/dev/null || true ;;
            fluidsynth) rm -f "$INSTALL_DIR/lib/libfluidsynth.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/fluidsynth" 2>/dev/null || true ;;
            sc68) rm -f "$INSTALL_DIR/lib/lib"*68.so* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/"*68 2>/dev/null || true ;;
            libbinio) rm -f "$INSTALL_DIR/lib/libbinio.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/libbinio" 2>/dev/null || true ;;
            adplug) rm -f "$INSTALL_DIR/lib/libadplug.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/adplug" 2>/dev/null || true ;;
            libzakalwe) rm -f "$INSTALL_DIR/lib/libzakalwe.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/zakalwe" 2>/dev/null || true ;;
            bencodetools) rm -f "$INSTALL_DIR/lib/libbencodetools.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/bencodetools" 2>/dev/null || true ;;
            uade) rm -f "$INSTALL_DIR/lib/libuade.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/uade" 2>/dev/null || true ;;
            hivelytracker) rm -f "$INSTALL_DIR/lib/libhivelytracker.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/hivelytracker" 2>/dev/null || true ;;
            klystrack) rm -f "$INSTALL_DIR/lib/libklystrack.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/klystrack" 2>/dev/null || true ;;
            furnace) rm -f "$INSTALL_DIR/lib/libfurnace.so"* "$INSTALL_DIR/lib/libfftw3.so"* "$INSTALL_DIR/lib/libfmt.so"* "$INSTALL_DIR/lib/libsndfile.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/furnace" 2>/dev/null || true ;;
            projectm) rm -f "$INSTALL_DIR/lib/libprojectM"*.so* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/projectM"* 2>/dev/null || true ;;
            dnfamitracker) rm -f "$INSTALL_DIR/lib/libdnfamitracker.a" "$INSTALL_DIR/lib/libsamplerate.a" "$INSTALL_DIR/lib/.dnfamitracker_gitrev" 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/dnfamitracker" 2>/dev/null || true ;;
            libupse) rm -f "$INSTALL_DIR/lib/libupse.so" "$INSTALL_DIR/lib/.libupse_gitrev" 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/upse" "$PREBUILT_BASE/.zlib-linkonly-$ARCH" 2>/dev/null || true ;;
            viogsf) rm -f "$INSTALL_DIR/lib/libviogsf.so" "$INSTALL_DIR/lib/.viogsf_gitrev" 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/viogsf" 2>/dev/null || true ;;
            nezplugpp) rm -f "$INSTALL_DIR/lib/libnezplugpp.so" "$INSTALL_DIR/lib/.nezplugpp_gitrev" 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/nezplugpp" 2>/dev/null || true ;;
            libmysofa) rm -f "$INSTALL_DIR/lib/libmysofa.so"* 2>/dev/null || true; rm -f "$INSTALL_DIR/include/mysofa.h" "$INSTALL_DIR/include/mysofa_export.h" 2>/dev/null || true ;;
            libspatialaudio) rm -f "$INSTALL_DIR/lib/libspatialaudio.so"* 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/spatialaudio" 2>/dev/null || true ;;
            pffft) rm -rf "$INSTALL_DIR/pffft" 2>/dev/null || true ;;
            flatbuffers) rm -rf "$ABSOLUTE_PATH/flatbuffers/build_host" 2>/dev/null || true ;;
            steamaudio) rm -f "$INSTALL_DIR/lib/libphonon.so" 2>/dev/null || true; rm -rf "$INSTALL_DIR/include/phonon" 2>/dev/null || true ;;
        esac
    done

    if [ "$TARGET_LIB" = "all" ]; then
        rm -rf "$INSTALL_DIR" 2>/dev/null || true
        mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include"
    fi
    echo "Clean complete."
}

if [ "$FORCE_CLEAN" -eq 1 ]; then
    clean_target_artifacts
fi

build_ufmod() {
    local PROJECT_PATH="$ABSOLUTE_PATH/ufmod_c"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libufmod.a" ]; then return 0; fi
    echo "Building uFMOD for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR/obj"
    local SOURCES=("$PROJECT_PATH/src/ufmod_load.c" "$PROJECT_PATH/src/ufmod_play.c" "$PROJECT_PATH/src/ufmod_mix.c" "$PROJECT_PATH/src/ufmod_core.c")
    local objects=()
    for s in "${SOURCES[@]}"; do
        local obj="$BUILD_DIR/obj/$(basename "${s%.c}").o"
        "$CC" -fPIC -I"$PROJECT_PATH/include" -I"$PROJECT_PATH/src" $DEP_OPT_FLAGS -DUFMOD_RUNTIME_QUIRKS=1 -c "$s" -o "$obj"
        objects+=("$obj")
    done
    "$AR" rcs "$INSTALL_DIR/lib/libufmod.a" "${objects[@]}"
    cp "$PROJECT_PATH/include/ufmod.h" "$PROJECT_PATH/include/ufmod_config.h" "$INSTALL_DIR/include/"
}

build_libsoxr() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libsoxr"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsoxr.so" ]; then return 0; fi
    echo "Building libsoxr for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=ON -DBUILD_STATIC_LIBS=OFF -DBUILD_TESTS=OFF -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_mbedtls() {
    local PROJECT_PATH="$MBEDTLS_DIR"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libmbedtls.a" ]; then return 0; fi
    echo "Building mbedTLS for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DENABLE_TESTING=OFF -DENABLE_PROGRAMS=OFF -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_ffmpeg() {
    local PROJECT_PATH="$ABSOLUTE_PATH/ffmpeg"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    local MBEDTLS_ENABLE_FLAG=""
    local MBEDTLS_EXTRA_CFLAGS=""
    local MBEDTLS_EXTRA_LDFLAGS=""
    local MBEDTLS_EXTRA_LIBS=""
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$TARGET_LIB" = "all" ] && [ "${BUILD_FFMPEG_SOURCE:-0}" -ne 1 ]; then
        echo "Note: Using system FFmpeg for desktop. (Run '$0 ffmpeg' to build submodule ffmpeg from source)."
        return 0
    fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libavcodec.so" ]; then return 0; fi
    echo "Building shared FFmpeg from submodule for host..."
    mkdir -p "$BUILD_DIR"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        "$CC" -fPIC -c "$ABSOLUTE_PATH/../desktop/src/native/LibmCompatWrappers.c" -o "$BUILD_DIR/wrap_libm.o"
        if [ -f "$INSTALL_DIR/lib/libmbedtls.a" ] && [ -f "$INSTALL_DIR/include/mbedtls/ssl.h" ]; then
            echo "mbedTLS detected -> enabling FFmpeg HTTPS/TLS support"
            MBEDTLS_ENABLE_FLAG="--enable-mbedtls --enable-version3"
            MBEDTLS_EXTRA_CFLAGS="-I$INSTALL_DIR/include"
            MBEDTLS_EXTRA_LDFLAGS="-L$INSTALL_DIR/lib"
            MBEDTLS_EXTRA_LIBS="-lmbedtls -lmbedx509 -lmbedcrypto -lp256m -leverest"
        else
            echo "mbedTLS not available -> FFmpeg HTTPS/TLS protocols will be unavailable"
        fi
        ./configure --prefix="$INSTALL_DIR" --enable-shared --disable-static --disable-doc --disable-programs \
            --disable-avdevice --disable-avfilter --disable-swscale --disable-asm \
            --disable-encoders --disable-muxers \
            --disable-vaapi --disable-vdpau --disable-vulkan --disable-libdrm \
            --disable-cuda --disable-cuvid --disable-nvdec --disable-nvenc \
            --disable-dxva2 --disable-d3d11va --disable-videotoolbox \
            $MBEDTLS_ENABLE_FLAG \
            --extra-cflags="-fPIC $DEP_OPT_FLAGS $MBEDTLS_EXTRA_CFLAGS" \
            --extra-ldflags="$BUILD_DIR/wrap_libm.o -L$INSTALL_DIR/lib $MBEDTLS_EXTRA_LDFLAGS -lm -Wl,--wrap,sqrtf -Wl,--wrap,atan2f -Wl,--wrap,log10f -Wl,--wrap,cosh -Wl,--wrap,sinh -Wl,--wrap,hypot" \
            --extra-libs="$MBEDTLS_EXTRA_LIBS"
        make -j"$NPROC"
        make install
    )
}

build_libopenmpt() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libopenmpt"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    # The decoder plugin links against the SONAME; a rebuilt .so loses the link.
    ln -sfn libopenmpt.so "$INSTALL_DIR/lib/libopenmpt.so.6"
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libopenmpt.so" ]; then return 0; fi
    echo "Building libopenmpt for host..."
    make -C "$PROJECT_PATH" clean >/dev/null 2>&1 || true
    make -C "$PROJECT_PATH" -j"$NPROC" bin/libopenmpt.so CONFIG=gcc CFLAGS="-fPIC $DEP_OPT_FLAGS" CXXFLAGS="-fPIC $DEP_OPT_FLAGS"
    cp "$PROJECT_PATH/bin/libopenmpt.so" "$INSTALL_DIR/lib/"
    ln -sfn libopenmpt.so "$INSTALL_DIR/lib/libopenmpt.so.6"
    mkdir -p "$INSTALL_DIR/include/libopenmpt"
    cp "$PROJECT_PATH/libopenmpt/"*.h "$PROJECT_PATH/libopenmpt/"*.hpp "$INSTALL_DIR/include/libopenmpt/" 2>/dev/null || true
}

build_libxmp() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libxmp"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libxmp.so" ]; then return 0; fi
    echo "Building libxmp for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED=ON -DBUILD_STATIC=OFF -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_ayfly() {
    local PROJECT_PATH="$ABSOLUTE_PATH/ayfly"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libayfly.so" ]; then return 0; fi
    echo "Building ayfly for host..."
    if [ ! -f "$PROJECT_PATH/configure" ]; then
        (cd "$PROJECT_PATH" && autoreconf -vfi)
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$INSTALL_DIR/include/ayfly"
    (
        cd "$BUILD_DIR"
        # AYFly players rely on signed char semantics ((char) casts for
        # sample-loop and volume clamping); ARM ABIs default to unsigned.
        "$PROJECT_PATH/configure" \
            --prefix="$INSTALL_DIR" \
            $AUTOTOOLS_HOST \
            --without-gui \
            --without-audio \
            CFLAGS="$CFLAGS -fsigned-char" \
            CXXFLAGS="$CXXFLAGS -fsigned-char"
        make -j"$NPROC" -C src/libayfly
    )
    local static_lib
    static_lib="$(find "$BUILD_DIR" -type f -name 'libayfly.a' | head -n 1)"
    if [ -z "$static_lib" ]; then
        echo "Error: libayfly static archive not found after build."
        return 1
    fi
    mkdir -p "$BUILD_DIR/.so_work"
    (
        cd "$BUILD_DIR/.so_work"
        "$AR" x "$static_lib"
        "$CXX" -shared -o "$BUILD_DIR/libayfly.so" -Wl,-soname,libayfly.so $ARCH_FLAGS $DEP_OPT_FLAGS ./*.o
    )
    cp "$BUILD_DIR/libayfly.so" "$INSTALL_DIR/lib/libayfly.so"
    cp "$PROJECT_PATH/src/libayfly/ayfly.h" \
       "$PROJECT_PATH/src/libayfly/ayflyString.h" \
       "$PROJECT_PATH/src/libayfly/Filter3.h" \
       "$PROJECT_PATH/src/libayfly/ay.h" \
       "$PROJECT_PATH/src/libayfly/AbstractAudio.h" \
       "$INSTALL_DIR/include/ayfly/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/libayfly/z80ex/include/"*.h "$INSTALL_DIR/include/ayfly/" 2>/dev/null || true
}

# Compiler wrapper appending -std=gnu++17 last, so it wins over any older
# -std the CMake standard machinery emits. The player libs need C++11+.
make_cxx17_wrapper() {
    printf '#!/bin/sh\nexec "%s" "$@" -std=gnu++17\n' "$CXX" > "$1/cxx17.sh"
    chmod +x "$1/cxx17.sh"
}

build_libvgm() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libvgm"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libvgm-player.so" ]; then return 0; fi
    echo "Building libvgm for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    make_cxx17_wrapper "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_CXX_FLAGS="$CXXFLAGS -std=c++17" \
        -DCMAKE_CXX_COMPILER="$BUILD_DIR/cxx17.sh" \
        -DCMAKE_CXX_STANDARD=17 -DCMAKE_CXX_STANDARD_REQUIRED=ON \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DLIBRARY_TYPE=SHARED -DBUILD_LIBAUDIO=OFF -DBUILD_LIBEMU=ON -DBUILD_LIBPLAYER=ON \
        -DBUILD_TESTS=OFF -DBUILD_PLAYER=OFF -DBUILD_VGM2WAV=OFF -DUTIL_CHARSET_CONV=ON \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    # Log what the CMake standard machinery emits. The wrapper below
    # appends the effective standard last, so it wins regardless.
    grep '^CXX_FLAGS' "$BUILD_DIR/player/CMakeFiles/vgm-player.dir/flags.make" 2>/dev/null | grep -o '\-std=[^ ]*' | tr '\n' ' ' || true; echo
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
    mkdir -p "$INSTALL_DIR/include/vgm/player" "$INSTALL_DIR/include/vgm/utils" "$INSTALL_DIR/include/vgm/emu"
    cp "$PROJECT_PATH/player/"*.h "$INSTALL_DIR/include/vgm/player/" 2>/dev/null || true
    cp "$PROJECT_PATH/player/"*.hpp "$INSTALL_DIR/include/vgm/player/" 2>/dev/null || true
    cp "$PROJECT_PATH/utils/"*.h "$INSTALL_DIR/include/vgm/utils/" 2>/dev/null || true
    cp "$PROJECT_PATH/emu/"*.h "$INSTALL_DIR/include/vgm/emu/" 2>/dev/null || true
}

build_libgme() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libgme"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libgme.so" ]; then return 0; fi
    echo "Building libgme for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=ON -DENABLE_FX=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_libresid() {
    local PROJECT_PATH="$ABSOLUTE_PATH/resid"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libresid.so" ]; then return 0; fi
    echo "Building libresid for host..."
    if [ ! -f "$PROJECT_PATH/configure" ]; then
        (cd "$PROJECT_PATH" && autoreconf -vfi)
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    (
        cd "$BUILD_DIR"
        "$PROJECT_PATH/configure" --prefix="$INSTALL_DIR" CFLAGS="$CFLAGS" CXXFLAGS="$CXXFLAGS"
        make -j"$NPROC"
        # Upstream builds a static archive only; link the shared
        # library ourselves, mirroring build_deps_android.sh.
        mkdir -p "$BUILD_DIR/.so_work"
        (
            cd "$BUILD_DIR/.so_work"
            "$AR" x "$BUILD_DIR/libresid.a"
            "$CXX" -shared -o "$BUILD_DIR/libresid.so" -Wl,-soname,libresid.so $CXXFLAGS ./*.o
        )
        mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/resid"
        cp "$BUILD_DIR/libresid.so" "$INSTALL_DIR/lib/libresid.so"
        cp "$PROJECT_PATH/"*.h "$BUILD_DIR/siddefs.h" "$INSTALL_DIR/include/resid/" 2>/dev/null || true
    )
}

build_libresidfp() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libresidfp"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libresidfp.so" ]; then return 0; fi
    echo "Building libresidfp for host..."
    if [ ! -f "$PROJECT_PATH/configure" ]; then
        (cd "$PROJECT_PATH" && autoreconf -vfi)
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    (
        cd "$BUILD_DIR"
        "$PROJECT_PATH/configure" --prefix="$INSTALL_DIR" --enable-shared --disable-static CFLAGS="$CFLAGS" CXXFLAGS="$CXXFLAGS"
        make -j"$NPROC"
        make install
    )
}

build_libsidplayfp() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libsidplayfp"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsidplayfp.so" ]; then return 0; fi
    apply_libsidplayfp_patches
    if [ ! -f "$INSTALL_DIR/lib/libresidfp.so" ]; then build_libresidfp; fi
    if [ ! -f "$INSTALL_DIR/lib/libresid.so" ]; then build_libresid; fi
    echo "Building libsidplayfp for host..."
    if [ ! -f "$PROJECT_PATH/configure" ]; then
        (cd "$PROJECT_PATH" && autoreconf -vfi)
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    (
        cd "$BUILD_DIR"
        PKG_CONFIG_PATH="$INSTALL_DIR/lib/pkgconfig" \
        RESIDFP_CFLAGS="-I$INSTALL_DIR/include" \
        RESIDFP_LIBS="-L$INSTALL_DIR/lib -lresidfp" \
        "$PROJECT_PATH/configure" --prefix="$INSTALL_DIR" --enable-shared --disable-static \
            --with-usbsid=no --with-exsid=no CFLAGS="$CFLAGS" CXXFLAGS="$CXXFLAGS" LDFLAGS="@$INSTALL_DIR/rpath.args"
        make -j"$NPROC"
        make install
    )
}

build_crsid() {
    local PROJECT_PATH="$ABSOLUTE_PATH/cRSID"
    local LIBCRSID_DIR="$PROJECT_PATH/libcRSID"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libcRSID.so" ]; then return 0; fi
    echo "Building cRSID for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/crsid"
    "$CC" -c "$LIBCRSID_DIR/libcRSID.c" -o "$BUILD_DIR/libcRSID.o" -I"$LIBCRSID_DIR" -fPIC $DEP_OPT_FLAGS -DCRSID_LIBRARY
    "$CC" -shared -o "$INSTALL_DIR/lib/libcRSID.so" -Wl,-soname,libcRSID.so "$BUILD_DIR/libcRSID.o"
    cp "$LIBCRSID_DIR/libcRSID.h" "$LIBCRSID_DIR/Config.h" "$LIBCRSID_DIR/Optimize.h" "$INSTALL_DIR/include/crsid/"
}

build_lazyusf2() {
    local PROJECT_PATH="$ABSOLUTE_PATH/lazyusf2"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/liblazyusf2.a" ]; then return 0; fi
    echo "Building lazyusf2 for host..."
    mkdir -p "$INSTALL_DIR/include/lazyusf2"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        make -s -j"$NPROC" liblazyusf.a \
            CC="$CC" AR="$AR" CPU="x86_64" ARCH="64" \
            OPTFLAGS="$DEP_OPT_FLAGS" FLAGS_64="-fPIC" \
            OBJS_RECOMPILER_64="" OPTS_x86_64="" ROPTS_x86_64="-DARCH_MIN_SSE2"
    )
    cp "$PROJECT_PATH/liblazyusf.a" "$INSTALL_DIR/lib/liblazyusf2.a"
    cp "$PROJECT_PATH/liblazyusf.a" "$INSTALL_DIR/lib/liblazyusf.a"
    while IFS= read -r header_path; do
        local rel_path="${header_path#"$PROJECT_PATH"/}"
        mkdir -p "$INSTALL_DIR/include/lazyusf2/$(dirname "$rel_path")"
        cp "$header_path" "$INSTALL_DIR/include/lazyusf2/$rel_path"
    done < <(find "$PROJECT_PATH" -type f -name '*.h')
}

build_psflib() {
    local PROJECT_PATH="$ABSOLUTE_PATH/psflib"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libpsflib.so" ]; then return 0; fi
    echo "Building psflib for host..."
    mkdir -p "$INSTALL_DIR/include/psflib"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        make -s -j"$NPROC" libpsflib.a CC="$CC" AR="$AR" CFLAGS="-c -fPIC $DEP_OPT_FLAGS"
        local objs=()
        while IFS= read -r obj; do objs+=("$obj"); done < <(find "$PROJECT_PATH" -maxdepth 1 -name '*.o' | sort)
        "$CC" -shared -o "$PROJECT_PATH/libpsflib.so" -Wl,-soname,libpsflib.so -fPIC "${objs[@]}"
    )
    cp "$PROJECT_PATH/libpsflib.so" "$INSTALL_DIR/lib/libpsflib.so"
    cp "$PROJECT_PATH/psflib.h" "$PROJECT_PATH/psf2fs.h" "$INSTALL_DIR/include/"
    cp "$PROJECT_PATH/psflib.h" "$PROJECT_PATH/psf2fs.h" "$INSTALL_DIR/include/psflib/"
}

build_vio2sf() {
    local PROJECT_PATH="$ABSOLUTE_PATH/2sf/vio2sf/src/vio2sf"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libvio2sf.so" ]; then return 0; fi
    if [ ! -f "$INSTALL_DIR/lib/libpsflib.so" ]; then build_psflib; fi
    echo "Building vio2sf for host..."
    mkdir -p "$INSTALL_DIR/include/vio2sf/desmume"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        make -s -j"$NPROC" libvio2sf.a CC="$CC" AR="$AR" CFLAGS="-c -fPIC $DEP_OPT_FLAGS" CXXFLAGS="-c -fPIC $DEP_OPT_FLAGS" \
            OPTS="-O3 -I. -DBARRAY_DECORATE=TWOSF -DRESAMPLER_DECORATE=TWOSF $DEP_OPT_FLAGS"
        local objs=()
        while IFS= read -r obj; do objs+=("$obj"); done < <(find "$PROJECT_PATH" -name '*.o' | sort)
        "$CXX" -shared -o "$PROJECT_PATH/libvio2sf.so" -Wl,-soname,libvio2sf.so -fPIC "${objs[@]}"
    )
    cp "$PROJECT_PATH/libvio2sf.so" "$INSTALL_DIR/lib/libvio2sf.so"
    cp "$PROJECT_PATH/desmume/"*.h "$INSTALL_DIR/include/vio2sf/desmume/"
}

build_fluidsynth() {
    local PROJECT_PATH="$ABSOLUTE_PATH/fluidsynth"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libfluidsynth.so" ]; then return 0; fi
    echo "Building fluidsynth for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    # Same feature set as the Android build: defaults pull in glib/jack/pipewire/
    # SDL3/readline/libgomp, which must never be a NEEDED of a shipped library.
    # libsndfile comes from furnace's vendored build (SF3 samples).
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=ON -Dosal=cpp11 \
        -Denable-alsa=OFF -Denable-aufile=OFF -Denable-dbus=OFF -Denable-ipv6=OFF \
        -Denable-jack=OFF -Denable-ladspa=OFF -Denable-libinstpatch=OFF \
        -Denable-libsndfile=ON -Denable-pipewire=OFF -Denable-pulseaudio=OFF \
        -Denable-midishare=OFF -Denable-network=OFF -Denable-oss=OFF -Denable-readline=OFF \
        -Denable-sdl3=OFF -Denable-systemd=OFF -Denable-threads=ON -Denable-openmp=OFF \
        -Denable-native-dls=OFF -Denable-limiter=OFF \
        -DCMAKE_PREFIX_PATH="$INSTALL_DIR" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_sc68() {
    local PROJECT_PATH="$ABSOLUTE_PATH/sc68"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libsc68.so" ]; then return 0; fi
    echo "Building sc68 for host..."
    find "$PROJECT_PATH" \( -name "*.o" -o -name "*.lo" -o -name "*.la" -o -name "*.a" \) -delete 2>/dev/null || true
    find "$PROJECT_PATH" -name ".libs" -type d -exec rm -rf {} + 2>/dev/null || true
    mkdir -p "$PROJECT_PATH/unice68/m4" "$PROJECT_PATH/file68/m4" "$PROJECT_PATH/libsc68/m4"
    # Each configure.ac declares AC_CONFIG_MACRO_DIR([m4]) but the project
    # macros live in the top-level aclocal68/. Stage them or autoreconf
    # emits a configure with literal SC68_PACKAGE( in it.
    cp "$PROJECT_PATH/aclocal68/"*.m4 "$PROJECT_PATH/unice68/m4/"
    cp "$PROJECT_PATH/aclocal68/"*.m4 "$PROJECT_PATH/file68/m4/"
    cp "$PROJECT_PATH/aclocal68/"*.m4 "$PROJECT_PATH/libsc68/m4/"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/unice68/vcversion.sh"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/file68/vcversion.sh"
    ln -sfn ../vcversion.sh "$PROJECT_PATH/libsc68/vcversion.sh"
    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include"
    (
        cd "$PROJECT_PATH/as68"
        $CC -std=gnu89 -O2 -DPACKAGE_VERSION='"build-deps"' -DPACKAGE_URL='"https://sourceforge.net/p/sc68"' \
            -o as68 as68.c error.c expression.c opcode.c word.c
    )
    (
        cd "$PROJECT_PATH/unice68"
        [ ! -f configure ] && autoreconf -vfi
        ./configure --prefix="$INSTALL_DIR" --enable-shared --disable-static CFLAGS="$CFLAGS"
        make -j"$NPROC" && make install
    )
    (
        cd "$PROJECT_PATH/file68"
        [ ! -f configure ] && autoreconf -vfi
        ./configure --prefix="$INSTALL_DIR" --enable-shared --disable-static \
            UNICE68_CFLAGS="-I$INSTALL_DIR/include" UNICE68_LIBS="-L$INSTALL_DIR/lib -lunice68" \
            CFLAGS="$CFLAGS" LDFLAGS="@$INSTALL_DIR/rpath.args"
        make -j"$NPROC" && make install
    )
    (
        cd "$PROJECT_PATH/libsc68"
        [ ! -f configure ] && autoreconf -vfi
        PATH="$PROJECT_PATH/as68:$PATH" ./configure --prefix="$INSTALL_DIR" --enable-shared --disable-static \
            UNICE68_CFLAGS="-I$INSTALL_DIR/include" UNICE68_LIBS="-L$INSTALL_DIR/lib -lunice68" \
            FILE68_CFLAGS="-I$INSTALL_DIR/include" FILE68_LIBS="-L$INSTALL_DIR/lib -lfile68" \
            CFLAGS="$CFLAGS" LDFLAGS="@$INSTALL_DIR/rpath.args"
        PATH="$PROJECT_PATH/as68:$PATH" make -j"$NPROC"
        PATH="$PROJECT_PATH/as68:$PATH" make install
    )
}

build_libbinio() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libbinio"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libbinio.so" ]; then return 0; fi
    echo "Building libbinio for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=ON -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_adplug() {
    local PROJECT_PATH="$ABSOLUTE_PATH/adplug"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libadplug.so" ]; then return 0; fi
    if [ ! -f "$INSTALL_DIR/lib/libbinio.so" ]; then build_libbinio; fi
    echo "Building adplug for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    make_cxx17_wrapper "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
        -DCMAKE_CXX_COMPILER="$BUILD_DIR/cxx17.sh" \
        -DCMAKE_CXX_STANDARD=17 -DCMAKE_CXX_STANDARD_REQUIRED=ON \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=ON \
        -DCMAKE_PREFIX_PATH="$INSTALL_DIR" -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
}

build_vasm_host() {
    local PROJECT_PATH="$ABSOLUTE_PATH/vasm"
    if [ ! -d "$PROJECT_PATH" ]; then
        echo "vasm source not found at $PROJECT_PATH (skipping)."
        return 0
    fi
    if [ "$FORCE_CLEAN" -eq 1 ]; then
        (
            cd "$PROJECT_PATH"
            make --no-print-directory clean >/dev/null 2>&1 || true
        )
    fi
    if [ -x "$PROJECT_PATH/vasmm68k_mot" ]; then
        return 0
    fi
    echo "Building vasm host tool..."
    (
        cd "$PROJECT_PATH"
        make --no-print-directory -j"$NPROC" CPU=m68k SYNTAX=mot
    )
}

build_libzakalwe() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libzakalwe"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libzakalwe.so" ] && [ -f "$INSTALL_DIR/include/zakalwe/string.h" ]; then return 0; fi
    echo "Building libzakalwe for host..."
    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/zakalwe"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        ./configure
        make --no-print-directory V=0 -j"$NPROC" \
            AR="ar" \
            CC="$CC" \
            CFLAGS="$CFLAGS -I include -g -pthread -D_DEFAULT_SOURCE" \
            static_pack.o
    )
    if [ ! -f "$PROJECT_PATH/static_pack.o" ]; then
        echo "Error: libzakalwe object payload not found after build."
        return 1
    fi
    mkdir -p "$PROJECT_PATH/.so_work"
    (
        cd "$PROJECT_PATH/.so_work"
        rm -f ./*.o
        ar x "$PROJECT_PATH/static_pack.o"
        "$CC" -shared -o "$INSTALL_DIR/lib/libzakalwe.so" -Wl,-soname,libzakalwe.so -fPIC ./*.o
    )
    rm -rf "$PROJECT_PATH/.so_work"
    cp "$PROJECT_PATH/include/zakalwe/"*.h "$INSTALL_DIR/include/zakalwe/" 2>/dev/null || true
}

build_bencodetools() {
    local PROJECT_PATH="$ABSOLUTE_PATH/bencodetools"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libbencodetools.so" ] && [ -f "$INSTALL_DIR/include/bencodetools/bencode.h" ]; then return 0; fi
    echo "Building bencodetools for host..."
    mkdir -p "$INSTALL_DIR/lib" "$INSTALL_DIR/include/bencodetools"
    (
        cd "$PROJECT_PATH"
        make clean >/dev/null 2>&1 || true
        ./configure --prefix="$INSTALL_DIR" --without-python --c-compiler="$CC"
        make --no-print-directory V=0 -j"$NPROC" compile-c
    )
    if [ ! -f "$PROJECT_PATH/bencode.o" ]; then
        echo "Error: bencodetools object payload not found after build."
        return 1
    fi
    "$CC" -shared -o "$INSTALL_DIR/lib/libbencodetools.so" -Wl,-soname,libbencodetools.so -fPIC "$PROJECT_PATH/bencode.o"
    cp "$PROJECT_PATH/include/bencodetools/"*.h "$INSTALL_DIR/include/bencodetools/" 2>/dev/null || true
}

build_uade() {
    local PROJECT_PATH="$ABSOLUTE_PATH/uade"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libuade.so" ] && [ -f "$INSTALL_DIR/lib/uade/uadecore" ]; then return 0; fi
    build_vasm_host
    if [ ! -f "$INSTALL_DIR/lib/libzakalwe.so" ]; then build_libzakalwe; fi
    if [ ! -f "$INSTALL_DIR/lib/libbencodetools.so" ]; then build_bencodetools; fi
    echo "Building uade for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    local UADE_DEPS="$BUILD_DIR/deps_prefix"
    mkdir -p "$UADE_DEPS/lib" "$UADE_DEPS/include" "$BUILD_DIR/tools"
    ln -sfn "$INSTALL_DIR/lib/libzakalwe.so" "$UADE_DEPS/lib/libzakalwe.so"
    ln -sfn "$INSTALL_DIR/lib/libbencodetools.so" "$UADE_DEPS/lib/libbencodetools.so"
    ln -sfn "$INSTALL_DIR/include/zakalwe" "$UADE_DEPS/include/zakalwe"
    ln -sfn "$INSTALL_DIR/include/bencodetools" "$UADE_DEPS/include/bencodetools"
    cat > "$BUILD_DIR/tools/vasm.vasmm68k-mot" <<EOF
#!/usr/bin/env bash
exec "$ABSOLUTE_PATH/vasm/vasmm68k_mot" "\$@"
EOF
    chmod +x "$BUILD_DIR/tools/vasm.vasmm68k-mot"
    (
        cd "$BUILD_DIR"
        PATH="$BUILD_DIR/tools:$PATH" "$PROJECT_PATH/configure" \
            --srcdir="$PROJECT_PATH" \
            --prefix="$INSTALL_DIR" \
            --pkg-config=false \
            --without-uade123 \
            --without-uadesimple \
            --without-uadefs \
            --without-write-audio \
            --without-avx2 \
            --bencode-tools-prefix="$UADE_DEPS" \
            --libzakalwe-prefix="$UADE_DEPS" \
            CFLAGS="$CFLAGS" \
            LDFLAGS="-L$INSTALL_DIR/lib @$INSTALL_DIR/rpath-parent.args"
        PATH="$BUILD_DIR/tools:$PATH" make --no-print-directory V=0 -j"$NPROC" staticlibuade uadecore score
    )
    if [ ! -f "$BUILD_DIR/src/frontends/common/libuade.a" ]; then
        echo "Error: uade static library not found after build."
        return 1
    fi
    "$CC" -shared -o "$INSTALL_DIR/lib/libuade.so" -Wl,-soname,libuade.so -fPIC \
        -Wl,--whole-archive "$BUILD_DIR/src/frontends/common/libuade.a" -Wl,--no-whole-archive \
        -L"$INSTALL_DIR/lib" -lzakalwe -lbencodetools
    mkdir -p "$INSTALL_DIR/include/uade" "$INSTALL_DIR/lib/uade" "$INSTALL_DIR/share/uade"
    cp "$BUILD_DIR/src/frontends/include/uade/"*.h "$INSTALL_DIR/include/uade/" 2>/dev/null || true
    cp "$BUILD_DIR/src/uadecore" "$INSTALL_DIR/lib/uade/uadecore"
    cp "$BUILD_DIR/amigasrc/score/score" "$INSTALL_DIR/share/uade/score"
    cp "$PROJECT_PATH/uaerc" "$INSTALL_DIR/share/uade/uaerc"
    cp "$PROJECT_PATH/eagleplayer.conf" "$INSTALL_DIR/share/uade/eagleplayer.conf"
    rm -rf "$INSTALL_DIR/share/uade/players"
    cp -R "$PROJECT_PATH/players" "$INSTALL_DIR/share/uade/players"
}

build_hivelytracker() {
    local PROJECT_PATH="$ABSOLUTE_PATH/hivelytracker"
    local REPLAYER_DIR="$PROJECT_PATH/Replayer_Windows"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libhivelytracker.so" ]; then return 0; fi
    echo "Building hivelytracker for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/hivelytracker"
    # -Ofast implies -fno-semantic-interposition on GCC, which misresolves the
    # replayer's tentative-definition tables (period_tab reads as zeros, so every
    # note clamps to the 0x71 minimum period). Keep interposition on.
    "$CC" -c "$REPLAYER_DIR/hvl_replay.c" -o "$BUILD_DIR/hvl_replay.o" -fPIC -fcommon -fsigned-char -fsemantic-interposition $DEP_OPT_FLAGS
    "$CC" -c "$REPLAYER_DIR/hvl_tables.c" -o "$BUILD_DIR/hvl_tables.o" -fPIC -fcommon -fsigned-char -fsemantic-interposition $DEP_OPT_FLAGS
    "$CC" -shared -o "$INSTALL_DIR/lib/libhivelytracker.so" -Wl,-soname,libhivelytracker.so "$BUILD_DIR/hvl_replay.o" "$BUILD_DIR/hvl_tables.o"
    cp "$REPLAYER_DIR/hvl_replay.h" "$REPLAYER_DIR/hvl_tables.h" "$INSTALL_DIR/include/hivelytracker/"
}

build_klystrack() {
    local PROJECT_PATH="$ABSOLUTE_PATH/klystrack"
    local KLYSTRON_PATH="$PROJECT_PATH/klystron"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    local SDL_SHIM_DIR="$BUILD_DIR/sdl_compat"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ ! -f "$KLYSTRON_PATH/src/lib/ksnd.c" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libklystrack.so" ]; then return 0; fi
    echo "Building klystrack for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$SDL_SHIM_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/klystrack"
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
typedef struct SDL_Keysym { Uint32 scancode; Uint32 sym; Uint16 mod; Uint32 unused; } SDL_Keysym;
typedef struct SDL_KeyboardEvent { Uint32 type; Uint32 timestamp; Uint32 windowID; Uint8 state; Uint8 repeat; Uint8 padding2; Uint8 padding3; SDL_Keysym keysym; } SDL_KeyboardEvent;
typedef struct SDL_Rect { int x; int y; int w; int h; } SDL_Rect;
typedef struct SDL_Event SDL_Event;
typedef struct SDL_AudioSpec { int freq; Uint16 format; Uint8 channels; Uint8 silence; Uint16 samples; Uint16 padding; Uint32 size; void (*callback)(void *userdata, Uint8 *stream, int len); void *userdata; } SDL_AudioSpec;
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
#endif
EOF
    cat > "$SDL_SHIM_DIR/SDL_endian.h" <<'EOF'
#ifndef SILICONPLAYER_KLYSTRACK_SDL_ENDIAN_H
#define SILICONPLAYER_KLYSTRACK_SDL_ENDIAN_H
#include "SDL.h"
static inline Uint16 SDL_Swap16(Uint16 value) { return (Uint16)((value << 8) | (value >> 8)); }
static inline Uint32 SDL_Swap32(Uint32 value) { return ((value & 0x000000FFu) << 24) | ((value & 0x0000FF00u) << 8) | ((value & 0x00FF0000u) >> 8) | ((value & 0xFF000000u) >> 24); }
#define SDL_SwapLE16(X) ((Uint16)(X))
#define SDL_SwapLE32(X) ((Uint32)(X))
#endif
EOF
    cat > "$SDL_SHIM_DIR/SDL_shim.c" <<'EOF'
#include "SDL.h"
#include <stdlib.h>
#include <pthread.h>
struct SDL_mutex { pthread_mutex_t mutex; };
SDL_mutex *SDL_CreateMutex(void) { SDL_mutex *m = (SDL_mutex *)malloc(sizeof(SDL_mutex)); if (m) { pthread_mutex_init(&m->mutex, NULL); } return m; }
void SDL_DestroyMutex(SDL_mutex *m) { if (m) { pthread_mutex_destroy(&m->mutex); free(m); } }
int SDL_LockMutex(SDL_mutex *m) { if (!m) return -1; return pthread_mutex_lock(&m->mutex); }
int SDL_UnlockMutex(SDL_mutex *m) { if (!m) return -1; return pthread_mutex_unlock(&m->mutex); }
int SDL_OpenAudio(void *desired, void *obtained) { return -1; }
void SDL_CloseAudio(void) {}
void SDL_PauseAudio(int pause_on) {}
EOF
    "$CC" -c "$SDL_SHIM_DIR/SDL_shim.c" -o "$BUILD_DIR/SDL_shim.o" -I"$SDL_SHIM_DIR" -fPIC $DEP_OPT_FLAGS
    local common_flags="-fPIC $DEP_OPT_FLAGS -include math.h -DM_PI=3.14159265358979323846 -DSTANDALONE_COMPILE -DNOSDL_MIXER -DSTEREOOUTPUT -DUSESDLMUTEXES -I$SDL_SHIM_DIR -I$KLYSTRON_PATH/src"
    local src
    for src in "$KLYSTRON_PATH"/src/snd/*.c "$KLYSTRON_PATH"/src/lib/ksnd.c; do
        local obj="$BUILD_DIR/$(basename "$src" .c).o"
        "$CC" -c "$src" -o "$obj" $common_flags
    done
    "$CC" -shared -o "$INSTALL_DIR/lib/libklystrack.so" -Wl,-soname,libklystrack.so "$BUILD_DIR"/*.o
    cp "$KLYSTRON_PATH/src/lib/ksnd.h" "$INSTALL_DIR/include/klystrack/"
}

build_furnace() {
    local PROJECT_PATH="$ABSOLUTE_PATH/furnace"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libfurnace.so" ]; then return 0; fi
    echo "Building furnace for host..."
    cmake --version | head -n 1
    # Upstream only builds the shared engine on Android; everywhere else
    # the same target is the tracker executable. Force the shared branch
    # explicitly: without this the desktop build links an executable and
    # the libfurnace.so lookup below fails. The full-line anchor matches
    # only the target-type branch (other ANDROID guards have a space
    # after "if"). Idempotent via marker; the Android build keeps
    # working because its NDK toolchain already takes the same branch.
    if ! grep -Fq "SILICONPLAYER_FORCE_SHARED_LIBS" "$PROJECT_PATH/CMakeLists.txt"; then
        sed -i "s/^if(ANDROID AND NOT TERMUX)$/if(ANDROID AND NOT TERMUX OR SILICONPLAYER_FORCE_SHARED_LIBS)/" "$PROJECT_PATH/CMakeLists.txt"
    fi
    if ! grep -Fq "SILICONPLAYER_FORCE_SHARED_LIBS" "$PROJECT_PATH/CMakeLists.txt"; then
        echo "Error: furnace shared-library branch patch did not apply."
        return 1
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS -include $ABSOLUTE_PATH/glibc-compat-symver.h" \
        -DCMAKE_CXX_FLAGS="$CXXFLAGS -include $ABSOLUTE_PATH/glibc-compat-symver.h -include climits" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_DISABLE_PRECOMPILE_HEADERS=ON \
        -DBUILD_SHARED_LIBS=ON \
        -DSILICONPLAYER_FORCE_SHARED_LIBS=ON \
        -DBUILD_GUI=OFF \
        -DUSE_SDL2=OFF \
        -DUSE_SNDFILE=ON \
        -DENABLE_PACKAGE_CONFIG=OFF \
        -DINSTALL_PKGCONFIG=OFF \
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
        -DWARNINGS_ARE_ERRORS=OFF \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    # Fail fast when the configure above did not yield the shared engine:
    # compiling 300 objects only to miss libfurnace.so wastes a CI cycle.
    local FURNACE_LINK_DESC=""
    if [ -f "$BUILD_DIR/CMakeFiles/furnace.dir/build.make" ]; then
        FURNACE_LINK_DESC="$(grep -o "Linking CXX [a-z ]*" "$BUILD_DIR/CMakeFiles/furnace.dir/build.make" | sort -u | tr '\n' ' ')"
    elif [ -f "$BUILD_DIR/build.ninja" ]; then
        FURNACE_LINK_DESC="$(grep -o "build libfurnace[^:]*" "$BUILD_DIR/build.ninja" | sort -u | tr '\n' ' ')"
    fi
    if [ -n "$FURNACE_LINK_DESC" ]; then
        echo "furnace target: $FURNACE_LINK_DESC"
        case "$FURNACE_LINK_DESC" in
            *"shared library"*|*"libfurnace.so"*) ;;
            *)
                echo "Error: furnace configured as '$FURNACE_LINK_DESC', expected a shared library."
                return 1
                ;;
        esac
    fi
    cmake --build "$BUILD_DIR" --target furnace -j"$NPROC"
    local BUILT_LIB="$(find "$BUILD_DIR" -type f -name 'libfurnace.so' | head -n 1)"
    if [ -z "$BUILT_LIB" ]; then
        BUILT_LIB="$(find "$BUILD_DIR" -type f -name 'libfurnace.so.*' | head -n 1)"
    fi
    if [ -z "$BUILT_LIB" ] || [ ! -f "$BUILT_LIB" ]; then
        echo "Error: furnace shared library not found after build."
        return 1
    fi
    cp "$BUILT_LIB" "$INSTALL_DIR/lib/libfurnace.so"
    for vendored in fftw/libfftw3 fmt/libfmt libsndfile-modified/libsndfile; do
        if ! cp -d "$BUILD_DIR/extern/${vendored}.so"* "$INSTALL_DIR/lib/"; then
            echo "Error: furnace vendored dep $vendored not found after build."
            return 1
        fi
    done
    mkdir -p "$INSTALL_DIR/include/furnace/engine" "$INSTALL_DIR/include/furnace/audio"
    cp "$PROJECT_PATH/src/"*.h "$INSTALL_DIR/include/furnace/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/engine/"*.h "$INSTALL_DIR/include/furnace/engine/" 2>/dev/null || true
    cp "$PROJECT_PATH/src/audio/"*.h "$INSTALL_DIR/include/furnace/audio/" 2>/dev/null || true
}

build_projectm() {
    local PROJECT_PATH="$ABSOLUTE_PATH/projectm"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libprojectM-4.so" ]; then return 0; fi
    echo "Building projectM for host..."
    # Upstream generated glad/glx.h includes X11 headers even though the
    # CMake build defines GLAD_GLX_NO_X11, breaking X11-less cross builds
    # (aarch64). Swap them for minimal type shims; glx.c already honors
    # the define and never calls into X11 under it.
    if ! grep -Fq "GLAD_GLX_NO_X11" "$PROJECT_PATH/vendor/glad/include/glad/glx.h"; then
        sed -i -e 's|^#include <X11/X.h>$|#ifndef GLAD_GLX_NO_X11\n#include <X11/X.h>\n#include <X11/Xlib.h>\n#include <X11/Xutil.h>\n#else\ntypedef unsigned long XID;\ntypedef unsigned long Pixmap;\ntypedef unsigned long Window;\ntypedef unsigned long Drawable;\ntypedef unsigned long Font;\ntypedef int Bool;\ntypedef struct _XDisplay Display;\ntypedef struct __visualinfo XVisualInfo;\n#endif|' \
               -e '/^#include <X11\/Xlib.h>$/d' -e '/^#include <X11\/Xutil.h>$/d' \
               "$PROJECT_PATH/vendor/glad/include/glad/glx.h"
    fi
    if ! grep -Fq "#ifndef GLAD_GLX_NO_X11" "$PROJECT_PATH/vendor/glad/include/glad/glx.h"; then
        echo "Error: projectm glad glx.h X11 guard patch did not apply."
        return 1
    fi
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS=ON \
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
        local BUILT_LIB="$(find "$BUILD_DIR" -type f -name "libprojectM-4.so" | head -n 1)"
        if [ -n "$BUILT_LIB" ] && [ -f "$BUILT_LIB" ]; then
            cp "$BUILT_LIB" "$INSTALL_DIR/lib/libprojectM-4.so"
        fi
    fi
}

build_dnfamitracker() {
    local PROJECT_PATH="$ABSOLUTE_PATH/dnfamitracker"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libdnfamitracker.a" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" dnfamitracker "$PROJECT_PATH"; then return 0; fi
    echo "Building dnfamitracker for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$INSTALL_DIR/lib" "$INSTALL_DIR/include/dnfamitracker"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_CXX_FLAGS="$CXXFLAGS -Wno-format-security" \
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

# Native builds use the host zlib dev package. Cross toolchains ship no
# compatible libz, so build a throwaway shared copy per arch and link
# against that; target systems provide their own libz at runtime.
ensure_target_zlib() {
    TARGET_ZLIB_ROOT="$INSTALL_DIR"
    local probe_dir
    probe_dir="$(mktemp -d)"
    echo 'int main(void){return 0;}' > "$probe_dir/p.c"
    if "$CC" -fPIC $ARCH_FLAGS "$probe_dir/p.c" -o "$probe_dir/p" -lz >/dev/null 2>&1; then
        rm -rf "$probe_dir"
        return 0
    fi
    rm -rf "$probe_dir"
    local ZLIB_STAGE="$PREBUILT_BASE/.zlib-linkonly-$ARCH"
    TARGET_ZLIB_ROOT="$ZLIB_STAGE"
    if [ -f "$ZLIB_STAGE/lib/libz.so" ] && [ -f "$ZLIB_STAGE/include/zlib.h" ]; then
        return 0
    fi
    echo "No working target libz, building link-only zlib..."
    local ZLIB_VER="1.3.1"
    local ZLIB_URL="https://www.zlib.net/fossils/zlib-${ZLIB_VER}.tar.gz"
    local ZLIB_CACHE="${XDG_CACHE_HOME:-$HOME/.cache}/siliconplayer/zlib-${ZLIB_VER}.tar.gz"
    local ZLIB_SRC="$ZLIB_STAGE/src"
    mkdir -p "$(dirname "$ZLIB_CACHE")"
    if [ ! -f "$ZLIB_CACHE" ]; then
        if command -v curl >/dev/null 2>&1; then
            curl -fsSL -o "$ZLIB_CACHE" "$ZLIB_URL"
        elif command -v wget >/dev/null 2>&1; then
            wget -O "$ZLIB_CACHE" "$ZLIB_URL"
        else
            echo "Error: need curl or wget to fetch zlib for cross builds."
            return 1
        fi
    fi
    rm -rf "$ZLIB_SRC" && mkdir -p "$ZLIB_SRC"
    tar -xzf "$ZLIB_CACHE" -C "$ZLIB_SRC" --strip-components=1
    (
        cd "$ZLIB_SRC"
        CC="$CC" CFLAGS="-fPIC $ARCH_FLAGS $DEP_OPT_FLAGS"             ./configure --prefix="$ZLIB_STAGE" --shared
        make -j"$NPROC"
        make install
    )
    rm -rf "$ZLIB_SRC"
}

build_libupse() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libupse"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libupse.so" ] && \
       [ -f "$INSTALL_DIR/include/upse/upse.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" libupse "$PROJECT_PATH"; then return 0; fi
    echo "Building libupse for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    ensure_target_zlib
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DZLIB_ROOT="$TARGET_ZLIB_ROOT" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
    if [ ! -f "$INSTALL_DIR/lib/libupse.so" ]; then
        echo "Error: libupse shared library not found after build."
        return 1
    fi
    dep_write_source_stamp "$INSTALL_DIR" libupse "$PROJECT_PATH"
}

build_viogsf() {
    local PROJECT_PATH="$ABSOLUTE_PATH/viogsf"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libviogsf.so" ] && \
       [ -f "$INSTALL_DIR/include/viogsf/gsf_loader.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" viogsf "$PROJECT_PATH"; then return 0; fi
    echo "Building viogsf for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    ensure_target_zlib
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DZLIB_ROOT="$TARGET_ZLIB_ROOT" \
        -DCMAKE_INSTALL_PREFIX="$INSTALL_DIR"
    cmake --build "$BUILD_DIR" -j"$NPROC"
    cmake --install "$BUILD_DIR"
    if [ ! -f "$INSTALL_DIR/lib/libviogsf.so" ]; then
        echo "Error: viogsf shared library not found after build."
        return 1
    fi
    dep_write_source_stamp "$INSTALL_DIR" viogsf "$PROJECT_PATH"
}

build_nezplugpp() {
    local PROJECT_PATH="$ABSOLUTE_PATH/nezplugpp"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libnezplugpp.so" ] && \
       [ -f "$INSTALL_DIR/include/nezplugpp/nezplug.h" ] && \
       dep_source_stamp_matches "$INSTALL_DIR" nezplugpp "$PROJECT_PATH"; then return 0; fi
    echo "Building nezplugpp for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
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

build_libmysofa() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libmysofa"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libmysofa.so" ] && \
       [ -f "$INSTALL_DIR/include/mysofa.h" ]; then return 0; fi
    echo "Building libmysofa for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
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

build_libspatialaudio() {
    local PROJECT_PATH="$ABSOLUTE_PATH/libspatialaudio"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    local MYSOFA_LIB="$INSTALL_DIR/lib/libmysofa.so"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ ! -f "$MYSOFA_LIB" ]; then
        echo "Error: libmysofa missing at $MYSOFA_LIB (build libmysofa first)."
        return 1
    fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$INSTALL_DIR/lib/libspatialaudio.so" ] && \
       [ -f "$INSTALL_DIR/include/spatialaudio/SpeakersBinauralizer.h" ]; then return 0; fi
    echo "Building libspatialaudio for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_CXX_FLAGS="$CXXFLAGS" \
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

build_pffft() {
    local PROJECT_PATH="$ABSOLUTE_PATH/pffft"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    local PFFFT_DIR="$INSTALL_DIR/pffft"
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    if [ "$FORCE_CLEAN" -ne 1 ] && [ -f "$PFFFT_DIR/lib/libpffft.a" ] && \
       [ -f "$PFFFT_DIR/include/pffft.h" ]; then return 0; fi
    echo "Building pffft for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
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

build_steamaudio() {
    local PROJECT_PATH="$ABSOLUTE_PATH/steam-audio"
    local BUILD_DIR="$PROJECT_PATH/build_desktop_${ARCH}"
    local PFFFT_DIR="$INSTALL_DIR/pffft"
    local FLATC="$ABSOLUTE_PATH/flatbuffers/build_host/flatc"
    local MYSOFA_LIB="$INSTALL_DIR/lib/libmysofa.so"
    local EXTRA_CXX_FLAGS=""
    local ZLIB_INCLUDE_DIR="/usr/include"
    if command -v pkg-config >/dev/null 2>&1; then
        local pkg_zlib_include
        pkg_zlib_include="$(pkg-config --cflags-only-I zlib 2>/dev/null | tr ' ' '\n' | sed -n 's/^-I//p' | head -n 1)"
        if [ -n "$pkg_zlib_include" ]; then
            ZLIB_INCLUDE_DIR="$pkg_zlib_include"
        fi
    fi
    if [ ! -d "$PROJECT_PATH" ]; then return 0; fi
    case "$CXX" in
        *clang*) EXTRA_CXX_FLAGS="-fdelayed-template-parsing" ;;
    esac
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
       [ -f "$INSTALL_DIR/include/phonon/phonon.h" ]; then return 0; fi
    echo "Building steam-audio for host..."
    rm -rf "$BUILD_DIR" && mkdir -p "$BUILD_DIR" "$INSTALL_DIR/include/phonon"
    cmake $CMAKE_COMMON_FLAGS -S "$PROJECT_PATH/core" -B "$BUILD_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_CXX_FLAGS="$CXXFLAGS $EXTRA_CXX_FLAGS" \
        -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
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
        -DZLIB_INCLUDE_DIR="$ZLIB_INCLUDE_DIR" \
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

# Run build targets
for ARCH in "${TARGET_ARCHES[@]}"; do
    configure_desktop_toolchain "$ARCH"

    echo "========================================"
    echo "SiliconPlayer Desktop Dependency Build ($ARCH)"
    echo "Target: $TARGET_LIB"
    echo "Install prefix: $INSTALL_DIR"
    echo "========================================"

    if [ "$FORCE_CLEAN" -eq 1 ]; then
        clean_target_artifacts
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

    if target_has_lib "libsoxr"; then build_libsoxr; fi
    if target_has_lib "mbedtls"; then build_mbedtls; fi
    if target_has_lib "ffmpeg"; then build_ffmpeg; fi
    if target_has_lib "libopenmpt"; then build_libopenmpt; fi
    if target_has_lib "libxmp"; then build_libxmp; fi
    if target_has_lib "libayfly"; then build_ayfly; fi
    if target_has_lib "ufmod"; then build_ufmod; fi
    if target_has_lib "libvgm"; then build_libvgm; fi
    if target_has_lib "libgme"; then build_libgme; fi
    if target_has_lib "libresid"; then build_libresid; fi
    if target_has_lib "libresidfp"; then build_libresidfp; fi
    if target_has_lib "libsidplayfp"; then build_libsidplayfp; fi
    if target_has_lib "crsid"; then build_crsid; fi
    if target_has_lib "lazyusf2"; then build_lazyusf2; fi
    if target_has_lib "psflib"; then build_psflib; fi
    if target_has_lib "vio2sf"; then build_vio2sf; fi
    if target_has_lib "fluidsynth"; then build_fluidsynth; fi
    if target_has_lib "sc68"; then build_sc68; fi
    if target_has_lib "libbinio"; then build_libbinio; fi
    if target_has_lib "adplug"; then build_adplug; fi
    if target_has_lib "libzakalwe"; then build_libzakalwe; fi
    if target_has_lib "bencodetools"; then build_bencodetools; fi
    if target_has_lib "uade"; then build_uade; fi
    if target_has_lib "hivelytracker"; then build_hivelytracker; fi
    if target_has_lib "klystrack"; then build_klystrack; fi
    if target_has_lib "furnace"; then build_furnace; fi
    if target_has_lib "projectm"; then build_projectm; fi
    if target_has_lib "dnfamitracker"; then build_dnfamitracker; fi
    if target_has_lib "libupse"; then build_libupse; fi
    if target_has_lib "viogsf"; then build_viogsf; fi
    if target_has_lib "nezplugpp"; then build_nezplugpp; fi
    if target_has_lib "libmysofa"; then build_libmysofa; fi
    if target_has_lib "libspatialaudio"; then build_libspatialaudio; fi
    if target_has_lib "pffft"; then build_pffft; fi
    if target_has_lib "steamaudio"; then build_steamaudio; fi

    verify_desktop_rpaths "$INSTALL_DIR"

    echo "========================================"
    echo "Desktop Dependency Build Complete for $ARCH!"
    echo "Installed to: $INSTALL_DIR"
    echo "========================================"
done
