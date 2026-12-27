package dev.voidclient;

import dev.voidclient.VoidConfig.HudProfile;
import dev.voidclient.VoidConfig.HudWidgetId;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

/**
 * Right-Ctrl VoidCore Extras menu (obsidian-violet Liquid Glass, non-conflicting with Right Shift).
 */
public final class VoidMenuScreen extends Screen {
    private static final String[] TABS = {"HUD", "PvP", "Visuals", "Utility", "Profiles"};

    private final Screen parent;
    private int activeTab = 0;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public VoidMenuScreen(Screen parent) {
        super(Text.literal("VoidCore Extras"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.panelW = Math.min(460, this.width - 24);
        this.panelH = Math.min(284, this.height - 24);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        int tabGap = 4;
        int tabAreaW = this.panelW - 24;
        int tabW = (tabAreaW - tabGap * (TABS.length - 1)) / TABS.length;
        int tabY = this.panelY + 30;
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            String label = (i == activeTab) ? "§d● " + TABS[i] : "§7" + TABS[i];
            addDrawableChild(ButtonWidget.builder(Text.literal(label), btn -> {
                this.activeTab = idx;
                this.clearAndInit();
            }).dimensions(this.panelX + 12 + i * (tabW + tabGap), tabY, tabW, 20).build());
        }

        buildTabControls(this.panelX + 12, this.panelY + 56, (this.panelW - 32) / 2);

        int footerY = this.panelY + this.panelH - 28;
        addDrawableChild(ButtonWidget.builder(Text.literal("§d✎ Edit HUD Layout"), btn -> {
            if (this.client != null) {
                VoidCoreClient.CONFIG.hudMasterEnabled = true;
                this.client.setScreen(new VoidHudEditorScreen(this));
            }
        }).dimensions(this.panelX + 12, footerY, 128, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Accent: " + VoidCoreClient.CONFIG.accentName()), btn -> {
            VoidCoreClient.CONFIG.cycleAccentColor();
            VoidCoreClient.CONFIG.save();
            this.clearAndInit();
        }).dimensions(this.panelX + 146, footerY, 108, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), btn -> close())
                .dimensions(this.panelX + this.panelW - 84, footerY, 72, 20).build());
    }

    private void buildTabControls(int leftX, int startY, int colW) {
        VoidConfig cfg = VoidCoreClient.CONFIG;
        int rightX = leftX + colW + 8;

        switch (activeTab) {
            case 0 -> { // HUD Master + 16 widgets
                addToggle(leftX, startY, colW * 2 + 8, "Master HUD Overlay",
                        () -> cfg.hudMasterEnabled,
                        v -> cfg.hudMasterEnabled = v);

                int gridStart = startY + 23;
                int rowH = 21;
                HudWidgetId[] ids = HudWidgetId.values();
                for (int i = 0; i < ids.length; i++) {
                    HudWidgetId id = ids[i];
                    int col = i % 2;
                    int row = i / 2;
                    int bx = col == 0 ? leftX : rightX;
                    int by = gridStart + row * rowH;
                    addToggle(bx, by, colW, id.label,
                            () -> cfg.isWidgetEnabled(id),
                            v -> {
                                cfg.setWidgetEnabled(id, v);
                                this.clearAndInit();
                            });
                }
            }
            case 1 -> { // PvP
                addToggle(leftX, startY, colW, "Toggle Sprint", () -> cfg.toggleSprint, v -> cfg.toggleSprint = v);
                addToggle(rightX, startY, colW, "Toggle Sneak", () -> cfg.toggleSneak, v -> cfg.toggleSneak = v);

                addToggle(leftX, startY + 24, colW, "Move State Pill", () -> cfg.showMovementStatePill, v -> cfg.showMovementStatePill = v);
                addToggle(rightX, startY + 24, colW, "Hit Marker X", () -> cfg.hitMarker, v -> cfg.hitMarker = v);

                addToggle(leftX, startY + 48, colW, "Crit Hit Marker", () -> cfg.hitMarkerCritAccent, v -> cfg.hitMarkerCritAccent = v);
                addToggle(rightX, startY + 48, colW, "Totem Pop Alert", () -> cfg.totemPopAlert, v -> cfg.totemPopAlert = v);

                addToggle(leftX, startY + 72, colW, "Low Health Pulse", () -> cfg.lowHealthPulse, v -> cfg.lowHealthPulse = v);
                addToggle(rightX, startY + 72, colW, "Custom Crosshair", () -> cfg.customCrosshair, v -> cfg.customCrosshair = v);

                addDrawableChild(ButtonWidget.builder(
                        Text.literal("Crosshair: " + cfg.crosshairStyle.displayName),
                        btn -> {
                            cfg.crosshairStyle = cfg.crosshairStyle.next();
                            cfg.save();
                            btn.setMessage(Text.literal("Crosshair: " + cfg.crosshairStyle.displayName));
                        }).dimensions(leftX, startY + 96, colW, 20).build());

                addToggle(rightX, startY + 96, colW, "Dynamic Gap", () -> cfg.crosshairDynamicGap, v -> cfg.crosshairDynamicGap = v);

                addSlider(leftX, startY + 122, colW, 0.0, 1.0, 0.05, () -> cfg.hurtCamScale, v -> cfg.hurtCamScale = (float) v,
                        v -> String.format(Locale.ROOT, "Hurt Cam: %d%%", Math.round(v * 100)));
                addSlider(rightX, startY + 122, colW, 0, 10, 1, () -> cfg.crosshairGap, v -> cfg.crosshairGap = (int) Math.round(v),
                        v -> "Crosshair Gap: " + (int) Math.round(v));
            }
            case 2 -> { // Visuals
                addToggle(leftX, startY, colW, "Fullbright", () -> cfg.fullbright, v -> cfg.fullbright = v);
                addToggle(rightX, startY, colW, "Low Fire", () -> cfg.lowFire, v -> cfg.lowFire = v);

                addToggle(leftX, startY + 24, colW, "No Pumpkin", () -> cfg.noPumpkinOverlay, v -> cfg.noPumpkinOverlay = v);
                addToggle(rightX, startY + 24, colW, "No Vignette", () -> cfg.noVignette, v -> cfg.noVignette = v);

                addToggle(leftX, startY + 48, colW, "Smooth Zoom (C)", () -> cfg.smoothZoom, v -> cfg.smoothZoom = v);
                addToggle(rightX, startY + 48, colW, "Zoom Sens Scale", () -> cfg.zoomSensitivityScale, v -> cfg.zoomSensitivityScale = v);

                addToggle(leftX, startY + 72, colW, "Top Glow Line", () -> cfg.showTopGlowLine, v -> cfg.showTopGlowLine = v);
                addToggle(rightX, startY + 72, colW, "Text Shadow", () -> cfg.textShadow, v -> cfg.textShadow = v);

                addSlider(leftX, startY + 98, colW, 0.0, 0.95, 0.05, () -> cfg.panelOpacity, v -> cfg.panelOpacity = (float) v,
                        v -> String.format(Locale.ROOT, "Panel Opacity: %d%%", Math.round(v * 100)));
                addSlider(rightX, startY + 98, colW, 0.15, 0.7, 0.05, () -> cfg.lowFireOffset, v -> cfg.lowFireOffset = (float) v,
                        v -> String.format(Locale.ROOT, "Low Fire Drop: %.2f", v));

                addSlider(leftX, startY + 124, colW * 2 + 8, 0.08, 0.55, 0.02, () -> cfg.zoomFovFactor, v -> cfg.zoomFovFactor = (float) v,
                        v -> String.format(Locale.ROOT, "Zoom FOV Factor: %.2fx", v));
            }
            case 3 -> { // Utility
                addToggle(leftX, startY, colW, "Auto GG", () -> cfg.autoGg, v -> cfg.autoGg = v);
                addToggle(rightX, startY, colW, "Chat Timestamps", () -> cfg.chatTimestamps, v -> cfg.chatTimestamps = v);

                addToggle(leftX, startY + 24, colW, "Chat Anti-Spam", () -> cfg.chatAntiSpam, v -> cfg.chatAntiSpam = v);
                addToggle(rightX, startY + 24, colW, "Void Window Title", () -> cfg.voidWindowTitle, v -> cfg.voidWindowTitle = v);

                addToggle(leftX, startY + 48, colW, "Mouse Spike Clamp", () -> cfg.mouseSpikeClamp, v -> cfg.mouseSpikeClamp = v);
                addToggle(rightX, startY + 48, colW, "Extra Title Button", () -> cfg.voidTitleScreenPolish, v -> cfg.voidTitleScreenPolish = v);

                addToggle(leftX, startY + 72, colW, "Show Waypoints", () -> cfg.showWaypoints, v -> cfg.showWaypoints = v);
                addDrawableChild(ButtonWidget.builder(Text.literal("Add Waypoint Here"), btn -> {
                    VoidCoreClient.addWaypointAtPlayer(this.client);
                    this.clearAndInit();
                }).dimensions(rightX, startY + 72, colW, 20).build());

                addDrawableChild(ButtonWidget.builder(
                        Text.literal("Clear Waypoints (" + cfg.waypoints.size() + ")"),
                        btn -> {
                            cfg.waypoints.clear();
                            cfg.save();
                            this.clearAndInit();
                        }).dimensions(leftX, startY + 98, colW * 2 + 8, 20).build());
            }
            case 4 -> { // Profiles
                int pw = (colW * 2 + 8 - 12) / 4;
                HudProfile[] ps = HudProfile.values();
                for (int i = 0; i < ps.length; i++) {
                    HudProfile p = ps[i];
                    String label = (cfg.activeProfile == p ? "§d● " : "§7") + p.displayName;
                    addDrawableChild(ButtonWidget.builder(Text.literal(label), btn -> {
                        switch (p) {
                            case CLEAN -> cfg.applyCleanPreset();
                            case MINIMAL -> cfg.applyMinimalPreset();
                            case PVP -> cfg.applyPvpTournamentPreset();
                            case SMP -> cfg.applySmpFullPreset();
                        }
                        this.clearAndInit();
                    }).dimensions(leftX + i * (pw + 4), startY, pw, 20).build());
                }

                addDrawableChild(ButtonWidget.builder(Text.literal("§a✦ Clean (0 Clutter)"), btn -> {
                    cfg.applyCleanPreset();
                    this.clearAndInit();
                }).dimensions(leftX, startY + 30, colW, 22).build());

                addDrawableChild(ButtonWidget.builder(Text.literal("§f✦ Minimal (FPS + Graph)"), btn -> {
                    cfg.applyMinimalPreset();
                    this.clearAndInit();
                }).dimensions(rightX, startY + 30, colW, 22).build());

                addDrawableChild(ButtonWidget.builder(Text.literal("§d✦ PvP Tournament"), btn -> {
                    cfg.applyPvpTournamentPreset();
                    this.clearAndInit();
                }).dimensions(leftX, startY + 58, colW, 22).build());

                addDrawableChild(ButtonWidget.builder(Text.literal("§b✦ SMP Full"), btn -> {
                    cfg.applySmpFullPreset();
                    this.clearAndInit();
                }).dimensions(rightX, startY + 58, colW, 22).build());

                addDrawableChild(ButtonWidget.builder(Text.literal("Reset Active Positions"), btn -> {
                    cfg.resetProfileLayout(cfg.activeProfile);
                    cfg.save();
                    this.clearAndInit();
                }).dimensions(leftX, startY + 86, colW, 20).build());

                addDrawableChild(ButtonWidget.builder(Text.literal("§cReset All Defaults"), btn -> {
                    cfg.reset();
                    this.clearAndInit();
                }).dimensions(rightX, startY + 86, colW, 20).build());
            }
        }
    }

    private void addToggle(int x, int y, int w, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        addDrawableChild(ButtonWidget.builder(toggleText(label, getter.getAsBoolean()), btn -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            VoidCoreClient.CONFIG.save();
            btn.setMessage(toggleText(label, next));
        }).dimensions(x, y, w, 19).build());
    }

    private static Text toggleText(String label, boolean on) {
        return Text.literal(label + ": " + (on ? "§aON" : "§8OFF"));
    }

    private void addSlider(int x, int y, int w, double min, double max, double step,
                           DoubleSupplier getter, DoubleConsumer setter, DoubleFunction<String> formatter) {
        double current = getter.getAsDouble();
        double norm = (max > min) ? (current - min) / (max - min) : 0.0;
        addDrawableChild(new SliderWidget(x, y, w, 20, Text.literal(formatter.apply(current)), Math.max(0.0, Math.min(1.0, norm))) {
            @Override
            protected void updateMessage() {
                setMessage(Text.literal(formatter.apply(snapped())));
            }

            @Override
            protected void applyValue() {
                setter.accept(snapped());
                VoidCoreClient.CONFIG.save();
            }

            private double snapped() {
                double raw = min + this.value * (max - min);
                return Math.max(min, Math.min(max, Math.round(raw / step) * step));
            }
        });
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        super.renderBackground(context, mouseX, mouseY, deltaTicks);
        VoidConfig cfg = VoidCoreClient.CONFIG;
        int accent = cfg.resolvedAccent(System.currentTimeMillis());
        context.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + this.panelH, 0xCC0B0B12);
        context.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + 25, 0xDD141222);
        context.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + 2, accent);
        context.drawStrokedRectangle(this.panelX, this.panelY, this.panelW, this.panelH, 0x448B5CF6);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        super.render(context, mouseX, mouseY, deltaTicks);
        VoidStatsTracker stats = VoidCoreClient.STATS;
        context.drawTextWithShadow(this.textRenderer, "§d§lVOIDCLIENT §7— VoidCore Extras", this.panelX + 12, this.panelY + 9, 0xFFFFFFFF);
        String badge = String.format(Locale.ROOT, "§7%d FPS §8| §d%s §8| §f%s",
                stats.getFps(), stats.getRendererTag(), VoidCoreClient.CONFIG.activeProfile.displayName);
        int bw = this.textRenderer.getWidth(badge);
        context.drawTextWithShadow(this.textRenderer, badge, this.panelX + this.panelW - bw - 12, this.panelY + 9, 0xFFFFFFFF);
    }

    @Override
    public void close() {
        VoidCoreClient.CONFIG.save();
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }
}
