package net.minecraft.client.renderer;

import java.nio.Buffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.chunk.ListedRenderChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.util.EnumWorldBlockLayer;
import net.optifine.Config;
import org.lwjgl.opengl.GL11;

public class RenderList extends ChunkRenderContainer {
   private double viewEntityX;
   private double viewEntityY;
   private double viewEntityZ;
   IntBuffer bufferLists = GLAllocation.createDirectIntBuffer(16);

   @Override
   public void renderChunkLayer(EnumWorldBlockLayer layer) {
      if (this.initialized) {
         if (!Config.isRenderRegions()) {
            for (RenderChunk renderchunk : this.renderChunks) {
               ListedRenderChunk listedrenderchunk = (ListedRenderChunk)renderchunk;
               GlStateManager.pushMatrix();
               this.preRenderChunk(renderchunk);
               GL11.glCallList(listedrenderchunk.getDisplayList(layer, listedrenderchunk.getCompiledChunk()));
               GlStateManager.popMatrix();
            }
         } else {
            int regionX = Integer.MIN_VALUE;
            int regionZ = Integer.MIN_VALUE;

            for (RenderChunk renderchunk : this.renderChunks) {
               ListedRenderChunk listedrenderchunk = (ListedRenderChunk)renderchunk;
               if (regionX != renderchunk.regionX || regionZ != renderchunk.regionZ) {
                  if (this.bufferLists.position() > 0) {
                     this.drawRegion(regionX, regionZ, this.bufferLists);
                  }

                  regionX = renderchunk.regionX;
                  regionZ = renderchunk.regionZ;
               }

               if (this.bufferLists.position() >= this.bufferLists.capacity()) {
                  IntBuffer bufferListsNew = GLAllocation.createDirectIntBuffer(this.bufferLists.capacity() * 2);
                  ((Buffer)this.bufferLists).flip();
                  bufferListsNew.put(this.bufferLists);
                  this.bufferLists = bufferListsNew;
               }

               this.bufferLists.put(listedrenderchunk.getDisplayList(layer, listedrenderchunk.getCompiledChunk()));
            }

            if (this.bufferLists.position() > 0) {
               this.drawRegion(regionX, regionZ, this.bufferLists);
            }
         }

         if (Config.isMultiTexture()) {
            GlStateManager.bindCurrentTexture();
         }

         GlStateManager.resetColor();
         this.renderChunks.clear();
      }
   }

   @Override
   public void initialize(double viewEntityXIn, double viewEntityYIn, double viewEntityZIn) {
      this.viewEntityX = viewEntityXIn;
      this.viewEntityY = viewEntityYIn;
      this.viewEntityZ = viewEntityZIn;
      super.initialize(viewEntityXIn, viewEntityYIn, viewEntityZIn);
   }

   private void drawRegion(int p_drawRegion_1_, int p_drawRegion_2_, IntBuffer p_drawRegion_3_) {
      GlStateManager.pushMatrix();
      this.preRenderRegion(p_drawRegion_1_, 0, p_drawRegion_2_);
      ((Buffer)p_drawRegion_3_).flip();
      GlStateManager.callLists(p_drawRegion_3_);
      ((Buffer)p_drawRegion_3_).clear();
      GlStateManager.popMatrix();
   }

   public void preRenderRegion(int p_preRenderRegion_1_, int p_preRenderRegion_2_, int p_preRenderRegion_3_) {
      GlStateManager.translate(
         (float)((double)p_preRenderRegion_1_ - this.viewEntityX),
         (float)((double)p_preRenderRegion_2_ - this.viewEntityY),
         (float)((double)p_preRenderRegion_3_ - this.viewEntityZ)
      );
   }
}
