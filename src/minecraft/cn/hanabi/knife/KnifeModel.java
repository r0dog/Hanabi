package cn.hanabi.knife;

import com.google.gson.*;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

final class KnifeModel {
    final ResourceLocation texture, icon, hitSound;
    final Map<String, KnifeClip> clips = new HashMap<>();
    private final List<Bone> roots = new ArrayList<>();
    private final Map<String, Display> displays = new HashMap<>();
    private final Bone camera, view;
    final float[] pose, rest, blendFrom;
    private final float[] actionPose, movementPose, previousMovement;
    private KnifeClip lastMovement;
    private float changedMovement;

    KnifeModel(IResourceManager resources, String id) throws IOException {
        ResourceLocation name = new ResourceLocation(id.contains(":") ? id : "wtyj:" + id);
        JsonObject display = json(resources, new ResourceLocation(name.getResourceDomain(), "display/melee/" + name.getResourcePath() + ".json"));
        JsonObject sounds = display.getAsJsonObject("sounds");
        hitSound = sounds != null && sounds.has("attack_left_hit") ? new ResourceLocation(sounds.get("attack_left_hit").getAsString()) : null;
        texture = resource(display, "texture", "textures/", ".png");
        icon = display.has("slot_texture") ? resource(display, "slot_texture", "textures/", ".png") : null;
        JsonObject transforms = display.getAsJsonObject("transforms");
        if (transforms == null) transforms = new JsonObject();
        for (Map.Entry<String, JsonElement> e : transforms.entrySet())
            displays.put(e.getKey(), new Display(e.getValue().getAsJsonObject()));

        JsonObject geo = json(resources, resource(display, "model", "geo_models/", ".json"))
            .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geo.getAsJsonObject("description");
        float width = description.get("texture_width").getAsFloat(), height = description.get("texture_height").getAsFloat();
        Map<String, Bone> nodes = new LinkedHashMap<>();
        Map<String, Integer> indices = new HashMap<>();
        for (JsonElement element : geo.getAsJsonArray("bones")) {
            Bone b = new Bone(element.getAsJsonObject(), nodes.size(), width, height);
            if (nodes.put(b.name, b) != null) throw new IOException("Duplicate bone " + b.name);
            indices.put(b.name, b.index);
        }
        for (Bone b : nodes.values()) {
            b.parent = nodes.get(b.parentName);
            if (b.parent == null) roots.add(b);
            else b.parent.children.add(b);
        }
        for (Bone b : nodes.values()) {
            int depth = 0;
            for (Bone parent = b; parent != null; parent = parent.parent) {
                if (++depth > 128) throw new IOException("Invalid bone hierarchy at " + b.name);
            }
        }
        camera = nodes.get("camera");
        view = nodes.get("idle_view");
        JsonObject animations = json(resources, resource(display, "animation", "animations/", ".animation.json"));
        ResourceLocation animationId = new ResourceLocation(display.get("animation").getAsString());
        for (Map.Entry<String, JsonElement> e : animations.getAsJsonObject("animations").entrySet())
            clips.put(e.getKey(), new KnifeClip(e.getValue().getAsJsonObject(), indices, animationId));
        for (String required : new String[]{"static_idle", "melee_1"})
            if (!clips.containsKey(required)) throw new IOException("Missing clip " + required + " in " + id);
        rest = new float[9 * nodes.size()];
        KnifeClip.reset(rest);
        clips.get("static_idle").apply(rest, 0);
        pose = rest.clone();
        blendFrom = rest.clone();
        actionPose = rest.clone();
        movementPose = new float[rest.length];
        previousMovement = new float[rest.length];
        KnifeClip.reset(movementPose);
    }

    private static ResourceLocation resource(JsonObject display, String key, String folder, String suffix) {
        ResourceLocation name = new ResourceLocation(display.get(key).getAsString());
        return new ResourceLocation(name.getResourceDomain(), folder + name.getResourcePath() + suffix);
    }

