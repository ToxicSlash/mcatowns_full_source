package com.example.mcatowns.gametest;

import com.example.mcatowns.registry.ModItems;
import com.example.mcatowns.town.*;
import com.example.mcatowns.util.InventoryHelper;
import net.minecraft.block.BlockState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.List;
import java.util.Map;

/** Test-only reflection constructs a deterministic native item bounty using
 * the provider's own serialisers. Actual redemption uses BoardBlock.onUse,
 * not a direct call to the Towns integration or completion callback. */
final class BountifulRedemptionFixture {
    private BountifulRedemptionFixture() { }

    static void verify(ServerPlayerEntity player, TownSavedData data, BlockPos pos, Item feeCoin) throws Exception {
        var world = player.getServerWorld();
        var blockId = new Identifier("bountiful", "bountyboard");
        check(Registries.BLOCK.containsId(blockId), "Actual Bountiful board missing");
        var block = Registries.BLOCK.get(blockId);
        BlockState original = world.getBlockState(pos);
        var inventory = player.getInventory();
        var saved = new java.util.ArrayList<ItemStack>();
        for (int i = 0; i < inventory.size(); i++) saved.add(inventory.getStack(i).copy());
        var previousPosition = player.getPos();
        boolean registered = false;
        try {
            check(world.setBlockState(pos, block.getDefaultState()), "Cannot place native board");
            check(world.getBlockEntity(pos) != null, "Native board entity missing");
            player.teleport(world, pos.getX() + .5, pos.getY(), pos.getZ() + 1.5, 0, 0);
            player.setSneaking(false);
            InventoryHelper.remove(inventory, Items.STICK, InventoryHelper.count(inventory, Items.STICK));
            InventoryHelper.remove(inventory, Items.APPLE, InventoryHelper.count(inventory, Items.APPLE));
            int initialProsperity = data.getProsperity();
            int initialTokens = TownTokenService.count(inventory, data);
            int initialCoins = InventoryHelper.count(inventory, feeCoin);
            // Redeem at a real but unregistered board: native reward only.
            inventory.setStack(6, new ItemStack(Items.STICK, 2));
            player.setStackInHand(Hand.OFF_HAND, bounty(world.getTime()));
            interact(player, pos);
            check(player.getOffHandStack().isEmpty() && InventoryHelper.count(inventory, Items.STICK) == 0
                    && InventoryHelper.count(inventory, Items.APPLE) == 1, "Unregistered native redemption failed");
            check(TownTokenService.count(inventory, data) == initialTokens && data.getProsperity() == initialProsperity,
                    "Unregistered board awarded a town bonus");
            check(data.registerBuilding(RegisteredTownBuilding.legacy("bounty_board", pos)), "Cannot register fixture board");
            registered = true;
            // Ordinary bounty at a registered board still receives native rewards only.
            inventory.setStack(6, new ItemStack(Items.STICK, 2));
            player.setStackInHand(Hand.OFF_HAND, bounty(world.getTime()));
            interact(player, pos);
            check(player.getOffHandStack().isEmpty() && InventoryHelper.count(inventory, Items.APPLE) == 2
                    && TownTokenService.count(inventory, data) == initialTokens
                    && data.getProsperity() == initialProsperity, "Ordinary bounty received town bonus");
            // Validate actual loaded native decree definitions and grant an inventory item once.
            var content = Class.forName("io.ejekta.bountiful.content.BountifulContent");
            var definitions = (List<?>) content.getMethod("getDecrees").invoke(content.getField("INSTANCE").get(null));
            var decreeClass = Class.forName("io.ejekta.bountiful.data.Decree");
            var getId = decreeClass.getMethod("getId");
            var ids = new java.util.HashSet<String>();
            Object community = null;
            for (Object definition : definitions) {
                String id = (String) getId.invoke(definition);
                ids.add(id);
                if (id.equals("mcatowns_community")) community = definition;
            }
            check(ids.containsAll(List.of("mcatowns_community", "mcatowns_agriculture", "mcatowns_huntsman",
                    "mcatowns_militia", "mcatowns_expedition", "mcatowns_scholar")), "Custom decree datapacks missing");
            Item decreeItem = Registries.ITEM.get(new Identifier("bountiful", "decree"));
            int initialDecrees = InventoryHelper.count(inventory, decreeItem);
            com.example.mcatowns.integration.TownDecreeService.claimAvailable(player, data);
            int granted = InventoryHelper.count(inventory, decreeItem) - initialDecrees;
            check(granted >= 1 && data.hasClaimedDecree("mcatowns_community")
                    && !data.hasClaimedDecree("mcatowns_expedition"), "Native starter decree grant or rank gate failed");
            com.example.mcatowns.integration.TownDecreeService.claimAvailable(player, data);
            check(InventoryHelper.count(inventory, decreeItem) == initialDecrees + granted, "Repeated decree claim");
            // Actual provider-generated offer from the loaded Community pool must bind.
            var creatorClass = Class.forName("io.ejekta.bountiful.content.BountyCreator");
            var creator = creatorClass.getField("Companion").get(null);
            var generate = creator.getClass().getMethod("createBountyItem", net.minecraft.server.world.ServerWorld.class,
                    BlockPos.class, java.util.Set.class, int.class, long.class);
            var generated = (ItemStack) generate.invoke(creator, world, pos, java.util.Set.of(community), 0, world.getTime());
            var boardEntity = world.getBlockEntity(pos);
            var nativeAdd = boardEntity.getClass().getDeclaredMethod("addBounty", int.class, ItemStack.class);
            nativeAdd.setAccessible(true);
            nativeAdd.invoke(boardEntity, 0, generated);
            check(generated.getNbt() != null && generated.getNbt().getCompound("McaTownsBounty").containsUuid("Town"),
                    "Real Community pool offer failed to bind");
            System.out.println("TOWN_CONNECTED_NATIVE_DECREE_OK");
            // Native board generation hook stamps the selected custom reward entry.
            ItemStack townOffer = bounty(world.getTime(), true);
            var entity = world.getBlockEntity(pos);
            var add = entity.getClass().getDeclaredMethod("addBounty", int.class, ItemStack.class);
            add.setAccessible(true);
            add.invoke(entity, 0, townOffer);
            check(townOffer.getNbt() != null && townOffer.getNbt().getCompound("McaTownsBounty").containsUuid("Town")
                    && data.getTokenIdentity().equals(townOffer.getNbt().getCompound("McaTownsBounty").getUuid("Town")),
                    "Native generation did not bind town offer");
            // Insufficient objective: preserve bounty, material, and town reward.
            inventory.setStack(6, new ItemStack(Items.STICK, 1));
            player.setStackInHand(Hand.OFF_HAND, townOffer.copy());
            interact(player, pos);
            check(!player.getOffHandStack().isEmpty() && InventoryHelper.count(inventory, Items.STICK) == 1
                    && InventoryHelper.count(inventory, Items.APPLE) == 2
                    && TownTokenService.count(inventory, data) == initialTokens
                    && data.getProsperity() == initialProsperity, "Incomplete bounty paid a reward");
            // Wrong issuing identity must reject cash-in without consuming objective or bounty.
            inventory.setStack(6, new ItemStack(Items.STICK, 2));
            player.getOffHandStack().getNbt().getCompound("McaTownsBounty").putUuid("Town", java.util.UUID.randomUUID());
            interact(player, pos);
            check(!player.getOffHandStack().isEmpty() && InventoryHelper.count(inventory, Items.STICK) == 2
                    && TownTokenService.count(inventory, data) == initialTokens, "Foreign bound bounty redeemed");
            // Same native item, complete its objective, get original payout and town bonus.
            player.setStackInHand(Hand.OFF_HAND, townOffer.copy());
            interact(player, pos);
            check(player.getOffHandStack().isEmpty() && InventoryHelper.count(inventory, Items.STICK) == 0
                    && InventoryHelper.count(inventory, Items.APPLE) == 3, "Native success did not consume bounty and supplies");
            check(TownTokenService.count(inventory, data) == initialTokens + 1
                    && data.getProsperity() == Math.min(data.getTownRank().maxProsperity(), initialProsperity + 1)
                    && data.getPendingTownTokens() == 0
                    && InventoryHelper.count(inventory, feeCoin) == initialCoins,
                    "Native redemption did not award exactly one bound town token and prosperity");
            TownTokenService.claimPending(player, data);
            check(TownTokenService.count(inventory, data) == initialTokens + 1, "Repeated claim duplicated bounty bonus");
            System.out.println("TOWN_CONNECTED_BOUNTIFUL_REDEMPTION_OK");
        } finally {
            if (registered) data.unregisterBuilding(pos);
            world.setBlockState(pos, original);
            for (int i = 0; i < saved.size(); i++) inventory.setStack(i, saved.get(i));
            inventory.markDirty();
            player.teleport(world, previousPosition.x, previousPosition.y, previousPosition.z, 0, 0);
        }
    }

