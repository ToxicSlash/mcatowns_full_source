package com.example.mcatowns.town;

import java.util.*;

/** Pure deterministic score allocation. Alternative qualities do not stack. */
public final class FurnitureRules {
    private FurnitureRules() {}
    public record Option(String id, String category, String family, int quality, int points, int maxCount) {}
    public record Contribution(int count, int points, String state) {}
    public record Score(Map<String,Integer> categories, Map<String,Contribution> options, int total) {}

    public static Score score(List<Option> options, Map<String,Integer> counts, Map<String,Integer> caps) {
        var families = new LinkedHashMap<String,List<Option>>();
        for (var option : options) if (caps.containsKey(option.category()))
            families.computeIfAbsent(option.family(), key -> new ArrayList<>()).add(option);
        var winners = new ArrayList<Option>();
        var result = new LinkedHashMap<String,Contribution>();
        for (var family : families.values()) {
            Option winner = family.stream().filter(o -> counts.getOrDefault(o.id(), 0) > 0)
                    .max(Comparator.comparingInt(Option::quality).thenComparingInt(Option::points)
                            .thenComparing(Option::id)).orElse(null);
            if (winner != null) winners.add(winner);
            for (var o : family) {
                int count = Math.max(0, counts.getOrDefault(o.id(), 0));
                result.put(o.id(), new Contribution(count, 0, count == 0 ? "Not present" : "Replaced"));
            }
        }
        winners.sort(Comparator.comparingInt(Option::points).reversed().thenComparing(Option::id));
        var categories = new LinkedHashMap<String,Integer>();
        caps.forEach((category,cap) -> categories.put(category,0));
        for (var o : winners) {
            int count = counts.getOrDefault(o.id(),0);
            int raw = Math.min(count,o.maxCount()) * o.points();
            int current = categories.get(o.category());
            int added = Math.min(raw, Math.max(0,caps.get(o.category())-current));
            categories.put(o.category(),current+added);
            result.put(o.id(),new Contribution(count,added,added < raw || count > o.maxCount()
                    ? "Maximum reached" : "Contributing"));
        }
        return new Score(Collections.unmodifiableMap(categories), Collections.unmodifiableMap(result),
                categories.values().stream().mapToInt(Integer::intValue).sum());
    }
}
