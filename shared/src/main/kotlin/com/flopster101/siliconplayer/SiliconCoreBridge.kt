package com.flopster101.siliconplayer

/**
 * Thin JNI bridge to the Rust `silicon_core` library.
 *
 * Phase 0 only exposes version/health checks; real store and playback APIs
 * will be added here as modules move to Rust.
 */
object SiliconCoreBridge {
    init {
        System.loadLibrary("silicon_core")
        nativeInitJvm()
    }

    @JvmStatic
    private external fun nativeInitJvm()

    @JvmStatic
    external fun coreVersion(): String

    @JvmStatic
    external fun healthCheck(): String
}
