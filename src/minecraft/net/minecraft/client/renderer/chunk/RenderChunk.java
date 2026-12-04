package net.minecraft.client.renderer.chunk;

import com.google.common.collect.Sets;
import java.nio.FloatBuffer;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockRedstoneWire;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RegionRenderCache;
import net.minecraft.client.renderer.RegionRenderCacheBuilder;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.ViewFrustum;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.chunk.ChunkCompileTaskGenerator.Status;
import net.minecraft.client.renderer.chunk.ChunkCompileTaskGenerator.Type;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.optifine.BlockPosM;
import net.optifine.Config;
import net.optifine.CustomBlockLayers;
import net.optifine.override.ChunkCacheOF;
import net.optifine.render.AabbFrame;
import net.optifine.render.RenderEnv;
import net.optifine.shaders.SVertexBuilder;

public class RenderChunk {
   private static final FloatBuffer MODELVIEW_MATRIX = createModelviewMatrix();
   private final World world;
   private final RenderGlobal renderGlobal;
   public static int renderChunksUpdated;
   private BlockPos position;
   public volatile CompiledChunk compiledChunk = CompiledChunk.DUMMY;
   private final ReentrantLock lockCompileTask = new ReentrantLock();
   private final ReentrantLock lockCompiledChunk = new ReentrantLock();
   private ChunkCompileTaskGenerator compileTask = null;
   private final Set<TileEntity> setTileEntities = Sets.newHashSet();
   private final int index;
   private final VertexBuffer[] vertexBuffers = new VertexBuffer[EnumWorldBlockLayer.values().length];
   public AxisAlignedBB boundingBox;
   private int frameIndex = -1;
   private boolean needsUpdate = true;
   private EnumMap<EnumFacing, BlockPos> mapEnumFacing = null;
   private BlockPos[] positionOffsets16 = new BlockPos[EnumFacing.VALUES.length];
   public static final EnumWorldBlockLayer[] ENUM_WORLD_BLOCK_LAYERS = EnumWorldBlockLayer.values();
   private final boolean isMipmaps = Config.isMipmaps();
   private boolean playerUpdate = false;
   public int regionX;
   public int regionZ;
   private final RenderChunk[] renderChunksOfset16 = new RenderChunk[6];
   private boolean renderChunksOffset16Updated = false;
   private Chunk chunk;
   private RenderChunk[] renderChunkNeighbours = new RenderChunk[EnumFacing.VALUES.length];
   private RenderChunk[] renderChunkNeighboursValid = new RenderChunk[EnumFacing.VALUES.length];
   private boolean renderChunkNeighboursUpated = false;
   private RenderGlobal.ContainerLocalRenderInformation renderInfo = new RenderGlobal.ContainerLocalRenderInformation(this, null, 0);
   public AabbFrame boundingBoxParent;

   public RenderChunk(World p_i46197_1_, RenderGlobal p_i46197_2_, BlockPos p_i46197_3_, int p_i46197_4_) {
      this.world = p_i46197_1_;
      this.renderGlobal = p_i46197_2_;
      this.index = p_i46197_4_;
      if (!p_i46197_3_.equals(this.getPosition())) {
         this.setPosition(p_i46197_3_);
      }

      if (OpenGlHelper.useVbo()) {
         for (int i = 0; i < EnumWorldBlockLayer.values().length; i++) {
            this.vertexBuffers[i] = new VertexBuffer(DefaultVertexFormats.BLOCK);
         }
      }
   }

   public boolean setFrameIndex(int frameIndexIn) {
      if (this.frameIndex == frameIndexIn) {
         return false;
      } else {
         this.frameIndex = frameIndexIn;
         return true;
      }
   }

   public VertexBuffer getVertexBufferByLayer(int layer) {
      return this.vertexBuffers[layer];
   }

