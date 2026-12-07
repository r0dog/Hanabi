package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;
import java.util.Arrays;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.potion.*;
import net.minecraft.util.MovingObjectPosition;

public final class InventoryActions extends FeatureGroup {
    final Feature aura = add("chestaura", PLAYER);
    final ChestAura chestAura = new ChestAura(aura);
    public final Feature chest = add("cheststealer", PLAYER)
                                     .modes("all_items", "all_items", "useful_items", "inventory_rules", "allow_list", "deny_list")
                                     .range("interval_ticks", 1, 20, 3);
    public final Feature armor = add("autoarmor", PLAYER).modes("always", "always", "inventory_only");
    public final Feature tool = add("autotool", PLAYER).modes("fastest", "fastest", "preserve");
    public final Feature inventory = add("inventorymanager", PLAYER).modes("always", "always", "inventory_only").range("hotbar_slot", 1, 9, 1);
    public final Feature autoUse = add("autouse", PLAYER);
    private final Setting.Option selectedItems = autoUse.toggle("use_selected", true);
    private final Setting.Option eat = autoUse.toggle("use_food", false);
    private final Setting.Option pot = autoUse.toggle("use_potions", false);
    private final Setting.Option soup = autoUse.toggle("use_soup", false);
    private final Setting.Option heal = autoUse.toggle("use_healing_apple", false);
    private enum Loadout { GOLDEN_APPLE, SWORD, PICKAXE, AXE, SHOVEL, BLOCKS, FOOD, BOW }
    private final cn.hanabi.module.Setting.Slider[] hotbarSlots = {
        inventory.slider("golden_apple_slot", 0, 9, 8),
        inventory.amount, inventory.slider("pickaxe_slot", 0, 9, 2), inventory.slider("axe_slot", 0, 9, 3),
        inventory.slider("shovel_slot", 0, 9, 4), inventory.slider("blocks_slot", 0, 9, 5),
        inventory.slider("food_slot", 0, 9, 9), inventory.slider("bow_slot", 0, 9, 0)
    };
    private final cn.hanabi.module.Setting.Slider foodHealth = autoUse.sliderWhen("health", 1, 20, 16, selectedItems::get);
    final cn.hanabi.module.Setting.Option pauseInCombat = autoUse.toggle("pause_in_combat", false);
    final InventoryRetention retention = new InventoryRetention(inventory);
    private final Setting.Mode potMode = autoUse.choiceWhen("potion_choice", "beneficial", pot::get, "beneficial", "healing");
    private final Setting.Slider potHealth = autoUse.sliderWhen("potion_health", 1, 20, 16, pot::get);
    private final Setting.Option splash = autoUse.optionWhen("splash_at_feet", true, pot::get);
    private final Setting.Mode eatMode = autoUse.choiceWhen("food_choice", "first_slot", eat::get, "first_slot", "nutrition", "saturation");
    private final Setting.Slider foodHunger = autoUse.sliderWhen("hunger", 1, 19, 14, eat::get);
    private final Setting.Mode soupMode = autoUse.choiceWhen("soup_trigger", "health_trigger", soup::get, "health_trigger", "hunger_trigger");
    private final Setting.Slider soupHealth = autoUse.sliderWhen("soup_health", 1, 19, 12, () -> soup.get() && soupMode.get().equals("health_trigger"));
    private final Setting.Slider appleHealth = autoUse.sliderWhen("apple_health", 1, 19, 10, heal::get);
    public final Feature refill =
        add("autofill", PLAYER).modes("any_stack", "any_stack", "blocks_only", "food_only");
    public final ChestStealer chestStealer = new ChestStealer(chest, this);
    private final cn.hanabi.module.Setting.Slider soupHunger =
        autoUse.sliderWhen("soup_hunger", 1, 19, 14, () -> soup.get() && soupMode.get().equals("hunger_trigger"));
    private final cn.hanabi.module.Setting.Option stillArmor = armor.toggle("stand_still", false);
    private final cn.hanabi.module.Setting.Slider armorDelay = armor.slider("interval_ticks", 1, 20, 4);
    private final cn.hanabi.module.Setting.Slider saveDurability =
        tool.sliderWhen("remaining_durability", 1, 64, 8, () -> tool.using("preserve"));
    private final ItemStack[] previous = new ItemStack[9];
    private EntityPlayer owner;
    private int originalToolSlot = -1, selectedToolSlot = -1;
    private Feature consuming;
    private int oldSlot, useSlot, cooldown, nextUseSlot = -1;
    private Item useItem;

