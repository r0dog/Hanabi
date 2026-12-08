package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.util.*;

public final class DisplayFeatures extends FeatureGroup {
    public final Feature fullbright = add("fullbright", RENDER).range("brightness", 0, 100, 90);
    public final Feature chams = add("chams", RENDER).tint(0x9875ceff);
    public final Feature xray = add("xray", WORLD).items("minecraft:diamond_ore");
    public final Feature nameProtect = add("nameprotect", RENDER).text("alias", "Player");
    private final cn.hanabi.ui.TargetHud targetPanel = new cn.hanabi.ui.TargetHud();
    public final Feature targetHud = add("targethud", RENDER).modes("panel", "panel", "text_only", "prism_hud", "dial_hud", "armory_hud");
    public final Feature noRender = add("norender", RENDER);
    public final Feature crosshair = add("crosshair", RENDER)
                                         .modes("cross", "cross", "dot", "cross_dot")
                                         .range("size", 2, 15, 5)
                                         .tint(0xff70deff);
    public final Feature itemPhysics = add("itemphysics", RENDER).modes("flat", "flat", "upright");
    public final Feature blockAnimation = add("blockanimation", RENDER)
        .modes("classic_17", "classic_17", "exhibition", "tap", "slide", "wack", "zeroday");
    public final Feature cape = add("cape", RENDER).tint(0xff40acff);
    public final Feature scoreboard = add("scoreboard", RENDER).modes("glass_board", "glass_board", "ribbon_board", "plain_board").range("rows", 1, 15, 6).tint(0xba18202c);
    public final cn.hanabi.module.Setting.Option boardScores = scoreboard.toggle("show_scores", false);
    public final cn.hanabi.module.Setting.Option boardFont = scoreboard.toggle("board_font", true);
    public final Feature ambience = add("ambience", RENDER).tint(0x8875a9ff);
    private final cn.hanabi.module.Setting.Slider toning = ambience.slider("toning", 0, 100, 60),
            contrast = ambience.slider("contrast", 0, 100, 25), saturation = ambience.slider("saturation", 0, 200, 105),
            gradeVignette = ambience.slider("grade_vignette", 0, 100, 35);
    public final Feature blockOverlay = add("blockoverlay", RENDER).tint(0xdd41ccff);
    public final Feature noFov = add("nofov", RENDER).range("fov_motion", 0, 100, 0);
    public final Feature particles = add("particles", RENDER).range("density", 0, 100, 50);
    public final Feature time = add("timeshift", WORLD)
                                    .modes("custom", "custom", "dawn", "noon", "sunset", "midnight")
                                    .rangeWhen("time_of_day", 0, 23999, 6000, "custom");
    public final Feature zoom = add("zoom", RENDER).range("magnification", 2, 12, 4);
    public final Feature camera = add("camera", RENDER).range("distance", 1, 12, 6);
    public final Feature motionBlur = add("motionblur", RENDER).range("persistence", 5, 98, 95);
    public final Feature hitMarker = add("hitmarker", RENDER)
        .modes("hit_cross", "hit_cross", "damage_number", "hit_caption", "critical", "magic", "heart");
    public final HitMarkers hits = new HitMarkers(hitMarker);
    public final Feature weather =
        add("weather", WORLD).modes("custom", "custom", "clear", "rainy").rangeWhen("rain", 0, 100, 0, "custom");
    public final Feature hitColor = add("hitcolor", RENDER).tint(0x85ff5733);
    public final Feature freeLook = add("freelook", RENDER);
    public final Feature freecam =
        add("freecam", RENDER).modes("level", "level", "look_direction").range("camera_speed", 1, 20, 6);