   public void setPosition(BlockPos pos) {
      this.stopCompileTask();
      this.position = pos;
      this.needsUpdate = true;
      this.playerUpdate = false;
      int bits = 8;
      this.regionX = pos.getX() >> bits << bits;
      this.regionZ = pos.getZ() >> bits << bits;
      this.boundingBox = new AxisAlignedBB(pos, pos.add(16, 16, 16));

      for (int i = 0; i < this.positionOffsets16.length; i++) {
         this.positionOffsets16[i] = null;
      }

      this.renderChunksOffset16Updated = false;
      this.renderChunkNeighboursUpated = false;

      for (int i = 0; i < this.renderChunkNeighbours.length; i++) {
         RenderChunk neighbour = this.renderChunkNeighbours[i];
         if (neighbour != null) {
            neighbour.renderChunkNeighboursUpated = false;
         }
      }

      this.chunk = null;
      this.boundingBoxParent = null;
   }

   public void resortTransparency(float x, float y, float z, ChunkCompileTaskGenerator generator) {
      CompiledChunk compiledchunk = generator.getCompiledChunk();
      if (compiledchunk.getState() != null && !compiledchunk.isLayerEmpty(EnumWorldBlockLayer.TRANSLUCENT)) {
         WorldRenderer bufferTranslucent = generator.getRegionRenderCacheBuilder().getWorldRendererByLayer(EnumWorldBlockLayer.TRANSLUCENT);
         this.preRenderBlocks(bufferTranslucent, this.position);
         bufferTranslucent.setVertexState(compiledchunk.getState());
         this.postRenderBlocks(EnumWorldBlockLayer.TRANSLUCENT, x, y, z, bufferTranslucent, compiledchunk);
      }
   }

   public void rebuildChunk(float x, float y, float z, ChunkCompileTaskGenerator generator) {
      CompiledChunk compiledchunk = new CompiledChunk();
      int i = 1;
      BlockPos blockpos = new BlockPos(this.position);
      BlockPos blockpos1 = blockpos.add(15, 15, 15);
      generator.getLock().lock();

      try {
         if (generator.getStatus() != Status.COMPILING) {
            return;
         }

         generator.setCompiledChunk(compiledchunk);
      } finally {
         generator.getLock().unlock();
      }

      VisGraph lvt_10_1_ = new VisGraph();
      HashSet lvt_11_1_ = Sets.newHashSet();
      if (!this.isChunkRegionEmpty(blockpos)) {
         renderChunksUpdated++;
         try (ChunkCacheOF blockAccess = this.makeChunkCacheOF(blockpos)) {
            blockAccess.renderStart();
            boolean[] aboolean = new boolean[ENUM_WORLD_BLOCK_LAYERS.length];
            BlockRendererDispatcher blockrendererdispatcher = Minecraft.getMinecraft().getBlockRendererDispatcher();
            RegionRenderCacheBuilder builders = generator.getRegionRenderCacheBuilder();

            cn.hanabi.features.DisplayFeatures view = cn.hanabi.features.DisplayFeatures.current();
            cn.hanabi.features.Feature filter = view != null && view.xray.isEnabled() ? view.xray : null;
            for (BlockPosM blockpos$mutableblockpos : (Iterable<BlockPosM>)BlockPosM.getAllInBoxMutable(blockpos, blockpos1)) {
               IBlockState iblockstate = blockAccess.getBlockState(blockpos$mutableblockpos);
               Block block = iblockstate.getBlock();
               if (filter != null && !filter.matchesBlock(iblockstate)) continue;
               if (block.isOpaqueCube()) {
                  lvt_10_1_.func_178606_a(blockpos$mutableblockpos);
               }

               if (block.hasTileEntity()) {
                  TileEntity tileentity = blockAccess.getTileEntity(new BlockPos(blockpos$mutableblockpos));
                  TileEntitySpecialRenderer<TileEntity> tileentityspecialrenderer = TileEntityRendererDispatcher.instance.getSpecialRenderer(tileentity);
                  if (tileentity != null && tileentityspecialrenderer != null) {
                     compiledchunk.addTileEntity(tileentity);
                     if (tileentityspecialrenderer.forceTileEntityRender()) {
                        lvt_11_1_.add(tileentity);
                     }
                  }
               }

               if (block.getRenderType() == -1) {
                  continue;
               }

               EnumWorldBlockLayer layer = this.fixBlockLayer(iblockstate, block.getBlockLayer());
               WorldRenderer vertexbuffer = builders.getWorldRendererByLayer(layer);
               vertexbuffer.setBlockLayer(layer);
               RenderEnv renderEnv = vertexbuffer.getRenderEnv(iblockstate, blockpos$mutableblockpos);
               renderEnv.setRegionRenderCacheBuilder(builders);
               if (!compiledchunk.isLayerStarted(layer)) {
                  compiledchunk.setLayerStarted(layer);
                  this.preRenderBlocks(vertexbuffer, blockpos);
               }

               aboolean[layer.ordinal()] |= blockrendererdispatcher.renderBlock(iblockstate, blockpos$mutableblockpos, blockAccess, vertexbuffer);
               if (renderEnv.isOverlaysRendered()) {
                  this.postRenderOverlays(builders, compiledchunk, aboolean);
                  renderEnv.setOverlaysRendered(false);
               }
            }

            for (EnumWorldBlockLayer enumworldblocklayer : ENUM_WORLD_BLOCK_LAYERS) {
               if (aboolean[enumworldblocklayer.ordinal()]) {
                  compiledchunk.setLayerUsed(enumworldblocklayer);
               }

               if (compiledchunk.isLayerStarted(enumworldblocklayer)) {
                  WorldRenderer bufferBuilder = builders.getWorldRendererByLayer(enumworldblocklayer);
                  if (Config.isShaders()) {
                     SVertexBuilder.calcNormalChunkLayer(bufferBuilder);
                  }

                  this.postRenderBlocks(enumworldblocklayer, x, y, z, bufferBuilder, compiledchunk);
                  if (bufferBuilder.animatedSprites != null) {
                     compiledchunk.setAnimatedSprites(enumworldblocklayer, (BitSet)bufferBuilder.animatedSprites.clone());
                  }
               } else {
                  compiledchunk.setAnimatedSprites(enumworldblocklayer, null);
               }
            }
         }
      }

      compiledchunk.setVisibility(lvt_10_1_.computeVisibility());
      this.lockCompileTask.lock();

      try {
         Set<TileEntity> set = Sets.newHashSet(lvt_11_1_);
         Set<TileEntity> set1 = Sets.newHashSet(this.setTileEntities);
         set.removeAll(this.setTileEntities);
         set1.removeAll(lvt_11_1_);
         this.setTileEntities.clear();
         this.setTileEntities.addAll(lvt_11_1_);
         this.renderGlobal.updateTileEntities(set1, set);
      } finally {
         this.lockCompileTask.unlock();
      }
   }

