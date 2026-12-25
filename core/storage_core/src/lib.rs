//! Storage abstractions. SQLite integration will be implemented behind this boundary.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StorageMode {
    LocalOnly,
    OnlineAvailable,
    Offline,
}

pub trait KeyValueStore {
    type Error;

    fn get(&self, key: &str) -> Result<Option<Vec<u8>>, Self::Error>;
    fn put(&mut self, key: &str, value: &[u8]) -> Result<(), Self::Error>;
    fn delete(&mut self, key: &str) -> Result<(), Self::Error>;
}
