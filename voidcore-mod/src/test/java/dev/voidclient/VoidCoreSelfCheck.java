package dev.voidclient;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class VoidCoreSelfCheck {
    public static void main(String[] args) {
        VoidConfig cfg = new VoidConfig();
        assert cfg.configVersion == VoidConfig.CURRENT_CONFIG_VERSION : "config version must be 2";
        assert cfg.activeProfile == VoidConfig.HudProfile.CLEAN : "default profile must be CLEAN";
        assert !cfg.hudMasterEnabled : "HUD master must be OFF by default for zero clutter";
        assert !cfg.isWidgetEnabled(VoidConfig.HudWidgetId.FPS) : "FPS widget OFF by default";
        assert !cfg.voidTitleScreenPolish : "duplicate title button OFF by default";
        assert cfg.voidWindowTitle : "VoidClient window title ON by default";
        assert cfg.profiles.size() == 4 : "must have 4 HUD profiles";

        cfg.applyMinimalPreset();
        assert cfg.activeProfile == VoidConfig.HudProfile.MINIMAL : "minimal preset switches profile";
        assert cfg.hudMasterEnabled && cfg.hudFps && cfg.hudFrametimeGraph : "minimal enables FPS + Graph";
        assert !cfg.hudKeystrokes : "minimal disables keystrokes";

        cfg.applyPvpTournamentPreset();
        assert cfg.activeProfile == VoidConfig.HudProfile.PVP : "pvp preset switches profile";
        assert cfg.hudMasterEnabled && cfg.hudCombo && cfg.hudReach && cfg.hudPvpCounters : "pvp enables combat widgets";

        cfg.applyCleanPreset();
        assert cfg.activeProfile == VoidConfig.HudProfile.CLEAN : "clean preset switches profile";
        assert !cfg.hudMasterEnabled && !cfg.hudFps : "clean preset disables all clutter";

        Box box = new Box(2.0, 0.0, -0.3, 2.6, 1.8, 0.3);
        double dist = VoidStatsTracker.distancePointToBox(new Vec3d(0.0, 1.6, 0.0), box);
        assert Math.abs(dist - 2.0) < 0.001 : "expected distance 2.0, got " + dist;

        VoidStatsTracker stats = new VoidStatsTracker();
        for (int i = 0; i < 10; i++) {
            stats.recordFrameNow();
        }
        stats.recordClick(true);
        stats.recordClick(false);
        assert stats.getLeftCps() == 1 && stats.getRightCps() == 1 : "CPS must track LMB & RMB";

        System.out.println("VoidCoreSelfCheck v2.0 PASSED");
    }
}
