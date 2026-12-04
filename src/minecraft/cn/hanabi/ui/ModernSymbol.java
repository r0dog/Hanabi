package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

enum ModernSymbol {
    MARK, SUN, MOON, BELL, CHAT, TYPE, LIST, MOVE, BOARD, SHIELD, TAG, PERSON, BOX, EYE_OFF, SPARK;
    private static final ResourceLocation ATLAS = new ResourceLocation("hanabi:textures/ui/modern-symbols.png");
    private static final int WIDTH=values().length*64;
    void draw(Minecraft mc,int x,int y,int size,int c){
        mc.getTextureManager().bindTexture(ATLAS);
        GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,771);
        GlStateManager.color(((c>>16)&255)/255f,((c>>8)&255)/255f,(c&255)/255f,(c>>>24)/255f);
        Gui.drawScaledCustomSizeModalRect(x,y,ordinal()*64,0,64,64,size,size,WIDTH,64);
        GlStateManager.color(1,1,1,1);
    }
}
