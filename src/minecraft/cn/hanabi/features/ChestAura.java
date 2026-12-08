package cn.hanabi.features;

import cn.hanabi.module.Setting;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockEnderChest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryLargeChest;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.IInteractionObject;

final class ChestAura {
    private final Feature feature;
    private final Setting.Slider radius, turn;
    private TileEntity target;
    private boolean aimed;
    private final Setting.Option enderChests;
    // Keys follow the lifetime of the loaded chest. A replacement at the same position is a new target.
    private final Map<TileEntity, Integer> skipUntil = new WeakHashMap<>();
    private TileEntity pending;
    private ContainerChest confirmed;
    private int replyDeadline, nextScan;

    ChestAura(Feature feature) {
        this.feature = feature;
        radius = feature.distance("scan_radius", 1, 5, 4);
        turn = feature.slider("turn_rate", 5, 180, 70);
        enderChests = feature.toggle("include_ender_chests", false);
    }

    void reset() {
        Features features = Features.current();
        if (features != null)
            features.viewRotation.discardPending(ActionRotation.Task.CHEST);
        skipUntil.clear();
        target = null;
        aimed = false;
        pending = null;
        confirmed = null;
        nextScan = 0;
    }

    boolean openedWindow(ContainerChest chest) {
        return chest == confirmed;
    }

    private boolean accepts(TileEntity tile) {
        return tile instanceof TileEntityChest || (enderChests.get() && tile instanceof TileEntityEnderChest);
    }

    private static IInventory inventoryAt(Minecraft mc, TileEntity tile) {
        BlockPos pos = tile.getPos();
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if (block instanceof BlockChest)
            return ((BlockChest)block).getLockableContainer(mc.theWorld, pos);
        return tile instanceof TileEntityEnderChest && !mc.theWorld.getBlockState(pos.up()).getBlock().isNormalCube()
            ? mc.thePlayer.getInventoryEnderChest() : null;
    }

    private void rememberOpened(Minecraft mc, TileEntity tile, IInventory expected, int slots) {
        skipUntil.put(tile, Integer.MAX_VALUE);
        if (slots != 54 || !(expected instanceof InventoryLargeChest)) return;
        InventoryLargeChest doubleChest = (InventoryLargeChest)expected;
        BlockPos pos = tile.getPos();
        for (EnumFacing side : EnumFacing.Plane.HORIZONTAL) {
            TileEntity half = mc.theWorld.getTileEntity(pos.offset(side));
            if (half instanceof TileEntityChest && doubleChest.isPartOfLargeChest((TileEntityChest)half))
                skipUntil.put(half, Integer.MAX_VALUE);
        }
    }

    // Both a manual right-click and an automatic click pass through the normal player controller.
    void clicked(Minecraft mc, BlockPos pos) {
        if (!feature.isEnabled()) return;
        TileEntity tile = mc.theWorld.getTileEntity(pos);
        mc.getHanabi().features().viewRotation.discardPending(ActionRotation.Task.CHEST);
        target = null;
        aimed = false;
        pending = accepts(tile) ? tile : null;
        if (pending != null) {
            replyDeadline = mc.thePlayer.ticksExisted + 30;
            skipUntil.put(pending, replyDeadline + 6);
        }
    }

    void observeWindow(Minecraft mc) {
        if (!feature.isEnabled()) {
            if (target != null || pending != null || confirmed != null || !skipUntil.isEmpty()) reset();
            return;
        }
        if (confirmed != null && mc.thePlayer.openContainer != confirmed) {
            confirmed = null;
            nextScan = mc.thePlayer.ticksExisted + 2;
        }
        if (pending == null) return;
        if (mc.thePlayer.ticksExisted >= replyDeadline || pending.isInvalid()) {
            pending = null;
            return;
        }
        if (!(mc.currentScreen instanceof GuiChest)) return;
        ContainerChest window = (ContainerChest)((GuiChest)mc.currentScreen).inventorySlots;
        IInventory expected = inventoryAt(mc, pending);
        IInventory actual = window.getLowerChestInventory();
        if (window == mc.thePlayer.openContainer && expected != null && expected.getSizeInventory() == actual.getSizeInventory()
            && ((actual instanceof IInteractionObject && "minecraft:chest".equals(((IInteractionObject)actual).getGuiID()))
                || ChestStealer.isChest(actual) || (expected.getSizeInventory() == actual.getSizeInventory()
                    && (expected.getName().equals(actual.getName()) || expected.getDisplayName().getUnformattedText()
                        .equals(actual.getDisplayName().getUnformattedText()))))) {
            confirmed = window;
            rememberOpened(mc, pending, expected, actual.getSizeInventory());
        }
        pending = null;
    }

