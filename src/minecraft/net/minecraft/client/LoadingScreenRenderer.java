package net.minecraft.client;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.IProgressUpdate;
import net.minecraft.util.MinecraftError;
import net.optifine.CustomLoadingScreen;
import net.optifine.CustomLoadingScreens;

public class LoadingScreenRenderer implements IProgressUpdate {
   private String message = "";
   private Minecraft mc;
   private String currentlyDisplayedText = "";
   private long systemTime = Minecraft.getSystemTime();
   private boolean loadingSuccess;
   private ScaledResolution scaledResolution;
   private Framebuffer framebuffer;

   public LoadingScreenRenderer(Minecraft p_i1017_1_) {
      this.mc = p_i1017_1_;
      this.scaledResolution = new ScaledResolution(p_i1017_1_);
      this.framebuffer = new Framebuffer(p_i1017_1_.displayWidth, p_i1017_1_.displayHeight, false);
      this.framebuffer.setFramebufferFilter(9728);
   }

   @Override
   public void resetProgressAndMessage(String message) {
      this.loadingSuccess = false;
      this.displayString(message);
   }

   @Override
   public void displaySavingString(String message) {
      this.loadingSuccess = true;
      this.displayString(message);
   }

   private void displayString(String message) {
      this.currentlyDisplayedText = message;
      if (!this.mc.running) {
         if (!this.loadingSuccess) {
            throw new MinecraftError();
         }
      } else {
         GlStateManager.clear(256);
         GlStateManager.matrixMode(5889);
         GlStateManager.loadIdentity();
         if (OpenGlHelper.isFramebufferEnabled()) {
            int i = this.scaledResolution.getScaleFactor();
            GlStateManager.ortho(
               0.0, (double)(this.scaledResolution.getScaledWidth() * i), (double)(this.scaledResolution.getScaledHeight() * i), 0.0, 100.0, 300.0
            );
         } else {
            ScaledResolution scaledresolution = new ScaledResolution(this.mc);
            GlStateManager.ortho(0.0, scaledresolution.getScaledWidth_double(), scaledresolution.getScaledHeight_double(), 0.0, 100.0, 300.0);
         }

         GlStateManager.matrixMode(5888);
         GlStateManager.loadIdentity();
         GlStateManager.translate(0.0F, 0.0F, -200.0F);
      }
   }

   @Override
   public void displayLoadingString(String message) {
      if (!this.mc.running) {
         if (!this.loadingSuccess) {
            throw new MinecraftError();
         }
      } else {
         this.systemTime = 0L;
         this.message = message;
         this.setLoadingProgress(-1);
         this.systemTime = 0L;
      }
   }

