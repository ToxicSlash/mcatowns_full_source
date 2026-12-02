package com.example.mcatowns.item;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import java.util.List;

public final class BoundTownTokenItem extends Item {
    public BoundTownTokenItem(Settings settings) { super(settings); }
    @Override
    public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
        var tag = stack.getNbt();
        tooltip.add((tag == null || !tag.containsUuid("TownIdentity")
            ? Text.translatable("tooltip.mcatowns.token_unbound")
            : Text.translatable("tooltip.mcatowns.token_bound", tag.getString("TownName"))).formatted(Formatting.GRAY));
    }
}
