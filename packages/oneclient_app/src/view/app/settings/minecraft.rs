use freya::prelude::*;
use oneclient_common::Patch;
use oneclient_core::settings::{
    GameSettingsProfile, LauncherSettings, PackageUpdateMode, ProfileUpdate, Resolution,
    SettingsOsExtra, VoidGcProfile, VoidQuickServer, VoidRendererMode, VoidWinPriority,
};

use super::settings_page;
use crate::Route;
use crate::components::{
    Button, Dropdown, Icon, IconType, TextInput, memory_field, toggle, validate_number,
};
use crate::hooks::{use_dispatch, use_settings_snapshot};
use crate::i18n::t;
use crate::layout::SearchItem;
use crate::theme::colors;
use crate::view::app::settings::{resettable, resettable_all, section_header, settings_row};

#[derive(PartialEq)]
pub struct SettingsMinecraft;

impl Component for SettingsMinecraft {
    fn render(&self) -> impl IntoElement {
        let settings = use_settings_snapshot().settings;
        let launcher_defaults = LauncherSettings::default();
        let profile = settings.global_game_settings.clone();
        let defaults = GameSettingsProfile::default_global_profile();
        let dispatch = use_dispatch();

        let void_renderer = use_state({
            let v = settings.void_renderer;
            move || v
        });
        let void_gc_profile = use_state({
            let v = settings.void_gc_profile;
            move || v
        });
        let void_windows_boost = use_state({
            let v = settings.void_windows_boost;
            move || v
        });
        let void_fif = use_state({
            let v = settings.void_polydium_frames_in_flight.clamp(1, 3);
            move || v
        });
        let void_win_priority = use_state({
            let v = settings.void_win_priority;
            move || v
        });
        let void_avoid_core0 = use_state({
            let v = settings.void_avoid_core0;
            move || v
        });
        let void_notes = use_state({
            let v = settings.void_notes.clone();
            move || v
        });
        let void_servers = use_state({
            let v = format_quick_servers(&settings.void_quick_servers);
            move || v
        });
        let void_show_qp_home = use_state({
            let v = settings.void_show_quick_play_on_home;
            move || v
        });
        let void_discord_id = use_state({
            let v = settings.void_discord_app_id.clone().unwrap_or_default();
            move || v
        });
        let optimizing = use_state(|| false);
        let optimize_status = use_state(|| None::<String>);
        let bloat_status = use_state(|| None::<String>);
        let cache_status = use_state(|| None::<String>);

        let mut void_first = use_state(|| true);
        let void_dispatch = dispatch.clone();
        use_side_effect(move || {
            let renderer = *void_renderer.read();
            let gc_profile = *void_gc_profile.read();
            let win_boost = *void_windows_boost.read();
            let fif = *void_fif.read();
            let prio = *void_win_priority.read();
            let avoid_core0 = *void_avoid_core0.read();
            let notes = void_notes.read().clone();
            let servers_raw = void_servers.read().clone();
            let show_qp_home = *void_show_qp_home.read();
            let discord_raw = void_discord_id.read().trim().to_string();
            if *void_first.peek() {
                void_first.set(false);
                return;
            }
            let servers = parse_quick_servers(&servers_raw);
            let discord_opt = (!discord_raw.is_empty()).then_some(discord_raw);
            void_dispatch.edit_settings(move |next| {
                next.void_renderer = renderer;
                next.void_gc_profile = gc_profile;
                next.void_windows_boost = win_boost;
                next.void_polydium_frames_in_flight = fif;
                next.void_win_priority = prio;
                next.void_avoid_core0 = avoid_core0;
                next.void_notes = notes;
                next.void_quick_servers = servers;
                next.void_show_quick_play_on_home = show_qp_home;
                next.void_discord_app_id = discord_opt;
            });
        });

        let fullscreen = use_state({
            let v = profile.force_fullscreen.unwrap_or(false);
            move || v
        });
        let width = use_state({
            let v = profile
                .resolution
                .map(|r| r.width.to_string())
                .unwrap_or_default();
            move || v
        });
        let height = use_state({
            let v = profile
                .resolution
                .map(|r| r.height.to_string())
                .unwrap_or_default();
            move || v
        });
        let memory = use_state({
            let v = profile.mem_max.map(|m| m.to_string()).unwrap_or_default();
            move || v
        });
        let jvm_args = use_state({
            let v = profile.launch_args.clone().unwrap_or_default();
            move || v
        });
        let game_args = use_state({
            let v = profile.game_args.clone().unwrap_or_default();
            move || v
        });
        let launch_env = use_state({
            let v = profile.launch_env.clone().unwrap_or_default();
            move || v
        });
        let pre_launch_command = use_state({
            let v = profile.hook_pre.clone().unwrap_or_default();
            move || v
        });
        let wrapper_command = use_state({
            let v = profile.hook_wrapper.clone().unwrap_or_default();
            move || v
        });
        let post_exit_command = use_state({
            let v = profile.hook_post.clone().unwrap_or_default();
            move || v
        });
        let update_mode = use_state({
            let v = profile.browser_update_mode.unwrap_or_default();
            move || v
        });

        let gpu = use_state({
            let v = profile.gpu().map(str::to_owned);
            move || v
        });
        let gpus = use_state(oneclient_core::game::gpu::detect);
        #[cfg(target_os = "linux")]
        let gamemode = use_state({
            let v = profile
                .os_extra
                .as_ref()
                .is_none_or(|extra| extra.enable_gamemode != Some(false));
            move || v
        });
        #[cfg(target_os = "linux")]
        let mangohud = use_state({
            let v = profile
                .os_extra
                .as_ref()
                .is_some_and(|extra| extra.enable_mangohud == Some(true));
            move || v
        });

        let mut first = use_state(|| true);
        use_side_effect(move || {
            let update = build_update(
                *fullscreen.read(),
                &width.read(),
                &height.read(),
                &memory.read(),
                &jvm_args.read(),
                &game_args.read(),
                &launch_env.read(),
                &pre_launch_command.read(),
                &wrapper_command.read(),
                &post_exit_command.read(),
                *update_mode.read(),
            );
            let selected_gpu = gpu.read().clone();
            #[cfg(target_os = "linux")]
            let (use_gamemode, use_mangohud) = (*gamemode.read(), *mangohud.read());
            if *first.peek() {
                first.set(false);
                return;
            }

            let update = with_os_extra(update, |extra| {
                extra.gpu = selected_gpu;
                #[cfg(target_os = "linux")]
                {
                    extra.enable_gamemode = Some(use_gamemode);
                    extra.enable_mangohud = Some(use_mangohud);
                }
            });

            dispatch.update_global_profile(update);
        });

        let optimizing_now = *optimizing.read();
        let optimize_desc = optimize_status.read().clone().unwrap_or_else(|| {
            "Tunes Polydium (Sodium + Vulkan), Sodium render-ahead, C2ME worker threads, and options.txt for 240 Hz smoothness.".to_string()
        });
        let optimize_button = Button::new()
            .small()
            .disabled(optimizing_now)
            .on_press(move |_| {
                let renderer = *void_renderer.peek();
                let fif = *void_fif.peek();
                let mut optimizing = optimizing;
                let mut optimize_status = optimize_status;
                optimizing.set(true);
                spawn(async move {
                    let result = crate::launcher::off_ui(async move {
                        match oneclient_common::paths::shared_minecraft_dir() {
                            Ok(dir) => {
                                oneclient_core::game::optimize_game_dir(&dir, renderer, fif).await
                            }
                            Err(err) => Err(err.to_string()),
                        }
                    })
                    .await;
                    match result {
                        Ok(summary) => optimize_status.set(Some(summary)),
                        Err(err) => optimize_status.set(Some(format!("Optimization failed: {err}"))),
                    }
                    optimizing.set(false);
                });
            })
            .text(if optimizing_now {
                "Optimizing..."
            } else {
                "Optimize Configs"
            });

        let bloat_desc = bloat_status.read().clone().unwrap_or_else(|| {
            "Disables duplicate crash/debug mods (CrashPatch, StackDeobfuscator, mixintrace) and re-enables Ixeris.".to_string()
        });
        let bloat_button = Button::new()
            .secondary()
            .small()
            .on_press(move |_| {
                let mut bloat_status = bloat_status;
                spawn(async move {
                    let res = crate::launcher::off_ui(async move {
                        let mods_dir = oneclient_common::paths::cluster_mods_dir("1.21.11 Fabric")
                            .map_err(|e| e.to_string())?;
                        oneclient_core::game::clean_overhead_mods(&mods_dir).await
                    })
                    .await;
                    match res {
                        Ok(msg) => bloat_status.set(Some(msg)),
                        Err(err) => bloat_status.set(Some(err)),
                    }
                });
            })
            .text("Clean Overhead");

        let cache_desc = cache_status.read().clone().unwrap_or_else(|| {
            "Backs up Polydium's compiled Vulkan SPIR-V shaders and pipeline cache so reinstalls stay stutter-free.".to_string()
        });
        let cache_button = Button::new()
            .secondary()
            .small()
            .on_press(move |_| {
                let mut cache_status = cache_status;
                spawn(async move {
                    let res = crate::launcher::off_ui(async move {
                        let game_dir = oneclient_common::paths::shared_minecraft_dir()
                            .map_err(|e| e.to_string())?;
                        oneclient_core::game::backup_polydium_cache(&game_dir).await
                    })
                    .await;
                    match res {
                        Ok(msg) => cache_status.set(Some(msg)),
                        Err(err) => cache_status.set(Some(err)),
                    }
                });
            })
            .text("Backup Cache");

        let page = settings_page()
            .child(section_header("VoidClient Performance & Polydium"))
            .child(settings_row(
                IconType::Rocket02,
                "Graphics Renderer (Polydium)",
                "Runs Sodium + Vulkan merged via Polydium with discrete GPU forced before launch.",
                resettable(
                    void_renderer_field(void_renderer),
                    void_renderer,
                    launcher_defaults.void_renderer,
                ),
            ))
            .child(settings_row(
                IconType::LayersThree01,
                "Polydium Frames in Flight",
                "1 = lowest input latency, 2 = balanced 240 Hz smoothness, 3 = max throughput.",
                resettable(
                    void_fif_field(void_fif),
                    void_fif,
                    launcher_defaults.void_polydium_frames_in_flight,
                ),
            ))
            .child(settings_row(
                IconType::LineChartUp01,
                "Java 25 Performance Profile",
                "Smooth 240 Hz / Ultra Low Latency use Generational ZGC (<1 ms pauses); Max FPS uses tuned G1GC.",
                resettable(
                    void_gc_field(void_gc_profile),
                    void_gc_profile,
                    launcher_defaults.void_gc_profile,
                ),
            ))
            .child(settings_row(
                IconType::Sliders04,
                "Windows Smoothness Boost",
                "Disables EcoQoS throttling, trims hidden launcher RAM, and locks 1 ms timer resolution while playing.",
                resettable(
                    toggle(void_windows_boost),
                    void_windows_boost,
                    launcher_defaults.void_windows_boost,
                ),
            ))
            .child(settings_row(
                IconType::BarChartSquare02,
                "Windows Process Priority",
                "Scheduling priority applied to Minecraft javaw.exe (no admin required).",
                resettable(
                    void_win_priority_field(void_win_priority),
                    void_win_priority,
                    launcher_defaults.void_win_priority,
                ),
            ))
            .child(settings_row(
                IconType::Minus,
                "Avoid CPU Core 0 Interrupts",
                "Moves Minecraft threads off Core 0 on 8+ logical-thread CPUs to reduce DPC stutter.",
                resettable(
                    toggle(void_avoid_core0),
                    void_avoid_core0,
                    launcher_defaults.void_avoid_core0,
                ),
            ))
            .child(settings_row(
                IconType::CheckCircle,
                "Void Optimizer",
                optimize_desc,
                optimize_button,
            ))
            .child(settings_row(
                IconType::FileX02,
                "Clean Mod Bloat & Overlaps",
                bloat_desc,
                bloat_button,
            ))
            .child(settings_row(
                IconType::FolderCheck,
                "Backup Vulkan Shader Cache",
                cache_desc,
                cache_button,
            ))
            .child(section_header("VoidClient Quick Play & Extras"))
            .child(settings_row(
                IconType::Globe01,
                "Show Quick Play on Home",
                "Keep the Home screen minimal when off, or show 1-click server launch buttons when on.",
                resettable(
                    toggle(void_show_qp_home),
                    void_show_qp_home,
                    launcher_defaults.void_show_quick_play_on_home,
                ),
            ))
            .child(settings_row(
                IconType::Globe01,
                "Quick Play Servers",
                "Format: Name=address, Name=address (shown directly on Home screen).",
                TextInput::new(void_servers)
                    .placeholder("Hypixel=mc.hypixel.net, PvP Legacy=play.pvplegacy.net")
                    .expandable(true)
                    .width(Size::px(250.)),
            ))
            .child(settings_row(
                IconType::Pencil01,
                "Mission Control Notes",
                "Quick scratchpad for coords, server IPs, seeds, or mod reminders.",
                TextInput::new(void_notes)
                    .placeholder("Base: 120, 64, -400 | End portal: ...")
                    .expandable(true)
                    .width(Size::px(250.)),
            ))
            .child(settings_row(
                IconType::Link03,
                "Custom Discord App ID",
                "Optional: paste your own Discord Application ID to display custom VoidClient Rich Presence.",
                TextInput::new(void_discord_id)
                    .placeholder("Default")
                    .width(Size::px(220.)),
            ))
            .child(section_header(t(
                "oneclient.settings.minecraft.section.game",
            )))
            .child(settings_row(
                IconType::Maximize01,
                t("oneclient.settings.minecraft.force_fullscreen.title"),
                t("oneclient.settings.minecraft.force_fullscreen.description"),
                resettable(
                    toggle(fullscreen),
                    fullscreen,
                    defaults.force_fullscreen.unwrap_or(false),
                ),
            ))
            .child(settings_row(
                IconType::LayoutTop,
                t("oneclient.settings.minecraft.resolution.title"),
                t("oneclient.settings.minecraft.resolution.description"),
                resettable_all(
                    resolution_field(width, height),
                    vec![
                        (
                            width,
                            defaults
                                .resolution
                                .map(|r| r.width.to_string())
                                .unwrap_or_default(),
                        ),
                        (
                            height,
                            defaults
                                .resolution
                                .map(|r| r.height.to_string())
                                .unwrap_or_default(),
                        ),
                    ],
                ),
            ))
            .child(settings_row(
                IconType::Database01,
                t("oneclient.settings.minecraft.memory.title"),
                t("oneclient.settings.minecraft.memory.description"),
                resettable(
                    memory_field(
                        memory,
                        t("oneclient.common.default"),
                        oneclient_common::default_mem_max(),
                    ),
                    memory,
                    String::new(),
                ),
            ))
            .child(settings_row(
                IconType::Terminal,
                t("oneclient.settings.minecraft.jvm_args.title"),
                t("oneclient.settings.minecraft.jvm_args.description"),
                resettable(
                    TextInput::new(jvm_args)
                        .placeholder("-XX:+UseG1GC")
                        .expandable(true)
                        .width(Size::px(220.)),
                    jvm_args,
                    defaults.launch_args.clone().unwrap_or_default(),
                ),
            ))
            .child(settings_row(
                IconType::Play,
                t("oneclient.settings.minecraft.game_args.title"),
                t("oneclient.settings.minecraft.game_args.description"),
                resettable(
                    TextInput::new(game_args)
                        .placeholder("--tracy --tracyNoImages")
                        .expandable(true)
                        .width(Size::px(220.)),
                    game_args,
                    defaults.game_args.clone().unwrap_or_default(),
                ),
            ))
            .child(settings_row(
                IconType::CodeSnippet02,
                t("oneclient.settings.minecraft.launch_env.title"),
                t("oneclient.settings.minecraft.launch_env.description"),
                resettable(
                    TextInput::new(launch_env)
                        .placeholder("MESA_GL_VERSION_OVERRIDE=4.6")
                        .expandable(true)
                        .width(Size::px(220.)),
                    launch_env,
                    defaults.launch_env.clone().unwrap_or_default(),
                ),
            ))
            .child(section_header(t(
                "oneclient.settings.minecraft.section.content",
            )))
            .child(settings_row(
                IconType::RefreshCw01,
                t("oneclient.settings.minecraft.browser_updates.title"),
                t("oneclient.settings.minecraft.browser_updates.description"),
                resettable(
                    update_mode_field(update_mode),
                    update_mode,
                    defaults.browser_update_mode.unwrap_or_default(),
                ),
            ))
            .child(section_header(t(
                "oneclient.settings.minecraft.section.process",
            )))
            .child(settings_row(
                IconType::FilePlus02,
                t("oneclient.settings.minecraft.pre_launch.title"),
                t("oneclient.settings.minecraft.pre_launch.description"),
                resettable(
                    TextInput::new(pre_launch_command)
                        .placeholder("echo 'Game started'")
                        .expandable(true)
                        .width(Size::px(220.)),
                    pre_launch_command,
                    defaults.hook_pre.clone().unwrap_or_default(),
                ),
            ))
            .child(settings_row(
                IconType::ParagraphWrap,
                t("oneclient.settings.minecraft.wrapper.title"),
                t("oneclient.settings.minecraft.wrapper.description"),
                resettable(
                    TextInput::new(wrapper_command)
                        .placeholder("gamescope")
                        .expandable(true)
                        .width(Size::px(220.)),
                    wrapper_command,
                    defaults.hook_wrapper.clone().unwrap_or_default(),
                ),
            ))
            .child(settings_row(
                IconType::FileX02,
                t("oneclient.settings.minecraft.post_exit.title"),
                t("oneclient.settings.minecraft.post_exit.description"),
                resettable(
                    TextInput::new(post_exit_command)
                        .placeholder("echo 'Game exited'")
                        .expandable(true)
                        .width(Size::px(220.)),
                    post_exit_command,
                    defaults.hook_post.clone().unwrap_or_default(),
                ),
            ));

        #[cfg(target_os = "linux")]
        let page = page
            .child(settings_row(
                IconType::LineChartUp01,
                t("oneclient.settings.minecraft.gamemode.title"),
                t("oneclient.settings.minecraft.gamemode.description"),
                resettable(toggle(gamemode), gamemode, true),
            ))
            .child(settings_row(
                IconType::BarChartSquare02,
                t("oneclient.settings.minecraft.mangohud.title"),
                t("oneclient.settings.minecraft.mangohud.description"),
                resettable(toggle(mangohud), mangohud, false),
            ));

        let page = if gpus.read().is_empty() {
            page
        } else {
            page.child(section_header(t(
                "oneclient.settings.minecraft.section.graphics",
            )))
            .child(settings_row(
                IconType::Rocket02,
                t("oneclient.settings.minecraft.gpu.title"),
                t("oneclient.settings.minecraft.gpu.description"),
                resettable(gpu_field(gpu, &gpus.read()), gpu, None),
            ))
        };

        page.into_element()
    }
}

