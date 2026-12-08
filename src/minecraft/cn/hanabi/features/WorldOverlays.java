package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import java.util.*;
import cn.hanabi.ui.ModernClickGui;
import java.awt.Rectangle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.*;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.*;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

public final class WorldOverlays extends FeatureGroup {
    public final Feature esp = add("esp", RENDER).modes("box", "box", "footprint", "corner_frame", "vitals", "glow").tint(0xcc67e4a8);
    public final Feature players = add("playeresp", RENDER).modes("box", "box", "footprint", "corner_frame", "vitals", "glow").tint(0xff60bfff);
    public final Feature targetEsp = add("targetesp", RENDER).modes("sigma_ring", "box", "sigma_ring", "nurik", "orrery", "seismic").tint(0xff74dcff);
    private final EntityIndicators.BoxStyle espBox = new EntityIndicators.BoxStyle(esp, 0x3467e4a8, false);
    private final EntityIndicators.BoxStyle playerBox = new EntityIndicators.BoxStyle(players, 0x3460bfff, false);
    private final EntityIndicators.BoxStyle targetBox = new EntityIndicators.BoxStyle(targetEsp, 0x4074dcff, true);
    public final Feature items = add("itemesp", RENDER).modes("box", "box", "footprint").tint(0xfff4ce69);
    public final Feature names = add("nametags", RENDER).modes("health", "health", "distance_label", "both");
    final cn.hanabi.module.Setting.Mode nameStyle = names.choice("name_style", "classic_tag", "classic_tag", "dual_gauge", "health_glass", "team_badge");
    public final Feature tracers =
        add("tracers", RENDER).modes("center", "center", "feet", "head").tint(0x9979dfff);
    public final Feature chests = add("chestesp", WORLD).modes("box", "box", "footprint").tint(0xffe9ae68);
    public final Feature blocks =
        add("blockesp", WORLD).modes("box", "box", "footprint").items("minecraft:diamond_ore").tint(0xff52ddff);
    public final Feature holes = add("holeesp", WORLD).modes("box", "box", "footprint").tint(0xff99e389);
    public final Feature trail = add("breadcrumbs", RENDER).range("samples", 20, 400, 100).tint(0xff68d5ff);
    public final Feature waypoint = add("waypoints", WORLD).text("coordinates", "").tint(0xffffbf66);
    public final Feature radar =
        add("radar", RENDER).modes("north_up", "north_up", "heading_up").range("radius", 8, 96, 32);
    public final Feature trajectory =
        add("trajectory", RENDER).modes("path", "path", "impact", "path_impact").tint(0xffa6f6ce);
    private final cn.hanabi.module.Setting.Slider blockRadius = blocks.slider("scan_radius", 2, 16, 8);
    private final cn.hanabi.module.Setting.Slider holeRadius = holes.slider("scan_radius", 2, 16, 8);
    private final cn.hanabi.module.Setting.Slider chestRadius = chests.slider("radius", 8, 128, 96);
    private final cn.hanabi.module.Setting.Slider traceRadius = tracers.slider("radius", 8, 96, 96);
    private final cn.hanabi.module.Setting.Slider trailSpacing = trail.slider("sample_spacing", 1, 30, 3);
    private final cn.hanabi.module.Setting.Slider radarSize = radar.slider("radar_size", 16, 72, 32);
    private final cn.hanabi.module.Setting.Slider steps = trajectory.slider("prediction_ticks", 16, 200, 160);
    private final cn.hanabi.module.Setting.Option groundMark = waypoint.toggle("world_marker", true);
    private final cn.hanabi.module.Setting.Option distanceLabel = waypoint.toggle("distance_label", true);
    private final ProjectedNames projectedNames = new ProjectedNames();
    private final cn.hanabi.module.Setting.Option espStands = esp.toggle("show_armor_stands", false);
    private final Deque<Vec3> path = new ArrayDeque<>();
    private final List<BlockPos> markedBlocks = new ArrayList<>(), shelters = new ArrayList<>();
    private Iterator<BlockPos> scan;
    private BlockPos scanOrigin;
    private final List<BlockPos> nextBlocks = new ArrayList<>(), nextShelters = new ArrayList<>();
    private int scanBlocks, scanHoles, nextScanTick;
    private String worldKey;
    private List<BlockPos> saved = new ArrayList<>();

    void reset() {
        projectedNames.clear();
        path.clear();
        markedBlocks.clear();
        shelters.clear();
        scan = null;
        nextBlocks.clear(); nextShelters.clear(); nextScanTick = 0;
        worldKey = null;
        saved.clear();
    }