   protected void finishCompileTask() {
      this.lockCompileTask.lock();

      try {
         if (this.compileTask != null && this.compileTask.getStatus() != Status.DONE) {
            this.compileTask.finish();
            this.compileTask = null;
         }
      } finally {
         this.lockCompileTask.unlock();
      }
   }

   public ReentrantLock getLockCompileTask() {
      return this.lockCompileTask;
   }

   ChunkCompileTaskGenerator getCompileTask() {
      return this.compileTask;
   }

   public ChunkCompileTaskGenerator makeCompileTaskChunk() {
      this.lockCompileTask.lock();

      ChunkCompileTaskGenerator chunkcompiletaskgenerator;
      try {
         this.finishCompileTask();
         this.compileTask = new ChunkCompileTaskGenerator(this, Type.REBUILD_CHUNK);
         chunkcompiletaskgenerator = this.compileTask;
      } finally {
         this.lockCompileTask.unlock();
      }

      return chunkcompiletaskgenerator;
   }

   public ChunkCompileTaskGenerator makeCompileTaskTransparency() {
      this.lockCompileTask.lock();

      ChunkCompileTaskGenerator var2;
      try {
         if (this.compileTask != null && this.compileTask.getStatus() != Status.DONE) {
            return null;
         }

         this.compileTask = new ChunkCompileTaskGenerator(this, Type.RESORT_TRANSPARENCY);
         this.compileTask.setCompiledChunk(this.compiledChunk);
         ChunkCompileTaskGenerator chunkcompiletaskgenerator = this.compileTask;
         var2 = chunkcompiletaskgenerator;
      } finally {
         this.lockCompileTask.unlock();
      }

      return var2;
   }

