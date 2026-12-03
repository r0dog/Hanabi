package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelMagmaCube;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderMagmaCube;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.monster.EntityMagmaCube;
import net.optifine.Config;

public class ModelAdapterMagmaCube extends ModelAdapter {
   public ModelAdapterMagmaCube() {
      super(EntityMagmaCube.class, "magma_cube", 0.5F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelMagmaCube();
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelMagmaCube)) {
         return null;
      } else {
         ModelMagmaCube modelMagmaCube = (ModelMagmaCube)model;
         if (modelPart.equals("core")) {
            return (ModelRenderer)modelMagmaCube.getCore();
         } else {
            String PREFIX_SEGMENTS = "segment";
            if (modelPart.startsWith(PREFIX_SEGMENTS)) {
               ModelRenderer[] segments = (ModelRenderer[])modelMagmaCube.getSegments();
               if (segments == null) {
                  return null;
               } else {
                  String numStr = modelPart.substring(PREFIX_SEGMENTS.length());
                  int index = Config.parseInt(numStr, -1);
                  index--;
                  return index >= 0 && index < segments.length ? segments[index] : null;
               }
            } else {
               return null;
            }
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{"core", "segment1", "segment2", "segment3", "segment4", "segment5", "segment6", "segment7", "segment8"};
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      RenderMagmaCube render = new RenderMagmaCube(renderManager);
      render.mainModel = modelBase;
      render.shadowSize = shadowSize;
      return render;
   }
}
