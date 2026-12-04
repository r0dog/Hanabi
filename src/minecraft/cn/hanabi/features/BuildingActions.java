package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.item.EntityEnderCrystal;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.*;
import net.minecraft.util.*;

public final class BuildingActions extends FeatureGroup {
    public final Feature scaffold = add("scaffold", WORLD).modes("lead", "lead", "underfoot", "extend", "telly");
    public final Feature breaker =
        add("breaker", WORLD).modes("scan", "scan", "crosshair_target").items("minecraft:bed");
    public final Feature crystal = add("autocrystal", COMBAT)
                                       .modes("both", "both", "place_only", "break_only")
                                       .text("item_name", "End Crystal");
    public final Feature surround = add("surround", WORLD).modes("ring", "ring", "double_ring");
    public final Feature fill = add("holefill", WORLD).range("scan_radius", 1, 4, 3);
    public final Feature farm = add("autofarm", WORLD).modes("harvest_plant", "harvest_plant", "harvest_only");
    private final Scaffold bridge = new Scaffold(scaffold);
    private final cn.hanabi.module.Setting.Slider farmRadius = farm.slider("scan_radius", 1, 4, 3);
    private final cn.hanabi.module.Setting.Slider breakRadius =
        breaker.sliderWhen("scan_radius", 1, 4, 3, () -> breaker.using("scan"));
    private BlockPos mining, crop;
    private Item seed;
    private boolean harvesting;
    private int cooldown;

    void stopMining(Minecraft mc) {
        if (mining != null) {
            mc.playerController.resetBlockRemoving();
            mining = null;
        }
    }

    public boolean isMining() {
        return mining != null;
    }

    boolean guardsEdge() {
        return bridge.guardEdge();
    }

    boolean bridge(Minecraft mc, ActionRotation rotation) {
        return bridge.tick(mc, rotation);
    }

    float bridgeInput(Minecraft mc, MovementInput input, float sprintIntent) {
        return bridge.input(mc.thePlayer, input, sprintIntent);
    }

    void cancelJump() {
        bridge.cancelJump();
    }

    void reset() {
        bridge.reset();
        mining = null;
        crop = null;
        seed = null;
        harvesting = false;
        cooldown = 0;
    }

