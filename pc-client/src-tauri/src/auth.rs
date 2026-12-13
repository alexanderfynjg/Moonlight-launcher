use chrono::Utc;
use md5::{Digest, Md5};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs;
use std::sync::{Arc, Mutex};
use tauri::{AppHandle, WebviewUrl, WebviewWindowBuilder};
use tokio::sync::oneshot;

use crate::db::{app_data_dir, AppDb};
use crate::models::AccountRecord;

const REDIRECT_URI: &str = "https://login.live.com/oauth20_desktop.srf";
const SCOPE: &str = "XboxLive.signin offline_access";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StoredMsTokens {
    pub ms_access_token: String,
    pub ms_refresh_token: String,
    pub mc_access_token: String,
    pub expires_at: i64,
}

pub fn validate_mc_username(raw: &str) -> Result<String, String> {
    let v = raw.trim().to_string();
    if v.len() < 3 || v.len() > 16 {
        return Err("Minecraft usernames must be between 3 and 16 characters.".into());
    }
    if !v.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err("Usernames may only contain letters (A-Z), numbers (0-9), and underscores (_).".into());
    }
    Ok(v)
}

pub fn generate_offline_uuid(username: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(format!("OfflinePlayer:{}", username).as_bytes());
    let mut bytes = hasher.finalize();
    bytes[6] = (bytes[6] & 0x0f) | 0x30;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    let h = hex::encode(bytes);
    format!("{}-{}-{}-{}-{}", &h[0..8], &h[8..12], &h[12..16], &h[16..20], &h[20..32])
}

pub fn create_offline_account(db: &AppDb, raw_username: &str) -> Result<AccountRecord, String> {
    let username = validate_mc_username(raw_username)?;
    let now = Utc::now().to_rfc3339();
    if let Some(mut existing) = db.list_accounts().into_iter().find(|a| a.account_type == "offline" && a.username.eq_ignore_ascii_case(&username)) {
        existing.username = username;
        existing.last_used_at = now;
        db.upsert_account(&existing)?;
        db.set_kv("active_account_id", &existing.id)?;
        return Ok(existing);
    }
    let uuid = generate_offline_uuid(&username);
    let acc = AccountRecord {
        id: format!("offline_{}", &uuid.replace('-', "")[0..16]),
        account_type: "offline".into(),
        username,
        uuid,
        skin_url: None,
        has_minecraft_entitlement: false,
        last_used_at: now.clone(),
        created_at: now,
    };
    db.upsert_account(&acc)?;
    db.set_kv("active_account_id", &acc.id)?;
    Ok(acc)
}

/// Authenticates an Ely.by account via https://authserver.ely.by/auth/authenticate
pub async fn sign_in_elyby(db: &AppDb, raw_login: &str, password: &str) -> Result<AccountRecord, String> {
    let login = raw_login.trim();
    if login.is_empty() || password.is_empty() {
        return Err("Enter your Ely.by username/email and password.".into());
    }
    let http = reqwest::Client::new();
    let payload = serde_json::json!({
        "username": login,
        "password": password,
        "clientToken": format!("minevex-pc-{}", Utc::now().timestamp_millis()),
        "requestUser": false
    });
    let resp = http
        .post("https://authserver.ely.by/auth/authenticate")
        .header("User-Agent", "MinevexClient/1.0")
        .json(&payload)
        .send()
        .await
        .map_err(|e| format!("Could not reach Ely.by auth server: {}", e))?;
    let status = resp.status();
    let body: serde_json::Value = resp
        .json()
        .await
        .map_err(|_| format!("Invalid response from Ely.by (HTTP {})", status.as_u16()))?;
    if !status.is_success() {
        let msg = body["errorMessage"]
            .as_str()
            .or_else(|| body["error"].as_str())
            .unwrap_or("Invalid Ely.by credentials.");
        return Err(msg.to_string());
    }
    let access_token = body["accessToken"]
        .as_str()
        .filter(|s| !s.is_empty())
        .ok_or_else(|| "Ely.by did not return an access token.".to_string())?
        .to_string();
    let prof = &body["selectedProfile"];
    let username = prof["name"]
        .as_str()
        .filter(|s| !s.is_empty())
        .ok_or_else(|| "Ely.by profile username missing.".to_string())?
        .to_string();
    let raw_id = prof["id"]
        .as_str()
        .filter(|s| !s.is_empty())
        .ok_or_else(|| "Ely.by profile UUID missing.".to_string())?;
    let clean_hex: String = raw_id.chars().filter(|c| c.is_ascii_hexdigit()).collect();
    let uuid = if clean_hex.len() == 32 {
        format!(
            "{}-{}-{}-{}-{}",
            &clean_hex[0..8], &clean_hex[8..12], &clean_hex[12..16], &clean_hex[16..20], &clean_hex[20..32]
        )
    } else {
        raw_id.to_string()
    };

    let now = Utc::now().to_rfc3339();
    let acc_id = format!("elyby_{}", &clean_hex.chars().take(16).collect::<String>());
    let acc = AccountRecord {
        id: acc_id.clone(),
        account_type: "elyby".into(),
        username: username.clone(),
        uuid,
        skin_url: Some(format!("https://skinsystem.ely.by/skins/{}.png", username)),
        has_minecraft_entitlement: true,
        last_used_at: now.clone(),
        created_at: now,
    };
    save_ms_tokens(
        &acc_id,
        &StoredMsTokens {
            ms_access_token: String::new(),
            ms_refresh_token: String::new(),
            mc_access_token: access_token,
            expires_at: Utc::now().timestamp() + 86400 * 30,
        },
    )?;
    db.upsert_account(&acc)?;
    db.set_kv("active_account_id", &acc.id)?;
    Ok(acc)
}

