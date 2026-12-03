package net.minecraft.client.gui;

import java.io.IOException;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.optifine.Config;
import net.optifine.Lang;
import net.optifine.gui.GuiAnimationSettingsOF;
import net.optifine.gui.GuiDetailSettingsOF;
import net.optifine.gui.GuiOptionButtonOF;
import net.optifine.gui.GuiOptionSliderOF;
import net.optifine.gui.GuiOtherSettingsOF;
import net.optifine.gui.GuiPerformanceSettingsOF;
import net.optifine.gui.GuiQualitySettingsOF;
import net.optifine.gui.GuiScreenOF;
import net.optifine.gui.TooltipManager;
import net.optifine.gui.TooltipProviderOptions;
import net.optifine.shaders.gui.GuiShaders;

public class GuiVideoSettings extends GuiScreenOF {
   private GuiScreen parentGuiScreen;
   protected String screenTitle = "Video Settings";
   private GameSettings guiGameSettings;
   private static GameSettings.Options[] videoOptions = new GameSettings.Options[]{
      GameSettings.Options.GRAPHICS,
      GameSettings.Options.RENDER_DISTANCE,
      GameSettings.Options.AMBIENT_OCCLUSION,
      GameSettings.Options.FRAMERATE_LIMIT,
      GameSettings.Options.AO_LEVEL,
      GameSettings.Options.VIEW_BOBBING,
      GameSettings.Options.GUI_SCALE,
      GameSettings.Options.USE_VBO,
      GameSettings.Options.GAMMA,
      GameSettings.Options.BLOCK_ALTERNATIVES,
      GameSettings.Options.DYNAMIC_LIGHTS,
      GameSettings.Options.DYNAMIC_FOV
   };
   private TooltipManager tooltipManager = new TooltipManager(this, new TooltipProviderOptions());

   public GuiVideoSettings(GuiScreen p_i1062_1_, GameSettings p_i1062_2_) {
      this.parentGuiScreen = p_i1062_1_;
      this.guiGameSettings = p_i1062_2_;
   }

   @Override
   public void initGui() {
      this.screenTitle = I18n.format("options.videoTitle");
      this.buttonList.clear();

      for (int i = 0; i < videoOptions.length; i++) {
         GameSettings.Options opt = videoOptions[i];
         if (opt != null) {
            int x = this.width / 2 - 155 + i % 2 * 160;
            int y = this.height / 6 + 21 * (i / 2) - 12;
            if (opt.getEnumFloat()) {
               this.buttonList.add(new GuiOptionSliderOF(opt.returnEnumOrdinal(), x, y, opt));
            } else {
               this.buttonList.add(new GuiOptionButtonOF(opt.returnEnumOrdinal(), x, y, opt, this.guiGameSettings.getKeyBinding(opt)));
            }
         }
      }

      int y = this.height / 6 + 21 * (videoOptions.length / 2) - 12;
      int x = 0;
      x = this.width / 2 - 155 + 0;
      this.buttonList.add(new GuiOptionButton(231, x, y, Lang.get("of.options.shaders")));
      x = this.width / 2 - 155 + 160;
      this.buttonList.add(new GuiOptionButton(202, x, y, Lang.get("of.options.quality")));
      y += 21;
      x = this.width / 2 - 155 + 0;
      this.buttonList.add(new GuiOptionButton(201, x, y, Lang.get("of.options.details")));
      x = this.width / 2 - 155 + 160;
      this.buttonList.add(new GuiOptionButton(212, x, y, Lang.get("of.options.performance")));
      y += 21;
      x = this.width / 2 - 155 + 0;
      this.buttonList.add(new GuiOptionButton(211, x, y, Lang.get("of.options.animations")));
      x = this.width / 2 - 155 + 160;
      this.buttonList.add(new GuiOptionButton(222, x, y, Lang.get("of.options.other")));
      y += 21;
      this.buttonList.add(new GuiButton(200, this.width / 2 - 100, this.height / 6 + 168 + 11, I18n.format("gui.done")));
   }

   @Override
   protected void actionPerformed(GuiButton button) throws IOException {
      this.actionPerformed(button, 1);
   }

   @Override
   protected void actionPerformedRightClick(GuiButton p_actionPerformedRightClick_1_) {
      if (p_actionPerformedRightClick_1_.id == GameSettings.Options.GUI_SCALE.ordinal()) {
         this.actionPerformed(p_actionPerformedRightClick_1_, -1);
      }
   }

