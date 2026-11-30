package dev.gungang.acoustics.server;

import java.util.*;

/** Fixed per-human round budget. Boss counts are global, boss health scales with the starting roster. */
public final class BaseDefenseRoster {
    public enum Kind {
        ZOMBIE("일반 좀비",70,16,5,.23),
        SKELETON("불화살 스켈레톤",70,9,8,.23),
        SLIME("슬라임",60,32,0,.23),
        CREEPER("번개 크리퍼",70,88,22,.23),
        PHANTOM("팬텀",55,22,15,.32),
        MEGA("메가 좀비",512,52,125,.20),
        INVISIBLE("투명 좀비",70,16,5,.23),
        RIDER("기수 좀비",135,24,20,.36),
        MAGMA("마그마 메가 좀비",768,64,250,.20),
        PLAIN_SKELETON("일반 스켈레톤",70,9,6,.23),
        PLAIN_CREEPER("일반 크리퍼",70,44,12,.23);
        /** Current values (base-defense.json enemies.kinds, see configure) and the built-in defaults. */
        public String label;public double health,damage,speed;public int reward;
        final String defaultLabel;final double defaultHealth,defaultDamage,defaultSpeed;final int defaultReward;
        Kind(String label,double health,double damage,int reward,double speed){
            this.label=defaultLabel=label;this.health=defaultHealth=health;this.damage=defaultDamage=damage;this.reward=defaultReward=reward;this.speed=defaultSpeed=speed;
        }
        public boolean boss(){return this==MEGA||this==MAGMA;}
        /** Bow users: the plain skeleton, and the fire-arrow skeleton whose hits also burn. */
        public boolean archer(){return this==SKELETON||this==PLAIN_SKELETON;}
        /** Exploders: the plain creeper, and the charged (lightning) creeper. */
        public boolean creeper(){return this==CREEPER||this==PLAIN_CREEPER;}
    }
    /**
     * The built-in table, round 1-32: kind and count pairs per player (boss kinds: per match).
     * base-defense.json "rounds" replaces it (configure).
     */
    private static final Object[][] DEFAULT_TABLE={
        {"ZOMBIE",16},
        {"ZOMBIE",24},
        {"ZOMBIE",16,"PLAIN_SKELETON",8},
        {"ZOMBIE",8,"PLAIN_SKELETON",16},
        {"ZOMBIE",16,"SLIME",4},
        {"ZOMBIE",8,"PLAIN_SKELETON",8,"SLIME",3},
        {"ZOMBIE",12,"PLAIN_SKELETON",12,"SLIME",2},
        {"ZOMBIE",16,"SLIME",9},
        {"ZOMBIE",12,"PLAIN_SKELETON",12,"SLIME",4},
        {"ZOMBIE",12,"PLAIN_SKELETON",12,"PLAIN_CREEPER",8},
        {"PLAIN_SKELETON",20,"PHANTOM",8},
        {"ZOMBIE",8,"PLAIN_SKELETON",8,"PLAIN_CREEPER",8,"PHANTOM",4},
        {"ZOMBIE",8,"PLAIN_SKELETON",12,"PLAIN_CREEPER",16},
        {"PLAIN_SKELETON",42},
        {"ZOMBIE",20,"PLAIN_SKELETON",16,"SLIME",6,"PLAIN_CREEPER",6,"PHANTOM",4},
        {"MEGA",1,"ZOMBIE",20,"PHANTOM",4},
        {"ZOMBIE",12,"PLAIN_SKELETON",12,"SLIME",10,"PLAIN_CREEPER",10,"PHANTOM",4},
        {"SLIME",20,"PHANTOM",12},
        {"ZOMBIE",20,"INVISIBLE",4,"PLAIN_SKELETON",12,"SLIME",6,"PLAIN_CREEPER",6},
        {"PLAIN_SKELETON",20,"SLIME",12,"PLAIN_CREEPER",12},
        {"ZOMBIE",42,"INVISIBLE",4,"RIDER",6},
        {"INVISIBLE",4,"PLAIN_SKELETON",28,"PLAIN_CREEPER",8,"PHANTOM",12},
        {"RIDER",7,"PLAIN_SKELETON",21,"PHANTOM",7},
        {"PHANTOM",55,"INVISIBLE",1},
        {"ZOMBIE",20,"PLAIN_SKELETON",20,"PLAIN_CREEPER",9,"CREEPER",3},
        {"SLIME",20,"PLAIN_CREEPER",8,"CREEPER",4},
        {"RIDER",25,"INVISIBLE",5,"PLAIN_SKELETON",12},
        {"ZOMBIE",32,"PLAIN_SKELETON",32,"SLIME",8,"PLAIN_CREEPER",14,"PHANTOM",8},
        {"PLAIN_SKELETON",32,"SKELETON",24},
        {"ZOMBIE",32,"PLAIN_SKELETON",16,"SKELETON",16,"SLIME",4,"PLAIN_CREEPER",8,"CREEPER",4,"PHANTOM",8},
        {"ZOMBIE",24,"INVISIBLE",8,"PLAIN_SKELETON",16,"SKELETON",16,"SLIME",6,"PLAIN_CREEPER",6,"CREEPER",6,"PHANTOM",12},
        {"MEGA",2,"RIDER",12,"SKELETON",12,"PHANTOM",8}
    };
    private static int[][] ROUNDS=table(defaultRounds());
    /** The default rounds as base-defense.json writes them: one map of kind -> count per round. */
    static List<Map<String,Integer>> defaultRounds(){
        var list=new ArrayList<Map<String,Integer>>();
        for(var row:DEFAULT_TABLE){var m=new LinkedHashMap<String,Integer>();for(int i=0;i<row.length;i+=2)m.put((String)row[i],(Integer)row[i+1]);list.add(m);}
        return list;
    }
    private static int[][] table(List<Map<String,Integer>> rounds){
        var rows=new int[BaseDefenseMatch.WAVES][Kind.values().length];
        for(int i=0;i<BaseDefenseMatch.WAVES;i++)for(var entry:rounds.get(i).entrySet())rows[i][Kind.valueOf(entry.getKey()).ordinal()]=entry.getValue();
        return rows;
    }
    /** Applies a validated config: the rounds table and every kind's stats (kinds it leaves out keep their defaults). */
    static void configure(BaseDefenseConfig config){
        ROUNDS=table(config.rounds);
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
        for(int wave=1;wave<=BaseDefenseMatch.WAVES;wave++){var counts=new EnumMap<Kind,Long>(Kind.class);for(var kind:round(wave,players))counts.merge(kind,1L,Long::sum);result.add(counts);}
        return result;
    }
    private BaseDefenseRoster(){}
}
