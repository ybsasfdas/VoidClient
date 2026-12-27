use freya::animation::*;
use freya::prelude::*;
use freya::router::RouterContext;

use crate::components::{Button, Icon, IconType, LobbyHeroChip};
use oneclient_common::parse_mc_version;
use oneclient_core::clusters::ClusterKind;

use crate::hooks::{
    settled_or_loading, use_active_cluster_id, use_clusters, use_dispatch, use_game_snapshot,
    use_launcher, use_settings_snapshot, use_version_metadata,
};
use crate::i18n::t;
use crate::routes::Route;
use crate::theme::{colors, rounded, text_size};
use crate::ui::border_all_color;
use crate::utils::sort_clusters_for_home;
use crate::view::app::{folder_in_use, launch_button_state, launch_syncing};
use oneclient_common::VoidPlayMode;

#[derive(PartialEq)]
pub struct ActiveClusterPanel;

impl Component for ActiveClusterPanel {
    fn render(&self) -> impl IntoElement {
        let clusters_query = use_clusters();
        let mut active_id = use_active_cluster_id();
        let dispatch = use_dispatch();
        let game = use_game_snapshot();
        let launcher = use_launcher();
        let settings = use_settings_snapshot().settings;
        let mode_status = use_state(|| None::<String>);

        let clusters = settled_or_loading(&clusters_query).unwrap_or_default();

        let sorted = sort_clusters_for_home(clusters);

        if active_id.read().is_none()
            && let Some(first) = sorted.first()
        {
            *active_id.write() = Some(first.id);
        }

        let active = active_id
            .read()
            .and_then(|id| sorted.iter().find(|c| c.id == id).cloned())
            .or_else(|| sorted.first().cloned());

        let dep = active.as_ref().map(|c| c.id);
        let intro = use_animation_with_dependencies(&dep, |conf, _| {
            conf.on_creation(OnCreation::Run);
            conf.on_change(OnChange::Rerun);
            AnimNum::new(0., 1.)
                .time(440)
                .ease(Ease::Out)
                .function(Function::Cubic)
        });
        let p = intro.get().value();
        let slide_x = (p - 1.0) * 48.0;

        let parsed = active
            .as_ref()
            .and_then(|c| parse_mc_version(&c.mc_version));
        let metadata = use_version_metadata(
            parsed.as_ref().map(|p| p.major),
            parsed.and_then(|p| p.key()),
            active.as_ref().map(|c| c.mc_loader),
        );

        let Some(cluster) = active else {
            return rect()
                .vertical()
                .width(Size::fill())
                .main_align(Alignment::Center)
                .child(
                    label()
                        .text(t("oneclient.components.active_cluster_panel.empty"))
                        .font_size(text_size(24.))
                        .color(colors::on_art_secondary()),
                )
                .child(LobbyHeroChip);
        };

        let version = cluster.default_name();
        let (title, subtitle) = if cluster.user_created && cluster.kind != ClusterKind::OneClient {
            (cluster.name.clone(), version)
        } else {
            let mut parts = vec!["VoidClient".to_string()];
            let title = if cluster.has_own_name() {
                parts.push(version);
                cluster.name.clone()
            } else {
                version
            };
            parts.extend(metadata.map(|m| m.name.clone()));
            (title, parts.join(" · "))
        };
        let cluster_id = cluster.id;
        let cluster_folder = cluster.folder_name.clone();
        let syncing = launch_syncing(&launcher, cluster.uses_bundles());
        let (shared_dir_taken, launch_tooltip) = folder_in_use(&game, &sorted, cluster_id);
        let engine_badge = format!(
            "{} · {}",
            settings.void_renderer.label(),
            settings.void_gc_profile.label()
        );
        let play_mode = settings.void_play_mode;
        let quick_servers = settings.void_quick_servers.clone();
        let status_note = mode_status.read().clone();
        let deck_dispatch = dispatch.clone();
        let qp_dispatch = dispatch.clone();
        let play_enabled = launch_button_state(&game, cluster_id, syncing, shared_dir_taken).1;

        rect()
            .vertical()
            .width(Size::fill())
            .main_align(Alignment::Center)
            .cross_align(Alignment::Start)
            .offset_x(slide_x)
            .opacity(p)
            .child(
                label()
                    .text(title)
                    .width(Size::fill())
                    .max_lines(1)
                    .text_overflow(TextOverflow::Ellipsis)
                    .font_size(text_size(56.))
                    .line_height(1.1)
                    .font_weight(FontWeight::BOLD)
                    .color(colors::on_art()),
            )
            .child(
                label()
                    .text(subtitle)
                    .font_size(text_size(16.))
                    .font_weight(FontWeight::SEMI_BOLD)
                    .color(colors::on_art_secondary()),
            )
            .child(
                rect()
                    .horizontal()
                    .spacing(8.)
                    .cross_align(Alignment::Center)
                    .margin(Gaps::new(8., 0., 0., 0.))
                    .child(launch_button(
                        cluster_id,
                        dispatch,
                        launch_button_state(&game, cluster_id, syncing, shared_dir_taken),
                        launch_tooltip,
                    ))
                    .child(cluster_settings_button(cluster_id))
                    .child(
                        rect()
                            .padding(Gaps::new_symmetric(5., 10.))
                            .corner_radius(rounded(999.))
                            .background(colors::page_elevated().with_a(185))
                            .border(border_all_color(1., colors::brand().with_a(120)))
                            .child(
                                label()
                                    .text(engine_badge)
                                    .font_size(text_size(12.))
                                    .color(colors::on_art()),
                            ),
                    ),
            )
            .child(
                rect()
                    .horizontal()
                    .spacing(6.)
                    .cross_align(Alignment::Center)
                    .margin(Gaps::new(10., 0., 0., 0.))
                    .child(play_mode_chip(
                        "PvP Max FPS",
                        play_mode == VoidPlayMode::PvpMaxFps,
                        cluster_folder.clone(),
                        VoidPlayMode::PvpMaxFps,
                        deck_dispatch.clone(),
                        mode_status,
                    ))
                    .child(play_mode_chip(
                        "Visuals & Shaders",
                        play_mode == VoidPlayMode::VisualsShaders,
                        cluster_folder,
                        VoidPlayMode::VisualsShaders,
                        deck_dispatch,
                        mode_status,
                    ))
                    .map(status_note, |el, msg| {
                        el.child(
                            label()
                                .text(msg)
                                .font_size(text_size(11.))
                                .color(colors::on_art_secondary()),
                        )
                    }),
            )
            .maybe(!quick_servers.is_empty(), |el| {
                let mut row = rect()
                    .horizontal()
                    .spacing(6.)
                    .cross_align(Alignment::Center)
                    .margin(Gaps::new(8., 0., 0., 0.))
                    .child(
                        label()
                            .text("Quick Play:")
                            .font_size(text_size(12.))
                            .color(colors::on_art_secondary()),
                    );
                for srv in quick_servers.into_iter().take(4) {
                    let addr = srv.address.clone();
                    let label_text = srv.name.clone();
                    let d = qp_dispatch.clone();
                    row = row.child(
                        Button::new()
                            .secondary()
                            .small()
                            .enabled(play_enabled)
                            .tooltip(addr.clone())
                            .on_press(move |_| {
                                if play_enabled {
                                    d.launch_cluster_quick_play(cluster_id, addr.clone());
                                }
                            })
                            .text(label_text),
                    );
                }
                el.child(row)
            })
            .child(LobbyHeroChip)
    }
}

