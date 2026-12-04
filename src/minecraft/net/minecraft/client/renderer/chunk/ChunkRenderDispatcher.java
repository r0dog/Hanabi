package net.minecraft.client.renderer.chunk;

import com.google.common.collect.Lists;
import com.google.common.collect.Queues;
import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFutureTask;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.benchmark.ChunkRenderBenchmark;
import net.minecraft.client.benchmark.ChunkRenderBenchmark.Metric;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RegionRenderCacheBuilder;
import net.minecraft.client.renderer.VertexBufferUploader;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;

public class ChunkRenderDispatcher {
   private static final Logger logger = LogManager.getLogger();
   private static final ThreadFactory threadFactory = new ThreadFactoryBuilder().setNameFormat("Chunk Batcher %d").setDaemon(true).build();
   private final List<ChunkRenderWorker> listThreadedWorkers = Lists.newArrayList();
   private final LinkedBlockingDeque<ChunkCompileTaskGenerator> queueChunkUpdates = new LinkedBlockingDeque<>(100);
   private final BlockingQueue<RegionRenderCacheBuilder> queueFreeRenderBuilders;
   private final WorldVertexBufferUploader worldVertexUploader = new WorldVertexBufferUploader();
   private final VertexBufferUploader vertexUploader = new VertexBufferUploader();
   private final Queue<ListenableFutureTask<?>> queueChunkUploads = Queues.newArrayDeque();
   private final ChunkRenderWorker renderWorker;
   private final int countRenderBuilders;
   private List<RegionRenderCacheBuilder> listPausedBuilders = new ArrayList<>();

   public ChunkRenderDispatcher() {
      this(-1);
   }

   public ChunkRenderDispatcher(int p_i4_1_) {
      int m = Math.max(1, (int)((double)Runtime.getRuntime().maxMemory() * 0.3) / 10485760);
      int c = Math.max(1, MathHelper.clamp_int(Runtime.getRuntime().availableProcessors() - 2, 1, m / 5));
      if (p_i4_1_ < 0) {
         this.countRenderBuilders = MathHelper.clamp_int(c * 8, 1, m);
      } else {
         this.countRenderBuilders = p_i4_1_;
      }

      for (int i = 0; i < c; i++) {
         ChunkRenderWorker chunkrenderworker = new ChunkRenderWorker(this);
         Thread thread = threadFactory.newThread(chunkrenderworker);
         thread.start();
         this.listThreadedWorkers.add(chunkrenderworker);
      }

      this.queueFreeRenderBuilders = Queues.newArrayBlockingQueue(this.countRenderBuilders);

      for (int j = 0; j < this.countRenderBuilders; j++) {
         this.queueFreeRenderBuilders.add(new RegionRenderCacheBuilder());
      }

      this.renderWorker = new ChunkRenderWorker(this, new RegionRenderCacheBuilder());
   }

   public String getDebugInfo() {
      return String.format("pC: %03d, pU: %1d, aB: %1d", this.queueChunkUpdates.size(), this.queueChunkUploads.size(), this.queueFreeRenderBuilders.size());
   }

   public boolean runChunkUploads(long deadlineNano) {
      ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.rendering();
      boolean sampling = benchmark != null && benchmark.isSampling();
      int pendingBefore = sampling ? this.pendingUploads() : 0;
      if (deadlineNano != Long.MAX_VALUE && benchmark != null && benchmark.holdsUploads()) {
         if (sampling) {
            benchmark.recordUploads(0L, 0, pendingBefore, pendingBefore);
         }
         return false;
      }
      long start = sampling ? System.nanoTime() : 0L;
      int uploads = 0;
      do {
         ListenableFutureTask<?> pendingUpload;
         synchronized (this.queueChunkUploads) {
            pendingUpload = this.queueChunkUploads.poll();
         }

         if (pendingUpload == null) {
            break;
         }

         if (!pendingUpload.isCancelled()) {
            pendingUpload.run();
            uploads++;
         }
      } while (deadlineNano == Long.MAX_VALUE || (deadlineNano != 0L && deadlineNano - System.nanoTime() > 0L));

      if (sampling) {
         benchmark.recordUploads(System.nanoTime() - start, uploads, pendingBefore, this.pendingUploads());
      }
      return uploads > 0;
   }

   private int pendingUploads() {
      synchronized (this.queueChunkUploads) {
         return this.queueChunkUploads.size();
      }
   }

