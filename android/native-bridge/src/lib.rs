//! Android JNI exports for the ASTRAVA System API.
//! This crate is a thin platform adapter; business rules stay in launcher_core.

use astrava_launcher_core::{dispatch::{dispatch_json, dispatch_json_with_storage}, API_MAJOR};
use astrava_storage_core::SqliteStore;
use jni::{
    objects::{JObject, JString},
    sys::{jint, jstring},
    JNIEnv,
};
use std::{
    panic::{catch_unwind, AssertUnwindSafe},
    ptr,
    sync::{Mutex, OnceLock},
};

const JNI_ERROR: &str = r#"{"request_id":"unknown","api_major":1,"status":"error","error":{"code":"JNI_BRIDGE_ERROR","message":"Native bridge could not process the request.","retryable":false}}"#;
const STORAGE_NOT_READY: &str = r#"{"request_id":"unknown","api_major":1,"status":"error","error":{"code":"STORAGE_NOT_INITIALIZED","message":"Initialize the local database before using persistent actions.","retryable":false}}"#;

static STORE: OnceLock<Mutex<Option<SqliteStore>>> = OnceLock::new();

fn store_slot() -> &'static Mutex<Option<SqliteStore>> {
    STORE.get_or_init(|| Mutex::new(None))
}

fn java_string(env: &mut JNIEnv, value: &JString) -> Result<String, String> {
    env.get_string(value)
        .map(|value| value.into())
        .map_err(|_| "Unable to read Java string.".to_owned())
}

fn to_java_string(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(output) => output.into_raw(),
        Err(_) => ptr::null_mut(),
    }
}

/// Matches NativeBridge.nativeGetApiVersion().
#[no_mangle]
pub extern "system" fn Java_dev_astrava_bridge_NativeBridge_nativeGetApiVersion(
    _env: JNIEnv,
    _receiver: JObject,
) -> jint {
    API_MAJOR as jint
}

/// Matches NativeBridge.nativeInitialize(String).
#[no_mangle]
pub extern "system" fn Java_dev_astrava_bridge_NativeBridge_nativeInitialize(
    mut env: JNIEnv,
    _receiver: JObject,
    database_path: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path = match java_string(&mut env, &database_path) {
            Ok(path) if !path.trim().is_empty() => path,
            _ => return r#"{"status":"error","error":{"code":"INVALID_DATABASE_PATH","message":"A valid private database path is required."}}"#.to_owned(),
        };

        match SqliteStore::open(path) {
            Ok(store) => match store_slot().lock() {
                Ok(mut guard) => {
                    *guard = Some(store);
                    r#"{"status":"ok","data":{"storage":"ready","schema_version":1}}"#.to_owned()
                }
                Err(_) => r#"{"status":"error","error":{"code":"STORAGE_LOCK_FAILED","message":"Unable to initialize local storage."}}"#.to_owned(),
            },
            Err(_) => r#"{"status":"error","error":{"code":"STORAGE_OPEN_FAILED","message":"Unable to open the local database."}}"#.to_owned(),
        }
    }));

    to_java_string(&mut env, result.unwrap_or_else(|_| JNI_ERROR.to_owned()))
}

/// Matches NativeBridge.nativeDispatch(String).
#[no_mangle]
pub extern "system" fn Java_dev_astrava_bridge_NativeBridge_nativeDispatch(
    mut env: JNIEnv,
    _receiver: JObject,
    request_json: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let request = match java_string(&mut env, &request_json) {
            Ok(value) if !value.is_empty() => value,
            _ => return dispatch_json(""),
        };

        let uses_storage = serde_json::from_str::<serde_json::Value>(&request)
            .ok()
            .and_then(|value| value.get("action").and_then(serde_json::Value::as_str).map(str::to_owned))
            .map(|action| {
                action == "system.status"
                    || action.starts_with("profile.")
                    || action.starts_with("resource.")
                    || action.starts_with("project.")
            })
            .unwrap_or(false);

        if !uses_storage {
            return dispatch_json(&request);
        }

        match store_slot().lock() {
            Ok(mut guard) => match guard.as_mut() {
                Some(store) => dispatch_json_with_storage(&request, store),
                None => STORAGE_NOT_READY.to_owned(),
            },
            Err(_) => JNI_ERROR.to_owned(),
        }
    }));

    to_java_string(&mut env, result.unwrap_or_else(|_| JNI_ERROR.to_owned()))
}
