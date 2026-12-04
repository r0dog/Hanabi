package net.minecraft.client.renderer;

import java.util.ArrayDeque;
import java.util.Arrays;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3i;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk.EnumCreateEntityType;
import net.optifine.Config;
import net.optifine.DynamicLights;

public class RegionRenderCache extends ChunkCache {
   private final BlockPos position;
   private int[] combinedLights;
   private IBlockState[] blockStates;
   private static ArrayDeque<int[]> cacheLights = new ArrayDeque<>();
   private static ArrayDeque<IBlockState[]> cacheStates = new ArrayDeque<>();
   private static int maxCacheSize = Config.limit(Runtime.getRuntime().availableProcessors(), 1, 32);

   public RegionRenderCache(World p_i46273_1_, BlockPos p_i46273_2_, BlockPos p_i46273_3_, int p_i46273_4_) {
      super(p_i46273_1_, p_i46273_2_, p_i46273_3_, p_i46273_4_);
      this.position = p_i46273_2_.subtract(new Vec3i(p_i46273_4_, p_i46273_4_, p_i46273_4_));
      this.combinedLights = allocateLights(8000);
      Arrays.fill(this.combinedLights, -1);
      this.blockStates = allocateStates(8000);
   }

   @Override
   public TileEntity getTileEntity(BlockPos pos) {
      int i = (pos.getX() >> 4) - this.chunkX;
      int j = (pos.getZ() >> 4) - this.chunkZ;
      return this.chunkArray[i][j].getTileEntity(pos, EnumCreateEntityType.QUEUED);
   }

   @Override
   public int getCombinedLight(BlockPos pos, int lightValue) {
      int i = this.getPositionIndex(pos);
      int j = this.combinedLights[i];
      if (j == -1) {
         j = super.getCombinedLight(pos, lightValue);
         if (Config.isDynamicLights() && !this.getBlockState(pos).getBlock().isOpaqueCube()) {
            j = DynamicLights.getCombinedLight(pos, j);
         }

         this.combinedLights[i] = j;
      }

      return j;
   }

   @Override
   public IBlockState getBlockState(BlockPos pos) {
      int i = this.getPositionIndex(pos);
      IBlockState iblockstate = this.blockStates[i];
      if (iblockstate == null) {
         iblockstate = this.getBlockStateRaw(pos);
         this.blockStates[i] = iblockstate;
      }

      return iblockstate;
   }

   private IBlockState getBlockStateRaw(BlockPos pos) {
      return super.getBlockState(pos);
   }

   private int getPositionIndex(BlockPos p_175630_1_) {
      int i = p_175630_1_.getX() - this.position.getX();
      int j = p_175630_1_.getY() - this.position.getY();
      int k = p_175630_1_.getZ() - this.position.getZ();
      return i * 400 + k * 20 + j;
   }

   public void freeBuffers() {
      if (this.combinedLights != null) {
         freeLights(this.combinedLights);
         this.combinedLights = null;
      }
      if (this.blockStates != null) {
         freeStates(this.blockStates);
         this.blockStates = null;
      }
   }

   private static int[] allocateLights(int p_allocateLights_0_) {
      synchronized (cacheLights) {
         int[] ints = cacheLights.pollLast();
         if (ints == null || ints.length < p_allocateLights_0_) {
            ints = new int[p_allocateLights_0_];
         }

         return ints;
      }
   }

   public static void freeLights(int[] p_freeLights_0_) {
      synchronized (cacheLights) {
         if (cacheLights.size() < maxCacheSize) {
            cacheLights.add(p_freeLights_0_);
         }
      }
   }

   private static IBlockState[] allocateStates(int p_allocateStates_0_) {
      IBlockState[] states;
      synchronized (cacheStates) {
         states = cacheStates.pollLast();
      }
      if (states == null || states.length < p_allocateStates_0_) {
         return new IBlockState[p_allocateStates_0_];
      }
      Arrays.fill(states, null);
      return states;
   }

   public static void freeStates(IBlockState[] p_freeStates_0_) {
      synchronized (cacheStates) {
         if (cacheStates.size() < maxCacheSize) {
            cacheStates.add(p_freeStates_0_);
         }
      }
   }
}
