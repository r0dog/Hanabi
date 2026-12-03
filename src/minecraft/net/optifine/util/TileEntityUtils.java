package net.optifine.util;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.tileentity.TileEntityBrewingStand;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityDispenser;
import net.minecraft.tileentity.TileEntityEnchantmentTable;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.IWorldNameable;
import net.optifine.Config;

public class TileEntityUtils {
   public static String getTileEntityName(IBlockAccess blockAccess, BlockPos blockPos) {
      TileEntity te = blockAccess.getTileEntity(blockPos);
      return getTileEntityName(te);
   }

   public static String getTileEntityName(TileEntity te) {
      if (!(te instanceof IWorldNameable)) {
         return null;
      } else {
         IWorldNameable iwn = (IWorldNameable)te;
         updateTileEntityName(te);
         return !iwn.hasCustomName() ? null : iwn.getName();
      }
   }

   public static void updateTileEntityName(TileEntity te) {
      BlockPos pos = te.getPos();
      String name = getTileEntityRawName(te);
      if (name == null) {
         String nameServer = getServerTileEntityRawName(pos);
         nameServer = Config.normalize(nameServer);
         setTileEntityRawName(te, nameServer);
      }
   }

   public static String getServerTileEntityRawName(BlockPos blockPos) {
      TileEntity tes = IntegratedServerUtils.getTileEntity(blockPos);
      return tes == null ? null : getTileEntityRawName(tes);
   }

   public static String getTileEntityRawName(TileEntity te) {
      if (te instanceof TileEntityBeacon) {
         return (String)((TileEntityBeacon)te).getRawCustomName();
      } else if (te instanceof TileEntityBrewingStand) {
         return (String)((TileEntityBrewingStand)te).getRawCustomName();
      } else if (te instanceof TileEntityEnchantmentTable) {
         return (String)((TileEntityEnchantmentTable)te).getRawCustomName();
      } else if (te instanceof TileEntityFurnace) {
         return (String)((TileEntityFurnace)te).getRawCustomName();
      } else {
         if (te instanceof IWorldNameable) {
            IWorldNameable iwn = (IWorldNameable)te;
            if (iwn.hasCustomName()) {
               return iwn.getName();
            }
         }

         return null;
      }
   }

   public static boolean setTileEntityRawName(TileEntity te, String name) {
      if (te instanceof TileEntityBeacon) {
         ((TileEntityBeacon)te).setName(name);
         return true;
      } else if (te instanceof TileEntityBrewingStand) {
         ((TileEntityBrewingStand)te).setName(name);
         return true;
      } else if (te instanceof TileEntityEnchantmentTable) {
         ((TileEntityEnchantmentTable)te).setCustomName(name);
         return true;
      } else if (te instanceof TileEntityFurnace) {
         ((TileEntityFurnace)te).setCustomInventoryName(name);
         return true;
      } else if (te instanceof TileEntityChest) {
         ((TileEntityChest)te).setCustomName(name);
         return true;
      } else if (te instanceof TileEntityDispenser) {
         ((TileEntityDispenser)te).setCustomName(name);
         return true;
      } else if (te instanceof TileEntityHopper) {
         ((TileEntityHopper)te).setCustomName(name);
         return true;
      } else {
         return false;
      }
   }
}
