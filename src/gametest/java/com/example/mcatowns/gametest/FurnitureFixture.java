package com.example.mcatowns.gametest;
import com.example.mcatowns.town.*;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import java.util.*;

final class FurnitureFixture {
    static void verify(ServerPlayerEntity player,TownSavedData data,BlockPos base){
        var world=player.getServerWorld();
        var home=TownFurniture.preview("residence");
        for(String namespace:List.of("handcrafted","furniture","immersive_furniture"))
            check(home.entries().stream().flatMap(e->e.variants().stream()).anyMatch(id->id.startsWith(namespace+":")),
                    "No real residence furniture from "+namespace);
        var chair=home.entries().stream().filter(e->e.rule().id().equals("chair")).flatMap(e->e.variants().stream())
                .filter(id->id.startsWith("handcrafted:")).findFirst().orElseThrow();
        var block=Registries.BLOCK.get(new Identifier(chair));
        var saved=new LinkedHashMap<BlockPos,BlockState>();
        var footprint=new ArrayList<BlockPos>();
        try {
            for(int i=0;i<8;i++){
                var pos=base.add(i%4,0,i/4);
                footprint.add(pos);
                saved.put(pos,world.getBlockState(pos)); saved.put(pos.down(),world.getBlockState(pos.down()));
                world.setBlockState(pos.down(),Blocks.STONE.getDefaultState());
                world.setBlockState(pos,i<4?block.getDefaultState():Blocks.GRINDSTONE.getDefaultState(),3);
            }
            var score=TownFurniture.inspect(world,data,"residence",base,new UUID(0,1),footprint);
            check(score.inspected() && score.score().categories().getOrDefault("seating",0)==2,"Modded seating cap failed");
            var smith=TownFurniture.inspect(world,data,"blacksmith",base,new UUID(0,1),footprint);
            check(smith.inspected() && smith.score().categories().getOrDefault("sharpening",0)==1,"Grindstone cap failed");
            var bed=home.entries().stream().filter(e->e.rule().id().equals("bed")).findFirst().orElseThrow();
            check(bed.variants().size()>=16,"Vanilla colour alternatives missing");
            var actual=data.getRegisteredBuildings().stream().filter(b->b.type().equals("residence")).findFirst().orElseThrow();
            var actualScore=TownFurniture.inspectRegistered(world,data,actual);
            check(actualScore.inspected() && actualScore.score().options().get("bed").count()==1,"Native bed halves not deduplicated");
            data.cacheFurnitureScore(actual.id(),actualScore.score().total());
            var loaded=TownSavedData.fromNbt(data.writeNbt(new net.minecraft.nbt.NbtCompound()));
            check(loaded.getFurnitureScore(actual.id())==actualScore.score().total(),"Furniture score lost on save");
            System.out.println("TOWN_CONNECTED_FURNITURE_RULES_OK");
        }finally{saved.forEach((pos,state)->world.setBlockState(pos,state,3));}
    }
    private static void check(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
