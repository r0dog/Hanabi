package net.minecraft.client.gui;

import com.ibm.icu.text.ArabicShaping;
import cn.hanabi.module.TextShadows;
import com.ibm.icu.text.ArabicShapingException;
import com.ibm.icu.text.Bidi;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import net.optifine.Config;
import net.optifine.CustomColors;
import net.optifine.render.GlBlendState;
import net.optifine.util.FontUtils;
import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL11;

public class FontRenderer implements IResourceManagerReloadListener {
   private static final int GLYPHS_PER_BATCH = 256;
   private static final WorldVertexBufferUploader GLYPH_UPLOADER = new WorldVertexBufferUploader();
   private static final ResourceLocation[] unicodePageLocations = new ResourceLocation[256];
   private final int[] charWidth = new int[256];
   public int FONT_HEIGHT = 9;
   public Random fontRandom = new Random();
   private byte[] glyphWidth = new byte[65536];
   private int[] colorCode = new int[32];
   private ResourceLocation locationFontTexture;
   private final TextureManager renderEngine;
   private float posX;
   private float posY;
   private boolean unicodeFlag;
   private boolean bidiFlag;
   private float red;
   private float blue;
   private float green;
   private float alpha;
   private int textColor;
   private boolean randomStyle;
   private boolean boldStyle;
   private boolean italicStyle;
   private boolean underlineStyle;
   private boolean strikethroughStyle;
   public GameSettings gameSettings;
   public ResourceLocation locationFontTextureBase;
   public float offsetBold = 1.0F;
   private float[] charWidthFloat = new float[256];
   private boolean blend = false;
   private GlBlendState oldBlendState = new GlBlendState();
   private WorldRenderer glyphBuffer;
   private ResourceLocation glyphTexture;
   private boolean batchGlyphs;

   public FontRenderer(GameSettings p_i1035_1_, ResourceLocation p_i1035_2_, TextureManager p_i1035_3_, boolean p_i1035_4_) {
      this.gameSettings = p_i1035_1_;
      this.locationFontTextureBase = p_i1035_2_;
      this.locationFontTexture = p_i1035_2_;
      this.renderEngine = p_i1035_3_;
      this.unicodeFlag = p_i1035_4_;
      this.locationFontTexture = FontUtils.getHdFontLocation(this.locationFontTextureBase);
      this.bindTexture(this.locationFontTexture);

      for (int i = 0; i < 32; i++) {
         int j = (i >> 3 & 1) * 85;
         int k = (i >> 2 & 1) * 170 + j;
         int l = (i >> 1 & 1) * 170 + j;
         int i1 = (i >> 0 & 1) * 170 + j;
         if (i == 6) {
            k += 85;
         }

         if (p_i1035_1_.anaglyph) {
            int j1 = (k * 30 + l * 59 + i1 * 11) / 100;
            int k1 = (k * 30 + l * 70) / 100;
            int l1 = (k * 30 + i1 * 70) / 100;
            k = j1;
            l = k1;
            i1 = l1;
         }

         if (i >= 16) {
            k /= 4;
            l /= 4;
            i1 /= 4;
         }

         this.colorCode[i] = (k & 0xFF) << 16 | (l & 0xFF) << 8 | i1 & 0xFF;
      }

      this.readGlyphSizes();
   }

   @Override
   public void onResourceManagerReload(IResourceManager resourceManager) {
      this.locationFontTexture = FontUtils.getHdFontLocation(this.locationFontTextureBase);

      for (int i = 0; i < unicodePageLocations.length; i++) {
         unicodePageLocations[i] = null;
      }

      this.readFontTexture();
      this.readGlyphSizes();
   }

