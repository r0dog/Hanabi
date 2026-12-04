package net.minecraft.client.renderer;

import net.minecraft.util.EnumWorldBlockLayer;

public class RegionRenderCacheBuilder
{
    private static final int LAYER_COUNT = EnumWorldBlockLayer.values().length;
    private final WorldRenderer[] worldRenderers = new WorldRenderer[LAYER_COUNT];

    public WorldRenderer getWorldRendererByLayer(EnumWorldBlockLayer layer)
    {
        int id = layer.ordinal();
        WorldRenderer renderer = this.worldRenderers[id];
        if (renderer == null)
        {
            int initialInts = 131072;
            if (layer == EnumWorldBlockLayer.SOLID)
            {
                initialInts = 2097152;
            }
            else if (layer == EnumWorldBlockLayer.TRANSLUCENT)
            {
                initialInts = 262144;
            }
            renderer = new WorldRenderer(initialInts);
            this.worldRenderers[id] = renderer;
        }
        return renderer;
    }

    public boolean isLayerDrawing(EnumWorldBlockLayer layer)
    {
        WorldRenderer renderer = this.worldRenderers[layer.ordinal()];
        return renderer != null && renderer.isDrawing();
    }
}
