//! Profile persistence and validation. UI code must use the System API, not this crate directly.

use astrava_storage_core::{KeyValueStore, SqliteStore, StorageError};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use uuid::Uuid;

const INDEX_KEY: &str = "profiles/index";
const PROFILE_KEY_PREFIX: &str = "profiles/item/";
const MAX_PROFILES: usize = 100;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Profile {
    pub id: String,
    pub name: String,
    pub description: String,
    pub schema_version: u16,
    pub settings: serde_json::Value,
    pub created_at_unix: u64,
    pub updated_at_unix: u64,
}

#[derive(Debug, Error)]
pub enum ProfileError {
    #[error(transparent)]
    Storage(#[from] StorageError),
    #[error("profile name must contain between 1 and 64 characters")]
    InvalidName,
    #[error("profile description exceeds 240 characters")]
    DescriptionTooLong,
    #[error("profile not found")]
    NotFound,
    #[error("profile limit reached")]
    LimitReached,
    #[error("profile data is invalid")]
    InvalidData,
}

pub struct ProfileManager<'a> {
    store: &'a mut SqliteStore,
}

impl<'a> ProfileManager<'a> {
    pub fn new(store: &'a mut SqliteStore) -> Self {
        Self { store }
    }

    pub fn list(&self) -> Result<Vec<Profile>, ProfileError> {
        let ids: Vec<String> = self.store
            .get_json(INDEX_KEY)?
            .unwrap_or_default();
        let mut profiles = Vec::with_capacity(ids.len());
        for id in ids {
            if let Some(profile) = self.store.get_json::<Profile>(&profile_key(&id))? {
                profiles.push(profile);
            }
        }
        profiles.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
        Ok(profiles)
    }

    pub fn create(
        &mut self,
        name: &str,
        description: &str,
        settings: serde_json::Value,
        now_unix: u64,
    ) -> Result<Profile, ProfileError> {
        validate_name(name)?;
        if description.chars().count() > 240 {
            return Err(ProfileError::DescriptionTooLong);
        }

        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if ids.len() >= MAX_PROFILES {
            return Err(ProfileError::LimitReached);
        }

        let profile = Profile {
            id: Uuid::new_v4().to_string(),
            name: name.trim().to_owned(),
            description: description.trim().to_owned(),
            schema_version: 1,
            settings,
            created_at_unix: now_unix,
            updated_at_unix: now_unix,
        };

        ids.push(profile.id.clone());
        self.store.put_json(&profile_key(&profile.id), &profile)?;
        self.store.put_json(INDEX_KEY, &ids)?;
        Ok(profile)
    }

    pub fn get(&self, id: &str) -> Result<Profile, ProfileError> {
        validate_id(id)?;
        self.store
            .get_json(&profile_key(id))?
            .ok_or(ProfileError::NotFound)
    }

    pub fn rename(
        &mut self,
        id: &str,
        new_name: &str,
        now_unix: u64,
    ) -> Result<Profile, ProfileError> {
        validate_id(id)?;
        validate_name(new_name)?;
        let mut profile = self.get(id)?;
        profile.name = new_name.trim().to_owned();
        profile.updated_at_unix = now_unix;
        self.store.put_json(&profile_key(id), &profile)?;
        Ok(profile)
    }

    pub fn update_settings(
        &mut self,
        id: &str,
        settings: serde_json::Value,
        now_unix: u64,
    ) -> Result<Profile, ProfileError> {
        validate_id(id)?;
        let mut profile = self.get(id)?;
        profile.settings = settings;
        profile.updated_at_unix = now_unix;
        self.store.put_json(&profile_key(id), &profile)?;
        Ok(profile)
    }

    pub fn delete(&mut self, id: &str) -> Result<(), ProfileError> {
        validate_id(id)?;
        let mut ids: Vec<String> = self.store.get_json(INDEX_KEY)?.unwrap_or_default();
        if !ids.iter().any(|stored| stored == id) {
            return Err(ProfileError::NotFound);
        }
        ids.retain(|stored| stored != id);
        self.store.delete(&profile_key(id))?;
        self.store.put_json(INDEX_KEY, &ids)?;
        Ok(())
    }
}

fn profile_key(id: &str) -> String {
    format!("{PROFILE_KEY_PREFIX}{id}")
}

fn validate_name(name: &str) -> Result<(), ProfileError> {
    let length = name.trim().chars().count();
    if !(1..=64).contains(&length) {
        return Err(ProfileError::InvalidName);
    }
    Ok(())
}

fn validate_id(id: &str) -> Result<(), ProfileError> {
    Uuid::parse_str(id).map(|_| ()).map_err(|_| ProfileError::InvalidData)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn creates_lists_renames_and_deletes_profile() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProfileManager::new(&mut db);
        let created = manager.create(
            "Survival", "Main world settings",
            serde_json::json!({"mode":"balanced"}), 100,
        ).unwrap();

        assert_eq!(manager.list().unwrap().len(), 1);
        let renamed = manager.rename(&created.id, "Creative", 120).unwrap();
        assert_eq!(renamed.name, "Creative");
        manager.delete(&created.id).unwrap();
        assert!(manager.list().unwrap().is_empty());
    }

    #[test]
    fn updates_profile_settings() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProfileManager::new(&mut db);
        let profile = manager.create("Lite", "", serde_json::json!({}), 1).unwrap();
        let updated = manager.update_settings(
            &profile.id, serde_json::json!({"performance":"lite"}), 2,
        ).unwrap();
        assert_eq!(updated.settings["performance"], "lite");
        assert_eq!(updated.created_at_unix, 1);
    }

    #[test]
    fn rejects_invalid_names_and_ids() {
        let mut db = SqliteStore::in_memory().unwrap();
        let mut manager = ProfileManager::new(&mut db);
        assert!(matches!(
            manager.create("  ", "", serde_json::json!({}), 1),
            Err(ProfileError::InvalidName)
        ));
        assert!(matches!(manager.get("../bad"), Err(ProfileError::InvalidData)));
    }
}
