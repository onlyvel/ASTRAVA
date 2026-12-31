//! JSON dispatcher for the versioned System API.
//! Only explicitly implemented actions are accepted.

use serde_json::{json, Value};

use crate::API_MAJOR;

const MAX_REQUEST_BYTES: usize = 1024 * 1024;
const MAX_RESPONSE_BYTES: usize = 2 * 1024 * 1024;
const MAX_REQUEST_ID_BYTES: usize = 128;
const MAX_ACTION_BYTES: usize = 96;

/// True for the actions that read or write the local database.
pub fn uses_storage(action: &str) -> bool {
    action == "system.status"
        || ["profile.", "resource.", "project.", "creator.project.", "world."]
            .iter()
            .any(|prefix| action.starts_with(prefix))
}

/// Dispatches profile actions using the application's already-open local database.
/// Non-profile actions continue through the stateless dispatcher.
pub fn dispatch_json_with_storage(input: &str, store: &mut astrava_storage_core::SqliteStore) -> String {
    let request: Value = match serde_json::from_str(input) {
        Ok(value) => value,
        Err(_) => return dispatch_json(input),
    };
    let action = request.get("action").and_then(Value::as_str).unwrap_or("");
    if !uses_storage(action) {
        return dispatch_json(input);
    }

    // system.status is storage-aware: validate the request with the canonical
    // envelope handler, then report the live connection owned by this store.
    if action == "system.status" {
        let validation = dispatch_json(input);
        let validated: Value = match serde_json::from_str(&validation) {
            Ok(value) => value,
            Err(_) => return validation,
        };
        if validated.get("status").and_then(Value::as_str) != Some("ok") {
            return validation;
        }
        return match store.schema_version() {
            Ok(schema_version) => serde_json::to_string(&json!({
                "request_id": request.get("request_id").and_then(Value::as_str).unwrap_or("unknown"),
                "api_major": API_MAJOR,
                "status": "ok",
                "data": {
                    "core": "available",
                    "database": "connected",
                    "database_schema_version": schema_version,
                    "network": "not_checked"
                }
            })).unwrap_or_else(|_| error_response(
                request.get("request_id").and_then(Value::as_str).unwrap_or("unknown"),
                "INTERNAL_ERROR",
                "Unable to encode response.",
                true
            )),
            Err(_) => error_response(
                request.get("request_id").and_then(Value::as_str).unwrap_or("unknown"),
                "STORAGE_ERROR",
                "Unable to read local database status.",
                true
            ),
        };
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
    let result: Result<Value, (String, String)> = (|| {
        match action {
            "project.list" => {
                let items = astrava_project_system::ProjectManager::new(store).list().map_err(project_error)?;
                Ok(json!({ "projects": items }))
            }
            "project.create" => {
                let name = payload.get("name").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project name is required.".into()))?;
                let description = payload.get("description").and_then(Value::as_str).unwrap_or("");
                let project = astrava_project_system::ProjectManager::new(store).create(name, description, now).map_err(project_error)?;
                Ok(json!({ "project": project }))
            }
            "project.get" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                let project = astrava_project_system::ProjectManager::new(store).get(id).map_err(project_error)?;
                Ok(json!({ "project": project }))
            }
            "project.rename" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                let name = payload.get("name").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "New project name is required.".into()))?;
                let project = astrava_project_system::ProjectManager::new(store).rename(id, name, now).map_err(project_error)?;
                Ok(json!({ "project": project }))
            }
            "project.open" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                let session = astrava_project_system::ProjectManager::new(store).open(id, now).map_err(project_error)?;
                Ok(json!({ "session": session }))
            }
            "project.active" => {
                let session = astrava_project_system::ProjectManager::new(store).active().map_err(project_error)?;
                Ok(json!({ "session": session }))
            }
            "project.close" => {
                let session = astrava_project_system::ProjectManager::new(store).close().map_err(project_error)?;
                Ok(json!({ "session": session }))
            }
            "project.delete" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                astrava_project_system::ProjectManager::new(store).delete(id).map_err(project_error)?;
                Ok(json!({ "deleted": true, "id": id }))
            }
            "creator.project.list" => {
                let items = astrava_project_system::publishing::CreatorProjectManager::new(store).list().map_err(creator_project_error)?;
                Ok(json!({ "projects": items }))
            }
            "creator.project.create" => {
                let tags = payload.get("tags").and_then(Value::as_array).map(|items| {
                    items.iter().filter_map(Value::as_str).map(str::to_owned).collect::<Vec<_>>()
                }).unwrap_or_default();
                let item = astrava_project_system::publishing::CreatorProjectManager::new(store)
                    .create(required_payload_text(&payload, "name")?, required_payload_text(&payload, "summary")?, required_payload_text(&payload, "description")?,
                        payload.get("icon_url").and_then(Value::as_str), required_payload_text(&payload, "repository_url")?, required_payload_text(&payload, "category")?,
                        tags, now).map_err(creator_project_error)?;
                Ok(json!({ "project": item }))
            }
            "creator.project.get" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                let item = astrava_project_system::publishing::CreatorProjectManager::new(store)
                    .get(id).map_err(creator_project_error)?;
                Ok(json!({ "project": item }))
            }
            "creator.project.update" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                let tags = payload.get("tags").and_then(Value::as_array).map(|items| {
                    items.iter().filter_map(Value::as_str).map(str::to_owned).collect::<Vec<_>>()
                }).unwrap_or_default();
                let item = astrava_project_system::publishing::CreatorProjectManager::new(store)
                    .update(id, required_payload_text(&payload, "name")?, required_payload_text(&payload, "summary")?, required_payload_text(&payload, "description")?,
                        payload.get("icon_url").and_then(Value::as_str), required_payload_text(&payload, "repository_url")?, required_payload_text(&payload, "category")?,
                        tags, now).map_err(creator_project_error)?;
                Ok(json!({ "project": item }))
            }
            "creator.project.delete" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Project ID is required.".into()))?;
                astrava_project_system::publishing::CreatorProjectManager::new(store)
                    .delete(id).map_err(creator_project_error)?;
                Ok(json!({ "deleted": true, "id": id }))
            }
            "resource.list" => {
                let items = astrava_resource_manager::ResourceManager::new(store).list().map_err(resource_error)?;
                Ok(json!({ "resources": items }))
            }
            "resource.validate" => {
                let manifest = payload.get("manifest_json").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "manifest_json is required.".into()))?;
                let validation = astrava_resource_manager::validate_manifest(manifest);
                Ok(json!({ "validation": validation }))
            }
            "resource.import" => {
                let manifest = payload.get("manifest_json").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "manifest_json is required.".into()))?;
                let text = |key: &str| payload.get(key).and_then(Value::as_str).map(str::to_owned);
                let details = astrava_resource_manager::ImportDetails {
                    source_uri: text("source_uri"),
                    display_name: text("display_name"),
                    display_description: text("display_description"),
                    size_bytes: payload.get("size_bytes").and_then(Value::as_u64).unwrap_or(0),
                };
                let outcome = astrava_resource_manager::ResourceManager::new(store).import(manifest, details, now).map_err(resource_error)?;
                Ok(json!({ "resource": outcome.resource, "replaced": outcome.replaced }))
            }
            "resource.rename" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Resource ID is required.".into()))?;
                let name = payload.get("name").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "New pack name is required.".into()))?;
                let item = astrava_resource_manager::ResourceManager::new(store).rename(id, name).map_err(resource_error)?;
                Ok(json!({ "resource": item }))
            }
            "resource.enable" | "resource.disable" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Resource ID is required.".into()))?;
                let item = astrava_resource_manager::ResourceManager::new(store).set_enabled(id, action == "resource.enable").map_err(resource_error)?;
                Ok(json!({ "resource": item }))
            }
            "resource.remove" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Resource ID is required.".into()))?;
                astrava_resource_manager::ResourceManager::new(store).remove(id).map_err(resource_error)?;
                Ok(json!({ "deleted": true, "id": id }))
            }
            "resource.dependencies" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "Resource ID is required.".into()))?;
                let issues = astrava_resource_manager::ResourceManager::new(store).check_dependencies(id).map_err(resource_error)?;
                Ok(json!({ "issues": issues }))
            }
            "resource.compatibility" => {
                let game = payload.get("game_version").and_then(Value::as_str)
                    .and_then(astrava_resource_manager::parse_game_version);
                let packs = astrava_resource_manager::ResourceManager::new(store).assess(game).map_err(resource_error)?;
                Ok(json!({ "packs": packs }))
            }
            "world.list" => {
                let items = astrava_world_system::WorldManager::new(store).list().map_err(world_error)?;
                Ok(json!({ "worlds": items }))
            }
            "world.add" => {
                let details: astrava_world_system::WorldDetails = serde_json::from_value(payload.clone())
                    .map_err(|_| ("INVALID_PAYLOAD".into(), "World details are invalid.".into()))?;
                let world = astrava_world_system::WorldManager::new(store).add(details, now).map_err(world_error)?;
                Ok(json!({ "world": world }))
            }
            "world.rename" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "World ID is required.".into()))?;
                let name = payload.get("name").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "New world name is required.".into()))?;
                let world = astrava_world_system::WorldManager::new(store).rename(id, name).map_err(world_error)?;
                Ok(json!({ "world": world }))
            }
            "world.remove" => {
                let id = payload.get("id").and_then(Value::as_str)
                    .ok_or_else(|| ("INVALID_PAYLOAD".into(), "World ID is required.".into()))?;
                astrava_world_system::WorldManager::new(store).remove(id).map_err(world_error)?;
                Ok(json!({ "deleted": true, "id": id }))
            }
            "profile.list" => {
                let items = astrava_profile_system::ProfileManager::new(store).list().map_err(profile_error)?;
                Ok(json!({ "profiles": items }))
            }
            "profile.create" => {
                let name = payload.get("name").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile name is required.".into()))?;
                let description = payload.get("description").and_then(Value::as_str).unwrap_or("");
                let settings = payload.get("settings").cloned().unwrap_or_else(|| json!({}));
                let item = astrava_profile_system::ProfileManager::new(store).create(name, description, settings, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.get" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let item = astrava_profile_system::ProfileManager::new(store).get(id).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.rename" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let name = payload.get("name").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "New profile name is required.".into()))?;
                let item = astrava_profile_system::ProfileManager::new(store).rename(id, name, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.update_settings" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                let settings = payload.get("settings").cloned().ok_or_else(|| ("INVALID_PAYLOAD".into(), "Settings are required.".into()))?;
                let item = astrava_profile_system::ProfileManager::new(store).update_settings(id, settings, now).map_err(profile_error)?;
                Ok(json!({ "profile": item }))
            }
            "profile.delete" => {
                let id = payload.get("id").and_then(Value::as_str).ok_or_else(|| ("INVALID_PAYLOAD".into(), "Profile ID is required.".into()))?;
                astrava_profile_system::ProfileManager::new(store).delete(id).map_err(profile_error)?;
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

fn required_payload_text<'a>(payload: &'a Value, key: &str) -> Result<&'a str, (String, String)> {
    payload.get(key).and_then(Value::as_str)
        .ok_or_else(|| ("INVALID_PAYLOAD".into(), format!("{key} is required.")))
}

