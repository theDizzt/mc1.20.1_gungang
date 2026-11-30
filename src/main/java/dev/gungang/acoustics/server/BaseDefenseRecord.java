package dev.gungang.acoustics.server;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** PVE-only accounting, independent of PvP scores. Counters reflect completed actions. */
public final class BaseDefenseRecord {
    private static final class Player {
        String name;
        final Map<String,Long> counters=new TreeMap<>();
    }
    private final String started=Instant.now().toString();
    private final Map<UUID,Player> players=new LinkedHashMap<>();
    private final Map<Integer,Map<String,Long>> waves=new TreeMap<>();
    private boolean saved;
    public void add(ServerPlayer p){add(p.getUUID(),p.getGameProfile().getName());}
    /** A participant by id and name (a defending AI bot has no ServerPlayer). */
    public void add(UUID id,String name){players.computeIfAbsent(id,key->new Player()).name=name;}
    public void count(UUID id,int wave,String key,long amount){
        if(amount==0)return;
        if(id!=null){var p=players.get(id);if(p==null)return;p.counters.merge(key,amount,Long::sum);}
        waves.computeIfAbsent(wave,n->new TreeMap<>()).merge(key,amount,Long::sum);
    }
    public long counter(UUID id,String key){var p=players.get(id);return p==null?0:p.counters.getOrDefault(key,0L);}
    public String name(UUID id){var p=players.get(id);return p==null||p.name==null?"?":p.name;}
    public String summary(UUID id,long balance){
        var p=players.get(id);if(p==null)return "기지방어 참가 기록이 없습니다.";
        var c=p.counters;
        return "기지방어 전적 · 처치 "+c.getOrDefault("kills",0L)+" · 사망 "+c.getOrDefault("deaths",0L)
            +" · 수입 $"+(c.getOrDefault("killIncome",0L)+c.getOrDefault("teamIncome",0L))
            +" · 지출 $"+c.getOrDefault("spent",0L)+" · 팀 자금 $"+balance
            +" · 설치 "+c.getOrDefault("placements",0L)+" · 운반 "+c.getOrDefault("deliveries",0L)
            +" · 수리 "+(c.getOrDefault("repairMilliHealth",0L)/1000.0);
    }
    public void save(UUID session,String map,String outcome,int wave,int health,int seconds,long teamMoney,BaseDefenseConfig config,BaseDefensePlan plan){
        if(saved)return;
        var result=new LinkedHashMap<String,Object>();
        result.put("schemaVersion",2);result.put("rosterVersion",1);result.put("rosterPlayers",players.size());result.put("roundRosters",BaseDefenseRoster.snapshot(players.size()));
        result.put("session",session);result.put("map",map);result.put("started",started);result.put("ended",Instant.now().toString());
        result.put("outcome",outcome);result.put("reachedWave",wave);result.put("baseHealth",health);result.put("runningSeconds",seconds);
        result.put("players",players);result.put("teamMoney",teamMoney);result.put("waves",waves);result.put("config",config);result.put("plan",plan);
        try{
            Path dir=ServerFiles.root().resolve("result/base-defense");Files.createDirectories(dir);
            Path file=dir.resolve(session+".json"),temp=dir.resolve(session+".tmp");
            Files.writeString(temp,ServerFiles.GSON.toJson(result),StandardCharsets.UTF_8);
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file);}
            saved=true;com.mojang.logging.LogUtils.getLogger().info("[GunGang] PVE result saved: {}",file.toAbsolutePath());
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().error("[GunGang] Could not save PVE result",e);}
    }
}
