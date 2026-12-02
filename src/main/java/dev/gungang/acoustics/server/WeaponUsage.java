package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.MinecraftServer;

/**
 * Seconds each player and bot spends with each primary and secondary weapon during one match (weapon changes at spawn,
 * 랜덤 무기 rotations, 기지방어 purchases). {@link MatchReport} saves them, and {@link MatchHistory} counts each player's
 * most-used weapons for the per-map weapon statistics and the player's most-picked weapons.
 */
final class WeaponUsage {
    private final Map<String,Map<String,Integer>> seconds=new LinkedHashMap<>(),secondary=new LinkedHashMap<>();

    /** One second of play: every ALPHA/BRAVO player's and active bot's current primary and secondary. */
    void sample(MinecraftServer server){
        for(var p:server.getPlayerList().getPlayers()){
            String team=LobbyManager.team(p.getUUID());
            if(team.equals("ALPHA")||team.equals("BRAVO")){
                add(p.getUUID().toString(),LobbyManager.primary(p.getUUID()));
                add(secondary,p.getUUID().toString(),LobbyManager.secondary(p.getUUID()));
            }
        }
        for(var id:BotManager.activeIds()){add(id.toString(),BotManager.primary(id));add(secondary,id.toString(),BotManager.secondary(id));}
    }
    void add(String id,String weapon){add(seconds,id,weapon);}
    void addSecondary(String id,String weapon){add(secondary,id,weapon);}
    private static void add(Map<String,Map<String,Integer>> into,String id,String weapon){
        if(weapon==null||weapon.isEmpty())return;
        into.computeIfAbsent(id.toLowerCase(Locale.ROOT),k->new LinkedHashMap<>()).merge(weapon,1,Integer::sum);
    }
    /** UUID (lower case) → primary weapon id → seconds held. */
    Map<String,Map<String,Integer>> seconds(){return Collections.unmodifiableMap(seconds);}
    /** UUID (lower case) → secondary weapon id → seconds held. */
    Map<String,Map<String,Integer>> secondarySeconds(){return Collections.unmodifiableMap(secondary);}

    /** The weapon held longest (the earlier one on a tie), "" when none. */
    static String main(Map<String,Integer> usage){
        String best="";int most=0;
        if(usage!=null)for(var e:usage.entrySet())if(e.getValue()>most){most=e.getValue();best=e.getKey();}
        return best;
    }
}
