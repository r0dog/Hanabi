package net.minecraft.client.gui;

import cn.hanabi.event.GameEvents;
import cn.hanabi.event.InputEvents;

import cn.hanabi.platform.Keyboard;
import cn.hanabi.account.GuiAltManager;
import cn.hanabi.ui.HanabiMainMenu;
import java.io.IOException;
import java.net.URI;
import java.util.Calendar;
import java.util.Date;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.demo.DemoWorldServer;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraft.world.storage.WorldInfo;
import net.optifine.CustomPanorama;
import net.optifine.CustomPanoramaProperties;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL;
import cn.hanabi.platform.glu.Project;

public class GuiMainMenu extends GuiScreen implements GuiYesNoCallback {
   private static final Logger logger = LogManager.getLogger();
   private String splashText;
   private int panoramaTimer;
   private final Object threadLock = new Object();
   private String openGLWarning1;
   private String openGLWarning2;
   private String openGLWarningLink;
   private static final ResourceLocation[] titlePanoramaPaths = new ResourceLocation[]{
      new ResourceLocation("textures/gui/title/background/panorama_0.png"),
      new ResourceLocation("textures/gui/title/background/panorama_1.png"),
      new ResourceLocation("textures/gui/title/background/panorama_2.png"),
      new ResourceLocation("textures/gui/title/background/panorama_3.png"),
      new ResourceLocation("textures/gui/title/background/panorama_4.png"),
      new ResourceLocation("textures/gui/title/background/panorama_5.png")
   };
   public static final String field_96138_a = "Please click " + EnumChatFormatting.UNDERLINE + "here" + EnumChatFormatting.RESET + " for more information.";
   private int field_92024_r;
   private int field_92023_s;
   private int field_92022_t;
   private int field_92021_u;
   private int field_92020_v;
   private int field_92019_w;
   private ResourceLocation backgroundTexture;

   public GuiMainMenu() {
      this.openGLWarning2 = field_96138_a;
      this.openGLWarning1 = "";
      if (!GL.getCapabilities().OpenGL20 && !OpenGlHelper.areShadersSupported()) {
         this.openGLWarning1 = I18n.format("title.oldgl1");
         this.openGLWarning2 = I18n.format("title.oldgl2");
         this.openGLWarningLink = "https://help.mojang.com/customer/portal/articles/325948?ref=game";
      }
   }

