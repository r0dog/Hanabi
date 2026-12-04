package cn.hanabi.knife;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Arrays;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

/** Bakes every cube into bone-local vertices once. Each visible bone is one draw. */
final class KnifeMesh {
    // Corner bits select high X, high Y (down in model space), and high Z.
    private static final int[][] FACES = {{5,4,0,1}, {3,2,6,7}, {0,4,6,2}, {5,1,3,7}, {1,0,2,3}, {4,5,7,6}};
    private static final String[] UV_FACES = {"up","down","east","west","north","south"};
    private static final int[][] NORMALS = {{0,-1,0},{0,1,0},{-1,0,0},{1,0,0},{0,0,-1},{0,0,1}};
    private float[] vertices;
    private int list;
    // Bone-local center and half extents survive display-list upload for preview framing.
    final float[] center = new float[3], extent = new float[3];

    KnifeMesh(JsonArray cubes, float[] bone, float width, float height) {
        vertices = new float[cubes.size() * 24 * 8];
        int count = 0;
        for (JsonElement entry : cubes) count = bake(entry.getAsJsonObject(), bone, width, height, count);
        vertices = Arrays.copyOf(vertices, count);
        if (count > 0) {
            for (int axis = 0; axis < 3; axis++) {
                float low = vertices[axis], high = low;
                for (int j = axis + 8; j < count; j += 8) {
                    low = Math.min(low, vertices[j]);
                    high = Math.max(high, vertices[j]);
                }
                center[axis] = (low + high) * .5f;
                extent[axis] = (high - low) * .5f;
            }
        }
    }

    private int bake(JsonObject cube, float[] bone, float width, float height, int count) {
        float[] origin = KnifeClip.vector(cube.get("origin"), 0);
        float[] size = KnifeClip.vector(cube.get("size"), 0);
        float[] pivot = KnifeClip.vector(cube.get("pivot"), 0);
        float[] angles = KnifeClip.vector(cube.get("rotation"), 0);
        float inflate = cube.has("inflate") ? cube.get("inflate").getAsFloat() : 0;
        JsonElement mapping = cube.get("uv");
        boolean mirror = mapping.isJsonArray() && cube.has("mirror") && cube.get("mirror").getAsBoolean();
        float[][] box = mapping.isJsonArray() ? boxUv(mapping.getAsJsonArray(), size) : null;
        float[][] corners = new float[8][];
        for (int i = 0; i < 8; i++) {
            boolean highX = ((i & 1) != 0) ^ mirror;
            float x = origin[0] + (highX ? size[0] + inflate : -inflate);
            float y = origin[1] + ((i & 2) == 0 ? size[1] + inflate : -inflate);
            float z = origin[2] + ((i & 4) != 0 ? size[2] + inflate : -inflate);
            float[] point = rotate(x-pivot[0], pivot[1]-y, z-pivot[2], angles);
            point[0] += pivot[0]-bone[0];
            point[1] += bone[1]-pivot[1];
            point[2] += pivot[2]-bone[2];
            corners[i] = point;
        }
        for (int face = 0; face < FACES.length; face++) {
            float[] uv;
            if (box != null) uv = box[face];
            else {
                JsonObject f = mapping.getAsJsonObject().getAsJsonObject(UV_FACES[face]);
                if (f == null) continue;
                JsonArray start = f.getAsJsonArray("uv"), span = f.getAsJsonArray("uv_size");
                uv = new float[]{start.get(0).getAsFloat(), start.get(1).getAsFloat(),
                    span.get(0).getAsFloat(), span.get(1).getAsFloat()};
            }
            int[] n = NORMALS[face];
            float[] normal = rotate(mirror ? -n[0] : n[0], n[1], n[2], angles);
            for (int vertex = 0; vertex < 4; vertex++) {
                int j = mirror ? 3 - vertex : vertex;
                float[] p = corners[FACES[face][j]];
                for (float v : p) vertices[count++] = v / 16f;
                vertices[count++] = (uv[0] + (j == 0 || j == 3 ? uv[2] : 0)) / width;
                vertices[count++] = (uv[1] + (j >= 2 ? uv[3] : 0)) / height;
                for (float v : normal) vertices[count++] = v;
            }
        }
        return count;
    }

    private static float[][] boxUv(JsonArray uv, float[] size) {
        float u = uv.get(0).getAsFloat(), v = uv.get(1).getAsFloat();
        float x = size[0], y = size[1], z = size[2];
        return new float[][]{{u+z,v,x,z}, {u+z+x,v+z,x,-z}, {u,v+z,z,y},
            {u+z+x,v+z,z,y}, {u+z,v+z,x,y}, {u+2*z+x,v+z,x,y}};
    }

    private static float[] rotate(float x, float y, float z, float[] angles) {
        double rx = Math.toRadians(angles[0]), ry = Math.toRadians(angles[1]), rz = Math.toRadians(angles[2]);
        double y1 = Math.cos(rx)*y - Math.sin(rx)*z, z1 = Math.sin(rx)*y + Math.cos(rx)*z;
        double x2 = Math.cos(ry)*x + Math.sin(ry)*z1, z2 = Math.cos(ry)*z1 - Math.sin(ry)*x;
        return new float[]{(float)(Math.cos(rz)*x2-Math.sin(rz)*y1), (float)(Math.sin(rz)*x2+Math.cos(rz)*y1), (float)z2};
    }

    void draw() {
        if (list == 0) {
            list = GLAllocation.generateDisplayLists(1);
            GL11.glNewList(list, GL11.GL_COMPILE);
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 0; i < vertices.length; i += 8) {
                GL11.glNormal3f(vertices[i+5], vertices[i+6], vertices[i+7]);
                GL11.glTexCoord2f(vertices[i+3], vertices[i+4]);
                GL11.glVertex3f(vertices[i], vertices[i+1], vertices[i+2]);
            }
            GL11.glEnd();
            GL11.glEndList();
            vertices = null;
        }
        GlStateManager.callList(list);
    }

    void release() {
        if (list != 0) GLAllocation.deleteDisplayLists(list);
    }
}
