//! Offline-first SQLite storage boundary for ASTRAVA.
//! Keep database access inside this crate; platform/UI layers use typed services.

use rusqlite::{params, Connection, OptionalExtension};
use std::{path::Path, time::Duration};
use thiserror::Error;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StorageMode { LocalOnly, OnlineAvailable, Offline }

#[derive(Debug, Error)]
pub enum StorageError {
    #[error("SQLite operation failed: {0}")]
    Database(#[from] rusqlite::Error),
    #[error("JSON serialization failed: {0}")]
    Serialization(#[from] serde_json::Error),
    #[error("storage key must not be empty")]
    EmptyKey,
    #[error("storage key exceeds 512 bytes")]
    KeyTooLong,
    #[error("stored value exceeds 4 MiB")]
    ValueTooLarge,
    #[error("database schema version {found} is newer than supported version {supported}")]
    UnsupportedSchema { found: i64, supported: i64 },
}

pub trait KeyValueStore {
    type Error;
    fn get(&self, key: &str) -> Result<Option<Vec<u8>>, Self::Error>;
    fn put(&mut self, key: &str, value: &[u8]) -> Result<(), Self::Error>;
    fn delete(&mut self, key: &str) -> Result<(), Self::Error>;
}

pub struct SqliteStore { connection: Connection }

impl SqliteStore {
    pub const SCHEMA_VERSION: i64 = 1;
    const MAX_VALUE_BYTES: usize = 4 * 1024 * 1024;

    pub fn open(path: impl AsRef<Path>) -> Result<Self, StorageError> {
        Self::configure(Connection::open(path)?)
    }

    pub fn in_memory() -> Result<Self, StorageError> {
        Self::configure(Connection::open_in_memory()?)
    }

    fn configure(connection: Connection) -> Result<Self, StorageError> {
        connection.busy_timeout(Duration::from_secs(5))?;
        connection.execute_batch(
            "PRAGMA foreign_keys = ON;
             PRAGMA journal_mode = WAL;
             PRAGMA synchronous = NORMAL;",
        )?;
        let found: i64 = connection.pragma_query_value(None, "user_version", |row| row.get(0))?;
        if found > Self::SCHEMA_VERSION {
            return Err(StorageError::UnsupportedSchema { found, supported: Self::SCHEMA_VERSION });
        }
        if found < 1 {
            let tx = connection.unchecked_transaction()?;
            tx.execute_batch(
                "CREATE TABLE IF NOT EXISTS kv_store (
                    key TEXT PRIMARY KEY NOT NULL,
                    value BLOB NOT NULL,
                    updated_at INTEGER NOT NULL DEFAULT (unixepoch())
                 );
                 CREATE INDEX IF NOT EXISTS idx_kv_store_updated_at ON kv_store(updated_at);
                 PRAGMA user_version = 1;",
            )?;
            tx.commit()?;
        }
        Ok(Self { connection })
    }

    pub fn schema_version(&self) -> Result<i64, StorageError> {
        Ok(self.connection.pragma_query_value(None, "user_version", |row| row.get(0))?)
    }

    pub fn put_json<T: serde::Serialize>(&mut self, key: &str, value: &T) -> Result<(), StorageError> {
        let bytes = serde_json::to_vec(value)
            .map_err(|e| StorageError::Database(rusqlite::Error::ToSqlConversionFailure(Box::new(e))))?;
        self.put(key, &bytes)
    }

    pub fn get_json<T: serde::de::DeserializeOwned>(&self, key: &str) -> Result<Option<T>, StorageError> {
        self.get(key)?
            .map(|bytes| serde_json::from_slice(&bytes).map_err(|e| {
                StorageError::Database(rusqlite::Error::FromSqlConversionFailure(
                    0, rusqlite::types::Type::Blob, Box::new(e),
                ))
            }))
            .transpose()
    }

    /// Applies key-value writes and deletes as one SQLite transaction.
    /// All keys and values are validated before the transaction begins.
    pub fn apply_batch(&mut self, puts: &[(&str, &[u8])], deletes: &[&str]) -> Result<(), StorageError> {
        for (key, value) in puts {
            Self::validate_key(key)?;
            if value.len() > Self::MAX_VALUE_BYTES { return Err(StorageError::ValueTooLarge); }
        }
        for key in deletes { Self::validate_key(key)?; }

        let tx = self.connection.transaction()?;
        for (key, value) in puts {
            tx.execute(
                "INSERT INTO kv_store(key, value, updated_at) VALUES (?1, ?2, unixepoch())
                 ON CONFLICT(key) DO UPDATE SET value=excluded.value, updated_at=excluded.updated_at",
                params![key, value],
            )?;
        }
        for key in deletes { tx.execute("DELETE FROM kv_store WHERE key=?1", [key])?; }
        tx.commit()?;
        Ok(())
    }

    fn validate_key(key: &str) -> Result<(), StorageError> {
        if key.trim().is_empty() { return Err(StorageError::EmptyKey); }
        if key.len() > 512 { return Err(StorageError::KeyTooLong); }
        Ok(())
    }
}

impl KeyValueStore for SqliteStore {
    type Error = StorageError;

