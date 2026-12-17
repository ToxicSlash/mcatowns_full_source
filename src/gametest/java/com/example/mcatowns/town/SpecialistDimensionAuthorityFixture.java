package com.example.mcatowns.town;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;

/** Use an actual claimed candidate and a real separate dimension's persistent
 * store. Only the remote queue record is seeded, not a claim or a teleport.
 * All transitions and cleanup occur synchronously, with no terrain loading. */
public final class SpecialistDimensionAuthorityFixture {
    private SpecialistDimensionAuthorityFixture(){}

    public static void verify(ServerPlayerEntity player,VillagerEntity villager){
        var world=player.getServerWorld();
        var other=world.getServer().getWorld(World.NETHER);
        require(other!=null&&other!=world,"Separate dimension missing");
        var state=SpecialistInvitations.get(other);
        var id=villager.getUuid();
        var decision=SpecialistCandidate.get(villager);
        require(decision!=null&&decision.choice()!=null&&player.getUuid().equals(decision.claimant())
                &&state.find(id)==null&&SpecialistInvitationService.canInvite(player,villager)
                &&!SpecialistTradeGuard.blocked(villager),"Dimension authority fixture prerequisites");
        var record=new SpecialistInvitations.Invitation(id,player.getUuid(),"ci_remote_receipt",
                decision.choice(),villager.getBlockPos());
        try{
            require(state.add(record),"Seed remote pending receipt");
            require(!SpecialistInvitationService.canInvite(player,villager)
                    &&!SpecialistInvitationService.invite(player,villager)
                    &&SpecialistTradeGuard.blocked(villager),"Remote pending invitation bypassed");
            var cancelled=state.cancel(record);
            require(cancelled!=null&&cancelled.phase()==SpecialistInvitations.Phase.CANCELLED
                    &&!SpecialistInvitationService.canInvite(player,villager)
                    &&!SpecialistInvitationService.invite(player,villager)
                    &&!SpecialistTradeGuard.blocked(villager),"Remote cancellation replay or trade block");
            require(state.remove(cancelled)&&state.add(record),"Prepare remote committed receipt");
            var intent=state.beginTransfer(record,record.source(),record.source());
            var arrived=state.markArrived(intent,world.getServer().getOverworld().getTime());
            var committed=state.markCommitted(arrived);
            require(committed!=null&&committed.phase()==SpecialistInvitations.Phase.COMMITTED
                    &&!SpecialistInvitationService.canInvite(player,villager)
                    &&!SpecialistInvitationService.invite(player,villager)
                    &&SpecialistTradeGuard.blocked(villager),"Remote employment bypassed");
            require(SpecialistInvitations.get(world).find(id)==null,"Fixture created local replay");
        }finally{
            var remaining=state.find(id);
            if(remaining!=null)require(state.remove(remaining),"Remote fixture cleanup failed");
        }
        require(state.find(id)==null&&SpecialistInvitationService.canInvite(player,villager)
                &&!SpecialistTradeGuard.blocked(villager),"Remote fixture retained authority");
        System.out.println("TOWN_SPECIALIST_DIMENSION_RECEIPT_OK");
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new IllegalStateException(message);
    }
}
