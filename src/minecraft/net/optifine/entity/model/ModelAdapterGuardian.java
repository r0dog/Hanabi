package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelGuardian;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderGuardian;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.monster.EntityGuardian;
import net.optifine.Config;

public class ModelAdapterGuardian extends ModelAdapter {
   public ModelAdapterGuardian() {
      super(EntityGuardian.class, "guardian", 0.5F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelGuardian();
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelGuardian)) {
         return null;
      } else {
         ModelGuardian modelGuardian = (ModelGuardian)model;
         if (modelPart.equals("body")) {
            return (ModelRenderer)modelGuardian.getGuardianBody();
         } else if (modelPart.equals("eye")) {
            return (ModelRenderer)modelGuardian.getGuardianEye();
         } else {
            String PREFIX_SPINE = "spine";
            if (modelPart.startsWith(PREFIX_SPINE)) {
               ModelRenderer[] spines = (ModelRenderer[])modelGuardian.getGuardianSpines();
               if (spines == null) {
                  return null;
               } else {
                  String numStr = modelPart.substring(PREFIX_SPINE.length());
                  int index = Config.parseInt(numStr, -1);
                  index--;
                  return index >= 0 && index < spines.length ? spines[index] : null;
               }
            } else {
               String PREFIX_TAIL = "tail";
               if (modelPart.startsWith(PREFIX_TAIL)) {
                  ModelRenderer[] tails = (ModelRenderer[])modelGuardian.getGuardianTail();
                  if (tails == null) {
                     return null;
                  } else {
                     String numStr = modelPart.substring(PREFIX_TAIL.length());
                     int index = Config.parseInt(numStr, -1);
                     index--;
                     return index >= 0 && index < tails.length ? tails[index] : null;
                  }
               } else {
                  return null;
               }
            }
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{
         "body",
         "eye",
         "spine1",
         "spine2",
         "spine3",
         "spine4",
         "spine5",
         "spine6",
         "spine7",
         "spine8",
         "spine9",
         "spine10",
         "spine11",
         "spine12",
         "tail1",
         "tail2",
         "tail3"
      };
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      RenderGuardian render = new RenderGuardian(renderManager);
      render.mainModel = modelBase;
      render.shadowSize = shadowSize;
      return render;
   }
}
