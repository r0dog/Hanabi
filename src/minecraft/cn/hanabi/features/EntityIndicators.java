package cn.hanabi.features;

import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.Setting;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import static org.lwjgl.opengl.GL11.*;

final class EntityIndicators {
    private static final double TAU = 2 * Math.PI;
    static final class BoxStyle {
        final ColorSetting fill;
        final Setting.Option filled, outlined;
        final Setting.Slider width;
        BoxStyle(Feature owner, int fillColor, boolean initialFill) {
            filled = owner.optionWhen("box_fill", initialFill, () -> owner.using("box"));
            fill = owner.tintWhen("fill_color", fillColor, () -> owner.using("box") && filled.get());
            outlined = owner.optionWhen("box_outline", true, () -> owner.using("box"));
            width = owner.sliderWhen("outline_width", 1, 5, 2, () -> owner.using("box") && outlined.get());
        }
    }

    static void entity(Feature mode, BoxStyle style, AxisAlignedBB b, EntityLivingBase living, float cameraYaw) {
        int ink = mode.argb();
        if (mode.using("box")) {
            if (style.filled.get()) {
                color(style.fill.get().sample(0,System.currentTimeMillis()),1);
                glBegin(GL_QUADS);
                for (int y = 0; y < 2; y++) {
                    corner(b,0,y,0); corner(b,1,y,0); corner(b,1,y,1); corner(b,0,y,1);
                }
                for (int i = 0; i < 2; i++) {
                    corner(b,i,0,0); corner(b,i,1,0); corner(b,i,1,1); corner(b,i,0,1);
                    corner(b,0,0,i); corner(b,0,1,i); corner(b,1,1,i); corner(b,1,0,i);
                }
                glEnd();
            }
            if (style.outlined.get()) {
                color(ink,1); glLineWidth(style.width.get().floatValue());
                RenderGlobal.drawSelectionBoundingBox(b); glLineWidth(1.5f);
            }
            return;
        }
        glPushMatrix();
        glTranslated((b.minX+b.maxX)/2,b.minY,(b.minZ+b.maxZ)/2);
        glRotatef(-cameraYaw,0,1,0);
        double w=(b.maxX-b.minX)*.62, h=b.maxY-b.minY;
        color(ink,1); glBegin(GL_LINES);
        if (mode.using("corner_frame")) {
            for (int x=-1;x<=1;x+=2) for (int y=0;y<=1;y++) {
                glVertex2d(x*w,y*h); glVertex2d(x*w*.48,y*h);
                glVertex2d(x*w,y*h); glVertex2d(x*w,(y==0?.16:.84)*h);
            }
        } else {
            double hp=Math.max(0, Math.min(1,living.getHealth()/Math.max(1,living.getMaxHealth())));
            for(int i=0;i<10;i++) {
                color(ink,i < Math.ceil(hp*10) ? 1 : .19);
                glVertex2d(-w,i*h/10); glVertex2d(-w,(i+.79)*h/10);
            }
            color(ink,.8); glVertex2d(-w-.07,h*hp); glVertex2d(-w+.07,h*hp);
        }
        glEnd(); glPopMatrix();
    }

    static void target(Feature mode, BoxStyle style, EntityLivingBase living, float partial, RenderManager camera) {
        double x=living.lastTickPosX+(living.posX-living.lastTickPosX)*partial;
        double y=living.lastTickPosY+(living.posY-living.lastTickPosY)*partial;
        double z=living.lastTickPosZ+(living.posZ-living.lastTickPosZ)*partial;
        if (mode.using("box")) {
            entity(mode,style,living.getEntityBoundingBox().offset(x-living.posX,y-living.posY,z-living.posZ),living,camera.playerViewY);
            return;
        }
        double t=(living.ticksExisted+partial)/20.0, r=living.width*.75+.12, h=living.height;
        int ink=mode.argb();
        glPushMatrix(); glTranslated(x,y,z);
        try {
            if (mode.using("sigma_ring")) {
                double phase=t*3, level=h*(.5+.46*Math.sin(phase));
                double tail=-h*.27*Math.cos(phase);
                glBegin(GL_QUAD_STRIP);
                for(int i=0;i<=64;i++) {
                    double a=i*TAU/64;
                    color(ink,.64); polar(a,r,level); color(ink,0); polar(a,r,level+tail);
                }
                glEnd(); color(ink,1); ring(r,level);
            } else if (mode.using("nurik")) {
                glTranslated(0,h*.56,0); glRotatef(-camera.playerViewY,0,1,0); glRotatef(camera.playerViewX,1,0,0);
                glRotated(45+38*Math.sin(t*2.2),0,0,1);
                for(int i=0;i<4;i++) {
                    glRotated(90,0,0,1); color(ink,.19);
                    glBegin(GL_TRIANGLES); glVertex2d(r,r); glVertex2d(r*.18,r); glVertex2d(r,r*.18); glEnd();
                    color(ink,1); glBegin(GL_LINE_STRIP); glVertex2d(r*.22,r); glVertex2d(r,r); glVertex2d(r,r*.22); glEnd();
                }
            } else if (mode.using("orrery")) {
                glTranslated(0,h*.54,0);
                for(int i=0;i<3;i++) {
                    glPushMatrix(); glRotated(t*33+i*120,0,1,0); glRotated(60,1,0,0);
                    color(ink,.24); ring(r*1.45,0);
                    glBegin(GL_LINE_STRIP);
                    for(int j=0;j<=22;j++) {color(ink,j/22d); polar(t*3+i*2+j*.037,r*1.45,0);} glEnd();
                    glPointSize(4); color(ink,1); glBegin(GL_POINTS); polar(t*3+i*2+22*.037,r*1.45,0); glEnd(); glPopMatrix();
                }
            } else {
                for(int i=0;i<3;i++) {
                    double p=(t*.75+i/3d)%1; color(ink,(1-p)*(1-p)); ring(r*(.4+p*1.7),.035);
                }
                color(ink,.95); glBegin(GL_TRIANGLES);
                for(int i=0;i<4;i++) {
                    double a=i*TAU/4; polar(a-.12,r*1.2,.04); polar(a+.12,r*1.2,.04); polar(a,r*.86,.04);
                }
                glEnd();
            }
        } finally {glPopMatrix();}
    }

    private static void ring(double radius,double y) {
        glBegin(GL_LINE_LOOP); for(int i=0;i<64;i++) polar(i*TAU/64,radius,y); glEnd();
    }
    private static void polar(double a,double r,double y) {glVertex3d(r*Math.cos(a),y,r*Math.sin(a));}
    private static void corner(AxisAlignedBB b,int x,int y,int z) {glVertex3d(x==0?b.minX:b.maxX,y==0?b.minY:b.maxY,z==0?b.minZ:b.maxZ);}
    private static void color(int c,double opacity) {glColor4d((c>>16&255)/255d,(c>>8&255)/255d,(c&255)/255d,(c>>>24)/255d*opacity);}
}
