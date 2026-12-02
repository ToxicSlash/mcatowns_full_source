package com.example.mcatowns.town;

import com.example.mcatowns.registry.ModItems;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/** Server-side callers enforce town authority; only matching physical tokens are spendable. */
public final class TownTokenService {
    private TownTokenService() { }

    public static ItemStack create(TownSavedData data, Item kind, int count) {
        if (kind != ModItems.TOWN_TOKEN && kind != ModItems.RESEARCH_TOKEN)
            throw new IllegalArgumentException("Not a town-bound token");
        if (count < 1 || count > kind.getMaxCount()) throw new IllegalArgumentException("Invalid token stack");
        ItemStack stack = new ItemStack(kind, count);
        var tag = stack.getOrCreateNbt();
        tag.putUuid("TownIdentity", data.getTokenIdentity());
        tag.putString("TownName", data.getTownName());
        return stack;
    }

    public static boolean matches(ItemStack stack, TownSavedData data, Item kind) {
        var tag = stack.getNbt();
        return (kind == ModItems.TOWN_TOKEN || kind == ModItems.RESEARCH_TOKEN)
                && stack.isOf(kind) && tag != null && tag.containsUuid("TownIdentity")
                && data.getTokenIdentity().equals(tag.getUuid("TownIdentity"));
    }

    public static int count(PlayerInventory inventory, TownSavedData data) {
        return count(inventory, data, ModItems.TOWN_TOKEN);
    }

    public static int count(PlayerInventory inventory, TownSavedData data, Item kind) {
        int total = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (matches(stack, data, kind)) total += stack.getCount();
        }
        return total;
    }

    public static boolean spend(PlayerInventory inventory, TownSavedData data, int amount) {
        return spend(inventory, data, ModItems.TOWN_TOKEN, amount);
    }

    public static boolean spend(PlayerInventory inventory, TownSavedData data, Item kind, int amount) {
        if (amount < 0 || count(inventory, data, kind) < amount) return false;
        int remaining = amount;
        for (int slot = 0; slot < inventory.size() && remaining > 0; slot++) {
            var stack = inventory.getStack(slot);
            if (!matches(stack, data, kind)) continue;
            int taken = Math.min(remaining, stack.getCount());
            stack.decrement(taken);
            remaining -= taken;
        }
        if (amount > 0) inventory.markDirty();
        return true;
    }

    /** Deliver earned rewards only to the owner and only into actual inventory space.
     * Explicitly merge/insert, avoiding creative insertStack deletion of overflow. */
    public static void claimPending(ServerPlayerEntity player, TownSavedData data) {
        if ((data.getPendingTownTokens() <= 0 && data.getPendingBevelRewards() <= 0)
                || !PlayerTownRegistry.get(player.getServerWorld()).isOwner(data.getTownId(), player)) return;
        TownMoney.claimPendingRewards(player, data);
        if (data.getPendingTownTokens() <= 0) return;
        int given = 0;
        var inventory = player.getInventory();
        var sample = create(data, ModItems.TOWN_TOKEN, 1);
        for (int pass = 0; pass < 2 && data.getPendingTownTokens() > 0; pass++) {
            for (int slot = 0; slot < inventory.main.size() && data.getPendingTownTokens() > 0; slot++) {
                var existing = inventory.getStack(slot);
                 if (pass == 0 && (existing.isEmpty() || !ItemStack.canCombine(existing, sample))) continue;
                if (pass == 1 && !existing.isEmpty()) continue;
                int amount = Math.min(data.getPendingTownTokens(), ModItems.TOWN_TOKEN.getMaxCount() - existing.getCount());
                if (amount <= 0) continue;
                if (existing.isEmpty()) inventory.setStack(slot, create(data, ModItems.TOWN_TOKEN, amount));
                else existing.increment(amount);
                data.acknowledgeTokenDelivery(amount);
                given += amount;
            }
        }
        if (given > 0) {
            inventory.markDirty();
            player.sendMessage(Text.translatable("text.mcatowns.tokens_claimed", given), true);
        }
        if (data.getPendingTownTokens() > 0)
            player.sendMessage(Text.translatable("text.mcatowns.tokens_pending", data.getPendingTownTokens()), true);
    }
}