fn creator_project_error(error: astrava_project_system::publishing::CreatorProjectError) -> (String, String) {
    use astrava_project_system::publishing::CreatorProjectError;
    match error {
        CreatorProjectError::Storage(_) => ("STORAGE_ERROR".into(), "Local creator project storage operation failed.".into()),
        CreatorProjectError::InvalidName => ("INVALID_PROJECT_NAME".into(), "Project name must contain 1–80 characters.".into()),
        CreatorProjectError::InvalidSummary => ("INVALID_PROJECT_SUMMARY".into(), "Project summary must contain 1–160 characters.".into()),
        CreatorProjectError::DescriptionTooLong => ("PROJECT_DESCRIPTION_TOO_LONG".into(), "Project description exceeds 10,000 characters.".into()),
        CreatorProjectError::InvalidRepository => ("INVALID_GITHUB_REPOSITORY".into(), "Use a repository URL such as https://github.com/owner/repository.".into()),
        CreatorProjectError::InvalidIconUrl => ("INVALID_PROJECT_ICON_URL".into(), "Project icon URL must use HTTPS.".into()),
        CreatorProjectError::InvalidCategory => ("INVALID_PROJECT_CATEGORY".into(), "Project category must contain 1–32 characters.".into()),
        CreatorProjectError::InvalidTags => ("INVALID_PROJECT_TAGS".into(), "Project tags are invalid or exceed the limit.".into()),
        CreatorProjectError::NotFound => ("CREATOR_PROJECT_NOT_FOUND".into(), "Creator project does not exist.".into()),
        CreatorProjectError::LimitReached => ("CREATOR_PROJECT_LIMIT_REACHED".into(), "Maximum creator project count reached.".into()),
        CreatorProjectError::InvalidId => ("INVALID_CREATOR_PROJECT_ID".into(), "Creator project ID is invalid.".into()),
    }
}

