//! VoidClient's Polydium (Sodium + Vulkan merged) configurator and one-click
//! 240 Hz smoothness optimizer for Sodium, C2ME, Polydium, and `options.txt`.

use std::path::Path;

use oneclient_common::VoidRendererMode;
use serde_json::{Map, Value};

/// Syncs Polydium's graphics API markers (and MC 26.2+ `preferredGraphicsBackend` if present)
/// right before launching Minecraft.
pub async fn apply_renderer_mode(game_dir: &Path, mode: VoidRendererMode) {
    let backend = match mode {
        VoidRendererMode::PolydiumVulkan => "vulkan",
        VoidRendererMode::OpenGl => "opengl",
        VoidRendererMode::Manual => return,
    };

    let polydium_dir = game_dir.join("polydium");
    if polyio::create_dir_all(&polydium_dir).await.is_ok() {
        let _ = polyio::write(polydium_dir.join("graphics-api"), backend.as_bytes()).await;
        let _ = polyio::write(polydium_dir.join("expected-backend"), backend.as_bytes()).await;
        let _ = polyio::write(polydium_dir.join("discrete-gpu"), b"true".as_slice()).await;
    }

    // Also update Minecraft 26.2+'s native preferredGraphicsBackend if the line already exists
    let options_path = game_dir.join("options.txt");
    if let Ok(raw) = polyio::read_to_string(&options_path).await
        && raw.contains("preferredGraphicsBackend:")
    {
        let desired = format!("\"{backend}\"");
        let updated: String = raw
            .split_inclusive('\n')
            .map(|chunk| {
                let line = chunk.trim_end_matches(['\r', '\n']);
                if line.starts_with("preferredGraphicsBackend:") {
                    format!("preferredGraphicsBackend:{desired}{}", &chunk[line.len()..])
                } else {
                    chunk.to_string()
                }
            })
            .collect();
        let _ = polyio::write_atomic(&options_path, updated).await;
    }
}

/// Applies VoidClient's hardware-aware 240 Hz smoothness presets to `game_dir`:
/// - Polydium (Sodium + Vulkan merged): Vulkan backend, discrete GPU, 2 frames in flight, early acquire
/// - Sodium: render-ahead limit 1, balanced chunk builder threads, deferred builds, culling flags
/// - C2ME: caps chunk worker parallelism so the render thread never starves on 6-core CPUs
/// - `options.txt`: threaded chunk updates (`prioritizeChunkUpdates:0`), VSync off, entity shadows off
pub async fn optimize_game_dir(
    game_dir: &Path,
    renderer: VoidRendererMode,
) -> Result<String, String> {
    let effective_renderer = match renderer {
        VoidRendererMode::Manual => VoidRendererMode::PolydiumVulkan,
        other => other,
    };
    apply_renderer_mode(game_dir, effective_renderer).await;

    let cores = oneclient_common::total_cpu_cores();
    let worker_threads = (cores / 4).clamp(2, 4);
    let mut touched = vec![match effective_renderer {
        VoidRendererMode::PolydiumVulkan => "Polydium (Sodium + Vulkan)".to_string(),
        VoidRendererMode::OpenGl => "OpenGL backend".to_string(),
        VoidRendererMode::Manual => unreachable!(),
    }];

    // 1. Polydium OneConfig JSON
    let polydium_cfg = game_dir.join("oneconfig").join("polydium.json");
    if patch_polydium_config(&polydium_cfg).await.is_ok() {
        touched.push("Polydium tweaks".to_string());
    }

    // 2. Sodium options
    let sodium_cfg = game_dir.join("config").join("sodium-options.json");
    if patch_sodium_config(&sodium_cfg, worker_threads)
        .await
        .is_ok()
    {
        touched.push(format!("Sodium ({worker_threads} threads, render-ahead 1)"));
    }

    // 3. C2ME config (only if already installed)
    let c2me_cfg = game_dir.join("config").join("c2me.toml");
    if c2me_cfg.is_file() && patch_c2me_config(&c2me_cfg, worker_threads).await.is_ok() {
        touched.push(format!("C2ME ({worker_threads} workers)"));
    }

    // 4. options.txt (only if already created by Minecraft)
    let options_path = game_dir.join("options.txt");
    if options_path.is_file() && patch_options_txt(&options_path).await.is_ok() {
        touched.push("options.txt".to_string());
    }

    Ok(format!("Optimized: {}", touched.join(", ")))
}