   @Override
   public void updateScreen() {
      this.panoramaTimer++;
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

   @Override
   public void handleKeyboardInput() throws IOException {
      InputEvents.MainMenuKey event = new InputEvents.MainMenuKey(
         this.mc, this, Keyboard.getEventKey(), Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent());
      if (this.mc.getHanabi().events().input.mainMenuKey.post(event).isCancelled()) return;
      super.handleKeyboardInput();
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      // Escape has no parent screen to return to from the main menu.
      if (this.glass != null) this.glass.typed(typedChar, keyCode);
   }

   private cn.hanabi.ui.GlassMainMenu glass;

   /** Runs a main menu action by its button id, for the liquid glass menu. */
   public void run(int id) {
      try {
         this.actionPerformed(new GuiButton(id, 0, 0, ""));
      } catch (IOException e) {
         logger.error("Main menu action failed", e);
      }
   }

   @Override
   public void initGui() {
      Calendar calendar = Calendar.getInstance();
      calendar.setTime(new Date());
      if (calendar.get(2) + 1 == 12 && calendar.get(5) == 24) {
         this.splashText = "Merry X-mas!";
      } else if (calendar.get(2) + 1 == 1 && calendar.get(5) == 1) {
         this.splashText = "Happy new year!";
      } else if (calendar.get(2) + 1 == 10 && calendar.get(5) == 31) {
         this.splashText = "OOoooOOOoooo! Spooky!";
      }

      this.glass = cn.hanabi.ui.GlassMainMenu.active(this.mc) ? new cn.hanabi.ui.GlassMainMenu(this.mc, this) : null;
      if (this.glass == null) HanabiMainMenu.addButtons(this.mc, this.buttonList, this.width, this.height);
      synchronized (this.threadLock) {
         this.field_92023_s = this.fontRendererObj.getStringWidth(this.openGLWarning1);
         this.field_92024_r = this.fontRendererObj.getStringWidth(this.openGLWarning2);
         int k = Math.max(this.field_92023_s, this.field_92024_r);
         this.field_92022_t = (this.width - k) / 2;
         this.field_92021_u = (this.buttonList.isEmpty() ? this.height / 4 + 48 : this.buttonList.get(0).yPosition) - 24;
         this.field_92020_v = this.field_92022_t + k;
         this.field_92019_w = this.field_92021_u + 24;
      }

      this.mc.setConnectedToRealms(false);

   }

   @Override
   protected void actionPerformed(GuiButton button) throws IOException {
      if (button.id == HanabiMainMenu.ACCOUNTS) this.mc.displayGuiScreen(new GuiAltManager(this));
      if (button.id == HanabiMainMenu.MODULES)
         this.mc.getHanabi().events().game.moduleMenuRequested.post(new GameEvents.ModuleMenu(this.mc, this));

      if (button.id == 0) {
         this.mc.displayGuiScreen(new GuiOptions(this, this.mc.gameSettings));
      }

      if (button.id == 1) {
         this.mc.displayGuiScreen(new GuiSelectWorld(this));
      }

      if (button.id == 2) {
         this.mc.displayGuiScreen(new GuiMultiplayer(this));
      }

      if (button.id == 4) {
         this.mc.shutdown();
      }

      if (button.id == 11) {
         this.mc.launchIntegratedServer("Demo_World", "Demo_World", DemoWorldServer.demoWorldSettings);
      }

      if (button.id == 12) {
         ISaveFormat isaveformat = this.mc.getSaveLoader();
         WorldInfo worldinfo = isaveformat.getWorldInfo("Demo_World");
         if (worldinfo != null) {
            GuiYesNo guiyesno = GuiSelectWorld.makeDeleteWorldYesNo(this, worldinfo.getWorldName(), 12);
            this.mc.displayGuiScreen(guiyesno);
         }
      }
   }

   @Override
   public void confirmClicked(boolean result, int id) {
      if (result && id == 12) {
         ISaveFormat isaveformat = this.mc.getSaveLoader();
         isaveformat.flushCache();
         isaveformat.deleteWorldDirectory("Demo_World");
         this.mc.displayGuiScreen(this);
      } else if (id == 13) {
         if (result) {
            try {
               Class<?> oclass = Class.forName("java.awt.Desktop");
               Object object = oclass.getMethod("getDesktop").invoke((Object)null);
               oclass.getMethod("browse", URI.class).invoke(object, new URI(this.openGLWarningLink));
            } catch (Throwable var5) {
               logger.error("Couldn't open link", var5);
            }
         }

         this.mc.displayGuiScreen(this);
      }
   }

   private void drawPanorama(int p_73970_1_, int p_73970_2_, float p_73970_3_) {
      Tessellator tessellator = Tessellator.getInstance();
      WorldRenderer vertexbuffer = tessellator.getWorldRenderer();
      GlStateManager.matrixMode(5889);
      GlStateManager.pushMatrix();
      GlStateManager.loadIdentity();
      Project.gluPerspective(120.0F, 1.0F, 0.05F, 10.0F);
      GlStateManager.matrixMode(5888);
      GlStateManager.pushMatrix();
      GlStateManager.loadIdentity();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.rotate(180.0F, 1.0F, 0.0F, 0.0F);
      GlStateManager.rotate(90.0F, 0.0F, 0.0F, 1.0F);
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      GlStateManager.disableCull();
      GlStateManager.depthMask(false);
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      int i = 8;
      int blurCount1 = 64;
      CustomPanoramaProperties cpp = CustomPanorama.getCustomPanoramaProperties();
      if (cpp != null) {
         blurCount1 = cpp.getBlur1();
      }

      for (int j = 0; j < blurCount1; j++) {
         GlStateManager.pushMatrix();
         float f = ((float)(j % i) / (float)i - 0.5F) / 64.0F;
         float f1 = ((float)(j / i) / (float)i - 0.5F) / 64.0F;
         float f2 = 0.0F;
         GlStateManager.translate(f, f1, f2);
         GlStateManager.rotate(MathHelper.sin(((float)this.panoramaTimer + p_73970_3_) / 400.0F) * 25.0F + 20.0F, 1.0F, 0.0F, 0.0F);
         GlStateManager.rotate(-((float)this.panoramaTimer + p_73970_3_) * 0.1F, 0.0F, 1.0F, 0.0F);

         for (int k = 0; k < 6; k++) {
            GlStateManager.pushMatrix();
            if (k == 1) {
               GlStateManager.rotate(90.0F, 0.0F, 1.0F, 0.0F);
            }

            if (k == 2) {
               GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
            }

            if (k == 3) {
               GlStateManager.rotate(-90.0F, 0.0F, 1.0F, 0.0F);
            }

            if (k == 4) {
               GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
            }

            if (k == 5) {
               GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
            }

            ResourceLocation[] panoramaLocations = titlePanoramaPaths;
            if (cpp != null) {
               panoramaLocations = cpp.getPanoramaLocations();
            }

            this.mc.getTextureManager().bindTexture(panoramaLocations[k]);
            vertexbuffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
            int l = 255 / (j + 1);
            float f3 = 0.0F;
            vertexbuffer.pos(-1.0, -1.0, 1.0).tex(0.0, 0.0).color(255, 255, 255, l).endVertex();
            vertexbuffer.pos(1.0, -1.0, 1.0).tex(1.0, 0.0).color(255, 255, 255, l).endVertex();
            vertexbuffer.pos(1.0, 1.0, 1.0).tex(1.0, 1.0).color(255, 255, 255, l).endVertex();
            vertexbuffer.pos(-1.0, 1.0, 1.0).tex(0.0, 1.0).color(255, 255, 255, l).endVertex();
            tessellator.draw();
            GlStateManager.popMatrix();
         }

         GlStateManager.popMatrix();
         GlStateManager.colorMask(true, true, true, false);
      }

      vertexbuffer.setTranslation(0.0, 0.0, 0.0);
      GlStateManager.colorMask(true, true, true, true);
      GlStateManager.matrixMode(5889);
      GlStateManager.popMatrix();
      GlStateManager.matrixMode(5888);
      GlStateManager.popMatrix();
      GlStateManager.depthMask(true);
      GlStateManager.enableCull();
      GlStateManager.enableDepth();
   }

   private void rotateAndBlurSkybox(float p_73968_1_) {
      this.mc.getTextureManager().bindTexture(this.backgroundTexture);
      GL11.glTexParameteri(3553, 10241, 9729);
      GL11.glTexParameteri(3553, 10240, 9729);
      GL11.glCopyTexSubImage2D(3553, 0, 0, 0, 0, 0, 256, 256);
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.colorMask(true, true, true, false);
      Tessellator tessellator = Tessellator.getInstance();
      WorldRenderer vertexbuffer = tessellator.getWorldRenderer();
      vertexbuffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      GlStateManager.disableAlpha();
      int i = 3;
      int blurCount2 = 3;
      CustomPanoramaProperties cpp = CustomPanorama.getCustomPanoramaProperties();
      if (cpp != null) {
         blurCount2 = cpp.getBlur2();
      }

      for (int j = 0; j < blurCount2; j++) {
         float f = 1.0F / (float)(j + 1);
         int k = this.width;
         int l = this.height;
         float f1 = (float)(j - i / 2) / 256.0F;
         vertexbuffer.pos((double)k, (double)l, (double)this.zLevel)
            .tex((double)(0.0F + f1), 1.0)
            .color(1.0F, 1.0F, 1.0F, f)
            .endVertex();
         vertexbuffer.pos((double)k, 0.0, (double)this.zLevel)
            .tex((double)(1.0F + f1), 1.0)
            .color(1.0F, 1.0F, 1.0F, f)
            .endVertex();
         vertexbuffer.pos(0.0, 0.0, (double)this.zLevel)
            .tex((double)(1.0F + f1), 0.0)
            .color(1.0F, 1.0F, 1.0F, f)
            .endVertex();
         vertexbuffer.pos(0.0, (double)l, (double)this.zLevel)
            .tex((double)(0.0F + f1), 0.0)
            .color(1.0F, 1.0F, 1.0F, f)
            .endVertex();
      }

      tessellator.draw();
      GlStateManager.enableAlpha();
      GlStateManager.colorMask(true, true, true, true);
   }

   private void renderSkybox(int p_73971_1_, int p_73971_2_, float p_73971_3_) {
      this.mc.getFramebuffer().unbindFramebuffer();
      GlStateManager.viewport(0, 0, 256, 256);
      this.drawPanorama(p_73971_1_, p_73971_2_, p_73971_3_);
      this.rotateAndBlurSkybox(p_73971_3_);
      int blurCount3 = 3;
      CustomPanoramaProperties cpp = CustomPanorama.getCustomPanoramaProperties();
      if (cpp != null) {
         blurCount3 = cpp.getBlur3();
      }

      for (int i = 0; i < blurCount3; i++) {
         this.rotateAndBlurSkybox(p_73971_3_);
         this.rotateAndBlurSkybox(p_73971_3_);
      }

      this.mc.getFramebuffer().bindFramebuffer(true);
      GlStateManager.viewport(0, 0, this.mc.displayWidth, this.mc.displayHeight);
      float f = this.width > this.height ? 120.0F / (float)this.width : 120.0F / (float)this.height;
      float f1 = (float)this.height * f / 256.0F;
      float f2 = (float)this.width * f / 256.0F;
      int i = this.width;
      int j = this.height;
      Tessellator tessellator = Tessellator.getInstance();
      WorldRenderer vertexbuffer = tessellator.getWorldRenderer();
      vertexbuffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      vertexbuffer.pos(0.0, (double)j, (double)this.zLevel)
         .tex((double)(0.5F - f1), (double)(0.5F + f2))
         .color(1.0F, 1.0F, 1.0F, 1.0F)
         .endVertex();
      vertexbuffer.pos((double)i, (double)j, (double)this.zLevel)
         .tex((double)(0.5F - f1), (double)(0.5F - f2))
         .color(1.0F, 1.0F, 1.0F, 1.0F)
         .endVertex();
      vertexbuffer.pos((double)i, 0.0, (double)this.zLevel)
         .tex((double)(0.5F + f1), (double)(0.5F - f2))
         .color(1.0F, 1.0F, 1.0F, 1.0F)
         .endVertex();
      vertexbuffer.pos(0.0, 0.0, (double)this.zLevel)
         .tex((double)(0.5F + f1), (double)(0.5F + f2))
         .color(1.0F, 1.0F, 1.0F, 1.0F)
         .endVertex();
      tessellator.draw();
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      CustomPanoramaProperties panorama = CustomPanorama.getCustomPanoramaProperties();
      if (this.glass != null && cn.hanabi.ui.GlassMainMenu.active(this.mc)) {
         this.glass.draw();
         return;
      }
      if (panorama == null) {
         HanabiMainMenu.drawBackground(this.mc, this.width, this.height);
      } else {
         if (this.backgroundTexture == null) {
            this.backgroundTexture = this.mc.getTextureManager().getDynamicTextureLocation("background", new DynamicTexture(256, 256));
         }
         GlStateManager.disableAlpha();
         this.renderSkybox(mouseX, mouseY, partialTicks);
         GlStateManager.enableAlpha();
         this.drawGradientRect(0, 0, this.width, this.height, panorama.getOverlay1Top(), panorama.getOverlay1Bottom());
         this.drawGradientRect(0, 0, this.width, this.height, panorama.getOverlay2Top(), panorama.getOverlay2Bottom());
      }

      HanabiMainMenu.drawBrand(this.mc, this.width, this.height);
      if (this.splashText != null) {
         this.drawCenteredString(this.fontRendererObj, this.splashText, this.width / 2, this.height / 4, -1);
      }
      if (this.openGLWarning1 != null && this.openGLWarning1.length() > 0) {
         drawRect(this.field_92022_t - 2, this.field_92021_u - 2, this.field_92020_v + 2, this.field_92019_w - 1, 1428160512);
         this.drawString(this.fontRendererObj, this.openGLWarning1, this.field_92022_t, this.field_92021_u, -1);
         this.drawString(
            this.fontRendererObj, this.openGLWarning2, (this.width - this.field_92024_r) / 2, this.field_92021_u + 12, -1
         );
      }

      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   @Override
   public void onGuiClosed() {
      if (this.backgroundTexture != null) {
         this.mc.getTextureManager().deleteTexture(this.backgroundTexture);
         this.backgroundTexture = null;
      }
   }

   @Override
   protected void mouseReleased(int mouseX, int mouseY, int state) {
      if (this.glass != null) {
         this.glass.letGo(state);
         return;
      }
      super.mouseReleased(mouseX, mouseY, state);
   }

   @Override
   protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
      if (this.glass != null) {
         this.glass.mouse(mouseButton);
         return;
      }
      super.mouseClicked(mouseX, mouseY, mouseButton);
      synchronized (this.threadLock) {
         if (this.openGLWarning1.length() > 0
            && mouseX >= this.field_92022_t
            && mouseX <= this.field_92020_v
            && mouseY >= this.field_92021_u
            && mouseY <= this.field_92019_w) {
            GuiConfirmOpenLink guiconfirmopenlink = new GuiConfirmOpenLink(this, this.openGLWarningLink, 13, true);
            guiconfirmopenlink.disableSecurityWarning();
            this.mc.displayGuiScreen(guiconfirmopenlink);
         }
      }

   }


   public void setSplashText(String splashText) {
      this.splashText = splashText;
   }
}
