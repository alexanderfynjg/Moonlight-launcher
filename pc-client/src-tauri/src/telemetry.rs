use std::time::Duration;

use serde::{Deserialize, Serialize};

use crate::db::AppDb;
use crate::updater::CURRENT_VERSION;

const TELEMETRY_URL: &str = "https://minevex.site/api/client/telemetry";
const TELEMETRY_HOST: &str = "minevex.site";
const CLIENT_ID_KEY: &str = "telemetry_client_id";
const QUEUE_KEY: &str = "telemetry_pending";
const MAX_PENDING: usize = 200;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct TelemetryEntry {
    event: String,
    platform: String,
    version: String,
    client_id: String,
}

/// Generate a fresh random client identifier.
pub fn new_client_id() -> String {
    uuid::Uuid::new_v4().to_string()
}

pub fn client_id(db: &AppDb) -> String {
    if let Some(id) = db.get_kv(CLIENT_ID_KEY).filter(|s| !s.trim().is_empty()) {
        return id;
    }
    let id = new_client_id();
    let _ = db.set_kv(CLIENT_ID_KEY, &id);
    id
}

fn is_allowed(url: &str) -> bool {
    match reqwest::Url::parse(url) {
        Ok(parsed) => parsed.scheme() == "https" && parsed.host_str() == Some(TELEMETRY_HOST),
        Err(_) => false,
    }
}

fn pending(db: &AppDb) -> Vec<TelemetryEntry> {
    db.get_kv(QUEUE_KEY)
        .and_then(|raw| serde_json::from_str::<Vec<TelemetryEntry>>(&raw).ok())
        .unwrap_or_default()
}

fn save_pending(db: &AppDb, entries: &[TelemetryEntry]) {
    if let Ok(json) = serde_json::to_string(entries) {
        let _ = db.set_kv(QUEUE_KEY, &json);
    }
}

fn enqueue(db: &AppDb, entry: &TelemetryEntry) {
    let mut list = pending(db);
    list.push(entry.clone());
    if list.len() > MAX_PENDING {
        let drain = list.len() - MAX_PENDING;
        list.drain(0..drain);
    }
    save_pending(db, &list);
}

fn entry_key(entry: &TelemetryEntry) -> String {
    serde_json::to_string(entry).unwrap_or_default()
}

async fn send(entry: &TelemetryEntry) -> Result<(), String> {
    if !is_allowed(TELEMETRY_URL) {
        return Err("Telemetry endpoint is not allowlisted.".into());
    }
    let http = reqwest::Client::builder()
        .user_agent(format!("Minevex-Client/{}", CURRENT_VERSION))
        .timeout(Duration::from_secs(10))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| e.to_string())?;
    let resp = http
        .post(TELEMETRY_URL)
        .json(entry)
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("Telemetry server returned HTTP {}.", resp.status().as_u16()));
    }
    Ok(())
}

/// Report one event. On failure the event is queued for a later retry and the error is returned.
pub async fn report(
    db: &AppDb,
    event: &str,
    platform: &str,
    version: &str,
    supplied_client_id: &str,
) -> Result<(), String> {
    if !db.get_settings().enable_telemetry {
        return Ok(());
    }
    let entry = TelemetryEntry {
        event: event.to_string(),
        platform: platform.to_string(),
        version: version.to_string(),
        client_id: if supplied_client_id.trim().is_empty() {
            client_id(db)
        } else {
            supplied_client_id.trim().to_string()
        },
    };
    match send(&entry).await {
        Ok(()) => Ok(()),
        Err(e) => {
            enqueue(db, &entry);
            Err(e)
        }
    }
}

/// Fire-and-forget: persist to the retry queue first, then try to flush in the background.
pub fn fire(db: &AppDb, event: &str) {
    if !db.get_settings().enable_telemetry {
        return;
    }
    let entry = TelemetryEntry {
        event: event.to_string(),
        platform: "pc".into(),
        version: CURRENT_VERSION.to_string(),
        client_id: client_id(db),
    };
    enqueue(db, &entry);
    let owned = db.clone();
    tauri::async_runtime::spawn(async move {
        flush(&owned).await;
    });
}

/// Send queued events, removing only entries that were accepted with a 2xx response.
pub async fn flush(db: &AppDb) {
    if !db.get_settings().enable_telemetry {
        return;
    }
    let snapshot = pending(db);
    if snapshot.is_empty() {
        return;
    }
    let mut succeeded = Vec::new();
    for entry in snapshot {
        match send(&entry).await {
            Ok(()) => succeeded.push(entry_key(&entry)),
            Err(_) => break,
        }
    }
    if succeeded.is_empty() {
        return;
    }
    let mut current = pending(db);
    for key in succeeded {
        if let Some(pos) = current.iter().position(|e| entry_key(e) == key) {
            current.remove(pos);
        }
    }
    save_pending(db, &current);
}

/// Startup flush plus a 60 second retry timer. Never awaited by app startup or update install.
pub fn start_flush_loop(db: AppDb) {
    tauri::async_runtime::spawn(async move {
        flush(&db).await;
        loop {
            tokio::time::sleep(Duration::from_secs(60)).await;
            flush(&db).await;
        }
    });
}
