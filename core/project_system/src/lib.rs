//! ASTRAVA project metadata and active-session lifecycle.
//! Project records never point into Minecraft-owned storage.

use astrava_storage_core::{KeyValueStore, SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "projects/index";
const RECORD_PREFIX: &str = "projects/item/";
const ACTIVE_KEY: &str = "projects/active";
const MAX_PROJECTS: usize = 500;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ProjectRecord {
    pub id: String,
    pub name: String,
    pub description: String,
    pub schema_version: u16,
    pub created_at_unix: u64,
    pub updated_at_unix: u64,
    pub last_opened_at_unix: Option<u64>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ProjectSession {
    pub project: ProjectRecord,
    pub opened_at_unix: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct ActiveSessionRecord {
    project_id: String,
    opened_at_unix: u64,
}

#[derive(Debug, Error)]
pub enum ProjectError {
    #[error(transparent)]
    Storage(#[from] StorageError),
    #[error("project name must contain between 1 and 80 characters")]
    InvalidName,
    #[error("project description exceeds 500 characters")]
    DescriptionTooLong,
    #[error("project not found")]
    NotFound,
    #[error("project limit reached")]
    LimitReached,
    #[error("project identifier or stored data is invalid")]
    InvalidData,
    #[error("another project session is already open")]
    SessionAlreadyOpen,
    #[error("no project session is currently open")]
    NoActiveSession,
}

pub struct ProjectManager<'a> { store: &'a mut SqliteStore }

impl<'a> ProjectManager<'a> {
    pub fn new(store: &'a mut SqliteStore) -> Self { Self { store } }

    pub fn list(&self) -> Result<Vec<ProjectRecord>, ProjectError> {
        let ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        let mut projects = Vec::with_capacity(ids.len());
        for id in ids {
            if let Some(project) = self.store.get_json::<ProjectRecord>(&record_key(&id))? {
                projects.push(project);
            }
        }
        projects.sort_by(|a, b| b.updated_at_unix.cmp(&a.updated_at_unix));
        Ok(projects)
    }

    pub fn create(&mut self, name: &str, description: &str, now: u64) -> Result<ProjectRecord, ProjectError> {
        validate_name(name)?;
        if description.chars().count() > 500 { return Err(ProjectError::DescriptionTooLong); }
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if ids.len() >= MAX_PROJECTS { return Err(ProjectError::LimitReached); }
        let project = ProjectRecord {
            id: Uuid::new_v4().to_string(),
            name: name.trim().to_owned(),
            description: description.trim().to_owned(),
            schema_version: 1,
            created_at_unix: now,
            updated_at_unix: now,
            last_opened_at_unix: None,
        };
        ids.push(project.id.clone());
        let record = encode(&project)?;
        let index = encode(&ids)?;
        self.store.apply_batch(&[
            (record_key(&project.id).as_str(), record.as_slice()),
            (INDEX_KEY, index.as_slice()),
        ], &[])?;
        Ok(project)
    }

    pub fn get(&self, id: &str) -> Result<ProjectRecord, ProjectError> {
        validate_id(id)?;
        self.store.get_json(&record_key(id))?.ok_or(ProjectError::NotFound)
    }

    pub fn rename(&mut self, id: &str, name: &str, now: u64) -> Result<ProjectRecord, ProjectError> {
        validate_id(id)?;
        validate_name(name)?;
        let mut project = self.get(id)?;
        project.name = name.trim().to_owned();
        project.updated_at_unix = now;
        self.store.put_json(&record_key(id), &project)?;
        Ok(project)
    }

    pub fn open(&mut self, id: &str, now: u64) -> Result<ProjectSession, ProjectError> {
        validate_id(id)?;
        if read_active(self.store)?.is_some() { return Err(ProjectError::SessionAlreadyOpen); }
        let mut project = self.get(id)?;
        project.last_opened_at_unix = Some(now);
        project.updated_at_unix = now;
        let active = ActiveSessionRecord { project_id: id.to_owned(), opened_at_unix: now };
        let record = encode(&project)?;
        let session = encode(&active)?;
        self.store.apply_batch(&[
            (record_key(id).as_str(), record.as_slice()),
            (ACTIVE_KEY, session.as_slice()),
        ], &[])?;
        Ok(ProjectSession { project, opened_at_unix: now })
    }

    pub fn active(&self) -> Result<Option<ProjectSession>, ProjectError> {
        let Some(active) = read_active(self.store)? else { return Ok(None); };
        let project = self.get(&active.project_id)?;
        Ok(Some(ProjectSession { project, opened_at_unix: active.opened_at_unix }))
    }

    pub fn close(&mut self) -> Result<ProjectSession, ProjectError> {
        let active = read_active(self.store)?.ok_or(ProjectError::NoActiveSession)?;
        let project = self.get(&active.project_id)?;
        self.store.apply_batch(&[], &[ACTIVE_KEY])?;
        Ok(ProjectSession { project, opened_at_unix: active.opened_at_unix })
    }

    pub fn delete(&mut self, id: &str) -> Result<(), ProjectError> {
        validate_id(id)?;
        if read_active(self.store)?.as_ref().map(|active| active.project_id.as_str()) == Some(id) {
            return Err(ProjectError::SessionAlreadyOpen);
        }
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if !ids.iter().any(|stored| stored == id) { return Err(ProjectError::NotFound); }
        ids.retain(|stored| stored != id);
        let index = encode(&ids)?;
        self.store.apply_batch(&[(INDEX_KEY, index.as_slice())], &[record_key(id).as_str()])?;
        Ok(())
    }
}

fn read_active(store: &SqliteStore) -> Result<Option<ActiveSessionRecord>, ProjectError> {
    let Some(value) = store.get_json::<serde_json::Value>(ACTIVE_KEY)? else { return Ok(None); };
    if let Some(id) = value.as_str() {
        validate_id(id)?;
        let project = store.get_json::<ProjectRecord>(&record_key(id))?.ok_or(ProjectError::NotFound)?;
        return Ok(Some(ActiveSessionRecord {
            project_id: id.to_owned(),
            opened_at_unix: project.last_opened_at_unix.unwrap_or(project.updated_at_unix),
        }));
    }
    let active: ActiveSessionRecord = serde_json::from_value(value).map_err(|_| ProjectError::InvalidData)?;
    validate_id(&active.project_id)?;
    Ok(Some(active))
}

fn encode<T: Serialize>(value: &T) -> Result<Vec<u8>, ProjectError> {
    serde_json::to_vec(value).map_err(|error| {
        ProjectError::Storage(StorageError::Database(
            rusqlite::Error::ToSqlConversionFailure(Box::new(error))
        ))
    })
}

fn record_key(id: &str) -> String { format!("{RECORD_PREFIX}{id}") }

fn validate_name(name: &str) -> Result<(), ProjectError> {
    let length = name.trim().chars().count();
    if !(1..=80).contains(&length) { return Err(ProjectError::InvalidName); }
    Ok(())
}

fn validate_id(id: &str) -> Result<(), ProjectError> {
    Uuid::parse_str(id).map(|_| ()).map_err(|_| ProjectError::InvalidData)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn project_create_open_close_and_delete_lifecycle() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProjectManager::new(&mut db);
        let project = manager.create("Test World", "Fresh ASTRAVA project", 10).unwrap();
        assert_eq!(manager.list().unwrap().len(), 1);
        let session = manager.open(&project.id, 20).unwrap();
        assert_eq!(session.project.id, project.id);
        assert!(matches!(manager.open(&project.id, 21), Err(ProjectError::SessionAlreadyOpen)));
        assert_eq!(manager.active().unwrap().unwrap().project.id, project.id);
        manager.rename(&project.id, "Renamed", 30).unwrap();
        assert_eq!(manager.active().unwrap().unwrap().opened_at_unix, 20);
        assert_eq!(manager.close().unwrap().opened_at_unix, 20);
        assert!(manager.active().unwrap().is_none());
        manager.delete(&project.id).unwrap();
        assert!(manager.list().unwrap().is_empty());
    }

    #[test]
    fn cannot_delete_active_project_or_open_unknown_project() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProjectManager::new(&mut db);
        let project = manager.create("Project", "", 1).unwrap();
        manager.open(&project.id, 2).unwrap();
        assert!(matches!(manager.delete(&project.id), Err(ProjectError::SessionAlreadyOpen)));
        assert!(matches!(manager.open("00000000-0000-4000-8000-000000000000", 3), Err(ProjectError::SessionAlreadyOpen)));
    }

    #[test]
    fn validates_names_and_description_length() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProjectManager::new(&mut db);
        assert!(matches!(manager.create(" ", "", 1), Err(ProjectError::InvalidName)));
        assert!(matches!(manager.create("Valid", &"x".repeat(501), 1), Err(ProjectError::DescriptionTooLong)));
    }

    #[test]
    fn reads_legacy_active_project_string() {
        let mut db = SqliteStore::in_memory().unwrap();
        let project = ProjectManager::new(&mut db).create("Legacy", "", 10).unwrap();
        db.put_json(ACTIVE_KEY, &project.id).unwrap();
        let active = ProjectManager::new(&mut db).active().unwrap().unwrap();
        assert_eq!(active.project.id, project.id);
        assert_eq!(active.opened_at_unix, 10);
    }
}