   private void actionPerformed(GuiButton p_actionPerformed_1_, int p_actionPerformed_2_) {
      if (p_actionPerformed_1_.enabled) {
         int guiScale = this.guiGameSettings.guiScale;
         if (p_actionPerformed_1_.id < 200 && p_actionPerformed_1_ instanceof GuiOptionButton) {
            this.guiGameSettings.setOptionValue(((GuiOptionButton)p_actionPerformed_1_).returnEnumOptions(), p_actionPerformed_2_);
            p_actionPerformed_1_.displayString = this.guiGameSettings.getKeyBinding(GameSettings.Options.getEnumOptions(p_actionPerformed_1_.id));
         }

         if (p_actionPerformed_1_.id == 200) {
            this.mc.gameSettings.saveOptions();
            this.mc.displayGuiScreen(this.parentGuiScreen);
         }

         if (this.guiGameSettings.guiScale != guiScale) {
            ScaledResolution var3 = new ScaledResolution(this.mc);
            int var4 = var3.getScaledWidth();
            int var5 = var3.getScaledHeight();
            this.setWorldAndResolution(this.mc, var4, var5);
         }

         if (p_actionPerformed_1_.id == 201) {
            this.mc.gameSettings.saveOptions();
            GuiDetailSettingsOF scr = new GuiDetailSettingsOF(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }

         if (p_actionPerformed_1_.id == 202) {
            this.mc.gameSettings.saveOptions();
            GuiQualitySettingsOF scr = new GuiQualitySettingsOF(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }

         if (p_actionPerformed_1_.id == 211) {
            this.mc.gameSettings.saveOptions();
            GuiAnimationSettingsOF scr = new GuiAnimationSettingsOF(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }

         if (p_actionPerformed_1_.id == 212) {
            this.mc.gameSettings.saveOptions();
            GuiPerformanceSettingsOF scr = new GuiPerformanceSettingsOF(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }

         if (p_actionPerformed_1_.id == 222) {
            this.mc.gameSettings.saveOptions();
            GuiOtherSettingsOF scr = new GuiOtherSettingsOF(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }

         if (p_actionPerformed_1_.id == 231) {
            if (Config.isAntialiasing() || Config.isAntialiasingConfigured()) {
               Config.showGuiMessage(Lang.get("of.message.shaders.aa1"), Lang.get("of.message.shaders.aa2"));
               return;
            }

            if (Config.isAnisotropicFiltering()) {
               Config.showGuiMessage(Lang.get("of.message.shaders.af1"), Lang.get("of.message.shaders.af2"));
               return;
            }

            if (Config.isFastRender()) {
               Config.showGuiMessage(Lang.get("of.message.shaders.fr1"), Lang.get("of.message.shaders.fr2"));
               return;
            }

            if (Config.getGameSettings().anaglyph) {
               Config.showGuiMessage(Lang.get("of.message.shaders.an1"), Lang.get("of.message.shaders.an2"));
               return;
            }

            this.mc.gameSettings.saveOptions();
            GuiShaders scr = new GuiShaders(this, this.guiGameSettings);
            this.mc.displayGuiScreen(scr);
         }
      }
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      this.drawDefaultBackground();
      this.drawCenteredString(this.fontRendererObj, this.screenTitle, this.width / 2, 15, 16777215);
      String ver = Config.getVersion();
      String ed = "HD_U";
      if (ed.equals("HD")) {
         ver = "OptiFine HD M6_pre2";
      }

      if (ed.equals("HD_U")) {
         ver = "OptiFine HD M6_pre2 Ultra";
      }

      if (ed.equals("L")) {
         ver = "OptiFine M6_pre2 Light";
      }

      this.drawString(this.fontRendererObj, ver, 2, this.height - 10, 8421504);
      String verMc = "Minecraft 1.8.9";
      int lenMc = this.fontRendererObj.getStringWidth(verMc);
      this.drawString(this.fontRendererObj, verMc, this.width - lenMc - 2, this.height - 10, 8421504);
      super.drawScreen(mouseX, mouseY, partialTicks);
      this.tooltipManager.drawTooltips(mouseX, mouseY, this.buttonList);
   }

   public static int getButtonWidth(GuiButton p_getButtonWidth_0_) {
      return p_getButtonWidth_0_.width;
   }

   public static int getButtonHeight(GuiButton p_getButtonHeight_0_) {
      return p_getButtonHeight_0_.height;
   }

   public static void drawGradientRect(
      GuiScreen p_drawGradientRect_0_,
      int p_drawGradientRect_1_,
      int p_drawGradientRect_2_,
      int p_drawGradientRect_3_,
      int p_drawGradientRect_4_,
      int p_drawGradientRect_5_,
      int p_drawGradientRect_6_
   ) {
      p_drawGradientRect_0_.drawGradientRect(
         p_drawGradientRect_1_, p_drawGradientRect_2_, p_drawGradientRect_3_, p_drawGradientRect_4_, p_drawGradientRect_5_, p_drawGradientRect_6_
      );
   }

   public static String getGuiChatText(GuiChat p_getGuiChatText_0_) {
      return p_getGuiChatText_0_.inputField.getText();
   }
}
