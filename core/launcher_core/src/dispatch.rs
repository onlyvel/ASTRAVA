//! JSON dispatcher for the versioned System API.
//! Only explicitly implemented actions are accepted.

use serde_json::{json, Value};

use crate::API_MAJOR;

const MAX_REQUEST_BYTES: usize = 1024 * 1024;
const MAX_RESPONSE_BYTES: usize = 2 * 1024 * 1024;
const MAX_REQUEST_ID_BYTES: usize = 128;
const MAX_ACTION_BYTES: usize = 96;

/// Dispatches profile actions using the application's already-open local database.
/// Non-profile actions continue through the stateless dispatcher.
pub fn dispatch_json_with_storage(input: &str, store: &mut astrava_storage_core::SqliteStore) -> String {
    let request: Value = match serde_json::from_str(input) {
        Ok(value) => value,
        Err(_) => return dispatch_json(input),
    };
    let action = request.get("action").and_then(Value::as_str).unwrap_or("");
    if !action.starts_with("profile.") {
        return dispatch_json(input);
    }

    // Reuse the stateless dispatcher as the canonical envelope validator. Its
    // NOT_IMPLEMENTED response is expected for profile actions at this stage.
    let validation = dispatch_json(input);
    if let Ok(value) = serde_json::from_str::<Value>(&validation) {
        let code = value.get("error").and_then(|error| error.get("code")).and_then(Value::as_str);
        if code != Some("NOT_IMPLEMENTED") {
            return validation;
        }
    }

    let request_id = request.get("request_id").and_then(Value::as_str).unwrap_or("unknown");
    let payload = request.get("payload").cloned().unwrap_or(Value::Null);
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|duration| duration.as_secs())
        .unwrap_or(0);
    let mut profiles = astrava_profile_system::ProfileManager::new(store);

    let result: Result<Value, (String, String)> = (|| {
        match action {
            "profile.list" => {
                let items = profiles.list().map_err(profile_error)?;
                Ok(json!({ "profiles": items }))
            }
            "profile.create" => {
                let name = payload.get("name").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile name is required.".into()))?;
                let description = payload.get("description").and_then(Value::as_str).unwrap_or("");
                let settings = payload.get("settings").cloned().unwrap_or_else(|| json!({}));
                let item = profiles.create(name, description, settings, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.get" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let item = profiles.get(id).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.rename" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let name = payload.get("name").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "New profile name is required.".into()))?;
                let item = profiles.rename(id, name, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.update_settings" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let settings = payload.get("settings").cloned().ok_or_else(|| ("INVALID_PAYLOAD".into(), "Settings are required.".into()))?;
                let item = profiles.update_settings(id, settings, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.delete" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                profiles.delete(id).map_err(profile_error)?;
                Ok(json!({ "deleted": true, "id": id }))
            }
            "profile.switch" => Err(("NOT_IMPLEMENTED".into(), "Profile switching requires platform settings adapters and is not available yet.".into())),
            _ => Err(("NOT_IMPLEMENTED".into(), "This profile action is not implemented.".into())),
        }
    })();

    match result {
        Ok(data) => serde_json::to_string(&json!({
            "request_id": request_id, "api_major": API_MAJOR, "status": "ok", "data": data
        })).unwrap_or_else(|_| error_response(request_id, "INTERNAL_ERROR", "Unable to encode response.", true)),
        Err((code, message)) => error_response(request_id, &code, &message, false),
    }
}

fn profile_error(error: astrava_profile_system::ProfileError) -> (String, String) {
    use astrava_profile_system::ProfileError;
    match error {
        ProfileError::NotFound => ("PROFILE_NOT_FOUND".into(), "Profile does not exist.".into()),
        ProfileError::InvalidName => ("INVALID_PROFILE_NAME".into(), "Profile name must contain 1–64 characters.".into()),
        ProfileError::DescriptionTooLong => ("PROFILE_DESCRIPTION_TOO_LONG".into(), "Profile description exceeds 240 characters.".into()),
        ProfileError::LimitReached => ("PROFILE_LIMIT_REACHED".into(), "Maximum profile count reached.".into()),
        ProfileError::InvalidData => ("INVALID_PROFILE_DATA".into(), "Profile data or ID is invalid.".into()),
        ProfileError::Storage(_) => ("STORAGE_ERROR".into(), "Local profile storage operation failed.".into()),
    }
}

fn error_response(request_id: &str, code: &str, message: &str, retryable: bool) -> String {
    let safe_request_id = if request_id.is_empty() { "unknown" } else { request_id };
    let value = json!({
        "request_id": safe_request_id,
        "api_major": API_MAJOR,
        "status": "error",
        "error": {
            "code": code,
            "message": message,
            "retryable": retryable
        }
    });
    serde_json::to_string(&value).unwrap_or_else(|_| "{}".to_owned())
}

