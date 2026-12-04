package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import java.util.Arrays;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.potion.*;
import net.minecraft.util.MovingObjectPosition;

public final class InventoryActions extends FeatureGroup {
    public final Feature chest = add("cheststealer", PLAYER)
                                     .modes("allow_list", "allow_list", "deny_list", "all_items")
                                     .range("interval_ticks", 1, 20, 3);
    public final Feature armor = add("autoarmor", PLAYER).modes("always", "always", "inventory_only");
    public final Feature tool = add("autotool", PLAYER).modes("fastest", "fastest", "preserve");
    public final Feature inventory = add("inventorymanager", PLAYER).range("hotbar_slot", 1, 9, 1);
    public final Feature pot = add("autopot", PLAYER).modes("beneficial", "beneficial", "healing");
    public final Feature soup = add("autosoup", PLAYER)
                                    .modes("health_trigger", "health_trigger", "hunger_trigger")
                                    .rangeWhen("health", 1, 19, 12, "health_trigger");
    public final Feature eat = add("autoeat", PLAYER)
                                   .modes("first_slot", "first_slot", "nutrition", "saturation")
                                   .range("hunger", 1, 19, 14);
    public final Feature heal = add("autoheal", PLAYER).range("health", 1, 19, 10);
    public final Feature totem = add("autototem", PLAYER)
                                     .modes("inventory", "inventory", "hotbar")
                                     .text("item_name", "Totem of Undying")
                                     .range("health", 1, 19, 8);
    public final Feature refill =
        add("autofill", PLAYER).modes("any_stack", "any_stack", "blocks_only", "food_only");
    public final Feature weapon = add("auto32k", COMBAT).modes("look_target", "look_target", "attack_held");
    private final cn.hanabi.module.ItemSetting chestItems =
        chest.itemsWhen("minecraft:diamond", () -> !chest.using("all_items")).items;
    private final cn.hanabi.module.Setting.Slider soupHunger =
        soup.sliderWhen("hunger", 1, 19, 14, () -> soup.using("hunger_trigger"));
    private final cn.hanabi.module.Setting.Option reverseSlots = chest.toggle("reverse_slots", false);
    private final cn.hanabi.module.Setting.Option closeFinished = chest.toggle("close_finished", false);
    private final cn.hanabi.module.Setting.Option stillArmor = armor.toggle("stand_still", false);
    private final cn.hanabi.module.Setting.Slider armorDelay = armor.slider("interval_ticks", 1, 20, 4);
    private final cn.hanabi.module.Setting.Slider saveDurability =
        tool.sliderWhen("remaining_durability", 1, 64, 8, () -> tool.using("preserve"));
    private final ItemStack[] previous = new ItemStack[9];
    private EntityPlayer owner;
    private Feature consuming;
    private int oldSlot, useSlot, cooldown;
    private Item useItem;

    void reset() {
        Arrays.fill(previous, null);
        consuming = null;
        owner = null;
        cooldown = 0;
    }

    public boolean holdingUse(Minecraft mc) {
        return consuming != null && consuming.isEnabled() && mc.thePlayer == owner && mc.currentScreen == null
            && owner.inventory.currentItem == useSlot && owner.getItemInUse() != null
            && owner.getItemInUse().getItem() == useItem;
    }

