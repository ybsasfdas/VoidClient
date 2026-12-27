package dev.voidclient;

import dev.voidclient.VoidConfig.HudWidgetId;
import dev.voidclient.VoidConfig.WidgetLayout;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.EnumMap;
import java.util.Map;

/**
 * Interactive drag-and-drop HUD layout editor (uses Fabric ScreenMouseEvents for MC 1.21.11 compatibility).
 */
public final class VoidHudEditorScreen extends Screen {
    private final Screen parent;
    private final Map<HudWidgetId, int[]> bounds = new EnumMap<>(HudWidgetId.class);
    private HudWidgetId dragging = null;
    private int dragOffX = 0;
    private int dragOffY = 0;

    public VoidHudEditorScreen(Screen parent) {
        super(Text.literal("Edit VoidClient HUD"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int btnW = 90;
        addDrawableChild(ButtonWidget.builder(Text.literal("Done & Save"), btn -> close())
                .dimensions((this.width - btnW) / 2, this.height - 28, btnW, 20).build());
    }

    public boolean onMouseClick(double mouseX, double mouseY, int button) {
        VoidConfig cfg = VoidCoreClient.CONFIG;
        for (Map.Entry<HudWidgetId, int[]> entry : bounds.entrySet()) {
            HudWidgetId id = entry.getKey();
            int[] b = entry.getValue();
            if (mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3]) {
                if (button == 1) { // right-click toggles widget off
                    cfg.setWidgetEnabled(id, false);
                    cfg.save();
                    return true;
                }
                if (button == 0) {
                    dragging = id;
                    dragOffX = (int) mouseX - b[0];
                    dragOffY = (int) mouseY - b[1];
                    return true;
                }
            }
        }
        return false;
    }

    public boolean onMouseDrag(double mouseX, double mouseY) {
        if (dragging == null) return false;
        WidgetLayout layout = VoidCoreClient.CONFIG.layoutOf(dragging);
        int nx = (int) mouseX - dragOffX;
        int ny = (int) mouseY - dragOffY;
        // Snap to 4px grid
        nx = Math.round(nx / 4.0f) * 4;
        ny = Math.round(ny / 4.0f) * 4;
        nx = Math.max(0, Math.min(this.width - 24, nx));
        ny = Math.max(0, Math.min(this.height - 14, ny));
        layout.x = nx;
        layout.y = ny;
        return true;
    }

    public boolean onMouseRelease() {
        if (dragging != null) {
            dragging = null;
            VoidCoreClient.CONFIG.save();
            return true;
        }
        return false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        context.fill(0, 0, this.width, this.height, 0x55000000);
        // Subtle center guide lines
        int cx = this.width / 2;
        int cy = this.height / 2;
        context.fill(cx, 0, cx + 1, this.height, 0x228B5CF6);
        context.fill(0, cy, this.width, cy + 1, 0x228B5CF6);

        context.drawCenteredTextWithShadow(
                this.textRenderer,
                "§dVoidClient HUD Editor §7— Drag to move (4px snap) | Right-click to hide | Profile: §f" + VoidCoreClient.CONFIG.activeProfile.displayName,
                cx,
                this.height - 44,
                0xFFECEBFF
        );

        bounds.clear();
        VoidConfig cfg = VoidCoreClient.CONFIG;
        VoidStatsTracker stats = VoidCoreClient.STATS;
        int accent = cfg.resolvedAccent(System.currentTimeMillis());

        if (this.client != null) {
            for (HudWidgetId id : HudWidgetId.values()) {
                if (!cfg.isWidgetEnabled(id)) continue;
                WidgetLayout layout = cfg.layoutOf(id);
                int[] size = VoidHudRenderer.renderWidget(context, this.client, id, layout, cfg, stats, accent, true);
                bounds.put(id, new int[]{layout.x, layout.y, size[0], size[1]});
                int outline = (id == dragging) ? 0xFFFFFFFF : 0xAA8B5CF6;
                context.drawStrokedRectangle(layout.x - 1, layout.y - 1, size[0] + 2, size[1] + 2, outline);
            }
        }
        super.render(context, mouseX, mouseY, deltaTicks);
    }

    @Override
    public void close() {
        VoidCoreClient.CONFIG.save();
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }
}
