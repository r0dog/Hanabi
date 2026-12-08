package cn.hanabi;

import cn.hanabi.config.ConfigManager;
import cn.hanabi.event.ClientEvents;
import cn.hanabi.event.EventChannel.Priority;
import cn.hanabi.event.InputEvents;
import cn.hanabi.event.RenderEvents;
import cn.hanabi.features.ActionRotation;
import cn.hanabi.knife.KnifeSkins;
import cn.hanabi.command.ClientCommands;
import cn.hanabi.module.ChatSettings;
import cn.hanabi.module.TextShadows;
import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ItemCounter;
import cn.hanabi.module.MenuAnimations;
import cn.hanabi.module.ModuleManager;
import cn.hanabi.module.WeaponSkinSettings;
import cn.hanabi.ui.ClickGui;
import cn.hanabi.ui.HudOverlay;
import cn.hanabi.ui.Notifications;
import java.nio.file.Path;
import net.minecraft.util.ChatComponentText;

public final class Hanabi {
    public static final String NAME = "Hanabi";
    public static final String VERSION = "6.0";
    public static final String TITLE = NAME + " " + VERSION;
    private final ClientEvents events = new ClientEvents();
    private final ConfigManager config;
    private final cn.hanabi.features.Features features;
    private final ModuleManager modules;
    private final ClientCommands commands;
    private final KnifeSkins knives;
    public KnifeSkins knives() { return knives; }

    private final MenuAnimations animations = new MenuAnimations();
    private final ClickGuiModule clickGui = new ClickGuiModule();
    public final HudOverlay hud = new HudOverlay();
    public final Notifications notifications = new Notifications();
    public final ChatSettings chat = new ChatSettings();
    public final TextShadows shadows = new TextShadows();

    public Hanabi(Path gameDir) {
        this(gameDir, java.util.Collections.emptyList());
    }

    public Hanabi(Path gameDir, java.util.List<String> externalKnives) {
        this(gameDir, externalKnives, new WeaponSkinSettings());
    }

    public Hanabi(Path gameDir, java.util.List<String> externalKnives, WeaponSkinSettings weaponSkinSettings) {
        config = new ConfigManager(gameDir.resolve(NAME).resolve("config.json"));
        knives = new KnifeSkins(config, externalKnives, weaponSkinSettings);
        modules = new ModuleManager(config, this::moduleChanged);
        commands = new ClientCommands(modules, config);
        modules.register(new ItemCounter());
        modules.register(animations);
        modules.register(clickGui);
        modules.register(hud);
        modules.register(notifications);
        modules.register(chat);
        modules.register(shadows);
        modules.register(weaponSkinSettings);
        features = new cn.hanabi.features.Features(modules, gameDir);
        events.afterInput.subscribe(notifications::tick);
        events.afterInput.subscribe(features::tick);
        events.afterInput.subscribe(knives::tick);
        events.beforeWalkingUpdate.subscribe(features.viewRotation::beforeWalkingUpdate);
        events.hudRender.subscribe(features.display::hud);
        events.hudRender.subscribe(features.overlays::hud);
        events.worldRender.subscribe(event -> features.overlays.draw(event.client, event.partialTicks));
        events.worldRender.subscribe(event -> features.effects.world(event.client, event.partialTicks));
        registerInputEvents();
        registerGameEvents();
        registerRenderEvents();
        config.save();
    }

    private void moduleChanged(ClientModule module) {
        if (module == features.rules.flight && !module.isEnabled()) features.flightDisabled();
        if (module == features.building.scaffold && !module.isEnabled()) features.building.disableBridge();
        notifications.moduleChanged(module);
    }

    private void registerInputEvents() {
        events.input.keyPress.subscribe(Priority.HIGH, false, event -> {
            modules.onKeyPress(event.key);
            if (event.client.currentScreen != null) event.cancel();
        });
        events.input.keyPress.subscribe(event -> {
            if (knives.onKeyPress(event.client, event.key)) event.cancel();
        });
        events.input.mainMenuKey.subscribe(event -> {
            if (clickGui.keybind.matches(event.key)) {
                if (event.initialPress) clickGui.open(event.client, event.screen);
                event.cancel();
            }
        });
        events.input.interaction.subscribe(this::onInteraction);
        events.input.swing.subscribe(event -> knives.swing(event.client, event.target));
        events.input.move.subscribe(event -> event.sprintForward = features.actions.move(event.client, event.input));
        events.input.movementCheck.subscribe(this::onMovementCheck);
        events.input.targeting.subscribe(event -> {
            if (event.camera == event.client.thePlayer && features.viewRotation.active())
                event.direction = ActionRotation.direction(features.display.yaw(event.camera.rotationYaw),
                    features.display.pitch(event.camera.rotationPitch));
        });
        events.input.turn.subscribe(event -> {
            features.display.turn(event.player, event.yawDelta, event.pitchDelta);
            event.cancel();
        });
    }

    private void onInteraction(InputEvents.Interaction event) {
        switch (event.action) {
            case ATTACK:
            case USE:
                features.viewRotation.release();
                // Fall through: free camera also blocks these interactions.
            case PICK:
            case CONTINUE_BREAKING:
                if (features.display.freecam.isEnabled()) event.cancel();
                break;
            case RESET_BREAKING:
                if (features.building.isMining()) event.cancel();
                break;
            case RELEASE_USE:
                if (features.inventory.holdingUse(event.client) || features.actions.holdingBlock(event.client))
                    event.cancel();
                break;
        }
    }

    private void onMovementCheck(InputEvents.MovementCheck event) {
        switch (event.kind) {
            case SPRINT:
                event.enabled |= features.actions.wantsSprint(event.client);
                break;
            case EDGE_GUARD:
                event.enabled |= features.actions.guardsEdge(event.player);
                break;
            case UPDATE_AS_VIEW_PLAYER:
                event.enabled |= features.display.freecam.isEnabled();
                break;
        }
    }