   private void readFontTexture() {
      BufferedImage bufferedimage;
      try {
         bufferedimage = TextureUtil.readBufferedImage(this.getResourceInputStream(this.locationFontTexture));
      } catch (IOException var21) {
         throw new RuntimeException(var21);
      }

      Properties props = FontUtils.readFontProperties(this.locationFontTexture);
      this.blend = FontUtils.readBoolean(props, "blend", false);
      int imgWidth = bufferedimage.getWidth();
      int imgHeight = bufferedimage.getHeight();
      int charW = imgWidth / 16;
      int charH = imgHeight / 16;
      float kx = (float)imgWidth / 128.0F;
      float boldScaleFactor = Config.limit(kx, 1.0F, 2.0F);
      this.offsetBold = 1.0F / boldScaleFactor;
      float offsetBoldConfig = FontUtils.readFloat(props, "offsetBold", -1.0F);
      if (offsetBoldConfig >= 0.0F) {
         this.offsetBold = offsetBoldConfig;
      }

      int[] ai = new int[imgWidth * imgHeight];
      bufferedimage.getRGB(0, 0, imgWidth, imgHeight, ai, 0, imgWidth);

      for (int k = 0; k < 256; k++) {
         int cx = k % 16;
         int cy = k / 16;
         int px = 0;

         for (px = charW - 1; px >= 0; px--) {
            int x = cx * charW + px;
            boolean flag = true;

            for (int py = 0; py < charH && flag; py++) {
               int ypos = (cy * charH + py) * imgWidth;
               int col = ai[x + ypos];
               int al = col >> 24 & 0xFF;
               if (al > 16) {
                  flag = false;
               }
            }

            if (!flag) {
               break;
            }
         }

         if (k == 65) {
            k = k;
         }

         if (k == 32) {
            if (charW <= 8) {
               px = (int)(2.0F * kx);
            } else {
               px = (int)(1.5F * kx);
            }
         }

         this.charWidthFloat[k] = (float)(px + 1) / kx + 1.0F;
      }

      FontUtils.readCustomCharWidths(props, this.charWidthFloat);

      for (int i = 0; i < this.charWidth.length; i++) {
         this.charWidth[i] = Math.round(this.charWidthFloat[i]);
      }
   }

   private void readGlyphSizes() {
      InputStream inputstream = null;

      try {
         inputstream = this.getResourceInputStream(new ResourceLocation("font/glyph_sizes.bin"));
         inputstream.read(this.glyphWidth);
      } catch (IOException var6) {
         throw new RuntimeException(var6);
      } finally {
         IOUtils.closeQuietly(inputstream);
      }
   }

   private float renderChar(char ch, boolean italic) {
      if (ch != ' ' && ch != 160) {
         int i = "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000"
            .indexOf(ch);
         return i != -1 && !this.unicodeFlag ? this.renderDefaultChar(i, italic) : this.renderUnicodeChar(ch, italic);
      } else {
         return !this.unicodeFlag ? this.charWidthFloat[ch] : 4.0F;
      }
   }

   private float renderDefaultChar(int glyph, boolean italic) {
      float u = (glyph % 16 * 8) / 128.0F;
      float v = (glyph / 16 * 8) / 128.0F;
      this.drawGlyph(this.locationFontTexture, 7.99F - 1.0F, italic, u, v, u + (7.99F - 1.0F) / 128.0F, v + 7.99F / 128.0F);
      return this.charWidthFloat[glyph];
   }

   private ResourceLocation getUnicodePageLocation(int page) {
      if (unicodePageLocations[page] == null) {
         unicodePageLocations[page] = new ResourceLocation(String.format("textures/font/unicode_page_%02x.png", page));
         unicodePageLocations[page] = FontUtils.getHdFontLocation(unicodePageLocations[page]);
      }

      return unicodePageLocations[page];
   }

   private float renderUnicodeChar(char glyph, boolean italic) {
      if (this.glyphWidth[glyph] == 0) {
         return 0.0F;
      }

      int left = this.glyphWidth[glyph] >>> 4;
      int right = (this.glyphWidth[glyph] & 15) + 1;
      float u = glyph % 16 * 16 + left;
      float v = (glyph & 255) / 16 * 16;
      float width = right - left - 0.02F;
      this.drawGlyph(this.getUnicodePageLocation(glyph / 256), width / 2.0F, italic,
         u / 256.0F, v / 256.0F, (u + width) / 256.0F, (v + 15.98F) / 256.0F);
      return (right - left) / 2.0F + 1.0F;
   }