fn with_os_extra(
    mut update: ProfileUpdate,
    edit: impl FnOnce(&mut SettingsOsExtra),
) -> ProfileUpdate {
    let mut extra = crate::launcher::state()
        .ok()
        .and_then(|state| state.settings.read().global_game_settings.os_extra.clone())
        .unwrap_or_default();

    edit(&mut extra);
    update.os_extra = Patch::Set(extra);
    update
}

fn gpu_field(
    mut selected: State<Option<String>>,
    gpus: &[oneclient_core::game::gpu::Gpu],
) -> impl IntoElement {
    let system_default = t("oneclient.settings.minecraft.gpu.system_default");

    let default = oneclient_core::game::gpu::DEFAULT;

    let current = selected
        .read()
        .as_deref()
        .or(default)
        .and_then(|id| gpus.iter().find(|gpu| gpu.id == id))
        .map_or(system_default.to_string(), |gpu| gpu.name.clone());

    let offset = usize::from(default.is_none());
    let options = std::iter::repeat_n(system_default.to_string(), offset)
        .chain(gpus.iter().map(|gpu| gpu.name.clone()))
        .collect();
    let ids: Vec<String> = gpus.iter().map(|gpu| gpu.id.clone()).collect();

    Dropdown::new(current, options)
        .width(Size::px(220.))
        .height(Size::px(34.))
        .on_select(move |idx: usize| {
            selected.set(idx.checked_sub(offset).and_then(|i| ids.get(i).cloned()));
        })
}

