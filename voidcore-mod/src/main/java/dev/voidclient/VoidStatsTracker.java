package dev.voidclient;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/**
 * High-precision runtime telemetry for VoidCore:
 * - 240-frame nanosecond ring buffer (FPS, avg ms, 1% low, 0.1% low, 60-sample sparkline)
 * - Exact 1-second rolling LMB/RMB CPS
 * - 3D eye-to-AABB reach distance, combo counter, hit-marker timer, target entity tracker
 * - Polydium Vulkan/OpenGL backend detector
 */
public final class VoidStatsTracker {
    private static final int RING_SIZE = 240;
    private static final int GRAPH_SAMPLES = 60;

    private final long[] frameDeltasNs = new long[RING_SIZE];
    private int frameIndex = 0;
    private int frameCount = 0;
    private long lastFrameNs = 0L;

    private final float[] sortScratchMs = new float[RING_SIZE];
    private int cachedFps = 0;
    private float cachedAvgMs = 4.16f;
    private int cachedLow1 = 0;
    private int cachedLow01 = 0;
    private long lastStatsComputeMs = 0L;

    private final Deque<Long> leftClicksMs = new ArrayDeque<>();
    private final Deque<Long> rightClicksMs = new ArrayDeque<>();

    private int comboCount = 0;
    private long lastComboHitMs = 0L;
    private double lastReachBlocks = 0.0;
    private long lastReachMs = 0L;

    private long hitMarkerUntilMs = 0L;
    private boolean hitMarkerCrit = false;

    private String targetName = "";
    private float targetHealth = 0.0f;
    private float targetMaxHealth = 20.0f;
    private double targetDistance = 0.0;
    private long targetSeenMs = 0L;

    private long lastAutoGgMs = 0L;
    private long totemAlertUntilMs = 0L;
    private int lastTotemCount = -1;
    private final long sessionStartMs = System.currentTimeMillis();

    private boolean backendChecked = false;
    private String rendererTag = "GL";

    public void recordFrameNow() {
        long now = System.nanoTime();
        if (lastFrameNs != 0L) {
            long dt = now - lastFrameNs;
            if (dt > 100_000L && dt < 2_000_000_000L) {
                frameDeltasNs[frameIndex] = dt;
                frameIndex = (frameIndex + 1) % RING_SIZE;
                if (frameCount < RING_SIZE) {
                    frameCount++;
                }
            }
        }
        lastFrameNs = now;
    }

    public void recomputeIfNeeded() {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastStatsComputeMs < 150L || frameCount == 0) {
            return;
        }
        lastStatsComputeMs = nowMs;

        float sumMs = 0.0f;
        for (int i = 0; i < frameCount; i++) {
            float ms = frameDeltasNs[i] / 1_000_000.0f;
            sortScratchMs[i] = ms;
            sumMs += ms;
        }
        cachedAvgMs = sumMs / frameCount;
        cachedFps = cachedAvgMs > 0.001f ? Math.round(1000.0f / cachedAvgMs) : 0;

