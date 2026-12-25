//! JSON dispatcher for the versioned System API.
//! Only explicitly implemented actions are accepted.

use serde_json::{json, Value};

use crate::API_MAJOR;

const MAX_REQUEST_BYTES: usize = 1024 * 1024;
const MAX_RESPONSE_BYTES: usize = 2 * 1024 * 1024;
const MAX_REQUEST_ID_BYTES: usize = 128;
const MAX_ACTION_BYTES: usize = 96;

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
    fn rejects_invalid_json() {
        let response = dispatch_json("{");
        assert!(response.contains("INVALID_JSON"));
    }
}