   private void drawGlyph(ResourceLocation texture, float width, boolean italic, float u0, float v0, float u1, float v1) {
      float shear = italic ? 1.0F : 0.0F;
      float x0 = this.posX;
      float x1 = x0 + width;
      float y0 = this.posY;
      float y1 = y0 + 7.99F;

      if (!this.batchGlyphs) {
         this.bindTexture(texture);
         GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
         drawGlyphVertex(x0 + shear, y0, u0, v0);
         drawGlyphVertex(x0 - shear, y1, u0, v1);
         drawGlyphVertex(x1 + shear, y0, u1, v0);
         drawGlyphVertex(x1 - shear, y1, u1, v1);
         GL11.glEnd();
         return;
      }

      if (this.glyphTexture != texture || this.glyphBuffer.getVertexCount() == GLYPHS_PER_BATCH * 4) {
         this.flushGlyphs();
         this.glyphTexture = texture;
         this.glyphBuffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
      }

      this.glyphBuffer.pos(x0 + shear, y0, 0.0).tex(u0, v0).endVertex();
      this.glyphBuffer.pos(x0 - shear, y1, 0.0).tex(u0, v1).endVertex();
      this.glyphBuffer.pos(x1 - shear, y1, 0.0).tex(u1, v1).endVertex();
      this.glyphBuffer.pos(x1 + shear, y0, 0.0).tex(u1, v0).endVertex();
   }

   private static void drawGlyphVertex(float x, float y, float u, float v) {
      GL11.glTexCoord2f(u, v);
      GL11.glVertex3f(x, y, 0.0F);
   }

   private void flushGlyphs() {
      if (this.glyphTexture == null) {
         return;
      }

      ResourceLocation texture = this.glyphTexture;
      this.glyphTexture = null;
      this.glyphBuffer.finishDrawing();
      this.bindTexture(texture);
      GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
      try {
         if (OpenGlHelper.vboSupported) {
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
         }
         GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
         GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
         OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
         GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
         OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
         GLYPH_UPLOADER.draw(this.glyphBuffer);
      } finally {
         GL11.glPopClientAttrib();
      }
   }

   public int drawStringWithShadow(String text, float x, float y, int color) {
      return this.drawString(text, x, y, color, true);
   }

   public int drawString(String text, int x, int y, int color) {
      return this.drawString(text, (float)x, (float)y, color, false);
   }

   public int drawString(String text, float x, float y, int color, boolean dropShadow) {
      cn.hanabi.features.DisplayFeatures view = cn.hanabi.features.DisplayFeatures.current();
      if (view != null) text = view.protect(net.minecraft.client.Minecraft.getMinecraft(), text);
      if (cn.hanabi.ui.GlassSkin.text(this, text)) return cn.hanabi.ui.GlassSkin.draw(text, x, y, color);
      this.enableAlpha();
      TextShadows shadows = dropShadow ? TextShadows.current() : null;
      boolean manageBlend = this.blend || (shadows != null && shadows.passes() > 0);
      if (manageBlend) {
         GlStateManager.getBlendState(this.oldBlendState);
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
      }

      this.resetStyles();
      int i;
      if (shadows != null) {
         int alpha = (color & 0xfc000000) == 0 ? 255 : color >>> 24;
         long now = System.currentTimeMillis();
         for (int pass = 0; pass < shadows.passes(); pass++) {
            int ink = shadows.color(alpha, pass, now);
            if ((ink >>> 24) == 0) continue;
            this.resetStyles();
            this.renderString(text, x + shadows.x(pass, 1), y + shadows.y(pass, 1), ink, false, true);
         }
         this.resetStyles();
         i = this.renderString(text, x, y, color, false);
      } else if (dropShadow) {
         i = this.renderString(text, x + 1.0F, y + 1.0F, color, true);
         i = Math.max(i, this.renderString(text, x, y, color, false));
      } else {
         i = this.renderString(text, x, y, color, false);
      }

      if (manageBlend) {
         GlStateManager.setBlendState(this.oldBlendState);
      }

      return i;
   }

   private String bidiReorder(String text) {
      try {
         Bidi bidi = new Bidi(new ArabicShaping(8).shape(text), 127);
         bidi.setReorderingMode(0);
         return bidi.writeReordered(2);
      } catch (ArabicShapingException var31) {
         return text;
      }
   }

