package dev.voidclient;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class VoidCoreSelfCheck {
    public static void main(String[] args) {
        VoidConfig cfg = new VoidConfig();
        assert cfg.activeProfile == VoidConfig.HudProfile.PVP : "default profile must be PVP";
        assert cfg.profiles.size() == 3 : "must have 3 HUD profiles";
        assert cfg.isWidgetEnabled(VoidConfig.HudWidgetId.FPS) : "FPS widget enabled by default";

        cfg.applyMinimalPreset();
        assert cfg.activeProfile == VoidConfig.HudProfile.MINIMAL : "minimal preset switches profile";
        assert !cfg.hudKeystrokes : "minimal disables keystrokes";

        cfg.applyPvpTournamentPreset();
        assert cfg.activeProfile == VoidConfig.HudProfile.PVP : "pvp preset switches profile";
        assert cfg.hudCombo && cfg.hudReach && cfg.hudPvpCounters : "pvp enables combat widgets";

        // 3D reach distance sanity check
        Box box = new Box(2.0, 0.0, -0.3, 2.6, 1.8, 0.3);
        double dist = VoidStatsTracker.distancePointToBox(new Vec3d(0.0, 1.6, 0.0), box);
        assert Math.abs(dist - 2.0) < 0.001 : "expected distance 2.0, got " + dist;

        // Stats tracker smoke check
        VoidStatsTracker stats = new VoidStatsTracker();
        for (int i = 0; i < 10; i++) {
            stats.recordFrameNow();
        }
        stats.recordClick(true);
        stats.recordClick(false);
        assert stats.getLeftCps() == 1 && stats.getRightCps() == 1 : "CPS must track LMB & RMB";

        System.out.println("VoidCoreSelfCheck PASSED");
    }
}