   private void preRenderBlocks(WorldRenderer worldRendererIn, BlockPos pos) {
      worldRendererIn.begin(7, DefaultVertexFormats.BLOCK);
      if (Config.isRenderRegions()) {
         int bits = 8;
         int dx = pos.getX() >> bits << bits;
         int dy = pos.getY() >> bits << bits;
         int dz = pos.getZ() >> bits << bits;
         dx = this.regionX;
         dz = this.regionZ;
         worldRendererIn.setTranslation((double)(-dx), (double)(-dy), (double)(-dz));
      } else {
         worldRendererIn.setTranslation((double)(-pos.getX()), (double)(-pos.getY()), (double)(-pos.getZ()));
      }
   }

   private void postRenderBlocks(
      EnumWorldBlockLayer layer, float x, float y, float z, WorldRenderer worldRendererIn, CompiledChunk compiledChunkIn
   ) {
      if (layer == EnumWorldBlockLayer.TRANSLUCENT && !compiledChunkIn.isLayerEmpty(layer)) {
         worldRendererIn.sortVertexData(x, y, z);
         compiledChunkIn.setState(worldRendererIn.getVertexState());
      }

      worldRendererIn.finishDrawing();
   }

   private static FloatBuffer createModelviewMatrix() {
      // Store the original T(-8) * S * T(8) transform in OpenGL column-major order.
      float scale = 1.000001F;
      float translation = 8.0F * scale - 8.0F;
      FloatBuffer matrix = GLAllocation.createDirectFloatBuffer(16);
      matrix.put(0, scale);
      matrix.put(5, scale);
      matrix.put(10, scale);
      matrix.put(12, translation);
      matrix.put(13, translation);
      matrix.put(14, translation);
      matrix.put(15, 1.0F);
      return matrix.asReadOnlyBuffer();
   }

   public void multModelviewMatrix() {
      GlStateManager.multMatrix(MODELVIEW_MATRIX);
   }

   public CompiledChunk getCompiledChunk() {
      return this.compiledChunk;
   }

   public void setCompiledChunk(CompiledChunk compiledChunkIn) {
      this.lockCompiledChunk.lock();

      try {
         int previousMask = this.compiledChunk.getLayerMask();
         this.compiledChunk = compiledChunkIn;
         if (previousMask != compiledChunkIn.getLayerMask()) {
            this.renderGlobal.invalidateTerrainLayers();
         }
      } finally {
         this.lockCompiledChunk.unlock();
      }
   }

   public void stopCompileTask() {
      this.finishCompileTask();
      this.setCompiledChunk(CompiledChunk.DUMMY);
   }

   public void deleteGlResources() {
      this.stopCompileTask();

      for (int i = 0; i < EnumWorldBlockLayer.values().length; i++) {
         if (this.vertexBuffers[i] != null) {
            this.vertexBuffers[i].deleteGlBuffers();
         }
      }
   }

   public BlockPos getPosition() {
      return this.position;
   }

   public void setNeedsUpdate(boolean needsUpdateIn) {
      this.needsUpdate = needsUpdateIn;
      if (needsUpdateIn) {
         if (this.isWorldPlayerUpdate()) {
            this.playerUpdate = true;
         }
      } else {
         this.playerUpdate = false;
      }
   }

   public boolean isNeedsUpdate() {
      return this.needsUpdate;
   }

   public BlockPos getBlockPosOffset16(EnumFacing p_181701_1_) {
      return this.getPositionOffset16(p_181701_1_);
   }

   public BlockPos getPositionOffset16(EnumFacing p_getPositionOffset16_1_) {
      int index = p_getPositionOffset16_1_.getIndex();
      BlockPos posOffset = this.positionOffsets16[index];
      if (posOffset == null) {
         posOffset = this.getPosition().offset(p_getPositionOffset16_1_, 16);
         this.positionOffsets16[index] = posOffset;
      }

      return posOffset;
   }

   private boolean isWorldPlayerUpdate() {
      if (this.world instanceof WorldClient) {
         WorldClient worldClient = (WorldClient)this.world;
         return worldClient.isPlayerUpdate();
      } else {
         return false;
      }
   }

   public boolean isPlayerUpdate() {
      return this.playerUpdate;
   }

   protected RegionRenderCache createRegionRenderCache(
      World p_createRegionRenderCache_1_, BlockPos p_createRegionRenderCache_2_, BlockPos p_createRegionRenderCache_3_, int p_createRegionRenderCache_4_
   ) {
      return new RegionRenderCache(p_createRegionRenderCache_1_, p_createRegionRenderCache_2_, p_createRegionRenderCache_3_, p_createRegionRenderCache_4_);
   }

