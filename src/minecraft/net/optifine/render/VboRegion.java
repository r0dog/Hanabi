package net.optifine.render;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.benchmark.ChunkRenderBenchmark;
import net.minecraft.client.benchmark.ChunkRenderBenchmark.Metric;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.VboRenderList;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumWorldBlockLayer;
import net.optifine.Config;
import net.optifine.util.LinkedList;

public class VboRegion {
   private static final int INITIAL_DRAW_CAPACITY = 32;
   private static final int MAX_COMPACTION_SCAN = 32;
   private EnumWorldBlockLayer layer = null;
   private int glBufferId = OpenGlHelper.glGenBuffers();
   private int capacity = 4096;
   private int positionTop = 0;
   private int sizeUsed;
   private LinkedList<VboRange> rangeList = new LinkedList<>();
   private VboRange compactRangeLast = null;
   private IntBuffer bufferIndexVertex = Config.createDirectIntBuffer(INITIAL_DRAW_CAPACITY);
   private IntBuffer bufferCountVertex = Config.createDirectIntBuffer(INITIAL_DRAW_CAPACITY);
   private int drawMode = 7;
   private final int vertexBytes = DefaultVertexFormats.BLOCK.getNextOffset();

   public VboRegion(EnumWorldBlockLayer layer) {
      this.layer = layer;
      this.bindBuffer();
      long capacityBytes = this.toBytes(this.capacity);
      OpenGlHelper.glBufferData(OpenGlHelper.GL_ARRAY_BUFFER, capacityBytes, OpenGlHelper.GL_STATIC_DRAW);
      this.unbindBuffer();
   }

   public void bufferData(ByteBuffer data, VboRange range) {
      int posOld = range.getPosition();
      int sizeOld = range.getSize();
      int sizeNew = this.toVertex((long)data.limit());
      boolean wasTail = posOld >= 0 && range.getPositionNext() == this.positionTop;
      if (sizeNew <= 0) {
         if (posOld >= 0) {
            range.setPosition(-1);
            range.setSize(0);
            this.rangeList.remove(range.getNode());
            this.sizeUsed -= sizeOld;
            if (wasTail) {
               this.trimTail();
            }
         }
      } else {
         if (wasTail) {
            this.checkVboSize(posOld + sizeNew);
            this.positionTop = posOld + sizeNew;
         } else if (sizeNew > sizeOld) {
            this.allocateRange(range, sizeNew);
         }

         range.setSize(sizeNew);
         this.sizeUsed += sizeNew - sizeOld;
         long positionBytes = this.toBytes(range.getPosition());
         ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.sampling();
         long begin = benchmark != null ? System.nanoTime() : 0L;
         this.bindBuffer();
         OpenGlHelper.glBufferSubData(OpenGlHelper.GL_ARRAY_BUFFER, positionBytes, data);
         this.unbindBuffer();
         if (benchmark != null) {
            benchmark.record(Metric.VBO_WRITE_NS, System.nanoTime() - begin);
         }
      }
   }

   private void allocateRange(VboRange range, int size) {
      LinkedList.Node<VboRange> previous = this.rangeList.getLast();
      int position = this.positionTop;
      if (size > this.capacity - position && size <= this.capacity - this.sizeUsed + range.getSize()) {
         LinkedList.Node<VboRange> precedingGap = null;
         int gapStart = 0;
         for (LinkedList.Node<VboRange> node : this.rangeList) {
            VboRange occupied = node.getItem();
            if (occupied == range) {
               continue;
            }
            if (size <= occupied.getPosition() - gapStart) {
               previous = precedingGap;
               position = gapStart;
               break;
            }
            precedingGap = node;
            gapStart = occupied.getPositionNext();
         }
      }

      this.checkVboSize(position + size);
      if (range.getPosition() >= 0) {
         this.rangeList.remove(range.getNode());
      }
      range.setPosition(position);
      this.rangeList.addAfter(previous, range.getNode());
      this.positionTop = Math.max(this.positionTop, position + size);
   }

