package com.example.mcatowns.town;

import java.util.LinkedHashMap;
import java.util.Map;

public record TownRequest(
        String id,
        String name,
        Type type,
        Map<String, Integer> requirements,
        long dueDay,
        int prosperityReward,
        int tokenReward,
        int bevelReward
) {
    // Existing callers and old saved requests preserve their original advertised reward.
    public TownRequest(String id, String name, Type type, Map<String, Integer> requirements,
                       long dueDay, int prosperityReward, int tokenReward) {
        this(id, name, type, requirements, dueDay, prosperityReward, tokenReward, 0);
    }

    public String rewardTypeLabel() {
        return type.displayName() + (bevelReward > 0 ? " · +" + bevelReward + " Bevels" : "");
    }
    public TownRequest {
        requirements = Map.copyOf(new LinkedHashMap<>(requirements));
        if (bevelReward < 0 || bevelReward > 1024) throw new IllegalArgumentException("Invalid money reward");
    }

    public enum Type {
        ROUTINE("Routine"), IMPORTANT("Important");
        private final String displayName;
        Type(String displayName) { this.displayName = displayName; }
        public String displayName() { return displayName; }
    }
}