    private MovingObjectPosition visibleHit(Minecraft mc, TileEntity tile, double reach) {
        BlockPos pos = tile.getPos();
        MovingObjectPosition center = BuildingActions.hit(mc, pos);
        Vec3 eyes = mc.thePlayer.getPositionEyes(1);
        if (center != null && eyes.distanceTo(center.hitVec) <= reach && ActionRaycast.firstEntity(mc.thePlayer, eyes, center.hitVec) == null) return center;
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
        net.minecraft.util.AxisAlignedBB bounds = block.getSelectedBoundingBox(mc.theWorld, pos);
        if (bounds != null) for (EnumFacing side : EnumFacing.values()) {
            MovingObjectPosition hit = Scaffold.visibleFace(mc, pos, side, bounds, eyes, true);
            if (hit != null && eyes.distanceTo(hit.hitVec) <= reach) return hit;
        }
        return null;
    }

    void clickAfterTurning(Minecraft mc) {
        if (!aimed || target == null || !feature.isEnabled() || mc.currentScreen != null || target.isInvalid()
                || mc.thePlayer.isSneaking() || mc.thePlayer.isUsingItem() || mc.thePlayer.isSpectator()
                || !mc.thePlayer.isEntityAlive() || mc.theWorld.getTileEntity(target.getPos()) != target) return;
        aimed = false;
        double reach = Math.min(radius.get(), mc.playerController.getBlockReachDistance());
        MovingObjectPosition hit = mc.thePlayer.rayTrace(reach, 1);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK && target.getPos().equals(hit.getBlockPos())
                && ActionRaycast.firstEntity(mc.thePlayer, mc.thePlayer.getPositionEyes(1), hit.hitVec) == null
                && inventoryAt(mc, target) != null) {
            mc.clickBlockFace(hit);
            target = null;
        }
    }

    boolean tryOpen(Minecraft mc) {
        int tick = mc.thePlayer.ticksExisted;
        if (!feature.isEnabled() || pending != null || mc.thePlayer.isSneaking()
            || mc.gameSettings.keyBindSneak.isKeyDown() || mc.gameSettings.keyBindUseItem.isKeyDown()) return false;
        double range = Math.min(radius.get(), mc.playerController.getBlockReachDistance());
        MovingObjectPosition current = target == null || target.isInvalid() || mc.theWorld.getTileEntity(target.getPos()) != target
            || !accepts(target) || inventoryAt(mc, target) == null ? null : visibleHit(mc, target, range);
        if (current != null) return aim(mc, current);
        mc.getHanabi().features().viewRotation.discardPending(ActionRotation.Task.CHEST);
        target = null;
        aimed = false;
        if (tick < nextScan) return false;
        nextScan = tick + 4;
        Vec3 eyes = mc.thePlayer.getPositionEyes(1);
        double reach = Math.min(radius.get(), mc.playerController.getBlockReachDistance());
        double best = reach * reach;
        MovingObjectPosition closest = null;
        // Remote chunks can contain chest blocks before their client-side tile entities are created.
        BlockPos min = new BlockPos(eyes.xCoord - reach, eyes.yCoord - reach, eyes.zCoord - reach);
        BlockPos max = new BlockPos(eyes.xCoord + reach, eyes.yCoord + reach, eyes.zCoord + reach);
        for (BlockPos cursor : BlockPos.getAllInBoxMutable(min, max)) {
            if (!mc.theWorld.isBlockLoaded(cursor)) continue;
            Block block = mc.theWorld.getBlockState(cursor).getBlock();
            if (!(block instanceof BlockChest) && !(enderChests.get() && block instanceof BlockEnderChest)) continue;
            BlockPos pos = new BlockPos(cursor);
            if (pos.distanceSqToCenter(eyes.xCoord, eyes.yCoord, eyes.zCoord) > (reach + 1) * (reach + 1)
                || !mc.theWorld.getWorldBorder().contains(pos)) continue;
            TileEntity tile = mc.theWorld.getTileEntity(pos);
            if (!accepts(tile) || tile.isInvalid() || skipUntil.getOrDefault(tile, 0) > tick) continue;
            MovingObjectPosition hit = visibleHit(mc, tile, reach);
            if (hit == null) continue;
            double distance = eyes.squareDistanceTo(hit.hitVec);
            if (distance > best || ActionRaycast.firstEntity(mc.thePlayer, eyes, hit.hitVec) != null
                || inventoryAt(mc, tile) == null) continue;
            best = distance;
            closest = hit;
            target = tile;
        }
        return closest != null && aim(mc, closest);
    }

    private boolean aim(Minecraft mc, MovingObjectPosition hit) {
        mc.getHanabi().features().viewRotation.face(mc.thePlayer, hit.hitVec, turn.get().floatValue(), ActionRotation.Task.CHEST);
        aimed = true;
        mc.getHanabi().features().viewRotation.afterMovement(
            ActionRotation.Task.CHEST, hit.hitVec, turn.get().floatValue(), () -> clickAfterTurning(mc));
        mc.getHanabi().features().viewRotation.retainPendingClaim();
        return true;
    }
}
