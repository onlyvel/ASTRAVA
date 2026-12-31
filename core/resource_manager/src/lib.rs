//! Bedrock pack metadata, manifest validation, and local resource catalog.
//! Actual file picking/copying is owned by the Android Storage Access Framework adapter.

use astrava_storage_core::{SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "resources/index";
const RECORD_PREFIX: &str = "resources/item/";
const MAX_RESOURCES: usize = 2_000;
const MAX_MANIFEST_BYTES: usize = 256 * 1024;
const MAX_NAME_CHARS: usize = 120;
const MAX_DESCRIPTION_CHARS: usize = 500;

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
    // Added after the first release; older records load with the defaults.
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub min_engine_version: Option<[u32; 3]>,
    #[serde(default)]
    pub script_modules: Vec<String>,
    #[serde(default)]
    pub size_bytes: u64,
    /// True once the person has given the pack their own name, which updates keep.
    #[serde(default)]
    pub renamed: bool,
}

/// What the importer knows about a pack beyond its manifest.
#[derive(Debug, Clone, Default)]
pub struct ImportDetails {
    pub source_uri: Option<String>,
    /// `pack.name` from the language file, used when the manifest holds that key.
    pub display_name: Option<String>,
    pub display_description: Option<String>,
    pub size_bytes: u64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct ImportOutcome {
    pub resource: ResourceRecord,
    /// True when a newer version took the place of one already in the library.
    pub replaced: bool,
}

#[derive(Debug, Clone, Copy, Serialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum CompatibilityStatus {
    Compatible,
    NeedsNewerGame,
    /// No game version to compare with, or the pack declares no minimum.
    Unknown,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct PackAssessment {
    pub id: String,
    pub status: CompatibilityStatus,
    pub required_engine: Option<[u32; 3]>,
    /// Dependencies that are absent from the library, or only there in an older version.
    pub missing: Vec<PackDependency>,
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
    pub description: String,
    pub min_engine_version: Option<[u32; 3]>,
    /// Script API modules the pack asks the game for, such as `@minecraft/server`.
    pub script_modules: Vec<String>,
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
    #[error("resource name must contain between 1 and 120 characters")]
    InvalidName,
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
        let details = ImportDetails {
            source_uri: source_uri.map(str::to_owned),
            ..ImportDetails::default()
        };
        self.import(manifest_json, details, now_unix)
            .map(|outcome| outcome.resource)
    }

    /// Registers a pack. A newer version of a registered pack replaces it and keeps
    /// its ID; the same or an older version is refused.
    pub fn import(
        &mut self,
        manifest_json: &str,
        details: ImportDetails,
        now_unix: u64,
    ) -> Result<ImportOutcome, ResourceError> {
        if manifest_json.len() > MAX_MANIFEST_BYTES {
            return Err(ResourceError::ManifestTooLarge);
        }
        if let Some(uri) = details.source_uri.as_deref() {
            if !uri.starts_with("content://") || uri.len() > 2048 {
                return Err(ResourceError::InvalidSourceUri);
            }
        }

        let validation = validate_manifest(manifest_json);
        if !validation.valid {
            return Err(ResourceError::ManifestRejected);
        }

        let name = validation.name.ok_or(ResourceError::InvalidManifest)?;
        let name = translated(&name, "pack.name", details.display_name.as_deref())
            .map_or(name, |value| clip(value, MAX_NAME_CHARS));
        let header_uuid = validation.header_uuid.ok_or(ResourceError::InvalidManifest)?;
        let version = validation.version.ok_or(ResourceError::InvalidManifest)?;
        let description = translated(
            &validation.description,
            "pack.description",
            details.display_description.as_deref(),
        )
        .map_or_else(
            || validation.description.clone(),
            |value| clip(value, MAX_DESCRIPTION_CHARS),
        );

        let existing = self
            .list()?
            .into_iter()
            .find(|item| item.header_uuid == header_uuid);
        if existing.as_ref().is_some_and(|item| item.version >= version) {
            return Err(ResourceError::DuplicateResource);
        }

        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if existing.is_none() && ids.len() >= MAX_RESOURCES {
            return Err(ResourceError::LimitReached);
        }

        let replaced = existing.is_some();
        let renamed = existing.as_ref().is_some_and(|item| item.renamed);
        let name = match &existing {
            Some(item) if renamed => item.name.clone(),
            _ => name,
        };
        let record = ResourceRecord {
            id: existing
                .as_ref()
                .map_or_else(|| Uuid::new_v4().to_string(), |item| item.id.clone()),
            name,
            kind: validation.kind,
            version,
            source_uri: details.source_uri,
            enabled: existing.as_ref().is_some_and(|item| item.enabled),
            header_uuid,
            dependencies: validation.dependencies,
            imported_at_unix: now_unix,
            description,
            min_engine_version: validation.min_engine_version,
            script_modules: validation.script_modules,
            size_bytes: details.size_bytes,
            renamed,
        };

        if !replaced {
            ids.push(record.id.clone());
        }
        let encoded = serde_json::to_vec(&record).map_err(StorageError::Serialization)?;
        let index = serde_json::to_vec(&ids).map_err(StorageError::Serialization)?;
        self.store.apply_batch(
            &[
                (record_key(&record.id).as_str(), encoded.as_slice()),
                (INDEX_KEY, index.as_slice()),
            ],
            &[],
        )?;
        Ok(ImportOutcome {
            resource: record,
            replaced,
        })
    }