   @Override
   public void setLoadingProgress(int progress) {
      if (!this.mc.running) {
         if (!this.loadingSuccess) {
            throw new MinecraftError();
         }
      } else {
         long i = Minecraft.getSystemTime();
         if (i - this.systemTime >= 100L) {
            this.systemTime = i;
            ScaledResolution scaledresolution = new ScaledResolution(this.mc);
            int j = scaledresolution.getScaleFactor();
            int k = scaledresolution.getScaledWidth();
            int l = scaledresolution.getScaledHeight();
            if (OpenGlHelper.isFramebufferEnabled()) {
               this.framebuffer.framebufferClear();
            } else {
               GlStateManager.clear(256);
            }

            this.framebuffer.bindFramebuffer(false);
            GlStateManager.matrixMode(5889);
            GlStateManager.loadIdentity();
            GlStateManager.ortho(0.0, scaledresolution.getScaledWidth_double(), scaledresolution.getScaledHeight_double(), 0.0, 100.0, 300.0);
            GlStateManager.matrixMode(5888);
            GlStateManager.loadIdentity();
            GlStateManager.translate(0.0F, 0.0F, -200.0F);
            if (!OpenGlHelper.isFramebufferEnabled()) {
               GlStateManager.clear(16640);
            }

            boolean render = !cn.hanabi.ui.GlassSkin.loading(this.mc, k, l, this.currentlyDisplayedText, this.message, progress);

            if (render) {
               Tessellator tessellator = Tessellator.getInstance();
               WorldRenderer vertexbuffer = tessellator.getWorldRenderer();
               CustomLoadingScreen scr = CustomLoadingScreens.getCustomLoadingScreen();
               if (scr != null) {
                  scr.drawBackground(scaledresolution.getScaledWidth(), scaledresolution.getScaledHeight());
               } else {
                  this.mc.getTextureManager().bindTexture(Gui.optionsBackground);
                  float f = 32.0F;
                  vertexbuffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                  vertexbuffer.pos(0.0, (double)l, 0.0).tex(0.0, (double)((float)l / f)).color(64, 64, 64, 255).endVertex();
                  vertexbuffer.pos((double)k, (double)l, 0.0)
                     .tex((double)((float)k / f), (double)((float)l / f))
                     .color(64, 64, 64, 255)
                     .endVertex();
                  vertexbuffer.pos((double)k, 0.0, 0.0).tex((double)((float)k / f), 0.0).color(64, 64, 64, 255).endVertex();
                  vertexbuffer.pos(0.0, 0.0, 0.0).tex(0.0, 0.0).color(64, 64, 64, 255).endVertex();
                  tessellator.draw();
               }

               if (progress >= 0) {
                  int i1 = 100;
                  int j1 = 2;
                  int k1 = k / 2 - i1 / 2;
                  int l1 = l / 2 + 16;
                  GlStateManager.disableTexture2D();
                  vertexbuffer.begin(7, DefaultVertexFormats.POSITION_COLOR);
                  vertexbuffer.pos((double)k1, (double)l1, 0.0).color(128, 128, 128, 255).endVertex();
                  vertexbuffer.pos((double)k1, (double)(l1 + j1), 0.0).color(128, 128, 128, 255).endVertex();
                  vertexbuffer.pos((double)(k1 + i1), (double)(l1 + j1), 0.0).color(128, 128, 128, 255).endVertex();
                  vertexbuffer.pos((double)(k1 + i1), (double)l1, 0.0).color(128, 128, 128, 255).endVertex();
                  vertexbuffer.pos((double)k1, (double)l1, 0.0).color(128, 255, 128, 255).endVertex();
                  vertexbuffer.pos((double)k1, (double)(l1 + j1), 0.0).color(128, 255, 128, 255).endVertex();
                  vertexbuffer.pos((double)(k1 + progress), (double)(l1 + j1), 0.0).color(128, 255, 128, 255).endVertex();
                  vertexbuffer.pos((double)(k1 + progress), (double)l1, 0.0).color(128, 255, 128, 255).endVertex();
                  tessellator.draw();
                  GlStateManager.enableTexture2D();
               }

               GlStateManager.enableBlend();
               GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
               this.mc
                  .fontRendererObj
                  .drawStringWithShadow(
                     this.currentlyDisplayedText,
                     (float)((k - this.mc.fontRendererObj.getStringWidth(this.currentlyDisplayedText)) / 2),
                     (float)(l / 2 - 4 - 16),
                     16777215
                  );
               this.mc
                  .fontRendererObj
                  .drawStringWithShadow(
                     this.message, (float)((k - this.mc.fontRendererObj.getStringWidth(this.message)) / 2), (float)(l / 2 - 4 + 8), 16777215
                  );
            }

            this.framebuffer.unbindFramebuffer();
            if (OpenGlHelper.isFramebufferEnabled()) {
               this.framebuffer.framebufferRender(k * j, l * j);
            }

            this.mc.updateDisplay();

            try {
               Thread.yield();
            } catch (Exception var16) {
            }
         }
      }
   }

   @Override
   public void setDoneWorking() {
   }
}