    private final cn.hanabi.module.Setting.Slider crossGap =
        crosshair.sliderWhen("gap", 0, 12, 2, () -> !crosshair.using("dot"));
    private final cn.hanabi.module.Setting.Slider crossWidth = crosshair.slider("thickness", 1, 5, 1);
    private final cn.hanabi.module.Setting.Option dynamicGap =
        crosshair.optionWhen("dynamic_gap", false, () -> !crosshair.using("dot"));
    public final cn.hanabi.module.Setting.Option vignette = noRender.toggle("vignette", true);
    public final cn.hanabi.module.Setting.Option pumpkin = noRender.toggle("pumpkin", true);
    public final cn.hanabi.module.Setting.Option portal = noRender.toggle("portal", true);
    private final cn.hanabi.module.Setting.Slider sensitivity = freeLook.slider("sensitivity", 10, 200, 100);
    private final cn.hanabi.module.Setting.Slider capeInterval = cape.slider("interval_ticks", 1, 12, 2);

    public String blockAnimationMode() {
        return blockAnimation.isEnabled() ? blockAnimation.mode.get() : "vanilla";
    }

    public int skyTime() {
        if (time.using("dawn"))
            return 0;
        if (time.using("noon"))
            return 6000;
        if (time.using("sunset"))
            return 12000;
        if (time.using("midnight"))
            return 18000;
        return time.value();
    }

    public float rainfall() {
        if (weather.using("clear"))
            return 0;
        if (weather.using("rainy"))
            return 1;
        return weather.value() / 100f;
    }

    private EntityOtherPlayerMP cameraEntity;
    private ShaderGroup blurGroup;
    private boolean triedBlur, looking;
    private int appliedBlur = -1;
    private float yaw, pitch;
    private Object lastFilter;

    private final ActionRotation rotation;

    DisplayFeatures(ActionRotation rotation) {
        this.rotation = rotation;
    }

    public static DisplayFeatures current() {
        Features features = Features.current();
        return features == null ? null : features.display;
    }

    void reset(Minecraft mc) {
        hits.clear();
        targetPanel.clear();
        if (cameraEntity != null && mc.getRenderViewEntity() == cameraEntity)
            mc.setRenderViewEntity(mc.thePlayer);
        cameraEntity = null;
        looking = false;
        stopBlur(mc);
        triedBlur = false;
    }

    void tick(Minecraft mc) {
        Object filter = xray.isEnabled() ? xray.items.get() : null;
        if (filter != lastFilter) {
            lastFilter = filter;
            mc.renderGlobal.loadRenderers();
        }
        if (motionBlur.isEnabled() && !triedBlur && mc.entityRenderer.getShaderGroup() == null) {
            mc.entityRenderer.loadShader(new ResourceLocation("shaders/post/phosphor.json"));
            blurGroup = mc.entityRenderer.getShaderGroup();
            triedBlur = blurGroup == null;
            appliedBlur = -1;
        } else if (!motionBlur.isEnabled()) {
            stopBlur(mc);
            triedBlur = false;
        }
        if (blurGroup != null && blurGroup == mc.entityRenderer.getShaderGroup()
            && appliedBlur != motionBlur.value()) {
            appliedBlur = motionBlur.value();
            blurGroup.setUniform3f("Phosphor", appliedBlur / 100f, appliedBlur / 100f, appliedBlur / 100f);
        }
        if (freecam.isEnabled()) {
            if (cameraEntity == null) {
                cameraEntity = new EntityOtherPlayerMP(mc.theWorld, mc.thePlayer.getGameProfile());
                cameraEntity.copyLocationAndAnglesFrom(mc.thePlayer);
                cameraEntity.prevPosX = cameraEntity.posX;
                cameraEntity.prevPosY = cameraEntity.posY;
                cameraEntity.prevPosZ = cameraEntity.posZ;
                cameraEntity.prevRotationYaw = cameraEntity.rotationYaw;
                cameraEntity.prevRotationPitch = cameraEntity.rotationPitch;
                mc.setRenderViewEntity(cameraEntity);
            }
            double speed = freecam.value() * 0.1;
            double angle = Math.toRadians(cameraEntity.rotationYaw);
            int forward = key(mc.gameSettings.keyBindForward) - key(mc.gameSettings.keyBindBack);
            int side = key(mc.gameSettings.keyBindRight) - key(mc.gameSettings.keyBindLeft);
            int up = key(mc.gameSettings.keyBindJump) - key(mc.gameSettings.keyBindSneak);
            if (mc.currentScreen != null)
                forward = side = up = 0;
            cameraEntity.prevPosX = cameraEntity.lastTickPosX = cameraEntity.posX;
            cameraEntity.prevPosY = cameraEntity.lastTickPosY = cameraEntity.posY;
            cameraEntity.prevPosZ = cameraEntity.lastTickPosZ = cameraEntity.posZ;
            cameraEntity.prevRotationPitch = cameraEntity.rotationPitch;
            cameraEntity.prevRotationYaw = cameraEntity.rotationYaw;
            double pitchAngle = freecam.using("look_direction") ? Math.toRadians(cameraEntity.rotationPitch) : 0;
            cameraEntity.setPosition(cameraEntity.posX
                    - (Math.sin(angle) * forward * Math.cos(pitchAngle) + Math.cos(angle) * side) * speed,
                cameraEntity.posY + (up - forward * Math.sin(pitchAngle)) * speed,
                cameraEntity.posZ
                    + (Math.cos(angle) * forward * Math.cos(pitchAngle) - Math.sin(angle) * side) * speed);
        } else if (cameraEntity != null) {
            if (mc.getRenderViewEntity() == cameraEntity)
                mc.setRenderViewEntity(mc.thePlayer);
            cameraEntity = null;
        }
        if (!freeLook.isEnabled() || freecam.isEnabled())
            looking = false;
        if (cape.isEnabled() && mc.thePlayer.ticksExisted % capeInterval.get().intValue() == 0) {
            double a = Math.toRadians(mc.thePlayer.renderYawOffset);
            int color = cape.argb();
            mc.theWorld.spawnParticle(EnumParticleTypes.REDSTONE, mc.thePlayer.posX + .35 * Math.sin(a),
                mc.thePlayer.posY + 1, mc.thePlayer.posZ - .35 * Math.cos(a),
                Math.max(.001, ((color >> 16) & 255) / 255d), ((color >> 8) & 255) / 255d, (color & 255) / 255d);
        }
        hits.tick(mc);
    }