    /// Compares every registered pack with the installed game and the rest of the library.
    pub fn assess(
        &self,
        game_version: Option<[u32; 3]>,
    ) -> Result<Vec<PackAssessment>, ResourceError> {
        let installed = self.list()?;
        Ok(installed
            .iter()
            .map(|item| {
                let required = item.min_engine_version.map(normalize_engine);
                let status = match (required, game_version.map(normalize_engine)) {
                    (Some(required), Some(game)) if game >= required => {
                        CompatibilityStatus::Compatible
                    }
                    (Some(_), Some(_)) => CompatibilityStatus::NeedsNewerGame,
                    _ => CompatibilityStatus::Unknown,
                };
                let missing = item
                    .dependencies
                    .iter()
                    .filter(|dependency| {
                        !installed.iter().any(|other| {
                            other.header_uuid == dependency.uuid
                                && other.version >= dependency.version
                        })
                    })
                    .cloned()
                    .collect();
                PackAssessment {
                    id: item.id.clone(),
                    status,
                    required_engine: item.min_engine_version,
                    missing,
                }
            })
            .collect())
    }

    pub fn rename(&mut self, id: &str, name: &str) -> Result<ResourceRecord, ResourceError> {
        validate_id(id)?;
        let name = name.trim();
        if name.is_empty() || name.chars().count() > MAX_NAME_CHARS {
            return Err(ResourceError::InvalidName);
        }
        let mut record = self.store.get_json::<ResourceRecord>(&record_key(id))?
            .ok_or(ResourceError::NotFound)?;
        record.name = name.to_owned();
        record.renamed = true;
        self.store.put_json(&record_key(id), &record)?;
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
        let index = serde_json::to_vec(&ids).map_err(StorageError::Serialization)?;
        self.store.apply_batch(
            &[(INDEX_KEY, index.as_slice())],
            &[record_key(id).as_str()],
        )?;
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
                item.header_uuid == dependency.uuid && item.version >= dependency.version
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
    let root: Value = match serde_json::from_str(&clean_json(input)) {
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
            if module_type.is_empty() {
                issues.push(error("INVALID_MODULE_TYPE", "A module has no type."));
            } else if !matches!(
                module_type,
                "resources"
                    | "data"
                    | "script"
                    | "javascript"
                    | "client_data"
                    | "interface"
                    | "skin_pack"
                    | "world_template"
            ) {
                issues.push(warning("UNKNOWN_MODULE_TYPE", "A module type is not recognised."));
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
    let mut script_modules = Vec::new();
    if let Some(items) = root.get("dependencies").and_then(Value::as_array) {
        for dependency in items {
            // Script API dependencies name a module of the game, not another pack.
            if let Some(module) = dependency.get("module_name").and_then(Value::as_str) {
                let wanted = match dependency.get("version") {
                    Some(Value::String(text)) => text.clone(),
                    Some(value) => parse_version(value)
                        .map(|v| format!("{}.{}.{}", v[0], v[1], v[2]))
                        .unwrap_or_default(),
                    None => String::new(),
                };
                script_modules.push(clip(format!("{module} {wanted}").trim(), MAX_NAME_CHARS));
                continue;
            }
            let uuid = dependency.get("uuid").and_then(Value::as_str).unwrap_or("");
            let version = dependency.get("version").and_then(parse_version);
            match version {
                Some(version) if Uuid::parse_str(uuid).is_ok() => {
                    dependencies.push(PackDependency {
                        uuid: uuid.to_lowercase(),
                        version,
                    });
                }
                _ => issues.push(error(
                    "INVALID_DEPENDENCY",
                    "Dependencies need a valid UUID and three-part version.",
                )),
            }
        }
    }

    let description = header
        .and_then(|v| v.get("description"))
        .and_then(Value::as_str)
        .map(|v| clip(v.trim(), MAX_DESCRIPTION_CHARS))
        .unwrap_or_default();
    let min_engine_version = header
        .and_then(|v| v.get("min_engine_version"))
        .and_then(parse_version);

    let valid = !issues.iter().any(|item| item.severity == IssueSeverity::Error);
    ManifestValidation {
        valid,
        kind,
        name,
        header_uuid,
        version,
        dependencies,
        issues,
        description,
        min_engine_version,
        script_modules,
    }
}

/// Accepts `[1, 2, 3]` and the `"1.2.3"` form used by newer manifests.
fn parse_version(value: &Value) -> Option<[u32; 3]> {
    if let Some(text) = value.as_str() {
        let core = text.split(['-', '+']).next().unwrap_or("");
        let parts: Vec<&str> = core.split('.').collect();
        if parts.len() != 3 {
            return None;
        }
        return Some([
            parts[0].parse().ok()?,
            parts[1].parse().ok()?,
            parts[2].parse().ok()?,
        ]);
    }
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

/// Turns a game version name such as `1.21.93.1` into its first three numbers.
pub fn parse_game_version(text: &str) -> Option<[u32; 3]> {
    let mut parts = text.trim().split('.');
    let major = parts.next()?.parse().ok()?;
    let minor = parts.next()?.parse().ok()?;
    let patch = match parts.next() {
        Some(value) => value.split(['-', '+', ' ']).next()?.parse().ok()?,
        None => 0,
    };
    Some([major, minor, patch])
}

/// Since 2026 the game is also numbered by year (26.x), which is 1.26.x inside.
fn normalize_engine(version: [u32; 3]) -> [u32; 3] {
    if version[0] >= 20 {
        [1, version[0], version[1]]
    } else {
        version
    }
}

/// Minecraft reads JSON with a byte order mark, comments and trailing commas.
/// This removes them without touching the inside of strings.
pub fn clean_json(input: &str) -> String {
    let text = input.strip_prefix('\u{feff}').unwrap_or(input);
    let mut out = String::with_capacity(text.len());
    let mut chars = text.chars().peekable();
    let mut in_string = false;
    // Byte position in `out` of a comma that may turn out to be trailing.
    let mut comma: Option<usize> = None;
    while let Some(c) = chars.next() {
        if in_string {
            out.push(c);
            match c {
                '\\' => {
                    if let Some(next) = chars.next() {
                        out.push(next);
                    }
                }
                '"' => in_string = false,
                _ => {}
            }
            continue;
        }
        match c {
            '/' if chars.peek() == Some(&'/') => {
                while chars.peek().is_some_and(|next| *next != '\n') {
                    chars.next();
                }
            }
            '/' if chars.peek() == Some(&'*') => {
                chars.next();
                let mut previous = ' ';
                for next in chars.by_ref() {
                    if previous == '*' && next == '/' {
                        break;
                    }
                    previous = next;
                }
                out.push(' ');
            }
            ',' => {
                comma = Some(out.len());
                out.push(c);
            }
            '}' | ']' => {
                if let Some(at) = comma.take() {
                    out.replace_range(at..=at, " ");
                }
                out.push(c);
            }
            c if c.is_whitespace() => out.push(c),
            _ => {
                comma = None;
                in_string = c == '"';
                out.push(c);
            }
        }
    }
    out
}

/// The language-file text, if the manifest value is exactly the translation key.
fn translated<'a>(value: &str, key: &str, text: Option<&'a str>) -> Option<&'a str> {
    text.map(str::trim)
        .filter(|text| value == key && !text.is_empty())
}

fn clip(text: &str, max_chars: usize) -> String {
    text.chars().take(max_chars).collect()
}

fn infer_kind(types: &[String]) -> ResourceKind {
    if types.iter().any(|value| value == "world_template") {
        ResourceKind::WorldTemplate
    } else if types.iter().any(|value| value == "skin_pack") {
        ResourceKind::SkinPack
    } else if types
        .iter()
        .any(|value| matches!(value.as_str(), "data" | "script" | "javascript"))
    {
        ResourceKind::BehaviorPack
    } else if types.iter().any(|value| value == "resources") {
        ResourceKind::ResourcePack
    } else if types.iter().any(|value| value == "interface") {
        ResourceKind::FontOrUi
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
        description: String::new(),
        min_engine_version: None,
        script_modules: Vec::new(),
    }
}

fn warning(code: &str, message: &str) -> ValidationIssue {
    ValidationIssue {
        code: code.into(),
        message: message.into(),
        severity: IssueSeverity::Warning,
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

    #[test]
    fn accepts_a_script_pack_with_module_dependencies_comments_and_bom() {
        let input = "\u{feff}{
          // Minecraft allows comments
          \"format_version\": 2,
          \"header\": {
            \"name\": \"Scripted // not a comment\",
            \"uuid\": \"11111111-1111-4111-8111-111111111111\",
            \"version\": [1, 0, 0],
            \"min_engine_version\": [1, 21, 0],
          },
          \"modules\": [
            {\"type\": \"data\", \"uuid\": \"22222222-2222-4222-8222-222222222222\", \"version\": [1, 0, 0]},
            {\"type\": \"script\", \"language\": \"javascript\", \"entry\": \"scripts/main.js\",
             \"uuid\": \"44444444-4444-4444-8444-444444444444\", \"version\": \"1.0.0\"},
          ],
          /* script API */
          \"dependencies\": [{\"module_name\": \"@minecraft/server\", \"version\": \"1.8.0-beta\"}]
        }";
        let result = validate_manifest(input);
        assert!(result.valid, "{:?}", result.issues);
        assert_eq!(result.kind, ResourceKind::BehaviorPack);
        assert_eq!(result.name.as_deref(), Some("Scripted // not a comment"));
        assert_eq!(result.script_modules, vec!["@minecraft/server 1.8.0-beta"]);
        assert_eq!(result.min_engine_version, Some([1, 21, 0]));
        assert!(result.dependencies.is_empty());
    }

    #[test]
    fn newer_version_replaces_and_older_is_refused() {
        let id = "11111111-1111-4111-8111-111111111111";
        let newer = manifest(id).replacen("[1, 0, 0]", "[1, 1, 0]", 1);
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        let first = manager
            .import(&manifest(id), ImportDetails::default(), 1)
            .unwrap();
        let newer = newer.replace("Example Pack", "pack.name");
        let second = manager
            .import(
                &newer,
                ImportDetails {
                    display_name: Some("Named".into()),
                    ..ImportDetails::default()
                },
                2,
            )
            .unwrap();
        assert!(second.replaced);
        assert_eq!(second.resource.id, first.resource.id);
        assert_eq!(second.resource.name, "Named");
        assert_eq!(manager.list().unwrap().len(), 1);
        assert!(matches!(
            manager.import(&manifest(id), ImportDetails::default(), 3),
            Err(ResourceError::DuplicateResource)
        ));
    }

    #[test]
    fn a_new_name_survives_an_update() {
        let id = "11111111-1111-4111-8111-111111111111";
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        let first = manager.import_manifest(&manifest(id), None, 1).unwrap();
        manager.rename(&first.id, "  My textures ").unwrap();
        assert!(matches!(manager.rename(&first.id, "   "), Err(ResourceError::InvalidName)));
        let newer = manifest(id).replacen("[1, 0, 0]", "[2, 0, 0]", 1);
        let outcome = manager.import(&newer, ImportDetails::default(), 2).unwrap();
        assert_eq!(outcome.resource.name, "My textures");
        assert_eq!(outcome.resource.version, [2, 0, 0]);
    }

    #[test]
    fn assesses_engine_version_and_dependencies() {
        let input = r#"{"format_version":2,
          "header":{"name":"A","uuid":"11111111-1111-4111-8111-111111111111","version":[1,0,0],"min_engine_version":[1,26,0]},
          "modules":[{"type":"resources","uuid":"22222222-2222-4222-8222-222222222222","version":[1,0,0]}],
          "dependencies":[{"uuid":"33333333-3333-4333-8333-333333333333","version":[1,2,0]}]}"#;
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ResourceManager::new(&mut db);
        manager.import_manifest(input, None, 1).unwrap();
        let old = manager.assess(parse_game_version("1.21.93.1")).unwrap();
        assert_eq!(old[0].status, CompatibilityStatus::NeedsNewerGame);
        assert_eq!(old[0].missing.len(), 1);
        let new = manager.assess(parse_game_version("26.10")).unwrap();
        assert_eq!(new[0].status, CompatibilityStatus::Compatible);
        assert_eq!(
            manager.assess(None).unwrap()[0].status,
            CompatibilityStatus::Unknown
        );
    }

    #[test]
    fn loads_records_written_before_the_new_fields() {
        let old = r#"{"id":"a","name":"Old","kind":"resource_pack","version":[1,0,0],"source_uri":null,
          "enabled":false,"header_uuid":"b","dependencies":[],"imported_at_unix":1}"#;
        let record: ResourceRecord = serde_json::from_str(old).unwrap();
        assert_eq!(record.size_bytes, 0);
        assert_eq!(record.min_engine_version, None);
    }
}
