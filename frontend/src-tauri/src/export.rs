use std::path::PathBuf;
use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use tauri::Manager;

#[tauri::command]
pub async fn save_report_file<R: tauri::Runtime>(
  app: tauri::AppHandle<R>,
  file_name: String,
  base64_data: String,
) -> Result<String, String> {
  let bytes = STANDARD
    .decode(&base64_data)
    .map_err(|e| format!("Base64 decode failed: {e}"))?;

  let download_dir = app
    .path()
    .download_dir()
    .or_else(|_| app.path().document_dir())
    .unwrap_or_else(|_| PathBuf::from("."));

  if !download_dir.exists() {
    std::fs::create_dir_all(&download_dir)
      .map_err(|e| format!("Failed to create directory: {e}"))?;
  }

  // Ensure unique or clean filename
  let sanitized_name = std::path::Path::new(&file_name)
    .file_name()
    .map(|n| n.to_string_lossy().to_string())
    .unwrap_or_else(|| "report.dat".to_string());

  let target_file = download_dir.join(&sanitized_name);
  std::fs::write(&target_file, bytes)
    .map_err(|e| format!("Failed to write file to {}: {e}", target_file.display()))?;

  Ok(target_file.to_string_lossy().to_string())
}

#[tauri::command]
pub async fn open_file_folder(file_path: String) -> Result<(), String> {
  let path = std::path::Path::new(&file_path);
  let dir = if path.is_file() {
    path.parent().unwrap_or(path)
  } else {
    path
  };

  #[cfg(target_os = "windows")]
  {
    if path.is_file() {
      std::process::Command::new("explorer")
        .arg(format!("/select,\"{}\"", path.display()))
        .spawn()
        .map_err(|e| format!("Failed to open folder: {e}"))?;
    } else {
      std::process::Command::new("explorer")
        .arg(dir)
        .spawn()
        .map_err(|e| format!("Failed to open folder: {e}"))?;
    }
  }

  #[cfg(target_os = "macos")]
  {
    if path.is_file() {
      std::process::Command::new("open")
        .arg("-R")
        .arg(path)
        .spawn()
        .map_err(|e| format!("Failed to open folder: {e}"))?;
    } else {
      std::process::Command::new("open")
        .arg(dir)
        .spawn()
        .map_err(|e| format!("Failed to open folder: {e}"))?;
    }
  }

  #[cfg(not(any(target_os = "windows", target_os = "macos")))]
  {
    std::process::Command::new("xdg-open")
      .arg(dir)
      .spawn()
      .map_err(|e| format!("Failed to open folder: {e}"))?;
  }

  Ok(())
}