    private void registerGameEvents() {
        events.game.screenOpening.subscribe(client -> features.viewRotation.release());
        events.game.beforePositionCorrection.subscribe(client -> features.viewRotation.release());
        events.game.serverMessage.subscribe(event -> features.actions.serverMessage(event.client, event.component, event.type));
        events.game.serverMessage.subscribe(event -> features.effects.serverMessage(event.client, event.component, event.type));
        events.game.serverMessage.subscribe(event -> notifications.matchMessage(event.client, event.component, event.type));
        events.game.entityHurt.subscribe(knives::hurt);
        events.game.deathScreenTick.subscribe(event -> features.actions.deathScreen(event.client, event.elapsed));
        events.game.reconnectDelay.subscribe(event -> {
            if (features.actions.reconnect.isEnabled()) event.seconds = features.actions.reconnect.value();
        });
        events.game.chatSubmit.subscribe(event -> {
            if (!commands.matches(event.text)) return;
            event.cancel();
            event.client.ingameGUI.getChatGUI().addToSentMessages(event.text);
            if (event.closeChat != null) event.closeChat.run();
            commands.execute(event.text, reply -> event.client.ingameGUI.getChatGUI().printChatMessage(
                new ChatComponentText("[" + NAME + "] ").appendSibling(reply)));
        });
        events.game.moduleMenuRequested.subscribe(event -> clickGui.open(event.client, event.parent));
        events.game.packetSend.subscribe(event -> {
            features.disabler.onPacketSend(event);
            if (!event.isCancelled()) features.rules.onPacketSend(event);
            if (!event.isCancelled()) features.viewRotation.onPacketSent(event.packet);
            if (!event.isCancelled()) features.recordPacketOut(event.packet);
        });
        events.game.packetReceive.subscribe(event -> {
            features.recordPacketIn(net.minecraft.client.Minecraft.getMinecraft(), event.packet);
            features.disabler.onPacketReceive(event);
        });
    }

    private void registerRenderEvents() {
        events.render.hudElement.subscribe(this::onHudElement);
        events.render.hudPanels.subscribe(event -> {
            float noticeBottom = notifications.draw(event.client, event.resolution, event.top, event.bottomLimit);
            hud.draw(event, noticeBottom);
            modules.renderHud(event.client);
            if (!(event.client.currentScreen instanceof ClickGui))
                notifications.drawFeedback(event.client, event.resolution.getScaledWidth(), event.resolution.getScaledHeight());
        });
        events.render.item.subscribe(event -> {
            boolean drawn = event.view == RenderEvents.ItemRender.View.FIRST_PERSON
                ? knives.firstPerson(event.client, event.stack, event.partialTicks, event.equippedOffset)
                : knives.display(event.stack, "thirdperson_righthand");
            if (drawn) event.cancel();
        });
        events.render.fov.subscribe(event -> {
            if (event.dynamic && features.display.noFov.isEnabled()) {
                float factor = 1 + (event.handMultiplier - 1) * features.display.noFov.value() / 100f;
                event.value = event.baseValue * factor;
            }
            if (features.display.zoom.isEnabled()) event.value /= features.display.zoom.value();
        });
        events.render.cameraDistance.subscribe(event -> {
            if (features.display.camera.isEnabled()) event.value = features.display.camera.value();
        });
        events.render.lightmap.subscribe(event -> {
            if (features.display.fullbright.isEnabled())
                event.minimumChannel = features.display.fullbright.value() * 255 / 100;
        });
        events.render.scoreboard.subscribe(event -> {
            if (features.display.scoreboard.isEnabled()) event.maxRows = features.display.scoreboard.value();
        });
        events.render.blockOutline.subscribe(event -> {
            if (features.display.blockOverlay.isEnabled()) event.argb = features.display.blockOverlay.argb();
        });
        events.render.handTransform.subscribe(event -> {
            event.equipProgress = animations.handProgress(event.equipProgress);
            event.swingProgress = animations.handProgress(event.swingProgress);
        });
        events.render.entityTint.subscribe(event -> {
            if (features.display.chams.isEnabled()) event.color = features.display.chams.argb();
            if (event.damageFlash && features.display.hitColor.isEnabled()) {
                int tint = features.display.hitColor.argb();
                event.color = (255 - (tint >>> 24)) << 24 | (tint & 0xffffff);
                event.damageFlash = false;
                event.forceOverlay = true;
            }
        });
    }

    private void onHudElement(RenderEvents.HudElement event) {
        switch (event.element) {
            case CROSSHAIR:
                if (features.display.crosshair.isEnabled()) {
                    features.display.drawCrosshair(event.x, event.y);
                    event.cancel();
                }
                break;
            case VIGNETTE:
                if (features.display.noRender.isEnabled() && features.display.vignette.get()) event.cancel();
                break;
            case PUMPKIN:
                if (features.display.noRender.isEnabled() && features.display.pumpkin.get()) event.cancel();
                break;
            case PORTAL:
                if (features.display.noRender.isEnabled() && features.display.portal.get()) event.cancel();
                break;
        }
    }

    public ClientEvents events() { return events; }

    public cn.hanabi.features.Features features() { return features; }

    public ModuleManager modules() {
        return modules;
    }
    public ClientCommands commands() {
        return commands;
    }
    public ConfigManager config() {
        return config;
    }
    public boolean animate() {
        return animations.isEnabled();
    }
    public MenuAnimations animations() {
        return animations;
    }

    public ClickGuiModule clickGui() {
        return clickGui;
    }
    public void shutdown() {
        config.save();
        features.shutdown();
    }
}
