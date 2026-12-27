//! VoidClient's Polydium (Sodium + Vulkan merged) configurator, play-mode switcher,
//! bloat cleaner, Vulkan SPIR-V cache backup, and 240 Hz smoothness optimizer.

use std::path::Path;

use oneclient_common::{VoidPlayMode, VoidRendererMode};
use serde_json::{Map, Value};

const HEAVY_VISUAL_MODS: &[&str] = &[
    "entity_model_features",
    "entity_texture_features",
    "entity_sound_features",
    "lambdynamiclights",
    "ItemPhysicLite",
    "skinlayers3d",
    "bobby",
];

const OVERHEAD_MOD_PREFIXES: &[&str] = &[
    "CrashPatch-",
    "StackDeobfuscatorFabric-",
    "mixintrace-",
];

/// Syncs Polydium's graphics API markers, framesInFlight, and MC 26.2+ `preferredGraphicsBackend`
/// right before launching Minecraft.
pub async fn apply_renderer_mode(
    game_dir: &Path,
    mode: VoidRendererMode,
    frames_in_flight: u8,
) {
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

    let fif = frames_in_flight.clamp(1, 3);
    for polydium_cfg in [
        game_dir.join("config").join("polydium.json"),
        game_dir.join("oneconfig").join("polydium.json"),
    ] {
        if polydium_cfg.is_file() {
            let mut root = read_json_object(&polydium_cfg).await;
            root.insert("framesInFlight".into(), Value::from(fif));
            if let Ok(serialized) = serde_json::to_string_pretty(&Value::Object(root)) {
                let _ = polyio::write_atomic(&polydium_cfg, serialized).await;
            }
        }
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

/// Applies VoidClient's hardware-aware 240 Hz smoothness presets to `game_dir`.
pub async fn optimize_game_dir(
    game_dir: &Path,
    renderer: VoidRendererMode,
    frames_in_flight: u8,
) -> Result<String, String> {
    let effective_renderer = match renderer {
        VoidRendererMode::Manual => VoidRendererMode::PolydiumVulkan,
        other => other,
    };
    let fif = frames_in_flight.clamp(1, 3);
    apply_renderer_mode(game_dir, effective_renderer, fif).await;

    let cores = oneclient_common::total_cpu_cores();
    let worker_threads = (cores / 4).clamp(2, 4);
    let mut touched = vec![match effective_renderer {
        VoidRendererMode::PolydiumVulkan => format!("Polydium VK (FIF {fif})"),
        VoidRendererMode::OpenGl => "OpenGL backend".to_string(),
        VoidRendererMode::Manual => unreachable!(),
    }];

    // 1. Polydium OneConfig v1 JSON (config/polydium.json is active; keep backup in sync if present)
    let polydium_cfg = game_dir.join("config").join("polydium.json");
    if patch_polydium_config(&polydium_cfg, fif).await.is_ok() {
        touched.push("Polydium tweaks".to_string());
    }
    let backup_polydium = game_dir.join("oneconfig").join("backup").join("polydium.json");
    if backup_polydium.is_file() {
        let _ = patch_polydium_config(&backup_polydium, fif).await;
    }

    // 1b. VoidClient violet theme + clean privacy defaults for PolyPlus
    let themes_cfg = game_dir.join("config").join("themes.json");
    if themes_cfg.is_file() {
        let _ = patch_void_theme_config(&themes_cfg).await;
    }
    let polyplus_cfg = game_dir.join("config").join("polyplus.json");
    if polyplus_cfg.is_file() {
        let _ = patch_polyplus_clean_config(&polyplus_cfg).await;
    }

    // 2. Sodium options
    let sodium_cfg = game_dir.join("config").join("sodium-options.json");
    if patch_sodium_config(&sodium_cfg, worker_threads)
        .await
        .is_ok()
    {
        touched.push(format!("Sodium ({worker_threads}T, RA1)"));
    }

    // 3. C2ME config (only if already installed)
    let c2me_cfg = game_dir.join("config").join("c2me.toml");
    if c2me_cfg.is_file() && patch_c2me_config(&c2me_cfg, worker_threads).await.is_ok() {
        touched.push(format!("C2ME ({worker_threads}W)"));
    }

    // 4. options.txt (only if already created by Minecraft)
    let options_path = game_dir.join("options.txt");
    if options_path.is_file() && patch_options_txt(&options_path, None).await.is_ok() {
        touched.push("options.txt".to_string());
    }

    Ok(format!("Optimized: {}", touched.join(", ")))
}

/// Switches heavy visual mods, Iris shaders, and particles between PvP Max FPS and Visuals mode.
pub async fn apply_play_mode(
    game_dir: &Path,
    mods_dir: Option<&Path>,
    mode: VoidPlayMode,
) -> Result<String, String> {
    if mode == VoidPlayMode::Custom {
        return Ok("Custom mode (mods untouched)".to_string());
    }

    let enable_visuals = mode == VoidPlayMode::VisualsShaders;
    let mut toggled = 0usize;

    if let Some(dir) = mods_dir
        && dir.is_dir()
    {
        let mut entries = polyio::read_dir(dir)
            .await
            .map_err(|e| e.to_string())?;
        while let Ok(Some(entry)) = entries.next_entry().await {
            let name = entry.file_name().to_string_lossy().into_owned();
            let matches_visual = HEAVY_VISUAL_MODS.iter().any(|prefix| name.starts_with(prefix));
            if !matches_visual {
                continue;
            }
            if !enable_visuals && name.ends_with(".jar") {
                let target = entry.path().with_file_name(format!("{name}.disabled"));
                if polyio::rename(entry.path(), target).await.is_ok() {
                    toggled += 1;
                }
            } else if enable_visuals
                && let Some(stripped) = name.strip_suffix(".disabled")
            {
                let target = entry.path().with_file_name(stripped);
                if polyio::rename(entry.path(), target).await.is_ok() {
                    toggled += 1;
                }
            }
        }
    }

    let iris_cfg = game_dir.join("config").join("iris.properties");
    if iris_cfg.is_file()
        && let Ok(raw) = polyio::read_to_string(&iris_cfg).await
    {
        let desired = if enable_visuals { "true" } else { "false" };
        let updated: String = raw
            .split_inclusive('\n')
            .map(|chunk| {
                let line = chunk.trim_end_matches(['\r', '\n']);
                let ending = &chunk[line.len()..];
                if line.starts_with("enableShaders=") {
                    format!("enableShaders={desired}{ending}")
                } else {
                    chunk.to_string()
                }
            })
            .collect();
        let _ = polyio::write_atomic(&iris_cfg, updated).await;
    }

    let options_path = game_dir.join("options.txt");
    if options_path.is_file() {
        let particles = if enable_visuals { "1" } else { "2" };
        let _ = patch_options_txt(&options_path, Some(particles)).await;
    }

    Ok(format!(
        "{}: {} visual mod(s) {}",
        mode.label(),
        toggled,
        if enable_visuals { "enabled" } else { "disabled" }
    ))
}

/// Disables duplicate/debug overhead mods without forcing Ixeris changes.
pub async fn clean_overhead_mods(mods_dir: &Path) -> Result<String, String> {
    if !mods_dir.is_dir() {
        return Err("Mods folder not found".to_string());
    }
    let mut disabled = 0usize;
    let mut entries = polyio::read_dir(mods_dir)
        .await
        .map_err(|e| e.to_string())?;
    while let Ok(Some(entry)) = entries.next_entry().await {
        let name = entry.file_name().to_string_lossy().into_owned();
        if name.ends_with(".jar")
            && OVERHEAD_MOD_PREFIXES.iter().any(|p| name.starts_with(p))
        {
            let target = entry.path().with_file_name(format!("{name}.disabled"));
            if polyio::rename(entry.path(), target).await.is_ok() {
                disabled += 1;
            }
        }
    }
    Ok(format!("Disabled {disabled} overhead mod(s)"))
}

/// Backs up Polydium's compiled Vulkan SPIR-V shaders and pipeline cache.
pub async fn backup_polydium_cache(game_dir: &Path) -> Result<String, String> {
    let src = game_dir.join("polydium");
    if !src.is_dir() {
        return Err("No Polydium cache folder found yet".to_string());
    }
    let dst = game_dir.join("polydium-cache-backup");
    let dst_spirv = dst.join("spirv");
    polyio::create_dir_all(&dst_spirv)
        .await
        .map_err(|e| e.to_string())?;

    let mut count = 0usize;
    let pipelines = src.join("pipelines.bin");
    if pipelines.is_file()
        && let Ok(bytes) = polyio::read(&pipelines).await
        && polyio::write(dst.join("pipelines.bin"), bytes).await.is_ok()
    {
        count += 1;
    }

    let spirv_dir = src.join("spirv");
    if spirv_dir.is_dir()
        && let Ok(mut entries) = polyio::read_dir(&spirv_dir).await
    {
        while let Ok(Some(entry)) = entries.next_entry().await {
            let p = entry.path();
            if p.is_file()
                && let Ok(bytes) = polyio::read(&p).await
                && polyio::write(dst_spirv.join(entry.file_name()), bytes)
                    .await
                    .is_ok()
            {
                count += 1;
            }
        }
    }

    Ok(format!("Backed up {count} Vulkan cache file(s)"))
}

async fn patch_polydium_config(path: &Path, frames_in_flight: u8) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        polyio::create_dir_all(parent)
            .await
            .map_err(|e| e.to_string())?;
    }
    let mut root = read_json_object(path).await;
    root.insert("framesInFlight".into(), Value::from(frames_in_flight));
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

async fn patch_void_theme_config(path: &Path) -> Result<(), String> {
    let mut root = read_json_object(path).await;
    root.insert(
        "accentColor".into(),
        serde_json::json!({
            "value": [139, 92, 246, 255],
            "class": "org.polyfrost.compose.render.PolyColor"
        }),
    );
    root.insert("activeTheme".into(), Value::String("Polyfrosted Dark".into()));
    root.insert("pageOpacity".into(), Value::from(86.0));
    root.insert("sidebarOpacity".into(), Value::from(78.0));
    root.insert("glowOpacity".into(), Value::from(28.0));
    let serialized = serde_json::to_string_pretty(&Value::Object(root)).map_err(|e| e.to_string())?;
    polyio::write_atomic(path, serialized)
        .await
        .map_err(|e| e.to_string())
}

async fn patch_polyplus_clean_config(path: &Path) -> Result<(), String> {
    let mut root = read_json_object(path).await;
    root.insert("sponsoredServers".into(), Value::Bool(false));
    root.insert("performanceTelemetry".into(), Value::Bool(false));
    root.insert("crashReports".into(), Value::Bool(false));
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

async fn patch_options_txt(path: &Path, particles_override: Option<&str>) -> Result<(), String> {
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
                Some(("particles", _)) if particles_override.is_some() => {
                    format!("particles:{}{ending}", particles_override.unwrap())
                }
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