    private static int key(net.minecraft.client.settings.KeyBinding binding) {
        return GameSettings.isKeyDown(binding) ? 1 : 0;
    }

    private void stopBlur(Minecraft mc) {
        if (blurGroup != null && mc.entityRenderer.getShaderGroup() == blurGroup)
            mc.entityRenderer.stopUseShader();
        blurGroup = null;
    }

    public void turn(Entity player, float dx, float dy) {
        if (freecam.isEnabled() && cameraEntity != null) {
            cameraEntity.setAngles(dx, dy);
        } else if (freeLook.isEnabled()) {
            if (!looking) {
                yaw = rotation.yaw(player.rotationYaw);
                pitch = rotation.pitch(player.rotationPitch);
                looking = true;
            }
            float scale = .0015f * sensitivity.get().floatValue();
            yaw += dx * scale;
            pitch = MathHelper.clamp_float(pitch - dy * scale, -90f, 90f);
            rotation.setView(yaw, pitch);
        } else if (!rotation.mouse(dx, dy))
            player.setAngles(dx, dy);
    }

    public float yaw(float original) {
        return looking && freeLook.isEnabled() ? yaw : rotation.yaw(original);
    }
    public float pitch(float original) {
        return looking && freeLook.isEnabled() ? pitch : rotation.pitch(original);
    }

    public static float cameraYaw(Entity entity, float original) {
        DisplayFeatures display = current();
        return display != null && entity == Minecraft.getMinecraft().thePlayer ? display.yaw(original) : original;
    }

    public static float cameraPitch(Entity entity, float original) {
        DisplayFeatures display = current();
        return display != null && entity == Minecraft.getMinecraft().thePlayer ? display.pitch(original)
                                                                               : original;
    }