   public boolean updateChunkLater(RenderChunk chunkRenderer, boolean priority) {
      chunkRenderer.getLockCompileTask().lock();

      try {
         ChunkCompileTaskGenerator pending = chunkRenderer.getCompileTask();
         if (pending != null && pending.getType() == ChunkCompileTaskGenerator.Type.REBUILD_CHUNK) {
            pending.getLock().lock();
            try {
               if (pending.getStatus() == ChunkCompileTaskGenerator.Status.PENDING) {
                  // Pending rebuilds will read the latest block data when they start.
                  chunkRenderer.setNeedsUpdate(false);
                  return true;
               }
            } finally {
               pending.getLock().unlock();
            }
         }

         final ChunkCompileTaskGenerator chunkcompiletaskgenerator = chunkRenderer.makeCompileTaskChunk();
         if (ChunkRenderBenchmark.rendering() != null) {
            chunkcompiletaskgenerator.benchmarkQueuedAt = System.nanoTime();
         }
         chunkcompiletaskgenerator.addFinishRunnable(new Runnable() {
            @Override
            public void run() {
               ChunkRenderDispatcher.this.queueChunkUpdates.remove(chunkcompiletaskgenerator);
            }
         });
         chunkcompiletaskgenerator.getLock().lock();
         try {
            boolean queued = priority
               ? this.queueChunkUpdates.offerFirst(chunkcompiletaskgenerator)
               : this.queueChunkUpdates.offerLast(chunkcompiletaskgenerator);
            if (queued) {
               chunkRenderer.setNeedsUpdate(false);
            } else {
               chunkcompiletaskgenerator.finish();
            }
            return queued;
         } finally {
            chunkcompiletaskgenerator.getLock().unlock();
         }
      } finally {
         chunkRenderer.getLockCompileTask().unlock();
      }
   }

   public boolean updateChunkNow(RenderChunk chunkRenderer) {
      ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.sampling();
      long begin = benchmark != null ? System.nanoTime() : 0L;
      chunkRenderer.getLockCompileTask().lock();

      boolean flag;
      try {
         ChunkCompileTaskGenerator chunkcompiletaskgenerator = chunkRenderer.makeCompileTaskChunk();
         chunkRenderer.setNeedsUpdate(false);

         try {
            this.renderWorker.processTask(chunkcompiletaskgenerator);
         } catch (InterruptedException var8) {
         }

         flag = true;
      } finally {
         chunkRenderer.getLockCompileTask().unlock();
         if (benchmark != null) {
            benchmark.record(Metric.SYNC_REBUILD_NS, System.nanoTime() - begin);
         }
      }

      return flag;
   }

   public void stopChunkUpdates() {
      this.clearChunkUpdates();
      if (this.listPausedBuilders.size() != this.countRenderBuilders) {
         // A worker may still need its final upload to run before it returns its builder.
         this.pauseChunkUpdates();
         this.resumeChunkUpdates();
      }
   }

   public void freeRenderBuilder(RegionRenderCacheBuilder p_178512_1_) {
      this.queueFreeRenderBuilders.add(p_178512_1_);
   }

   public RegionRenderCacheBuilder allocateRenderBuilder() throws InterruptedException {
      return this.queueFreeRenderBuilders.take();
   }

   public ChunkCompileTaskGenerator getNextChunkUpdate() throws InterruptedException {
      return this.queueChunkUpdates.take();
   }

   public boolean updateTransparencyLater(RenderChunk chunkRenderer) {
      chunkRenderer.getLockCompileTask().lock();

      boolean var4;
      try {
         ChunkCompileTaskGenerator current = chunkRenderer.getCompileTask();
         if (current != null) {
            ChunkCompileTaskGenerator.Status status = current.getStatus();
            if (status != ChunkCompileTaskGenerator.Status.DONE) {
               // A pending sort or rebuild will sort using the camera position when it starts.
               return status == ChunkCompileTaskGenerator.Status.PENDING
                  || current.getType() == ChunkCompileTaskGenerator.Type.REBUILD_CHUNK;
            }
         }
         if (chunkRenderer.isNeedsUpdate() || chunkRenderer.getCompiledChunk().getState() == null) {
            return true;
         }
         final ChunkCompileTaskGenerator chunkcompiletaskgenerator = chunkRenderer.makeCompileTaskTransparency();
         if (chunkcompiletaskgenerator != null) {
            chunkcompiletaskgenerator.addFinishRunnable(new Runnable() {
               @Override
               public void run() {
                  ChunkRenderDispatcher.this.queueChunkUpdates.remove(chunkcompiletaskgenerator);
               }
            });
            if (this.queueChunkUpdates.offerLast(chunkcompiletaskgenerator)) {
               return true;
            }
            chunkcompiletaskgenerator.finish();
            return false;
         }

         boolean flag = true;
         var4 = flag;
      } finally {
         chunkRenderer.getLockCompileTask().unlock();
      }

      return var4;
   }

