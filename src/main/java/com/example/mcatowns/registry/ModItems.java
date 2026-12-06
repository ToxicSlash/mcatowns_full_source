package com.example.mcatowns.registry;

import com.example.mcatowns.MCATowns;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModItems {
    public static final Item BLUEPRINT_SCRAP = register("blueprint_scrap", new Item(new Item.Settings()));

    public static final Item TOWN_TOKEN = register("town_token", new com.example.mcatowns.item.BoundTownTokenItem(new Item.Settings()));
    public static final Item RESEARCH_TOKEN = register("research_token", new com.example.mcatowns.item.BoundTownTokenItem(new Item.Settings()));

    public static final Item ANCIENT_MANUSCRIPT = register("ancient_manuscript", new Item(new Item.Settings().maxCount(1)));
    public static final Item ANCIENT_TRINKET = register("ancient_trinket", new Item(new Item.Settings().maxCount(1)));
    public static final Item ANCIENT_ARTIFACT = register("ancient_artifact", new Item(new Item.Settings().maxCount(1)));
    public static final Item STUDIED_MANUSCRIPT = register("studied_manuscript", new Item(new Item.Settings()));
    public static final Item STUDIED_TRINKET = register("studied_trinket", new Item(new Item.Settings()));
    public static final Item STUDIED_ARTIFACT = register("studied_artifact", new Item(new Item.Settings()));

    private ModItems() {
    }

    private static Item register(String id, Item item) {
        return Registry.register(Registries.ITEM, new Identifier(MCATowns.MOD_ID, id), item);
    }

    public static void register() {
    }
}
