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
        /** Current values (base-defense.json enemies.kinds, see configure) and the built-in defaults. */
        public String label;public double health,damage,speed;public int reward;
        final String defaultLabel;final double defaultHealth,defaultDamage,defaultSpeed;final int defaultReward;
        Kind(String label,double health,double damage,int reward,double speed){
            this.label=defaultLabel=label;this.health=defaultHealth=health;this.damage=defaultDamage=damage;this.reward=defaultReward=reward;this.speed=defaultSpeed=speed;
        }
        public boolean boss(){return this==MEGA||this==MAGMA;}
    }
    // zombie, skeleton, large slime, creeper, phantom, mega, invisible, rider, magma
    /** The built-in table; base-defense.json "rounds" replaces it (configure). */
    private static final int[][] DEFAULT_ROUNDS={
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
    private static int[][] ROUNDS=DEFAULT_ROUNDS;
    /** The default rounds as base-defense.json writes them: one map of kind -> count per round (zero counts left out). */
    static List<Map<String,Integer>> defaultRounds(){
        var list=new ArrayList<Map<String,Integer>>();
        for(var row:DEFAULT_ROUNDS){var m=new LinkedHashMap<String,Integer>();for(var k:Kind.values())if(row[k.ordinal()]>0)m.put(k.name(),row[k.ordinal()]);list.add(m);}
        return list;
    }
    /** Applies a validated config: the rounds table and every kind's stats (kinds it leaves out keep their defaults). */
    static void configure(BaseDefenseConfig config){
        var rows=new int[16][Kind.values().length];
        for(int i=0;i<16;i++)for(var entry:config.rounds.get(i).entrySet())rows[i][Kind.valueOf(entry.getKey()).ordinal()]=entry.getValue();
        ROUNDS=rows;
        for(var k:Kind.values()){
            var stats=config.enemies.kinds.get(k.name());
            k.label=stats==null||stats.label==null||stats.label.isBlank()?k.defaultLabel:stats.label;
            k.health=stats==null?k.defaultHealth:stats.health;k.damage=stats==null?k.defaultDamage:stats.damage;
            k.speed=stats==null?k.defaultSpeed:stats.speed;k.reward=stats==null?k.defaultReward:stats.reward;
        }
    }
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