#[allow(clippy::too_many_arguments)]
fn build_update(
    fullscreen: bool,
    width: &str,
    height: &str,
    memory: &str,
    jvm_args: &str,
    game_args: &str,
    launch_env: &str,
    pre: &str,
    wrapper: &str,
    post: &str,
    update_mode: PackageUpdateMode,
) -> ProfileUpdate {
    let resolution = match (width.trim(), height.trim()) {
        ("", "") => Patch::Clear,
        (w, h) => match (w.parse::<u32>(), h.parse::<u32>()) {
            (Ok(w), Ok(h)) => Patch::Set(Resolution::new(w, h)),
            _ => Patch::Unchanged,
        },
    };

    let mem_max = match memory.trim() {
        "" => Patch::Clear,
        m => m.parse::<u32>().map(Patch::Set).unwrap_or(Patch::Unchanged),
    };

    ProfileUpdate {
        force_fullscreen: Patch::Set(fullscreen),
        resolution,
        mem_max,
        launch_args: command_patch(jvm_args),
        game_args: command_patch(game_args),
        launch_env: command_patch(launch_env),
        hook_pre: command_patch(pre),
        hook_wrapper: command_patch(wrapper),
        hook_post: command_patch(post),
        browser_update_mode: Patch::Set(update_mode),
        ..Default::default()
    }
}