    void tick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        boolean available = mc.currentScreen == null && p.isEntityAlive() && !p.isUsingItem()
            && !mc.playerController.isSpectator() && !mc.getHanabi().features().display.freecam.isEnabled();
        boolean digging = breaker.isEnabled() || farm.isEnabled();
        if (!available || !digging || mc.gameSettings.keyBindAttack.isKeyDown()
            || (harvesting && !farm.isEnabled())) {
            stopMining(mc);
            if (!available || mc.gameSettings.keyBindAttack.isKeyDown())
                return;
        }
        if (!farm.isEnabled() || farm.using("harvest_only"))
            crop = null;
        if (!digging && !(crystal.isEnabled() || surround.isEnabled() || fill.isEnabled()))
            return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        BlockPos base = new BlockPos(p.posX, p.getEntityBoundingBox().minY, p.posZ);
        if (crop != null && mc.theWorld.isAirBlock(crop)) {
            int seeds = slot(p, seed);
            if (seeds >= 0 && placeOn(mc, seeds, crop.down(), EnumFacing.UP)) {
                crop = null;
                cooldown = 3;
                return;
            }
            if (crop.distanceSq(base) > 25 || seeds < 0)
                crop = null;
        }
        if (digging && mine(mc, base))
            return;
        if (crystal.isEnabled() && useCrystal(mc)) {
            cooldown = 8;
            return;
        }
        int slot = p.inventory.currentItem;
        if (p.getHeldItem() == null || !(p.getHeldItem().getItem() instanceof ItemBlock))
            return;
        for (EnumFacing f : EnumFacing.Plane.HORIZONTAL) {
            BlockPos pos = base.offset(f);
            if (surround.isEnabled()
                && (place(mc, slot, pos) || (surround.using("double_ring") && place(mc, slot, pos.up())))) {
                cooldown = 3;
                return;
            }
        }
        if (fill.isEnabled())
            for (BlockPos pos : BlockPos.getAllInBox(
                     base.add(-fill.value(), -1, -fill.value()), base.add(fill.value(), 0, fill.value()))) {
                if (!pos.equals(base) && WorldOverlays.shelter(mc.theWorld, pos) && place(mc, slot, pos)) {
                    cooldown = 3;
                    return;
                }
            }
    }

    private boolean useCrystal(Minecraft mc) {
        // Only use the ordinary interaction on a visible crystal or an exposed base.
        MovingObjectPosition looked = mc.objectMouseOver;
        if (!crystal.using("place_only") && looked != null && looked.entityHit instanceof EntityEnderCrystal
            && looked.entityHit.isEntityAlive() && mc.thePlayer.getDistanceSqToEntity(looked.entityHit) <= 9
            && mc.thePlayer.canEntityBeSeen(looked.entityHit)) {
            mc.playerController.attackEntity(mc.thePlayer, looked.entityHit);
            mc.thePlayer.swingItem();
            return true;
        }
        ItemStack held = mc.thePlayer.getHeldItem();
        if (crystal.using("break_only") || held == null
            || !held.getDisplayName().equalsIgnoreCase(crystal.text.get()) || looked == null
            || looked.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK || looked.sideHit != EnumFacing.UP)
            return false;
        BlockPos pos = looked.getBlockPos();
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if ((block != Blocks.obsidian && block != Blocks.bedrock) || !mc.theWorld.isAirBlock(pos.up())
            || !mc.theWorld.isAirBlock(pos.up(2)))
            return false;
        AxisAlignedBB space = new AxisAlignedBB(pos.up(), pos.add(1, 3, 1));
        return mc.theWorld.getEntitiesWithinAABBExcludingEntity(null, space).isEmpty()
            && placeOn(mc, mc.thePlayer.inventory.currentItem, pos, EnumFacing.UP);
    }

    private boolean mine(Minecraft mc, BlockPos base) {
        if (mining != null && !wanted(mc, mining)) {
            mc.playerController.resetBlockRemoving();
            mining = null;
        }
        if (mining == null) {
            double best = Double.MAX_VALUE;
            int radius = Math.max(farm.isEnabled() ? farmRadius.get().intValue() : 0,
                breaker.isEnabled() ? (breaker.using("scan") ? breakRadius.get().intValue() : 5) : 0);
            for (BlockPos pos :
                BlockPos.getAllInBox(base.add(-radius, -radius, -radius), base.add(radius, radius, radius))) {
                double d = pos.distanceSq(base);
                if (d < best && wanted(mc, pos) && hit(mc, pos) != null) {
                    best = d;
                    mining = pos;
                }
            }
        }
        if (mining == null)
            return false;
        MovingObjectPosition hit = hit(mc, mining);
        if (hit == null) {
            mc.playerController.resetBlockRemoving();
            mining = null;
            return false;
        }
        Block block = mc.theWorld.getBlockState(mining).getBlock();
        harvesting = block instanceof BlockCrops && farm.isEnabled();
        if (harvesting && farm.using("harvest_plant")) {
            crop = mining;
            seed = block == Blocks.carrots ? Items.carrot
                : block == Blocks.potatoes ? Items.potato
                                           : Items.wheat_seeds;
        }
        mc.playerController.onPlayerDamageBlock(mining, hit.sideHit);
        mc.thePlayer.swingItem();
        return true;
    }
    private boolean wanted(Minecraft mc, BlockPos pos) {
        IBlockState state = mc.theWorld.getBlockState(pos);
        Block block = state.getBlock();
        if (block == Blocks.air || block.getBlockHardness(mc.theWorld, pos) < 0)
            return false;
        BlockPos origin = new BlockPos(mc.thePlayer);
        int radius = Math.max(Math.abs(pos.getX() - origin.getX()),
            Math.max(Math.abs(pos.getY() - origin.getY()), Math.abs(pos.getZ() - origin.getZ())));
        boolean inBreakerRange = breaker.using("crosshair_target")
            ? mc.objectMouseOver != null && pos.equals(mc.objectMouseOver.getBlockPos())
            : radius <= breakRadius.get();
        return (farm.isEnabled() && radius <= farmRadius.get() && block instanceof BlockCrops
                   && state.getValue(BlockCrops.AGE) == 7)
            || (breaker.isEnabled() && inBreakerRange && breaker.matchesBlock(state));
    }

    private static MovingObjectPosition hit(Minecraft mc, BlockPos pos) {
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
        AxisAlignedBB bounds = block.getSelectedBoundingBox(mc.theWorld, pos);
        if (bounds == null)
            return null;
        Vec3 start = mc.thePlayer.getPositionEyes(1);
        Vec3 end = new Vec3(
            (bounds.minX + bounds.maxX) / 2, (bounds.minY + bounds.maxY) / 2, (bounds.minZ + bounds.maxZ) / 2);
        MovingObjectPosition h = mc.theWorld.rayTraceBlocks(start, end, false, false, false);
        double range = mc.playerController.getBlockReachDistance();
        return h != null && pos.equals(h.getBlockPos()) && start.squareDistanceTo(h.hitVec) <= range * range
            ? h
            : null;
    }
    private static boolean place(Minecraft mc, int slot, BlockPos pos) {
        if (!mc.theWorld.getBlockState(pos).getBlock().isReplaceable(mc.theWorld, pos))
            return false;
        for (EnumFacing side : EnumFacing.values()) {
            BlockPos support = pos.offset(side);
            if (mc.theWorld.getBlockState(support).getBlock().getMaterial().isSolid()
                && placeOn(mc, slot, support, side.getOpposite()))
                return true;
        }
        return false;
    }
    private static boolean placeOn(Minecraft mc, int slot, BlockPos support, EnumFacing face) {
        Vec3 start = mc.thePlayer.getPositionEyes(1);
        Block block = mc.theWorld.getBlockState(support).getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, support);
        AxisAlignedBB bounds = block.getSelectedBoundingBox(mc.theWorld, support);
        if (bounds == null)
            return false;
        Vec3 end =
            new Vec3((bounds.minX + bounds.maxX) / 2 + (bounds.maxX - bounds.minX) * .499 * face.getFrontOffsetX(),
                (bounds.minY + bounds.maxY) / 2 + (bounds.maxY - bounds.minY) * .499 * face.getFrontOffsetY(),
                (bounds.minZ + bounds.maxZ) / 2 + (bounds.maxZ - bounds.minZ) * .499 * face.getFrontOffsetZ());
        double reach = mc.playerController.getBlockReachDistance();
        if (start.squareDistanceTo(end) > reach * reach)
            return false;
        MovingObjectPosition h = mc.theWorld.rayTraceBlocks(start, end, false, true, false);
        if (h == null || !support.equals(h.getBlockPos()) || face != h.sideHit)
            return false;
        return useFace(mc, slot, h);
    }

    static boolean useFace(Minecraft mc, int slot, MovingObjectPosition h) {
        return useFace(mc, slot, h, false);
    }

    /**
     * Places against the given face. When {@code keepSlot} is set the material slot stays selected so the caller can
     * restore it on a later tick; otherwise the previous slot is restored immediately.
     */
    static boolean useFace(Minecraft mc, int slot, MovingObjectPosition h, boolean keepSlot) {
        int original = mc.thePlayer.inventory.currentItem;
        mc.thePlayer.inventory.currentItem = slot;
        try {
            boolean placed = mc.playerController.onPlayerRightClick(
                mc.thePlayer, mc.theWorld, mc.thePlayer.getHeldItem(), h.getBlockPos(), h.sideHit, h.hitVec);
            if (placed) {
                mc.thePlayer.swingItem();
                ItemStack used = mc.thePlayer.getHeldItem();
                if (used != null && used.stackSize <= 0)
                    mc.thePlayer.inventory.setInventorySlotContents(slot, null);
            }
            return placed;
        } finally {
            // Restoring right after a placement puts C09 in the same window as C08; a later tick separates them by
            // the movement packet, which is what vanilla's held-item changes always are.
            if (!keepSlot) {
                mc.thePlayer.inventory.currentItem = original;
                mc.playerController.syncCurrentPlayItem();
            }
        }
    }
    private static int slot(EntityPlayer p, Item item) {
        for (int i = 0; i < 9; i++)
            if (p.inventory.getStackInSlot(i) != null && p.inventory.getStackInSlot(i).getItem() == item)
                return i;
        return -1;
    }
}
