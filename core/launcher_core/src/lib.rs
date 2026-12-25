//! ASTRAVA launcher orchestration core.
//! Platform-specific operations must be supplied through explicit adapters.

pub mod dispatch;

use serde::{Deserialize, Serialize};
use uuid::Uuid;

pub const API_MAJOR: u16 = 1;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SystemRequest<T> {
    pub request_id: String,
    pub api_major: u16,
    pub action: String,
    pub payload: T,
}

impl<T> SystemRequest<T> {
    pub fn new(action: impl Into<String>, payload: T) -> Self {
        Self {
            request_id: Uuid::new_v4().to_string(),
            api_major: API_MAJOR,
            action: action.into(),
            payload,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ResponseStatus {
    Ok,
    Error,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SystemError {
    pub code: String,
    pub message: String,
    pub retryable: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SystemResponse<T> {
    pub request_id: String,
    pub api_major: u16,
    pub status: ResponseStatus,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<SystemError>,
}
