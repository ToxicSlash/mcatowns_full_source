package com.example.mcatowns.town;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Validates explicit villager assignments and provides an optional deterministic auto-fill. */
public final class TownWorkforceSystem {
    private TownWorkforceSystem() { }

    public static void refresh(TownSavedData data) {
        Set<UUID> assignedTownWide = new HashSet<>();
        int requiredTotal = 0;
        int assignedTotal = 0;
        for (RegisteredTownBuilding building : data.getRegisteredBuildings()) {
            TownBuildingDefinition definition = TownBuildingDefinition.get(building.type());
            if (definition == null) continue;
            int required = definition.workersRequired();
            requiredTotal += required;
            List<UUID> valid = building.workers().stream()
                    .filter(data.getResidents()::contains)
                    .filter(id -> eligibleFor(data, id, building.type()))
                    .filter(assignedTownWide::add)
                    .limit(required)
                    .toList();
            assignedTotal += valid.size();
            data.replaceBuilding(withStaffing(building, valid));
        }
        int efficiency = requiredTotal <= 0 ? 100 : Math.min(100, assignedTotal * 100 / requiredTotal);
        data.setWorkforceAvailable(Math.max(0, data.getResidents().size() - assignedTownWide.size()));
        data.setWorkforceRequired(requiredTotal);
        data.setWorkforceEfficiencyPercent(efficiency);
    }

    public static AssignmentResult assign(TownSavedData data, UUID residentId, UUID buildingId) {
        if (residentId == null || !data.getResidents().contains(residentId)) return AssignmentResult.NOT_RESIDENT;
        RegisteredTownBuilding target = findBuilding(data, buildingId);
        if (target == null) return AssignmentResult.BUILDING_NOT_FOUND;
        TownBuildingDefinition definition = TownBuildingDefinition.get(target.type());
        if (definition == null || definition.workersRequired() <= 0) return AssignmentResult.NO_WORKER_SLOTS;
        if (!eligibleFor(data, residentId, target.type())) return AssignmentResult.WRONG_SPECIALIST_WORKPLACE;
        if (!target.workers().contains(residentId)
                && target.workers().size() >= definition.workersRequired()) return AssignmentResult.BUILDING_FULL;
        unassignInternal(data, residentId);
        target = findBuilding(data, buildingId);
        if (target == null) return AssignmentResult.BUILDING_NOT_FOUND;
        if (target.workers().size() >= definition.workersRequired()) return AssignmentResult.BUILDING_FULL;
        List<UUID> workers = new ArrayList<>(target.workers());
        workers.add(residentId);
        data.replaceBuilding(withStaffing(target, workers));
        refresh(data);
        return AssignmentResult.ASSIGNED;
    }

    public static boolean unassign(TownSavedData data, UUID residentId) {
        boolean changed = unassignInternal(data, residentId);
        if (changed) refresh(data);
        return changed;
    }

    public static int autoAssign(TownSavedData data) {
        refresh(data);
        Set<UUID> used = new LinkedHashSet<>();
        data.getRegisteredBuildings().forEach(building -> used.addAll(building.workers()));
        int before = used.size();
        List<UUID> available = data.getResidents().stream()
                .filter(id -> !used.contains(id))
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
        for (RegisteredTownBuilding building : data.getRegisteredBuildings()) {
            TownBuildingDefinition definition = TownBuildingDefinition.get(building.type());
            if (definition == null || building.workers().size() >= definition.workersRequired()) continue;
            List<UUID> workers = new ArrayList<>(building.workers());
            for (UUID resident : available) {
                if (workers.size() >= definition.workersRequired()) break;
                if (!used.contains(resident) && eligibleFor(data, resident, building.type())) {
                    workers.add(resident);
                    used.add(resident);
                }
            }
            data.replaceBuilding(withStaffing(building, workers));
        }
        refresh(data);
        return used.size() - before;
    }

    public static RegisteredTownBuilding assignedBuilding(TownSavedData data, UUID residentId) {
        return data.getRegisteredBuildings().stream()
                .filter(building -> building.workers().contains(residentId))
                .findFirst().orElse(null);
    }

    private static boolean unassignInternal(TownSavedData data, UUID residentId) {
        boolean changed = false;
        for (RegisteredTownBuilding building : data.getRegisteredBuildings()) {
            if (!building.workers().contains(residentId)) continue;
            List<UUID> workers = new ArrayList<>(building.workers());
            workers.removeIf(residentId::equals);
            data.replaceBuilding(withStaffing(building, workers));
            changed = true;
        }
        return changed;
    }

    /** Staffing never clears an independent physical/infrastructure restriction. */
    static RegisteredTownBuilding withStaffing(RegisteredTownBuilding building, List<UUID> workers) {
        BuildingStatus status = building.status();
        TownBuildingDefinition definition = TownBuildingDefinition.get(building.type());
        if (definition != null && status != BuildingStatus.INFRASTRUCTURE_BLOCKED
                && status != BuildingStatus.NEEDS_INSPECTION) {
            status = workers.size() >= definition.workersRequired()
                    ? BuildingStatus.ACTIVE : BuildingStatus.UNDERSTAFFED;
        }
        return building.withWorkers(workers, status);
    }

    private static RegisteredTownBuilding findBuilding(TownSavedData data, UUID id) {
        if (id == null) return null;
        return data.getRegisteredBuildings().stream()
                .filter(building -> id.equals(building.id()))
                .findFirst().orElse(null);
    }

    private static boolean eligibleFor(TownSavedData data, UUID residentId, String buildingType) {
        return matchesWorkplace(data.getSpecialists().get(residentId), buildingType);
    }

    public static boolean matchesWorkplace(String specialistId, String buildingType) {
        if (specialistId == null || specialistId.isBlank()) return true;
        SpecialistType specialist = SpecialistType.fromId(specialistId);
        return specialist != null && specialist.workplace().equals(buildingType);
    }

    public enum AssignmentResult {
        ASSIGNED, NOT_RESIDENT, BUILDING_NOT_FOUND, NO_WORKER_SLOTS,
        WRONG_SPECIALIST_WORKPLACE, BUILDING_FULL
    }
}
