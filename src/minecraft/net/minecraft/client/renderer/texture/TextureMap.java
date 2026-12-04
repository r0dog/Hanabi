package net.minecraft.client.renderer.texture;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import cn.hanabi.ui.StartupScreen.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.StitcherException;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.client.resources.data.TextureMetadataSection;
import net.minecraft.crash.CrashReport;
import net.minecraft.crash.CrashReportCategory;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ReportedException;
import net.minecraft.util.ResourceLocation;
import net.optifine.BetterGrass;
import net.optifine.Config;
import net.optifine.ConnectedTextures;
import net.optifine.CustomItems;
import net.optifine.EmissiveTextures;
import net.optifine.SmartAnimations;
import net.optifine.shaders.ShadersTex;
import net.optifine.util.CounterInt;
import net.optifine.util.TextureUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class TextureMap extends AbstractTexture implements ITickableTextureObject {
   private static final boolean ENABLE_SKIP = Boolean.parseBoolean(System.getProperty("fml.skipFirstTextureLoad", "true"));
   private static final Logger logger = LogManager.getLogger();
   public static final ResourceLocation LOCATION_MISSING_TEXTURE = new ResourceLocation("missingno");
   public static final ResourceLocation locationBlocksTexture = new ResourceLocation("textures/atlas/blocks.png");
   private final List<TextureAtlasSprite> listAnimatedSprites;
   private final Map<String, TextureAtlasSprite> mapRegisteredSprites;
   private final Map<String, TextureAtlasSprite> mapUploadedSprites;
   private final String basePath;
   private final IIconCreator iconCreator;
   private int mipmapLevels;
   private final TextureAtlasSprite missingImage;
   private boolean skipFirst = false;
   private TextureAtlasSprite[] iconGrid = null;
   private int iconGridSize = -1;
   private int iconGridCountX = -1;
   private int iconGridCountY = -1;
   private double iconGridSizeU = -1.0;
   private double iconGridSizeV = -1.0;
   private CounterInt counterIndexInMap = new CounterInt(0);
   public int atlasWidth = 0;
   public int atlasHeight = 0;
   private int countAnimationsActive;
   private int frameCountAnimations;

   public TextureMap(String p_i46099_1_) {
      this(p_i46099_1_, (IIconCreator)null);
   }

   public TextureMap(String p_i5_1_, boolean p_i5_2_) {
      this(p_i5_1_, (IIconCreator)null, p_i5_2_);
   }

   public TextureMap(String p_i46100_1_, IIconCreator p_i46100_2_) {
      this(p_i46100_1_, p_i46100_2_, false);
   }

   public TextureMap(String p_i6_1_, IIconCreator p_i6_2_, boolean p_i6_3_) {
      this.listAnimatedSprites = Lists.newArrayList();
      this.mapRegisteredSprites = Maps.newHashMap();
      this.mapUploadedSprites = Maps.newHashMap();
      this.missingImage = new TextureAtlasSprite("missingno");
      this.basePath = p_i6_1_;
      this.iconCreator = p_i6_2_;
      this.skipFirst = p_i6_3_ && ENABLE_SKIP;
   }

   private void initMissingImage() {
      int size = this.getMinSpriteSize();
      int[] aint = this.getMissingImageData(size);
      this.missingImage.setIconWidth(size);
      this.missingImage.setIconHeight(size);
      int[][] aint1 = new int[this.mipmapLevels + 1][];
      aint1[0] = aint;
      this.missingImage.setFramesTextureData(Lists.<int[][]>newArrayList(aint1));
      this.missingImage.setIndexInMap(this.counterIndexInMap.nextValue());
   }

   @Override
   public void loadTexture(IResourceManager resourceManager) throws IOException {
      if (this.iconCreator != null) {
         this.loadSprites(resourceManager, this.iconCreator);
      }
   }

   public void loadSprites(IResourceManager resourceManager, IIconCreator p_174943_2_) {
      this.mapRegisteredSprites.clear();
      this.counterIndexInMap.reset();
      p_174943_2_.registerSprites(this);
      if (this.mipmapLevels >= 4) {
         this.mipmapLevels = this.detectMaxMipmapLevel(this.mapRegisteredSprites, resourceManager);
         Config.log("Mipmap levels: " + this.mipmapLevels);
      }

      this.initMissingImage();
      this.deleteGlTexture();
      this.loadTextureAtlas(resourceManager);
   }

   public void loadTextureAtlas(IResourceManager resourceManager) {
      Config.dbg("Multitexture: " + Config.isMultiTexture());
      if (Config.isMultiTexture()) {
         for (TextureAtlasSprite ts : this.mapUploadedSprites.values()) {
            ts.deleteSpriteTexture();
         }
      }

      ConnectedTextures.updateIcons(this);
      CustomItems.updateIcons(this);
      BetterGrass.updateIcons(this);
      int i = TextureUtils.getGLMaximumTextureSize();
      Stitcher stitcher = new Stitcher(i, i, true, 0, this.mipmapLevels);
      this.mapUploadedSprites.clear();
      this.listAnimatedSprites.clear();
      int j = Integer.MAX_VALUE;
      int minSpriteSize = this.getMinSpriteSize();
      this.iconGridSize = minSpriteSize;
      int k = 1 << this.mipmapLevels;
      int countCustomLoader = 0;
      int countCustomLoaderSkipped = 0;

      int spritesRead = 0;
      for (Entry<String, TextureAtlasSprite> entry : this.mapRegisteredSprites.entrySet()) {
         if (!this.skipFirst) {
            Minecraft.reportStartupProgress(Stage.TEXTURES, spritesRead++, this.mapRegisteredSprites.size());
            TextureAtlasSprite textureatlassprite = entry.getValue();
            ResourceLocation resourcelocation = new ResourceLocation(textureatlassprite.getIconName());
            ResourceLocation resourcelocation1 = this.completeResourceLocation(resourcelocation, 0);
            textureatlassprite.updateIndexInMap(this.counterIndexInMap);
            if (textureatlassprite.hasCustomLoader(resourceManager, resourcelocation)) {
               if (!textureatlassprite.load(resourceManager, resourcelocation)) {
                  j = Math.min(j, Math.min(textureatlassprite.getIconWidth(), textureatlassprite.getIconHeight()));
                  stitcher.addSprite(textureatlassprite);
                  Config.detail("Custom loader (skipped): " + textureatlassprite);
                  countCustomLoaderSkipped++;
               }

               Config.detail("Custom loader: " + textureatlassprite);
               countCustomLoader++;
            } else {
               try {
                  IResource iresource = resourceManager.getResource(resourcelocation1);
                  BufferedImage[] abufferedimage = new BufferedImage[1 + this.mipmapLevels];
                  abufferedimage[0] = TextureUtil.readBufferedImage(iresource.getInputStream());
                  int ws = abufferedimage[0].getWidth();
                  int hs = abufferedimage[0].getHeight();
                  if (ws < 1 || hs < 1) {
                     Config.warn("Invalid sprite size: " + textureatlassprite);
                     continue;
                  }

                  if (ws < minSpriteSize || this.mipmapLevels > 0) {
                     int ws2 = this.mipmapLevels > 0 ? TextureUtils.scaleToGrid(ws, minSpriteSize) : TextureUtils.scaleToMin(ws, minSpriteSize);
                     if (ws2 != ws) {
                        if (!TextureUtils.isPowerOfTwo(ws)) {
                           Config.log("Scaled non power of 2: " + textureatlassprite.getIconName() + ", " + ws + " -> " + ws2);
                        } else {
                           Config.log("Scaled too small texture: " + textureatlassprite.getIconName() + ", " + ws + " -> " + ws2);
                        }

                        int hs2 = hs * ws2 / ws;
                        abufferedimage[0] = TextureUtils.scaleImage(abufferedimage[0], ws2);
                     }
                  }

                  TextureMetadataSection texturemetadatasection = iresource.getMetadata("texture");
                  if (texturemetadatasection != null) {
                     List<Integer> list = texturemetadatasection.getListMipmaps();
                     if (!list.isEmpty()) {
                        int l = abufferedimage[0].getWidth();
                        int i1 = abufferedimage[0].getHeight();
                        if (MathHelper.roundUpToPowerOfTwo(l) != l || MathHelper.roundUpToPowerOfTwo(i1) != i1) {
                           throw new RuntimeException("Unable to load extra miplevels, source-texture is not power of two");
                        }
                     }

                     for (int i2 : list) {
                        if (i2 > 0 && i2 < abufferedimage.length - 1 && abufferedimage[i2] == null) {
                           ResourceLocation resourcelocation2 = this.completeResourceLocation(resourcelocation, i2);

                           try {
                              abufferedimage[i2] = TextureUtil.readBufferedImage(resourceManager.getResource(resourcelocation2).getInputStream());
                           } catch (IOException var29) {
                              logger.error("Unable to load miplevel {} from: {}", i2, resourcelocation2, var29);
                           }
                        }
                     }
                  }

                  AnimationMetadataSection animationmetadatasection = iresource.getMetadata("animation");
                  textureatlassprite.loadSprite(abufferedimage, animationmetadatasection);
               } catch (RuntimeException var30) {
                  logger.error("Unable to parse metadata from " + resourcelocation1, var30);
                  continue;
               } catch (IOException var31) {
                  logger.error("Using missing texture, unable to load " + resourcelocation1 + ", " + var31.getClass().getName());
                  continue;
               }

               j = Math.min(j, Math.min(textureatlassprite.getIconWidth(), textureatlassprite.getIconHeight()));
               int l1 = Math.min(Integer.lowestOneBit(textureatlassprite.getIconWidth()), Integer.lowestOneBit(textureatlassprite.getIconHeight()));
               if (l1 < k) {
                  logger.warn(
                     "Texture {} with size {}x{} limits mip level from {} to {}",
                     resourcelocation1,
                     textureatlassprite.getIconWidth(),
                     textureatlassprite.getIconHeight(),
                     MathHelper.calculateLogBaseTwo(k),
                     MathHelper.calculateLogBaseTwo(l1)
                  );
                  k = l1;
               }

               stitcher.addSprite(textureatlassprite);
            }
            continue;
         }
         break;
      }

      if (countCustomLoader > 0) {
         Config.dbg("Custom loader sprites: " + countCustomLoader);
      }

      if (countCustomLoaderSkipped > 0) {
         Config.dbg("Custom loader sprites (skipped): " + countCustomLoaderSkipped);
      }

      int j1 = Math.min(j, k);
      int k1 = MathHelper.calculateLogBaseTwo(j1);
      if (k1 < 0) {
         k1 = 0;
      }

      if (k1 < this.mipmapLevels) {
         logger.warn("{}: dropping miplevel from {} to {}, because of minimum power of two: {}", this.basePath, this.mipmapLevels, k1, j1);
         this.mipmapLevels = k1;
      }

      int mipmaps = 0;
      for (final TextureAtlasSprite textureatlassprite1 : this.mapRegisteredSprites.values()) {
         Minecraft.reportStartupProgress(Stage.MIPMAPS, mipmaps++, this.mapRegisteredSprites.size());
         if (this.skipFirst) {
            break;
         }

         try {
            textureatlassprite1.generateMipmaps(this.mipmapLevels);
         } catch (Throwable var28) {
            CrashReport crashreport = CrashReport.makeCrashReport(var28, "Applying mipmap");
            CrashReportCategory crashreportcategory = crashreport.makeCategory("Sprite being mipmapped");
            crashreportcategory.addCrashSectionCallable("Sprite name", new Callable<String>() {
               public String call() throws Exception {
                  return textureatlassprite1.getIconName();
               }
            });
            crashreportcategory.addCrashSectionCallable("Sprite size", new Callable<String>() {
               public String call() throws Exception {
                  return textureatlassprite1.getIconWidth() + " x " + textureatlassprite1.getIconHeight();
               }
            });
            crashreportcategory.addCrashSectionCallable("Sprite frames", new Callable<String>() {
               public String call() throws Exception {
                  return textureatlassprite1.getFrameCount() + " frames";
               }
            });
            crashreportcategory.addCrashSection("Mipmap levels", this.mipmapLevels);
            throw new ReportedException(crashreport);
         }
      }

      this.missingImage.generateMipmaps(this.mipmapLevels);
      stitcher.addSprite(this.missingImage);
      this.skipFirst = false;

      try {
         stitcher.doStitch();
      } catch (StitcherException var27) {
         throw var27;
      }

      logger.info("Created: {}x{} {}-atlas", stitcher.getCurrentWidth(), stitcher.getCurrentHeight(), this.basePath);
      if (Config.isShaders()) {
         ShadersTex.allocateTextureMap(this.getGlTextureId(), this.mipmapLevels, stitcher.getCurrentWidth(), stitcher.getCurrentHeight(), stitcher, this);
      } else {
         TextureUtil.allocateTextureImpl(this.getGlTextureId(), this.mipmapLevels, stitcher.getCurrentWidth(), stitcher.getCurrentHeight());
      }

      Map<String, TextureAtlasSprite> map = Maps.newHashMap(this.mapRegisteredSprites);

      for (TextureAtlasSprite textureatlassprite2 : stitcher.getStichSlots()) {
         String s = textureatlassprite2.getIconName();
         map.remove(s);
         this.mapUploadedSprites.put(s, textureatlassprite2);

         try {
            if (Config.isShaders()) {
               ShadersTex.uploadTexSubForLoadAtlas(
                  this,
                  textureatlassprite2.getIconName(),
                  textureatlassprite2.getFrameTextureData(0),
                  textureatlassprite2.getIconWidth(),
                  textureatlassprite2.getIconHeight(),
                  textureatlassprite2.getOriginX(),
                  textureatlassprite2.getOriginY(),
                  false,
                  false
               );
            } else {
               TextureUtil.uploadTextureMipmap(
                  textureatlassprite2.getFrameTextureData(0),
                  textureatlassprite2.getIconWidth(),
                  textureatlassprite2.getIconHeight(),
                  textureatlassprite2.getOriginX(),
                  textureatlassprite2.getOriginY(),
                  false,
                  false
               );
            }
         } catch (Throwable var26) {
            CrashReport crashreport1 = CrashReport.makeCrashReport(var26, "Stitching texture atlas");
            CrashReportCategory crashreportcategory1 = crashreport1.makeCategory("Texture being stitched together");
            crashreportcategory1.addCrashSection("Atlas path", this.basePath);
            crashreportcategory1.addCrashSection("Sprite", textureatlassprite2);
            throw new ReportedException(crashreport1);
         }

         if (textureatlassprite2.hasAnimationMetadata()) {
            textureatlassprite2.setAnimationIndex(this.listAnimatedSprites.size());
            this.listAnimatedSprites.add(textureatlassprite2);
         }
      }

      for (TextureAtlasSprite textureatlassprite3 : map.values()) {
         textureatlassprite3.copyFrom(this.missingImage);
      }

      Config.log("Animated sprites: " + this.listAnimatedSprites.size());
      if (Config.isMultiTexture()) {
         int sheetWidth = stitcher.getCurrentWidth();
         int sheetHeight = stitcher.getCurrentHeight();

         for (TextureAtlasSprite tas : stitcher.getStichSlots()) {
            tas.sheetWidth = sheetWidth;
            tas.sheetHeight = sheetHeight;
            tas.mipmapLevels = this.mipmapLevels;
            TextureAtlasSprite ss = tas.spriteSingle;
            if (ss != null) {
               if (ss.getIconWidth() <= 0) {
                  ss.setIconWidth(tas.getIconWidth());
                  ss.setIconHeight(tas.getIconHeight());
                  ss.initSprite(tas.getIconWidth(), tas.getIconHeight(), 0, 0, false);
                  ss.clearFramesTextureData();
                  List<int[][]> frameDatas = tas.getFramesTextureData();
                  ss.setFramesTextureData(frameDatas);
                  ss.setAnimationMetadata(tas.getAnimationMetadata());
               }

               ss.sheetWidth = sheetWidth;
               ss.sheetHeight = sheetHeight;
               ss.mipmapLevels = this.mipmapLevels;
               ss.setAnimationIndex(tas.getAnimationIndex());
               tas.bindSpriteTexture();
               boolean texBlur = false;
               boolean texClamp = true;

               try {
                  TextureUtil.uploadTextureMipmap(
                     ss.getFrameTextureData(0), ss.getIconWidth(), ss.getIconHeight(), ss.getOriginX(), ss.getOriginY(), texBlur, texClamp
                  );
               } catch (Exception var25) {
                  Config.dbg("Error uploading sprite single: " + ss + ", parent: " + tas);
                  var25.printStackTrace();
               }
            }
         }

         Config.getMinecraft().getTextureManager().bindTexture(locationBlocksTexture);
      }
      this.updateIconGrid(stitcher.getCurrentWidth(), stitcher.getCurrentHeight());
      if (Config.equals(System.getProperty("saveTextureMap"), "true")) {
         Config.dbg("Exporting texture map: " + this.basePath);
         TextureUtils.saveGlTexture(
            "debug/" + this.basePath.replaceAll("/", "_"), this.getGlTextureId(), this.mipmapLevels, stitcher.getCurrentWidth(), stitcher.getCurrentHeight()
         );
      }
   }

   public ResourceLocation completeResourceLocation(ResourceLocation p_completeResourceLocation_1_) {
      return this.completeResourceLocation(p_completeResourceLocation_1_, 0);
   }

   public ResourceLocation completeResourceLocation(ResourceLocation location, int p_147634_2_) {
      if (this.isAbsoluteLocation(location)) {
         return new ResourceLocation(location.getResourceDomain(), location.getResourcePath() + ".png");
      } else {
         return p_147634_2_ == 0
            ? new ResourceLocation(location.getResourceDomain(), String.format("%s/%s%s", this.basePath, location.getResourcePath(), ".png"))
            : new ResourceLocation(
               location.getResourceDomain(), String.format("%s/mipmaps/%s.%d%s", this.basePath, location.getResourcePath(), p_147634_2_, ".png")
            );
      }
   }

   public TextureAtlasSprite getAtlasSprite(String iconName) {
      TextureAtlasSprite textureatlassprite = this.mapUploadedSprites.get(iconName);
      if (textureatlassprite == null) {
         textureatlassprite = this.missingImage;
      }

      return textureatlassprite;
   }

   public void updateAnimations() {
      boolean hasNormal = false;
      boolean hasSpecular = false;
      TextureUtil.bindTexture(this.getGlTextureId());
      int countActive = 0;

      for (TextureAtlasSprite textureatlassprite : this.listAnimatedSprites) {
         if (this.isTerrainAnimationActive(textureatlassprite)) {
            textureatlassprite.updateAnimation();
            if (textureatlassprite.isAnimationActive()) {
               countActive++;
            }

            if (textureatlassprite.spriteNormal != null) {
               hasNormal = true;
            }

            if (textureatlassprite.spriteSpecular != null) {
               hasSpecular = true;
            }
         }
      }

      if (Config.isMultiTexture()) {
         for (TextureAtlasSprite ts : this.listAnimatedSprites) {
            if (this.isTerrainAnimationActive(ts)) {
               TextureAtlasSprite spriteSingle = ts.spriteSingle;
               if (spriteSingle != null) {
                  if (ts == TextureUtils.iconClock || ts == TextureUtils.iconCompass) {
                     spriteSingle.frameCounter = ts.frameCounter;
                  }

                  ts.bindSpriteTexture();
                  spriteSingle.updateAnimation();
                  if (spriteSingle.isAnimationActive()) {
                     countActive++;
                  }
               }
            }
         }

         TextureUtil.bindTexture(this.getGlTextureId());
      }

      if (Config.isShaders()) {
         if (hasNormal) {
            TextureUtil.bindTexture(this.getMultiTexID().norm);

            for (TextureAtlasSprite textureatlasspritex : this.listAnimatedSprites) {
               if (textureatlasspritex.spriteNormal != null && this.isTerrainAnimationActive(textureatlasspritex)) {
                  if (textureatlasspritex == TextureUtils.iconClock || textureatlasspritex == TextureUtils.iconCompass) {
                     textureatlasspritex.spriteNormal.frameCounter = textureatlasspritex.frameCounter;
                  }

                  textureatlasspritex.spriteNormal.updateAnimation();
                  if (textureatlasspritex.spriteNormal.isAnimationActive()) {
                     countActive++;
                  }
               }
            }
         }

         if (hasSpecular) {
            TextureUtil.bindTexture(this.getMultiTexID().spec);

            for (TextureAtlasSprite textureatlasspritexx : this.listAnimatedSprites) {
               if (textureatlasspritexx.spriteSpecular != null && this.isTerrainAnimationActive(textureatlasspritexx)) {
                  if (textureatlasspritexx == TextureUtils.iconClock || textureatlasspritexx == TextureUtils.iconCompass) {
                     textureatlasspritexx.spriteNormal.frameCounter = textureatlasspritexx.frameCounter;
                  }

                  textureatlasspritexx.spriteSpecular.updateAnimation();
                  if (textureatlasspritexx.spriteSpecular.isAnimationActive()) {
                     countActive++;
                  }
               }
            }
         }

         if (hasNormal || hasSpecular) {
            TextureUtil.bindTexture(this.getGlTextureId());
         }
      }

      int frameCount = Config.getMinecraft().entityRenderer.frameCount;
      if (frameCount != this.frameCountAnimations) {
         this.countAnimationsActive = countActive;
         this.frameCountAnimations = frameCount;
      }

      if (SmartAnimations.isActive()) {
         SmartAnimations.resetSpritesRendered();
      }
   }

   public TextureAtlasSprite registerSprite(ResourceLocation location) {
      if (location == null) {
         throw new IllegalArgumentException("Location cannot be null!");
      } else {
         TextureAtlasSprite textureatlassprite = this.mapRegisteredSprites.get(location.toString());
         if (textureatlassprite == null) {
            textureatlassprite = TextureAtlasSprite.makeAtlasSprite(location);
            this.mapRegisteredSprites.put(location.toString(), textureatlassprite);
            textureatlassprite.updateIndexInMap(this.counterIndexInMap);
            if (Config.isEmissiveTextures()) {
               this.checkEmissive(location, textureatlassprite);
            }
         }

         return textureatlassprite;
      }
   }

   @Override
   public void tick() {
      this.updateAnimations();
   }

   public void setMipmapLevels(int mipmapLevelsIn) {
      this.mipmapLevels = mipmapLevelsIn;
   }

   public TextureAtlasSprite getMissingSprite() {
      return this.missingImage;
   }

   public TextureAtlasSprite getTextureExtry(String p_getTextureExtry_1_) {
      return this.mapRegisteredSprites.get(p_getTextureExtry_1_);
   }

   public boolean setTextureEntry(String p_setTextureEntry_1_, TextureAtlasSprite p_setTextureEntry_2_) {
      if (!this.mapRegisteredSprites.containsKey(p_setTextureEntry_1_)) {
         this.mapRegisteredSprites.put(p_setTextureEntry_1_, p_setTextureEntry_2_);
         p_setTextureEntry_2_.updateIndexInMap(this.counterIndexInMap);
         return true;
      } else {
         return false;
      }
   }

   public boolean setTextureEntry(TextureAtlasSprite p_setTextureEntry_1_) {
      return this.setTextureEntry(p_setTextureEntry_1_.getIconName(), p_setTextureEntry_1_);
   }

   public String getBasePath() {
      return this.basePath;
   }

   public int getMipmapLevels() {
      return this.mipmapLevels;
   }

   private boolean isAbsoluteLocation(ResourceLocation p_isAbsoluteLocation_1_) {
      String path = p_isAbsoluteLocation_1_.getResourcePath();
      return this.isAbsoluteLocationPath(path);
   }

   private boolean isAbsoluteLocationPath(String p_isAbsoluteLocationPath_1_) {
      String path = p_isAbsoluteLocationPath_1_.toLowerCase();
      return path.startsWith("mcpatcher/") || path.startsWith("optifine/");
   }

   public TextureAtlasSprite getSpriteSafe(String p_getSpriteSafe_1_) {
      ResourceLocation loc = new ResourceLocation(p_getSpriteSafe_1_);
      return this.mapRegisteredSprites.get(loc.toString());
   }

   public TextureAtlasSprite getRegisteredSprite(ResourceLocation p_getRegisteredSprite_1_) {
      return this.mapRegisteredSprites.get(p_getRegisteredSprite_1_.toString());
   }

   private boolean isTerrainAnimationActive(TextureAtlasSprite p_isTerrainAnimationActive_1_) {
      if (p_isTerrainAnimationActive_1_ == TextureUtils.iconWaterStill || p_isTerrainAnimationActive_1_ == TextureUtils.iconWaterFlow) {
         return Config.isAnimatedWater();
      } else if (p_isTerrainAnimationActive_1_ == TextureUtils.iconLavaStill || p_isTerrainAnimationActive_1_ == TextureUtils.iconLavaFlow) {
         return Config.isAnimatedLava();
      } else if (p_isTerrainAnimationActive_1_ == TextureUtils.iconFireLayer0 || p_isTerrainAnimationActive_1_ == TextureUtils.iconFireLayer1) {
         return Config.isAnimatedFire();
      } else if (p_isTerrainAnimationActive_1_ == TextureUtils.iconPortal) {
         return Config.isAnimatedPortal();
      } else {
         return p_isTerrainAnimationActive_1_ != TextureUtils.iconClock && p_isTerrainAnimationActive_1_ != TextureUtils.iconCompass
            ? Config.isAnimatedTerrain()
            : true;
      }
   }

   public int getCountRegisteredSprites() {
      return this.counterIndexInMap.getValue();
   }

   private int detectMaxMipmapLevel(Map<String, TextureAtlasSprite> p_detectMaxMipmapLevel_1_, IResourceManager p_detectMaxMipmapLevel_2_) {
      int minSize = this.detectMinimumSpriteSize(p_detectMaxMipmapLevel_1_, p_detectMaxMipmapLevel_2_, 20);
      if (minSize < 16) {
         minSize = 16;
      }

      minSize = MathHelper.roundUpToPowerOfTwo(minSize);
      if (minSize > 16) {
         Config.log("Sprite size: " + minSize);
      }

      int minLevel = MathHelper.calculateLogBaseTwo(minSize);
      if (minLevel < 4) {
         minLevel = 4;
      }

      return minLevel;
   }

   private int detectMinimumSpriteSize(Map<String, TextureAtlasSprite> sprites, IResourceManager resources, int percentile) {
      Map<Integer, Integer> sizeCounts = new TreeMap<>();
      int countSprites = 0;
      int examined = 0;
      for (TextureAtlasSprite sprite : sprites.values()) {
         Minecraft.reportStartupProgress(Stage.TEXTURE_SIZES, examined++, sprites.size());
         ResourceLocation location = new ResourceLocation(sprite.getIconName());
         if (sprite.hasCustomLoader(resources, location)) {
            continue;
         }

         try {
            IResource resource = resources.getResource(this.completeResourceLocation(location));
            if (resource == null) {
               continue;
            }
            Dimension dimensions;
            try (InputStream input = resource.getInputStream()) {
               if (input == null) {
                  continue;
               }
               dimensions = TextureUtils.getImageSize(input, "png");
            }
            if (dimensions != null) {
               int width = MathHelper.roundUpToPowerOfTwo(dimensions.width);
               sizeCounts.put(width, sizeCounts.getOrDefault(width, 0) + 1);
               countSprites++;
            }
         } catch (Exception ignored) {
            // Sprites with unreadable headers do not participate in mipmap selection.
         }
      }

      int threshold = countSprites * percentile / 100;
      int count = 0;
      int minSize = 16;
      for (Entry<Integer, Integer> size : sizeCounts.entrySet()) {
         minSize = Math.max(minSize, size.getKey());
         count += size.getValue();
         if (count > threshold) {
            break;
         }
      }
      return minSize;
   }

   private int getMinSpriteSize() {
      int minSize = 1 << this.mipmapLevels;
      if (minSize < 8) {
         minSize = 8;
      }

      return minSize;
   }

   private int[] getMissingImageData(int p_getMissingImageData_1_) {
      BufferedImage bi = new BufferedImage(16, 16, 2);
      bi.setRGB(0, 0, 16, 16, TextureUtil.missingTextureData, 0, 16);
      BufferedImage bi2 = TextureUtils.scaleImage(bi, p_getMissingImageData_1_);
      int[] data = new int[p_getMissingImageData_1_ * p_getMissingImageData_1_];
      bi2.getRGB(0, 0, p_getMissingImageData_1_, p_getMissingImageData_1_, data, 0, p_getMissingImageData_1_);
      return data;
   }

   public boolean isTextureBound() {
      int boundTexId = GlStateManager.getBoundTexture();
      int texId = this.getGlTextureId();
      return boundTexId == texId;
   }

   private void updateIconGrid(int p_updateIconGrid_1_, int p_updateIconGrid_2_) {
      this.iconGridCountX = -1;
      this.iconGridCountY = -1;
      this.iconGrid = null;
      if (this.iconGridSize > 0) {
         this.iconGridCountX = p_updateIconGrid_1_ / this.iconGridSize;
         this.iconGridCountY = p_updateIconGrid_2_ / this.iconGridSize;
         this.iconGrid = new TextureAtlasSprite[this.iconGridCountX * this.iconGridCountY];
         this.iconGridSizeU = 1.0 / (double)this.iconGridCountX;
         this.iconGridSizeV = 1.0 / (double)this.iconGridCountY;

         for (TextureAtlasSprite ts : this.mapUploadedSprites.values()) {
            double deltaU = 0.5 / (double)p_updateIconGrid_1_;
            double deltaV = 0.5 / (double)p_updateIconGrid_2_;
            double uMin = (double)Math.min(ts.getMinU(), ts.getMaxU()) + deltaU;
            double vMin = (double)Math.min(ts.getMinV(), ts.getMaxV()) + deltaV;
            double uMax = (double)Math.max(ts.getMinU(), ts.getMaxU()) - deltaU;
            double vMax = (double)Math.max(ts.getMinV(), ts.getMaxV()) - deltaV;
            int iuMin = (int)(uMin / this.iconGridSizeU);
            int ivMin = (int)(vMin / this.iconGridSizeV);
            int iuMax = (int)(uMax / this.iconGridSizeU);
            int ivMax = (int)(vMax / this.iconGridSizeV);

            for (int iu = iuMin; iu <= iuMax; iu++) {
               if (iu >= 0 && iu < this.iconGridCountX) {
                  for (int iv = ivMin; iv <= ivMax; iv++) {
                     if (iv >= 0 && iv < this.iconGridCountX) {
                        int index = iv * this.iconGridCountX + iu;
                        this.iconGrid[index] = ts;
                     } else {
                        Config.warn("Invalid grid V: " + iv + ", icon: " + ts.getIconName());
                     }
                  }
               } else {
                  Config.warn("Invalid grid U: " + iu + ", icon: " + ts.getIconName());
               }
            }
         }
      }
   }

   public TextureAtlasSprite getIconByUV(double p_getIconByUV_1_, double p_getIconByUV_3_) {
      if (this.iconGrid == null) {
         return null;
      } else {
         int iu = (int)(p_getIconByUV_1_ / this.iconGridSizeU);
         int iv = (int)(p_getIconByUV_3_ / this.iconGridSizeV);
         int index = iv * this.iconGridCountX + iu;
         return index >= 0 && index <= this.iconGrid.length ? this.iconGrid[index] : null;
      }
   }

   private void checkEmissive(ResourceLocation p_checkEmissive_1_, TextureAtlasSprite p_checkEmissive_2_) {
      String suffixEm = EmissiveTextures.getSuffixEmissive();
      if (suffixEm != null) {
         if (!p_checkEmissive_1_.getResourcePath().endsWith(suffixEm)) {
            ResourceLocation locSpriteEm = new ResourceLocation(p_checkEmissive_1_.getResourceDomain(), p_checkEmissive_1_.getResourcePath() + suffixEm);
            ResourceLocation locPngEm = this.completeResourceLocation(locSpriteEm);
            if (Config.hasResource(locPngEm)) {
               TextureAtlasSprite spriteEmissive = this.registerSprite(locSpriteEm);
               spriteEmissive.isEmissive = true;
               p_checkEmissive_2_.spriteEmissive = spriteEmissive;
            }
         }
      }
   }

   public int getCountAnimations() {
      return this.listAnimatedSprites.size();
   }

   public int getCountAnimationsActive() {
      return this.countAnimationsActive;
   }
}