fn vault_file() -> std::path::PathBuf {
    app_data_dir().join("ms_tokens.json")
}

pub fn save_ms_tokens(account_id: &str, tokens: &StoredMsTokens) -> Result<(), String> {
    let path = vault_file();
    let mut map = load_ms_token_map(&path);
    map.insert(account_id.to_string(), tokens.clone());
    let json = serde_json::to_string(&map).map_err(|e| e.to_string())?;
    crate::db::atomic_write_json_with_backup(&path, &json)
}

fn load_ms_token_map(path: &std::path::Path) -> HashMap<String, StoredMsTokens> {
    let bak = path.with_file_name("ms_tokens.json.bak");
    for candidate in [path, bak.as_path()] {
        if let Ok(raw) = fs::read_to_string(candidate) {
            if let Ok(map) = serde_json::from_str::<HashMap<String, StoredMsTokens>>(&raw) {
                return map;
            }
        }
    }
    HashMap::new()
}

pub fn load_ms_tokens(account_id: &str) -> Option<StoredMsTokens> {
    let map = load_ms_token_map(&vault_file());
    map.get(account_id).cloned()
}

pub fn delete_ms_tokens(account_id: &str) {
    let path = vault_file();
    let mut map = load_ms_token_map(&path);
    if map.remove(account_id).is_some() {
        if let Ok(json) = serde_json::to_string(&map) {
            let _ = crate::db::atomic_write_json_with_backup(&path, &json);
        }
    }
}

