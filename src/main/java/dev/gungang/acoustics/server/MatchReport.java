package dev.gungang.acoustics.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * One saved match result (config/gungang/result). Players are recorded by UUID only: names change, and readers
 * ({@link MatchHistory}) look up the current nickname. Files from before this format also carry a name column.
 */
public final class MatchReport {
    public static String time(int seconds) { return String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60); }
    /** Section of primary-weapon seconds per player, read back by {@link MatchHistory}. */
    static final String WEAPONS_HEADER="주무기 사용 | UUID | 무기 ID=초";
    /** Section of healing per player (players who healed only), read back by {@link MatchHistory}. */
    static final String HEAL_HEADER="힐량 | UUID | 힐량";
    /** Section of secondary-weapon seconds per player, like {@link #WEAPONS_HEADER}. */
    static final String SECONDARY_HEADER="보조무기 사용 | UUID | 무기 ID=초";
    public static Path save(Path directory, ArenaMap map, MatchSnapshot result, ZonedDateTime started, ZonedDateTime ended) throws IOException {
        return save(directory,map,result,started,ended,Map.of());
    }
    /** {@code weapons}: UUID (lower case) → primary weapon id → seconds held, from {@link WeaponUsage}. */
    public static Path save(Path directory, ArenaMap map, MatchSnapshot result, ZonedDateTime started, ZonedDateTime ended,Map<String,Map<String,Integer>> weapons) throws IOException {
        return save(directory,map,result,started,ended,weapons,Map.of());
    }
    /** {@code secondaries}: as {@code weapons}, for the secondary slot. */
    public static Path save(Path directory, ArenaMap map, MatchSnapshot result, ZonedDateTime started, ZonedDateTime ended,Map<String,Map<String,Integer>> weapons,
                            Map<String,Map<String,Integer>> secondaries) throws IOException {
        String header="GunGang match result\nDate / started: "+started+"\nEnded: "+ended+"\nMap: "+map.name()+" ("+map.id()+")\nDescription: "+map.description()+"\nDimension: "+map.dimension()+"\nMode: "+map.gameMode()+"\nTime limit: "+map.timeLimitSeconds()+" seconds\nPlay time: "+time(result.seconds())+"\nWinner: "+result.winner()+"\nScore ALPHA / BRAVO: "+result.alphaScore()+" / "+result.bravoScore()+"\n\nUUID | Team | K / D / A | Damage | Play time\n";
        var text=new StringBuilder(header);
        int modeEnd=text.indexOf("\nTime limit:");
        text.insert(modeEnd,"\nMatch mode: "+(result.point()==null?"CUSTOM":result.point().mode())
                +(result.defense()!=null?"\nWaves survived: "+result.alphaScore()+" / "+result.defense().waves():""));
        for(var r:result.players()) text.append(String.format(Locale.ROOT,"%s | %s | %d / %d / %d | %.1f | %s%n",r.id(),r.team(),r.kills(),r.deaths(),r.assists(),r.damage(),time(r.playSeconds())));
        if(map.freeForAll()!=null){text.append("\n개인전 순위 | UUID | 점수\n");int rank=0;for(var r:result.players())text.append(++rank).append(" | ").append(r.id()).append(" | ").append(r.score()).append("\n");}
        usage(text,WEAPONS_HEADER,result,weapons);
        usage(text,SECONDARY_HEADER,result,secondaries);
        var healed=new StringBuilder();
        for(var r:result.players())if(r.heal()>0)healed.append(String.format(Locale.ROOT,"%s | %.1f%n",r.id(),r.heal()));
        if(healed.length()>0)text.append("\n").append(HEAL_HEADER).append("\n").append(healed);
        Files.createDirectories(directory);
        Path file=directory.resolve(started.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))+"_"+map.id()+"_"+UUID.randomUUID()+".txt");
        Files.writeString(file,text,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
        return file;
    }
    private static void usage(StringBuilder text,String header,MatchSnapshot result,Map<String,Map<String,Integer>> weapons){
        var used=new StringBuilder();
        for(var r:result.players()){
            var usage=weapons.get(r.id().toLowerCase(Locale.ROOT));
            if(usage==null||usage.isEmpty())continue;
            var cells=new StringJoiner(", ");usage.forEach((id,seconds)->cells.add(id+"="+seconds));
            used.append(r.id()).append(" | ").append(cells).append("\n");
        }
        if(used.length()>0)text.append("\n").append(header).append("\n").append(used);
    }
    private MatchReport() {}
}
