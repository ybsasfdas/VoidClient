package dev.voidclient;

import dev.voidclient.VoidConfig.HudWidgetId;
import dev.voidclient.VoidConfig.WidgetLayout;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Obsidian-violet Liquid Glass HUD renderer for VoidCore (Polydium/Vulkan & Sodium safe).
 */
public final class VoidHudRenderer {
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final float[] GRAPH_BUF = new float[60];

    private VoidHudRenderer() {}

    public static void render(DrawContext ctx) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.world == null || client.options.hudHidden) {
            return;
        }
        VoidConfig cfg = VoidCoreClient.CONFIG;
        VoidStatsTracker stats = VoidCoreClient.STATS;
        stats.recomputeIfNeeded();

        int sw = client.getWindow().getScaledWidth();
        int sh = client.getWindow().getScaledHeight();
        int accent = cfg.resolvedAccent(System.currentTimeMillis());

        // Low-health subtle border pulse
        if (cfg.lowHealthPulse && client.player.getHealth() <= 6.0f && !client.player.isCreative()) {
            float pulse = 0.25f + 0.20f * (float) Math.sin(System.currentTimeMillis() / 140.0);
            int alpha = Math.max(20, Math.min(120, Math.round(pulse * 255.0f)));
            int borderColor = (alpha << 24) | 0xEF4444;
            ctx.fill(0, 0, sw, 3, borderColor);
            ctx.fill(0, sh - 3, sw, sh, borderColor);
            ctx.fill(0, 0, 3, sh, borderColor);
            ctx.fill(sw - 3, 0, sw, sh, borderColor);
        }

        // Totem alert pill
        if (cfg.totemPopAlert && stats.isTotemAlertActive()) {
            String msg = "TOTEM POPPED";
            int tw = client.textRenderer.getWidth(msg) + 16;
            int tx = (sw - tw) / 2;
            int ty = sh / 2 + 28;
            drawGlassPanel(ctx, tx, ty, tw, 16, cfg, 0xFFF59E0B);
            drawText(ctx, client.textRenderer, msg, tx + 8, ty + 4, 0xFFFDE68A, cfg);
        }

        // Custom crosshair
        if (cfg.customCrosshair) {
            drawCustomCrosshair(ctx, sw / 2, sh / 2, cfg, accent, client.player.getVelocity().horizontalLength());
        }

        // Hit marker X flash
        if (cfg.hitMarker && stats.isHitMarkerActive()) {
            int hmColor = (cfg.hitMarkerCritAccent && stats.isHitMarkerCrit()) ? 0xFFF59E0B : 0xFFFFFFFF;
            drawHitMarker(ctx, sw / 2, sh / 2, hmColor);
        }

        // Render all 16 HUD widgets only when master switch is ON
        if (cfg.hudMasterEnabled) {
            for (HudWidgetId id : HudWidgetId.values()) {
                if (!cfg.isWidgetEnabled(id)) {
                    continue;
                }
                WidgetLayout layout = cfg.layoutOf(id);
                renderWidget(ctx, client, id, layout, cfg, stats, accent, false);
            }
        }

        // ToggleSprint / Sneak compact pill above hotbar right
        if (cfg.showMovementStatePill && (VoidCoreClient.isSprintToggled() || VoidCoreClient.isSneakToggled())) {
            String pill = VoidCoreClient.isSneakToggled() ? "Sneaking [T]" : "Sprinting [T]";
            int pw = client.textRenderer.getWidth(pill) + 10;
            int px = sw / 2 + 96;
            int py = sh - 20;
            drawGlassPanel(ctx, px, py, pw, 14, cfg, accent);
            drawText(ctx, client.textRenderer, pill, px + 5, py + 3, 0xFFECEBFF, cfg);
        }

        // Waypoints bar (same dimension, up to 3 nearest)
        if (cfg.showWaypoints && !cfg.waypoints.isEmpty()) {
            renderWaypoints(ctx, client, sw, cfg, accent);
        }
    }

    public static int[] renderWidget(
            DrawContext ctx,
            MinecraftClient client,
            HudWidgetId id,
            WidgetLayout layout,
            VoidConfig cfg,
            VoidStatsTracker stats,
            int accent,
            boolean editorPreview
    ) {
        TextRenderer tr = client.textRenderer;
        int maxX = Math.max(0, client.getWindow().getScaledWidth() - 24);
        int maxY = Math.max(0, client.getWindow().getScaledHeight() - 16);
        int x = Math.max(0, Math.min(layout.x, maxX));
        int y = Math.max(0, Math.min(layout.y, maxY));
        int w = 0;
        int h = 0;

        switch (id) {
            case WATERMARK -> {
                String text = "VOIDCLIENT 1.21.11 [" + stats.getRendererTag() + "]";
                w = tr.getWidth(text) + 12;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, "VOID", x + 6, y + 4, accent, cfg);
                int vw = tr.getWidth("VOID");
                drawText(ctx, tr, "CLIENT 1.21.11 [" + stats.getRendererTag() + "]", x + 6 + vw, y + 4, 0xFFECEBFF, cfg);
            }
            case FPS -> {
                String line = stats.getFps() + " FPS  1%: " + stats.getLow1Fps();
                w = tr.getWidth(line) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, line, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case FRAMETIME -> {
                w = 128;
                h = 34;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                String header = String.format(Locale.ROOT, "%.2f ms  0.1%%: %d", stats.getAvgMs(), stats.getLow01Fps());
                drawText(ctx, tr, header, x + 5, y + 3, 0xFFD8D4F5, cfg);
                stats.copyRecentFrameTimesMs(GRAPH_BUF);
                int baseY = y + h - 3;
                int maxBarH = 17;
                for (int i = 0; i < GRAPH_BUF.length; i++) {
                    float ms = GRAPH_BUF[i];
                    if (ms <= 0.01f) continue;
                    int barH = Math.max(1, Math.min(maxBarH, Math.round((ms / 12.0f) * maxBarH)));
                    int barColor = ms <= 4.3f ? 0xFF34D399 : (ms <= 8.4f ? 0xFFFBBF24 : 0xFFEF4444);
                    int bx = x + 4 + i * 2;
                    ctx.fill(bx, baseY - barH, bx + 1, baseY, barColor);
                }
            }
            case PING -> {
                int ping = getPing(client);
                int color = ping < 50 ? 0xFF34D399 : (ping < 120 ? 0xFFFBBF24 : 0xFFEF4444);
                String text = ping + " ms";
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, color, cfg);
            }
            case CPS -> {
                String text = stats.getLeftCps() + " | " + stats.getRightCps() + " CPS";
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case KEYSTROKES -> {
                w = 68;
                h = 84;
                drawKeyBox(ctx, tr, x + 23, y, 22, 20, "W", client.options.forwardKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x, y + 22, 22, 20, "A", client.options.leftKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x + 23, y + 22, 22, 20, "S", client.options.backKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x + 46, y + 22, 22, 20, "D", client.options.rightKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x, y + 44, 68, 16, "───", client.options.jumpKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x, y + 62, 33, 20, "LMB", client.options.attackKey.isPressed(), cfg, accent);
                drawKeyBox(ctx, tr, x + 35, y + 62, 33, 20, "RMB", client.options.useKey.isPressed(), cfg, accent);
            }
            case COMBO -> {
                int combo = stats.getCombo();
                String text = combo > 0 ? combo + " Combo" : (editorPreview ? "3 Combo" : "0 Combo");
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, combo >= 3 ? accent : 0xFF4B4763);
                drawText(ctx, tr, text, x + 5, y + 4, combo >= 3 ? 0xFFF5F3FF : 0xFFB8B4CC, cfg);
            }
            case REACH -> {
                double r = stats.getLastReach();
                String text = r > 0.01 ? String.format(Locale.ROOT, "%.2f m", r)
                        : (editorPreview ? "2.84 m" : "0.00 m");
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case ARMOR -> {
                EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
                w = 108;
                h = 38;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                int idx = 0;
                for (EquipmentSlot slot : slots) {
                    ItemStack st = client.player.getEquippedStack(slot);
                    String pct = st.isEmpty() ? "--" : (st.isDamageable()
                            ? Math.round((1.0f - (float) st.getDamage() / st.getMaxDamage()) * 100.0f) + "%"
                            : "OK");
                    int cx = x + 6 + idx * 25;
                    int color = st.isDamageable() && st.getDamage() > st.getMaxDamage() * 0.75 ? 0xFFEF4444 : 0xFFECEBFF;
                    if (!st.isEmpty()) {
                        ctx.drawItem(st, cx, y + 4);
                    }
                    drawText(ctx, tr, pct, cx, y + 23, color, cfg);
                    idx++;
                }
            }
            case POTIONS -> {
                Collection<StatusEffectInstance> effects = client.player.getStatusEffects();
                if (effects.isEmpty() && !editorPreview) {
                    return new int[]{110, 20};
                }
                List<String> lines = new ArrayList<>();
                if (effects.isEmpty()) {
                    lines.add("Speed II  1:24");
                } else {
                    for (StatusEffectInstance e : effects) {
                        int sec = Math.max(0, e.getDuration() / 20);
                        String time = String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
                        String name = e.getEffectType().value().getName().getString();
                        int amp = e.getAmplifier() + 1;
                        lines.add(name + (amp > 1 ? " " + amp : "") + "  " + time);
                    }
                }
                int maxW = 60;
                for (String s : lines) maxW = Math.max(maxW, tr.getWidth(s));
                w = maxW + 10;
                h = lines.size() * 11 + 7;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                for (int i = 0; i < lines.size(); i++) {
                    drawText(ctx, tr, lines.get(i), x + 5, y + 4 + i * 11, 0xFFECEBFF, cfg);
                }
            }
            case COORDS -> {
                BlockPos pos = client.player.getBlockPos();
                String facing = client.player.getHorizontalFacing().asString().toUpperCase(Locale.ROOT);
                String dimKey = client.world.getRegistryKey().getValue().getPath();
                String line1 = String.format(Locale.ROOT, "X:%d Y:%d Z:%d [%s]", pos.getX(), pos.getY(), pos.getZ(), facing);
                String line2 = dimKey.equals("the_nether")
                        ? String.format(Locale.ROOT, "OW: %d, %d", pos.getX() * 8, pos.getZ() * 8)
                        : String.format(Locale.ROOT, "Nether: %d, %d", pos.getX() / 8, pos.getZ() / 8);
                w = Math.max(tr.getWidth(line1), tr.getWidth(line2)) + 10;
                h = 26;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, line1, x + 5, y + 4, 0xFFECEBFF, cfg);
                drawText(ctx, tr, line2, x + 5, y + 14, 0xFFB8B4CC, cfg);
            }
            case BIOME_CLOCK -> {
                RegistryEntry<Biome> biome = client.world.getBiome(client.player.getBlockPos());
                String biomeName = biome.getKey().map(k -> k.getValue().getPath().replace('_', ' ')).orElse("unknown");
                String clock = LocalTime.now().format(CLOCK_FMT) + "  " + stats.getSessionDuration();
                String text = biomeName + "  |  " + clock;
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case PVP_COUNTERS -> {
                int totems = countItem(client, Items.TOTEM_OF_UNDYING);
                int pearls = countItem(client, Items.ENDER_PEARL);
                int gapples = countItem(client, Items.GOLDEN_APPLE);
                int egaps = countItem(client, Items.ENCHANTED_GOLDEN_APPLE);
                stats.updateTotemCount(totems);
                String line = String.format(Locale.ROOT, "T:%d  P:%d  G:%d  E:%d", totems, pearls, gapples, egaps);
                w = tr.getWidth(line) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, line, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case TARGET_INFO -> {
                if (!stats.hasActiveTarget() && !editorPreview) {
                    return new int[]{126, 30};
                }
                String name = editorPreview && !stats.hasActiveTarget() ? "Target Dummy" : stats.getTargetName();
                float hp = editorPreview && !stats.hasActiveTarget() ? 14.0f : stats.getTargetHealth();
                float maxHp = editorPreview && !stats.hasActiveTarget() ? 20.0f : stats.getTargetMaxHealth();
                double dist = editorPreview && !stats.hasActiveTarget() ? 2.8 : stats.getTargetDistance();
                String line = String.format(Locale.ROOT, "%s  %.1f HP  %.1fm", name, hp, dist);
                w = Math.max(118, tr.getWidth(line) + 12);
                h = 26;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, line, x + 5, y + 4, 0xFFECEBFF, cfg);
                float ratio = Math.max(0.0f, Math.min(1.0f, hp / Math.max(1.0f, maxHp)));
                int barW = w - 10;
                ctx.fill(x + 5, y + 17, x + 5 + barW, y + 21, 0x66000000);
                ctx.fill(x + 5, y + 17, x + 5 + Math.round(barW * ratio), y + 21, accent);
            }
            case SPEED -> {
                double bps = client.player.getVelocity().horizontalLength() * 20.0;
                String text = String.format(Locale.ROOT, "%.1f b/s", bps);
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
            case MEMORY -> {
                Runtime rt = Runtime.getRuntime();
                long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
                long maxMb = rt.maxMemory() / (1024L * 1024L);
                int pct = maxMb > 0 ? Math.round((usedMb * 100.0f) / maxMb) : 0;
                String text = String.format(Locale.ROOT, "RAM %d/%d MB (%d%%)", usedMb, maxMb, pct);
                w = tr.getWidth(text) + 10;
                h = 15;
                drawGlassPanel(ctx, x, y, w, h, cfg, accent);
                drawText(ctx, tr, text, x + 5, y + 4, 0xFFECEBFF, cfg);
            }
        }
        return new int[]{w, h};
    }

    private static void renderWaypoints(DrawContext ctx, MinecraftClient client, int sw, VoidConfig cfg, int accent) {
        String dim = client.world.getRegistryKey().getValue().toString();
        BlockPos p = client.player.getBlockPos();
        int shown = 0;
        int y = 6;
        for (VoidConfig.Waypoint wp : cfg.waypoints) {
            if (!wp.enabled || !dim.equals(wp.dimension)) continue;
            double dx = wp.x - p.getX();
            double dy = wp.y - p.getY();
            double dz = wp.z - p.getZ();
            int dist = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
            String text = wp.name + "  " + dist + "m";
            int tw = client.textRenderer.getWidth(text) + 12;
            int tx = (sw - tw) / 2;
            drawGlassPanel(ctx, tx, y, tw, 14, cfg, wp.color != 0 ? wp.color : accent);
            drawText(ctx, client.textRenderer, text, tx + 6, y + 3, 0xFFECEBFF, cfg);
            y += 16;
            if (++shown >= 3) break;
        }
    }

    private static void drawCustomCrosshair(DrawContext ctx, int cx, int cy, VoidConfig cfg, int color, double horizSpeed) {
        int dyn = cfg.crosshairDynamicGap ? Math.min(4, (int) Math.round(horizSpeed * 12.0)) : 0;
        int gap = cfg.crosshairGap + dyn;
        int len = cfg.crosshairLength;
        int t = cfg.crosshairThickness;
        int half = t / 2;
        switch (cfg.crosshairStyle) {
            case DOT -> ctx.fill(cx - half, cy - half, cx - half + t, cy - half + t, color);
            case CROSS -> {
                ctx.fill(cx - gap - len, cy - half, cx - gap, cy - half + t, color);
                ctx.fill(cx + gap + 1, cy - half, cx + gap + 1 + len, cy - half + t, color);
                ctx.fill(cx - half, cy - gap - len, cx - half + t, cy - gap, color);
                ctx.fill(cx - half, cy + gap + 1, cx - half + t, cy + gap + 1 + len, color);
            }
            case T_SHAPE -> {
                ctx.fill(cx - gap - len, cy - half, cx - gap, cy - half + t, color);
                ctx.fill(cx + gap + 1, cy - half, cx + gap + 1 + len, cy - half + t, color);
                ctx.fill(cx - half, cy + gap + 1, cx - half + t, cy + gap + 1 + len, color);
            }
            case CIRCLE -> {
                int r = gap + len;
                ctx.drawStrokedRectangle(cx - r, cy - r, r * 2, r * 2, color);
                ctx.fill(cx, cy, cx + 1, cy + 1, color);
            }
        }
    }

    private static void drawHitMarker(DrawContext ctx, int cx, int cy, int color) {
        for (int i = 3; i <= 6; i++) {
            ctx.fill(cx - i, cy - i, cx - i + 1, cy - i + 1, color);
            ctx.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, color);
            ctx.fill(cx - i, cy + i, cx - i + 1, cy + i + 1, color);
            ctx.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, color);
        }
    }

    private static void drawKeyBox(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label, boolean pressed, VoidConfig cfg, int accent) {
        int bgAlpha = pressed ? 0xD0 : Math.round(cfg.panelOpacity * 255.0f);
        int bgColor = pressed ? ((bgAlpha << 24) | (accent & 0xFFFFFF)) : ((bgAlpha << 24) | 0x0A0A12);
        ctx.fill(x, y, x + w, y + h, bgColor);
        ctx.drawStrokedRectangle(x, y, w, h, pressed ? 0xFFFFFFFF : 0x33FFFFFF);
        int tw = tr.getWidth(label);
        drawText(ctx, tr, label, x + (w - tw) / 2, y + (h - 8) / 2, pressed ? 0xFFFFFFFF : 0xFFECEBFF, cfg);
    }

    public static void drawGlassPanel(DrawContext ctx, int x, int y, int w, int h, VoidConfig cfg, int accent) {
        int alpha = Math.round(cfg.panelOpacity * 255.0f);
        if (alpha > 0) {
            ctx.fill(x, y, x + w, y + h, (alpha << 24) | 0x0A0A12);
        }
        if (cfg.showTopGlowLine) {
            ctx.fill(x, y, x + w, y + 1, accent);
        }
        ctx.drawStrokedRectangle(x, y, w, h, 0x28FFFFFF);
    }

    private static void drawText(DrawContext ctx, TextRenderer tr, String text, int x, int y, int color, VoidConfig cfg) {
        if (cfg.textShadow) {
            ctx.drawTextWithShadow(tr, text, x, y, color);
        } else {
            ctx.drawText(tr, text, x, y, color, false);
        }
    }

    private static int getPing(MinecraftClient client) {
        if (client.getNetworkHandler() == null || client.player == null) return 0;
        PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
        return entry != null ? Math.max(0, entry.getLatency()) : 0;
    }

    private static int countItem(MinecraftClient client, net.minecraft.item.Item item) {
        int total = 0;
        var inv = client.player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack st = inv.getStack(i);
            if (st.isOf(item)) total += st.getCount();
        }
        return total;
    }
}