    InventoryActions() {
        autoUse.items = autoUse.itemList("items", selectedItems::get, "minecraft:mushroom_stew", "minecraft:golden_apple");
        autoUse.amount = autoUse.sliderWhen("interval_ticks", 1, 100, 10, () -> selectedItems.get() || heal.get());
        autoUse.groupSettings("supplies", selectedItems, eat, pot, soup, heal, pauseInCombat);
        autoUse.groupSettings("selected_items", autoUse.items, foodHealth, autoUse.amount);
        autoUse.groupSettings("food", eatMode, foodHunger);
        autoUse.groupSettings("potions", potMode, potHealth, splash);
        autoUse.groupSettings("soup", soupMode, soupHealth, soupHunger);
        autoUse.groupSettings("healing_apple", appleHealth);
    }

    void reset() {
        chestAura.reset();
        chestStealer.reset();
        Arrays.fill(previous, null);
        consuming = null;
        owner = null;
        originalToolSlot = selectedToolSlot = -1;
        nextUseSlot = -1;
        cooldown = 0;
    }

    public boolean holdingUse(Minecraft mc) {
        return consuming != null && consuming.isEnabled() && mc.thePlayer == owner && mc.currentScreen == null
            && owner.inventory.currentItem == useSlot && owner.getItemInUse() != null
            && owner.getItemInUse().getItem() == useItem;
    }