fn void_renderer_field(mut selected: State<VoidRendererMode>) -> impl IntoElement {
    let options: Vec<String> = VoidRendererMode::ALL
        .iter()
        .map(|mode| mode.label().to_string())
        .collect();

    Dropdown::new(selected.read().label(), options)
        .width(Size::px(250.))
        .height(Size::px(34.))
        .on_select(move |idx: usize| {
            if let Some(mode) = VoidRendererMode::ALL.get(idx).copied() {
                selected.set(mode);
            }
        })
}

fn void_gc_field(mut selected: State<VoidGcProfile>) -> impl IntoElement {
    let options: Vec<String> = VoidGcProfile::ALL
        .iter()
        .map(|profile| profile.label().to_string())
        .collect();

    Dropdown::new(selected.read().label(), options)
        .width(Size::px(250.))
        .height(Size::px(34.))
        .on_select(move |idx: usize| {
            if let Some(profile) = VoidGcProfile::ALL.get(idx).copied() {
                selected.set(profile);
            }
        })
}

fn void_fif_field(mut selected: State<u8>) -> impl IntoElement {
    let labels = ["1 (Lowest Latency)", "2 (Balanced 240 Hz)", "3 (Max Throughput)"];
    let current = labels
        .get(selected.read().saturating_sub(1) as usize)
        .copied()
        .unwrap_or(labels[1]);

    Dropdown::new(
        current,
        labels.iter().map(|s| (*s).to_string()).collect(),
    )
    .width(Size::px(220.))
    .height(Size::px(34.))
    .on_select(move |idx: usize| {
        selected.set((idx as u8 + 1).clamp(1, 3));
    })
}

