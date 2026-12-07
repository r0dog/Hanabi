package cn.hanabi.features;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/** The integrated server owns the return position and rechecks the terrain before moving the player. */
public final class VoidRescue {
    private Vec3 ground;
    private int dimension;

    static boolean aboveVoid(World world, AxisAlignedBB body) {
        if (!world.isAreaLoaded(new BlockPos(body.minX, 64, body.minZ), new BlockPos(body.maxX, 64, body.maxZ)))
            return false;
        if (body.minY <= 0) return true;
        AxisAlignedBB below = new AxisAlignedBB(body.minX, 0, body.minZ, body.maxX, Math.min(256, body.minY), body.maxZ);
        return world.getCollisionBoxes(below).isEmpty() && !world.isAnyLiquid(below);
    }

    public void tick(EntityPlayerMP player) {
        if (LocalRules.forPlayer(player) == null || Features.current().flatFlight() || !Features.current().actions.voidGuard.isEnabled() || !Features.current().actions.voidGuard.using("guard_rescue")
            || player.isSpectator() || player.capabilities.isFlying || player.isRiding() || !player.isEntityAlive()
            || player.dimension != dimension) {
            ground = null;
            dimension = player.dimension;
            return;
        }
        World world = player.worldObj;
        if (player.onGround && player.posY > 0
            && World.doesBlockHaveSolidTopSurface(
                world, new BlockPos(player.posX, player.posY - .1, player.posZ))) {
            ground = player.getPositionVector();
        } else if (ground != null && (player.posY < 0 || player.fallDistance >= Features.current().actions.voidDistance.get())
            && aboveVoid(world, player.getEntityBoundingBox())) {
            BlockPos below = new BlockPos(ground.xCoord, ground.yCoord - .1, ground.zCoord);
            AxisAlignedBB body = player.getEntityBoundingBox().offset(
                ground.xCoord - player.posX, ground.yCoord - player.posY, ground.zCoord - player.posZ);
            if (world.isBlockLoaded(below) && World.doesBlockHaveSolidTopSurface(world, below)
                && world.getCollidingBoundingBoxes(player, body).isEmpty()) {
                player.fallDistance = 0;
                player.motionX = player.motionY = player.motionZ = 0;
                player.setPositionAndUpdate(ground.xCoord, ground.yCoord, ground.zCoord);
            }
            ground = null;
        }
    }
}
