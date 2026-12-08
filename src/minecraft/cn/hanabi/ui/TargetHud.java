package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import org.lwjgl.opengl.GL11;

public final class TargetHud {
    private EntityLivingBase previous;
    private long clock, lastSeen;
    private float healthBar, trail, entrance, flash, lastHealth;

    public void clear() { previous=null; clock=lastSeen=0; }

    public void draw(Minecraft mc, ScaledResolution screen, EntityLivingBase target, String style) {
        if (GlassHud.active(mc)) {
            // the glass HUD draws every style itself
            clear();
            GlassHud.targetFrame(mc, target, style);
            return;
        }
        long now=System.nanoTime();
        if (target != null) lastSeen=now;
        else if (previous != null && previous.worldObj == mc.theWorld && now-lastSeen < 260_000_000L) target=previous;
        else { clear(); return; }
        boolean textOnly=style.equals("text_only");
        float hp=target.getHealth(), max=Math.max(1,target.getMaxHealth());
        float fraction=MathHelper.clamp_float(hp/max,0,1);
        float dt=clock==0 ? 0 : Math.min(1,(now-clock)*1e-9f);
        if (target!=previous) {
            previous=target;
            entrance=0; flash=0; healthBar=trail=fraction;
        } else {
            if (hp<lastHealth) flash=1;
            flash=Math.max(0,flash-3*dt);
            healthBar+=(fraction-healthBar)*(float)-Math.expm1(-18*dt);
            trail=Math.max(healthBar,trail-.55f*dt);
            entrance+=(1-entrance)*(float)-Math.expm1(-16*dt);
        }
        lastHealth=hp; clock=now;
        String name=target.getDisplayName().getFormattedText();
        String health=Math.round(hp)+" / "+Math.round(max);
        int absorption=Math.round(target.getAbsorptionAmount());
        if (absorption>0) health+=" +"+absorption;
        int armor=target.getTotalArmorValue();
        String detail=I18n.format("hanabi.target.armor",armor)+"   ·   "+Math.round(mc.thePlayer.getDistanceToEntity(target))+" m";
        int w=Math.min(style.equals("armory_hud") ? 149 : 138,screen.getScaledWidth()-6);
        int x=Math.max(3,Math.min(screen.getScaledWidth()-w-3,screen.getScaledWidth()/2+14));
        int y=Math.max(3,Math.min(screen.getScaledHeight()-55,screen.getScaledHeight()/2+12));
        java.awt.Rectangle bounds = ModernClickGui.anchor(mc, ModernClickGui.Part.TARGET,x,y,w,textOnly?23:49);
        x=bounds.x;
        y=bounds.y;
        float exit=MathHelper.clamp_float((now-lastSeen-75_000_000L)/185_000_000f,0,1);
        float visibility=(1-exit*exit)*(.78f+.22f*entrance);
        GlStateManager.pushMatrix();
        try {
        GlStateManager.translate(x+w*.5f,y+(textOnly?11:24),0);
        GlStateManager.scale(visibility,visibility,1);
        GlStateManager.translate(-x-w*.5f,-y-(textOnly?11:24)+(1-entrance)*6,0);
        if (style.equals("prism_hud") || style.equals("dial_hud") || style.equals("armory_hud")) {
            drawStyled(mc,target,style,name,health,detail,x,y,w,now);
            return;
        }
        if (textOnly) {
            HanabiUi.text(mc,HanabiUi.fit(mc,name,10,w),x,y,10,-1,true);
            HanabiUi.text(mc,health+" HP   "+detail,x,y+12,8,0xffe2e6e9,true);
            return;
        }
        UiShape.box(x,y,w,49,3,0x780d1014,HanabiUi.alpha(0xfff08d84,flash*.65f),1);
        ControlStyle font=ControlStyle.CLASSIC;
        float valueWidth=font.width(mc,health,8);
        font.fittedLabel(mc,name,x+5,y+8,10,w-(int)Math.ceil(valueWidth)-15,-1);
        font.label(mc,health,x+w-5-valueWidth,y+8,8,0xffeff2f3,false);
        float bar=w-10;
        HanabiUi.rounded(x+5,y+16,bar,4,2,0x88383d42);
        HanabiUi.rounded(x+5,y+16,bar*trail,4,2,0xffdfa780);
        HanabiUi.rounded(x+5,y+16,bar*healthBar,4,2,ControlStyle.mix(0xff80c9aa,0xffef9189,flash));
        if (absorption>0) HanabiUi.rounded(x+5,y+21,bar*Math.min(1,absorption/max),1,0,0xffe5c475);
        font.label(mc,detail,x+5,y+28,8,0xffdae0e4,false);
        for (int i=0;i<4;i++) HanabiUi.rounded(x+5+i*14,y+34,12,12,2,0x44a7b1bc);
        armor(mc,target,x+5,y+34,.75f,14);
        } finally { GlStateManager.popMatrix(); }
    }