   private EnumWorldBlockLayer fixBlockLayer(IBlockState p_fixBlockLayer_1_, EnumWorldBlockLayer p_fixBlockLayer_2_) {
      if (CustomBlockLayers.isActive()) {
         EnumWorldBlockLayer layerCustom = CustomBlockLayers.getRenderLayer(p_fixBlockLayer_1_);
         if (layerCustom != null) {
            return layerCustom;
         }
      }

      if (this.isMipmaps) {
         if (p_fixBlockLayer_2_ == EnumWorldBlockLayer.CUTOUT) {
            Block block = p_fixBlockLayer_1_.getBlock();
            if (block instanceof BlockRedstoneWire) {
               return p_fixBlockLayer_2_;
            }

            if (block instanceof BlockCactus) {
               return p_fixBlockLayer_2_;
            }

            return EnumWorldBlockLayer.CUTOUT_MIPPED;
         }
      } else if (p_fixBlockLayer_2_ == EnumWorldBlockLayer.CUTOUT_MIPPED) {
         return EnumWorldBlockLayer.CUTOUT;
      }

      return p_fixBlockLayer_2_;
   }

   private void postRenderOverlays(RegionRenderCacheBuilder p_postRenderOverlays_1_, CompiledChunk p_postRenderOverlays_2_, boolean[] p_postRenderOverlays_3_) {
      this.postRenderOverlay(EnumWorldBlockLayer.CUTOUT, p_postRenderOverlays_1_, p_postRenderOverlays_2_, p_postRenderOverlays_3_);
      this.postRenderOverlay(EnumWorldBlockLayer.CUTOUT_MIPPED, p_postRenderOverlays_1_, p_postRenderOverlays_2_, p_postRenderOverlays_3_);
      this.postRenderOverlay(EnumWorldBlockLayer.TRANSLUCENT, p_postRenderOverlays_1_, p_postRenderOverlays_2_, p_postRenderOverlays_3_);
   }

   private void postRenderOverlay(
      EnumWorldBlockLayer p_postRenderOverlay_1_,
      RegionRenderCacheBuilder p_postRenderOverlay_2_,
      CompiledChunk p_postRenderOverlay_3_,
      boolean[] p_postRenderOverlay_4_
   ) {
      if (p_postRenderOverlay_2_.isLayerDrawing(p_postRenderOverlay_1_)) {
         p_postRenderOverlay_3_.setLayerStarted(p_postRenderOverlay_1_);
         p_postRenderOverlay_4_[p_postRenderOverlay_1_.ordinal()] = true;
      }
   }

   private ChunkCacheOF makeChunkCacheOF(BlockPos p_makeChunkCacheOF_1_) {
      BlockPos posFrom = p_makeChunkCacheOF_1_.add(-1, -1, -1);
      BlockPos posTo = p_makeChunkCacheOF_1_.add(16, 16, 16);
      ChunkCache chunkCache = this.createRegionRenderCache(this.world, posFrom, posTo, 1);

      return new ChunkCacheOF(chunkCache, posFrom, posTo, 1);
   }

   public RenderChunk getRenderChunkOffset16(ViewFrustum p_getRenderChunkOffset16_1_, EnumFacing p_getRenderChunkOffset16_2_) {
      if (!this.renderChunksOffset16Updated) {
         for (int i = 0; i < EnumFacing.VALUES.length; i++) {
            EnumFacing ef = EnumFacing.VALUES[i];
            BlockPos posOffset16 = this.getBlockPosOffset16(ef);
            this.renderChunksOfset16[i] = p_getRenderChunkOffset16_1_.getRenderChunk(posOffset16);
         }

         this.renderChunksOffset16Updated = true;
      }

      return this.renderChunksOfset16[p_getRenderChunkOffset16_2_.ordinal()];
   }

   public Chunk getChunk() {
      return this.getChunk(this.position);
   }

   private Chunk getChunk(BlockPos p_getChunk_1_) {
      Chunk chunkLocal = this.chunk;
      if (chunkLocal != null && chunkLocal.isLoaded()) {
         return chunkLocal;
      } else {
         chunkLocal = this.world.getChunkFromBlockCoords(p_getChunk_1_);
         this.chunk = chunkLocal;
         return chunkLocal;
      }
   }