pub async fn sign_in_microsoft(app: &AppHandle, db: &AppDb) -> Result<AccountRecord, String> {
    let client_id = db.get_settings().microsoft_client_id;
    let auth_url = format!(
        "https://login.live.com/oauth20_authorize.srf?client_id={}&response_type=code&redirect_uri={}&scope={}&prompt=select_account",
        urlencoding::encode(&client_id),
        urlencoding::encode(REDIRECT_URI),
        urlencoding::encode(SCOPE)
    );

    let (tx, rx) = oneshot::channel::<Result<String, String>>();
    let tx_cell = Arc::new(Mutex::new(Some(tx)));
    let tx_nav = tx_cell.clone();
    let tx_close = tx_cell.clone();

    let label = format!("ms-auth-{}", Utc::now().timestamp_millis());
    let parsed_url: tauri::Url = auth_url.parse().map_err(|e| format!("Invalid OAuth URL: {:?}", e))?;
    let win = WebviewWindowBuilder::new(app, &label, WebviewUrl::External(parsed_url))
        .title("Sign in with Microsoft | Minevex Client")
        .inner_size(520.0, 680.0)
        .center()
        .on_navigation(move |url| {
            let s = url.as_str();
            if s.starts_with(REDIRECT_URI) {
                let mut code: Option<String> = None;
                let mut err: Option<String> = None;
                for (k, v) in url.query_pairs() {
                    if k == "code" { code = Some(v.to_string()); }
                    if k == "error_description" || k == "error" { err = Some(v.to_string()); }
                }
                if let Some(sender) = tx_nav.lock().unwrap().take() {
                    let _ = sender.send(code.ok_or_else(|| err.unwrap_or_else(|| "Microsoft sign-in cancelled.".into())));
                }
                return false;
            }
            true
        })
        .build()
        .map_err(|e| format!("Could not open Microsoft sign-in window: {}", e))?;

    win.on_window_event(move |ev| {
        if let tauri::WindowEvent::Destroyed = ev {
            if let Some(sender) = tx_close.lock().unwrap().take() {
                let _ = sender.send(Err("Microsoft sign-in window was closed.".into()));
            }
        }
    });

    let code = rx.await.map_err(|_| "Sign-in cancelled.".to_string())??;
    let _ = win.close();

    // Exchange code -> MS Token -> XBL -> XSTS -> MC Token -> Entitlement -> Profile
    let http = reqwest::Client::new();
    let tok: serde_json::Value = http
        .post("https://login.live.com/oauth20_token.srf")
        .form(&[
            ("client_id", client_id.as_str()),
            ("code", code.as_str()),
            ("grant_type", "authorization_code"),
            ("redirect_uri", REDIRECT_URI),
            ("scope", SCOPE),
        ])
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;

    let ms_access = tok["access_token"].as_str().ok_or("Missing Microsoft access token")?.to_string();
    let ms_refresh = tok["refresh_token"].as_str().unwrap_or("").to_string();

    let (acc, tokens) = acquire_minecraft_tokens(&http, &ms_access, &ms_refresh).await?;
    db.upsert_account(&acc)?;
    save_ms_tokens(&acc.id, &tokens)?;
    db.set_kv("active_account_id", &acc.id)?;
    Ok(acc)
}

/// Exchange a Microsoft access token for Minecraft Services credentials and the Java profile.
/// Kept free of persistence side effects so sign-in and refresh share the exact same chain.
async fn acquire_minecraft_tokens(
    http: &reqwest::Client,
    ms_access: &str,
    ms_refresh: &str,
) -> Result<(AccountRecord, StoredMsTokens), String> {
    let xbl: serde_json::Value = http
        .post("https://user.auth.xboxlive.com/user/authenticate")
        .json(&serde_json::json!({
            "Properties": { "AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": format!("d={}", ms_access) },
            "RelyingParty": "http://auth.xboxlive.com",
            "TokenType": "JWT"
        }))
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;

    let xbl_tok = xbl["Token"].as_str().ok_or("Xbox Live auth failed")?;
    let uhs = xbl["DisplayClaims"]["xui"][0]["uhs"].as_str().ok_or("Missing Xbox user hash")?;

    let xsts: serde_json::Value = http
        .post("https://xsts.auth.xboxlive.com/xsts/authorize")
        .json(&serde_json::json!({
            "Properties": { "SandboxId": "RETAIL", "UserTokens": [xbl_tok] },
            "RelyingParty": "rp://api.minecraftservices.com/",
            "TokenType": "JWT"
        }))
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;

    let xsts_tok = xsts["Token"].as_str().ok_or("XSTS authorization failed")?;

    let mc: serde_json::Value = http
        .post("https://api.minecraftservices.com/authentication/login_with_xbox")
        .json(&serde_json::json!({ "identityToken": format!("XBL3.0 x={};{}", uhs, xsts_tok) }))
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;

    let mc_token = mc["access_token"].as_str().ok_or("Minecraft Services login failed")?.to_string();
    let expires_in = mc["expires_in"].as_i64().unwrap_or(86400);

    // Ownership check
    let ent: serde_json::Value = http
        .get("https://api.minecraftservices.com/entitlements/mcstore")
        .bearer_auth(&mc_token)
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;
    let owns = ent["items"].as_array().map(|a| !a.is_empty()).unwrap_or(false);
    if !owns {
        return Err("This Microsoft account does not own Minecraft: Java Edition.".into());
    }

    // Profile
    let prof: serde_json::Value = http
        .get("https://api.minecraftservices.com/minecraft/profile")
        .bearer_auth(&mc_token)
        .send().await.map_err(|e| e.to_string())?
        .json().await.map_err(|e| e.to_string())?;

    let raw_id = prof["id"].as_str().ok_or("Could not read Minecraft profile UUID")?;
    let name = prof["name"].as_str().ok_or("Could not read Minecraft username")?.to_string();
    let skin = prof["skins"].as_array().and_then(|arr| arr.first()).and_then(|s| s["url"].as_str()).map(|s| s.to_string());
    let dashed = if raw_id.len() == 32 {
        format!("{}-{}-{}-{}-{}", &raw_id[0..8], &raw_id[8..12], &raw_id[12..16], &raw_id[16..20], &raw_id[20..32])
    } else {
        raw_id.to_string()
    };

    let now = Utc::now().to_rfc3339();
    let acc = AccountRecord {
        id: format!("ms_{}", raw_id),
        account_type: "microsoft".into(),
        username: name,
        uuid: dashed,
        skin_url: skin,
        has_minecraft_entitlement: true,
        last_used_at: now.clone(),
        created_at: now,
    };
    let tokens = StoredMsTokens {
        ms_access_token: ms_access.into(),
        ms_refresh_token: ms_refresh.into(),
        mc_access_token: mc_token,
        expires_at: Utc::now().timestamp() + (expires_in - 120).max(300),
    };
    Ok((acc, tokens))
}