    /** Deterministic native offers for the rank-playthrough economy; the
     * provider binds each offer and its real cash-in consumes the objective. */
    static void earnOne(ServerPlayerEntity player,TownSavedData data,BlockPos pos) throws Exception {
        var world=player.getServerWorld();
        var entity=world.getBlockEntity(pos);
        var add=entity.getClass().getDeclaredMethod("addBounty",int.class,ItemStack.class);
        add.setAccessible(true);
        var offer=bounty(world.getTime(),true);
        add.invoke(entity,0,offer);
        check(offer.getNbt()!=null&&offer.getNbt().getCompound("McaTownsBounty").containsUuid("Town"),
                "Progression offer failed binding");
        int before=TownTokenService.count(player.getInventory(),data),prosperity=data.getProsperity();
        player.getInventory().setStack(6,new ItemStack(Items.STICK,2));
        player.setStackInHand(Hand.OFF_HAND,offer);
        interact(player,pos);
        check(player.getOffHandStack().isEmpty()&&InventoryHelper.count(player.getInventory(),Items.STICK)==0
                &&TownTokenService.count(player.getInventory(),data)==before+1
                &&data.getProsperity()==Math.min(data.getTownRank().maxProsperity(),prosperity+1),
                "Progression bounty did not pay exactly once");
    }

