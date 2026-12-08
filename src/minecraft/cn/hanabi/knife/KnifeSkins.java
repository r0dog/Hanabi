package cn.hanabi.knife;

import cn.hanabi.config.ConfigManager;
import cn.hanabi.module.WeaponSkinSettings;
import cn.hanabi.platform.GameWindow;
import cn.hanabi.ui.WeaponSkinScreen;
import java.util.EnumMap;
import java.util.Collections;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemBow;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

public final class KnifeSkins implements IResourceManagerReloadListener {
    public static final String VANILLA = "vanilla";
    public final List<String> choices;
    private static final int MIN_IDLE_TICKS = 15 * 20, MAX_IDLE_TICKS = 35 * 20;
    private final ConfigManager config;
    private final WeaponSkinSettings settings;
    private final EnumMap<WeaponTarget, String> mappings = new EnumMap<>(WeaponTarget.class);
    private final Map<String, KnifeModel> models = new HashMap<>();
    private final List<ISound> playing = new ArrayList<>();
    private IResourceManager resources;
    private KnifeModel active;
    private EntityPlayerSP owner;
    private int slot, started, nextAttack, hitDeadline;
    private Entity hitTarget;
    private final Map<EntityLivingBase, Integer> pendingAutoHits = new HashMap<>();
    private KnifeClip action;
    private float soundCursor;
    private boolean transition, autoClip;
    private float previousGuard, guard;
    private boolean inspectRequested;
    private int idleInspectTicks;

    public KnifeSkins(ConfigManager config, List<String> external, WeaponSkinSettings settings) {
        this.config = config;
        this.settings = settings;
        List<String> choices = new ArrayList<>(java.util.Arrays.asList("future_butterfly", "future_dagger",
            "desire_blade", "eternal_karambit", "eternal_axe", "thunder_hammer"));
        for (String id : external) {
            if (id.startsWith("wtyj:") && choices.contains(id.substring(5))) continue;
            choices.add(id);
        }
        this.choices = Collections.unmodifiableList(choices);
        for (WeaponTarget target : WeaponTarget.values()) {
            String skin = config.weaponSkin(target.key);
            if (skin != null) mappings.put(target, skin);
        }
    }

    public String assigned(WeaponTarget target) { return mappings.get(target); }

    public String effective(WeaponTarget target) {
        for (; target != null; target = target.parent) {
            String skin = mappings.get(target);
            if (skin != null) return skin;
        }
        return VANILLA;
    }

    public void assign(WeaponTarget target, String skin) {
        if (skin != null && !VANILLA.equals(skin) && !choices.contains(skin)) throw new IllegalArgumentException(skin);
        if (target == WeaponTarget.ALL && VANILLA.equals(skin)) skin = null;
        if (java.util.Objects.equals(skin, mappings.get(target))) return;
        if (skin == null) mappings.remove(target);
        else mappings.put(target, skin);
        config.setWeaponSkin(target.key, skin);
        if (owner != null) equipped(Minecraft.getMinecraft());
    }

    public ResourceLocation previewIcon(String id) {
        KnifeModel model = load(id);
        return model == null ? null : model.icon;
    }