fn project_error(error: astrava_project_system::ProjectError) -> (String, String) {
    use astrava_project_system::ProjectError;
    match error {
        ProjectError::Storage(_) => ("STORAGE_ERROR".into(), "Local project storage operation failed.".into()),
        ProjectError::InvalidName => ("INVALID_PROJECT_NAME".into(), "Project name must contain 1–80 characters.".into()),
        ProjectError::DescriptionTooLong => ("PROJECT_DESCRIPTION_TOO_LONG".into(), "Project description exceeds 500 characters.".into()),
        ProjectError::NotFound => ("PROJECT_NOT_FOUND".into(), "Project does not exist.".into()),
        ProjectError::LimitReached => ("PROJECT_LIMIT_REACHED".into(), "Maximum project count reached.".into()),
        ProjectError::InvalidData => ("INVALID_PROJECT_DATA".into(), "Project ID or stored data is invalid.".into()),
        ProjectError::SessionAlreadyOpen => ("PROJECT_SESSION_CONFLICT".into(), "A project session is already open, or the active project cannot be deleted.".into()),
        ProjectError::NoActiveSession => ("NO_ACTIVE_PROJECT".into(), "No project session is currently open.".into()),
    }
}

fn world_error(error: astrava_world_system::WorldError) -> (String, String) {
    use astrava_world_system::WorldError;
    match error {
        WorldError::Storage(_) => ("STORAGE_ERROR".into(), "Local world storage operation failed.".into()),
        WorldError::InvalidName => ("INVALID_WORLD_NAME".into(), "World name must contain 1–80 characters.".into()),
        WorldError::NotFound => ("WORLD_NOT_FOUND".into(), "World does not exist.".into()),
        WorldError::LimitReached => ("WORLD_LIMIT_REACHED".into(), "Maximum world count reached.".into()),
        WorldError::InvalidId => ("INVALID_WORLD_ID".into(), "World ID is invalid.".into()),
        WorldError::Duplicate => ("DUPLICATE_WORLD".into(), "This world is already in the library.".into()),
    }
}