   void uploadChunk(ChunkCompileTaskGenerator generator, CompiledChunk compiledChunk, FutureCallback<Void> callback) {
      EnumSet<EnumWorldBlockLayer> layers = EnumSet.noneOf(EnumWorldBlockLayer.class);
      if (generator.getType() == ChunkCompileTaskGenerator.Type.REBUILD_CHUNK) {
         for (EnumWorldBlockLayer layer : RenderChunk.ENUM_WORLD_BLOCK_LAYERS) {
            if (compiledChunk.isLayerStarted(layer)) {
               layers.add(layer);
            }
         }
      } else if (compiledChunk.getState() != null && !compiledChunk.isLayerEmpty(EnumWorldBlockLayer.TRANSLUCENT)) {
         layers.add(EnumWorldBlockLayer.TRANSLUCENT);
      }

      // Publishing a transition from drawable to empty must happen on the render thread.
      if (layers.isEmpty() && generator.getRenderChunk().getCompiledChunk().isEmpty()) {
         callback.onSuccess(null);
      } else if (Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
         this.uploadChunkLayers(generator, compiledChunk, layers);
         callback.onSuccess(null);
      } else {
         ListenableFutureTask<Void> task = ListenableFutureTask.create(() -> this.uploadChunkLayers(generator, compiledChunk, layers), null);
         Futures.addCallback(task, callback);
         generator.addFinishRunnable(() -> task.cancel(false));
         synchronized (this.queueChunkUploads) {
            if (!task.isCancelled()) {
               this.queueChunkUploads.add(task);
            }
         }
      }
   }

   private void uploadChunkLayers(ChunkCompileTaskGenerator generator, CompiledChunk compiledChunk, EnumSet<EnumWorldBlockLayer> layers) {
      // Cancellation returns the builder to the pool, so it must wait for this upload.
      generator.getLock().lock();
      try {
         if (generator.getStatus() != ChunkCompileTaskGenerator.Status.UPLOADING) {
            return;
         }

         RenderChunk chunk = generator.getRenderChunk();
         RegionRenderCacheBuilder builder = generator.getRegionRenderCacheBuilder();
         boolean useVbo = OpenGlHelper.useVbo();
         for (EnumWorldBlockLayer layer : layers) {
            WorldRenderer renderer = builder.getWorldRendererByLayer(layer);
            if (useVbo) {
               this.uploadVertexBuffer(renderer, chunk.getVertexBufferByLayer(layer.ordinal()));
            } else if (!compiledChunk.isLayerEmpty(layer)) {
               int displayList = ((ListedRenderChunk)chunk).getDisplayList(layer, compiledChunk);
               this.uploadDisplayList(renderer, displayList, chunk);
            } else {
               renderer.reset();
            }
            renderer.setTranslation(0.0, 0.0, 0.0);
         }
         if (generator.benchmarkQueuedAt != 0L) {
            ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.sampling();
            if (benchmark != null) {
               benchmark.record(Metric.REBUILD_LATENCY_NS, System.nanoTime() - generator.benchmarkQueuedAt);
               benchmark.record(Metric.REBUILDS_UPLOADED, 1L);
            }
         }
      } finally {
         generator.getLock().unlock();
      }
   }

   private void uploadDisplayList(WorldRenderer p_178510_1_, int p_178510_2_, RenderChunk chunkRenderer) {
      GL11.glNewList(p_178510_2_, 4864);
      GlStateManager.pushMatrix();
      chunkRenderer.multModelviewMatrix();
      this.worldVertexUploader.draw(p_178510_1_);
      GlStateManager.popMatrix();
      GL11.glEndList();
   }

   private void uploadVertexBuffer(WorldRenderer p_178506_1_, VertexBuffer vertexBufferIn) {
      this.vertexUploader.setVertexBuffer(vertexBufferIn);
      this.vertexUploader.draw(p_178506_1_);
   }

   public void clearChunkUpdates() {
      while (!this.queueChunkUpdates.isEmpty()) {
         ChunkCompileTaskGenerator chunkcompiletaskgenerator = this.queueChunkUpdates.poll();
         if (chunkcompiletaskgenerator != null) {
            chunkcompiletaskgenerator.finish();
         }
      }
   }

   public boolean hasChunkUpdates() {
      return this.queueChunkUpdates.isEmpty() && this.queueChunkUploads.isEmpty();
   }

   public void pauseChunkUpdates() {
      while (this.listPausedBuilders.size() != this.countRenderBuilders) {
         try {
            this.runChunkUploads(Long.MAX_VALUE);
            RegionRenderCacheBuilder builder = this.queueFreeRenderBuilders.poll(100L, TimeUnit.MILLISECONDS);
            if (builder != null) {
               this.listPausedBuilders.add(builder);
            }
         } catch (InterruptedException var2) {
         }
      }
   }

   public void resumeChunkUpdates() {
      this.queueFreeRenderBuilders.addAll(this.listPausedBuilders);
      this.listPausedBuilders.clear();
   }
}
