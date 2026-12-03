package net.minecraft.client.renderer.block.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.optifine.Config;
import net.optifine.model.QuadBounds;

public class BakedQuad {
   protected int[] vertexData;
   protected final int tintIndex;
   protected EnumFacing face;
   protected TextureAtlasSprite sprite;
   private int[] vertexDataSingle = null;
   private QuadBounds quadBounds;
   private boolean quadEmissiveChecked;
   private BakedQuad quadEmissive;

   public BakedQuad(int[] p_i3_1_, int p_i3_2_, EnumFacing p_i3_3_, TextureAtlasSprite p_i3_4_) {
      this.vertexData = p_i3_1_;
      this.tintIndex = p_i3_2_;
      this.face = p_i3_3_;
      this.sprite = p_i3_4_;
      this.fixVertexData();
   }

   public BakedQuad(int[] p_i46232_1_, int p_i46232_2_, EnumFacing p_i46232_3_) {
      this.vertexData = p_i46232_1_;
      this.tintIndex = p_i46232_2_;
      this.face = p_i46232_3_;
      this.fixVertexData();
   }

   public TextureAtlasSprite getSprite() {
      if (this.sprite == null) {
         this.sprite = getSpriteByUv(this.getVertexData());
      }

      return this.sprite;
   }

   public int[] getVertexData() {
      this.fixVertexData();
      return this.vertexData;
   }

   public boolean hasTintIndex() {
      return this.tintIndex != -1;
   }

   public int getTintIndex() {
      return this.tintIndex;
   }

   public EnumFacing getFace() {
      if (this.face == null) {
         this.face = FaceBakery.getFacingFromVertexData(this.getVertexData());
      }

      return this.face;
   }

   public int[] getVertexDataSingle() {
      if (this.vertexDataSingle == null) {
         this.vertexDataSingle = makeVertexDataSingle(this.getVertexData(), this.getSprite());
      }

      return this.vertexDataSingle;
   }

   private static int[] makeVertexDataSingle(int[] p_makeVertexDataSingle_0_, TextureAtlasSprite p_makeVertexDataSingle_1_) {
      int[] vdSingle = (int[])p_makeVertexDataSingle_0_.clone();
      int step = vdSingle.length / 4;

      for (int i = 0; i < 4; i++) {
         int pos = i * step;
         float tu = Float.intBitsToFloat(vdSingle[pos + 4]);
         float tv = Float.intBitsToFloat(vdSingle[pos + 4 + 1]);
         float u = p_makeVertexDataSingle_1_.toSingleU(tu);
         float v = p_makeVertexDataSingle_1_.toSingleV(tv);
         vdSingle[pos + 4] = Float.floatToRawIntBits(u);
         vdSingle[pos + 4 + 1] = Float.floatToRawIntBits(v);
      }

      return vdSingle;
   }

   private static TextureAtlasSprite getSpriteByUv(int[] p_getSpriteByUv_0_) {
      float uMin = 1.0F;
      float vMin = 1.0F;
      float uMax = 0.0F;
      float vMax = 0.0F;
      int step = p_getSpriteByUv_0_.length / 4;

      for (int i = 0; i < 4; i++) {
         int pos = i * step;
         float tu = Float.intBitsToFloat(p_getSpriteByUv_0_[pos + 4]);
         float tv = Float.intBitsToFloat(p_getSpriteByUv_0_[pos + 4 + 1]);
         uMin = Math.min(uMin, tu);
         vMin = Math.min(vMin, tv);
         uMax = Math.max(uMax, tu);
         vMax = Math.max(vMax, tv);
      }

      float uMid = (uMin + uMax) / 2.0F;
      float vMid = (vMin + vMax) / 2.0F;
      return Minecraft.getMinecraft().getTextureMapBlocks().getIconByUV((double)uMid, (double)vMid);
   }

   protected void fixVertexData() {
      if (Config.isShaders()) {
         if (this.vertexData.length == 28) {
            this.vertexData = expandVertexData(this.vertexData);
         }
      } else if (this.vertexData.length == 56) {
         this.vertexData = compactVertexData(this.vertexData);
      }
   }

   private static int[] expandVertexData(int[] p_expandVertexData_0_) {
      int step = p_expandVertexData_0_.length / 4;
      int stepNew = step * 2;
      int[] vdNew = new int[stepNew * 4];

      for (int i = 0; i < 4; i++) {
         System.arraycopy(p_expandVertexData_0_, i * step, vdNew, i * stepNew, step);
      }

      return vdNew;
   }

   private static int[] compactVertexData(int[] p_compactVertexData_0_) {
      int step = p_compactVertexData_0_.length / 4;
      int stepNew = step / 2;
      int[] vdNew = new int[stepNew * 4];

      for (int i = 0; i < 4; i++) {
         System.arraycopy(p_compactVertexData_0_, i * step, vdNew, i * stepNew, stepNew);
      }

      return vdNew;
   }

   public QuadBounds getQuadBounds() {
      if (this.quadBounds == null) {
         this.quadBounds = new QuadBounds(this.getVertexData());
      }

      return this.quadBounds;
   }

   public float getMidX() {
      QuadBounds qb = this.getQuadBounds();
      return (qb.getMaxX() + qb.getMinX()) / 2.0F;
   }

   public double getMidY() {
      QuadBounds qb = this.getQuadBounds();
      return (double)((qb.getMaxY() + qb.getMinY()) / 2.0F);
   }

   public double getMidZ() {
      QuadBounds qb = this.getQuadBounds();
      return (double)((qb.getMaxZ() + qb.getMinZ()) / 2.0F);
   }

   public boolean isFaceQuad() {
      QuadBounds qb = this.getQuadBounds();
      return qb.isFaceQuad(this.face);
   }

   public boolean isFullQuad() {
      QuadBounds qb = this.getQuadBounds();
      return qb.isFullQuad(this.face);
   }

   public boolean isFullFaceQuad() {
      return this.isFullQuad() && this.isFaceQuad();
   }

   public BakedQuad getQuadEmissive() {
      if (this.quadEmissiveChecked) {
         return this.quadEmissive;
      } else {
         if (this.quadEmissive == null && this.sprite != null && this.sprite.spriteEmissive != null) {
            this.quadEmissive = new BreakingFour(this, this.sprite.spriteEmissive);
         }

         this.quadEmissiveChecked = true;
         return this.quadEmissive;
      }
   }

   @Override
   public String toString() {
      return "vertex: " + this.vertexData.length / 7 + ", tint: " + this.tintIndex + ", facing: " + this.face + ", sprite: " + this.sprite;
   }
}