   public long compact(long byteBudget, boolean allowOversized) {
      if (this.rangeList.isEmpty() || this.positionTop <= (long)this.sizeUsed * 11 / 10) {
         return 0L;
      }

      VboRange range = this.compactRangeLast;
      if (range == null || !this.rangeList.contains(range.getNode())) {
         range = this.rangeList.getFirst().getItem();
      }

      long moved = 0L;
      for (int scanned = 0; range != null && scanned < MAX_COMPACTION_SCAN && moved < byteBudget; scanned++) {
         VboRange previous = range.getPrev();
         VboRange next = range.getNext();
         int destination = previous == null ? 0 : previous.getPositionNext();
         int gap = range.getPosition() - destination;
         int vertices = range.getSize();
         if (gap == 0) {
            range = next;
            continue;
         }

         boolean moveToTail = vertices > gap;
         if (moveToTail) {
            // Moving to the tail opens the gap for later ranges without an overlapping copy.
            if (next == null || vertices > this.capacity - this.positionTop) {
               range = next;
               continue;
            }
            destination = this.positionTop;
         }

         long bytes = this.toBytes(vertices);
         if (bytes > byteBudget - moved && (!allowOversized || moved != 0L)) {
            break;
         }
         this.copyVboData(range.getPosition(), destination, vertices);
         range.setPosition(destination);
         if (moveToTail) {
            this.positionTop += vertices;
            this.rangeList.remove(range.getNode());
            this.rangeList.addLast(range.getNode());
         } else if (next == null) {
            this.trimTail();
         }
         moved += bytes;
         range = next;
      }
      this.compactRangeLast = range;
      return moved;
   }

   private void trimTail() {
      LinkedList.Node<VboRange> last = this.rangeList.getLast();
      this.positionTop = last == null ? 0 : last.getItem().getPositionNext();
   }

   public void validateRanges() {
      int count = 0;
      int size = 0;

      for (LinkedList.Node<VboRange> node : this.rangeList) {
         VboRange range = node.getItem();
         count++;
         size += range.getSize();
         if (range.getPosition() < 0 || range.getSize() <= 0 || range.getPositionNext() > this.positionTop) {
            throw new RuntimeException("Invalid range: " + range);
         }

         VboRange rangePrev = range.getPrev();
         if (rangePrev != null && range.getPosition() < rangePrev.getPositionNext()) {
            throw new RuntimeException("Invalid range: " + range);
         }

         VboRange rangeNext = range.getNext();
         if (rangeNext != null && range.getPositionNext() > rangeNext.getPosition()) {
            throw new RuntimeException("Invalid range: " + range);
         }
      }

      if (count != this.rangeList.getSize()) {
         throw new RuntimeException("Invalid count: " + count + " <> " + this.rangeList.getSize());
      } else if (size != this.sizeUsed) {
         throw new RuntimeException("Invalid size: " + size + " <> " + this.sizeUsed);
      }
      LinkedList.Node<VboRange> last = this.rangeList.getLast();
      int end = last == null ? 0 : last.getItem().getPositionNext();
      if (this.positionTop != end || this.positionTop > this.capacity) {
         throw new IllegalStateException("Invalid VBO end for " + this.layer + ": " + this.positionTop + " <> " + end);
      }
   }

   private void checkVboSize(int sizeMin) {
      if (this.capacity < sizeMin) {
         this.expandVbo(sizeMin);
      }
   }