   private void resetStyles() {
      this.randomStyle = false;
      this.boldStyle = false;
      this.italicStyle = false;
      this.underlineStyle = false;
      this.strikethroughStyle = false;
   }

   private void renderStringAtPos(String text, boolean shadow, boolean uniformShadow) {
      for (int i = 0; i < text.length(); i++) {
         char c0 = text.charAt(i);
         if (c0 == 167 && i + 1 < text.length()) {
            int i1 = "0123456789abcdefklmnor".indexOf(Character.toLowerCase(text.charAt(i + 1)));
            if (i1 < 16) {
               this.randomStyle = false;
               this.boldStyle = false;
               this.strikethroughStyle = false;
               this.underlineStyle = false;
               this.italicStyle = false;
               if (i1 < 0 || i1 > 15) {
                  i1 = 15;
               }

               if (shadow) {
                  i1 += 16;
               }

               int j1 = this.colorCode[i1];
               if (Config.isCustomColors()) {
                  j1 = CustomColors.getTextColor(i1, j1);
               }

               if (!uniformShadow) {
                  this.textColor = j1;
                  this.setColor((float)(j1 >> 16) / 255.0F, (float)(j1 >> 8 & 0xFF) / 255.0F, (float)(j1 & 0xFF) / 255.0F, this.alpha);
               }
            } else if (i1 == 16) {
               this.randomStyle = true;
            } else if (i1 == 17) {
               this.boldStyle = true;
            } else if (i1 == 18) {
               this.strikethroughStyle = true;
            } else if (i1 == 19) {
               this.underlineStyle = true;
            } else if (i1 == 20) {
               this.italicStyle = true;
            } else if (i1 == 21) {
               this.randomStyle = false;
               this.boldStyle = false;
               this.strikethroughStyle = false;
               this.underlineStyle = false;
               this.italicStyle = false;
               this.setColor(this.red, this.blue, this.green, this.alpha);
            }

            i++;
         } else {
            int j = "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000"
               .indexOf(c0);
            if (this.randomStyle && j != -1) {
               int k = this.getCharWidth(c0);

               char c1;
               do {
                  j = this.fontRandom
                     .nextInt(
                        "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000"
                           .length()
                     );
                  c1 = "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000"
                     .charAt(j);
               } while (k != this.getCharWidth(c1));

               c0 = c1;
            }

            float f1 = j != -1 && !this.unicodeFlag ? this.offsetBold : 0.5F;
            boolean flag = (c0 == 0 || j == -1 || this.unicodeFlag) && shadow;
            if (flag) {
               this.posX -= f1;
               this.posY -= f1;
            }

            float f = this.renderChar(c0, this.italicStyle);
            if (flag) {
               this.posX += f1;
               this.posY += f1;
            }

            if (this.boldStyle) {
               this.posX += f1;
               if (flag) {
                  this.posX -= f1;
                  this.posY -= f1;
               }

               this.renderChar(c0, this.italicStyle);
               this.posX -= f1;
               if (flag) {
                  this.posX += f1;
                  this.posY += f1;
               }

               f += f1;
            }

            this.doDraw(f);
         }
      }
   }