    /**
     * The Ambience grade for WorldFx.post: the colour, then toning, contrast, saturation and vignette. The
     * colour's opacity scales the toning. Null when Ambience is off.
     */
    float[] grade() {
        if (!ambience.isEnabled()) return null;
        int c = ambience.argb();
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f,
            toning.get().floatValue() / 100 * Math.min(1, (c >>> 24) / 255f * 1.6f), contrast.get().floatValue() / 100,
            saturation.get().floatValue() / 100, gradeVignette.get().floatValue() / 100};
    }

    public static Vec3 tintSky(Vec3 sky) {
        DisplayFeatures view = current();
        // where the picture can be graded the sky is graded with it; the plain tint is what is left otherwise
        if (view == null || !view.ambience.isEnabled() || cn.hanabi.ui.WorldFx.screen(Minecraft.getMinecraft()))
            return sky;
        int rgb = view.ambience.argb();
        float alpha = (rgb >>> 24) / 255f;
        return new Vec3(sky.xCoord * (1 - alpha) + ((rgb >> 16) & 255) * alpha / 255,
            sky.yCoord * (1 - alpha) + ((rgb >> 8) & 255) * alpha / 255,
            sky.zCoord * (1 - alpha) + (rgb & 255) * alpha / 255);
    }

    public String protect(Minecraft mc, String text) {
        if (!nameProtect.isEnabled() || text == null)
            return text;
        String name = mc.getSession().getUsername();
        return name.isEmpty() ? text : text.replace(name, nameProtect.text.get());
    }

    public void drawCrosshair(int x, int y) {
        int size = crosshair.value(), color = crosshair.argb();
        int width = crossWidth.get().intValue(), lo = width / 2, hi = width - lo;
        if (!crosshair.using("cross"))
            Gui.drawRect(x - lo, y - lo, x + hi, y + hi, color);
        if (crosshair.using("dot"))
            return;
        int gap = crossGap.get().intValue();
        if (dynamicGap.get()) {
            EntityLivingBase player = Minecraft.getMinecraft().thePlayer;
            gap += (int) Math.min(6, Math.hypot(player.motionX, player.motionZ) * 12);
        }
        Gui.drawRect(x - gap - size - lo, y - lo, x - gap - lo, y + hi, color);
        Gui.drawRect(x + gap + hi, y - lo, x + gap + hi + size, y + hi, color);
        Gui.drawRect(x - lo, y - gap - size - lo, x + hi, y - gap - lo, color);
        Gui.drawRect(x - lo, y + gap + hi, x + hi, y + gap + hi + size, color);
    }

    public void previewTarget(Minecraft mc) {
        targetPanel.draw(mc,new ScaledResolution(mc),mc.thePlayer,targetHud.mode.get());
    }

    public void hud(Minecraft mc) {
        if (cn.hanabi.ui.ModernClickGui.editingHud(mc)) return;
        ScaledResolution res = new ScaledResolution(mc);
        hits.draw(mc, res);
        LocalRules rules = mc.getHanabi().features().rules;
        if (rules.criticals.using("crit_window") && rules.critPracticeTarget(mc)) {
            boolean ready = !mc.thePlayer.onGround && mc.thePlayer.fallDistance > 0;
            String label = net.minecraft.client.resources.I18n.format(ready ? "hanabi.crit.ready" : "hanabi.crit.wait");
            if (cn.hanabi.ui.GlassHud.active(mc))
                cn.hanabi.ui.GlassHud.label(mc, ready ? "Critical ready" : "Wait for descent", res.getScaledWidth() / 2f,
                        res.getScaledHeight() / 2 + 14, 13, ready ? 0xff8ce4ba : 0xffb0b6c0);
            else mc.fontRendererObj.drawStringWithShadow(label,(res.getScaledWidth()-mc.fontRendererObj.getStringWidth(label))/2f,
                res.getScaledHeight()/2+10,ready ? 0xff8ce4ba : 0xffb0b6c0);
        }
        EntityLivingBase target = mc.getHanabi().features().actions.combatTarget();
        if (target == null && mc.objectMouseOver != null
            && mc.objectMouseOver.entityHit instanceof EntityLivingBase)
            target = (EntityLivingBase) mc.objectMouseOver.entityHit;
        if (!targetHud.isEnabled()) {
            targetPanel.clear();
            return;
        }
        if (target != null && (target.worldObj != mc.theWorld || target instanceof net.minecraft.entity.item.EntityArmorStand
                || target == mc.thePlayer || target.isDead)) target=null;
        targetPanel.draw(mc,res,target,targetHud.mode.get());

    }
}