fn void_win_priority_field(mut selected: State<VoidWinPriority>) -> impl IntoElement {
    let options: Vec<String> = VoidWinPriority::ALL
        .iter()
        .map(|p| p.label().to_string())
        .collect();

    Dropdown::new(selected.read().label(), options)
        .width(Size::px(220.))
        .height(Size::px(34.))
        .on_select(move |idx: usize| {
            if let Some(p) = VoidWinPriority::ALL.get(idx).copied() {
                selected.set(p);
            }
        })
}

fn format_quick_servers(servers: &[VoidQuickServer]) -> String {
    servers
        .iter()
        .map(|s| format!("{}={}", s.name, s.address))
        .collect::<Vec<_>>()
        .join(", ")
}

fn parse_quick_servers(raw: &str) -> Vec<VoidQuickServer> {
    raw.split(',')
        .filter_map(|entry| {
            let (name, addr) = entry.split_once('=')?;
            let name = name.trim();
            let addr = addr.trim();
            (!name.is_empty() && !addr.is_empty()).then(|| VoidQuickServer {
                name: name.to_string(),
                address: addr.to_string(),
            })
        })
        .collect()
}

fn update_mode_field(mut selected: State<PackageUpdateMode>) -> impl IntoElement {
    let options: Vec<String> = PackageUpdateMode::ALL
        .iter()
        .map(|mode| mode.label().to_string())
        .collect();

    Dropdown::new(selected.read().label(), options)
        .width(Size::px(220.))
        .height(Size::px(34.))
        .on_select(move |idx: usize| {
            if let Some(mode) = PackageUpdateMode::ALL.get(idx).copied() {
                selected.set(mode);
            }
        })
}

