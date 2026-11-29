package dev.gungang.acoustics.server;

import java.util.*;

/** Fixed per-human round budget. Boss counts are global, boss health scales with the starting roster. */
public final class BaseDefenseRoster {
    public enum Kind {
        ZOMBIE("일반 좀비",70,16,5,.23),
        SKELETON("일반 스켈레톤",70,9,8,.23),
        SLIME("슬라임",60,32,0,.23),
        CREEPER("일반 크리퍼",70,64,11,.23),
        PHANTOM("팬텀",55,22,15,.32),
        MEGA("메가 좀비",500,50,125,.20),
        INVISIBLE("투명 좀비",70,16,5,.23),
        RIDER("기수 좀비",135,24,20,.36),
        MAGMA("마그마 메가 좀비",750,50,250,.20);
        public final String label;public final double health,damage,speed;public final int reward;
        Kind(String label,double health,double damage,int reward,double speed){this.label=label;this.health=health;this.damage=damage;this.reward=reward;this.speed=speed;}
        public boolean boss(){return this==MEGA||this==MAGMA;}
    }
    // zombie, skeleton, large slime, creeper, phantom, mega, invisible, rider, magma
    private static final int[][] ROUNDS={
        // Per player (boss kinds: per match); round 1-16.
        {16,0,0,0,0,0,0,0,0},{16,8,0,0,0,0,0,0,0},
        {16,12,3,0,0,0,0,0,0},{20,12,4,4,0,0,0,0,0},
        {20,16,6,6,0,0,0,0,0},{20,20,4,4,4,0,0,0,0},
        {0,42,0,0,0,0,0,0,0},{0,0,0,0,0,1,0,0,0},
        {20,24,6,6,0,0,4,0,0},{42,0,0,0,0,0,4,6,0},
        {0,28,0,8,12,0,4,0,0},{0,0,0,0,0,2,0,16,0},
        {32,32,8,12,8,0,0,0,0},{0,0,0,0,49,0,0,0,0},
        {32,40,10,20,12,0,8,0,0},{0,0,0,0,0,0,8,12,1}
    };
    public static List<Kind> round(int wave,int players){
        var result=new ArrayList<Kind>();var counts=ROUNDS[wave-1];
        for(var kind:Kind.values())for(int i=0;i<counts[kind.ordinal()]*(kind.boss()?1:players);i++)result.add(kind);
        return result;
    }
    public static List<Map<Kind,Long>> snapshot(int players){
        var result=new ArrayList<Map<Kind,Long>>();
        for(int wave=1;wave<=16;wave++){var counts=new EnumMap<Kind,Long>(Kind.class);for(var kind:round(wave,players))counts.merge(kind,1L,Long::sum);result.add(counts);}
        return result;
    }
    private BaseDefenseRoster(){}
}
