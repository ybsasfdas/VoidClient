package dev.voidclient;

import dev.voidclient.VoidConfig.HudProfile;
import dev.voidclient.VoidConfig.Waypoint;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class VoidCoreClient implements ClientModInitializer {
    public static final String MOD_ID = "voidcore";
    public static VoidConfig CONFIG = new VoidConfig();
    public static final VoidStatsTracker STATS = new VoidStatsTracker();

    private static KeyBinding openMenuKey;
    private static KeyBinding zoomKey;
    private static KeyBinding addWaypointKey;
    private static KeyBinding cycleProfileKey;

    private static boolean sprintToggled = false;
    private static boolean sneakToggled = false;
    private static double zoomCurrentFactor = 1.0;
    private static double lastGammaSaved = -1.0;
    private static final DateTimeFormatter CHAT_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private static String lastChatMsg = "";
    private static int lastChatCount = 1;

    @Override
    public void onInitializeClient() {
        CONFIG = VoidConfig.load();

        // Always-enabled built-in resource pack that natively rebrands OneClient/OneConfig/PolyPlus menus to VoidClient
        FabricLoader.getInstance().getModContainer(MOD_ID).ifPresent(container ->
                ResourceLoader.registerBuiltinPack(
                        Identifier.of(MOD_ID, "void_branding"),
                        container,
                        Text.literal("VoidClient Branding"),
                        PackActivationType.ALWAYS_ENABLED
                )
        );

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
        // Right Ctrl avoids conflicting with OneConfig / VoidClient Menu (Right Shift)
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.voidcore.open_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_CONTROL, category));
        zoomKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.voidcore.zoom", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, category));
        addWaypointKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.voidcore.add_waypoint", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, category));
        cycleProfileKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.voidcore.cycle_profile", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, category));

        HudElementRegistry.addLast(
                Identifier.of(MOD_ID, "hud"),
                (drawContext, tickCounter) -> VoidHudRenderer.render(drawContext)
        );

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof VoidHudEditorScreen editor) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                        !editor.onMouseClick(click.x(), click.y(), click.button()));
                ScreenMouseEvents.allowMouseDrag(screen).register((s, click, dx, dy) ->
                        !editor.onMouseDrag(click.x(), click.y()));
                ScreenMouseEvents.allowMouseRelease(screen).register((s, click) ->
                        !editor.onMouseRelease());
                return;
            }

            // Off by default so the rebranded VoidClient main/pause menu stays completely uncluttered
            if (CONFIG.voidTitleScreenPolish && (screen instanceof TitleScreen || screen instanceof GameMenuScreen)) {
                int bx = screen.width - 96;
                int by = 8;
                Screens.getButtons(screen).add(ButtonWidget.builder(
                        Text.literal("§dVoidCore"),
                        btn -> client.setScreen(new VoidMenuScreen(screen))
                ).dimensions(bx, by, 88, 20).build());
            }
        });

        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) return true;
            MinecraftClient client = MinecraftClient.getInstance();
            String plain = message.getString();
            if (plain == null || plain.isEmpty()) return true;

            if (CONFIG.autoGg && client != null && client.getNetworkHandler() != null) {
                String lower = plain.toLowerCase(Locale.ROOT);
                if (isWinMessage(lower) && STATS.tryClaimAutoGg()) {
                    client.getNetworkHandler().sendChatMessage(CONFIG.autoGgMessage);
                }
            }

            if (CONFIG.chatAntiSpam && plain.equals(lastChatMsg)) {
                lastChatCount++;
                return true;
            } else {
                lastChatMsg = plain;
                lastChatCount = 1;
            }

            if (CONFIG.chatTimestamps && client != null && client.inGameHud != null) {
                String ts = "§8[" + LocalTime.now().format(CHAT_TIME_FMT) + "] §r";
                client.inGameHud.getChatHud().addMessage(Text.literal(ts).append(message));
                return false;
            }
            return true;
        });

        ClientTickEvents.END_CLIENT_TICK.register(VoidCoreClient::onTick);
    }

    private static void onTick(MinecraftClient client) {
        while (openMenuKey.wasPressed()) {
            if (client.currentScreen instanceof VoidMenuScreen) {
                client.setScreen(null);
            } else if (client.currentScreen == null || client.currentScreen instanceof TitleScreen || client.currentScreen instanceof GameMenuScreen) {
                client.setScreen(new VoidMenuScreen(client.currentScreen));
            }
        }

        while (addWaypointKey.wasPressed()) {
            addWaypointAtPlayer(client);
        }

        while (cycleProfileKey.wasPressed()) {
            HudProfile next = CONFIG.activeProfile.next();
            switch (next) {
                case CLEAN -> CONFIG.applyCleanPreset();
                case MINIMAL -> CONFIG.applyMinimalPreset();
                case PVP -> CONFIG.applyPvpTournamentPreset();
                case SMP -> CONFIG.applySmpFullPreset();
            }
            if (client.player != null) {
                client.player.sendMessage(Text.literal("§dVoidClient §7HUD: §f" + next.displayName), true);
            }
        }

        if (client.player == null) {
            return;
        }

        sprintToggled = CONFIG.toggleSprint;
        if (sprintToggled && client.options.forwardKey.isPressed() && !client.player.isSneaking() && !client.player.horizontalCollision) {
            client.player.setSprinting(true);
        }
        sneakToggled = CONFIG.toggleSneak;
        if (sneakToggled) {
            client.options.sneakKey.setPressed(true);
        }

        if (CONFIG.fullbright) {
            if (lastGammaSaved < 0.0) {
                lastGammaSaved = client.options.getGamma().getValue();
            }
            if (client.options.getGamma().getValue() < 15.0) {
                client.options.getGamma().setValue(16.0);
            }
        } else if (lastGammaSaved >= 0.0) {
            client.options.getGamma().setValue(Math.max(0.0, Math.min(1.0, lastGammaSaved)));
            lastGammaSaved = -1.0;
        }

        if (client.crosshairTarget instanceof EntityHitResult ehr) {
            Entity e = ehr.getEntity();
            if (e instanceof LivingEntity living) {
                double dist = VoidStatsTracker.distancePointToBox(client.player.getEyePos(), living.getBoundingBox());
                STATS.recordTarget(living, dist);
            }
        }

        if (client.player.hurtTime == 9) {
            STATS.resetCombo();
        }
    }

    public static void addWaypointAtPlayer(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) return;
        BlockPos pos = client.player.getBlockPos();
        String dim = client.world.getRegistryKey().getValue().toString();
        String name = "WP " + (CONFIG.waypoints.size() + 1);
        CONFIG.waypoints.add(new Waypoint(name, pos.getX(), pos.getY(), pos.getZ(), dim, CONFIG.accentColor));
        CONFIG.showWaypoints = true;
        CONFIG.save();
        client.player.sendMessage(Text.literal(String.format(Locale.ROOT,
                "§dVoidClient §7Added waypoint §f%s §7at %d, %d, %d", name, pos.getX(), pos.getY(), pos.getZ())), true);
    }

    public static boolean isZoomHeld() {
        return CONFIG.smoothZoom && zoomKey != null && zoomKey.isPressed();
    }

    public static float stepZoomFactor(float baseFov, float dtSeconds) {
        double target = isZoomHeld() ? CONFIG.zoomFovFactor : 1.0;
        double rate = 18.0;
        double alpha = 1.0 - Math.exp(-rate * Math.max(0.001, Math.min(0.05, dtSeconds)));
        zoomCurrentFactor += (target - zoomCurrentFactor) * alpha;
        if (Math.abs(target - zoomCurrentFactor) < 0.003) {
            zoomCurrentFactor = target;
        }
        return (float) (baseFov * zoomCurrentFactor);
    }

    public static void onZoomScroll(double vertical) {
        if (!isZoomHeld()) return;
        CONFIG.zoomFovFactor = (float) Math.max(0.08, Math.min(0.55, CONFIG.zoomFovFactor - vertical * 0.04));
        CONFIG.save();
    }

    public static boolean isSprintToggled() {
        return sprintToggled;
    }

    public static boolean isSneakToggled() {
        return sneakToggled;
    }

    private static boolean isWinMessage(String lower) {
        return lower.contains("1st killer")
                || lower.contains("victory!")
                || lower.contains("you won")
                || lower.contains("winner -")
                || lower.contains("game over!");
    }
}