    void tick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (owner != p) {
            reset();
            owner = p;
        }
        if (consuming != null && !holdingUse(mc)) {
            if (p.inventory.currentItem == useSlot)
                p.inventory.currentItem = oldSlot;
            consuming = null;
        }
        if (cooldown > 0)
            cooldown--;
        if (mc.playerController.isSpectator() || !p.isEntityAlive() || p.inventory.getItemStack() != null)
            return;
        if (mc.currentScreen instanceof GuiChest && p.openContainer instanceof ContainerChest) {
            if (chest.isEnabled() && cooldown == 0)
                transfer(mc, (ContainerChest) p.openContainer);
            return;
        }
        if ((mc.currentScreen != null && !(mc.currentScreen instanceof GuiInventory))
            || p.openContainer != p.inventoryContainer || consuming != null || p.isUsingItem())
            return;
        if (mc.currentScreen == null && cooldown == 0) {
            if (supply(mc))
                return;
            if (tool.isEnabled() && mc.gameSettings.keyBindAttack.isKeyDown() && mc.objectMouseOver != null
                && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                Block block = mc.theWorld.getBlockState(mc.objectMouseOver.getBlockPos()).getBlock();
                int best = p.inventory.currentItem;
                float score = p.getHeldItem() == null ? 1 : p.getHeldItem().getStrVsBlock(block);
                for (int i = 0; i < 9; i++) {
                    ItemStack s = p.inventory.getStackInSlot(i);
                    if (s != null
                        && (!tool.using("preserve") || !s.isItemStackDamageable()
                            || s.getMaxDamage() - s.getItemDamage() > saveDurability.get())
                        && s.getStrVsBlock(block) > score) {
                        score = s.getStrVsBlock(block);
                        best = i;
                    }
                }
                p.inventory.currentItem = best;
            } else if (weapon.isEnabled()
                && (weapon.using("attack_held")
                        ? mc.gameSettings.keyBindAttack.isKeyDown()
                        : mc.objectMouseOver != null && mc.objectMouseOver.entityHit != null)) {
                int best = bestSword(p, 9);
                if (best >= 0
                    && EnchantmentHelper.getEnchantmentLevel(
                           Enchantment.sharpness.effectId, p.inventory.getStackInSlot(best))
                        > 5)
                    p.inventory.currentItem = best;
            }
        }
        if (cooldown == 0 && armor.isEnabled()
            && (!armor.using("inventory_only") || mc.currentScreen instanceof GuiInventory)
            && (!stillArmor.get()
                || (Math.abs(p.posX - p.lastTickPosX) < .003 && Math.abs(p.posZ - p.lastTickPosZ) < .003))
            && equipArmor(mc))
            return;
        if (cooldown == 0 && inventory.isEnabled()) {
            int best = bestSword(p, 36), slot = inventory.value() - 1;
            if (best >= 0 && best != slot
                && swordScore(p.inventory.getStackInSlot(best)) > swordScore(p.inventory.getStackInSlot(slot))) {
                swap(mc, best, slot);
                return;
            }
        }
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = p.inventory.getStackInSlot(slot);
            if (refill.isEnabled() && mc.currentScreen == null && stack == null && previous[slot] != null) {
                if (cooldown != 0)
                    continue;
                for (int i = 9; i < 36; i++) {
                    ItemStack source = p.inventory.getStackInSlot(i);
                    if (source != null && source.isItemEqual(previous[slot])
                        && ItemStack.areItemStackTagsEqual(source, previous[slot])) {
                        swap(mc, i, slot);
                        previous[slot] = null;
                        return;
                    }
                }
            }
            if (stack == null || !refill.isEnabled()
                || (refill.using("blocks_only") && !(stack.getItem() instanceof ItemBlock))
                || (refill.using("food_only") && !(stack.getItem() instanceof ItemFood)))
                previous[slot] = null;
            else if (previous[slot] == null || !stack.isItemEqual(previous[slot])
                || !ItemStack.areItemStackTagsEqual(stack, previous[slot]))
                previous[slot] = stack.copy();
        }
    }

    private boolean supply(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (mc.gameSettings.keyBindUseItem.isKeyDown())
            return false;
        if (totem.isEnabled() && p.getHealth() <= totem.value()) {
            for (int i = 0; i < (totem.using("hotbar") ? 9 : 36); i++) {
                ItemStack stack = p.inventory.getStackInSlot(i);
                if (stack == null
                    || !(stack.getDisplayName().equalsIgnoreCase(totem.text.get())
                        || Item.itemRegistry.getNameForObject(stack.getItem())
                            .toString()
                            .equals("minecraft:totem_of_undying")))
                    continue;
                if (i > 8)
                    swap(mc, i, p.inventory.currentItem);
                else
                    p.inventory.currentItem = i;
                return true;
            }
        }
        LocalRules rules = mc.getHanabi().features().rules;
        boolean privateWorld = LocalRules.forPlayer(p) != null;
        int foodSlot = eat.isEnabled() ? chooseFood(p) : -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (stack == null)
                continue;
            Item item = stack.getItem();
            Feature reason = null;
            if (heal.isEnabled() && p.getHealth() <= heal.value() && item == Items.golden_apple
                && !p.isPotionActive(Potion.regeneration))
                reason = heal;
            else if (soup.isEnabled() && item == Items.mushroom_stew
                && (soup.using("health_trigger") ? p.getHealth() <= soup.value()
                                                 : p.getFoodStats().getFoodLevel() <= soupHunger.get())
                && p.canEat(false))
                reason = soup;
            else if (pot.isEnabled() && item instanceof ItemPotion && !ItemPotion.isSplash(stack.getMetadata())
                && usefulPotion(p, stack))
                reason = pot;
            else if (i == foodSlot)
                reason = eat;
            else if (item instanceof ItemPotion && !ItemPotion.isSplash(stack.getMetadata()))
                reason = potionAbility(p, stack, rules, privateWorld);
            if (reason == null)
                continue;
            oldSlot = p.inventory.currentItem;
            useSlot = i;
            useItem = item;
            p.inventory.currentItem = i;
            if (mc.playerController.sendUseItem(p, mc.theWorld, stack) && p.isUsingItem())
                consuming = reason;
            else
                p.inventory.currentItem = oldSlot;
            cooldown = 5;
            return true;
        }
        return false;
    }

    private int chooseFood(EntityPlayer p) {
        if (p.getFoodStats().getFoodLevel() > eat.value())
            return -1;
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (stack == null || !(stack.getItem() instanceof ItemFood))
                continue;
            ItemFood food = (ItemFood) stack.getItem();
            if (food == Items.golden_apple || food == Items.rotten_flesh || food == Items.spider_eye
                || food == Items.poisonous_potato || (food == Items.fish && stack.getMetadata() == 3))
                continue;
            if (eat.using("first_slot"))
                return i;
            double score = food.getHealAmount(stack);
            if (eat.using("saturation"))
                score *= food.getSaturationModifier(stack);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static Feature potionAbility(EntityPlayer p, ItemStack stack, LocalRules rules, boolean privateWorld) {
        List<PotionEffect> effects = Items.potionitem.getEffects(stack);
        if (effects == null)
            return null;
        Feature choice = null;
        for (PotionEffect effect : effects) {
            int id = effect.getPotionID();
            if (Potion.potionTypes[id].isBadEffect())
                return null;
            if (p.isPotionActive(id))
                continue;
            Feature ability = id == Potion.moveSpeed.id          ? rules.speed
                : id == Potion.jump.id                           ? rules.highJump
                : id == Potion.regeneration.id && p.shouldHeal() ? rules.regen
                                                                 : null;
            if (ability != null && ability.isEnabled()
                && (ability.using("potion") || (!privateWorld && ability.using("adaptive"))))
                choice = ability;
        }
        return choice;
    }

    private boolean usefulPotion(EntityPlayer p, ItemStack stack) {
        List<PotionEffect> effects = Items.potionitem.getEffects(stack);
        if (effects == null)
            return false;
        boolean useful = false;
        for (PotionEffect effect : effects) {
            int id = effect.getPotionID();
            if (Potion.potionTypes[id].isBadEffect())
                return false;
            if (pot.using("healing") && id != Potion.heal.id && id != Potion.regeneration.id)
                continue;
            if (id == Potion.heal.id ? p.getHealth() < p.getMaxHealth() : !p.isPotionActive(id))
                useful = true;
        }
        return useful;
    }

    private void transfer(Minecraft mc, ContainerChest container) {
        EntityPlayer p = mc.thePlayer;
        int count = container.getLowerChestInventory().getSizeInventory();
        for (int offset = 0; offset < count; offset++) {
            int i = reverseSlots.get() ? count - 1 - offset : offset;
            ItemStack stack = container.getSlot(i).getStack();
            if (stack == null
                || !acceptsChestItem(
                    chest.mode.get(), chestItems.get().contains(cn.hanabi.module.ItemSetting.key(stack))))
                continue;
            boolean space = false;
            for (ItemStack held : p.inventory.mainInventory) {
                if (held == null
                    || (held.stackSize < held.getMaxStackSize() && held.isItemEqual(stack)
                        && ItemStack.areItemStackTagsEqual(held, stack))) {
                    space = true;
                    break;
                }
            }
            if (space) {
                mc.playerController.windowClick(container.windowId, i, 0, 1, p);
                cooldown = chest.value();
                return;
            }
        }
        if (closeFinished.get())
            mc.thePlayer.closeScreen();
    }

    static boolean acceptsChestItem(String mode, boolean listed) {
        return mode.equals("all_items") || (mode.equals("allow_list") == listed);
    }

    private boolean equipArmor(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        for (int type = 0; type < 4; type++) {
            ItemStack worn = p.inventory.armorItemInSlot(3 - type);
            double best = armorScore(worn);
            int index = -1;
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.inventory.getStackInSlot(i);
                if (s != null && s.getItem() instanceof ItemArmor && ((ItemArmor) s.getItem()).armorType == type
                    && armorScore(s) > best) {
                    best = armorScore(s);
                    index = i;
                }
            }
            if (index < 0 || (worn != null && p.inventory.getFirstEmptyStack() < 0))
                continue;
            int slot =
                worn != null ? 5 + type : p.inventoryContainer.getSlotFromInventory(p.inventory, index).slotNumber;
            mc.playerController.windowClick(p.inventoryContainer.windowId, slot, 0, 1, p);
            cooldown = armorDelay.get().intValue();
            return true;
        }
        return false;
    }

    private static double armorScore(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemArmor))
            return 0;
        return ((ItemArmor) stack.getItem()).damageReduceAmount
            + EnchantmentHelper.getEnchantmentLevel(Enchantment.protection.effectId, stack) * .7
            + (1 - stack.getItemDamage() / (double) Math.max(1, stack.getMaxDamage())) * .01;
    }
    private static double swordScore(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemSword))
            return 0;
        return 4 + ((ItemSword) stack.getItem()).getDamageVsEntity()
            + 1.25 * EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack);
    }
    private static int bestSword(EntityPlayer p, int count) {
        int best = -1;
        double score = 0;
        for (int i = 0; i < count; i++) {
            double s = swordScore(p.inventory.getStackInSlot(i));
            if (s > score) {
                score = s;
                best = i;
            }
        }
        return best;
    }
    private void swap(Minecraft mc, int from, int hotbar) {
        EntityPlayer p = mc.thePlayer;
        Slot slot = p.inventoryContainer.getSlotFromInventory(p.inventory, from);
        if (slot != null)
            mc.playerController.windowClick(p.inventoryContainer.windowId, slot.slotNumber, hotbar, 2, p);
        cooldown = 4;
    }
}