async fn patch_polydium_config(path: &Path) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        polyio::create_dir_all(parent)
            .await
            .map_err(|e| e.to_string())?;
    }
    let mut root = read_json_object(path).await;
    root.insert("framesInFlight".into(), Value::from(2));
    root.insert("earlyAcquire".into(), Value::Bool(true));
    root.insert("preciseFrameLimiter".into(), Value::Bool(true));
    root.insert("occlusionCulling".into(), Value::Bool(true));
    root.insert("guiItemBake".into(), Value::Bool(true));
    root.insert("particleParallelExtract".into(), Value::Bool(true));
    root.insert("particleSectionCull".into(), Value::Bool(true));
    root.insert("chunkLoadDirtyOnce".into(), Value::Bool(true));

    let serialized = serde_json::to_string_pretty(&Value::Object(root)).map_err(|e| e.to_string())?;
    polyio::write_atomic(path, serialized)
        .await
        .map_err(|e| e.to_string())
}

async fn patch_sodium_config(path: &Path, chunk_threads: u32) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        polyio::create_dir_all(parent)
            .await
            .map_err(|e| e.to_string())?;
    }
    let mut root = read_json_object(path).await;

    let perf = ensure_object(&mut root, "performance");
    perf.insert("chunk_builder_threads".into(), Value::from(chunk_threads));
    perf.insert("chunk_build_defer_mode".into(), Value::String("ALWAYS".into()));
    perf.insert("animate_only_visible_textures".into(), Value::Bool(true));
    perf.insert("use_entity_culling".into(), Value::Bool(true));
    perf.insert("use_fog_occlusion".into(), Value::Bool(true));
    perf.insert("use_block_face_culling".into(), Value::Bool(true));
    perf.insert("use_no_error_g_l_context".into(), Value::Bool(true));

    let adv = ensure_object(&mut root, "advanced");
    adv.insert("cpu_render_ahead_limit".into(), Value::from(1));
    adv.insert("use_advanced_staging_buffers".into(), Value::Bool(true));

    let serialized = serde_json::to_string_pretty(&Value::Object(root)).map_err(|e| e.to_string())?;
    polyio::write_atomic(path, serialized)
        .await
        .map_err(|e| e.to_string())
}

async fn patch_c2me_config(path: &Path, workers: u32) -> Result<(), String> {
    let raw = polyio::read_to_string(path)
        .await
        .map_err(|e| e.to_string())?;
    let updated: String = raw
        .split_inclusive('\n')
        .map(|chunk| {
            let line = chunk.trim_end_matches(['\r', '\n']);
            let ending = &chunk[line.len()..];
            let trimmed = line.trim_start();
            if trimmed.starts_with("globalExecutorParallelism") && trimmed.contains('=') {
                format!("globalExecutorParallelism = {workers}{ending}")
            } else if trimmed.starts_with("threadPoolPriorityPreset") && trimmed.contains('=') {
                format!("threadPoolPriorityPreset = \"LOW\"{ending}")
            } else {
                chunk.to_string()
            }
        })
        .collect();
    polyio::write_atomic(path, updated)
        .await
        .map_err(|e| e.to_string())
}

async fn patch_options_txt(path: &Path) -> Result<(), String> {
    let raw = polyio::read_to_string(path)
        .await
        .map_err(|e| e.to_string())?;
    let updated: String = raw
        .split_inclusive('\n')
        .map(|chunk| {
            let line = chunk.trim_end_matches(['\r', '\n']);
            let ending = &chunk[line.len()..];
            match line.split_once(':') {
                Some(("prioritizeChunkUpdates", _)) => format!("prioritizeChunkUpdates:0{ending}"),
                Some(("enableVsync", _)) => format!("enableVsync:false{ending}"),
                Some(("entityShadows", _)) => format!("entityShadows:false{ending}"),
                _ => chunk.to_string(),
            }
        })
        .collect();
    polyio::write_atomic(path, updated)
        .await
        .map_err(|e| e.to_string())
}

async fn read_json_object(path: &Path) -> Map<String, Value> {
    polyio::read_to_string(path)
        .await
        .ok()
        .and_then(|s| serde_json::from_str::<Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default()
}

fn ensure_object<'a>(root: &'a mut Map<String, Value>, key: &str) -> &'a mut Map<String, Value> {
    if !root.get(key).is_some_and(Value::is_object) {
        root.insert(key.to_string(), Value::Object(Map::new()));
    }
    root.get_mut(key)
        .and_then(Value::as_object_mut)
        .expect("inserted JSON object")
}
