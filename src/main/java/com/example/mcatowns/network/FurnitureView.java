package com.example.mcatowns.network;

import com.example.mcatowns.town.TownFurniture;
import net.minecraft.network.PacketByteBuf;
import java.util.*;

/** One selected building's server-authoritative guide, not repeated in town snapshots. */
public record FurnitureView(UUID building,String type,boolean inspected,int total,List<Integer> thresholds,List<Category> categories,com.example.mcatowns.town.BuildingUpgradeService.Quote upgrade) {
    public record Option(String id,String name,String family,int quality,int points,int max,int count,int contributes,String state,List<String> variants) {}
    public record Category(String id,int score,int cap,List<Option> options) {}
    public static FurnitureView from(UUID building,String type,TownFurniture.Report report,com.example.mcatowns.town.BuildingUpgradeService.Quote upgrade) {
        var cats=new ArrayList<Category>();
        for(var pair:report.profile().caps().entrySet()) {
            var options=new ArrayList<Option>();
            for(var entry:report.entries()) {
                var r=entry.rule();
                if(!r.category().equals(pair.getKey())) continue;
                var c=report.score().options().get(r.id());
                options.add(new Option(r.id(),entry.name(),r.family(),r.quality(),r.points(),r.maxCount(),c.count(),c.points(),c.state(),entry.variants().stream().limit(256).toList()));
            }
            cats.add(new Category(pair.getKey(),report.score().categories().getOrDefault(pair.getKey(),0),pair.getValue(),List.copyOf(options)));
        }
        return new FurnitureView(building,type,report.inspected(),report.score().total(),report.profile().thresholds(),List.copyOf(cats),upgrade);
    }
    public void write(PacketByteBuf b) {
        b.writeUuid(building);b.writeString(type,64);b.writeBoolean(inspected);b.writeVarInt(total);
        for(int t:thresholds)b.writeVarInt(t);
        b.writeBoolean(upgrade!=null);
        if(upgrade!=null){
            b.writeVarInt(upgrade.purchased());b.writeVarInt(upgrade.effective());b.writeVarInt(upgrade.target());
            b.writeVarInt(upgrade.tokens());b.writeVarInt(upgrade.coins());b.writeVarInt(upgrade.prosperity());
            b.writeString(upgrade.rank(),64);b.writeBoolean(upgrade.eligible());b.writeString(upgrade.reason(),128);
        }
        b.writeVarInt(categories.size());
        for(var c:categories){
            b.writeString(c.id(),64);b.writeVarInt(c.score());b.writeVarInt(c.cap());b.writeVarInt(c.options().size());
            for(var o:c.options()){
                b.writeString(o.id(),64);b.writeString(o.name(),64);b.writeString(o.family(),64);
                b.writeVarInt(o.quality());b.writeVarInt(o.points());b.writeVarInt(o.max());b.writeVarInt(o.count());b.writeVarInt(o.contributes());
                b.writeString(o.state(),32);b.writeVarInt(o.variants().size());for(String id:o.variants())b.writeString(id,128);
            }
        }
    }
    private static int size(PacketByteBuf b,int max){int n=b.readVarInt();if(n<0||n>max)throw new IllegalArgumentException("Furniture count");return n;}
    public static FurnitureView read(PacketByteBuf b){
        UUID id=b.readUuid();String type=b.readString(64);boolean inspected=b.readBoolean();int total=b.readVarInt();
        var thresholds=List.of(b.readVarInt(),b.readVarInt(),b.readVarInt());
        var upgrade=b.readBoolean()?new com.example.mcatowns.town.BuildingUpgradeService.Quote(
                b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                b.readString(64),b.readBoolean(),b.readString(128)):null;
        var categories=new ArrayList<Category>();
        for(int i=0,n=size(b,24);i<n;i++){
            String name=b.readString(64);int score=b.readVarInt(),cap=b.readVarInt();var options=new ArrayList<Option>();
            for(int j=0,m=size(b,128);j<m;j++){
                String oid=b.readString(64),label=b.readString(64),family=b.readString(64);
                int quality=b.readVarInt(),points=b.readVarInt(),max=b.readVarInt(),count=b.readVarInt(),contributes=b.readVarInt();
                String state=b.readString(32);var variants=new ArrayList<String>();
                for(int k=0,v=size(b,256);k<v;k++)variants.add(b.readString(128));
                options.add(new Option(oid,label,family,quality,points,max,count,contributes,state,List.copyOf(variants)));
            }
            categories.add(new Category(name,score,cap,List.copyOf(options)));
        }
        return new FurnitureView(id,type,inspected,total,thresholds,List.copyOf(categories),upgrade);
    }
}
