//! Android JNI edge for `silicon_core`.
//!
//! Keep this crate a thin shim: all logic belongs in `silicon_core`.

use jni::objects::JClass;
use jni::sys::jstring;
use jni::{JNIEnv, JavaVM};

use std::sync::OnceLock;

static CACHED_JVM: OnceLock<JavaVM> = OnceLock::new();

/// Called once from Kotlin (`SiliconCoreBridge.init`) to retain the JVM handle
/// for future callbacks from Rust worker threads.
#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_nativeInitJvm<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) {
    if let Ok(vm) = env.get_java_vm() {
        let _ = CACHED_JVM.set(vm);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_coreVersion<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    new_jstring(env, silicon_core::version())
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_healthCheck<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    new_jstring(env, &silicon_core::health_check())
}

fn new_jstring(env: JNIEnv<'_>, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut::<jni::sys::_jobject>(),
    }
}
