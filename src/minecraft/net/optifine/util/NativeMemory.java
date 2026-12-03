package net.optifine.util;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;

public final class NativeMemory {
   private static final BufferPoolMXBean DIRECT_BUFFERS = findDirectBuffers();

   private NativeMemory() {
   }

   public static long getBufferAllocated() {
      return DIRECT_BUFFERS == null ? -1L : DIRECT_BUFFERS.getMemoryUsed();
   }

   private static BufferPoolMXBean findDirectBuffers() {
      for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
         if ("direct".equals(pool.getName())) {
            return pool;
         }
      }
      return null;
   }
}
