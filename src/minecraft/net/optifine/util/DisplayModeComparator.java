package net.optifine.util;

import java.util.Comparator;
import net.minecraft.client.platform.VideoMode;

public class DisplayModeComparator implements Comparator {
   @Override
   public int compare(Object o1, Object o2) {
      VideoMode dm1 = (VideoMode)o1;
      VideoMode dm2 = (VideoMode)o2;
      if (dm1.getWidth() != dm2.getWidth()) {
         return dm1.getWidth() - dm2.getWidth();
      } else if (dm1.getHeight() != dm2.getHeight()) {
         return dm1.getHeight() - dm2.getHeight();
      } else if (dm1.getBitsPerPixel() != dm2.getBitsPerPixel()) {
         return dm1.getBitsPerPixel() - dm2.getBitsPerPixel();
      } else {
         return dm1.getFrequency() != dm2.getFrequency() ? dm1.getFrequency() - dm2.getFrequency() : 0;
      }
   }
}