fn resource_error(error: astrava_resource_manager::ResourceError) -> (String, String) {
    use astrava_resource_manager::ResourceError;
    match error {
        ResourceError::ManifestTooLarge => ("MANIFEST_TOO_LARGE".into(), "Manifest exceeds 256 KiB.".into()),
        ResourceError::InvalidJson => ("INVALID_MANIFEST_JSON".into(), "Manifest is not valid JSON.".into()),
        ResourceError::InvalidManifest => ("INVALID_MANIFEST".into(), "Manifest structure is invalid.".into()),
        ResourceError::ManifestRejected => ("MANIFEST_REJECTED".into(), "Manifest contains validation errors.".into()),
        ResourceError::InvalidSourceUri => ("INVALID_SOURCE_URI".into(), "Only Android content URIs are accepted.".into()),
        ResourceError::NotFound => ("RESOURCE_NOT_FOUND".into(), "Resource does not exist.".into()),
        ResourceError::LimitReached => ("RESOURCE_LIMIT_REACHED".into(), "Resource catalog limit reached.".into()),
        ResourceError::DuplicateResource => ("DUPLICATE_RESOURCE".into(), "This version of the pack, or a newer one, is already in the library.".into()),
        ResourceError::InvalidId => ("INVALID_RESOURCE_ID".into(), "Resource ID is invalid.".into()),
        ResourceError::InvalidName => ("INVALID_RESOURCE_NAME".into(), "Pack name must contain 1–120 characters.".into()),
        ResourceError::Storage(_) => ("STORAGE_ERROR".into(), "Local resource storage operation failed.".into()),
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
    use serde_json::Value;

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
    fn system_status_reports_live_storage_connection() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let response = super::dispatch_json_with_storage(
            r#"{"request_id":"status-1","api_major":1,"action":"system.status","payload":{}}"#,
            &mut store,
        );
        let parsed: Value = serde_json::from_str(&response).unwrap();
        assert_eq!(parsed["status"], "ok");
        assert_eq!(parsed["data"]["database"], "connected");
        assert_eq!(parsed["data"]["database_schema_version"], 1);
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
    fn resource_manifest_validation_is_available_through_system_api() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let response = super::dispatch_json_with_storage(
            r#"{"request_id":"r-validate","api_major":1,"action":"resource.validate","payload":{"manifest_json":"{\"format_version\":2,\"header\":{\"name\":\"Pack\",\"uuid\":\"11111111-1111-4111-8111-111111111111\",\"version\":[1,0,0]},\"modules\":[{\"type\":\"resources\",\"uuid\":\"22222222-2222-4222-8222-222222222222\",\"version\":[1,0,0]}]}"}}"#,
            &mut store,
        );
        let parsed: Value = serde_json::from_str(&response).unwrap();
        assert_eq!(parsed["data"]["validation"]["valid"], true);
    }

    #[test]
    fn resource_import_and_list_use_local_storage() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let request = r#"{"request_id":"r-import","api_major":1,"action":"resource.import","payload":{"source_uri":"content://provider/document/pack","manifest_json":"{\"format_version\":2,\"header\":{\"name\":\"Pack\",\"uuid\":\"11111111-1111-4111-8111-111111111111\",\"version\":[1,0,0]},\"modules\":[{\"type\":\"resources\",\"uuid\":\"22222222-2222-4222-8222-222222222222\",\"version\":[1,0,0]}]}"}}"#;
        let imported = super::dispatch_json_with_storage(request, &mut store);
        let parsed: Value = serde_json::from_str(&imported).unwrap();
        assert_eq!(parsed["status"], "ok");
        assert!(imported.contains("Pack"));

        let listed = super::dispatch_json_with_storage(
            r#"{"request_id":"r-list","api_major":1,"action":"resource.list","payload":{}}"#,
            &mut store,
        );
        assert!(listed.contains("Pack"));
    }

    #[test]
    fn creator_project_draft_actions_round_trip_through_system_api() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let request = r#"{"request_id":"cp1","api_major":1,"action":"creator.project.create","payload":{"name":"My Addon","summary":"A useful addon","description":"Long description","repository_url":"https://github.com/example/addon","category":"addons","tags":["survival"]}}"#;
        let created: Value = serde_json::from_str(&super::dispatch_json_with_storage(request, &mut store)).unwrap();
        assert_eq!(created["status"], "ok");
        assert_eq!(created["data"]["project"]["verification_state"], "unverified");
        let listed: Value = serde_json::from_str(&super::dispatch_json_with_storage(
            r#"{"request_id":"cp2","api_major":1,"action":"creator.project.list","payload":{}}"#,
            &mut store,
        )).unwrap();
        assert_eq!(listed["data"]["projects"].as_array().unwrap().len(), 1);
    }

    #[test]
    fn world_actions_round_trip_through_system_api() {
        let mut store = astrava_storage_core::SqliteStore::in_memory().unwrap();
        let call = |store: &mut astrava_storage_core::SqliteStore, request: &str| -> Value {
            serde_json::from_str(&super::dispatch_json_with_storage(request, store)).unwrap()
        };
        let added = call(&mut store, r#"{"request_id":"w1","api_major":1,"action":"world.add","payload":{"level_name":"Skyblock","size_bytes":7}}"#);
        assert_eq!(added["data"]["world"]["name"], "Skyblock");
        let listed = call(&mut store, r#"{"request_id":"w2","api_major":1,"action":"world.list","payload":{}}"#);
        assert_eq!(listed["data"]["worlds"][0]["size_bytes"], 7);
        assert!(super::uses_storage("world.list"));
        assert!(!super::uses_storage("system.info"));
    }

    #[test]
    fn rejects_invalid_json() {
        let response = dispatch_json("{");
        assert!(response.contains("INVALID_JSON"));
    }
}
