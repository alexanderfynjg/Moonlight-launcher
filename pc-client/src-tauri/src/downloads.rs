//! Tracks real byte-level progress for downloads started by the launcher.
//!
//! The tracker only reports bytes actually read from a response stream. When a
//! server does not expose a content length, `total_bytes` and `percent` stay
//! `None` so the UI renders an indeterminate state instead of inventing numbers.

use std::collections::HashSet;
use std::sync::Mutex;

use tauri::{AppHandle, Emitter};

use crate::models::DownloadProgress;

pub const DOWNLOADS_CHANGE_EVENT: &str = "downloads:change";

#[derive(Default)]
pub struct DownloadTracker {
    items: Mutex<Vec<DownloadProgress>>,
    cancelled: Mutex<HashSet<String>>,
}

impl DownloadTracker {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn list(&self) -> Vec<DownloadProgress> {
        self.items.lock().unwrap().clone()
    }

    pub fn is_cancelled(&self, id: &str) -> bool {
        self.cancelled.lock().unwrap().contains(id)
    }

    /// Begin (or restart) a download. `total_bytes` is only set when the server
    /// actually reported a size; no placeholder percentage is generated.
    pub fn start(&self, app: &AppHandle, id: &str, label: &str, total_bytes: Option<u64>) {
        {
            self.cancelled.lock().unwrap().remove(id);
            let mut items = self.items.lock().unwrap();
            items.retain(|item| item.id != id);
            items.push(DownloadProgress {
                id: id.to_string(),
                label: label.to_string(),
                bytes_downloaded: 0,
                total_bytes,
                percent: if total_bytes.unwrap_or(0) > 0 { Some(0) } else { None },
                status: "downloading".into(),
                error: None,
            });
        }
        self.emit(app);
    }

    /// Record bytes read from the response stream.
    pub fn progress(&self, app: &AppHandle, id: &str, bytes_downloaded: u64, total_bytes: Option<u64>) {
        let changed = {
            let mut items = self.items.lock().unwrap();
            let Some(item) = items.iter_mut().find(|item| item.id == id) else {
                return;
            };
            item.bytes_downloaded = bytes_downloaded;
            if total_bytes.is_some() {
                item.total_bytes = total_bytes;
            }
            item.percent = match item.total_bytes {
                Some(total) if total > 0 => {
                    Some(((bytes_downloaded as f64 / total as f64) * 100.0).min(100.0) as u8)
                }
                _ => None,
            };
            true
        };
        if changed {
            self.emit(app);
        }
    }

    /// Move a download to verifying/completed/failed/cancelled. Keeps the last
    /// byte counts so the UI can still show how far it got on failure.
    pub fn set_status(&self, app: &AppHandle, id: &str, status: &str, error: Option<String>) {
        let changed = {
            let mut items = self.items.lock().unwrap();
            let Some(item) = items.iter_mut().find(|item| item.id == id) else {
                return;
            };
            item.status = status.to_string();
            item.error = error;
            if status == "completed" {
                item.percent = Some(100);
            }
            true
        };
        if changed {
            self.emit(app);
        }
    }

    /// Mark a download as cancelled and ask the active stream to stop.
    pub fn cancel(&self, app: &AppHandle, id: &str) {
        self.cancelled.lock().unwrap().insert(id.to_string());
        self.set_status(app, id, "cancelled", None);
    }

    /// A cancelled download must not be flipped back to failed by its stream.
    pub fn fail_if_active(&self, app: &AppHandle, id: &str, message: &str) {
        if !self.is_cancelled(id) {
            self.set_status(app, id, "failed", Some(message.to_string()));
        }
    }

    fn emit(&self, app: &AppHandle) {
        let _ = app.emit(DOWNLOADS_CHANGE_EVENT, self.list());
    }
}
