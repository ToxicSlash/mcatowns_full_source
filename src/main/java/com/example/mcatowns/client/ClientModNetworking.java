package com.example.mcatowns.client;

import com.example.mcatowns.network.ModNetworking;
import com.example.mcatowns.network.TownBlueprintView;
import com.example.mcatowns.network.TownManagerView;
import com.example.mcatowns.network.VillagerTownView;
import com.example.mcatowns.screen.TownBlueprintScreen;
import com.example.mcatowns.screen.TownManagerScreen;
import com.example.mcatowns.screen.VillagerTownScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

/** Client-only packet transport and S2C screen opening. */
public final class ClientModNetworking {
    private ClientModNetworking() { }

    private static void receiveBlueprint(net.minecraft.client.MinecraftClient client, net.minecraft.network.PacketByteBuf buf, boolean compact) {
        TownBlueprintView view;
        try {
            view = compact ? TownBlueprintView.readCompact(buf) : TownBlueprintView.read(buf);
        } catch (RuntimeException ignored) {
            return;
        }
        client.execute(() -> {
            TownMapFootprint.clearCache();
            if (view.founding()) client.setScreen(new TownBlueprintScreen(view));
            else McaBlueprintScreenBridge.open(view);
        });
    }

    public static void register() {
        ModNetworking.installClientPacketSender((id, writer) -> {
            var buf = PacketByteBufs.create();
            writer.accept(buf);
            ClientPlayNetworking.send(id, buf);
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_TOWN_BLUEPRINT, (client, handler, buf, sender) ->
                receiveBlueprint(client, buf, false));
        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_TOWN_BLUEPRINT_COMPACT, (client, handler, buf, sender) ->
                receiveBlueprint(client, buf, true));

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_FURNITURE,(client,handler,buf,sender)->{
            com.example.mcatowns.network.FurnitureView view;
            try {view=com.example.mcatowns.network.FurnitureView.read(buf);}catch(RuntimeException ex){return;}
            client.execute(()->{if(client.currentScreen instanceof TownBlueprintScreen screen)screen.acceptFurniture(view);});
        });
        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_TOWN_MANAGER, (client, handler, buf, sender) -> {
            TownManagerView view;
            try {
                view = TownManagerView.read(buf);
            } catch (RuntimeException ignored) {
                return;
            }
            client.execute(() -> client.setScreen(new TownManagerScreen(view)));
        });

        ClientPlayNetworking.registerGlobalReceiver(ModNetworking.OPEN_VILLAGER_TOWN, (client, handler, buf, sender) -> {
            VillagerTownView view;
            try {
                view = VillagerTownView.read(buf);
            } catch (RuntimeException ignored) {
                return;
            }
            client.execute(() -> client.setScreen(new VillagerTownScreen(view)));
        });
    }
}
