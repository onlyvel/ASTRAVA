//! Module lifecycle and permission model.
//! This crate does not execute untrusted module code yet.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub enum ModuleState {
    Discovered,
    Validated,
    Enabled,
    Disabled,
    Rejected,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModuleDescriptor {
    pub id: String,
    pub version: String,
    pub display_name: String,
    pub state: ModuleState,
    pub requested_permissions: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PermissionDecision {
    pub permission: String,
    pub granted: bool,
}