   private void copyVboData(int posFrom, int posTo, int size) {
      ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.sampling();
      long begin = benchmark != null ? System.nanoTime() : 0L;
      long posFromBytes = this.toBytes(posFrom);
      long posToBytes = this.toBytes(posTo);
      long sizeBytes = this.toBytes(size);
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_READ_BUFFER, this.glBufferId);
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_WRITE_BUFFER, this.glBufferId);
      OpenGlHelper.glCopyBufferSubData(OpenGlHelper.GL_COPY_READ_BUFFER, OpenGlHelper.GL_COPY_WRITE_BUFFER, posFromBytes, posToBytes, sizeBytes);
      Config.checkGlError("Copy VBO range");
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_READ_BUFFER, 0);
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_WRITE_BUFFER, 0);
      if (benchmark != null) {
         benchmark.record(Metric.VBO_MOVE_NS, System.nanoTime() - begin);
         benchmark.record(Metric.VBO_MOVE_BYTES, sizeBytes);
      }
   }

   private void expandVbo(int sizeMin) {
      ChunkRenderBenchmark benchmark = ChunkRenderBenchmark.sampling();
      long begin = benchmark != null ? System.nanoTime() : 0L;
      int capacityNew = this.capacity * 6 / 4;

      while (capacityNew < sizeMin) {
         capacityNew = capacityNew * 6 / 4;
      }

      long copyBytes = this.toBytes(this.positionTop);
      long capacityNewBytes = this.toBytes(capacityNew);
      int glBufferIdNew = OpenGlHelper.glGenBuffers();
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, glBufferIdNew);
      OpenGlHelper.glBufferData(OpenGlHelper.GL_ARRAY_BUFFER, capacityNewBytes, OpenGlHelper.GL_STATIC_DRAW);
      Config.checkGlError("Expand VBO");
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
      if (copyBytes != 0L) {
         OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_READ_BUFFER, this.glBufferId);
         OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_WRITE_BUFFER, glBufferIdNew);
         OpenGlHelper.glCopyBufferSubData(OpenGlHelper.GL_COPY_READ_BUFFER, OpenGlHelper.GL_COPY_WRITE_BUFFER, 0L, 0L, copyBytes);
         Config.checkGlError("Copy VBO: " + copyBytes);
         OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_READ_BUFFER, 0);
         OpenGlHelper.glBindBuffer(OpenGlHelper.GL_COPY_WRITE_BUFFER, 0);
      }
      OpenGlHelper.glDeleteBuffers(this.glBufferId);
      this.glBufferId = glBufferIdNew;
      this.capacity = capacityNew;
      if (benchmark != null) {
         benchmark.record(Metric.VBO_GROW_NS, System.nanoTime() - begin);
         benchmark.record(Metric.VBO_GROW_BYTES, copyBytes);
      }
   }

   public void bindBuffer() {
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, this.glBufferId);
   }

   public void drawArrays(int drawMode, VboRange range) {
      if (range.getSize() == 0) {
         return;
      }
      if (this.drawMode != drawMode) {
         if (this.bufferIndexVertex.position() > 0) {
            throw new IllegalArgumentException("Mixed region draw modes: " + this.drawMode + " != " + drawMode);
         }

         this.drawMode = drawMode;
      }

      if (!this.bufferIndexVertex.hasRemaining()) {
         this.bufferIndexVertex = growDrawBuffer(this.bufferIndexVertex);
         this.bufferCountVertex = growDrawBuffer(this.bufferCountVertex);
      }

      this.bufferIndexVertex.put(range.getPosition());
      this.bufferCountVertex.put(range.getSize());
   }

   private static IntBuffer growDrawBuffer(IntBuffer buffer) {
      IntBuffer expanded = Config.createDirectIntBuffer(buffer.capacity() * 2);
      ((Buffer)buffer).flip();
      expanded.put(buffer);
      return expanded;
   }

   public void finishDraw(VboRenderList vboRenderList) {
      if (this.bufferIndexVertex.position() == 0) {
         return;
      }
      this.bindBuffer();
      vboRenderList.setupArrayPointers();
      ((Buffer)this.bufferIndexVertex).flip();
      ((Buffer)this.bufferCountVertex).flip();
      GlStateManager.glMultiDrawArrays(this.drawMode, this.bufferIndexVertex, this.bufferCountVertex);
      ((Buffer)this.bufferIndexVertex).clear();
      ((Buffer)this.bufferCountVertex).clear();
   }

   public void unbindBuffer() {
      OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
   }

   public void deleteGlBuffers() {
      if (this.glBufferId >= 0) {
         OpenGlHelper.glDeleteBuffers(this.glBufferId);
         this.glBufferId = -1;
      }
   }

   private long toBytes(int vertex) {
      return (long)vertex * (long)this.vertexBytes;
   }

   private int toVertex(long bytes) {
      return (int)(bytes / (long)this.vertexBytes);
   }

   public int getPositionTop() {
      return this.positionTop;
   }
}
