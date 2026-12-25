//! Shared validation primitives and security policy types.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub enum TrustLevel {
    Official,
    VerifiedCreator,
    UnverifiedCreator,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct IntegrityRecord {
    pub algorithm: String,
    pub digest_hex: String,
}

pub const REQUIRED_PACKAGE_HASH: &str = "SHA-256";
