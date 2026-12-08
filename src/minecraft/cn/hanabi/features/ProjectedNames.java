package cn.hanabi.features;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

/** Project during the world pass, before Minecraft replaces the camera matrices for the HUD. */
public final class ProjectedNames {
    private final List<Label> labels = new ArrayList<>();
    private World frameWorld;

    private static final class Label {
        final String text;
        final EntityLivingBase entity;
        final float x, y, depth;
        Label(EntityLivingBase entity, String text, float x, float y, float depth) {
            this.entity = entity;
            this.text = text; this.x = x; this.y = y; this.depth = depth;
        }
    }

    public static boolean replaces(Minecraft mc, EntityLivingBase entity) {
        Entity view = mc.getRenderViewEntity();
        if (view == null || entity == view || entity == mc.thePlayer || entity.isInvisible() || entity.isDead
                || mc.gameSettings.hideGUI || mc.gameSettings.showDebugInfo) return false;
        int range = entity.isSneaking() ? 32 : 64;
        return view.getDistanceSqToEntity(entity) < range * range;
    }

    void clear() { labels.clear(); frameWorld = null; }

    private static float transform(FloatBuffer matrix, int row, float x, float y, float z, float w) {
        return matrix.get(row)*x + matrix.get(row+4)*y + matrix.get(row+8)*z + matrix.get(row+12)*w;
    }

    void project(Minecraft mc, float partial, WorldOverlays overlays) {
        labels.clear();
        frameWorld = mc.theWorld;
        RenderManager camera = mc.getRenderManager();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer model = stack.mallocFloat(16), projection = stack.mallocFloat(16);
            IntBuffer viewport = stack.mallocInt(4);
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, model);
            GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, projection);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            for (Entity e : mc.theWorld.loadedEntityList) {
                if (!(e instanceof EntityLivingBase) || !replaces(mc,(EntityLivingBase)e)) continue;
                float x = (float)(e.lastTickPosX+(e.posX-e.lastTickPosX)*partial-camera.viewerPosX);
                float y = (float)(e.lastTickPosY+(e.posY-e.lastTickPosY)*partial-camera.viewerPosY+e.height+.35);
                float z = (float)(e.lastTickPosZ+(e.posZ-e.lastTickPosZ)*partial-camera.viewerPosZ);
                float ex=transform(model,0,x,y,z,1), ey=transform(model,1,x,y,z,1);
                float ez=transform(model,2,x,y,z,1), ew=transform(model,3,x,y,z,1);
                float w=transform(projection,3,ex,ey,ez,ew);
                if (w<=0) continue;
                float nx=transform(projection,0,ex,ey,ez,ew)/w, ny=transform(projection,1,ex,ey,ez,ew)/w;
                float nz=transform(projection,2,ex,ey,ez,ew)/w;
                if (Math.abs(nx)>1 || Math.abs(ny)>1 || Math.abs(nz)>1) continue;
                float u=(viewport.get(0)+(nx+1)*.5f*viewport.get(2))/mc.displayWidth;
                float v=1-(viewport.get(1)+(ny+1)*.5f*viewport.get(3))/mc.displayHeight;
                String text=e.getDisplayName().getFormattedText()+"§r  "+overlays.nameSuffix((EntityLivingBase)e,mc.thePlayer.getDistanceSqToEntity(e));
                labels.add(new Label((EntityLivingBase)e,text,u,v,nz));
            }
        }
        labels.sort(Comparator.comparingDouble((Label l)->l.depth).reversed());
    }

    void draw(Minecraft mc) {
        if (labels.isEmpty() || frameWorld != mc.theWorld) return;
        if (cn.hanabi.ui.GlassHud.active(mc)) {
            String style = mc.getHanabi().features().overlays.nameStyle.get();
            GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT);
            cn.hanabi.ui.GlassHud.namesBegin(mc);
            try {
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(false);
                for (Label label : labels)
                    cn.hanabi.ui.GlassHud.name(mc, label.text, label.x, label.y,
                            Math.max(0, Math.min(1, label.entity.getHealth() / Math.max(1, label.entity.getMaxHealth()))),
                            Math.min(1, label.entity.getTotalArmorValue() / 20f), style);
            } finally {
                cn.hanabi.ui.GlassHud.namesEnd();
                GL11.glPopAttrib();
            }
            return;
        }
        ScaledResolution res = new ScaledResolution(mc);
        GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            for (Label label : labels) {
                int width=mc.fontRendererObj.getStringWidth(label.text);
                int x=Math.round(label.x*res.getScaledWidth()-width*.5f);
                int y=Math.round(label.y*res.getScaledHeight())-mc.fontRendererObj.FONT_HEIGHT;
                String style = mc.getHanabi().features().overlays.nameStyle.get();
                int bottom = y + mc.fontRendererObj.FONT_HEIGHT;
                float hp = Math.max(0, Math.min(1,label.entity.getHealth()/Math.max(1,label.entity.getMaxHealth())));
                float armor = Math.min(1,label.entity.getTotalArmorValue()/20f);
                int tint = java.awt.Color.HSBtoRGB(hp*.32f,.68f,.95f) & 0xffffff;
                if (style.equals("dual_gauge")) {
                    Gui.drawRect(x-3,y-2,x+width+3,bottom+5,0xd21a2028);
                    Gui.drawRect(x,bottom,x+Math.round(width*hp),bottom+2,0xff000000|tint);
                    Gui.drawRect(x,bottom+3,x+Math.round(width*armor),bottom+4,0xff8ccaf1);
                } else if (style.equals("health_glass")) {
                    Gui.drawRect(x-3,y-3,x+width+3,bottom+2,0xc5161a22);
                    Gui.drawRect(x-3,y-3,x-3+Math.round((width+6)*hp),bottom+2,0x68000000|tint);
                    Gui.drawRect(x-3,bottom+1,x-3+Math.round((width+6)*armor),bottom+2,0xffbfdbff);
                } else if (style.equals("team_badge")) {
                    Gui.drawRect(x-5,y-2,x+width+3,bottom+3,0xd6141820);
                    Gui.drawRect(x-5,y-2,x-3,bottom+3,0xff000000|tint);
                    for (int i=0;i<10;i++) {
                        int left = x+i*width/10;
                        Gui.drawRect(left,bottom,left+Math.max(1,width/10-1),bottom+2,i<Math.ceil(armor*10)?0xffb2c8ed:0xff454c59);
                    }
                } else Gui.drawRect(x-3,y-2,x+width+3,bottom,0x62000000);
                mc.fontRendererObj.drawStringWithShadow(label.text,x,y,-1);
            }
        } finally { GL11.glPopAttrib(); }
    }
}
