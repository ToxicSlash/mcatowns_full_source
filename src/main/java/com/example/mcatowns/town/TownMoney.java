package com.example.mcatowns.town;

import com.example.mcatowns.config.MCATownsConfig;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import java.util.Set;

/** Physical Create: Numismatics currency; no bank/emerald fallback.
 * Existing fee counts are in one configured coin until change-making is implemented.
 * Treasury uses Bevels, not a mutable config denomination. */
public final class TownMoney {
    private TownMoney() { }
    private static final Set<String> COINS = Set.of("numismatics:spur", "numismatics:bevel",
            "numismatics:sprocket", "numismatics:cog", "numismatics:crown", "numismatics:sun");
    public static boolean isCoinId(String id) { return id != null && COINS.contains(id); }
    private static Item resolve(String id) {
        if (!isCoinId(id)) return null;
        Identifier key = new Identifier(id);
        return Registries.ITEM.containsId(key) ? Registries.ITEM.get(key) : null;
    }
    public static Item feeCoin() { return resolve(MCATownsConfig.get().currencyItemId); }
    public static Item treasuryCoin() { return resolve("numismatics:bevel"); }
}
