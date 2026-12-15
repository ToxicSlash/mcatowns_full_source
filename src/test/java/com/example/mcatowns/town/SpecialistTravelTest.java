package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SpecialistTravelTest {
    private final UUID id=new UUID(1,2),owner=new UUID(3,4);
    private final BlockPos source=new BlockPos(10,65,12),landing=new BlockPos(200,70,300);
    private final SpecialistIntroductionCatalog.Choice choice=SpecialistIntroductionCatalog.choices().get(0);
    private SpecialistInvitations.Invitation invitation(){
        return new SpecialistInvitations.Invitation(id,owner,"town",choice,source,
                new Vec3d(10.125,65,12.875),source);
    }
    @Test void exactDistanceAndDeadline(){
        assertFalse(SpecialistTravelPolicy.departed(49,0,0));
        assertFalse(SpecialistTravelPolicy.departed(49.999,0,0));
        assertTrue(SpecialistTravelPolicy.departed(50,0,0));
        assertTrue(SpecialistTravelPolicy.departed(30,0,40));
        assertFalse(SpecialistTravelPolicy.departed(Double.NaN,0,0));
        assertFalse(SpecialistTravelPolicy.departed(Double.POSITIVE_INFINITY,0,0));
        assertFalse(SpecialistTravelPolicy.expired(-1,Long.MAX_VALUE));
        assertFalse(SpecialistTravelPolicy.expired(100,72099));
        assertTrue(SpecialistTravelPolicy.expired(100,72100));
        assertTrue(SpecialistTravelPolicy.expired(100,72101));
        assertFalse(SpecialistTravelPolicy.expired(100,99));
        assertEquals(Long.MAX_VALUE,SpecialistTravelPolicy.deadline(Long.MAX_VALUE-1));
        assertTrue(SpecialistTravelPolicy.atLanding(0,0,0));
        assertTrue(SpecialistTravelPolicy.atLanding(.25,-.25,.25));
        assertFalse(SpecialistTravelPolicy.atLanding(.26,0,0));
        assertFalse(SpecialistTravelPolicy.atLanding(0,Double.NaN,0));
    }
    @Test void monotonicTransitionsAndReopen(){
        var state=new SpecialistInvitations();
        var start=invitation();
        assertTrue(state.add(start));
        assertFalse(state.add(start));
        assertNull(state.markArrived(start,100));
        assertNull(state.markExpired(start,Long.MAX_VALUE));
        var intent=state.beginTransfer(start,source,landing);
        assertNotNull(intent);
        assertNull(state.beginTransfer(start,source,landing));
        assertNull(state.updateSource(start,source.up()));
        state=SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(intent,state.find(id));
        var arrived=state.markArrived(state.find(id),100);
        assertNotNull(arrived);
        assertEquals(100,arrived.arrivedAt());
        assertNull(state.markArrived(intent,200));
        assertNull(state.markExpired(arrived,72099));
        state=SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(arrived,state.find(id));
        var expired=state.markExpired(state.find(id),72100);
        assertNotNull(expired);
        assertEquals(SpecialistInvitations.Phase.EXPIRED,expired.phase());
        assertEquals(arrived.arrivedAt(),expired.arrivedAt());
        assertFalse(state.canAdd(id,"another-town"));
        assertNull(state.markExpired(expired,72101));
        assertEquals(expired,SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound())).find(id));
    }
    @Test void boundedRoundRobinAndStaleRemoval(){
        var state=new SpecialistInvitations();
        var start=invitation();
        assertTrue(state.add(start));
        var other=new SpecialistInvitations.Invitation(new UUID(5,6),owner,"town",choice,source);
        assertTrue(state.add(other));
        assertEquals(java.util.List.of(start),state.nextBatch(1));
        assertEquals(java.util.List.of(other),state.nextBatch(1));
        assertEquals(2,state.nextBatch(100).size());
        assertTrue(state.nextBatch(0).isEmpty());
        var intent=state.beginTransfer(start,source,landing);
        assertFalse(state.remove(start));
        assertTrue(state.remove(intent));
        assertEquals(java.util.List.of(other),state.nextBatch(100));
        assertEquals(java.util.List.of(other),SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound())).nextBatch(100));
    }
    @Test void expiredTombstonesDoNotConsumeActiveQueueOrTownCapacity(){
        var state=new SpecialistInvitations();
        var start=invitation();
        assertTrue(state.add(start));
        for(int i=0;i<3;i++)assertTrue(state.add(new SpecialistInvitations.Invitation(new UUID(7,i),owner,"town",choice,source)));
        UUID next=new UUID(8,9);
        assertFalse(state.canAdd(next,"town"));
        var intent=state.beginTransfer(start,source,landing);
        var arrived=state.markArrived(intent,0);
        var expired=state.markExpired(arrived,72000);
        assertNotNull(expired);
        assertEquals(3,state.nextBatch(100).size());
        assertFalse(state.nextBatch(100).contains(expired));
        assertTrue(state.canAdd(next,"town"));
        assertFalse(state.canAdd(id,"other-town"));
        state=SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(expired,state.find(id));
        assertEquals(3,state.nextBatch(100).size());
        assertTrue(state.add(new SpecialistInvitations.Invitation(next,owner,"town",choice,source)));
        assertFalse(state.canAdd(new UUID(9,10),"town"));
        assertTrue(state.remove(expired));
        assertFalse(state.canAdd(new UUID(9,10),"town"));
    }
    @Test void savedArrivalRecoversOlderQueueWithoutResettingDeadline(){
        var state=new SpecialistInvitations();
        var start=invitation();
        assertTrue(state.add(start));
        var witness=SpecialistArrival.of(start,landing,100);
        var tag=new NbtCompound();
        SpecialistArrival.write(tag,witness);
        var restored=SpecialistArrival.read(tag,new SpecialistCandidate.Decision(choice,owner));
        assertEquals(witness,restored);
        assertNull(SpecialistArrival.read(tag,new SpecialistCandidate.Decision(choice,new UUID(9,9))));
        assertNull(state.recoverArrival(start,witness,99));
        var arrived=state.recoverArrival(start,restored,200);
        assertEquals(100,arrived.arrivedAt());
        assertFalse(arrived.due(72099));
        assertTrue(arrived.due(72100));
        assertNull(state.recoverArrival(start,witness,500));
        var earlier=SpecialistArrival.of(arrived,landing,90);
        var corrected=state.recoverArrival(arrived,earlier,300);
        assertEquals(90,corrected.arrivedAt());
        var later=SpecialistArrival.of(corrected,landing,200);
        var unchanged=state.recoverArrival(corrected,later,300);
        assertEquals(90,unchanged.arrivedAt());
        assertNull(state.recoverArrival(unchanged,SpecialistArrival.of(unchanged,landing.up(),90),300));
        var committed=state.markCommitted(unchanged);
        assertNotNull(committed);
        assertTrue(committed.terminal());
        assertFalse(committed.due(Long.MAX_VALUE));
        assertFalse(state.canAdd(id,"town"));
        assertTrue(state.nextBatch(100).isEmpty());
        state=SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(committed,state.find(id));
        assertNull(state.recoverArrival(committed,witness,300));
        assertNull(state.markExpired(committed,Long.MAX_VALUE));
    }
    @Test void cancellationRetiresAdmissionWithoutExpiryOrReinvite(){
        var state=new SpecialistInvitations();
        var start=invitation();
        assertTrue(state.add(start));
        var other=new SpecialistInvitations.Invitation(new UUID(5,6),owner,"town",choice,source);
        var unrelated=new SpecialistInvitations.Invitation(new UUID(8,9),owner,"other",choice,source);
        assertTrue(state.add(other));
        assertTrue(state.add(unrelated));
        var arrived=state.markArrived(state.beginTransfer(other,source,landing),100);
        assertEquals(java.util.Set.of(id,other.villager()),java.util.Set.copyOf(state.cancelTown("town")));
        assertEquals(SpecialistInvitations.Phase.CANCELLED,state.find(id).phase());
        var cancelled=state.find(other.villager());
        assertTrue(cancelled.terminal());
        assertEquals(arrived.arrivedAt(),cancelled.arrivedAt());
        assertFalse(cancelled.due(Long.MAX_VALUE));
        assertNull(state.markExpired(cancelled,Long.MAX_VALUE));
        assertNull(state.markCommitted(cancelled));
        assertFalse(state.canAdd(id,"town"));
        assertTrue(state.canAdd(new UUID(10,11),"town"));
        assertEquals(java.util.List.of(unrelated),state.nextBatch(100));
        state=SpecialistInvitations.fromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(cancelled,state.find(other.villager()));
        assertEquals(SpecialistInvitations.Phase.CANCELLED,state.find(id).phase());
        assertEquals(java.util.List.of(unrelated),state.nextBatch(100));
        assertTrue(state.cancelTown("town").isEmpty());
    }
    @Test void oldInvitationAndInvalidState(){
        var state=new SpecialistInvitations();
        assertTrue(state.add(invitation()));
        var nbt=state.writeNbt(new NbtCompound());
        var tag=nbt.getList("Invitations",NbtElement.COMPOUND_TYPE).getCompound(0);
        for(String field:new String[]{"Phase","Source","DepartureX","DepartureY","DepartureZ"})tag.remove(field);
        var old=SpecialistInvitations.fromNbt(nbt).find(id);
        assertNotNull(old);
        assertEquals(SpecialistInvitations.Phase.INVITED,old.phase());
        assertEquals(source,old.source());
        assertEquals(Vec3d.ofBottomCenter(source),old.departure());
        tag.putString("Phase","ARRIVED");
        assertNull(SpecialistInvitations.fromNbt(nbt).find(id));
    }
}