   protected void doDraw(float p_doDraw_1_) {
      if (this.strikethroughStyle || this.underlineStyle) {
         this.flushGlyphs();
      }
      if (this.strikethroughStyle) {
         Tessellator tessellator = Tessellator.getInstance();
         WorldRenderer vertexbuffer = tessellator.getWorldRenderer();
         GlStateManager.disableTexture2D();
         vertexbuffer.begin(7, DefaultVertexFormats.POSITION);
         vertexbuffer.pos((double)this.posX, (double)(this.posY + (float)(this.FONT_HEIGHT / 2)), 0.0).endVertex();
         vertexbuffer.pos((double)(this.posX + p_doDraw_1_), (double)(this.posY + (float)(this.FONT_HEIGHT / 2)), 0.0)
            .endVertex();
         vertexbuffer.pos((double)(this.posX + p_doDraw_1_), (double)(this.posY + (float)(this.FONT_HEIGHT / 2) - 1.0F), 0.0)
            .endVertex();
         vertexbuffer.pos((double)this.posX, (double)(this.posY + (float)(this.FONT_HEIGHT / 2) - 1.0F), 0.0).endVertex();
         tessellator.draw();
         GlStateManager.enableTexture2D();
      }

      if (this.underlineStyle) {
         Tessellator tessellator1 = Tessellator.getInstance();
         WorldRenderer vertexbuffer1 = tessellator1.getWorldRenderer();
         GlStateManager.disableTexture2D();
         vertexbuffer1.begin(7, DefaultVertexFormats.POSITION);
         int l = this.underlineStyle ? -1 : 0;
         vertexbuffer1.pos((double)(this.posX + (float)l), (double)(this.posY + (float)this.FONT_HEIGHT), 0.0).endVertex();
         vertexbuffer1.pos((double)(this.posX + p_doDraw_1_), (double)(this.posY + (float)this.FONT_HEIGHT), 0.0).endVertex();
         vertexbuffer1.pos((double)(this.posX + p_doDraw_1_), (double)(this.posY + (float)this.FONT_HEIGHT - 1.0F), 0.0)
            .endVertex();
         vertexbuffer1.pos((double)(this.posX + (float)l), (double)(this.posY + (float)this.FONT_HEIGHT - 1.0F), 0.0)
            .endVertex();
         tessellator1.draw();
         GlStateManager.enableTexture2D();
      }

      this.posX += p_doDraw_1_;
   }

   private int renderStringAligned(String text, int x, int y, int width, int color, boolean dropShadow) {
      if (this.bidiFlag) {
         int i = this.getStringWidth(this.bidiReorder(text));
         x = x + width - i;
      }

      return this.renderString(text, (float)x, (float)y, color, dropShadow);
   }

   private int renderString(String text, float x, float y, int color, boolean dropShadow) {
      return this.renderString(text, x, y, color, dropShadow, false);
   }

   private int renderString(String text, float x, float y, int color, boolean dropShadow, boolean uniformShadow) {
      if (text == null) {
         return 0;
      } else {
         if (this.bidiFlag) {
            text = this.bidiReorder(text);
         }

         if (!uniformShadow && (color & -67108864) == 0) {
            color |= -16777216;
         }

         if (dropShadow) {
            color = (color & 16579836) >> 2 | color & 0xFF000000;
         }

         this.red = (float)(color >> 16 & 0xFF) / 255.0F;
         this.blue = (float)(color >> 8 & 0xFF) / 255.0F;
         this.green = (float)(color & 0xFF) / 255.0F;
         this.alpha = (float)(color >> 24 & 0xFF) / 255.0F;
         this.setColor(this.red, this.blue, this.green, this.alpha);
         this.posX = x;
         this.posY = y;
         this.batchGlyphs = this.gameSettings != null && this.gameSettings.ofFontBatching && !Config.isShaders() && text.length() >= 4;
         if (this.batchGlyphs && this.glyphBuffer == null) {
            this.glyphBuffer = new WorldRenderer(GLYPHS_PER_BATCH * 4 * (DefaultVertexFormats.POSITION_TEX.getNextOffset() / 4));
         }
         try {
            this.renderStringAtPos(text, dropShadow, uniformShadow);
            this.flushGlyphs();
         } finally {
            this.batchGlyphs = false;
            if (this.glyphTexture != null) {
               this.glyphTexture = null;
               this.glyphBuffer.finishDrawing();
               this.glyphBuffer.reset();
            }
         }
         return (int)this.posX;
      }
   }

   public int getStringWidth(String text) {
      cn.hanabi.features.DisplayFeatures view = cn.hanabi.features.DisplayFeatures.current();
      if (view != null) text = view.protect(net.minecraft.client.Minecraft.getMinecraft(), text);
      if (cn.hanabi.ui.GlassSkin.text(this, text)) return cn.hanabi.ui.GlassSkin.width(text);
      if (text == null) {
         return 0;
      } else {
         float i = 0.0F;
         boolean flag = false;

         for (int j = 0; j < text.length(); j++) {
            char c0 = text.charAt(j);
            float k = this.getCharWidthFloat(c0);
            if (k < 0.0F && j < text.length() - 1) {
               c0 = text.charAt(++j);
               if (c0 == 'l' || c0 == 'L') {
                  flag = true;
               } else if (c0 == 'r' || c0 == 'R') {
                  flag = false;
               }

               k = 0.0F;
            }

            i += k;
            if (flag && k > 0.0F) {
               i += this.unicodeFlag ? 1.0F : this.offsetBold;
            }
         }

         return Math.round(i);
      }
   }