fn command_patch(value: &str) -> Patch<String> {
    match value.trim() {
        "" => Patch::Clear,
        v => Patch::Set(v.to_string()),
    }
}

fn resolution_field(width: State<String>, height: State<String>) -> impl IntoElement {
    rect()
        .horizontal()
        .cross_align(Alignment::Center)
        .spacing(8.)
        .child(
            TextInput::new(width)
                .placeholder("854")
                .on_validate(validate_number)
                .text_align(TextAlign::Center)
                .width(Size::px(70.))
                .text_align(TextAlign::Center),
        )
        .child(
            Icon::new(IconType::X)
                .size(14.)
                .color(colors::fg_secondary()),
        )
        .child(
            TextInput::new(height)
                .placeholder("480")
                .on_validate(validate_number)
                .text_align(TextAlign::Center)
                .width(Size::px(70.))
                .text_align(TextAlign::Center),
        )
        .into_element()
}

inventory::submit! {
    SearchItem {
        id: "minecraft.force_fullscreen",
        icon: IconType::Maximize01,
        title: "oneclient.settings.minecraft.force_fullscreen.title",
        description: "oneclient.settings.minecraft.force_fullscreen.description",
        keywords: &["fullscreen", "window"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.resolution",
        icon: IconType::LayoutTop,
        title: "oneclient.settings.minecraft.resolution.title",
        description: "oneclient.settings.minecraft.resolution.description",
        keywords: &["width", "height", "window size", "resolution"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.memory",
        icon: IconType::Database01,
        title: "oneclient.settings.minecraft.memory.title",
        description: "oneclient.layout.search.minecraft.memory.description",
        keywords: &["ram", "memory", "heap", "xmx"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.pre_launch",
        icon: IconType::FilePlus02,
        title: "oneclient.settings.minecraft.pre_launch.title",
        description: "oneclient.settings.minecraft.pre_launch.description",
        keywords: &["hook", "command", "pre launch", "prelaunch"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.wrapper",
        icon: IconType::ParagraphWrap,
        title: "oneclient.settings.minecraft.wrapper.title",
        description: "oneclient.settings.minecraft.wrapper.description",
        keywords: &["hook", "command", "wrapper", "gamescope"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.post_exit",
        icon: IconType::FileX02,
        title: "oneclient.settings.minecraft.post_exit.title",
        description: "oneclient.settings.minecraft.post_exit.description",
        keywords: &["hook", "command", "post exit", "postexit"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.jvm_args",
        icon: IconType::Terminal,
        title: "oneclient.settings.minecraft.jvm_args.title",
        description: "oneclient.settings.minecraft.jvm_args.description",
        keywords: &["jvm", "java", "arguments", "args", "flags", "gc"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.game_args",
        icon: IconType::Play,
        title: "oneclient.settings.minecraft.game_args.title",
        description: "oneclient.settings.minecraft.game_args.description",
        keywords: &["game", "arguments", "args", "launch options"],
        route: Route::SettingsMinecraft {},
    }
}

#[cfg(target_os = "linux")]
inventory::submit! {
    SearchItem {
        id: "minecraft.gamemode",
        icon: IconType::LineChartUp01,
        title: "oneclient.settings.minecraft.gamemode.title",
        description: "oneclient.settings.minecraft.gamemode.description",
        keywords: &["gamemode", "feral", "performance", "linux"],
        route: Route::SettingsMinecraft {},
    }
}

#[cfg(target_os = "linux")]
inventory::submit! {
    SearchItem {
        id: "minecraft.mangohud",
        icon: IconType::BarChartSquare02,
        title: "oneclient.settings.minecraft.mangohud.title",
        description: "oneclient.settings.minecraft.mangohud.description",
        keywords: &["mangohud", "fps", "overlay", "hud", "linux"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.launch_env",
        icon: IconType::CodeSnippet02,
        title: "oneclient.settings.minecraft.launch_env.title",
        description: "oneclient.settings.minecraft.launch_env.description",
        keywords: &["environment", "env", "variables", "env vars"],
        route: Route::SettingsMinecraft {},
    }
}

inventory::submit! {
    SearchItem {
        id: "minecraft.browser_updates",
        icon: IconType::RefreshCw01,
        title: "oneclient.settings.minecraft.browser_updates.title",
        description: "oneclient.settings.minecraft.browser_updates.description",
        keywords: &["update", "mods", "auto update", "content"],
        route: Route::SettingsMinecraft {},
    }
}
