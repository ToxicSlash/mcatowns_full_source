package com.example.mcatowns.town;

import com.example.mcatowns.integration.QuestIntegration;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;

/** First lifecycle transaction: admission to an independent waiting queue.
 * Not connected to live packets/UI until transport, trading and registration
 * are implemented. No cost, rank, capacity or home requirement at invitation.
 */
public final class SpecialistInvitationService {
    private SpecialistInvitationService(){}

    public static boolean canInvite(ServerPlayerEntity player,VillagerEntity villager){
        return authorized(player,villager)!=null;
    }

    public static boolean invite(ServerPlayerEntity player,VillagerEntity villager){
        var invitation=authorized(player,villager);
        return invitation!=null&&SpecialistInvitations.get(player.getServerWorld()).add(invitation);
    }

    private static SpecialistInvitations.Invitation authorized(ServerPlayerEntity player,VillagerEntity villager){
        if(player==null||villager==null)return null;
        var world=player.getServerWorld();
        if(!world.getServer().isOnThread()||world.getEntity(villager.getUuid())!=villager
                ||SpecialistArrival.get(villager)!=null
                ||!VillagerRecruitmentService.canInteract(player,villager)
                ||!Registries.ENTITY_TYPE.getId(villager.getType()).getNamespace().equals("mca"))return null;
        var receipt=SpecialistCandidate.get(villager);
        var origin=SpecialistOrigin.get(villager);
        if(receipt==null||receipt.choice()==null||!player.getUuid().equals(receipt.claimant())
                ||origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD
                ||!QuestIntegration.introductionsComplete(player,villager.getUuid()))return null;
        var registry=PlayerTownRegistry.get(world);
        var town=registry.getOwnedTown(player.getUuid()).orElse(null);
        if(town==null||!registry.isOwner(town.townId(),player)
                ||!SpecialistInvitations.get(world).canAdd(villager.getUuid(),town.townId())
                ||SpecialistInvitations.hasRecordInOtherWorld(world,villager.getUuid(),entry->true))return null;
        // Check existing resident ownership, not future employment capacity.
        // Same dimension as the owner's town for this initial slice.
        if(TownSavedData.get(world,town.townId()).getResidents().contains(villager.getUuid())
                ||TownManager.getTickContexts(world).stream().anyMatch(other->
                    TownSavedData.get(world,other.townId()).getResidents().contains(villager.getUuid())))return null;
        return new SpecialistInvitations.Invitation(villager.getUuid(),player.getUuid(),town.townId(),
                receipt.choice(),player.getBlockPos(),player.getPos(),villager.getBlockPos());
    }
}