    void beginTick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (owner != p) {
            reset();
            owner = p;
        }
        chestAura.observeWindow(mc);
        if (originalToolSlot >= 0 && (p.inventory.currentItem != selectedToolSlot || !tool.isEnabled()
                || (!mc.gameSettings.keyBindAttack.isKeyDown() && !mc.playerController.getIsHittingBlock()))) {
            if (p.inventory.currentItem == selectedToolSlot) {
                p.inventory.currentItem = originalToolSlot;
                mc.playerController.syncCurrentPlayItem();
            }
            originalToolSlot = selectedToolSlot = -1;
        }
        if (consuming == autoUse && p.isUsingItem() && p.getItemInUseDuration() >= 20
                && (p.getItemInUse().getItemUseAction() == EnumAction.BOW || p.getItemInUse().getItemUseAction() == EnumAction.BLOCK))
            mc.playerController.onStoppedUsingItem(p);
        if (consuming != null && !holdingUse(mc)) {
            if (p.inventory.currentItem == useSlot)
                p.inventory.currentItem = oldSlot;
            consuming = null;
        }
        if (cooldown > 0)
            cooldown--;
    }

    void tick(Minecraft mc, boolean available) {
        EntityPlayer p = mc.thePlayer;
        if (mc.currentScreen instanceof GuiChest && p.openContainer instanceof ContainerChest
            && ((GuiChest)mc.currentScreen).inventorySlots == p.openContainer && chest.isEnabled()) {
            if (!mc.playerController.isSpectator() && p.isEntityAlive() && p.inventory.getItemStack() == null)
                chestStealer.tick(mc, (ContainerChest)p.openContainer);
            return;
        }
        chestStealer.reset();
        if (mc.playerController.isSpectator() || !p.isEntityAlive() || p.inventory.getItemStack() != null)
            return;
        if ((mc.currentScreen != null && !(mc.currentScreen instanceof GuiInventory))
            || p.openContainer != p.inventoryContainer || consuming != null || p.isUsingItem() || mc.gameSettings.keyBindAttack.isKeyDown())
            return;
        if (mc.currentScreen == null && cooldown == 0 && supply(mc)) return;
        if (!available) return;
        if (chestAura.tryOpen(mc)) return;
        if (cooldown == 0 && armor.isEnabled()
            && (!armor.using("inventory_only") || mc.currentScreen instanceof GuiInventory)
            && (!stillArmor.get()
                || (Math.abs(p.posX - p.lastTickPosX) < .003 && Math.abs(p.posZ - p.lastTickPosZ) < .003))
            && equipArmor(mc))
            return;
        if (refillHotbar(mc, p)) return;
        if (cooldown == 0 && inventory.isEnabled() && (!inventory.using("inventory_only") || mc.currentScreen instanceof GuiInventory)) {
            if (retention.enabled.get() && !p.capabilities.isCreativeMode) {
                int[] bestArmor = bestArmorSlots(p.inventory);
                for (int i = 35; i >= 0; i--) {
                    ItemStack stack = p.inventory.getStackInSlot(i);
                    if (i == p.inventory.currentItem || stack == null) continue;
                    boolean spare = stack.getItem() instanceof ItemArmor && bestArmor[((ItemArmor)stack.getItem()).armorType] != i;
                    if (!spare && retention.discardSpareTools()) spare = redundantTool(p.inventory, i);
                    if (!retention.shouldDiscard(stack, selectedItems.get() ? autoUse : null, spare)) continue;
                    discard(mc, i);
                    return;
                }
                Feature supplies = selectedItems.get() ? autoUse : null;
                for (InventoryRetention.Supply group : InventoryRetention.Supply.values()) {
                    int excess = retention.excessSlot(p.inventory, supplies, group);
                    if (excess >= 0) { discard(mc, excess); return; }
                }
            }
            if (organizeHotbar(mc)) return;
        }
    }

    private boolean refillHotbar(Minecraft mc, EntityPlayer p) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = p.inventory.getStackInSlot(slot);
            if (slot == appleSlot() && previous[slot] != null && previous[slot].getItem() != Items.golden_apple)
                previous[slot] = null;
            if (refill.isEnabled() && mc.currentScreen == null && stack == null && previous[slot] != null) {
                if (cooldown != 0)
                    continue;
                for (int i = 9; i < 36; i++) {
                    ItemStack source = p.inventory.getStackInSlot(i);
                    if (source != null && source.isItemEqual(previous[slot])
                        && ItemStack.areItemStackTagsEqual(source, previous[slot])) {
                        swap(mc, i, slot);
                        previous[slot] = null;
                        return true;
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
        return false;
    }

    public void blockActivated(Minecraft mc, net.minecraft.util.BlockPos pos) {
        chestAura.clicked(mc, pos);
    }

    /** Select before the first mining click, including blocks broken in one tick. */
    public boolean prepareTool(Minecraft mc, net.minecraft.util.BlockPos pos) {
        if (!tool.isEnabled() || mc.playerController.isInCreativeMode() || mc.playerController.isSpectator()) return true;
        EntityPlayer player = mc.thePlayer;
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if (block.getMaterial() == net.minecraft.block.material.Material.air) return true;
        int current = player.inventory.currentItem, best = current;
        double bestScore = -1;
        for (int offset = 0; offset < 9; offset++) {
            int slot = (current + offset) % 9;
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (tool.using("preserve") && stack != null && stack.isItemStackDamageable()
                    && stack.getMaxDamage() - stack.getItemDamage() <= saveDurability.get()) continue;
            double score = stack == null ? 1 : stack.getStrVsBlock(block);
            if (score > 1) {
                int efficiency = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, stack);
                if (efficiency > 0) score += efficiency * efficiency + 1;
            }
            if (!block.getMaterial().isToolNotRequired() && (stack == null || !stack.canHarvestBlock(block)))
                score *= .3; // Vanilla hardness uses a divisor of 100 instead of 30.
            if (score > bestScore) {
                bestScore = score;
                best = slot;
            }
        }
        if (bestScore < 0) return false;
        if (best != current) {
            if (originalToolSlot < 0 || selectedToolSlot != current) originalToolSlot = current;
            selectedToolSlot = best;
            player.inventory.currentItem = best;
            mc.playerController.syncCurrentPlayItem();
        }
        return true;
    }

    private boolean canStartAutoUse(Minecraft mc) {
        return autoUse.isEnabled() && (!pauseInCombat.get() || (!mc.thePlayer.isInCombat()
            && mc.getHanabi().features().actions.combatTarget() == null));
    }

    boolean startGoldenApple(Minecraft mc, PlayerActions actions) {
        EntityPlayer p = mc.thePlayer;
        if ((!selectedItems.get() && !heal.get()) || !canStartAutoUse(mc) || cooldown > 0 || consuming != null || mc.currentScreen != null
                || !p.isEntityAlive() || !p.canEat(true) || p.isSpectator() || p.isPlayerSleeping() || p.isRiding()
                || p.openContainer != p.inventoryContainer || p.inventory.getItemStack() != null
                || mc.gameSettings.keyBindUseItem.isKeyDown() || (p.isUsingItem() && !actions.holdingBlock(mc))
                || p.getHealth() >= p.getMaxHealth()
                || mc.thePlayer.hasGoldenAppleEffects()) return false;

        int hand = p.inventory.currentItem;
        for (int i = 0; i < 36; i++) {
            int slot = i < 9 ? (hand + i) % 9 : i;
            ItemStack stack = p.inventory.getStackInSlot(slot);
            if (stack == null || stack.getItem() != Items.golden_apple) continue;
            boolean emergency = heal.get() && p.getHealth() <= appleHealth.get();
            boolean listed = selectedItems.get() && p.getHealth() <= foodHealth.get()
                    && autoUse.items.get().contains(ItemSetting.key(stack));
            if (!emergency && !listed) continue;
            actions.releaseBlock(mc);
            if (slot >= 9) {
                int dest = appleSlot() >= 0 ? appleSlot() : supplySlot(p);
                swap(mc, slot, dest);
                if (!ItemStack.areItemStacksEqual(stack, p.inventory.getStackInSlot(dest))) return false;
                slot = dest;
            }
            return useSelected(mc, slot);
        }
        return false;
    }

    int appleSlot() {
        return inventory.isEnabled() ? hotbarSlots[Loadout.GOLDEN_APPLE.ordinal()].get().intValue() - 1 : -1;
    }

    private int supplySlot(EntityPlayer p) {
        int reserved = appleSlot();
        for (int slot = 0; slot < 9; slot++)
            if (slot != reserved && p.inventory.getStackInSlot(slot) == null) return slot;
        int previousSlot = (p.inventory.currentItem + 8) % 9;
        return previousSlot == reserved ? (previousSlot + 8) % 9 : previousSlot;
    }

    private boolean supply(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (mc.gameSettings.keyBindUseItem.isKeyDown())
            return false;
        LocalRules rules = mc.getHanabi().features().rules;
        boolean privateWorld = LocalRules.forPlayer(p) != null;
        boolean useAllowed = canStartAutoUse(mc);
        if (useAllowed && pauseInCombat.get() && startGoldenApple(mc, mc.getHanabi().features().actions)) return true;
        int foodSlot = useAllowed && eat.get() ? chooseFood(p) : -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (stack == null)
                continue;
            Item item = stack.getItem();
            Feature reason = null;
            if (useAllowed && soup.get() && item == Items.mushroom_stew
                && (soupMode.get().equals("health_trigger") ? p.getHealth() <= soupHealth.get()
                                                 : p.getFoodStats().getFoodLevel() <= soupHunger.get())
                && p.canEat(false))
                reason = autoUse;
            else if (useAllowed && pot.get() && item instanceof ItemPotion && canApplyPotion(p, stack)
                && usefulPotion(p, stack))
                reason = autoUse;
            else if (i == foodSlot)
                reason = autoUse;
            else if (item instanceof ItemPotion && !ItemPotion.isSplash(stack.getMetadata()))
                reason = potionAbility(p, stack, rules, privateWorld);
            if (reason == null) continue;
            if (reason == autoUse && item instanceof ItemPotion && ItemPotion.isSplash(stack.getMetadata())
                    && p.rotationPitch < 89) {
                mc.getHanabi().features().viewRotation.holdPitch(mc.thePlayer, 90, ActionRotation.Task.SUPPLY);
                return true;
            }
            if (reason == autoUse && item instanceof ItemPotion && ItemPotion.isSplash(stack.getMetadata())
                    && !mc.getHanabi().features().viewRotation.readyForAction(mc.thePlayer))
                return true;
            oldSlot = p.inventory.currentItem;
            useSlot = i;
            useItem = item;
            p.inventory.currentItem = i;
            mc.playerController.sendUseItem(p, mc.theWorld, stack);
            if (p.isUsingItem())
                consuming = reason;
            else
                p.inventory.currentItem = oldSlot;
            cooldown = 5;
            return true;
        }
        if (useAllowed) {
            int start = p.inventory.currentItem;
            int first = nextUseSlot < 0 ? start : nextUseSlot;
            nextUseSlot = -1;
            for (int offset = 0; offset < 9; offset++) {
                int index = (first + offset) % 9;
                ItemStack stack = p.inventory.getStackInSlot(index);
                if (!canAutoUse(p, stack)) continue;
                return useSelected(mc, index);
            }
        }
        if (useAllowed) {
            int slot = supplySlot(p);
            for (int i = 9; i < 36; i++) {
                ItemStack stack = p.inventory.getStackInSlot(i);
                if (stack == null) continue;
                boolean potion = pot.get() && stack.getItem() instanceof ItemPotion
                        && canApplyPotion(p, stack) && usefulPotion(p, stack);
                if (potion || canAutoUse(p, stack)) {
                    swap(mc, i, slot);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canAutoUse(EntityPlayer p, ItemStack stack) {
        // Golden apples have a separate, higher-priority health trigger.
        if (!selectedItems.get() || stack == null || stack.getItem() == Items.golden_apple
                || (soup.get() && stack.getItem() == Items.mushroom_stew)
                || (pot.get() && stack.getItem() instanceof ItemPotion)
                || !autoUse.items.get().contains(ItemSetting.key(stack))) return false;
        return !(stack.getItem() instanceof ItemFood) || p.canEat(false);
    }

    private boolean useSelected(Minecraft mc, int slot) {
        EntityPlayer p = mc.thePlayer;
        ItemStack stack = p.inventory.getStackInSlot(slot);
        if (stack == null) return false;
        oldSlot = p.inventory.currentItem;
        useSlot = slot;
        useItem = stack.getItem();
        p.inventory.currentItem = slot;
        boolean used = stack.getItemUseAction() == EnumAction.NONE ? mc.useSelectedItem()
                : mc.playerController.sendUseItem(p, mc.theWorld, stack);
        if (!used && !p.isUsingItem()) nextUseSlot = (slot + 1) % 9;
        if (p.isUsingItem()) consuming = autoUse;
        else p.inventory.currentItem = oldSlot;
        cooldown = autoUse.value();
        return true;
    }

    private boolean canApplyPotion(EntityPlayer p, ItemStack stack) {
        return !ItemPotion.isSplash(stack.getMetadata()) || splash.get();
    }

    private int chooseFood(EntityPlayer p) {
        if (p.getFoodStats().getFoodLevel() > foodHunger.get())
            return -1;
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (stack == null || !(stack.getItem() instanceof ItemFood))
                continue;
            ItemFood food = (ItemFood) stack.getItem();
            if ((soup.get() && food == Items.mushroom_stew) || food == Items.golden_apple || food == Items.rotten_flesh || food == Items.spider_eye
                || food == Items.poisonous_potato || (food == Items.fish && stack.getMetadata() == 3))
                continue;
            if (eatMode.get().equals("first_slot"))
                return i;
            double score = food.getHealAmount(stack);
            if (eatMode.get().equals("saturation"))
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
            if (potMode.get().equals("healing") && id != Potion.heal.id && id != Potion.regeneration.id)
                continue;
            if ((id == Potion.heal.id || id == Potion.regeneration.id)
                    && (p.getHealth() > potHealth.get() || p.getHealth() >= p.getMaxHealth())) continue;
            if (id == Potion.heal.id || !p.isPotionActive(id))
                useful = true;
        }
        return useful;
    }

    static int[] bestArmorSlots(InventoryPlayer inventory) {
        int[] slots = {39, 38, 37, 36}; // Inventory indices for the worn helmet through boots.
        double[] scores = new double[slots.length];
        for (int type = 0; type < slots.length; type++) scores[type] = armorScore(inventory.getStackInSlot(slots[type]));
        for (int i = 0; i < inventory.mainInventory.length; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack == null || !(stack.getItem() instanceof ItemArmor)) continue;
            int type = ((ItemArmor)stack.getItem()).armorType;
            double score = armorScore(stack);
            if (score > scores[type] || (score == scores[type] && slots[type] < 36 && i == inventory.currentItem)) {
                slots[type] = i;
                scores[type] = score;
            }
        }
        return slots;
    }

    private boolean equipArmor(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        int[] best = bestArmorSlots(p.inventory);
        for (int type = 0; type < best.length; type++) {
            int index = best[type];
            if (index >= 36) continue;
            int hotbar = index < 9 ? index : (p.inventory.currentItem + 8) % 9;
            // Number-key swaps work with a full inventory, leave the cursor empty, and keep the old armor.
            if (index >= 9) swap(mc, index, hotbar);
            mc.playerController.windowClick(p.inventoryContainer.windowId, 5 + type, hotbar, 2, p);
            if (index >= 9) swap(mc, index, hotbar);
            cooldown = armorDelay.get().intValue();
            return true;
        }
        return false;
    }

    private static class ArmorEnchantments {
        static final Enchantment[] SPECIALTIES = { Enchantment.fireProtection, Enchantment.blastProtection,
            Enchantment.projectileProtection, Enchantment.featherFalling, Enchantment.respiration,
            Enchantment.aquaAffinity, Enchantment.thorns, Enchantment.depthStrider, Enchantment.unbreaking };
    }

    static double armorScore(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemArmor))
            return 0;
        double specialty = 0;
        for (Enchantment enchantment : ArmorEnchantments.SPECIALTIES)
            specialty += EnchantmentHelper.getEnchantmentLevel(enchantment.effectId, stack) * .05;
        return ((ItemArmor) stack.getItem()).damageReduceAmount + specialty
            + EnchantmentHelper.getEnchantmentLevel(Enchantment.protection.effectId, stack) * .7
            + (1 - stack.getItemDamage() / (double) Math.max(1, stack.getMaxDamage())) * .01;
    }
    static double swordScore(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemSword))
            return 0;
        return 4 + ((ItemSword) stack.getItem()).getDamageVsEntity()
            + 1.25 * EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack);
    }
    private void discard(Minecraft mc, int index) {
        EntityPlayer player = mc.thePlayer;
        Slot slot = player.inventoryContainer.getSlotFromInventory(player.inventory, index);
        mc.playerController.windowClick(player.inventoryContainer.windowId, slot.slotNumber, 1, 4, player);
        cooldown = 4;
    }

    public String cleanupHint(EntityPlayer player, ItemStack stack) {
        if (!inventory.isEnabled() || !retention.enabled.get() || player.capabilities.isCreativeMode) return null;
        InventoryPlayer bag = player.inventory;
        for (int slot = 0; slot < bag.mainInventory.length; slot++) {
            if (bag.getStackInSlot(slot) != stack) continue;
            if (slot == bag.currentItem) return "held";
            Feature supplies = selectedItems.get() ? autoUse : null;
            boolean spare = stack.getItem() instanceof ItemArmor
                ? bestArmorSlots(bag)[((ItemArmor)stack.getItem()).armorType] != slot
                : retention.discardSpareTools() && redundantTool(bag, slot);
            InventoryRetention.Reason reason = retention.policyReason(stack,supplies,spare);
            if (!reason.drop) for (InventoryRetention.Supply group : InventoryRetention.Supply.values())
                if (retention.excessSlot(bag,supplies,group) == slot) return "excess";
            return reason.name().toLowerCase(java.util.Locale.ROOT);
        }
        return null;
    }

    private static Loadout toolRole(Item item) {
        return item instanceof ItemSword ? Loadout.SWORD : item instanceof ItemBow ? Loadout.BOW : item instanceof ItemPickaxe ? Loadout.PICKAXE
            : item instanceof ItemAxe ? Loadout.AXE : item instanceof ItemSpade ? Loadout.SHOVEL : null;
    }

    boolean wantChestStack(ItemStack stack, InventoryPlayer bag, IInventory chestItems) {
        Feature supplies = selectedItems.get() ? autoUse : null;
        if (retention.wouldDiscard(stack, supplies, false) || !retention.withinLootLimits(stack,bag)) return false;
        Item item = stack.getItem();
        Loadout role = toolRole(item);
        boolean armorPiece = item instanceof ItemArmor;
        if (!armorPiece && (role == null || !retention.discardSpareTools())) return true;
        double score = armorPiece ? armorScore(stack) : loadoutScore(role,stack);
        for (IInventory source : new IInventory[]{bag,chestItems}) {
            for (int i=0;i<source.getSizeInventory();i++) {
                ItemStack other=source.getStackInSlot(i);
                if (other==null || other==stack || retention.wouldDiscard(other,supplies,false)) continue;
                if (armorPiece ? !(other.getItem() instanceof ItemArmor) || ((ItemArmor)other.getItem()).armorType != ((ItemArmor)item).armorType
                        : toolRole(other.getItem())!=role) continue;
                double otherScore=armorPiece?armorScore(other):loadoutScore(role,other);
                if (source==bag ? otherScore>=score : otherScore>score) return false;
            }
        }
        return true;
    }

    private boolean redundantTool(InventoryPlayer bag, int index) {
        ItemStack stack = bag.getStackInSlot(index);
        Loadout role = toolRole(stack.getItem());
        if (role == null) return false;
        int preferred = hotbarSlots[role.ordinal()].get().intValue() - 1;
        double score = loadoutScore(role, stack);
        int best = index;
        for (int i = 0; i < bag.mainInventory.length; i++) {
            double other = loadoutScore(role, bag.getStackInSlot(i));
            if (other > score || (other == score && (i == preferred || (best != preferred && i < best)))) {
                best = i;
                score = other;
            }
        }
        return best != index;
    }

    private boolean organizeHotbar(Minecraft mc) {
        EntityPlayer player = mc.thePlayer;
        int reserved = 0;
        for (Loadout group : Loadout.values()) {
            int slot = hotbarSlots[group.ordinal()].get().intValue() - 1;
            if (slot < 0 || (reserved & (1 << slot)) != 0) continue;
            reserved |= 1 << slot;
            int best = slot;
            double bestScore = loadoutScore(group, player.inventory.getStackInSlot(slot));
            for (int i = 0; i < 36; i++) {
                double score = loadoutScore(group, player.inventory.getStackInSlot(i));
                if (score > bestScore) {
                    best = i;
                    bestScore = score;
                }
            }
            if (slot != best) {
                swap(mc, best, slot);
                return true;
            }
            if (group == Loadout.GOLDEN_APPLE && bestScore == 0 && player.inventory.getStackInSlot(slot) != null) {
                for (int i = 9; i < 36; i++) if (player.inventory.getStackInSlot(i) == null) {
                    swap(mc, i, slot);
                    return true;
                }
            }
        }
        return false;
    }

    private static double loadoutScore(Loadout group, ItemStack stack) {
        if (stack == null) return 0;
        Item item = stack.getItem();
        switch (group) {
            case GOLDEN_APPLE: return item == Items.golden_apple ? 1 + stack.stackSize : 0;
            case SWORD: return swordScore(stack) + (item instanceof ItemSword ? .01*(1-stack.getItemDamage()/(double)stack.getMaxDamage()) : 0);
            case BOW:
                if (!(item instanceof ItemBow)) return 0;
                return 1 + 2 * EnchantmentHelper.getEnchantmentLevel(Enchantment.power.effectId, stack)
                    + EnchantmentHelper.getEnchantmentLevel(Enchantment.infinity.effectId, stack)
                    + .6 * EnchantmentHelper.getEnchantmentLevel(Enchantment.flame.effectId, stack)
                    + .4 * EnchantmentHelper.getEnchantmentLevel(Enchantment.punch.effectId, stack)
                    + .01 * (1 - stack.getItemDamage() / (double)stack.getMaxDamage());
            case BLOCKS: return item instanceof ItemBlock ? stack.stackSize : 0;
            case FOOD:
                if (!(item instanceof ItemFood) || item == Items.golden_apple || item == Items.rotten_flesh
                        || item == Items.spider_eye || item == Items.poisonous_potato
                        || (item == Items.fish && stack.getMetadata() == 3)) return 0;
                ItemFood food = (ItemFood)item;
                return food.getHealAmount(stack) * (1 + food.getSaturationModifier(stack)) + stack.stackSize / 100d;
            case PICKAXE: if (!(item instanceof ItemPickaxe)) return 0; break;
            case AXE: if (!(item instanceof ItemAxe)) return 0; break;
            case SHOVEL: if (!(item instanceof ItemSpade)) return 0; break;
        }
        Block block = group == Loadout.PICKAXE ? net.minecraft.init.Blocks.stone
                : group == Loadout.AXE ? net.minecraft.init.Blocks.log : net.minecraft.init.Blocks.dirt;
        int efficiency = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, stack);
        return stack.getStrVsBlock(block) + (efficiency == 0 ? 0 : efficiency * efficiency + 1)
                + .01 * (1 - stack.getItemDamage() / (double)Math.max(1, stack.getMaxDamage()));
    }

    private void swap(Minecraft mc, int from, int hotbar) {
        EntityPlayer p = mc.thePlayer;
        Slot slot = p.inventoryContainer.getSlotFromInventory(p.inventory, from);
        if (slot != null)
            mc.playerController.windowClick(p.inventoryContainer.windowId, slot.slotNumber, hotbar, 2, p);
        cooldown = 4;
    }
}
