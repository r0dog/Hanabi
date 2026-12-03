package net.optifine.entity.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelDragon;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderDragon;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.boss.EntityDragon;

public class ModelAdapterDragon extends ModelAdapter {
   public ModelAdapterDragon() {
      super(EntityDragon.class, "dragon", 0.5F);
   }

   @Override
   public ModelBase makeModel() {
      return new ModelDragon(0.0F);
   }

   @Override
   public ModelRenderer getModelRenderer(ModelBase model, String modelPart) {
      if (!(model instanceof ModelDragon)) {
         return null;
      } else {
         ModelDragon modelDragon = (ModelDragon)model;
         if (modelPart.equals("head")) {
            return (ModelRenderer)modelDragon.getHead();
         } else if (modelPart.equals("spine")) {
            return (ModelRenderer)modelDragon.getSpine();
         } else if (modelPart.equals("jaw")) {
            return (ModelRenderer)modelDragon.getJaw();
         } else if (modelPart.equals("body")) {
            return (ModelRenderer)modelDragon.getBody();
         } else if (modelPart.equals("rear_leg")) {
            return (ModelRenderer)modelDragon.getRearLeg();
         } else if (modelPart.equals("front_leg")) {
            return (ModelRenderer)modelDragon.getFrontLeg();
         } else if (modelPart.equals("rear_leg_tip")) {
            return (ModelRenderer)modelDragon.getRearLegTip();
         } else if (modelPart.equals("front_leg_tip")) {
            return (ModelRenderer)modelDragon.getFrontLegTip();
         } else if (modelPart.equals("rear_foot")) {
            return (ModelRenderer)modelDragon.getRearFoot();
         } else if (modelPart.equals("front_foot")) {
            return (ModelRenderer)modelDragon.getFrontFoot();
         } else if (modelPart.equals("wing")) {
            return (ModelRenderer)modelDragon.getWing();
         } else {
            return modelPart.equals("wing_tip") ? (ModelRenderer)modelDragon.getWingTip() : null;
         }
      }
   }

   @Override
   public String[] getModelRendererNames() {
      return new String[]{
         "head", "spine", "jaw", "body", "rear_leg", "front_leg", "rear_leg_tip", "front_leg_tip", "rear_foot", "front_foot", "wing", "wing_tip"
      };
   }

   @Override
   public IEntityRenderer makeEntityRender(ModelBase modelBase, float shadowSize) {
      RenderManager renderManager = Minecraft.getMinecraft().getRenderManager();
      RenderDragon render = new RenderDragon(renderManager);
      render.mainModel = modelBase;
      render.shadowSize = shadowSize;
      return render;
   }
}