   public int getCharWidth(char character) {
      if (character != 167 && cn.hanabi.ui.GlassSkin.text(this, String.valueOf(character))) return cn.hanabi.ui.GlassSkin.width(String.valueOf(character));
      return Math.round(this.getCharWidthFloat(character));
   }

   private float getCharWidthFloat(char p_getCharWidthFloat_1_) {
      if (p_getCharWidthFloat_1_ == 167) {
         return -1.0F;
      } else if (p_getCharWidthFloat_1_ != ' ' && p_getCharWidthFloat_1_ != 160) {
         int i = "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000"
            .indexOf(p_getCharWidthFloat_1_);
         if (p_getCharWidthFloat_1_ > 0 && i != -1 && !this.unicodeFlag) {
            return this.charWidthFloat[i];
         } else if (this.glyphWidth[p_getCharWidthFloat_1_] != 0) {
            int j = this.glyphWidth[p_getCharWidthFloat_1_] >>> 4;
            int k = this.glyphWidth[p_getCharWidthFloat_1_] & 15;
            if (k > 7) {
               k = 15;
               j = 0;
            }

            k++;
            return (float)((k - j) / 2 + 1);
         } else {
            return 0.0F;
         }
      } else {
         return this.charWidthFloat[32];
      }
   }

   public String trimStringToWidth(String text, int width) {
      return this.trimStringToWidth(text, width, false);
   }

   public String trimStringToWidth(String text, int width, boolean reverse) {
      if (cn.hanabi.ui.GlassSkin.text(this, text)) return cn.hanabi.ui.GlassSkin.trim(text, width, reverse);
      StringBuilder stringbuilder = new StringBuilder();
      float i = 0.0F;
      int j = reverse ? text.length() - 1 : 0;
      int k = reverse ? -1 : 1;
      boolean flag = false;
      boolean flag1 = false;

      for (int l = j; l >= 0 && l < text.length() && i < (float)width; l += k) {
         char c0 = text.charAt(l);
         float i1 = this.getCharWidthFloat(c0);
         if (flag) {
            flag = false;
            if (c0 == 'l' || c0 == 'L') {
               flag1 = true;
            } else if (c0 == 'r' || c0 == 'R') {
               flag1 = false;
            }
         } else if (i1 < 0.0F) {
            flag = true;
         } else {
            i += i1;
            if (flag1) {
               i++;
            }
         }

         if (i > (float)width) {
            break;
         }

         if (reverse) {
            stringbuilder.insert(0, c0);
         } else {
            stringbuilder.append(c0);
         }
      }

      return stringbuilder.toString();
   }

   private String trimStringNewline(String text) {
      while (text != null && text.endsWith("\n")) {
         text = text.substring(0, text.length() - 1);
      }

      return text;
   }

   public void drawSplitString(String str, int x, int y, int wrapWidth, int textColor) {
      if (this.blend) {
         GlStateManager.getBlendState(this.oldBlendState);
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
      }

      this.resetStyles();
      this.textColor = textColor;
      str = this.trimStringNewline(str);
      this.renderSplitString(str, x, y, wrapWidth, false);
      if (this.blend) {
         GlStateManager.setBlendState(this.oldBlendState);
      }
   }

   private void renderSplitString(String str, int x, int y, int wrapWidth, boolean addShadow) {
      for (String s : this.listFormattedStringToWidth(str, wrapWidth)) {
         if (cn.hanabi.ui.GlassSkin.text(this, s)) cn.hanabi.ui.GlassSkin.draw(s, x, y, this.textColor); else
         this.renderStringAligned(s, x, y, wrapWidth, this.textColor, addShadow);
         y += this.FONT_HEIGHT;
      }
   }

   public int splitStringWidth(String str, int maxLength) {
      return this.FONT_HEIGHT * this.listFormattedStringToWidth(str, maxLength).size();
   }

   public void setUnicodeFlag(boolean unicodeFlagIn) {
      this.unicodeFlag = unicodeFlagIn;
   }

