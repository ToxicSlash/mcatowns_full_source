package com.example.mcatowns.town;

/** Isolated acceptance only. Production remains inactive until a verified
 * complete lifecycle and native provider integration are ready. */
public final class SpecialistLifecycleActivation {
    private SpecialistLifecycleActivation(){}
    private static final boolean ENABLED=Boolean.getBoolean("town.test.specialistLifecycle");
    public static boolean enabled(){return ENABLED;}
}
