package cn.hanabi.event;

import java.awt.Rectangle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;

public final class RenderEvents {
    public final EventChannel<HudElement> hudElement = new EventChannel<>();
    public final EventChannel<HudPanels> hudPanels = new EventChannel<>();
    public final EventChannel<ItemRender> item = new EventChannel<>();
    public final EventChannel<Fov> fov = new EventChannel<>();
    public final EventChannel<CameraDistance> cameraDistance = new EventChannel<>();
    public final EventChannel<Lightmap> lightmap = new EventChannel<>();
    public final EventChannel<Scoreboard> scoreboard = new EventChannel<>();
    public final EventChannel<BlockOutline> blockOutline = new EventChannel<>();
    public final EventChannel<HandTransform> handTransform = new EventChannel<>();
    public final EventChannel<EntityTint> entityTint = new EventChannel<>();

    /** Cancelling suppresses the default draw, including when a listener draws a replacement. */
    public static final class HudElement extends CancellableEvent {
        public enum Element { VIGNETTE, PUMPKIN, PORTAL, CROSSHAIR }

        public final Element element;
        public final int x;
        public final int y;

        public HudElement(Element element, int x, int y) {
            this.element = element;
            this.x = x;
            this.y = y;
        }
    }

    public static final class HudPanels {
        public final Minecraft client;
        public final ScaledResolution resolution;
        public final int top;
        public final int bottomLimit;
        public final Rectangle sidebar;

        public HudPanels(Minecraft client, ScaledResolution resolution, int top, int bottomLimit, Rectangle sidebar) {
            this.client = client;
            this.resolution = resolution;
            this.top = top;
            this.bottomLimit = bottomLimit;
            this.sidebar = sidebar;
        }
    }

    public static final class ItemRender extends CancellableEvent {
        public enum View { FIRST_PERSON, THIRD_PERSON }

        public final Minecraft client;
        public final ItemStack stack;
        public final View view;
        public final float partialTicks;
        public final float equippedOffset;

        public ItemRender(Minecraft client, ItemStack stack, View view, float partialTicks, float equippedOffset) {
            this.client = client;
            this.stack = stack;
            this.view = view;
            this.partialTicks = partialTicks;
            this.equippedOffset = equippedOffset;
        }
    }

    public static final class Fov {
        public final float baseValue;
        public final boolean dynamic;
        public final float handMultiplier;
        public float value;

        public Fov(float value, boolean dynamic, float handMultiplier) {
            this.baseValue = value;
            this.value = value * handMultiplier;
            this.dynamic = dynamic;
            this.handMultiplier = handMultiplier;
        }
    }

    public static final class CameraDistance {
        public double value;

        public CameraDistance(double value) {
            this.value = value;
        }
    }

    public static final class Lightmap {
        public int minimumChannel;
    }

    public static final class BlockOutline {
        public final BlockPos block;
        public int argb = 0x66000000;

        public BlockOutline(BlockPos block) {
            this.block = block;
        }
    }

    public static final class HandTransform {
        public float equipProgress;
        public float swingProgress;

        public HandTransform(float equipProgress, float swingProgress) {
            this.equipProgress = equipProgress;
            this.swingProgress = swingProgress;
        }
    }

    public static final class EntityTint {
        public final EntityLivingBase entity;
        public int color;
        public boolean damageFlash;
        public boolean forceOverlay;

        public EntityTint(EntityLivingBase entity, int color, boolean damageFlash) {
            this.entity = entity;
            this.color = color;
            this.damageFlash = damageFlash;
        }
    }

    public static final class Scoreboard {
        public int maxRows = 15;
    }
}
