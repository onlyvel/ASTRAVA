//! Metadata and validation primitives for user-owned Bedrock content.
//! File access and import operations are provided by the Android host adapter.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub enum ResourceKind {
    ResourcePack,
    BehaviorPack,
    WorldTemplate,
    SkinPack,
    FontOrUi,
    Unknown,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ResourceRecord {
    pub id: String,
    pub name: String,
    pub kind: ResourceKind,
    pub version: Option<String>,
    pub source_uri: Option<String>,
}