        Arrays.sort(sortScratchMs, 0, frameCount);
        int idx1 = Math.min(frameCount - 1, Math.max(0, (int) Math.floor(frameCount * 0.99)));
        int idx01 = Math.min(frameCount - 1, Math.max(0, frameCount - 1));
        float p99Ms = sortScratchMs[idx1];
        float p999Ms = sortScratchMs[idx01];
        cachedLow1 = p99Ms > 0.001f ? Math.round(1000.0f / p99Ms) : 0;
        cachedLow01 = p999Ms > 0.001f ? Math.round(1000.0f / p999Ms) : 0;
    }

    public void copyRecentFrameTimesMs(float[] out) {
        int count = Math.min(out.length, Math.min(GRAPH_SAMPLES, frameCount));
        for (int i = 0; i < out.length; i++) {
            out[i] = 0.0f;
        }
        for (int i = 0; i < count; i++) {
            int idx = (frameIndex - count + i + RING_SIZE) % RING_SIZE;
            out[out.length - count + i] = frameDeltasNs[idx] / 1_000_000.0f;
        }
    }

    public int getFps() {
        recomputeIfNeeded();
        return cachedFps;
    }

    public float getAvgMs() {
        recomputeIfNeeded();
        return cachedAvgMs;
    }

    public int getLow1Fps() {
        recomputeIfNeeded();
        return cachedLow1;
    }

    public int getLow01Fps() {
        recomputeIfNeeded();
        return cachedLow01;
    }

    public void recordClick(boolean left) {
        long now = System.currentTimeMillis();
        Deque<Long> q = left ? leftClicksMs : rightClicksMs;
        q.addLast(now);
        pruneClicks(q, now);
    }

    public int getLeftCps() {
        long now = System.currentTimeMillis();
        pruneClicks(leftClicksMs, now);
        return leftClicksMs.size();
    }

    public int getRightCps() {
        long now = System.currentTimeMillis();
        pruneClicks(rightClicksMs, now);
        return rightClicksMs.size();
    }

    private static void pruneClicks(Deque<Long> q, long now) {
        while (!q.isEmpty() && now - q.peekFirst() > 1000L) {
            q.removeFirst();
        }
    }

    public void recordAttack(Vec3d eyePos, Entity target, boolean isCrit) {
        long now = System.currentTimeMillis();
        if (now - lastComboHitMs > 3000L) {
            comboCount = 1;
        } else {
            comboCount++;
        }
        lastComboHitMs = now;

        Box box = target.getBoundingBox();
        double dist = distancePointToBox(eyePos, box);
        lastReachBlocks = dist;
        lastReachMs = now;

        hitMarkerUntilMs = now + 145L;
        hitMarkerCrit = isCrit;

        if (target instanceof LivingEntity living) {
            recordTarget(living, dist);
        }
    }

    public void recordTarget(LivingEntity living, double distance) {
        targetName = living.getName().getString();
        targetHealth = Math.max(0.0f, living.getHealth());
        targetMaxHealth = Math.max(1.0f, living.getMaxHealth());
        targetDistance = distance;
        targetSeenMs = System.currentTimeMillis();
    }

    public void resetCombo() {
        comboCount = 0;
    }

    public int getCombo() {
        if (System.currentTimeMillis() - lastComboHitMs > 3500L) {
            return 0;
        }
        return comboCount;
    }

    public double getLastReach() {
        if (System.currentTimeMillis() - lastReachMs > 4000L) {
            return 0.0;
        }
        return lastReachBlocks;
    }

    public boolean isHitMarkerActive() {
        return System.currentTimeMillis() <= hitMarkerUntilMs;
    }

    public boolean isHitMarkerCrit() {
        return hitMarkerCrit;
    }

    public boolean hasActiveTarget() {
        return !targetName.isEmpty() && (System.currentTimeMillis() - targetSeenMs) <= 3500L;
    }

    public String getTargetName() { return targetName; }
    public float getTargetHealth() { return targetHealth; }
    public float getTargetMaxHealth() { return targetMaxHealth; }
    public double getTargetDistance() { return targetDistance; }

    public boolean tryClaimAutoGg() {
        long now = System.currentTimeMillis();
        if (now - lastAutoGgMs < 10_000L) {
            return false;
        }
        lastAutoGgMs = now;
        return true;
    }

    public void updateTotemCount(int count) {
        if (lastTotemCount > 0 && count < lastTotemCount) {
            totemAlertUntilMs = System.currentTimeMillis() + 2400L;
        }
        lastTotemCount = count;
    }

    public boolean isTotemAlertActive() {
        return System.currentTimeMillis() <= totemAlertUntilMs;
    }

    public String getSessionDuration() {
        long sec = Math.max(0L, (System.currentTimeMillis() - sessionStartMs) / 1000L);
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) {
            return String.format("%dh %02dm", h, m);
        }
        return String.format("%dm %02ds", m, s);
    }

    public String getRendererTag() {
        if (!backendChecked) {
            backendChecked = true;
            try {
                Path p = FabricLoader.getInstance().getGameDir().resolve("polydium").resolve("graphics-api");
                if (Files.isRegularFile(p)) {
                    String raw = Files.readString(p, StandardCharsets.UTF_8).trim().toLowerCase();
                    rendererTag = raw.contains("vulkan") ? "VK" : "GL";
                } else {
                    rendererTag = "GL";
                }
            } catch (Exception ignored) {
                rendererTag = "GL";
            }
        }
        return rendererTag;
    }

    public static double distancePointToBox(Vec3d p, Box box) {
        double cx = Math.max(box.minX, Math.min(p.x, box.maxX));
        double cy = Math.max(box.minY, Math.min(p.y, box.maxY));
        double cz = Math.max(box.minZ, Math.min(p.z, box.maxZ));
        double dx = p.x - cx;
        double dy = p.y - cy;
        double dz = p.z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