/// Dispatch one JSON request and return a JSON response.
///
/// This initial implementation intentionally exposes only system.info and
/// system.status. Other planned actions return NOT_IMPLEMENTED until their
/// backing subsystems are ready.
pub fn dispatch_json(input: &str) -> String {
    if input.len() > MAX_REQUEST_BYTES {
        return error_response("", "REQUEST_TOO_LARGE", "Request exceeds the size limit.", false);
    }

    let request: Value = match serde_json::from_str(input) {
        Ok(value) => value,
        Err(_) => return error_response("", "INVALID_JSON", "Request is not valid JSON.", false),
    };

    let request_id = request
        .get("request_id")
        .and_then(Value::as_str)
        .unwrap_or("");

    if request_id.is_empty() || request_id.len() > MAX_REQUEST_ID_BYTES {
        return error_response("", "INVALID_ENVELOPE", "Request ID is missing or invalid.", false);
    }

    let api_major = request.get("api_major").and_then(Value::as_u64);
    if api_major != Some(API_MAJOR as u64) {
        return error_response(request_id, "API_VERSION_UNSUPPORTED", "Unsupported System API version.", false);
    }

    let action = match request.get("action").and_then(Value::as_str) {
        Some(value) if !value.is_empty() && value.len() <= MAX_ACTION_BYTES => value,
        _ => return error_response(request_id, "INVALID_ENVELOPE", "Action is missing or invalid.", false),
    };

    if !request.get("payload").map(Value::is_object).unwrap_or(false) {
        return error_response(request_id, "INVALID_ENVELOPE", "Payload must be a JSON object.", false);
    }

    let response = match action {
        "system.info" => json!({
            "request_id": request_id,
            "api_major": API_MAJOR,
            "status": "ok",
            "data": {
                "product": "ASTRAVA",
                "core_version": env!("CARGO_PKG_VERSION"),
                "api_major": API_MAJOR,
                "stage": "early_development"
            }
        }),
        "system.status" => json!({
            "request_id": request_id,
            "api_major": API_MAJOR,
            "status": "ok",
            "data": {
                "core": "available",
                "database": "not_connected",
                "network": "not_checked"
            }
        }),
        _ => json!({
            "request_id": request_id,
            "api_major": API_MAJOR,
            "status": "error",
            "error": {
                "code": "NOT_IMPLEMENTED",
                "message": "This action is planned but not implemented yet.",
                "retryable": false
            }
        }),
    };

    let encoded = serde_json::to_string(&response).unwrap_or_else(|_| {
        error_response(request_id, "INTERNAL_ERROR", "Unable to encode response.", true)
    });

    if encoded.len() > MAX_RESPONSE_BYTES {
        return error_response(request_id, "INTERNAL_ERROR", "Response exceeded the size limit.", true);
    }

    encoded
}

#[cfg(test)]
mod tests {
    use super::dispatch_json;

    #[test]
    fn returns_system_info() {
        let response = dispatch_json(r#"{"request_id":"test-1","api_major":1,"action":"system.info","payload":{}}"#);
        assert!(response.contains("\"status\":\"ok\""));
        assert!(response.contains("ASTRAVA"));
    }

    #[test]
    fn rejects_unknown_action() {
        let response = dispatch_json(r#"{"request_id":"test-2","api_major":1,"action":"unknown.action","payload":{}}"#);
        assert!(response.contains("NOT_IMPLEMENTED"));
    }


    #[test]
    fn profile_create_and_list_use_local_storage() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let created = super::dispatch_json_with_storage(
            r#"{"request_id":"p-1","api_major":1,"action":"profile.create","payload":{"name":"Survival","description":"Main","settings":{"performance":"lite"}}}"#,
            &mut store,
        );
        assert!(created.contains("\"status\":\"ok\""));
        assert!(created.contains("Survival"));

        let listed = super::dispatch_json_with_storage(
            r#"{"request_id":"p-2","api_major":1,"action":"profile.list","payload":{}}"#,
            &mut store,
        );
        assert!(listed.contains("Survival"));
    }

    #[test]
    fn profile_actions_reject_invalid_api_envelopes() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let response = super::dispatch_json_with_storage(
            r#"{"request_id":"bad","api_major":99,"action":"profile.list","payload":{}}"#,
            &mut store,
        );
        assert!(response.contains("API_VERSION_UNSUPPORTED"));
    }

    #[test]
    fn rejects_invalid_json() {
        let response = dispatch_json("{");
        assert!(response.contains("INVALID_JSON"));
    }
}
