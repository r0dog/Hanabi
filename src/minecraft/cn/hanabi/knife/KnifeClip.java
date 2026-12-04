package cn.hanabi.knife;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.util.ResourceLocation;

/** The pack uses numeric Bedrock keyframes, including split pre/post values. */
final class KnifeClip {
    static final int POSITION = 0, ROTATION = 3, SCALE = 6;
    private static final String[] CHANNELS = {"position", "rotation", "scale"};
    final float duration;
    final TreeMap<Float, List<ResourceLocation>> sounds = new TreeMap<>();
    private final Curve[][] tracks;

    KnifeClip(JsonObject clip, Map<String, Integer> bones, ResourceLocation id) {
        float lastKey = 0;
        tracks = new Curve[bones.size()][3];
        JsonObject animated = clip.getAsJsonObject("bones");
        if (animated == null) animated = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : animated.entrySet()) {
            Integer index = bones.get(entry.getKey());
            if (index == null) continue; // Some exported clips have tracks for deleted bones.
            JsonObject channels = entry.getValue().getAsJsonObject();
            for (int i = 0; i < CHANNELS.length; i++) {
                if (!channels.has(CHANNELS[i])) continue;
                Curve curve = new Curve(channels.get(CHANNELS[i]));
                tracks[index][i] = curve;
                lastKey = Math.max(lastKey, curve.times[curve.times.length - 1]);
            }
        }
        if (clip.has("sound_effects")) {
            for (Map.Entry<String, JsonElement> cue : clip.getAsJsonObject("sound_effects").entrySet()) {
                List<ResourceLocation> events = new ArrayList<>();
                JsonElement data = cue.getValue();
                if (data.isJsonArray()) {
                    for (JsonElement item : data.getAsJsonArray()) events.add(sound(id, item));
                } else {
                    events.add(sound(id, data));
                }
                float time = Float.parseFloat(cue.getKey());
                sounds.put(time, events);
                lastKey = Math.max(lastKey, time);
            }
        }
        duration = clip.has("animation_length") ? clip.get("animation_length").getAsFloat() : lastKey;
    }

    private static ResourceLocation sound(ResourceLocation animation, JsonElement cue) {
        String path = cue.getAsJsonObject().get("effect").getAsString();
        if (path.contains(":")) return new ResourceLocation(path);
        if (!path.contains("/")) path = animation.getResourcePath() + "/" + path;
        return new ResourceLocation(animation.getResourceDomain(), path);
    }

    static void reset(float[] pose) {
        Arrays.fill(pose, 0);
        for (int i = SCALE; i < pose.length; i += 9) Arrays.fill(pose, i, i + 3, 1);
    }

    void apply(float[] pose, float time) {
        for (int bone = 0; bone < tracks.length; bone++) {
            for (int c = 0; c < CHANNELS.length; c++) {
                Curve curve = tracks[bone][c];
                if (curve != null) curve.sample(time, pose, bone * 9 + c * 3);
            }
        }
    }

    static float[] vector(JsonElement value, float fallback) {
        if (value == null) return new float[]{fallback, fallback, fallback};
        if (value.isJsonPrimitive()) {
            float v = value.getAsFloat();
            return new float[]{v, v, v};
        }
        JsonArray v = value.getAsJsonArray();
        return new float[]{v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat()};
    }

    private static final class Key {
        final float[] before, after;
        final boolean smooth;
        Key(JsonElement data) {
            if (data.isJsonObject()) {
                JsonObject key = data.getAsJsonObject();
                before = vector(key.has("pre") ? key.get("pre") : key.get("post"), 0);
                after = key.has("post") ? vector(key.get("post"), 0) : before;
                smooth = key.has("lerp_mode") && "catmullrom".equals(key.get("lerp_mode").getAsString());
            } else {
                before = after = vector(data, 0);
                smooth = false;
            }
        }
    }

    static final class Curve {
        final float[] times;
        final Key[] keys;

        Curve(JsonElement data) {
            TreeMap<Float, Key> sorted = new TreeMap<>();
            if (data.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : data.getAsJsonObject().entrySet())
                    sorted.put(Float.parseFloat(e.getKey()), new Key(e.getValue()));
            } else {
                sorted.put(0f, new Key(data));
            }
            if (sorted.isEmpty()) throw new IllegalArgumentException("Empty animation curve");
            keys = sorted.values().toArray(new Key[0]);
            times = new float[keys.length];
            int i = 0;
            for (float t : sorted.keySet()) times[i++] = t;
        }

        void sample(float time, float[] output, int offset) {
            int found = Arrays.binarySearch(times, time);
            int right = found >= 0 ? found : -1 - found;
            int left = Math.max(0, right - 1);
            float t = right < keys.length && right > 0 ? (time - times[left]) / (times[right] - times[left]) : 0;
            for (int axis = 0; axis < 3; axis++) {
                float value;
                if (found >= 0) value = keys[found].after[axis];
                else if (right == 0) value = keys[0].before[axis];
                else if (right == keys.length) value = keys[left].after[axis];
                else {
                    float a = keys[left].after[axis], b = keys[right].before[axis];
                    if (keys[left].smooth || keys[right].smooth) {
                        float p = keys[Math.max(0, left - 1)].after[axis];
                        float q = keys[Math.min(keys.length - 1, right + 1)].before[axis];
                        value = a + .5f * t * ((b - p) + t * ((2*p - 5*a + 4*b - q) + t * (3*a - 3*b + q - p)));
                    } else {
                        value = a + t * (b - a);
                    }
                }
                output[offset + axis] = value;
            }
        }
    }
}
