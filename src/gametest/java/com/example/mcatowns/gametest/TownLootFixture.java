package com.example.mcatowns.gametest;

import com.example.mcatowns.registry.ModItems;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Generate actual chest inventories through the installed provider, not
 * only the donor table. A village chest is a negative control. */
final class TownLootFixture {
    static void verify(ServerPlayerEntity player,BlockPos pos){
        if(!FabricLoader.getInstance().isModLoaded("lootintegrations"))
            throw new IllegalStateException("Loot Integrations absent");
        var world=player.getServerWorld();
        if(!world.isChunkLoaded(pos))throw new IllegalStateException("Loot fixture chunk not loaded");
        var old=world.getBlockState(pos);
        if(world.getBlockEntity(pos)!=null)throw new IllegalStateException("Loot fixture would replace existing block entity");
        try{
            for(String target:new String[]{"simple_dungeon","abandoned_mineshaft","stronghold_library","village/village_plains_house"}){
                boolean village=target.startsWith("village/");
                int raw=0,nativeItems=0;
                for(int seed=1;seed<=16;seed++){
                    world.setBlockState(pos,Blocks.AIR.getDefaultState(),3);
                    world.setBlockState(pos,Blocks.CHEST.getDefaultState(),3);
                    if(!(world.getBlockEntity(pos) instanceof ChestBlockEntity chest))
                        throw new IllegalStateException("Missing actual chest");
                    chest.setLootTable(new Identifier("minecraft","chests/"+target),seed);
                    chest.checkLootInteraction(player);
                    for(int slot=0;slot<chest.size();slot++){
                        var stack=chest.getStack(slot);
                        if(stack.isEmpty())continue;
                        if(stack.isOf(ModItems.TOWN_TOKEN)||stack.isOf(ModItems.RESEARCH_TOKEN)
                                ||stack.isOf(ModItems.STUDIED_MANUSCRIPT)||stack.isOf(ModItems.STUDIED_TRINKET)
                                ||stack.isOf(ModItems.STUDIED_ARTIFACT))
                            throw new IllegalStateException("Town progression reward in dungeon loot");
                        if(stack.isOf(ModItems.ANCIENT_MANUSCRIPT)||stack.isOf(ModItems.ANCIENT_TRINKET)
                                ||stack.isOf(ModItems.ANCIENT_ARTIFACT)||stack.isOf(ModItems.BLUEPRINT_SCRAP))
                            raw+=stack.getCount();
                        else nativeItems+=stack.getCount();
                    }
                    chest.clear();
                }
                if(nativeItems==0||(!village&&raw==0)||(village&&raw!=0))
                    throw new IllegalStateException("Town loot integration mismatch "+target+" raw="+raw+" native="+nativeItems);
                System.out.println("TOWN_LOOT_CASE "+target+" raw="+raw+" other="+nativeItems);
            }
            System.out.println("TOWN_CONNECTED_TOWN_LOOT_OK");
        }finally{
            if(world.getBlockEntity(pos) instanceof ChestBlockEntity chest)chest.clear();
            world.setBlockState(pos,old,3);
        }
    }
}
