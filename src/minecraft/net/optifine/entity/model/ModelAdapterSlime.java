package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.ModelSlime;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderSlime;
import net.minecraft.entity.monster.EntitySlime;

public class ModelAdapterSlime extends ModelAdapter {
   public ModelAdapterSlime() {
      super(EntitySlime.class, "slime", 0.25F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelSlime(16);
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelSlime)) {
         return null;
      } else {
         ModelSlime modelSlime = (ModelSlime)model;
         if (modelPart.equals("body")) {
            return (ModelRenderer)modelSlime.getSlimeBodies();
         } else if (modelPart.equals("left_eye")) {
            return (ModelRenderer)modelSlime.getSlimeRightEye();
         } else if (modelPart.equals("right_eye")) {
            return (ModelRenderer)modelSlime.getSlimeLeftEye();
         } else {
            return modelPart.equals("mouth") ? (ModelRenderer)modelSlime.getSlimeMouth() : null;
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{"body", "left_eye", "right_eye", "mouth"};
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      return new RenderSlime(renderManager, modelBase, shadowSize);
   }
}
