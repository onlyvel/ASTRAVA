//! Bedrock pack metadata, manifest validation, and local resource catalog.
//! Actual file picking/copying is owned by the Android Storage Access Framework adapter.

use astrava_storage_core::{KeyValueStore, SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "resources/index";
const RECORD_PREFIX: &str = "resources/item/";
const MAX_RESOURCES: usize = 2_000;
const MAX_MANIFEST_BYTES: usize = 256 * 1024;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum ResourceKind {
    ResourcePack,
    BehaviorPack,
    WorldTemplate,
    SkinPack,
    FontOrUi,
    Unknown,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ResourceRecord {
    pub id: String,
    pub name: String,
    pub kind: ResourceKind,
    pub version: [u32; 3],
    pub source_uri: Option<String>,
    pub enabled: bool,
    pub header_uuid: String,
    pub dependencies: Vec<PackDependency>,
    pub imported_at_unix: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct PackDependency {
    pub uuid: String,
    pub version: [u32; 3],
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ValidationIssue {
    pub code: String,
    pub message: String,
    pub severity: IssueSeverity,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum IssueSeverity {
    Error,
    Warning,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ManifestValidation {
    pub valid: bool,
    pub kind: ResourceKind,
    pub name: Option<String>,
    pub header_uuid: Option<String>,
    pub version: Option<[u32; 3]>,
    pub dependencies: Vec<PackDependency>,
    pub issues: Vec<ValidationIssue>,
}

#[derive(Debug, Error)]
pub enum ResourceError {
    #[error(transparent)]
    Storage(#[from] StorageError),
    #[error("manifest exceeds the 256 KiB limit")]
    ManifestTooLarge,
    #[error("manifest is not valid JSON")]
    InvalidJson,
    #[error("manifest must be a JSON object")]
    InvalidManifest,
    #[error("manifest has validation errors")]
    ManifestRejected,
    #[error("source URI must be a Storage Access Framework content URI")]
    InvalidSourceUri,
    #[error("resource was not found")]
    NotFound,
    #[error("resource catalog limit reached")]
    LimitReached,
    #[error("resource with this header UUID is already registered")]
    DuplicateResource,
    #[error("resource identifier is invalid")]
    InvalidId,
}

pub struct ResourceManager<'a> {
    store: &'a mut SqliteStore,
}

impl<'a> ResourceManager<'a> {
    pub fn new(store: &'a mut SqliteStore) -> Self {
        Self { store }
    }

    pub fn list(&self) -> Result<Vec<ResourceRecord>, ResourceError> {
        let ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        let mut items = Vec::with_capacity(ids.len());
        for id in ids {
            if let Some(item) = self.store.get_json::<ResourceRecord>(&record_key(&id))? {
                items.push(item);
            }
        }
        items.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
        Ok(items)
    }

    pub fn import_manifest(
        &mut self,
        manifest_json: &str,
        source_uri: Option<&str>,
        now_unix: u64,
    ) -> Result<ResourceRecord, ResourceError> {
        if manifest_json.len() > MAX_MANIFEST_BYTES {
            return Err(ResourceError::ManifestTooLarge);
        }
        if let Some(uri) = source_uri {
            if !uri.starts_with("content://") || uri.len() > 2048 {
                return Err(ResourceError::InvalidSourceUri);
            }
        }

        let validation = validate_manifest(manifest_json);
        if !validation.valid {
            return Err(ResourceError::ManifestRejected);
        }

        let name = validation.name.ok_or(ResourceError::InvalidManifest)?;
        let header_uuid = validation.header_uuid.ok_or(ResourceError::InvalidManifest)?;
        let version = validation.version.ok_or(ResourceError::InvalidManifest)?;
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if ids.len() >= MAX_RESOURCES {
            return Err(ResourceError::LimitReached);
        }

        for existing in self.list()? {
            if existing.header_uuid == header_uuid {
                return Err(ResourceError::DuplicateResource);
            }
        }

        let record = ResourceRecord {
            id: Uuid::new_v4().to_string(),
            name,
            kind: validation.kind,
            version,
            source_uri: source_uri.map(str::to_owned),
            enabled: false,
            header_uuid,
            dependencies: validation.dependencies,
            imported_at_unix: now_unix,
        };

        ids.push(record.id.clone());
        self.store.put_json(&record_key(&record.id), &record)?;
        self.store.put_json(INDEX_KEY, &ids)?;
        Ok(record)
    }

    pub fn set_enabled(&mut self, id: &str, enabled: bool) -> Result<ResourceRecord, ResourceError> {
        validate_id(id)?;
        let mut record = self.store.get_json::<ResourceRecord>(&record_key(id))?
            .ok_or(ResourceError::NotFound)?;
        record.enabled = enabled;
        self.store.put_json(&record_key(id), &record)?;
        Ok(record)
    }

    pub fn remove(&mut self, id: &str) -> Result<(), ResourceError> {
        validate_id(id)?;
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if !ids.iter().any(|value| value == id) {
            return Err(ResourceError::NotFound);
        }
        ids.retain(|value| value != id);
        self.store.delete(&record_key(id))?;
        self.store.put_json(INDEX_KEY, &ids)?;
        Ok(())
    }

    pub fn check_dependencies(&self, id: &str) -> Result<Vec<ValidationIssue>, ResourceError> {
        validate_id(id)?;
        let target = self.store.get_json::<ResourceRecord>(&record_key(id))?
            .ok_or(ResourceError::NotFound)?;
        let installed = self.list()?;
        let mut issues = Vec::new();

        for dependency in target.dependencies {
            let found = installed.iter().any(|item| {
                item.header_uuid == dependency.uuid && item.version == dependency.version
            });
            if !found {
                issues.push(ValidationIssue {
                    code: "DEPENDENCY_MISSING".into(),
                    message: format!(
                        "Required pack {} version {}.{}.{} is not registered.",
                        dependency.uuid, dependency.version[0], dependency.version[1], dependency.version[2]
                    ),
                    severity: IssueSeverity::Warning,
                });
            }
        }
        Ok(issues)
    }
}

pub fn validate_manifest(input: &str) -> ManifestValidation {
    let mut issues = Vec::new();
    if input.len() > MAX_MANIFEST_BYTES {
        return invalid_result("MANIFEST_TOO_LARGE", "Manifest exceeds the size limit.");
    }
    let root: Value = match serde_json::from_str(input) {
        Ok(value) => value,
        Err(_) => return invalid_result("INVALID_JSON", "Manifest is not valid JSON."),
    };
    if !root.is_object() {
        return invalid_result("INVALID_MANIFEST", "Manifest root must be an object.");
    }

    if root.get("format_version").and_then(Value::as_u64).is_none() {
        issues.push(error("MISSING_FORMAT_VERSION", "format_version must be an integer."));
    }

    let header = root.get("header");
    let name = header.and_then(|v| v.get("name")).and_then(Value::as_str)
        .map(str::trim).filter(|v| !v.is_empty()).map(str::to_owned);
    if name.is_none() {
        issues.push(error("MISSING_HEADER_NAME", "header.name is required."));
    }

    let header_uuid = header.and_then(|v| v.get("uuid")).and_then(Value::as_str)
        .filter(|v| Uuid::parse_str(v).is_ok()).map(str::to_lowercase);
    if header_uuid.is_none() {
        issues.push(error("INVALID_HEADER_UUID", "header.uuid must be a valid UUID."));
    }

    let version = header.and_then(|v| v.get("version")).and_then(parse_version);
    if version.is_none() {
        issues.push(error("INVALID_HEADER_VERSION", "header.version must contain three non-negative integers."));
    }

    let modules = root.get("modules").and_then(Value::as_array);
    if modules.is_none_or(|items| items.is_empty()) {
        issues.push(error("MISSING_MODULES", "At least one module is required."));
    }

    let mut module_types = Vec::new();
    let mut module_uuids = Vec::new();
    if let Some(items) = modules {
        for module in items {
            let module_type = module.get("type").and_then(Value::as_str).unwrap_or("");
            if !matches!(module_type, "resources" | "data" | "script" | "skin_pack" | "world_template") {
                issues.push(error("INVALID_MODULE_TYPE", "A module has an unsupported or missing type."));
            }
            module_types.push(module_type.to_owned());

            let module_uuid = module.get("uuid").and_then(Value::as_str).unwrap_or("");
            if Uuid::parse_str(module_uuid).is_err() {
                issues.push(error("INVALID_MODULE_UUID", "Every module must have a valid UUID."));
            } else if !module_uuids.iter().any(|value| value == module_uuid) {
                module_uuids.push(module_uuid.to_owned());
            } else {
                issues.push(error("DUPLICATE_MODULE_UUID", "Module UUIDs must be unique."));
            }

            if module.get("version").and_then(parse_version).is_none() {
                issues.push(error("INVALID_MODULE_VERSION", "Every module needs a three-part version."));
            }
        }
    }

    let kind = infer_kind(&module_types);
    let mut dependencies = Vec::new();
    if let Some(items) = root.get("dependencies").and_then(Value::as_array) {
        for dependency in items {
            let uuid = dependency.get("uuid").and_then(Value::as_str).unwrap_or("");
            let version = dependency.get("version").and_then(parse_version);
            if Uuid::parse_str(uuid).is_err() || version.is_none() {
                issues.push(error("INVALID_DEPENDENCY", "Dependencies need a valid UUID and three-part version."));
            } else {
                dependencies.push(PackDependency {
                    uuid: uuid.to_lowercase(),
                    version: version.unwrap_or([0, 0, 0]),
                });
            }
        }
    }

    let valid = !issues.iter().any(|item| item.severity == IssueSeverity::Error);
    ManifestValidation {
        valid,
        kind,
        name,
        header_uuid,
        version,
        dependencies,
        issues,
    }
}

fn parse_version(value: &Value) -> Option<[u32; 3]> {
    let items = value.as_array()?;
    if items.len() != 3 {
        return None;
    }
    Some([
        u32::try_from(items[0].as_u64()?).ok()?,
        u32::try_from(items[1].as_u64()?).ok()?,
        u32::try_from(items[2].as_u64()?).ok()?,
    ])
}

fn infer_kind(types: &[String]) -> ResourceKind {
    if types.iter().any(|value| value == "world_template") {
        ResourceKind::WorldTemplate
    } else if types.iter().any(|value| value == "skin_pack") {
        ResourceKind::SkinPack
    } else if types.iter().any(|value| value == "data" || value == "script") {
        ResourceKind::BehaviorPack
    } else if types.iter().any(|value| value == "resources") {
        ResourceKind::ResourcePack
    } else {
        ResourceKind::Unknown
    }
}

fn invalid_result(code: &str, message: &str) -> ManifestValidation {
    ManifestValidation {
        valid: false,
        kind: ResourceKind::Unknown,
        name: None,
        header_uuid: None,
        version: None,
        dependencies: Vec::new(),
        issues: vec![error(code, message)],
    }
}

fn error(code: &str, message: &str) -> ValidationIssue {
    ValidationIssue { code: code.into(), message: message.into(), severity: IssueSeverity::Error }
}

fn record_key(id: &str) -> String {
    format!("{RECORD_PREFIX}{id}")
}

fn validate_id(id: &str) -> Result<(), ResourceError> {
    Uuid::parse_str(id).map(|_| ()).map_err(|_| ResourceError::InvalidId)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn manifest(header_uuid: &str) -> String {
        format!(r#"{{
          "format_version": 2,
          "header": {{
            "name": "Example Pack",
            "uuid": "{header_uuid}",
            "version": [1, 0, 0]
          }},
          "modules": [{{
            "type": "resources",
            "uuid": "22222222-2222-4222-8222-222222222222",
            "version": [1, 0, 0]
          }}]
        }}"#)
    }

    #[test]
    fn validates_basic_resource_pack_manifest() {
        let result = validate_manifest(&manifest("11111111-1111-4111-8111-111111111111"));
        assert!(result.valid);
        assert_eq!(result.kind, ResourceKind::ResourcePack);
        assert_eq!(result.name.as_deref(), Some("Example Pack"));
    }

    #[test]
    fn rejects_invalid_uuid_and_missing_modules() {
        let result = validate_manifest(r#"{"format_version":2,"header":{"name":"Bad","uuid":"nope","version":[1,0,0]}}"#);
        assert!(!result.valid);
        assert!(result.issues.iter().any(|issue| issue.code == "INVALID_HEADER_UUID"));
        assert!(result.issues.iter().any(|issue| issue.code == "MISSING_MODULES"));
    }

    #[test]
    fn catalog_imports_lists_and_removes_resource() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        let item = manager.import_manifest(
            &manifest("11111111-1111-4111-8111-111111111111"),
            Some("content://provider/document/1"),
            10,
        ).unwrap();
        assert_eq!(manager.list().unwrap().len(), 1);
        manager.set_enabled(&item.id, true).unwrap();
        assert!(manager.list().unwrap()[0].enabled);
        manager.remove(&item.id).unwrap();
        assert!(manager.list().unwrap().is_empty());
    }

    #[test]
    fn rejects_non_content_source_uri_and_duplicate_pack() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        let json = manifest("11111111-1111-4111-8111-111111111111");
        assert!(matches!(
            manager.import_manifest(&json, Some("/sdcard/pack"), 1),
            Err(ResourceError::InvalidSourceUri)
        ));
        manager.import_manifest(&json, None, 1).unwrap();
        assert!(matches!(
            manager.import_manifest(&json, None, 2),
            Err(ResourceError::DuplicateResource)
        ));
    }

    #[test]
    fn reports_missing_dependencies() {
        let input = r#"{
          "format_version":2,
          "header":{"name":"Needs Other","uuid":"11111111-1111-4111-8111-111111111111","version":[1,0,0]},
          "modules":[{"type":"resources","uuid":"22222222-2222-4222-8222-222222222222","version":[1,0,0]}],
          "dependencies":[{"uuid":"33333333-3333-4333-8333-333333333333","version":[1,2,0]}]
        }"#;
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        let item = manager.import_manifest(input, None, 1).unwrap();
        let issues = manager.check_dependencies(&item.id).unwrap();
        assert_eq!(issues.len(), 1);
        assert_eq!(issues[0].code, "DEPENDENCY_MISSING");
    }
}
