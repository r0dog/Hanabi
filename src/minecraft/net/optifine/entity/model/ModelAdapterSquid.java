package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.ModelSquid;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderSquid;
import net.minecraft.entity.passive.EntitySquid;
import net.optifine.Config;

public class ModelAdapterSquid extends ModelAdapter {
   public ModelAdapterSquid() {
      super(EntitySquid.class, "squid", 0.7F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelSquid();
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelSquid)) {
         return null;
      } else {
         ModelSquid modelSquid = (ModelSquid)model;
         if (modelPart.equals("body")) {
            return (ModelRenderer)modelSquid.getSquidBody();
         } else {
            String PREFIX_TENTACLE = "tentacle";
            if (modelPart.startsWith(PREFIX_TENTACLE)) {
               ModelRenderer[] tentacles = (ModelRenderer[])modelSquid.getSquidTentacles();
               if (tentacles == null) {
                  return null;
               } else {
                  String numStr = modelPart.substring(PREFIX_TENTACLE.length());
                  int index = Config.parseInt(numStr, -1);
                  index--;
                  return index >= 0 && index < tentacles.length ? tentacles[index] : null;
               }
            } else {
               return null;
            }
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{"body", "tentacle1", "tentacle2", "tentacle3", "tentacle4", "tentacle5", "tentacle6", "tentacle7", "tentacle8"};
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      return new RenderSquid(renderManager, modelBase, shadowSize);
   }
}
