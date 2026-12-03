package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.ModelSilverfish;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderSilverfish;
import net.minecraft.entity.monster.EntitySilverfish;
import net.optifine.Config;

public class ModelAdapterSilverfish extends ModelAdapter {
   public ModelAdapterSilverfish() {
      super(EntitySilverfish.class, "silverfish", 0.3F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelSilverfish();
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelSilverfish)) {
         return null;
      } else {
         ModelSilverfish modelSilverfish = (ModelSilverfish)model;
         String PREFIX_BODY = "body";
         if (modelPart.startsWith(PREFIX_BODY)) {
            ModelRenderer[] bodyParts = (ModelRenderer[])modelSilverfish.getSilverfishBodyParts();
            if (bodyParts == null) {
               return null;
            } else {
               String numStr = modelPart.substring(PREFIX_BODY.length());
               int index = Config.parseInt(numStr, -1);
               index--;
               return index >= 0 && index < bodyParts.length ? bodyParts[index] : null;
            }
         } else {
            String PREFIX_WINGS = "wing";
            if (modelPart.startsWith(PREFIX_WINGS)) {
               ModelRenderer[] wings = (ModelRenderer[])modelSilverfish.getSilverfishWings();
               if (wings == null) {
                  return null;
               } else {
                  String numStr = modelPart.substring(PREFIX_WINGS.length());
                  int index = Config.parseInt(numStr, -1);
                  index--;
                  return index >= 0 && index < wings.length ? wings[index] : null;
               }
            } else {
               return null;
            }
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{"body1", "body2", "body3", "body4", "body5", "body6", "body7", "wing1", "wing2", "wing3"};
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      RenderSilverfish render = new RenderSilverfish(renderManager);
      render.mainModel = modelBase;
      render.shadowSize = shadowSize;
      return render;
   }
}
