package net.optifine.util;

import net.minecraft.util.BlockPos;
import net.minecraft.world.chunk.Chunk;

public class ChunkUtils {
   public static boolean hasEntities(Chunk chunk) {
      return chunk.getHasEntities();
   }

   public static int getPrecipitationHeight(Chunk chunk, BlockPos pos) {
      return chunk.getPrecipitationHeight(pos).getY();
   }
}
