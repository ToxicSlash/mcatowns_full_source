package com.example.mcatowns.town;

import java.util.Locale;

public enum SpecialistType {
    ARCHITECT("Architect", "civic_office"),
    BLACKSMITH("Blacksmith", "blacksmith"),
    JEWELER("Jeweler", "jeweler"),
    SCHOLAR("Scholar", "scholar");

    private final String displayName;
    private final String workplace;

    SpecialistType(String displayName, String workplace) {
        this.displayName = displayName;
        this.workplace = workplace;
    }

    public static SpecialistType fromId(String id) {
        if (id == null || id.isBlank()) return null;
        try { return valueOf(id.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String displayName() { return displayName; }
    public String workplace() { return workplace; }
}
