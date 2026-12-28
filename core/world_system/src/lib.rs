//! Catalog of the world archives ASTRA keeps in its own storage.
//! It never reads or writes the worlds inside Minecraft.

use astrava_storage_core::{SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "worlds/index";
const RECORD_PREFIX: &str = "worlds/item/";
const MAX_WORLDS: usize = 500;
const MAX_NAME_CHARS: usize = 80;

/// What the platform layer read out of a world archive.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct WorldDetails {
    /// Name stored inside the world.
    #[serde(default)]
    pub level_name: String,
    #[serde(default)]
    pub game_mode: Option<String>,
    #[serde(default)]
    pub last_played_unix: Option<u64>,
    /// Game version that last saved the world.
    #[serde(default)]
    pub game_version: Option<String>,
    #[serde(default)]
    pub size_bytes: u64,
    #[serde(default)]
    pub behavior_packs: u32,
    #[serde(default)]
    pub resource_packs: u32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct WorldRecord {
    pub id: String,
    /// Name shown in ASTRA. Renaming changes this, not the file.
    pub name: String,
    pub imported_at_unix: u64,
    #[serde(flatten)]
    pub details: WorldDetails,
}

#[derive(Debug, Error)]
pub enum WorldError {
    #[error(transparent)]
    Storage(#[from] StorageError),
    #[error("world name must contain between 1 and 80 characters")]
    InvalidName,
    #[error("world was not found")]
    NotFound,
    #[error("world catalog limit reached")]
    LimitReached,
    #[error("world identifier is invalid")]
    InvalidId,
    #[error("this world is already in the library")]
    Duplicate,
}

pub struct WorldManager<'a> {
    store: &'a mut SqliteStore,
}

impl<'a> WorldManager<'a> {
    pub fn new(store: &'a mut SqliteStore) -> Self {
        Self { store }
    }

    /// Most recently imported first.
    pub fn list(&self) -> Result<Vec<WorldRecord>, WorldError> {
        let mut items = Vec::new();
        for id in self.index()? {
            if let Some(item) = self.store.get_json::<WorldRecord>(&record_key(&id))? {
                items.push(item);
            }
        }
        items.sort_by(|a, b| b.imported_at_unix.cmp(&a.imported_at_unix));
        Ok(items)
    }

    pub fn add(&mut self, details: WorldDetails, now_unix: u64) -> Result<WorldRecord, WorldError> {
        let mut ids = self.index()?;
        if ids.len() >= MAX_WORLDS {
            return Err(WorldError::LimitReached);
        }
        let mut details = details;
        details.level_name = clip(details.level_name.trim());
        // The same export imported twice describes itself identically.
        if self.list()?.iter().any(|world| world.details == details) {
            return Err(WorldError::Duplicate);
        }
        let name = if details.level_name.is_empty() {
            "Unnamed world".to_owned()
        } else {
            details.level_name.clone()
        };
        let record = WorldRecord {
            id: Uuid::new_v4().to_string(),
            name,
            imported_at_unix: now_unix,
            details,
        };
        ids.push(record.id.clone());
        self.save(&record, Some(&ids))?;
        Ok(record)
    }

    pub fn rename(&mut self, id: &str, name: &str) -> Result<WorldRecord, WorldError> {
        let name = name.trim();
        if name.is_empty() || name.chars().count() > MAX_NAME_CHARS {
            return Err(WorldError::InvalidName);
        }
        let mut record = self.get(id)?;
        record.name = name.to_owned();
        self.save(&record, None)?;
        Ok(record)
    }

    pub fn remove(&mut self, id: &str) -> Result<(), WorldError> {
        validate_id(id)?;
        let mut ids = self.index()?;
        if !ids.iter().any(|stored| stored == id) {
            return Err(WorldError::NotFound);
        }
        ids.retain(|stored| stored != id);
        let index = serde_json::to_vec(&ids).map_err(StorageError::Serialization)?;
        self.store.apply_batch(
            &[(INDEX_KEY, index.as_slice())],
            &[record_key(id).as_str()],
        )?;
        Ok(())
    }

    fn get(&self, id: &str) -> Result<WorldRecord, WorldError> {
        validate_id(id)?;
        self.store
            .get_json(&record_key(id))?
            .ok_or(WorldError::NotFound)
    }

    fn index(&self) -> Result<Vec<String>, WorldError> {
        Ok(self.store.get_json(INDEX_KEY)?.unwrap_or_default())
    }

    fn save(&mut self, record: &WorldRecord, ids: Option<&[String]>) -> Result<(), WorldError> {
        let encoded = serde_json::to_vec(record).map_err(StorageError::Serialization)?;
        let key = record_key(&record.id);
        match ids {
            Some(ids) => {
                let index = serde_json::to_vec(ids).map_err(StorageError::Serialization)?;
                self.store.apply_batch(
                    &[
                        (key.as_str(), encoded.as_slice()),
                        (INDEX_KEY, index.as_slice()),
                    ],
                    &[],
                )?;
            }
            None => self
                .store
                .apply_batch(&[(key.as_str(), encoded.as_slice())], &[])?,
        }
        Ok(())
    }
}

fn clip(text: &str) -> String {
    text.chars().take(MAX_NAME_CHARS).collect()
}

fn record_key(id: &str) -> String {
    format!("{RECORD_PREFIX}{id}")
}

fn validate_id(id: &str) -> Result<(), WorldError> {
    Uuid::parse_str(id)
        .map(|_| ())
        .map_err(|_| WorldError::InvalidId)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn details(name: &str) -> WorldDetails {
        WorldDetails {
            level_name: name.into(),
            size_bytes: 42,
            ..WorldDetails::default()
        }
    }

    #[test]
    fn adds_renames_lists_and_removes() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut worlds = WorldManager::new(&mut db);
        let first = worlds.add(details("Survival"), 1).unwrap();
        worlds.add(details("  "), 2).unwrap();
        let listed = worlds.list().unwrap();
        assert_eq!(listed[0].name, "Unnamed world");
        assert_eq!(listed[1].details.size_bytes, 42);
        let renamed = worlds.rename(&first.id, " Base ").unwrap();
        assert_eq!(renamed.name, "Base");
        assert_eq!(renamed.details.level_name, "Survival");
        worlds.remove(&first.id).unwrap();
        assert_eq!(worlds.list().unwrap().len(), 1);
        assert!(matches!(worlds.remove(&first.id), Err(WorldError::NotFound)));
        assert!(matches!(
            worlds.add(details(""), 3),
            Err(WorldError::Duplicate)
        ));
    }

    #[test]
    fn rejects_bad_names_and_ids() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut worlds = WorldManager::new(&mut db);
        let world = worlds.add(details("A"), 1).unwrap();
        assert!(matches!(
            worlds.rename(&world.id, " "),
            Err(WorldError::InvalidName)
        ));
        assert!(matches!(
            worlds.rename("../x", "B"),
            Err(WorldError::InvalidId)
        ));
    }
}
