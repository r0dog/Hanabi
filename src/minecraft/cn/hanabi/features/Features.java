package cn.hanabi.features;

import cn.hanabi.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;

public final class Features {
    public final ActionRotation viewRotation = new ActionRotation();
    public final DisplayFeatures display = new DisplayFeatures(viewRotation);
    public final WorldOverlays overlays = new WorldOverlays();
    public final PlayerActions actions = new PlayerActions();
    public final BuildingActions building = new BuildingActions();
    public final InventoryActions inventory = new InventoryActions();
    public final LocalRules rules = new LocalRules();
    public final Disabler disabler = new Disabler();
    public final ClientDisablers clientDisablers = new ClientDisablers();
    private final FlyController fly = new FlyController(rules.flight, rules.zoomSpeed);
    private final SpeedController speedCtrl =
        new SpeedController(rules.speed, rules.jumpHeight, rules.moveSpeed, rules.strafeSpeed);
    public final MultiplayerAbilities multiplayer = new MultiplayerAbilities(rules);
    private WorldClient world;
    private net.minecraft.client.entity.EntityPlayerSP player;

    public Features(ModuleManager manager) {
        display.register(manager);
        overlays.register(manager);
        actions.register(manager);
        rules.register(manager);
        inventory.register(manager);
        building.register(manager);
        multiplayer.register(manager);
        disabler.register(manager);
        clientDisablers.register(manager);
    }

    public void tick(Minecraft mc) {
        if (world != mc.theWorld || player != mc.thePlayer) {
            viewRotation.release();
            actions.reset(mc);
            overlays.reset();
            inventory.reset();
            building.reset();
            display.reset(mc);
            multiplayer.reset();
            world = mc.theWorld;
            player = mc.thePlayer;
        }
        actions.clearCombatTarget();
        actions.checkBlock(mc);
        if (mc.thePlayer == null || world == null || mc.isGamePaused()) {
            viewRotation.release();
            return;
        }
        disabler.tick(mc);
        clientDisablers.tick(mc);
        fly.tick(mc);
        display.tick(mc);
        overlays.tick(mc);
        viewRotation.beginTick();
        try {
            inventory.beginTick(mc);
            if (multiplayer.tick(mc)) {
                building.cancelJump();
                return;
            }
            if (!inventory.pauseInCombat.get() && !display.freecam.isEnabled() && inventory.startGoldenApple(mc, actions)) {
                building.stopMining(mc);
                building.cancelJump();
                return;
            }
            boolean available = mc.currentScreen == null && player.isEntityAlive() && !player.isPlayerSleeping()
                && !player.isSpectator() && !player.isRiding() && mc.getRenderViewEntity() == player
                && !display.freecam.isEnabled() && (!player.isUsingItem() || actions.holdingBlock(mc))
                && !mc.gameSettings.keyBindAttack.isKeyDown() && !mc.gameSettings.keyBindUseItem.isKeyDown();
            if (!available)
                building.cancelJump();
            boolean bridging = available && building.bridge(mc, viewRotation);
            actions.tick(mc, available, bridging, viewRotation);
            speedCtrl.tick(mc, viewRotation);
            if (viewRotation.handlingAction()) {
                building.stopMining(mc);
            } else {
                if (!display.freecam.isEnabled())
                    inventory.tick(mc, available);
                building.tick(mc);
            }
        } finally {
            viewRotation.endTick();
        }
    }

    public static Features current() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null || mc.getHanabi() == null ? null : mc.getHanabi().features();
    }

    /** Hook for {@link net.minecraft.entity.player.EntityPlayer#moveEntityWithHeading} before vanilla physics. */
    public boolean applyFlyMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return fly.move(player);
    }

    public void flightDisabled() {
        fly.disabled(Minecraft.getMinecraft());
    }

    public boolean applySpeedMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return speedCtrl.move(player);
    }
}