fn launch_button(
    cluster_id: i64,
    dispatch: crate::Actions,
    state: (&'static str, bool),
    tooltip: Option<String>,
) -> impl IntoElement {
    let (label, enabled) = state;
    Button::new()
        .primary()
        .medium()
        .font_size(text_size(16.))
        .font_weight(FontWeight::from(450))
        .enabled(enabled)
        .map(tooltip.filter(|_| !enabled), Button::tooltip)
        .padding(Gaps::new_symmetric(8., 24.))
        .on_press(move |_| {
            if enabled {
                dispatch.launch_cluster(cluster_id);
            }
        })
        .text(label)
}

fn cluster_settings_button(cluster_id: i64) -> impl IntoElement {
    Button::new()
        .ghost()
        .icon()
        .foreground(colors::on_art())
        .tooltip(t("oneclient.components.active_cluster_panel.settings"))
        .on_press(move |_| {
            let _ = RouterContext::get().push(Route::ClusterOverview { cluster_id });
        })
        .child(Icon::new(IconType::Settings04).size(20.))
}

fn play_mode_chip(
    text: &'static str,
    active: bool,
    folder_name: String,
    mode: VoidPlayMode,
    dispatch: crate::Actions,
    mut status: State<Option<String>>,
) -> impl IntoElement {
    let btn = if active {
        Button::new().primary().small()
    } else {
        Button::new().secondary().small()
    };
    btn.on_press(move |_| {
        let folder = folder_name.clone();
        let d = dispatch.clone();
        spawn(async move {
            let res = crate::launcher::off_ui(async move {
                let game_dir = oneclient_common::paths::shared_minecraft_dir()
                    .map_err(|e| e.to_string())?;
                let mods_dir = oneclient_common::paths::cluster_mods_dir(&folder).ok();
                oneclient_core::game::apply_play_mode(&game_dir, mods_dir.as_deref(), mode).await
            })
            .await;
            match res {
                Ok(msg) => {
                    d.edit_settings(move |next| next.void_play_mode = mode);
                    status.set(Some(msg));
                }
                Err(err) => status.set(Some(err)),
            }
        });
    })
    .text(text)
}
