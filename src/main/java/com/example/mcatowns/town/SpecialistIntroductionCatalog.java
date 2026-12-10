package com.example.mcatowns.town;

import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;

/** Pure one-roll policy. The origin/conversion owner must persist even a
 * negative result before invoking this again. Never infer origin from location. */
public final class SpecialistIntroductionCatalog {
    private SpecialistIntroductionCatalog() {}
    public enum Origin { UNKNOWN, VILLAGE, BORN, JUVENILE, WILD }
    public record Choice(SpecialistType role, String questId) {}
    public static final String RESOURCE_ROOT = "resourcepacks/specialist_introductions/data/mcatowns/quests/";
    private static final List<List<Choice>> ROLES = List.of(
        List.of(new Choice(SpecialistType.ARCHITECT, "mcatowns:specialist_architect_new_foundations"), new Choice(SpecialistType.ARCHITECT, "mcatowns:specialist_architect_lost_plans"), new Choice(SpecialistType.ARCHITECT, "mcatowns:specialist_architect_shelter")),
        List.of(new Choice(SpecialistType.BLACKSMITH, "mcatowns:specialist_blacksmith_last_contract"), new Choice(SpecialistType.BLACKSMITH, "mcatowns:specialist_blacksmith_cold_forge"), new Choice(SpecialistType.BLACKSMITH, "mcatowns:specialist_blacksmith_broken_tools")),
        List.of(new Choice(SpecialistType.SCHOLAR, "mcatowns:specialist_scholar_scattered_notes"), new Choice(SpecialistType.SCHOLAR, "mcatowns:specialist_scholar_field_research"), new Choice(SpecialistType.SCHOLAR, "mcatowns:specialist_scholar_forgotten_history"))
    );
    private static final List<Choice> CHOICES = ROLES.stream().flatMap(List::stream).toList();
    private static final Set<String> IDS = CHOICES.stream().map(Choice::questId).collect(Collectors.toUnmodifiableSet());
    public static List<Choice> choices() { return CHOICES; }
    public static Optional<Choice> choose(Origin origin, UUID originalId, int chancePercent) {
        if (origin != Origin.WILD || originalId == null || chancePercent <= 0) return Optional.empty();
        long seed = originalId.getMostSignificantBits() ^ Long.rotateLeft(originalId.getLeastSignificantBits(), 29);
        var rng = new SplittableRandom(seed);
        if (rng.nextInt(100) >= Math.min(100,chancePercent)) return Optional.empty();
        var group = ROLES.get(rng.nextInt(ROLES.size()));
        return Optional.of(group.get(rng.nextInt(group.size())));
    }
    public static boolean contains(String id) {
        return id != null && IDS.contains(id);
    }
}
