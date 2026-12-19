package swordpilot;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

record FlightKit(int mace, int rockets, int wings, int armor, int swapSlot) {
    private static final int CHEST_SLOT = InventoryMenu.ARMOR_SLOT_START + 1;

    static FlightKit inspect(LocalPlayer player, int reservedSwap) {
        int mace = hotbar(player, item -> item.is(Items.MACE));
        int rockets = hotbar(player, item -> item.is(Items.FIREWORK_ROCKET));
        int wings = hotbar(player, FlightKit::usableWings);
        var chest = player.inventoryMenu.getSlot(CHEST_SLOT);
        int armor = hotbar(player, stack -> !stack.isEmpty() && !stack.is(Items.ELYTRA) && chest.mayPlace(stack));
        int swap = reservedSwap;
        if (swap < 0 && wings >= 0 && !worn(player)) swap = InventoryMenu.USE_ROW_SLOT_START + wings;
        if (swap < 0 && worn(player)) {
            int empty = hotbar(player, ItemStack::isEmpty);
            if (empty >= 0) swap = InventoryMenu.USE_ROW_SLOT_START + empty;
            else {
                if (armor >= 0) swap = InventoryMenu.USE_ROW_SLOT_START + armor;
                else {
                    for (int i = InventoryMenu.INV_SLOT_START; i < InventoryMenu.INV_SLOT_END; i++) {
                        if (player.inventoryMenu.getSlot(i).getItem().isEmpty()) {
                            swap = i;
                            break;
                        }
                    }
                }
            }
        }
        return new FlightKit(mace, rockets, wings, armor, swap);
    }

    String missing(LocalPlayer player) {
        if (mace < 0) return "快捷栏缺少重锤";
        if (rockets < 0) return "快捷栏缺少烟花火箭";
        if (!hasTwoRockets(player)) return "一轮鞘翅锤需要两发烟花";
        if (!worn(player) && wings < 0
                && (swapSlot < 0 || !usableWings(player.inventoryMenu.getSlot(swapSlot).getItem()))) {
            return "快捷栏缺少可用鞘翅";
        }
        if (swapSlot < 0) return "需要空格或快捷栏胸甲来收起鞘翅";
        return "";
    }

    static boolean hasTwoRockets(LocalPlayer player) {
        int count = 0;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(Items.FIREWORK_ROCKET)) count += stack.getCount();
            if (count >= 2) return true;
        }
        return false;
    }

    static int hotbar(LocalPlayer player, Predicate<ItemStack> accepts) {
        for (int slot = 0; slot < 9; slot++) {
            if (accepts.test(player.getInventory().getItem(slot))) return slot;
        }
        return -1;
    }

    static boolean worn(LocalPlayer player) {
        return usableWings(player.getItemBySlot(EquipmentSlot.CHEST));
    }

    private static boolean usableWings(ItemStack stack) {
        return stack.is(Items.ELYTRA) && LivingEntity.canGlideUsing(stack, EquipmentSlot.CHEST);
    }

    static boolean swap(Minecraft mc, LocalPlayer player, int storage, boolean equip) {
        if (storage < 0 || player.containerMenu != player.inventoryMenu
                || !player.inventoryMenu.getCarried().isEmpty() || mc.gameMode == null) return false;
        var chest = player.inventoryMenu.getSlot(CHEST_SLOT);
        var spare = player.inventoryMenu.getSlot(storage);
        if (equip == worn(player)) return true;
        if (equip ? !usableWings(spare.getItem()) : usableWings(spare.getItem())) return false;
        if (!chest.mayPickup(player) || !spare.mayPickup(player)
                || !spare.mayPlace(chest.getItem()) && !chest.getItem().isEmpty()
                || !spare.getItem().isEmpty() && !chest.mayPlace(spare.getItem())) return false;

        // Use the same container inputs used by the vanilla survival inventory.
        if (InventoryMenu.isHotbarSlot(storage)) {
            mc.gameMode.handleContainerInput(InventoryMenu.CONTAINER_ID, CHEST_SLOT,
                    storage - InventoryMenu.USE_ROW_SLOT_START, ContainerInput.SWAP, player);
        } else {
            var source = equip ? spare : chest;
            var destination = equip ? chest : spare;
            pickup(mc, player, source.index);
            pickup(mc, player, destination.index);
            if (!player.inventoryMenu.getCarried().isEmpty()) pickup(mc, player, source.index);
        }
        return worn(player) == equip;
    }

    private static void pickup(Minecraft mc, LocalPlayer player, int slot) {
        mc.gameMode.handleContainerInput(InventoryMenu.CONTAINER_ID, slot, 0, ContainerInput.PICKUP, player);
    }
}