/// Refresh an expired Minecraft session using the stored Microsoft refresh token.
/// The refresh token is the only credential used here. No authorization screen is opened.
pub async fn refresh_ms_token(account_id: &str, db: &AppDb) -> Result<StoredMsTokens, String> {
    let old = load_ms_tokens(account_id)
        .ok_or("Microsoft session expired. Sign in again under Accounts.")?;
    if old.ms_refresh_token.trim().is_empty() {
        return Err("Microsoft session expired. Sign in again under Accounts.".into());
    }
    let client_id = db.get_settings().microsoft_client_id;
    let http = reqwest::Client::new();
    let tok: serde_json::Value = http
        .post("https://login.live.com/oauth20_token.srf")
        .form(&[
            ("client_id", client_id.as_str()),
            ("refresh_token", old.ms_refresh_token.as_str()),
            ("grant_type", "refresh_token"),
            ("redirect_uri", REDIRECT_URI),
            ("scope", SCOPE),
        ])
        .send().await
        .map_err(|e| format!("Microsoft token refresh failed: {}", e))?
        .json().await
        .map_err(|e| format!("Microsoft token refresh returned an invalid response: {}", e))?;
    let ms_access = tok["access_token"].as_str()
        .ok_or("Microsoft token refresh did not return an access token")?.to_string();
    // Microsoft may rotate the refresh token; keep the new one when supplied.
    let ms_refresh = tok["refresh_token"].as_str()
        .filter(|s| !s.is_empty())
        .unwrap_or(&old.ms_refresh_token)
        .to_string();
    let (acc, fresh) = acquire_minecraft_tokens(&http, &ms_access, &ms_refresh).await?;
    // Preserve the local account id so launcher settings keep pointing at this account.
    let mut acc = acc;
    acc.id = account_id.to_string();
    db.upsert_account(&acc)?;
    save_ms_tokens(account_id, &fresh)?;
    Ok(fresh)
}

/// Return a Minecraft access token that is still valid at launch time.
/// Expired or nearly expired Microsoft sessions are refreshed automatically.
pub async fn valid_mc_access_token(account_id: &str, db: &AppDb) -> Result<String, String> {
    let now = Utc::now().timestamp();
    if let Some(t) = load_ms_tokens(account_id) {
        if t.expires_at > now + 120 && !t.mc_access_token.is_empty() {
            return Ok(t.mc_access_token);
        }
    }
    let fresh = refresh_ms_token(account_id, db).await?;
    Ok(fresh.mc_access_token)
}