    fn get(&self, key: &str) -> Result<Option<Vec<u8>>, Self::Error> {
        Self::validate_key(key)?;
        Ok(self.connection.query_row("SELECT value FROM kv_store WHERE key=?1", [key], |row| row.get(0)).optional()?)
    }

    fn put(&mut self, key: &str, value: &[u8]) -> Result<(), Self::Error> {
        self.apply_batch(&[(key, value)], &[])
    }

    fn delete(&mut self, key: &str) -> Result<(), Self::Error> {
        self.apply_batch(&[], &[key])
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stores_and_reads_bytes() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put("settings/theme", b"dark").unwrap();
        assert_eq!(db.get("settings/theme").unwrap(), Some(b"dark".to_vec()));
    }

    #[test]
    fn upsert_replaces_existing_value() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put("key", b"old").unwrap();
        db.put("key", b"new").unwrap();
        assert_eq!(db.get("key").unwrap(), Some(b"new".to_vec()));
    }

    #[test]
    fn delete_removes_value() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put("key", b"value").unwrap();
        db.delete("key").unwrap();
        assert_eq!(db.get("key").unwrap(), None);
    }

    #[test]
    fn json_round_trip() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put_json("profile/current", &serde_json::json!({"name":"Survival"})).unwrap();
        let value: serde_json::Value = db.get_json("profile/current").unwrap().unwrap();
        assert_eq!(value["name"], "Survival");
    }

    #[test]
    fn batch_writes_and_deletes_atomically() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put("old", b"keep").unwrap();
        db.apply_batch(&[("new-a", b"a"), ("new-b", b"b")], &["old"]).unwrap();
        assert_eq!(db.get("old").unwrap(), None);
        assert_eq!(db.get("new-a").unwrap(), Some(b"a".to_vec()));
        assert_eq!(db.get("new-b").unwrap(), Some(b"b".to_vec()));
    }

    #[test]
    fn batch_validation_prevents_partial_changes() {
        let mut db = SqliteStore::in_memory().unwrap();
        db.put("existing", b"stable").unwrap();
        let too_large = vec![0; SqliteStore::MAX_VALUE_BYTES + 1];
        assert!(matches!(db.apply_batch(&[("existing", b"changed"), ("large", &too_large)], &[]), Err(StorageError::ValueTooLarge)));
        assert_eq!(db.get("existing").unwrap(), Some(b"stable".to_vec()));
    }

    #[test]
    fn rejects_empty_keys_and_large_values() {
        let mut db = SqliteStore::in_memory().unwrap();
        assert!(matches!(db.put(" ", b"x"), Err(StorageError::EmptyKey)));
        assert!(matches!(db.put("large", &vec![0; SqliteStore::MAX_VALUE_BYTES + 1]), Err(StorageError::ValueTooLarge)));
    }

    #[test]
    fn starts_at_supported_schema_version() {
        let db = SqliteStore::in_memory().unwrap();
        assert_eq!(db.schema_version().unwrap(), SqliteStore::SCHEMA_VERSION);
    }
}
