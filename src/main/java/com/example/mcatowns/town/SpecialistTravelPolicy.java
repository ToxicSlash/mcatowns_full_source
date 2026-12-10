package com.example.mcatowns.town;

/** Pure timing and movement rules; independent of Minecraft and provider APIs. */
public final class SpecialistTravelPolicy {
    public static final long WAIT_TICKS=72_000L;
    private SpecialistTravelPolicy(){}

    public static boolean departed(double dx,double dy,double dz){
        return Double.isFinite(dx)&&Double.isFinite(dy)&&Double.isFinite(dz)
                &&dx*dx+dy*dy+dz*dz>=2500.0;
    }
    public static long deadline(long arrivedAt){
        if(arrivedAt<0)throw new IllegalArgumentException("Arrival required");
        return arrivedAt>Long.MAX_VALUE-WAIT_TICKS?Long.MAX_VALUE:arrivedAt+WAIT_TICKS;
    }
    public static boolean expired(long arrivedAt,long now){
        return arrivedAt>=0&&now>=deadline(arrivedAt);
    }
    public static boolean atLanding(double dx,double dy,double dz){
        return Double.isFinite(dx)&&Double.isFinite(dy)&&Double.isFinite(dz)
                &&Math.abs(dx)<=0.25&&Math.abs(dy)<=0.25&&Math.abs(dz)<=0.25;
    }
}