    public static KnifeSkins current() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null || mc.getHanabi() == null ? null : mc.getHanabi().knives();
    }

    @Override public void onResourceManagerReload(IResourceManager manager) {
        reset();
        for (KnifeModel model : models.values()) if (model != null) model.release();
        models.clear();
        resources = manager;
    }

    private KnifeModel model(ItemStack stack) {
        if (!settings.isEnabled() || mappings.isEmpty()) return null;
        return load(effective(WeaponTarget.of(stack)));
    }

    KnifeModel load(String id) {
        if (resources == null || VANILLA.equals(id) || !choices.contains(id)) return null;
        if (!models.containsKey(id)) {
            KnifeModel loaded = null;
            try {
                loaded = new KnifeModel(resources, id);
            } catch (IOException | RuntimeException e) {
                LogManager.getLogger().warn("Cannot load knife skin " + id, e);
            }
            models.put(id, loaded);
        }
        return models.get(id);
    }

    private void stopSounds() {
        if (playing.isEmpty()) return;
        for (ISound sound : playing) Minecraft.getMinecraft().getSoundHandler().stopSound(sound);
        playing.clear();
    }

    private void reset() {
        stopSounds();
        active = null;
        owner = null;
        action = null;
        hitTarget = null;
        pendingAutoHits.clear();
        nextAttack = 0;
        autoClip = false;
        previousGuard = guard = 0;
        idleInspectTicks = 0;
    }

    boolean animationsEnabled() { return settings.animations.get(); }

    private boolean equipped(Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        KnifeModel selected = !animationsEnabled() || player == null || player.isSpectator() || player.isDead ? null : model(player.getHeldItem());
        if (selected == null) {
            if (active != null) reset();
            return false;
        }
        if (owner != player || active != selected || slot != player.inventory.currentItem) {
            reset();
            active = selected;
            owner = player;
            slot = player.inventory.currentItem;
            start("draw", false);
        }
        return true;
    }

    private void start(String name, boolean blend) {
        playClip(name, blend);
        autoClip = false;
    }

    private void playClip(String name, boolean blend) {
        stopSounds();
        active.captureTransition();
        transition = blend;
        action = active.clips.get(name);
        started = owner.ticksExisted;
        soundCursor = -1;
        idleInspectTicks = 0;
        advanceSound(0);
    }

    private void play(ResourceLocation location) {
        ISound sound = PositionedSoundRecord.create(location);
        Minecraft.getMinecraft().getSoundHandler().playSound(sound);
        playing.add(sound);
    }

    private void advanceSound(float now) {
        if (action == null || now <= soundCursor) return;
        for (List<ResourceLocation> cues : action.sounds.subMap(soundCursor, false, now, true).values()) {
            for (ResourceLocation sound : cues) play(sound);
        }
        soundCursor = now;
    }

    public void swing(Minecraft mc, Entity target) {
        if (!equipped(mc)) return;
        startLight(false);
        recordTarget(target);
    }

    public void awaitAutoHit(Minecraft mc, EntityLivingBase target) {
        if (equipped(mc)) pendingAutoHits.put(target, owner.ticksExisted + 10);
    }

    private void startLight(boolean automatic) {
        int now = owner.ticksExisted;
        boolean uninterrupted = autoClip && action != null
            && now - started < action.duration * 20;
        if (automatic && uninterrupted)
            return;
        if (automatic) {
            playClip(nextAttack == 0 || !active.clips.containsKey("melee_2") ? "melee_1" : "melee_2", false);
            autoClip = true;
        } else {
            start(nextAttack == 0 || !active.clips.containsKey("melee_2") ? "melee_1" : "melee_2", true);
        }
        nextAttack ^= 1;
    }

    private void recordTarget(Entity target) {
        hitTarget = target;
        hitDeadline = owner.ticksExisted + 10;
    }

    /** Called after vanilla applies the hurt status and refreshes the target's hurtTime. */
    public void hurt(Entity entity) {
        if (!(entity instanceof EntityLivingBase) || ((EntityLivingBase)entity).hurtTime <= 0
            || (entity != hitTarget && !pendingAutoHits.containsKey(entity))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!equipped(mc)) return;
        Integer deadline = pendingAutoHits.remove(entity);
        boolean confirmed = deadline != null && owner.ticksExisted <= deadline && mc.getHanabi().features().actions.aura.isEnabled();
        boolean manual = entity == hitTarget && owner.ticksExisted <= hitDeadline;
        if (entity == hitTarget) hitTarget = null;
        if (confirmed) startLight(true);
        if ((confirmed || manual) && active.hitSound != null) play(active.hitSound);
    }

    public boolean onKeyPress(Minecraft mc, int key) {
        if (mc.currentScreen != null || mc.thePlayer == null || !mc.inGameHasFocus) return false;
        if (settings.menuKey.matches(key)) {
            mc.displayGuiScreen(new WeaponSkinScreen(null));
            return true;
        }
        if (settings.inspectKey.matches(key)) inspectRequested = true;
        return false;
    }

    private boolean canInspect() {
        KnifeClip inspect = active.clips.get("inspect");
        return inspect != null && inspect.duration > 0;
    }

    private void tickIdleInspect(Minecraft mc, boolean windowFocused) {
        GameSettings keys = mc.gameSettings;
        if (!settings.autoInspect.get() || action != null || !canInspect()
                || mc.currentScreen != null || !mc.inGameHasFocus || !windowFocused
                || keys.thirdPersonView != 0 || keys.hideGUI || mc.getRenderViewEntity() != owner
                || owner.isPlayerSleeping() || !owner.onGround
                || owner.moveForward != 0 || owner.moveStrafing != 0
                || owner.posX != owner.prevPosX || owner.posZ != owner.prevPosZ
                || keys.keyBindForward.isKeyDown() || keys.keyBindBack.isKeyDown()
                || keys.keyBindLeft.isKeyDown() || keys.keyBindRight.isKeyDown() || keys.keyBindJump.isKeyDown()
                || owner.isUsingItem() || owner.isSwingInProgress
                || keys.keyBindAttack.isKeyDown() || keys.keyBindUseItem.isKeyDown()) {
            idleInspectTicks = 0;
            return;
        }
        if (idleInspectTicks == 0) {
            idleInspectTicks = ThreadLocalRandom.current().nextInt(MIN_IDLE_TICKS, MAX_IDLE_TICKS + 1);
        }
        if (--idleInspectTicks == 0) start("inspect", true);
    }

    public void tick(Minecraft mc) {
        boolean inspect = inspectRequested;
        inspectRequested = false;
        boolean heavy = false;
        while (mc.gameSettings.knifeHeavy.isPressed()) heavy = true;
        if (!equipped(mc) || mc.isGamePaused()) {
            idleInspectTicks = 0;
            return;
        }
        if (mc.currentScreen == null && !owner.isUsingItem()) {
            if (heavy && active.clips.containsKey("melee_3")) start("melee_3", true);
            else if (inspect && canInspect()) start("inspect", true);
        }
        boolean autoGuard = mc.getHanabi().features().actions.holdingBlock(mc);
        boolean automaticGuard = autoGuard || mc.getHanabi().features().actions.renderBlock(
            mc, owner == null ? null : owner.getHeldItem());
        if (owner.isUsingItem() && action != null && !autoGuard) {
            action = null;
            autoClip = false;
            stopSounds();
        }
        if (action != null) {
            float time = (owner.ticksExisted - started) / 20f;
            advanceSound(time);
            if (time >= action.duration) {
                if (autoClip) {
                    active.captureTransition();
                    transition = true;
                    started = owner.ticksExisted;
                }
                action = null;
                if (!automaticGuard) autoClip = false;
            }
        }
        tickIdleInspect(mc, GameWindow.isActive());
        previousGuard = guard;
        boolean continuousGuard = mc.getHanabi().features().actions.renderBlock(mc, owner.getHeldItem());
        float desiredGuard = continuousGuard || (owner.isBlocking() && !(autoClip && autoGuard)) ? 1 : 0;
        guard += Math.max(-.25f, Math.min(.25f, desiredGuard - guard));
        if (hitTarget != null && owner.ticksExisted > hitDeadline) hitTarget = null;
        if (!mc.getHanabi().features().actions.aura.isEnabled()) pendingAutoHits.clear();
        else if (!pendingAutoHits.isEmpty()) pendingAutoHits.values().removeIf(deadline -> owner.ticksExisted > deadline);
    }

    public boolean firstPerson(Minecraft mc, ItemStack stack, float partial, float lower) {
        if (stack != null && stack.getItem() instanceof ItemBow && mc.thePlayer.isUsingItem()) return false;
        KnifeModel knife = model(stack);
        if (knife == null) return false;
        boolean current = equipped(mc) && knife == active;
        if (current) {
            float time = (owner.ticksExisted - started + partial) / 20f;
            String move = "idle";
            if (owner.onGround) {
                if (owner.moveForward > 0) move = "walk_forward";
                else if (owner.moveForward < 0) move = "walk_backward";
                else if (owner.moveStrafing != 0) move = "walk_sideway";
            }
            float dist = owner.prevDistanceWalkedModified + (owner.distanceWalkedModified - owner.prevDistanceWalkedModified) * partial;
            knife.sample(action, time, transition ? Math.min(1, time * 5) : 1, knife.clips.get(move), (dist * .5f) % 1f, owner.ticksExisted + partial);
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, -.45f * lower, 0);
        if (current) {
            float weight = previousGuard + (guard - previousGuard) * partial;
            GlStateManager.translate(-.12f * weight, .1f * weight, 0);
            GlStateManager.rotate(35 * weight, 0, 0, 1);
        }
        knife.draw(mc, null, mc.thePlayer, current ? knife.pose : knife.rest, null);
        GlStateManager.popMatrix();
        return true;
    }

    public boolean display(ItemStack stack, String context) {
        KnifeModel knife = model(stack);
        if (knife == null) return false;
        knife.draw(Minecraft.getMinecraft(), context, null);
        return true;
    }

    public boolean icon(ItemStack stack, int x, int y, float layer) {
        KnifeModel knife = model(stack);
        if (knife == null || knife.icon == null) return false;
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 100 + layer);
        GlStateManager.disableLighting();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(knife.icon);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0, 0, 16, 16, 16, 16);
        GlStateManager.disableAlpha();
        Minecraft.getMinecraft().getTextureManager().bindTexture(net.minecraft.client.renderer.texture.TextureMap.locationBlocksTexture);
        GlStateManager.popMatrix();
        return true;
    }
}
