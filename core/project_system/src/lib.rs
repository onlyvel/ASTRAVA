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

pub struct ProjectManager<'a> {
    store: &'a mut SqliteStore,
}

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
        self.store.put_json(&record_key(&project.id), &project)?;
        self.store.put_json(INDEX_KEY, &ids)?;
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
        if self.store.get_json::<String>(ACTIVE_KEY)?.is_some() {
            return Err(ProjectError::SessionAlreadyOpen);
        }
        let mut project = self.get(id)?;
        project.last_opened_at_unix = Some(now);
        project.updated_at_unix = now;
        self.store.put_json(&record_key(id), &project)?;
        self.store.put_json(ACTIVE_KEY, &id.to_owned())?;
        Ok(ProjectSession { project, opened_at_unix: now })
    }

    pub fn active(&self) -> Result<Option<ProjectSession>, ProjectError> {
        let Some(id) = self.store.get_json::<String>(ACTIVE_KEY)? else { return Ok(None); };
        let project = self.get(&id)?;
        Ok(Some(ProjectSession {
            opened_at_unix: project.last_opened_at_unix.unwrap_or(project.updated_at_unix),
            project,
        }))
    }

    pub fn close(&mut self) -> Result<ProjectSession, ProjectError> {
        let id = self.store.get_json::<String>(ACTIVE_KEY)?.ok_or(ProjectError::NoActiveSession)?;
        let project = self.get(&id)?;
        self.store.delete(ACTIVE_KEY)?;
        Ok(ProjectSession {
            opened_at_unix: project.last_opened_at_unix.unwrap_or(project.updated_at_unix),
            project,
        })
    }

    pub fn delete(&mut self, id: &str) -> Result<(), ProjectError> {
        validate_id(id)?;
        if self.store.get_json::<String>(ACTIVE_KEY)?.as_deref() == Some(id) {
            return Err(ProjectError::SessionAlreadyOpen);
        }
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if !ids.iter().any(|stored| stored == id) { return Err(ProjectError::NotFound); }
        ids.retain(|stored| stored != id);
        self.store.delete(&record_key(id))?;
        self.store.put_json(INDEX_KEY, &ids)?;
        Ok(())
    }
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
        manager.close().unwrap();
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
}