    private void drawStyled(Minecraft mc, EntityLivingBase target, String style, String name, String hp,
            String detail, int x, int y, int w, long now) {
        ControlStyle font=ControlStyle.CLASSIC;
        boolean dial=style.equals("dial_hud"), armory=style.equals("armory_hud");
        int a=dial?0xff84e7cf:armory?0xfff7c77e:0xff93b9ff;
        int b=dial?0xff6ca7b5:armory?0xffdb866d:0xffb495ee;
        int border=ControlStyle.mix(0x6897aac1,0xfff7bdaf,flash);
        UiShape.draw(x,y,w,49,dial?17:5,armory?0xf12a2428:0xf0192235,0xef111a27,border,.85f,UiShape.GRADIENT);
        int left=x+(dial?47:8), inner=w-(left-x)-8;
        font.fittedLabel(mc,name,left,y+10,11,inner,-1);
        if (dial) {
            int cx=x+23,cy=y+24;
            arc(cx,cy,16,1,0x50485b6c,3);
            arc(cx,cy,16,trail,0xffcf9d82,3);
            arc(cx,cy,16,healthBar,a,3);
            font.label(mc,Integer.toString(Math.round(target.getHealth())),cx,cy,12,-1,true);
            font.fittedLabel(mc,hp+" HP",left,y+25,9,inner,a);
            font.fittedLabel(mc,detail,left,y+38,8,inner,0xffbdcbd8);
        } else if (armory) {
            armor(mc,target,left,y+18,.75f,14);
            font.fittedLabel(mc,hp+" HP",left+58,y+24,9,inner-58,a);
            for (int i=0;i<10;i++) {
                float cell=(inner+1)/10f;
                float level=MathHelper.clamp_float(healthBar*10-i,0,1);
                UiShape.box(left+i*cell,y+37,cell-1,5,1,0xff484046,0,0);
                UiShape.box(left+i*cell,y+37,(cell-1)*level,5,1,ControlStyle.mix(a,b,i/9f),0,0);
            }
        } else {
            font.fittedLabel(mc,detail,left,y+23,8,inner-40,0xffc5d2e6);
            font.label(mc,hp,x+w-8-font.width(mc,hp,8),y+23,8,a,false);
            UiShape.box(left,y+33,inner,7,3,0xff2b3448,0,0);
            UiShape.box(left,y+33,inner*trail,7,3,0xffd496ae,0,0);
            UiShape.draw(left,y+33,inner*healthBar,7,3,a,b,0,0,UiShape.GRADIENT);
            float travel=(now%2_400_000_000L)/2_400_000_000f;
            float sweep=inner*healthBar*travel;
            if (sweep>2) UiShape.box(left+sweep-2,y+34,2,5,1,HanabiUi.alpha(-1,.5f*(float)Math.sin(Math.PI*travel)),0,0);
        }
        float shield=Math.min(1,target.getAbsorptionAmount()/Math.max(1,target.getMaxHealth()));
        if (shield>0) UiShape.box(left,y+45,inner*shield,1.5f,.75f,0xfff4d482,0,0);
    }

    static void arc(float cx,float cy,float radius,float fraction,int argb,float thickness) {
        if (fraction<=0) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_BLEND); GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4ub((byte)(argb>>16),(byte)(argb>>8),(byte)argb,(byte)(argb>>>24));
        GL11.glLineWidth(thickness); GL11.glBegin(GL11.GL_LINE_STRIP);
        int steps=Math.max(1,(int)Math.ceil(fraction*64));
        for (int i=0;i<=steps;i++) {
            double angle=-Math.PI/2+2*Math.PI*fraction*i/steps;
            GL11.glVertex2d(cx+radius*Math.cos(angle),cy+radius*Math.sin(angle));
        }
        GL11.glEnd(); GL11.glPopAttrib();
    }

    /** The four armour pieces, helmet first, each drawn at scale times its 16 units and step apart. */
    static void armor(Minecraft mc, EntityLivingBase entity, float x, float y, float scale, float step) {
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean rescale=GL11.glIsEnabled(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x,y,0);
            GlStateManager.scale(scale,scale,1);
            GlStateManager.enableDepth();
            RenderHelper.enableGUIStandardItemLighting();
            for (int i=0;i<4;i++) {
                ItemStack item=entity.getEquipmentInSlot(4-i);
                if (item!=null) {
                    GlStateManager.pushMatrix();
                    GlStateManager.translate(i*step/scale,0,0);
                    mc.getRenderItem().renderItemAndEffectIntoGUI(item,0,0);
                    GlStateManager.popMatrix();
                }
            }
        } finally {
            RenderHelper.disableStandardItemLighting();
            if (!depth) GlStateManager.disableDepth();
            if (rescale) GlStateManager.enableRescaleNormal(); else GlStateManager.disableRescaleNormal();
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            GlStateManager.color(1,1,1,1);
            GlStateManager.popMatrix();
        }
    }
}