    static boolean shelter(World world, BlockPos pos) {
        if (!world.isAirBlock(pos) || !world.isAirBlock(pos.up())
            || !World.doesBlockHaveSolidTopSurface(world, pos.down()))
            return false;
        for (EnumFacing side : EnumFacing.Plane.HORIZONTAL) {
            if (!world.getBlockState(pos.offset(side)).getBlock().getMaterial().isSolid())
                return false;
        }
        return true;
    }

    void tick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        updateWaypoints(mc);
        if (trail.isEnabled()) {
            Vec3 point = p.getPositionVector();
            if (path.isEmpty() || point.squareDistanceTo(path.peekLast()) > Math.pow(trailSpacing.get() / 10.0, 2))
                path.add(point);
            while (path.size() > trail.value())
                path.removeFirst();
        } else
            path.clear();
        int b = blocks.isEnabled() ? blockRadius.get().intValue() : 0;
        int h = holes.isEnabled() ? holeRadius.get().intValue() : 0;
        if (b == 0 && h == 0) {
            scan = null; nextScanTick = 0; return;
        }
        if (b != scanBlocks || h != scanHoles || (scan == null && p.ticksExisted >= nextScanTick)) {
            scanBlocks = b; scanHoles = h;
            scanOrigin = new BlockPos(p);
            int r = Math.max(b, h);
            scan = BlockPos.getAllInBox(scanOrigin.add(-r,-4,-r), scanOrigin.add(r,4,r)).iterator();
            nextBlocks.clear(); nextShelters.clear();
            nextScanTick = p.ticksExisted + 12;
        }
        if (scan == null) return;
        for (int i = 0; i < 900 && scan.hasNext(); i++) {
            BlockPos pos = scan.next();
            if (!mc.theWorld.isBlockLoaded(pos)) continue;
            int distance = Math.max(Math.abs(pos.getX()-scanOrigin.getX()), Math.abs(pos.getZ()-scanOrigin.getZ()));
            if (b > 0 && distance <= b && blocks.matchesBlock(mc.theWorld.getBlockState(pos))) nextBlocks.add(pos);
            if (h > 0 && distance <= h && shelter(mc.theWorld,pos)) nextShelters.add(pos);
        }
        if (!scan.hasNext()) {
            markedBlocks.clear(); markedBlocks.addAll(nextBlocks);
            shelters.clear(); shelters.addAll(nextShelters);
            scan = null;
        }
    }

    private void updateWaypoints(Minecraft mc) {
        boolean mark = mc.gameSettings.hanabiMarkWaypoint.isPressed();
        if (!waypoint.isEnabled())
            return;
        if (worldKey == null) {
            String world = mc.getIntegratedServer() != null ? "local/" + mc.getIntegratedServer().getFolderName()
                : mc.getCurrentServerData() != null         ? "server/" + mc.getCurrentServerData().serverIP
                                                            : null;
            if (world == null)
                return;
            worldKey = world + "/" + mc.thePlayer.dimension;
            saved = mc.getHanabi().config().waypoints(worldKey);
        }
        if (!mark || mc.currentScreen != null)
            return;
        BlockPos point = mc.thePlayer.getPosition();
        if (!saved.remove(point))
            saved.add(point);
        mc.getHanabi().config().saveWaypoints(worldKey, saved);
    }

    public void draw(Minecraft mc, float partial) {
        if (names.isEnabled()) projectedNames.project(mc, partial, this);
        else projectedNames.clear();
        if (!(esp.isEnabled() || players.isEnabled() || items.isEnabled() || tracers.isEnabled()
                || chests.isEnabled() || blocks.isEnabled() || holes.isEnabled() || trail.isEnabled()
                || waypoint.isEnabled() || trajectory.isEnabled() || targetEsp.isEnabled()))
            return;
        paint(mc, partial);
        // what is set to glow is drawn once more, into the layer that is blurred and added over the picture
        if (mc.getHanabi().features().effects.overlaysGlow(mc)) {
            boolean any = false;
            for (Feature feature : new Feature[]{esp, players, targetEsp, items, tracers, chests, blocks, holes, trail, waypoint, trajectory})
                any |= feature.isEnabled() && glows(feature);
            if (any) {
                glowing = true;
                try {
                    cn.hanabi.ui.WorldFx.glow(mc, () -> paint(mc, partial));
                } finally {
                    glowing = false;
                }
            }
        }
    }

    private boolean glowing;

    private static boolean glows(Feature feature) {
        return feature.color != null && feature.color.get().glow;
    }

    /** True when a feature is to be drawn in this pass: all that are on, or in the glow pass those set to glow. */
    private boolean on(Feature feature) {
        return feature.isEnabled() && (!glowing || glows(feature));
    }

    private void paint(Minecraft mc, float partial) {
        RenderManager camera = mc.getRenderManager();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
            | GL11.GL_LINE_BIT | GL11.GL_POINT_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(-camera.viewerPosX, -camera.viewerPosY, -camera.viewerPosZ);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
            GL11.glLineWidth(1.5f);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            if (on(esp) || on(players) || on(items) || on(tracers)) {
                Vec3 start = mc.getRenderViewEntity().getPositionEyes(partial).add(
                    mc.getHanabi().features().viewRotation.active()
                        ? ActionRotation.direction(
                              DisplayFeatures.cameraYaw(mc.thePlayer, mc.thePlayer.rotationYaw),
                              DisplayFeatures.cameraPitch(mc.thePlayer, mc.thePlayer.rotationPitch))
                        : mc.getRenderViewEntity().getLook(partial));
                for (Entity entity : mc.theWorld.loadedEntityList) {
                    if (entity == mc.thePlayer || entity.isDead
                        || mc.thePlayer.getDistanceSqToEntity(entity) > 96 * 96)
                        continue;
                    Feature mark = entity instanceof EntityPlayer && on(players) ? players
                        : entity instanceof EntityLivingBase                             ? esp
                        : entity instanceof EntityItem                                   ? items
                                                                                         : null;
                    Vec3 pos = new Vec3(entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partial,
                        entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partial,
                        entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partial);
                    if (mark != null && on(mark) && (!(entity instanceof EntityArmorStand) || espStands.get())) {
                        AxisAlignedBB bounds = entity.getEntityBoundingBox().offset(
                            pos.xCoord - entity.posX, pos.yCoord - entity.posY, pos.zCoord - entity.posZ);
                        if (mark == items || mark.using("footprint")) box(bounds, mark);
                        else if (mark.using("glow") && cn.hanabi.ui.WorldFx.available(mc)) {
                            // a line of light round the entity itself; the glow pass has nothing to add to it
                            if (!glowing) cn.hanabi.ui.WorldFx.outline(entity, mark.argb());
                        } else EntityIndicators.entity(mark, mark == players ? playerBox : espBox, bounds,
                            (EntityLivingBase)entity, camera.playerViewY);
                    }
                    if (on(tracers) && entity instanceof EntityLivingBase
                        && mc.thePlayer.getDistanceSqToEntity(entity) <= traceRadius.get() * traceRadius.get()) {
                        tint(tracers);
                        GL11.glBegin(GL11.GL_LINES);
                        vertex(start);
                        vertex(pos.addVector(0,
                            tracers.using("head")       ? entity.getEyeHeight()
                                : tracers.using("feet") ? 0
                                                        : entity.height * .5,
                            0));
                        GL11.glEnd();
                    }
                }
            }
            if (on(chests))
                for (TileEntity tile : mc.theWorld.loadedTileEntityList)
                    if ((tile instanceof IInventory || tile instanceof TileEntityEnderChest)
                        && tile.getPos().distanceSq(mc.thePlayer.getPosition())
                            < chestRadius.get() * chestRadius.get())
                        box(tile.getPos(), chests);
            if (on(blocks))
                for (BlockPos pos : markedBlocks)
                    box(pos, blocks);
            if (on(holes))
                for (BlockPos pos : shelters)
                    box(pos, holes);
            if (on(trail)) {
                tint(trail);
                GL11.glBegin(GL11.GL_LINE_STRIP);
                for (Vec3 p : path)
                    vertex(p);
                GL11.glEnd();
            }
            BlockPos point = on(waypoint) && groundMark.get() ? waypoint(mc) : null;
            if (point != null)
                box(point, waypoint);
            if (on(waypoint) && groundMark.get())
                for (BlockPos mark : saved)
                    box(mark, waypoint);
            if (on(trajectory))
                drawTrajectory(mc, partial);
            if (on(targetEsp)) {
                EntityLivingBase target = mc.getHanabi().features().actions.combatTarget();
                if (target != null && target.worldObj == mc.theWorld && !target.isDead)
                    EntityIndicators.target(targetEsp, targetBox, target, partial, camera);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void drawTrajectory(Minecraft mc, float partial) {
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null)
            return;
        Item item = held.getItem();
        boolean bow = item == Items.bow;
        boolean potion = item == Items.potionitem && net.minecraft.item.ItemPotion.isSplash(held.getMetadata());
        boolean experience = item == Items.experience_bottle;
        if (!(bow || potion || experience || item == Items.snowball || item == Items.egg || item == Items.ender_pearl))
            return;
        double speed = potion ? .5 : experience ? .7 : 1.5;
        if (bow) {
            if (!mc.thePlayer.isUsingItem())
                return;
            float charge = mc.thePlayer.getItemInUseDuration() / 20f;
            speed = Math.min(1, (charge * charge + charge * 2) / 3) * 3;
            if (speed < .3) return;
        }
        Vec3 pos = mc.thePlayer.getPositionEyes(partial);
        double yaw = Math.toRadians(mc.thePlayer.rotationYaw), pitch = Math.toRadians(mc.thePlayer.rotationPitch);
        pos = pos.addVector(-Math.cos(yaw) * .16, -.1, -Math.sin(yaw) * .16);
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch - (potion || experience ? Math.PI / 9 : 0)),
            Math.cos(yaw) * Math.cos(pitch))
                       .normalize();
        double dx = dir.xCoord * speed, dy = dir.yCoord * speed, dz = dir.zCoord * speed;
        tint(trajectory);
        boolean line = !trajectory.using("impact");
        Vec3 impact = null;
        if (line) {
            GL11.glBegin(GL11.GL_LINE_STRIP);
            vertex(pos);
        }
        for (int i = 0; i < steps.get().intValue() && pos.yCoord > 0; i++) {
            Vec3 next = pos.addVector(dx, dy, dz);
            MovingObjectPosition hit = projectileHit(mc, pos, next);
            if (hit != null) {
                impact = hit.hitVec;
                if (line)
                    vertex(impact);
                break;
            }
            if (line)
                vertex(next);
            pos = next;
            double drag = mc.theWorld.getBlockState(new BlockPos(pos)).getBlock().getMaterial()
                    == net.minecraft.block.material.Material.water
                ? (bow ? .6 : .8)
                : .99;
            dx *= drag;
            dz *= drag;
            dy = dy * drag - (experience ? .07 : bow || potion ? .05 : .03);
        }
        if (line)
            GL11.glEnd();
        if (impact != null && !trajectory.using("path")) {
            double x = impact.xCoord, y = impact.yCoord, z = impact.zCoord;
            box(new AxisAlignedBB(x - .13, y - .05, z - .13, x + .13, y + .05, z + .13), trajectory);
        }
    }

    static MovingObjectPosition projectileHit(Minecraft mc, Vec3 start, Vec3 end) {
        MovingObjectPosition closest = mc.theWorld.rayTraceBlocks(start, end, false, true, false);
        Vec3 limit = closest == null ? end : closest.hitVec;
        AxisAlignedBB path = new AxisAlignedBB(start.xCoord, start.yCoord, start.zCoord,
                limit.xCoord, limit.yCoord, limit.zCoord).expand(.3, .3, .3);
        double distance = start.squareDistanceTo(limit);
        for (Entity entity : mc.theWorld.getEntitiesWithinAABBExcludingEntity(mc.thePlayer, path)) {
            if (!entity.canBeCollidedWith() || entity instanceof EntityPlayer && ((EntityPlayer)entity).isSpectator()) continue;
            AxisAlignedBB bounds = entity.getEntityBoundingBox().expand(.3, .3, .3);
            MovingObjectPosition intercept = bounds.calculateIntercept(start, limit);
            Vec3 point = bounds.isVecInside(start) ? start : intercept == null ? null : intercept.hitVec;
            if (point != null && start.squareDistanceTo(point) < distance) {
                closest = new MovingObjectPosition(entity, point);
                distance = start.squareDistanceTo(point);
            }
        }
        return closest;
    }

    public String nameSuffix(EntityLivingBase entity, double distanceSquared) {
        String hp = Math.round(entity.getHealth()) + " HP";
        String dist = Math.round(Math.sqrt(distanceSquared)) + " m";
        if (names.using("both"))
            return hp + "  " + dist;
        return names.using("health") ? hp : dist;
    }

    static void box(BlockPos pos, Feature feature) {
        box(new AxisAlignedBB(pos, pos.add(1, 1, 1)), feature);
    }
    private static void box(AxisAlignedBB bounds, Feature feature) {
        tint(feature);
        if (feature.mode != null && feature.using("footprint"))
            bounds = new AxisAlignedBB(
                bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.minY + .025, bounds.maxZ);
        RenderGlobal.drawSelectionBoundingBox(bounds.expand(.005, .005, .005));
    }
    private static void tint(Feature feature) {
        int c = feature.argb();
        GL11.glColor4f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
    }
    private static void vertex(Vec3 p) {
        GL11.glVertex3d(p.xCoord, p.yCoord, p.zCoord);
    }

    private BlockPos waypoint(Minecraft mc) {
        String[] coords = waypoint.text.get().trim().split("[ ,]+");
        try {
            if (coords.length == 3)
                return new BlockPos(
                    Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    public void hud(Minecraft mc) {
        if (names.isEnabled()) projectedNames.draw(mc);
        if (!ModernClickGui.editingHud(mc)) drawWidgets(mc,false);
    }

    public void drawWidgets(Minecraft mc, boolean preview) {
        if (preview || (waypoint.isEnabled() && distanceLabel.get())) {
            BlockPos p = waypoint(mc);
            BlockPos here = mc.thePlayer.getPosition();
            for (BlockPos mark : saved)
                if (p == null || mark.distanceSq(here) < p.distanceSq(here))
                    p = mark;
            if (p != null && !preview && cn.hanabi.ui.GlassHud.active(mc)) {
                cn.hanabi.ui.GlassHud.waypoint(p.getX() + " " + p.getY() + " " + p.getZ(),
                        Math.round(Math.sqrt(p.distanceSq(here))) + " m", waypoint.argb());
            } else if (p != null || preview) {
                String label = p == null ? net.minecraft.client.resources.I18n.format("hanabi.modern.waypoint")
                        : "◆ " + p.getX() + " " + p.getY() + " " + p.getZ() + "   "
                                + Math.round(Math.sqrt(p.distanceSq(here))) + " m";
                int left=mc.getHanabi().hud.isEnabled()?mc.getHanabi().hud.brandRight()+5:6;
                Rectangle bounds=ModernClickGui.anchor(mc,ModernClickGui.Part.WAYPOINT,left,32,
                        mc.fontRendererObj.getStringWidth(label)+2,mc.fontRendererObj.FONT_HEIGHT+2);
                mc.fontRendererObj.drawStringWithShadow(label,bounds.x,bounds.y,waypoint.argb());
            }
        }
        if (!preview && !radar.isEnabled()) return;
        int r = radarSize.get().intValue();
        if (!preview && cn.hanabi.ui.GlassHud.active(mc)) {
            double turn = radar.using("heading_up")
                ? Math.toRadians(180 - DisplayFeatures.cameraYaw(mc.thePlayer, mc.thePlayer.rotationYaw))
                : 0;
            float[] dots = new float[mc.theWorld.loadedEntityList.size() * 3];
            int count = 0;
            for (Entity entity : mc.theWorld.loadedEntityList) {
                if (entity == mc.thePlayer || !(entity instanceof EntityLivingBase)) continue;
                double dx = (entity.posX - mc.thePlayer.posX) / radar.value(), dz = (entity.posZ - mc.thePlayer.posZ) / radar.value();
                double rx = dx * Math.cos(turn) - dz * Math.sin(turn), rz = dx * Math.sin(turn) + dz * Math.cos(turn);
                if (Math.abs(rx) >= 1 || Math.abs(rz) >= 1) continue;
                dots[count * 3] = (float) rx;
                dots[count * 3 + 1] = (float) rz;
                dots[count * 3 + 2] = entity instanceof EntityPlayer ? 1 : 0;
                count++;
            }
            cn.hanabi.ui.GlassHud.radar(r, dots, count);
            return;
        }
        Rectangle bounds=ModernClickGui.anchor(mc,ModernClickGui.Part.RADAR,10,54,2*r+1,2*r+1);
        int x=bounds.x+r,y=bounds.y+r;
        double angle = radar.using("heading_up")
            ? Math.toRadians(180 - DisplayFeatures.cameraYaw(mc.thePlayer, mc.thePlayer.rotationYaw))
            : 0;
        Gui.drawRect(x - r, y - r, x + r + 1, y + r + 1, 0x990c131c);
        Gui.drawRect(x - r, y, x + r, y + 1, 0x406cdfff);
        Gui.drawRect(x, y - r, x + 1, y + r, 0x406cdfff);
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (entity == mc.thePlayer || !(entity instanceof EntityLivingBase))
                continue;
            double dx = (entity.posX - mc.thePlayer.posX) * r / radar.value(),
                   dz = (entity.posZ - mc.thePlayer.posZ) * r / radar.value();
            double rx = dx * Math.cos(angle) - dz * Math.sin(angle);
            dz = dx * Math.sin(angle) + dz * Math.cos(angle);
            dx = rx;
            if (Math.abs(dx) >= r || Math.abs(dz) >= r)
                continue;
            int px = x + (int) dx, py = y + (int) dz;
            Gui.drawRect(px - 1, py - 1, px + 2, py + 2, entity instanceof EntityPlayer ? 0xff61ceff : 0xffffc472);
        }
        Gui.drawRect(x - 1, y - 1, x + 2, y + 2, -1);
    }
}