    private static void interact(ServerPlayerEntity player, BlockPos pos) {
        var world = player.getServerWorld();
        world.getBlockState(pos).onUse(world, player, Hand.OFF_HAND,
                new BlockHitResult(pos.toCenterPos(), Direction.UP, pos, false));
    }

    private static ItemStack bounty(long time) throws Exception { return bounty(time, false); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ItemStack bounty(long time, boolean town) throws Exception {
        Class<?> dataClass = Class.forName("io.ejekta.bountiful.bounty.BountyData");
        Class<?> infoClass = Class.forName("io.ejekta.bountiful.bounty.BountyInfo");
        Class<?> rarityClass = Class.forName("io.ejekta.bountiful.bounty.BountyRarity");
        Class<?> entryClass = Class.forName("io.ejekta.bountiful.bounty.BountyDataEntry");
        Object common = Enum.valueOf((Class) rarityClass, "COMMON");
        Object tracking = Class.forName("kotlinx.serialization.json.JsonObject").getConstructor(Map.class).newInstance(Map.of());
        // Use the native private primary constructor only in the test fixture;
        // these item objectives need no custom setup. Production hook uses no reflection.
        var ctor = java.util.Arrays.stream(entryClass.getDeclaredConstructors())
                .filter(c -> c.getParameterCount() == 12 && c.getParameterTypes()[0] == String.class)
                .findFirst().orElseThrow(() -> new IllegalStateException("Unsupported native bounty entry signature"));
        ctor.setAccessible(true);
        Object objective = ctor.newInstance("town_ci_sticks", new Identifier("minecraft", "item"), "minecraft:stick", 2,
                null, null, null, false, common, tracking, null, 0);
        Object reward = ctor.newInstance(town ? "mcatowns_town_rew_community_ci_apple" : "town_ci_apple", new Identifier("minecraft", "item"), "minecraft:apple", 1,
                null, null, null, false, common, tracking, null, 0);
        Object data = dataClass.getConstructor().newInstance();
        ((List<Object>) dataClass.getMethod("getObjectives").invoke(data)).add(objective);
        ((List<Object>) dataClass.getMethod("getRewards").invoke(data)).add(reward);
        Object info = infoClass.getConstructor(rarityClass, long.class, long.class).newInstance(common, time, 12000L);
        var id = new Identifier("bountiful", "bounty");
        check(Registries.ITEM.containsId(id), "Native bounty item missing");
        ItemStack stack = new ItemStack(Registries.ITEM.get(id));
        serialize(dataClass, data, stack);
        serialize(infoClass, info, stack);
        return stack;
    }

    private static void serialize(Class<?> type, Object value, ItemStack stack) throws Exception {
        Object companion = type.getField("Companion").get(null);
        var setter = java.util.Arrays.stream(companion.getClass().getMethods())
                .filter(m -> m.getName().equals("set") && m.getParameterCount() == 2
                        && m.getParameterTypes()[0].isAssignableFrom(ItemStack.class)
                        && m.getParameterTypes()[1].isAssignableFrom(type))
                .findFirst().orElseThrow(() -> new IllegalStateException("Native bounty serializer unavailable: " + type));
        setter.invoke(companion, stack, value);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