    private static JsonObject json(IResourceManager manager, ResourceLocation location) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(manager.getResource(location).getInputStream(), StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        }
    }

    void captureTransition() { System.arraycopy(actionPose, 0, blendFrom, 0, pose.length); }

    void sample(KnifeClip action, float time, float blend, KnifeClip movement, float step, float tick) {
        System.arraycopy(rest, 0, pose, 0, pose.length);
        if (action != null) action.apply(pose, time);
        if (blend < 1) {
            for (int i = 0; i < pose.length; i++) {
                float delta = pose[i] - blendFrom[i];
                if (i % 9 >= KnifeClip.ROTATION && i % 9 < KnifeClip.SCALE)
                    delta = net.minecraft.util.MathHelper.wrapAngleTo180_float(delta);
                pose[i] = blendFrom[i] + delta * blend;
            }
        }
        System.arraycopy(pose, 0, actionPose, 0, pose.length);
        if (movement != lastMovement || tick < changedMovement) {
            System.arraycopy(movementPose, 0, previousMovement, 0, pose.length);
            changedMovement = tick;
            lastMovement = movement;
        }
        KnifeClip.reset(movementPose);
        if (movement != null) movement.apply(movementPose, step);
        float weight = Math.min(1, (tick - changedMovement) / 8f);
        for (int i = 0; i < pose.length; i++) {
            if (weight < 1) movementPose[i] = previousMovement[i] + weight * (movementPose[i] - previousMovement[i]);
            if (i % 9 >= KnifeClip.SCALE) pose[i] *= movementPose[i];
            else pose[i] += movementPose[i];
        }
    }

    void draw(Minecraft mc, String context, AbstractClientPlayer player) {
        draw(mc, context, player, player == null ? null : pose, null);
    }

    void draw(Minecraft mc, String context, AbstractClientPlayer player, float[] animationPose, KnifePreview.Frame frame) {
        GlStateManager.pushMatrix();
        if (animationPose == null) {
            Display display = displays.get(context);
            if (display != null) display.apply();
        } else if (camera != null) {
            int i = camera.index * 9 + KnifeClip.ROTATION;
            rotate(-animationPose[i], -animationPose[i+1], animationPose[i+2]);
        }
        GlStateManager.rotate(180, 0, 0, 1);
        if (animationPose != null && view != null) translate(-view.pivot[0], view.pivot[1], -view.pivot[2]);
        else translate(0, 8, 0);
        if (frame == null) mc.getTextureManager().bindTexture(texture);
        for (Bone root : roots) root.draw(mc, this, player, animationPose, frame);
        GlStateManager.popMatrix();
    }

    void release() { for (Bone b : roots) b.release(); }

    private static void rotate(float x, float y, float z) {
        if (z != 0) GlStateManager.rotate(z, 0, 0, 1);
        if (y != 0) GlStateManager.rotate(y, 0, 1, 0);
        if (x != 0) GlStateManager.rotate(x, 1, 0, 0);
    }

    private static void translate(float x, float y, float z) { GlStateManager.translate(x/16, y/16, z/16); }

    private static final class Display {
        final float[] pos, angle, size;
        Display(JsonObject data) {
            pos = KnifeClip.vector(data.get("translation"), 0);
            angle = KnifeClip.vector(data.get("rotation"), 0);
            size = KnifeClip.vector(data.get("scale"), 1);
        }
        void apply() {
            translate(pos[0], pos[1], pos[2]);
            GlStateManager.rotate(angle[1], 0, 1, 0);
            GlStateManager.rotate(angle[0], 1, 0, 0);
            GlStateManager.rotate(angle[2], 0, 0, 1);
            GlStateManager.scale(size[0], size[1], size[2]);
        }
    }

    private static final class Bone {
        final int index;
        final String name, parentName;
        final float[] pivot, rotation;
        final KnifeMesh mesh;
        final boolean hand, effect, bright;
        Bone parent;
        final List<Bone> children = new ArrayList<>();

        Bone(JsonObject data, int index, float width, float height) {
            this.index = index;
            name = data.get("name").getAsString();
            parentName = data.has("parent") ? data.get("parent").getAsString() : null;
            pivot = KnifeClip.vector(data.get("pivot"), 0);
            rotation = KnifeClip.vector(data.get("rotation"), 0);
            hand = name.equals("righthand_pos") || name.equals("lefthand_pos");
            effect = name.startsWith("1p_effect");
            bright = name.endsWith("_illuminated");
            mesh = data.has("cubes") && !hand ? new KnifeMesh(data.getAsJsonArray("cubes"), pivot, width, height) : null;
        }

        void draw(Minecraft mc, KnifeModel model, AbstractClientPlayer player, float[] p, KnifePreview.Frame frame) {
            boolean first = p != null;
            if (((!first || frame != null) && effect) || (hand && player == null)) return;
            if (mesh == null && children.isEmpty() && !hand) return;
            int i = index * 9;
            if (first && (p[i+6] == 0 || p[i+7] == 0 || p[i+8] == 0)) return;
            GlStateManager.pushMatrix();
            float x = pivot[0], y = pivot[1], z = pivot[2];
            if (parent != null) { x -= parent.pivot[0]; y -= parent.pivot[1]; z -= parent.pivot[2]; }
            if (first) { x += p[i]; y += p[i+1]; z += p[i+2]; }
            translate(x, -y, z);
            rotate(rotation[0], rotation[1], rotation[2]);
            if (first) {
                rotate(p[i+3], p[i+4], p[i+5]);
                GlStateManager.scale(p[i+6], p[i+7], p[i+8]);
            }
            if (hand && !player.isInvisible()) {
                GlStateManager.rotate(180, 0, 0, 1);
                mc.getTextureManager().bindTexture(player.getLocationSkin());
                RenderPlayer renderer = (RenderPlayer)mc.getRenderManager().<AbstractClientPlayer>getEntityRenderObject(player);
                renderer.renderAnchoredArm(player, name.equals("righthand_pos"));
                mc.getTextureManager().bindTexture(model.texture);
            }
            if (mesh != null && frame != null) frame.include(mesh);
            else if (mesh != null) {
                float bx = OpenGlHelper.lastBrightnessX, by = OpenGlHelper.lastBrightnessY;
                if (bright) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
                mesh.draw();
                if (bright) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, bx, by);
            }
            for (Bone b : children) b.draw(mc, model, player, p, frame);
            GlStateManager.popMatrix();
        }

        void release() {
            if (mesh != null) mesh.release();
            for (Bone child : children) child.release();
        }
    }
}
