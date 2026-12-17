package com.example.mcatowns.town;

import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;

/** Request-time authority, never an idle villager tick. Pending and employed
 * specialists cannot use native merchant transactions after invitation. */
public final class SpecialistTradeGuard {
    private SpecialistTradeGuard(){}
    public static boolean blocked(Entity entity){
        if(!SpecialistLifecycleActivation.enabled()||!(entity instanceof VillagerEntity villager)
                ||!(villager.getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread())return false;
        var id=villager.getUuid();
        var entry=SpecialistInvitations.get(world).find(id);
        if(entry!=null&&entry.phase()!=SpecialistInvitations.Phase.CANCELLED)return true;
        // A committed specialist moved across dimensions still owns that
        // receipt. Only check other world states for actual claimed candidates;
        // ordinary villagers never incur this extra request-time work.
        var candidate=SpecialistCandidate.get(villager);
        if(candidate!=null&&candidate.choice()!=null&&candidate.claimant()!=null
                &&SpecialistInvitations.hasRecordInOtherWorld(world,id,
                    other->other.phase()!=SpecialistInvitations.Phase.CANCELLED))return true;
        // Legacy hires have no candidate receipt. Use existing registered
        // town authority on a real interaction rather than per-entity scans.
        return TownManager.getTickContexts(world).stream().anyMatch(town->{
            var data=TownSavedData.get(world,town.townId());
            return data.getSpecialists().containsKey(id)&&data.getResidents().contains(id);
        });
    }
}
