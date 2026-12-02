package com.example.mcatowns.util;

import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

public final class InventoryHelper {
    private InventoryHelper() {
    }

    public static int count(PlayerInventory inventory, Item item) {
        if (item == null) return 0;
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isOf(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public static int remove(PlayerInventory inventory, Item item, int amount) {
        if (item == null || amount <= 0) return 0;
        int remaining = amount;
        for (int slot = 0; slot < inventory.size() && remaining > 0; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isOf(item)) {
                continue;
            }
            int removed = Math.min(remaining, stack.getCount());
            stack.decrement(removed);
            remaining -= removed;
        }
        int removed = amount - remaining;
        if (removed > 0) {
            inventory.markDirty();
        }
        return removed;
    }

    /** Insert only into actual main inventory capacity; caller retains overflow. */
    public static int give(ServerPlayerEntity player, Item item, int amount) {
        if (item == null || amount <= 0) return 0;
        PlayerInventory inventory = player.getInventory();
        ItemStack sample = new ItemStack(item);
        int remaining = amount;
        for (int pass = 0; pass < 2 && remaining > 0; pass++) {
            for (int slot = 0; slot < inventory.main.size() && remaining > 0; slot++) {
                ItemStack existing = inventory.getStack(slot);
                if (pass == 0 && (existing.isEmpty() || !ItemStack.canCombine(existing, sample))) continue;
                if (pass == 1 && !existing.isEmpty()) continue;
                int added = Math.min(remaining, item.getMaxCount() - existing.getCount());
                if (added <= 0) continue;
                if (existing.isEmpty()) inventory.setStack(slot, new ItemStack(item, added));
                else existing.increment(added);
                remaining -= added;
            }
        }
        int given = amount - remaining;
        if (given > 0) inventory.markDirty();
        return given;
    }
}