   public boolean isChunkRegionEmpty() {
      return this.isChunkRegionEmpty(this.position);
   }

   private boolean isChunkRegionEmpty(BlockPos p_isChunkRegionEmpty_1_) {
      int yStart = p_isChunkRegionEmpty_1_.getY();
      int yEnd = yStart + 15;
      return this.getChunk(p_isChunkRegionEmpty_1_).getAreLevelsEmpty(yStart, yEnd);
   }

   public void setRenderChunkNeighbour(EnumFacing p_setRenderChunkNeighbour_1_, RenderChunk p_setRenderChunkNeighbour_2_) {
      this.renderChunkNeighbours[p_setRenderChunkNeighbour_1_.ordinal()] = p_setRenderChunkNeighbour_2_;
      this.renderChunkNeighboursValid[p_setRenderChunkNeighbour_1_.ordinal()] = p_setRenderChunkNeighbour_2_;
   }

   public RenderChunk getRenderChunkNeighbour(EnumFacing p_getRenderChunkNeighbour_1_) {
      if (!this.renderChunkNeighboursUpated) {
         this.updateRenderChunkNeighboursValid();
      }

      return this.renderChunkNeighboursValid[p_getRenderChunkNeighbour_1_.ordinal()];
   }

   public RenderGlobal.ContainerLocalRenderInformation getRenderInfo() {
      return this.renderInfo;
   }

   private void updateRenderChunkNeighboursValid() {
      int x = this.getPosition().getX();
      int z = this.getPosition().getZ();
      int north = EnumFacing.NORTH.ordinal();
      int south = EnumFacing.SOUTH.ordinal();
      int west = EnumFacing.WEST.ordinal();
      int east = EnumFacing.EAST.ordinal();
      this.renderChunkNeighboursValid[north] = this.renderChunkNeighbours[north].getPosition().getZ() == z - 16
         ? this.renderChunkNeighbours[north]
         : null;
      this.renderChunkNeighboursValid[south] = this.renderChunkNeighbours[south].getPosition().getZ() == z + 16
         ? this.renderChunkNeighbours[south]
         : null;
      this.renderChunkNeighboursValid[west] = this.renderChunkNeighbours[west].getPosition().getX() == x - 16
         ? this.renderChunkNeighbours[west]
         : null;
      this.renderChunkNeighboursValid[east] = this.renderChunkNeighbours[east].getPosition().getX() == x + 16
         ? this.renderChunkNeighbours[east]
         : null;
      this.renderChunkNeighboursUpated = true;
   }

   public boolean isBoundingBoxInFrustum(ICamera p_isBoundingBoxInFrustum_1_, int p_isBoundingBoxInFrustum_2_) {
      return this.getBoundingBoxParent().isBoundingBoxInFrustumFully(p_isBoundingBoxInFrustum_1_, p_isBoundingBoxInFrustum_2_)
         ? true
         : p_isBoundingBoxInFrustum_1_.isBoundingBoxInFrustum(this.boundingBox);
   }

   public AabbFrame getBoundingBoxParent() {
      if (this.boundingBoxParent == null) {
         BlockPos pos = this.getPosition();
         int x = pos.getX();
         int y = pos.getY();
         int z = pos.getZ();
         int bits = 5;
         int xp = x >> bits << bits;
         int yp = y >> bits << bits;
         int zp = z >> bits << bits;
         if (xp != x || yp != y || zp != z) {
            AabbFrame bbp = this.renderGlobal.getRenderChunk(new BlockPos(xp, yp, zp)).getBoundingBoxParent();
            if (bbp != null && bbp.minX == (double)xp && bbp.minY == (double)yp && bbp.minZ == (double)zp) {
               this.boundingBoxParent = bbp;
            }
         }

         if (this.boundingBoxParent == null) {
            int delta = 1 << bits;
            this.boundingBoxParent = new AabbFrame((double)xp, (double)yp, (double)zp, (double)(xp + delta), (double)(yp + delta), (double)(zp + delta));
         }
      }

      return this.boundingBoxParent;
   }

   @Override
   public String toString() {
      return "pos: " + this.getPosition() + ", frameIndex: " + this.frameIndex;
   }
}
