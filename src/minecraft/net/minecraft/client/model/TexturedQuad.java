package net.minecraft.client.model;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.Vec3;
import net.optifine.Config;
import net.optifine.shaders.SVertexFormat;

public class TexturedQuad {
   public PositionTextureVertex[] vertexPositions;
   public int nVertices;
   private boolean invertNormal;

   public TexturedQuad(PositionTextureVertex[] p_i46364_1_) {
      this.vertexPositions = p_i46364_1_;
      this.nVertices = p_i46364_1_.length;
   }

   public TexturedQuad(PositionTextureVertex[] p_i1153_1_, int p_i1153_2_, int p_i1153_3_, int p_i1153_4_, int p_i1153_5_, float p_i1153_6_, float p_i1153_7_) {
      this(p_i1153_1_);
      float f = 0.0F / p_i1153_6_;
      float f1 = 0.0F / p_i1153_7_;
      p_i1153_1_[0] = p_i1153_1_[0].setTexturePosition((float)p_i1153_4_ / p_i1153_6_ - f, (float)p_i1153_3_ / p_i1153_7_ + f1);
      p_i1153_1_[1] = p_i1153_1_[1].setTexturePosition((float)p_i1153_2_ / p_i1153_6_ + f, (float)p_i1153_3_ / p_i1153_7_ + f1);
      p_i1153_1_[2] = p_i1153_1_[2].setTexturePosition((float)p_i1153_2_ / p_i1153_6_ + f, (float)p_i1153_5_ / p_i1153_7_ - f1);
      p_i1153_1_[3] = p_i1153_1_[3].setTexturePosition((float)p_i1153_4_ / p_i1153_6_ - f, (float)p_i1153_5_ / p_i1153_7_ - f1);
   }

   public void flipFace() {
      PositionTextureVertex[] apositiontexturevertex = new PositionTextureVertex[this.vertexPositions.length];

      for (int i = 0; i < this.vertexPositions.length; i++) {
         apositiontexturevertex[i] = this.vertexPositions[this.vertexPositions.length - i - 1];
      }

      this.vertexPositions = apositiontexturevertex;
   }

   public void draw(WorldRenderer renderer, float scale) {
      Vec3 vec3 = this.vertexPositions[1].vector3D.subtractReverse(this.vertexPositions[0].vector3D);
      Vec3 vec31 = this.vertexPositions[1].vector3D.subtractReverse(this.vertexPositions[2].vector3D);
      Vec3 vec32 = vec31.crossProduct(vec3).normalize();
      float f = (float)vec32.xCoord;
      float f1 = (float)vec32.yCoord;
      float f2 = (float)vec32.zCoord;
      if (this.invertNormal) {
         f = -f;
         f1 = -f1;
         f2 = -f2;
      }

      if (Config.isShaders()) {
         renderer.begin(7, SVertexFormat.defVertexFormatTextured);
      } else {
         renderer.begin(7, DefaultVertexFormats.OLDMODEL_POSITION_TEX_NORMAL);
      }

      for (int i = 0; i < 4; i++) {
         PositionTextureVertex positiontexturevertex = this.vertexPositions[i];
         renderer.pos(
               positiontexturevertex.vector3D.xCoord * (double)scale,
               positiontexturevertex.vector3D.yCoord * (double)scale,
               positiontexturevertex.vector3D.zCoord * (double)scale
            )
            .tex((double)positiontexturevertex.texturePositionX, (double)positiontexturevertex.texturePositionY)
            .normal(f, f1, f2)
            .endVertex();
      }

      Tessellator.getInstance().draw();
   }
}
