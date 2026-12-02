package dev.gungang.acoustics.server;

/** Shared clock for accepted attacks and the baked client clips (seconds at normal speed). */
public final class DarkMoonMotionTiming {
    public static final float RECOVERY=.15f;
    public static float duration(int swing){return swing==2?.90f:.75f;}
    public static int nextAttackTicks(int swing,float rate){return ticks(duration(swing),rate);}
    public static int hitTicks(int swing,float rate){return ticks(swing==2?.50f:.30f,rate);}
    private static int ticks(float seconds,float rate){return (int)Math.ceil(seconds*20.0/Math.max(.01f,rate)-1e-6);}
    public static float recovery(float time,float length){return Math.max(0,Math.min(1,(time-length)/RECOVERY));}
    private DarkMoonMotionTiming(){}
}
