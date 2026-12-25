//! Android JNI exports for the ASTRAVA System API.
//! Keep this crate as a thin adapter; business logic belongs in launcher_core.

use astrava_launcher_core::{dispatch::dispatch_json, API_MAJOR};
use jni::{
    objects::{JObject, JString},
    sys::{jint, jstring},
    JNIEnv,
};
use std::panic::{catch_unwind, AssertUnwindSafe};

const JNI_ERROR: &str = r#"{"request_id":"unknown","api_major":1,"status":"error","error":{"code":"JNI_BRIDGE_ERROR","message":"Native bridge could not process the request.","retryable":false}}"#;

/// Matches NativeBridge.nativeGetApiVersion().
#[no_mangle]
pub extern "system" fn Java_dev_astrava_bridge_NativeBridge_nativeGetApiVersion(
    _env: JNIEnv,
    _receiver: JObject,
) -> jint {
    API_MAJOR as jint
}

/// Matches NativeBridge.nativeDispatch(String).
#[no_mangle]
pub extern "system" fn Java_dev_astrava_bridge_NativeBridge_nativeDispatch(
    mut env: JNIEnv,
    _receiver: JObject,
    request_json: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let request: String = env
            .get_string(&request_json)
            .map(|value| value.into())
            .unwrap_or_default();

        if request.is_empty() {
            r#"{"request_id":"unknown","api_major":1,"status":"error","error":{"code":"INVALID_JSON","message":"Request is empty or could not be read.","retryable":false}}"#.to_owned()
        } else {
            dispatch_json(&request)
        }
    }));

    let response = result.unwrap_or_else(|_| JNI_ERROR.to_owned());
    match env.new_string(response) {
        Ok(output) => output.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
