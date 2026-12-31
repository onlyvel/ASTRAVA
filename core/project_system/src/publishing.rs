//! Local creator-project drafts and GitHub repository metadata.
//! Publication is deliberately not granted here: public repository/release checks
//! and catalog writes must be performed by a trusted backend integration.
use astrava_storage_core::{SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "creator_projects/index";
const RECORD_PREFIX: &str = "creator_projects/item/";
const MAX_PROJECTS: usize = 500;
const MAX_TAGS: usize = 12;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum VerificationState {
    Unverified,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CreatorProject {
    pub id: String,
    pub name: String,
    pub summary: String,
    pub description: String,
    pub icon_url: Option<String>,
    pub repository_url: String,
    pub category: String,
    pub tags: Vec<String>,
    pub verification_state: VerificationState,
    pub created_at_unix: u64,
    pub updated_at_unix: u64,
}

#[derive(Debug, Error)]
pub enum CreatorProjectError {
    #[error(transparent)]
    Storage(#[from] StorageError),
    #[error("project name must contain 1–80 characters")]
    InvalidName,
    #[error("summary must contain 1–160 characters")]
    InvalidSummary,
    #[error("description exceeds 10,000 characters")]
    DescriptionTooLong,
    #[error("repository URL must be a canonical public GitHub repository URL")]
    InvalidRepository,
    #[error("icon URL must use HTTPS")]
    InvalidIconUrl,
    #[error("category must contain 1–32 characters")]
    InvalidCategory,
    #[error("too many tags or an invalid tag was supplied")]
    InvalidTags,
    #[error("creator project was not found")]
    NotFound,
    #[error("creator project limit reached")]
    LimitReached,
    #[error("creator project identifier is invalid")]
    InvalidId,
}

pub struct CreatorProjectManager<'a> { store: &'a mut SqliteStore }

impl<'a> CreatorProjectManager<'a> {
    pub fn new(store: &'a mut SqliteStore) -> Self { Self { store } }

    pub fn list(&self) -> Result<Vec<CreatorProject>, CreatorProjectError> {
        let ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        let mut items = Vec::with_capacity(ids.len());
        for id in ids {
            if let Some(item) = self.store.get_json::<CreatorProject>(&record_key(&id))? {
                items.push(item);
            }
        }
        items.sort_by(|a, b| b.updated_at_unix.cmp(&a.updated_at_unix));
        Ok(items)
    }

    pub fn create(
        &mut self, name: &str, summary: &str, description: &str,
        icon_url: Option<&str>, repository_url: &str, category: &str,
        tags: Vec<String>, now: u64,
    ) -> Result<CreatorProject, CreatorProjectError> {
        validate_fields(name, summary, description, icon_url, repository_url, category, &tags)?;
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if ids.len() >= MAX_PROJECTS { return Err(CreatorProjectError::LimitReached); }
        let item = CreatorProject {
            id: Uuid::new_v4().to_string(),
            name: name.trim().to_owned(),
            summary: summary.trim().to_owned(),
            description: description.trim().to_owned(),
            icon_url: icon_url.map(str::trim).filter(|v| !v.is_empty()).map(str::to_owned),
            repository_url: normalize_repository(repository_url)?,
            category: category.trim().to_lowercase(),
            tags: normalize_tags(tags),
            verification_state: VerificationState::Unverified,
            created_at_unix: now,
            updated_at_unix: now,
        };
        ids.push(item.id.clone());
        let record = encode(&item)?;
        let index = encode(&ids)?;
        self.store.apply_batch(&[
            (record_key(&item.id).as_str(), record.as_slice()),
            (INDEX_KEY, index.as_slice()),
        ], &[])?;
        Ok(item)
    }

    pub fn get(&self, id: &str) -> Result<CreatorProject, CreatorProjectError> {
        validate_id(id)?;
        self.store.get_json(&record_key(id))?.ok_or(CreatorProjectError::NotFound)
    }

    pub fn update(
        &mut self, id: &str, name: &str, summary: &str, description: &str,
        icon_url: Option<&str>, repository_url: &str, category: &str,
        tags: Vec<String>, now: u64,
    ) -> Result<CreatorProject, CreatorProjectError> {
        validate_id(id)?;
        validate_fields(name, summary, description, icon_url, repository_url, category, &tags)?;
        let mut item = self.get(id)?;
        item.name = name.trim().to_owned();
        item.summary = summary.trim().to_owned();
        item.description = description.trim().to_owned();
        item.icon_url = icon_url.map(str::trim).filter(|v| !v.is_empty()).map(str::to_owned);
        item.repository_url = normalize_repository(repository_url)?;
        item.category = category.trim().to_lowercase();
        item.tags = normalize_tags(tags);
        // Any metadata/repository change invalidates previous verification.
        item.verification_state = VerificationState::Unverified;
        item.updated_at_unix = now;
        self.store.put_json(&record_key(id), &item)?;
        Ok(item)
    }

    pub fn delete(&mut self, id: &str) -> Result<(), CreatorProjectError> {
        validate_id(id)?;
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if !ids.iter().any(|stored| stored == id) { return Err(CreatorProjectError::NotFound); }
        ids.retain(|stored| stored != id);
        let index = encode(&ids)?;
        self.store.apply_batch(&[(INDEX_KEY, index.as_slice())], &[record_key(id).as_str()])?;
        Ok(())
    }
}

fn validate_fields(
    name: &str, summary: &str, description: &str, icon_url: Option<&str>,
    repository_url: &str, category: &str, tags: &[String],
) -> Result<(), CreatorProjectError> {
    if !(1..=80).contains(&name.trim().chars().count()) { return Err(CreatorProjectError::InvalidName); }
    if !(1..=160).contains(&summary.trim().chars().count()) { return Err(CreatorProjectError::InvalidSummary); }
    if description.chars().count() > 10_000 { return Err(CreatorProjectError::DescriptionTooLong); }
    if let Some(icon) = icon_url.map(str::trim).filter(|v| !v.is_empty()) {
        if !icon.starts_with("https://") || icon.len() > 2048 || icon.chars().any(char::is_whitespace) {
            return Err(CreatorProjectError::InvalidIconUrl);
        }
    }
    if !(1..=32).contains(&category.trim().chars().count()) { return Err(CreatorProjectError::InvalidCategory); }
    if tags.len() > MAX_TAGS || tags.iter().any(|tag| {
        let value = tag.trim();
        value.is_empty() || value.chars().count() > 32 || value.chars().any(char::is_control)
    }) { return Err(CreatorProjectError::InvalidTags); }
    normalize_repository(repository_url)?;
    Ok(())
}

fn normalize_repository(input: &str) -> Result<String, CreatorProjectError> {
    let value = input.trim().trim_end_matches('/');
    let path = value.strip_prefix("https://github.com/")
        .ok_or(CreatorProjectError::InvalidRepository)?;
    if path.contains(['?', '#', '@', '\\']) { return Err(CreatorProjectError::InvalidRepository); }
    let mut parts = path.split('/');
    let owner = parts.next().unwrap_or("");
    let repo_raw = parts.next().unwrap_or("");
    if parts.next().is_some() || !valid_segment(owner) || owner.contains('.') { return Err(CreatorProjectError::InvalidRepository); }
    let repo = repo_raw.strip_suffix(".git").unwrap_or(repo_raw);
    if !valid_segment(repo) { return Err(CreatorProjectError::InvalidRepository); }
    Ok(format!("https://github.com/{owner}/{repo}"))
}

fn valid_segment(value: &str) -> bool {
    // GitHub allows dots in repository names, but not the path names "." and "..".
    !value.is_empty() && value.len() <= 100 && value != "." && value != ".."
        && value.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.'))
}

fn normalize_tags(tags: Vec<String>) -> Vec<String> {
    let mut output = Vec::new();
    for tag in tags {
        let value = tag.trim().to_lowercase();
        if !output.iter().any(|existing| existing == &value) { output.push(value); }
    }
    output
}

fn validate_id(id: &str) -> Result<(), CreatorProjectError> {
    Uuid::parse_str(id).map(|_| ()).map_err(|_| CreatorProjectError::InvalidId)
}
fn record_key(id: &str) -> String { format!("{RECORD_PREFIX}{id}") }
fn encode<T: Serialize>(value: &T) -> Result<Vec<u8>, CreatorProjectError> {
    serde_json::to_vec(value).map_err(|error| CreatorProjectError::Storage(StorageError::Serialization(error)))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn create(manager: &mut CreatorProjectManager<'_>) -> CreatorProject {
        manager.create(
            "Example Addon", "A short summary", "Full project description",
            Some("https://example.com/icon.png"), "https://github.com/example/addon.git",
            "addons", vec!["survival".into(), "Vanilla+".into(), "survival".into()], 10,
        ).unwrap()
    }

    #[test]
    fn creator_project_draft_round_trips_and_normalizes_repository_and_tags() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = CreatorProjectManager::new(&mut db);
        let item = create(&mut manager);
        assert_eq!(item.repository_url, "https://github.com/example/addon");
        assert_eq!(item.tags, vec!["survival", "vanilla+"]);
        assert_eq!(item.verification_state, VerificationState::Unverified);
        assert_eq!(manager.get(&item.id).unwrap(), item);
        assert_eq!(manager.list().unwrap().len(), 1);
    }

    #[test]
    fn updating_metadata_keeps_project_id_and_resets_verification() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = CreatorProjectManager::new(&mut db);
        let item = create(&mut manager);
        let updated = manager.update(
            &item.id, "Updated", "Updated summary", "Updated description",
            None, "https://github.com/example/other", "resource-packs", vec![], 20,
        ).unwrap();
        assert_eq!(updated.id, item.id);
        assert_eq!(updated.name, "Updated");
        assert_eq!(updated.icon_url, None);
        assert_eq!(updated.verification_state, VerificationState::Unverified);
    }

    #[test]
    fn rejects_non_github_or_nested_repository_urls() {
        assert!(normalize_repository("https://github.com/example/addon/releases").is_err());
        assert!(normalize_repository("http://github.com/example/addon").is_err());
        assert!(normalize_repository("https://evil.example/example/addon").is_err());
    }

    #[test]
    fn accepts_dotted_repository_names_but_not_dot_paths() {
        assert_eq!(
            normalize_repository("https://github.com/example/my.addon").unwrap(),
            "https://github.com/example/my.addon"
        );
        assert!(normalize_repository("https://github.com/example/..").is_err());
        assert!(normalize_repository("https://github.com/ex.ample/addon").is_err());
    }

    #[test]
    fn deletes_creator_project_draft() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = CreatorProjectManager::new(&mut db);
        let item = create(&mut manager);
        manager.delete(&item.id).unwrap();
        assert!(manager.list().unwrap().is_empty());
    }
}
