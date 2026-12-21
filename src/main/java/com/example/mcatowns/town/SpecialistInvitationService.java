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
        return offer(player,villager).invitation()!=null;
    }

    public static boolean invite(ServerPlayerEntity player,VillagerEntity villager){
        var invitation=offer(player,villager).invitation();
        return invitation!=null&&SpecialistInvitations.get(player.getServerWorld()).add(invitation);
    }

    /** The preview and actual invitation share the exact same checks. */
    record Offer(SpecialistInvitations.Invitation invitation, String reason) {
        boolean eligible() { return invitation != null; }
    }

    private static Offer denied(String reason) { return new Offer(null, reason); }

    static Offer offer(ServerPlayerEntity player,VillagerEntity villager){
        if(player==null||villager==null)return denied("Specialist unavailable.");
        var world=player.getServerWorld();
        if(!world.getServer().isOnThread()||world.getEntity(villager.getUuid())!=villager
                ||SpecialistArrival.get(villager)!=null
                ||!VillagerRecruitmentService.canInteract(player,villager)
                ||!Registries.ENTITY_TYPE.getId(villager.getType()).getNamespace().equals("mca"))
            return denied("Requires a nearby eligible adult MCA villager.");
        var receipt=SpecialistCandidate.get(villager);
        var origin=SpecialistOrigin.get(villager);
        if(receipt==null||receipt.choice()==null||origin==null||origin.origin()!=SpecialistIntroductionCatalog.Origin.WILD)
            return denied("This villager is not an eligible specialist candidate.");
        if(!player.getUuid().equals(receipt.claimant()))
            return denied("Only the player who completed the introduction can invite this specialist.");
        if(!QuestIntegration.introductionsComplete(player,villager.getUuid()))
            return denied("Complete the introductory quest first.");
        var registry=PlayerTownRegistry.get(world);
        var town=registry.getOwnedTown(player.getUuid()).orElse(null);
        if(town==null||!registry.isOwner(town.townId(),player))
            return denied("Found and own a town in this dimension first.");
        if(!SpecialistInvitations.get(world).canAdd(villager.getUuid(),town.townId()))
            return denied("The invitation queue is full or this specialist already has a record.");
        if(SpecialistInvitations.hasRecordInOtherWorld(world,villager.getUuid(),entry->true))
            return denied("This specialist already has an invitation in another dimension.");
        // Check existing resident ownership, not future employment capacity.
        // Same dimension as the owner's town for this initial slice.
        if(TownSavedData.get(world,town.townId()).getResidents().contains(villager.getUuid())
                ||TownManager.getTickContexts(world).stream().anyMatch(other->
                    TownSavedData.get(world,other.townId()).getResidents().contains(villager.getUuid())))
            return denied("This villager already belongs to a town.");
        return new Offer(new SpecialistInvitations.Invitation(villager.getUuid(),player.getUuid(),town.townId(),
                receipt.choice(),player.getBlockPos(),player.getPos(),villager.getBlockPos()), "");
    }
}
