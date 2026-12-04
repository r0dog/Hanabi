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
    private long clock;
    private float healthBar, trail, entrance, flash, lastHealth;

    public void clear() { previous=null; }

    public void draw(Minecraft mc, ScaledResolution screen, EntityLivingBase target, boolean textOnly) {
        float hp=target.getHealth(), max=Math.max(1,target.getMaxHealth());
        float fraction=MathHelper.clamp_float(hp/max,0,1);
        long now=System.nanoTime();
        float dt=Math.min(.1f,(now-clock)*1e-9f);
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
        int w=Math.min(128,screen.getScaledWidth()-6);
        int x=Math.max(3,Math.min(screen.getScaledWidth()-w-3,screen.getScaledWidth()/2+14));
        int y=Math.max(3,Math.min(screen.getScaledHeight()-55,screen.getScaledHeight()/2+12));
        java.awt.Rectangle bounds = ModernClickGui.anchor(mc, ModernClickGui.Part.TARGET,x,y,w,textOnly?23:49);
        x=bounds.x;
        y=bounds.y+Math.round((1-entrance)*3);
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
        drawArmor(mc,target,x+5,y+34);
    }

    private void drawArmor(Minecraft mc, EntityLivingBase entity, int x, int y) {
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean rescale=GL11.glIsEnabled(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x,y,0);
            GlStateManager.scale(.75f,.75f,1);
            GlStateManager.enableDepth();
            RenderHelper.enableGUIStandardItemLighting();
            for (int i=0;i<4;i++) {
                ItemStack item=entity.getEquipmentInSlot(4-i);
                if (item!=null) mc.getRenderItem().renderItemAndEffectIntoGUI(item,Math.round(i*14/.75f),0);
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
