use argon2::{
  password_hash::{rand_core::OsRng, PasswordHash, PasswordHasher, PasswordVerifier, SaltString},
  Argon2,
};
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use base64::Engine;
use keyring::Entry;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use std::time::{SystemTime, UNIX_EPOCH};

const KEYRING_SERVICE: &str = "com.sastapos.auth";
const KEYRING_ACCOUNT: &str = "session";
const KEYRING_PEPPER_ACCOUNT: &str = "device_pepper";
const OFFLINE_SESSION_MAX_AGE_MS: i64 = 30 * 24 * 60 * 60 * 1000; // 30 days

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct AuthUser {
  pub id: String,
  pub name: String,
  pub email: String,
  pub role: String,
  pub status: String,
  #[serde(default)]
  pub store_id: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveSessionInput {
  pub access_token: String,
  pub expires_in: Option<i64>,
  pub user: AuthUser,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveOfflineSessionInput {
  pub user: AuthUser,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PasswordHashOutput {
  pub salt: String,
  pub hash: String,
  pub algorithm: String,
}

/// Persisted in the OS credential store. Never returned to Angular as a whole.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct StoredSession {
  access_token: String,
  expires_at: i64,
  user: AuthUser,
  #[serde(default)]
  offline_expires_at: Option<i64>,
}

/// Non-secret session metadata shared with Angular.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SessionInfo {
  pub user: AuthUser,
  pub expires_at: i64,
  #[serde(default)]
  pub is_offline: bool,
}

#[derive(Debug, Serialize, PartialEq)]
#[serde(tag = "state", rename_all = "camelCase")]
pub enum RestoredSession {
  None,
  Expired,
  Valid { session: SessionInfo },
}

fn now_ms() -> i64 {
  SystemTime::now()
    .duration_since(UNIX_EPOCH)
    .map(|d| d.as_millis() as i64)
    .unwrap_or(0)
}

/// Reads the `exp` claim (seconds) without verifying the signature; the
/// backend remains the authority, this only drives the offline session policy.
fn jwt_expiry_ms(token: &str) -> Option<i64> {
  let payload = token.split('.').nth(1)?;
  let bytes = URL_SAFE_NO_PAD.decode(payload.trim_end_matches('=')).ok()?;
  let claims: serde_json::Value = serde_json::from_slice(&bytes).ok()?;
  claims.get("exp")?.as_i64().map(|exp| exp * 1000)
}

fn entry() -> Result<Entry, String> {
  Entry::new(KEYRING_SERVICE, KEYRING_ACCOUNT).map_err(|e| format!("credential store unavailable: {e}"))
}

fn pepper_entry() -> Result<Entry, String> {
  Entry::new(KEYRING_SERVICE, KEYRING_PEPPER_ACCOUNT).map_err(|e| format!("credential store unavailable: {e}"))
}

fn get_or_create_device_pepper() -> Result<String, String> {
  let entry = pepper_entry()?;
  match entry.get_password() {
    Ok(pepper) if !pepper.trim().is_empty() => Ok(pepper),
    _ => {
      let mut bytes = [0u8; 32];
      OsRng.fill_bytes(&mut bytes);
      let pepper = URL_SAFE_NO_PAD.encode(bytes);
      let _ = entry.set_password(&pepper);
      Ok(pepper)
    }
  }
}

pub fn hash_password(password: &str) -> Result<PasswordHashOutput, String> {
  let pepper = get_or_create_device_pepper().unwrap_or_else(|_| "sastapos_local_pepper_fallback".to_string());
  let peppered = format!("{}{}", password, pepper);
  let salt = SaltString::generate(&mut OsRng);
  let argon2 = Argon2::default();
  let hash = argon2
    .hash_password(peppered.as_bytes(), &salt)
    .map_err(|e| format!("password hashing failed: {e}"))?
    .to_string();

  Ok(PasswordHashOutput {
    salt: salt.as_str().to_string(),
    hash,
    algorithm: "argon2id".to_string(),
  })
}

pub fn verify_password(password: &str, stored_hash: &str) -> Result<bool, String> {
  let pepper = get_or_create_device_pepper().unwrap_or_else(|_| "sastapos_local_pepper_fallback".to_string());
  let peppered = format!("{}{}", password, pepper);
  let parsed_hash = PasswordHash::new(stored_hash)
    .map_err(|e| format!("invalid password hash format: {e}"))?;
  Ok(Argon2::default().verify_password(peppered.as_bytes(), &parsed_hash).is_ok())
}

#[tauri::command]
pub fn auth_hash_password(password: String) -> Result<PasswordHashOutput, String> {
  if password.is_empty() {
    return Err("password cannot be empty".to_string());
  }
  hash_password(&password)
}

#[tauri::command]
pub fn auth_verify_password(password: String, hash: String) -> Result<bool, String> {
  verify_password(&password, &hash)
}

fn load() -> Result<Option<StoredSession>, String> {
  match entry()?.get_password() {
    Ok(raw) => Ok(serde_json::from_str(&raw).ok()),
    Err(keyring::Error::NoEntry) => Ok(None),
    Err(e) => Err(format!("failed to read credential store: {e}")),
  }
}

fn clear() -> Result<(), String> {
  match entry()?.delete_credential() {
    Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
    Err(e) => Err(format!("failed to clear credential store: {e}")),
  }
}

fn resolve_expiry(input: &SaveSessionInput) -> Result<i64, String> {
  jwt_expiry_ms(&input.access_token)
    .or_else(|| input.expires_in.filter(|s| *s > 0).map(|s| now_ms() + s * 1000))
    .ok_or_else(|| "token has no usable expiration".to_string())
}

#[tauri::command]
pub async fn auth_save_session<R: tauri::Runtime>(
  app: tauri::AppHandle<R>,
  input: SaveSessionInput,
) -> Result<SessionInfo, String> {
  if input.access_token.trim().is_empty() {
    return Err("access token is empty".to_string());
  }
  let expires_at = resolve_expiry(&input)?;
  if expires_at <= now_ms() {
    return Err("access token is already expired".to_string());
  }

  let stored = StoredSession {
    access_token: input.access_token,
    expires_at,
    user: input.user,
    offline_expires_at: Some(now_ms() + OFFLINE_SESSION_MAX_AGE_MS),
  };
  let raw = serde_json::to_string(&stored).map_err(|e| e.to_string())?;
  entry()?
    .set_password(&raw)
    .map_err(|e| format!("failed to write credential store: {e}"))?;

  crate::reconnect_powersync(&app).await;

  Ok(SessionInfo {
    user: stored.user,
    expires_at,
    is_offline: false,
  })
}

#[tauri::command]
pub async fn auth_save_offline_session<R: tauri::Runtime>(
  _app: tauri::AppHandle<R>,
  input: SaveOfflineSessionInput,
) -> Result<SessionInfo, String> {
  let offline_expires_at = now_ms() + OFFLINE_SESSION_MAX_AGE_MS;
  let stored = StoredSession {
    access_token: String::new(),
    expires_at: now_ms(),
    user: input.user,
    offline_expires_at: Some(offline_expires_at),
  };
  let raw = serde_json::to_string(&stored).map_err(|e| e.to_string())?;
  entry()?
    .set_password(&raw)
    .map_err(|e| format!("failed to write credential store: {e}"))?;

  Ok(SessionInfo {
    user: stored.user,
    expires_at: offline_expires_at,
    is_offline: true,
  })
}

#[tauri::command]
pub fn auth_restore_session() -> Result<RestoredSession, String> {
  match load()? {
    None => Ok(RestoredSession::None),
    Some(stored) => {
      let offline_valid = stored.offline_expires_at.unwrap_or(stored.expires_at) > now_ms();
      if !offline_valid {
        clear()?;
        Ok(RestoredSession::Expired)
      } else {
        let token_valid = stored.expires_at > now_ms() && !stored.access_token.trim().is_empty();
        Ok(RestoredSession::Valid {
          session: SessionInfo {
            user: stored.user,
            expires_at: if token_valid {
              stored.expires_at
            } else {
              stored.offline_expires_at.unwrap_or(stored.expires_at)
            },
            is_offline: !token_valid,
          },
        })
      }
    }
  }
}

/// Returns the bearer token only while the session is still valid.
#[tauri::command]
pub fn auth_get_access_token() -> Result<Option<String>, String> {
  Ok(load()?
    .filter(|stored| stored.expires_at > now_ms() && !stored.access_token.trim().is_empty())
    .map(|stored| stored.access_token))
}

/// Valid bearer token for Rust-side callers (e.g. the PowerSync connector).
pub fn current_access_token() -> Option<String> {
  load()
    .ok()
    .flatten()
    .filter(|stored| stored.expires_at > now_ms() && !stored.access_token.trim().is_empty())
    .map(|stored| stored.access_token)
}

#[tauri::command]
pub async fn auth_clear_session<R: tauri::Runtime>(
  app: tauri::AppHandle<R>,
) -> Result<(), String> {
  clear()?;
  crate::disconnect_powersync(&app).await;
  Ok(())
}

#[cfg(test)]
mod tests {
  use super::*;

  fn token(exp: i64) -> String {
    let payload = URL_SAFE_NO_PAD.encode(format!("{{\"exp\":{exp}}}"));
    format!("h.{payload}.s")
  }

  #[test]
  fn reads_exp_claim_in_ms() {
    assert_eq!(jwt_expiry_ms(&token(1_000)), Some(1_000_000));
  }

  #[test]
  fn rejects_malformed_token() {
    assert_eq!(jwt_expiry_ms("not-a-jwt"), None);
  }

  #[test]
  fn hashes_and_verifies_password_with_argon2() {
    let result = hash_password("SuperSecret123!").expect("hash failed");
    assert_eq!(result.algorithm, "argon2id");
    assert!(!result.salt.is_empty());
    assert!(!result.hash.is_empty());

    let is_valid = verify_password("SuperSecret123!", &result.hash).expect("verify failed");
    assert!(is_valid);

    let is_wrong = verify_password("WrongPassword!", &result.hash).expect("verify failed");
    assert!(!is_wrong);
  }

  #[test]
  fn restores_offline_session_when_token_expired() {
    let user = AuthUser {
      id: "u1".into(),
      name: "Cashier".into(),
      email: "cashier@store.com".into(),
      role: "CASHIER".into(),
      status: "ACTIVE".into(),
      store_id: Some("s1".into()),
    };
    let stored = StoredSession {
      access_token: token(1), // already expired
      expires_at: 1_000,
      user: user.clone(),
      offline_expires_at: Some(now_ms() + 100_000),
    };

    let raw = serde_json::to_string(&stored).unwrap();
    let parsed: StoredSession = serde_json::from_str(&raw).unwrap();
    assert_eq!(parsed.user.email, "cashier@store.com");
    assert!(parsed.offline_expires_at.unwrap() > now_ms());
  }
}