   public boolean getUnicodeFlag() {
      return this.unicodeFlag;
   }

   public void setBidiFlag(boolean bidiFlagIn) {
      this.bidiFlag = bidiFlagIn;
   }

   public List<String> listFormattedStringToWidth(String str, int wrapWidth) {
      return Arrays.asList(this.wrapFormattedStringToWidth(str, wrapWidth).split("\n"));
   }

   String wrapFormattedStringToWidth(String str, int wrapWidth) {
      if (cn.hanabi.ui.GlassSkin.text(this, str)) return cn.hanabi.ui.GlassSkin.wrap(str, wrapWidth);
      if (str.length() <= 1) {
         return str;
      } else {
         int i = this.sizeStringToWidth(str, wrapWidth);
         if (str.length() <= i) {
            return str;
         } else {
            String s = str.substring(0, i);
            char c0 = str.charAt(i);
            boolean flag = c0 == ' ' || c0 == '\n';
            String s1 = getFormatFromString(s) + str.substring(i + (flag ? 1 : 0));
            return s + "\n" + this.wrapFormattedStringToWidth(s1, wrapWidth);
         }
      }
   }

   private int sizeStringToWidth(String str, int wrapWidth) {
      int i = str.length();
      float j = 0.0F;
      int k = 0;
      int l = -1;

      for (boolean flag = false; k < i; k++) {
         char c0 = str.charAt(k);
         switch (c0) {
            case '\n':
               k--;
               break;
            case ' ':
               l = k;
            default:
               j += (float)this.getCharWidth(c0);
               if (flag) {
                  j++;
               }
               break;
            case '§':
               if (k < i - 1) {
                  char c1 = str.charAt(++k);
                  if (c1 == 'l' || c1 == 'L') {
                     flag = true;
                  } else if (c1 == 'r' || c1 == 'R' || isFormatColor(c1)) {
                     flag = false;
                  }
               }
         }

         if (c0 == '\n') {
            l = ++k;
            break;
         }

         if (Math.round(j) > wrapWidth) {
            break;
         }
      }

      return k != i && l != -1 && l < k ? l : k;
   }

   private static boolean isFormatColor(char colorChar) {
      return colorChar >= '0' && colorChar <= '9' || colorChar >= 'a' && colorChar <= 'f' || colorChar >= 'A' && colorChar <= 'F';
   }

   private static boolean isFormatSpecial(char formatChar) {
      return formatChar >= 'k' && formatChar <= 'o' || formatChar >= 'K' && formatChar <= 'O' || formatChar == 'r' || formatChar == 'R';
   }

   public static String getFormatFromString(String text) {
      String s = "";
      int i = -1;
      int j = text.length();

      while ((i = text.indexOf(167, i + 1)) != -1) {
         if (i < j - 1) {
            char c0 = text.charAt(i + 1);
            if (isFormatColor(c0)) {
               s = "§" + c0;
            } else if (isFormatSpecial(c0)) {
               s = s + "§" + c0;
            }
         }
      }

      return s;
   }

   public boolean getBidiFlag() {
      return this.bidiFlag;
   }

   public int getColorCode(char character) {
      int i = "0123456789abcdef".indexOf(character);
      if (i >= 0 && i < this.colorCode.length) {
         int color = this.colorCode[i];
         if (Config.isCustomColors()) {
            color = CustomColors.getTextColor(i, color);
         }

         return color;
      } else {
         return 16777215;
      }
   }

   protected void setColor(float p_setColor_1_, float p_setColor_2_, float p_setColor_3_, float p_setColor_4_) {
      this.flushGlyphs();
      GlStateManager.color(p_setColor_1_, p_setColor_2_, p_setColor_3_, p_setColor_4_);
   }

   protected void enableAlpha() {
      GlStateManager.enableAlpha();
   }

   protected void bindTexture(ResourceLocation p_bindTexture_1_) {
      this.renderEngine.bindTexture(p_bindTexture_1_);
   }

   protected InputStream getResourceInputStream(ResourceLocation p_getResourceInputStream_1_) throws IOException {
      return Minecraft.getMinecraft().getResourceManager().getResource(p_getResourceInputStream_1_).getInputStream();
   }
}
