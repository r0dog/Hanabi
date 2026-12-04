package cn.hanabi.features;

import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

final class ActionRaycast {
    private ActionRaycast() {}

    /** Returns the closest collidable entity strictly before the supplied endpoint. */
    static Entity firstEntity(EntityPlayerSP player, Vec3 eyes, Vec3 end) {
        Vec3 delta = end.subtract(eyes);
        AxisAlignedBB region =
            player.getEntityBoundingBox().addCoord(delta.xCoord, delta.yCoord, delta.zCoord).expand(1, 1, 1);
        double closest = eyes.squareDistanceTo(end);
        Entity first = null;
        for (Entity entity : player.worldObj.getEntitiesWithinAABBExcludingEntity(player, region)) {
            if (!entity.canBeCollidedWith() || entity == player.ridingEntity
                || (entity instanceof EntityPlayer && ((EntityPlayer) entity).isSpectator()))
                continue;
            double border = entity.getCollisionBorderSize();
            AxisAlignedBB box = entity.getEntityBoundingBox().expand(border, border, border);
            MovingObjectPosition hit = box.calculateIntercept(eyes, end);
            if (hit == null && !box.isVecInside(eyes))
                continue;
            double distance = box.isVecInside(eyes) ? 0 : eyes.squareDistanceTo(hit.hitVec);
            if (distance < closest) {
                closest = distance;
                first = entity;
            }
        }
        return first;
    }
}
