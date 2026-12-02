package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.MinecraftServer;

/**
 * Seconds each player and bot spends with each primary weapon during one match (weapon changes at spawn, 랜덤 무기
 * rotations). {@link MatchReport} saves them, and {@link MatchHistory} counts each player's most-used primary for the
 * per-map weapon pick and win rates.
 */
final class WeaponUsage {
    private final Map<String,Map<String,Integer>> seconds=new LinkedHashMap<>();

    /** One second of play: every ALPHA/BRAVO player's and active bot's current primary. */
    void sample(MinecraftServer server){
        for(var p:server.getPlayerList().getPlayers()){
            String team=LobbyManager.team(p.getUUID());
            if(team.equals("ALPHA")||team.equals("BRAVO"))add(p.getUUID().toString(),LobbyManager.primary(p.getUUID()));
        }
        for(var id:BotManager.activeIds())add(id.toString(),BotManager.primary(id));
    }
    void add(String id,String weapon){
        if(weapon==null||weapon.isEmpty())return;
        seconds.computeIfAbsent(id.toLowerCase(Locale.ROOT),k->new LinkedHashMap<>()).merge(weapon,1,Integer::sum);
    }
    /** UUID (lower case) → weapon id → seconds held. */
    Map<String,Map<String,Integer>> seconds(){return Collections.unmodifiableMap(seconds);}

    /** The weapon held longest (the earlier one on a tie), "" when none. */
    static String main(Map<String,Integer> usage){
        String best="";int most=0;
        if(usage!=null)for(var e:usage.entrySet())if(e.getValue()>most){most=e.getValue();best=e.getKey();}
        return best;
    }
}
