package com.example.mcatowns.town;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TownSpecialistEligibilityTest {
    @Test
    void specialistMutationCannotExceedCapacityOrOverwriteAnExistingRole() {
        var data = TownSavedData.create();
        data.advanceTo(TownRank.HAMLET);
        data.setProgressionCapacities(1, 0);
        var architect = UUID.randomUUID();
        var other = UUID.randomUUID();
        assertTrue(data.addSpecialist(architect, "ARCHITECT"));
        assertEquals("architect", data.getSpecialists().get(architect));
        assertFalse(data.addSpecialist(other, "jeweler"));
        data.setProgressionCapacities(4, 0);
        assertFalse(data.addSpecialist(architect, "jeweler"));
        assertFalse(data.addSpecialist(other, "ARCHITECT"));
        assertFalse(data.addSpecialist(other, "unknown"));
        assertTrue(data.addResident(other));
        assertFalse(data.addSpecialist(other, "jeweler"));
        assertEquals(1, data.getSpecialists().size());
    }

    @Test
    void specialistProgressionAndExactHomePersistIndependentlyOfBuildingTier() {
        var data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        var worker = UUID.randomUUID();
        assertTrue(data.addSpecialist(worker, "architect"));
        assertEquals(1, data.getSpecialistLevel(worker));
        var bed = new BlockPos(1, 64, 1);
        var home = new RegisteredTownBuilding(UUID.randomUUID(), "residence", 3, bed, bed, bed,
                BuildingStatus.ACTIVE, 50, List.of(), 0, 0);
        assertTrue(data.registerBuilding(home));
        data.setBuildingFootprint(home.id(), List.of(bed));
        assertFalse(data.setSpecialistHome(worker, home.id(), bed.east()));
        assertTrue(data.setSpecialistHome(worker, home.id(), bed));
        assertEquals(1, data.getSpecialistLevel(worker));
        assertTrue(data.advanceSpecialistLevel(worker, 1));
        assertFalse(data.advanceSpecialistLevel(worker, 1));
        var saved = data.writeNbt(new net.minecraft.nbt.NbtCompound());
        var restored = TownSavedData.fromNbt(saved);
        assertEquals(2, restored.getSpecialistLevel(worker));
        assertEquals(new TownSavedData.SpecialistHome(home.id(), bed), restored.getSpecialistHome(worker));
        assertTrue(restored.unregisterBuilding(bed));
        assertNull(restored.getSpecialistHome(worker));
        assertEquals(2, restored.getSpecialistLevel(worker));
        restored.removeResident(worker);
        assertEquals(0, restored.getSpecialistLevel(worker));
        assertFalse(restored.advanceSpecialistLevel(worker, 2));
        // Old specialist NBT without a level remains T1.
        saved.getList("TownSpecialists", net.minecraft.nbt.NbtElement.COMPOUND_TYPE).getCompound(0).remove("Level");
        assertEquals(1, TownSavedData.fromNbt(saved).getSpecialistLevel(worker));
    }

    @Test
    void arrivedRegistrationIsAtomicAndReservesExactHomeAndWorkplace(){
        var data=TownSavedData.create();
        data.advanceTo(TownRank.HAMLET);
        data.setProgressionCapacities(4,0);
        var id=UUID.randomUUID();
        var bed=new BlockPos(1,64,1);
        var home=RegisteredTownBuilding.legacy("residence",bed);
        var office=RegisteredTownBuilding.legacy("civic_office",bed.east(5));
        assertTrue(data.registerBuilding(home));
        assertTrue(data.registerBuilding(office));
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.BooleanSupplier success=()->{calls.incrementAndGet();return true;};
        assertFalse(data.registerArrivedSpecialist(id,SpecialistType.BLACKSMITH,home.id(),bed,List.of(bed),office.id(),success));
        assertFalse(data.registerArrivedSpecialist(id,SpecialistType.ARCHITECT,home.id(),bed,List.of(bed.up()),office.id(),success));
        assertEquals(0,calls.get());
        assertFalse(data.registerArrivedSpecialist(id,SpecialistType.ARCHITECT,home.id(),bed,List.of(bed),office.id(),()->false));
        assertTrue(data.getResidents().isEmpty());
        assertNull(data.getSpecialistHome(id));
        assertTrue(data.getBuildingAt(office.anchor()).workers().isEmpty());
        assertTrue(data.registerArrivedSpecialist(id,SpecialistType.ARCHITECT,home.id(),bed,List.of(bed),office.id(),success));
        assertEquals(1,calls.get());
        assertEquals("architect",data.getSpecialists().get(id));
        assertEquals(new TownSavedData.SpecialistHome(home.id(),bed),data.getSpecialistHome(id));
        assertEquals(List.of(id),data.getBuildingAt(office.anchor()).workers());
        assertFalse(data.registerArrivedSpecialist(id,SpecialistType.ARCHITECT,home.id(),bed,List.of(bed),office.id(),success));
        var smith=RegisteredTownBuilding.legacy("blacksmith",bed.east(10));
        assertTrue(data.registerBuilding(smith));
        assertFalse(data.registerArrivedSpecialist(UUID.randomUUID(),SpecialistType.BLACKSMITH,home.id(),bed,List.of(bed),smith.id(),success));
        assertEquals(1,calls.get());
        var restored=TownSavedData.fromNbt(data.writeNbt(new net.minecraft.nbt.NbtCompound()));
        assertEquals(data.getSpecialistHome(id),restored.getSpecialistHome(id));
        assertEquals(List.of(id),restored.getBuildingAt(office.anchor()).workers());
        assertTrue(restored.getResidents().contains(id));
    }

    @Test
    void existingSpecialistResearchUsesSavedRoleAndAValidMatchingWorkplace() {
        var data = TownSavedData.create();
        data.setProgressionCapacities(4, 0);
        var architect = UUID.randomUUID();
        var outsider = UUID.randomUUID();
        assertTrue(data.addSpecialist(architect, "architect"));
        var research = TownResearchDefinition.get("park");
        assertTrue(TownResearchService.isResearchOwner(data, architect, research));
        assertFalse(TownResearchService.isResearchOwner(data, outsider, research));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        var pos = new BlockPos(1, 64, 1);
        var office = new RegisteredTownBuilding(UUID.randomUUID(), "civic_office", 1, pos, pos, pos,
                BuildingStatus.NEEDS_INSPECTION, 0, List.of(), 0, 0);
        assertTrue(data.registerBuilding(office));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        data.replaceBuilding(office.withStatus(BuildingStatus.INFRASTRUCTURE_BLOCKED));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        data.replaceBuilding(office.withStatus(BuildingStatus.UNDERSTAFFED));
        assertTrue(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.ARCHITECT));
        assertFalse(VillagerRecruitmentService.hasUsableWorkplace(data, SpecialistType.JEWELER));
        data.removeResident(architect);
        assertFalse(TownResearchService.isResearchOwner(data, architect, research));
    }
}
