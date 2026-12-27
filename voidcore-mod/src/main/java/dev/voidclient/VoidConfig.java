package dev.voidclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class VoidConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("voidcore.json");
    }

    public enum HudProfile {
        PVP("PvP"),
        SMP("SMP"),
        MINIMAL("Minimal");

        public final String displayName;

        HudProfile(String displayName) {
            this.displayName = displayName;
        }

        public HudProfile next() {
            HudProfile[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum CrosshairStyle {
        CROSS("Cross"),
        DOT("Dot"),
        T_SHAPE("T-Shape"),
        CIRCLE("Circle");

        public final String displayName;

        CrosshairStyle(String displayName) {
            this.displayName = displayName;
        }

        public CrosshairStyle next() {
            CrosshairStyle[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum HudWidgetId {
        WATERMARK("Watermark"),
        FPS("FPS / Lows"),
        FRAMETIME("240Hz Graph"),
        PING("Ping"),
        CPS("CPS"),
        KEYSTROKES("Keystrokes"),
        COMBO("Combo"),
        REACH("Reach"),
        ARMOR("Armor"),
        POTIONS("Potions"),
        COORDS("Coords"),
        BIOME_CLOCK("Biome/Clock"),
        PVP_COUNTERS("PvP Items"),
        TARGET_INFO("Target Info"),
        SPEED("Speed"),
        MEMORY("Memory");

        public final String label;

        HudWidgetId(String label) {
            this.label = label;
        }
    }

    public static final class WidgetLayout {
        public int x;
        public int y;
        public float scale = 1.0f;
        public boolean enabled = true;

        public WidgetLayout() {}

        public WidgetLayout(int x, int y, float scale, boolean enabled) {
            this.x = x;
            this.y = y;
            this.scale = scale;
            this.enabled = enabled;
        }

        public WidgetLayout copy() {
            return new WidgetLayout(x, y, scale, enabled);
        }
    }

    public static final class Waypoint {
        public String name;
        public int x;
        public int y;
        public int z;
        public String dimension;
        public int color;
        public boolean enabled = true;

        public Waypoint() {}

        public Waypoint(String name, int x, int y, int z, String dimension, int color) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimension = dimension;
            this.color = color;
            this.enabled = true;
        }
    }

    // Active HUD Profile & styling
    public HudProfile activeProfile = HudProfile.PVP;
    public int accentColor = 0xFF8B5CF6; // Void Violet
    public boolean chromaAccent = false;
    public float panelOpacity = 0.72f;
    public boolean showTopGlowLine = true;
    public boolean textShadow = true;
    public float globalHudScale = 1.0f;

    // 16 HUD module master flags
    public boolean hudWatermark = true;
    public boolean hudFps = true;
    public boolean hudFrametimeGraph = true;
    public boolean hudPing = true;
    public boolean hudCps = true;
    public boolean hudKeystrokes = true;
    public boolean hudCombo = true;
    public boolean hudReach = true;
    public boolean hudArmor = true;
    public boolean hudPotions = true;
    public boolean hudCoords = true;
    public boolean hudBiomeClock = true;
    public boolean hudPvpCounters = true;
    public boolean hudTargetInfo = true;
    public boolean hudSpeed = false;
    public boolean hudMemory = false;

    // Per-profile layouts (keyed by profile name -> widget id name)
    public Map<String, Map<String, WidgetLayout>> profiles = new LinkedHashMap<>();

    // Movement & Zoom
    public boolean toggleSprint = true;
    public boolean toggleSneak = false;
    public boolean showMovementStatePill = true;
    public boolean smoothZoom = true;
    public float zoomFovFactor = 0.22f;
    public boolean zoomSensitivityScale = true;

    // Visuals & Combat
    public boolean fullbright = false;
    public boolean lowFire = true;
    public float lowFireOffset = 0.42f;
    public boolean noPumpkinOverlay = true;
    public boolean noVignette = true;
    public float hurtCamScale = 0.35f;

    // Crosshair & Hit Marker
    public boolean customCrosshair = false;
    public CrosshairStyle crosshairStyle = CrosshairStyle.CROSS;
    public int crosshairGap = 3;
    public int crosshairLength = 5;
    public int crosshairThickness = 1;
    public boolean crosshairDynamicGap = true;
    public boolean hitMarker = true;
    public boolean hitMarkerCritAccent = true;

    // World & Alerts
    public boolean customTimeEnabled = false;
    public int customTimeTicks = 6000;
    public boolean clearWeather = false;
    public boolean lowHealthPulse = true;
    public boolean totemPopAlert = true;

    // Chat & Utility
    public boolean autoGg = false;
    public String autoGgMessage = "gg";
    public boolean chatTimestamps = false;
    public boolean chatAntiSpam = true;
    public boolean unfocusedFpsCap = true;
    public boolean mouseSpikeClamp = true;
    public boolean voidTitleScreenPolish = true;

    // Waypoints
    public boolean showWaypoints = true;
    public List<Waypoint> waypoints = new ArrayList<>();

    public VoidConfig() {
        ensureDefaults();
    }

    public void ensureDefaults() {
        if (activeProfile == null) activeProfile = HudProfile.PVP;
        if (crosshairStyle == null) crosshairStyle = CrosshairStyle.CROSS;
        if (autoGgMessage == null || autoGgMessage.isBlank()) autoGgMessage = "gg";
        if (waypoints == null) waypoints = new ArrayList<>();
        if (profiles == null) profiles = new LinkedHashMap<>();

        for (HudProfile profile : HudProfile.values()) {
            Map<String, WidgetLayout> map = profiles.computeIfAbsent(profile.name(), k -> new LinkedHashMap<>());
            Map<HudWidgetId, WidgetLayout> defaults = defaultLayouts(profile);
            for (Map.Entry<HudWidgetId, WidgetLayout> entry : defaults.entrySet()) {
                map.putIfAbsent(entry.getKey().name(), entry.getValue());
            }
        }
        clamp();
    }

    public WidgetLayout layoutOf(HudWidgetId id) {
        ensureDefaults();
        Map<String, WidgetLayout> map = profiles.get(activeProfile.name());
        return map.computeIfAbsent(id.name(), k -> new WidgetLayout(8, 8, 1.0f, true));
    }

    public boolean isWidgetEnabled(HudWidgetId id) {
        boolean master = switch (id) {
            case WATERMARK -> hudWatermark;
            case FPS -> hudFps;
            case FRAMETIME -> hudFrametimeGraph;
            case PING -> hudPing;
            case CPS -> hudCps;
            case KEYSTROKES -> hudKeystrokes;
            case COMBO -> hudCombo;
            case REACH -> hudReach;
            case ARMOR -> hudArmor;
            case POTIONS -> hudPotions;
            case COORDS -> hudCoords;
            case BIOME_CLOCK -> hudBiomeClock;
            case PVP_COUNTERS -> hudPvpCounters;
            case TARGET_INFO -> hudTargetInfo;
            case SPEED -> hudSpeed;
            case MEMORY -> hudMemory;
        };
        return master && layoutOf(id).enabled;
    }

    public void setWidgetEnabled(HudWidgetId id, boolean on) {
        switch (id) {
            case WATERMARK -> hudWatermark = on;
            case FPS -> hudFps = on;
            case FRAMETIME -> hudFrametimeGraph = on;
            case PING -> hudPing = on;
            case CPS -> hudCps = on;
            case KEYSTROKES -> hudKeystrokes = on;
            case COMBO -> hudCombo = on;
            case REACH -> hudReach = on;
            case ARMOR -> hudArmor = on;
            case POTIONS -> hudPotions = on;
            case COORDS -> hudCoords = on;
            case BIOME_CLOCK -> hudBiomeClock = on;
            case PVP_COUNTERS -> hudPvpCounters = on;
            case TARGET_INFO -> hudTargetInfo = on;
            case SPEED -> hudSpeed = on;
            case MEMORY -> hudMemory = on;
        }
        layoutOf(id).enabled = on;
    }

    public int resolvedAccent(long timeMs) {
        if (!chromaAccent) {
            return accentColor;
        }
        float hue = ((timeMs % 4000L) / 4000.0f);
        int rgb = java.awt.Color.HSBtoRGB(hue, 0.70f, 1.0f);
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    public void cycleAccentColor() {
        int[] palette = {
                0xFF8B5CF6, // Void Violet
                0xFF22D3EE, // Frost Cyan
                0xFFF43F5E, // Crimson
                0xFF34D399, // Emerald
                0xFFFFFFFF  // Pure White
        };
        if (chromaAccent) {
            chromaAccent = false;
            accentColor = palette[0];
            return;
        }
        for (int i = 0; i < palette.length; i++) {
            if (accentColor == palette[i]) {
                if (i == palette.length - 1) {
                    chromaAccent = true;
                } else {
                    accentColor = palette[i + 1];
                }
                return;
            }
        }
        accentColor = palette[0];
    }

    public String accentName() {
        if (chromaAccent) return "Chroma";
        return switch (accentColor) {
            case 0xFF8B5CF6 -> "Violet";
            case 0xFF22D3EE -> "Cyan";
            case 0xFFF43F5E -> "Crimson";
            case 0xFF34D399 -> "Emerald";
            case 0xFFFFFFFF -> "White";
            default -> "Custom";
        };
    }

    public void applyPvpTournamentPreset() {
        activeProfile = HudProfile.PVP;
        hudWatermark = true;
        hudFps = true;
        hudFrametimeGraph = true;
        hudPing = true;
        hudCps = true;
        hudKeystrokes = true;
        hudCombo = true;
        hudReach = true;
        hudArmor = true;
        hudPotions = true;
        hudCoords = false;
        hudBiomeClock = false;
        hudPvpCounters = true;
        hudTargetInfo = true;
        hudSpeed = false;
        hudMemory = false;
        lowFire = true;
        lowFireOffset = 0.45f;
        noPumpkinOverlay = true;
        noVignette = true;
        hurtCamScale = 0.25f;
        toggleSprint = true;
        hitMarker = true;
        lowHealthPulse = true;
        totemPopAlert = true;
        resetProfileLayout(HudProfile.PVP);
        save();
    }

    public void applySmpFullPreset() {
        activeProfile = HudProfile.SMP;
        hudWatermark = true;
        hudFps = true;
        hudFrametimeGraph = true;
        hudPing = true;
        hudCps = false;
        hudKeystrokes = false;
        hudCombo = false;
        hudReach = false;
        hudArmor = true;
        hudPotions = true;
        hudCoords = true;
        hudBiomeClock = true;
        hudPvpCounters = false;
        hudTargetInfo = true;
        hudSpeed = true;
        hudMemory = true;
        lowFire = true;
        noPumpkinOverlay = true;
        hurtCamScale = 0.50f;
        showWaypoints = true;
        resetProfileLayout(HudProfile.SMP);
        save();
    }

    public void applyMinimalPreset() {
        activeProfile = HudProfile.MINIMAL;
        hudWatermark = true;
        hudFps = true;
        hudFrametimeGraph = true;
        hudPing = true;
        hudCps = false;
        hudKeystrokes = false;
        hudCombo = false;
        hudReach = false;
        hudArmor = false;
        hudPotions = false;
        hudCoords = false;
        hudBiomeClock = false;
        hudPvpCounters = false;
        hudTargetInfo = false;
        hudSpeed = false;
        hudMemory = false;
        resetProfileLayout(HudProfile.MINIMAL);
        save();
    }

    public void resetProfileLayout(HudProfile profile) {
        Map<String, WidgetLayout> target = new LinkedHashMap<>();
        for (Map.Entry<HudWidgetId, WidgetLayout> e : defaultLayouts(profile).entrySet()) {
            target.put(e.getKey().name(), e.getValue().copy());
        }
        profiles.put(profile.name(), target);
    }

    public void reset() {
        VoidConfig fresh = new VoidConfig();
        this.activeProfile = fresh.activeProfile;
        this.accentColor = fresh.accentColor;
        this.chromaAccent = fresh.chromaAccent;
        this.panelOpacity = fresh.panelOpacity;
        this.showTopGlowLine = fresh.showTopGlowLine;
        this.textShadow = fresh.textShadow;
        this.globalHudScale = fresh.globalHudScale;
        this.profiles = fresh.profiles;
        this.hudWatermark = fresh.hudWatermark;
        this.hudFps = fresh.hudFps;
        this.hudFrametimeGraph = fresh.hudFrametimeGraph;
        this.hudPing = fresh.hudPing;
        this.hudCps = fresh.hudCps;
        this.hudKeystrokes = fresh.hudKeystrokes;
        this.hudCombo = fresh.hudCombo;
        this.hudReach = fresh.hudReach;
        this.hudArmor = fresh.hudArmor;
        this.hudPotions = fresh.hudPotions;
        this.hudCoords = fresh.hudCoords;
        this.hudBiomeClock = fresh.hudBiomeClock;
        this.hudPvpCounters = fresh.hudPvpCounters;
        this.hudTargetInfo = fresh.hudTargetInfo;
        this.hudSpeed = fresh.hudSpeed;
        this.hudMemory = fresh.hudMemory;
        this.toggleSprint = fresh.toggleSprint;
        this.toggleSneak = fresh.toggleSneak;
        this.showMovementStatePill = fresh.showMovementStatePill;
        this.smoothZoom = fresh.smoothZoom;
        this.zoomFovFactor = fresh.zoomFovFactor;
        this.zoomSensitivityScale = fresh.zoomSensitivityScale;
        this.fullbright = fresh.fullbright;
        this.lowFire = fresh.lowFire;
        this.lowFireOffset = fresh.lowFireOffset;
        this.noPumpkinOverlay = fresh.noPumpkinOverlay;
        this.noVignette = fresh.noVignette;
        this.hurtCamScale = fresh.hurtCamScale;
        this.customCrosshair = fresh.customCrosshair;
        this.crosshairStyle = fresh.crosshairStyle;
        this.crosshairGap = fresh.crosshairGap;
        this.crosshairLength = fresh.crosshairLength;
        this.crosshairThickness = fresh.crosshairThickness;
        this.crosshairDynamicGap = fresh.crosshairDynamicGap;
        this.hitMarker = fresh.hitMarker;
        this.hitMarkerCritAccent = fresh.hitMarkerCritAccent;
        this.customTimeEnabled = fresh.customTimeEnabled;
        this.customTimeTicks = fresh.customTimeTicks;
        this.clearWeather = fresh.clearWeather;
        this.lowHealthPulse = fresh.lowHealthPulse;
        this.totemPopAlert = fresh.totemPopAlert;
        this.autoGg = fresh.autoGg;
        this.autoGgMessage = fresh.autoGgMessage;
        this.chatTimestamps = fresh.chatTimestamps;
        this.chatAntiSpam = fresh.chatAntiSpam;
        this.unfocusedFpsCap = fresh.unfocusedFpsCap;
        this.mouseSpikeClamp = fresh.mouseSpikeClamp;
        this.voidTitleScreenPolish = fresh.voidTitleScreenPolish;
        this.showWaypoints = fresh.showWaypoints;
        save();
    }

    private static Map<HudWidgetId, WidgetLayout> defaultLayouts(HudProfile profile) {
        Map<HudWidgetId, WidgetLayout> m = new EnumMap<>(HudWidgetId.class);
        return switch (profile) {
            case PVP -> {
                m.put(HudWidgetId.WATERMARK, new WidgetLayout(6, 6, 1.0f, true));
                m.put(HudWidgetId.FPS, new WidgetLayout(6, 24, 1.0f, true));
                m.put(HudWidgetId.FRAMETIME, new WidgetLayout(6, 42, 1.0f, true));
                m.put(HudWidgetId.PING, new WidgetLayout(6, 80, 1.0f, true));
                m.put(HudWidgetId.CPS, new WidgetLayout(6, 98, 1.0f, true));
                m.put(HudWidgetId.COMBO, new WidgetLayout(6, 116, 1.0f, true));
                m.put(HudWidgetId.REACH, new WidgetLayout(6, 134, 1.0f, true));
                m.put(HudWidgetId.KEYSTROKES, new WidgetLayout(6, 158, 1.0f, true));
                m.put(HudWidgetId.TARGET_INFO, new WidgetLayout(180, 6, 1.0f, true));
                m.put(HudWidgetId.ARMOR, new WidgetLayout(6, 248, 1.0f, true));
                m.put(HudWidgetId.POTIONS, new WidgetLayout(360, 6, 1.0f, true));
                m.put(HudWidgetId.PVP_COUNTERS, new WidgetLayout(360, 100, 1.0f, true));
                m.put(HudWidgetId.COORDS, new WidgetLayout(6, 290, 1.0f, false));
                m.put(HudWidgetId.BIOME_CLOCK, new WidgetLayout(6, 318, 1.0f, false));
                m.put(HudWidgetId.SPEED, new WidgetLayout(6, 340, 1.0f, false));
                m.put(HudWidgetId.MEMORY, new WidgetLayout(360, 180, 1.0f, false));
                yield m;
            }
            case SMP -> {
                m.put(HudWidgetId.WATERMARK, new WidgetLayout(6, 6, 1.0f, true));
                m.put(HudWidgetId.FPS, new WidgetLayout(6, 24, 1.0f, true));
                m.put(HudWidgetId.FRAMETIME, new WidgetLayout(6, 42, 1.0f, true));
                m.put(HudWidgetId.PING, new WidgetLayout(6, 80, 1.0f, true));
                m.put(HudWidgetId.COORDS, new WidgetLayout(6, 98, 1.0f, true));
                m.put(HudWidgetId.BIOME_CLOCK, new WidgetLayout(6, 128, 1.0f, true));
                m.put(HudWidgetId.SPEED, new WidgetLayout(6, 148, 1.0f, true));
                m.put(HudWidgetId.ARMOR, new WidgetLayout(6, 170, 1.0f, true));
                m.put(HudWidgetId.POTIONS, new WidgetLayout(360, 6, 1.0f, true));
                m.put(HudWidgetId.MEMORY, new WidgetLayout(360, 100, 1.0f, true));
                m.put(HudWidgetId.TARGET_INFO, new WidgetLayout(180, 6, 1.0f, true));
                m.put(HudWidgetId.CPS, new WidgetLayout(6, 220, 1.0f, false));
                m.put(HudWidgetId.KEYSTROKES, new WidgetLayout(6, 240, 1.0f, false));
                m.put(HudWidgetId.COMBO, new WidgetLayout(6, 290, 1.0f, false));
                m.put(HudWidgetId.REACH, new WidgetLayout(6, 310, 1.0f, false));
                m.put(HudWidgetId.PVP_COUNTERS, new WidgetLayout(360, 130, 1.0f, false));
                yield m;
            }
            case MINIMAL -> {
                m.put(HudWidgetId.WATERMARK, new WidgetLayout(6, 6, 1.0f, true));
                m.put(HudWidgetId.FPS, new WidgetLayout(6, 24, 1.0f, true));
                m.put(HudWidgetId.FRAMETIME, new WidgetLayout(6, 42, 1.0f, true));
                m.put(HudWidgetId.PING, new WidgetLayout(6, 80, 1.0f, true));
                m.put(HudWidgetId.CPS, new WidgetLayout(6, 98, 1.0f, false));
                m.put(HudWidgetId.KEYSTROKES, new WidgetLayout(6, 120, 1.0f, false));
                m.put(HudWidgetId.COMBO, new WidgetLayout(6, 190, 1.0f, false));
                m.put(HudWidgetId.REACH, new WidgetLayout(6, 210, 1.0f, false));
                m.put(HudWidgetId.ARMOR, new WidgetLayout(6, 230, 1.0f, false));
                m.put(HudWidgetId.POTIONS, new WidgetLayout(360, 6, 1.0f, false));
                m.put(HudWidgetId.COORDS, new WidgetLayout(6, 270, 1.0f, false));
                m.put(HudWidgetId.BIOME_CLOCK, new WidgetLayout(6, 300, 1.0f, false));
                m.put(HudWidgetId.PVP_COUNTERS, new WidgetLayout(360, 100, 1.0f, false));
                m.put(HudWidgetId.TARGET_INFO, new WidgetLayout(180, 6, 1.0f, false));
                m.put(HudWidgetId.SPEED, new WidgetLayout(6, 320, 1.0f, false));
                m.put(HudWidgetId.MEMORY, new WidgetLayout(360, 140, 1.0f, false));
                yield m;
            }
        };
    }

    public void clamp() {
        panelOpacity = Math.max(0.0f, Math.min(0.95f, panelOpacity));
        globalHudScale = Math.max(0.6f, Math.min(1.6f, globalHudScale));
        zoomFovFactor = Math.max(0.08f, Math.min(0.6f, zoomFovFactor));
        lowFireOffset = Math.max(0.15f, Math.min(0.7f, lowFireOffset));
        hurtCamScale = Math.max(0.0f, Math.min(1.0f, hurtCamScale));
        crosshairGap = Math.max(0, Math.min(12, crosshairGap));
        crosshairLength = Math.max(2, Math.min(14, crosshairLength));
        crosshairThickness = Math.max(1, Math.min(3, crosshairThickness));
        customTimeTicks = Math.max(0, Math.min(24000, customTimeTicks));
    }

    public static VoidConfig load() {
        try {
            Path path = configPath();
            if (Files.isRegularFile(path)) {
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    VoidConfig loaded = GSON.fromJson(reader, VoidConfig.class);
                    if (loaded != null) {
                        loaded.ensureDefaults();
                        return loaded;
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        VoidConfig cfg = new VoidConfig();
        cfg.save();
        return cfg;
    }

    public void save() {
        clamp();
        try {
            Path path = configPath();
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
