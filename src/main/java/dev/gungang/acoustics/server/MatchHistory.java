package dev.gungang.acoustics.server;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/**
 * Saved match results (config/gungang/result/*.txt, written by {@link MatchReport}) for the stats screen's match
 * history. Matches are numbered from 1 in start-time order; the file names begin with the start time, so that is
 * their name order. Parsed files are cached by name: results are only ever added.
 */
public final class MatchHistory {
    /**
     * One player's row. {@code name} is the name written in the file (older results only, "" otherwise) until
     * {@link #named} replaces it with the current nickname and 4-digit tag looked up by UUID.
     */
    public record Player(String name,String tag,String id,String team,int kills,int deaths,int assists,double damage,int seconds,int score,double heal) {
        Player named(String value,String newTag){return new Player(value,newTag,id,team,kills,deaths,assists,damage,seconds,score,heal);}
        Player scored(int value){return new Player(name,tag,id,team,kills,deaths,assists,damage,seconds,value,heal);}
        Player healed(double value){return new Player(name,tag,id,team,kills,deaths,assists,damage,seconds,score,value);}
    }
    /**
     * {@code weapons} / {@code secondaries}: player UUID (lower case) → the primary / secondary weapon id held longest;
     * empty in older results.
     */
    public record Match(int number,String started,String map,String mode,String winner,int alpha,int bravo,int seconds,List<Player> players,
                        Map<String,String> weapons,Map<String,String> secondaries) {
        public Match(int number,String started,String map,String mode,String winner,int alpha,int bravo,int seconds,List<Player> players,Map<String,String> weapons){
            this(number,started,map,mode,winner,alpha,bravo,seconds,players,weapons,Map.of());
        }
    }
    /** One list row; {@code team} and the K/D/A are the viewed player's, team empty when they did not play. */
    public record Summary(int number,String started,String map,String mode,String winner,int alpha,int bravo,int seconds,int players,
                          String team,int kills,int deaths,int assists) {}
    /** One primary weapon on one map: how many player-matches had it as their main weapon, and how many of those won. */
    public record WeaponRow(String id,String name,int picks,int wins) {}
    /** One map ("" = every map): matches with weapon data, the player-matches among them, and the weapons, most picked first. */
    public record MapWeapons(String map,int matches,int entries,List<WeaponRow> weapons) {}
    /** Server → client: the list ({@code match} null), one match's detail, or the per-map weapon statistics. */
    public record View(String target,List<Summary> matches,Match match,List<MapWeapons> weapons) {
        View(String target,List<Summary> matches,Match match){this(target,matches,match,null);}
    }
    record Parsed(String started,String map,String mode,String winner,int alpha,int bravo,int seconds,List<Player> players,Map<String,String> weapons,Map<String,String> secondaries) {}
    private static final com.google.gson.Gson GSON=new com.google.gson.Gson();
    private static final Map<String,Parsed> CACHE=new HashMap<>();
    /** Keeps the list packet under the client-bound payload limit; the oldest rows go first. */
    private static final int MAX_BYTES=900_000;

    private static Path directory(){return ServerFiles.root().resolve("result");}
    private static synchronized List<Match> all(){
        var names=new ArrayList<String>();
        try(var files=Files.list(directory())){files.map(p->p.getFileName().toString()).filter(n->n.endsWith(".txt")).forEach(names::add);}
        catch(Exception e){return List.of();}
        Collections.sort(names);
        CACHE.keySet().retainAll(new HashSet<>(names));
        var result=new ArrayList<Match>();
        for(var name:names){
            var parsed=CACHE.get(name);
            if(parsed==null){
                try{parsed=parse(Files.readAllLines(directory().resolve(name),StandardCharsets.UTF_8));}
                catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("[GunGang] Unreadable match result {}: {}",name,e.getMessage());continue;}
                CACHE.put(name,parsed);
            }
            result.add(new Match(result.size()+1,parsed.started,parsed.map,parsed.mode,parsed.winner,parsed.alpha,parsed.bravo,parsed.seconds,parsed.players,parsed.weapons,parsed.secondaries));
        }
        return result;
    }
    static Parsed parse(List<String> lines){
        String started="",map="",mode="CUSTOM",winner="";int alpha=0,bravo=0,seconds=0;
        var players=new ArrayList<Player>();var scores=new HashMap<String,Integer>();var weapons=new LinkedHashMap<String,String>();var secondaries=new LinkedHashMap<String,String>();var heals=new HashMap<String,Double>();
        int section=0;
        for(var line:lines){
            // "Player | UUID | ..." before players were recorded by UUID only, "UUID | Team | ..." since.
            if(line.startsWith("Player | UUID")||line.startsWith("UUID | Team")){section=1;continue;}
            if(line.startsWith("개인전 순위")){section=2;continue;}
            if(line.startsWith(MatchReport.WEAPONS_HEADER)){section=3;continue;}
            if(line.startsWith(MatchReport.HEAL_HEADER)){section=4;continue;}
            if(line.startsWith(MatchReport.SECONDARY_HEADER)){section=5;continue;}
            if(section==0){
                int colon=line.indexOf(": ");if(colon<0)continue;
                String key=line.substring(0,colon),value=line.substring(colon+2).trim();
                switch(key){
                    case "Date / started" -> started=date(value);
                    case "Map" -> map=value.replaceFirst("\\s*\\([^()]*\\)$","");
                    case "Match mode" -> mode=value;
                    case "Winner" -> winner=value;
                    case "Play time" -> seconds=time(value);
                    case "Score ALPHA / BRAVO" -> {var parts=value.split("/");if(parts.length==2){alpha=number(parts[0]);bravo=number(parts[1]);}}
                    default -> {}
                }
                continue;
            }
            var cells=line.split(" \\| ");
            if(section==1&&(cells.length==6||cells.length==5)){
                int o=cells.length-5; // 1 when the row starts with a name
                var kda=cells[o+2].split("/");
                if(kda.length!=3)continue;
                double damage;try{damage=Double.parseDouble(cells[o+3].trim());}catch(NumberFormatException e){damage=0;}
                players.add(new Player(o==1?cells[0]:"","",cells[o].trim(),cells[o+1].trim(),number(kda[0]),number(kda[1]),number(kda[2]),damage,time(cells[o+4].trim()),0,0));
            }else if(section==2&&cells.length==3)scores.put(cells[1].trim(),number(cells[2]));
            else if((section==3||section==5)&&cells.length==2){
                var usage=new LinkedHashMap<String,Integer>();
                for(var cell:cells[1].split(",")){int eq=cell.lastIndexOf('=');if(eq>0)usage.put(cell.substring(0,eq).trim(),number(cell.substring(eq+1)));}
                String main=WeaponUsage.main(usage);
                if(!main.isEmpty())(section==3?weapons:secondaries).put(cells[0].trim().toLowerCase(Locale.ROOT),main);
            }else if(section==4&&cells.length==2){
                try{heals.put(cells[0].trim().toLowerCase(Locale.ROOT),Double.parseDouble(cells[1].trim()));}catch(NumberFormatException ignored){}
            }
        }
        // The ranking names each player by UUID (or by name in older files).
        if(!scores.isEmpty())players.replaceAll(p->p.scored(scores.getOrDefault(p.id(),scores.getOrDefault(p.name(),0))));
        if(!heals.isEmpty())players.replaceAll(p->p.healed(heals.getOrDefault(p.id().toLowerCase(Locale.ROOT),0d)));
        return new Parsed(started,map,mode,winner,alpha,bravo,seconds,List.copyOf(players),Map.copyOf(weapons),Map.copyOf(secondaries));
    }
    /** "2026-11-13T23:35:02.16+09:00[Asia/Seoul]" → "2026-11-13 23:35". */
    private static String date(String value){
        return value.length()>=16&&value.charAt(10)=='T'?value.substring(0,10)+" "+value.substring(11,16):value;
    }
    private static int time(String value){
        var parts=value.split(":");
        return parts.length==2?number(parts[0])*60+number(parts[1]):0;
    }
    private static int number(String value){try{return Integer.parseInt(value.trim());}catch(NumberFormatException e){return 0;}}

    /** Lobby action {@code matchHistory}: empty value → the list, a number → that match, {@code weapons} → weapon statistics. */
    public static void request(ServerPlayer viewer,String value,String target){
        var matches=all();
        if(value.equals("weapons")){
            GungangNetwork.send(viewer,new GungangNetwork.MatchHistoryView(GSON.toJson(new View(target,null,null,weaponStats(matches,weaponNames())))));
            return;
        }
        if(value.isEmpty()){
            var rows=new ArrayList<Summary>(matches.size());
            for(var m:matches){
                var mine=m.players().stream().filter(p->p.id().equalsIgnoreCase(target)).findFirst().orElse(null);
                rows.add(new Summary(m.number(),m.started(),m.map(),m.mode(),m.winner(),m.alpha(),m.bravo(),m.seconds(),m.players().size(),
                        mine==null?"":mine.team(),mine==null?0:mine.kills(),mine==null?0:mine.deaths(),mine==null?0:mine.assists()));
            }
            String json=GSON.toJson(new View(target,rows,null));
            while(json.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES&&rows.size()>1){
                rows.subList(0,Math.max(1,rows.size()/10)).clear();
                json=GSON.toJson(new View(target,rows,null));
            }
            GungangNetwork.send(viewer,new GungangNetwork.MatchHistoryView(json));
            return;
        }
        int number;try{number=Integer.parseInt(value);}catch(NumberFormatException e){return;}
        if(number<1||number>matches.size())return;
        GungangNetwork.send(viewer,new GungangNetwork.MatchHistoryView(GSON.toJson(new View(target,null,named(matches.get(number-1))))));
    }
    /**
     * Per-map primary weapon statistics, every map first. Each player in a finished match with weapon data counts once,
     * for the primary they held longest: pick rate = picks / player-matches on the map, win rate = wins / picks (a draw
     * is not a win). Stopped matches and the modes without loadouts (기지방어, 숨바꼭질) are left out.
     */
    static List<MapWeapons> weaponStats(List<Match> matches,Map<String,String> names){
        record Tally(int[] counts,Map<String,int[]> weapons){Tally(){this(new int[2],new HashMap<>());}}
        var maps=new HashMap<String,Tally>();var every=new Tally();
        for(var m:matches){
            if(m.weapons()==null||m.weapons().isEmpty()||m.winner().equals("ABORTED")||m.mode().equals("BASE_DEFENSE")||m.mode().equals("PROP_HUNT"))continue;
            var map=maps.computeIfAbsent(m.map(),k->new Tally());
            boolean counted=false;
            for(var p:m.players()){
                String weapon=m.weapons().get(p.id().toLowerCase(Locale.ROOT));
                if(weapon==null)continue;
                counted=true;
                // Free-for-all rows carry the player UUID as both team and winner.
                int win=!m.winner().isEmpty()&&p.team().equals(m.winner())?1:0;
                for(var t:List.of(map,every)){
                    t.counts()[1]++;
                    var row=t.weapons().computeIfAbsent(weapon,k->new int[2]);row[0]++;row[1]+=win;
                }
            }
            if(counted){map.counts()[0]++;every.counts()[0]++;}
        }
        maps.values().removeIf(t->t.counts()[0]==0);
        var ordered=new ArrayList<Map.Entry<String,Tally>>();ordered.add(Map.entry("",every));
        maps.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(ordered::add);
        var result=new ArrayList<MapWeapons>();
        for(var e:ordered){
            var t=e.getValue();
            var rows=new ArrayList<WeaponRow>();
            t.weapons().forEach((id,c)->rows.add(new WeaponRow(id,names.getOrDefault(id,id),c[0],c[1])));
            rows.sort(Comparator.comparingInt(WeaponRow::picks).reversed().thenComparing(Comparator.comparingInt(WeaponRow::wins).reversed()).thenComparing(WeaponRow::name));
            result.add(new MapWeapons(e.getKey(),t.counts()[0],t.counts()[1],List.copyOf(rows)));
        }
        return result;
    }
    /** One mode group's totals for a player: matches, wins, K/D/A, damage, healing; {@code bestRound} for 기지방어. */
    public record ModeStats(int matches,int wins,int kills,int deaths,int assists,double damage,double heal,int bestRound) {}
    public record WeaponCount(String id,String name,int picks) {}
    /** A map's most-picked weapon: picked in {@code picks} of the player's {@code matches} there with weapon data. */
    public record MapPick(String map,String id,String name,int picks,int matches) {}
    /** Matches with weapon data, the top five weapons, and each map's top weapon (most played maps first). */
    public record WeaponPicks(int matches,List<WeaponCount> top,List<MapPick> maps) {}
    /** The stats screen's record from the saved results: every match, 일반, 숨바꼭질, 기지방어, and weapon picks. */
    public record PlayerDetail(ModeStats all,ModeStats normal,ModeStats propHunt,ModeStats defense,WeaponPicks primary,WeaponPicks secondary) {}
    /** Mode group of a saved match: 숨바꼭질, 기지방어, or 일반 (every other mode). */
    static String group(String mode){return mode.equals("PROP_HUNT")||mode.equals("BASE_DEFENSE")?mode:"NORMAL";}

    /** {@link #detail(List,String,Map)} over every saved result, weapon names from the catalog. */
    public static PlayerDetail detail(String id){return detail(all(),id,weaponNames());}
    /** One player's stats from saved matches (stopped matches excluded); a win is their team (or, 개인전, they) winning. */
    static PlayerDetail detail(List<Match> matches,String id,Map<String,String> names){
        final class Tally{int matches,wins,kills,deaths,assists,best;double damage,heal;
            void add(Match m,Player p){
                matches++;if(!m.winner().isEmpty()&&p.team().equals(m.winner()))wins++;
                kills+=p.kills();deaths+=p.deaths();assists+=p.assists();damage+=p.damage();heal+=p.heal();
                if(m.mode().equals("BASE_DEFENSE"))best=Math.max(best,m.alpha());
            }
            ModeStats stats(){return new ModeStats(matches,wins,kills,deaths,assists,damage,heal,best);}
        }
        var all=new Tally();var groups=Map.of("NORMAL",new Tally(),"PROP_HUNT",new Tally(),"BASE_DEFENSE",new Tally());
        var primary=new LinkedHashMap<String,Map<String,Integer>>();var secondary=new LinkedHashMap<String,Map<String,Integer>>();
        String key=id.toLowerCase(Locale.ROOT);
        for(var m:matches){
            if(m.winner().equals("ABORTED"))continue;
            var p=m.players().stream().filter(row->row.id().equalsIgnoreCase(id)).findFirst().orElse(null);
            if(p==null)continue;
            all.add(m,p);groups.get(group(m.mode())).add(m,p);
            String w=m.weapons()==null?null:m.weapons().get(key);
            if(w!=null)primary.computeIfAbsent(m.map(),k->new LinkedHashMap<>()).merge(w,1,Integer::sum);
            String s=m.secondaries()==null?null:m.secondaries().get(key);
            if(s!=null)secondary.computeIfAbsent(m.map(),k->new LinkedHashMap<>()).merge(s,1,Integer::sum);
        }
        return new PlayerDetail(all.stats(),groups.get("NORMAL").stats(),groups.get("PROP_HUNT").stats(),groups.get("BASE_DEFENSE").stats(),
                picks(primary,names),picks(secondary,names));
    }
    private static WeaponPicks picks(Map<String,Map<String,Integer>> byMap,Map<String,String> names){
        var totals=new HashMap<String,Integer>();int matches=0;
        var maps=new ArrayList<MapPick>();
        for(var e:byMap.entrySet()){
            int onMap=0;String best=null;int most=0;
            for(var w:e.getValue().entrySet()){
                totals.merge(w.getKey(),w.getValue(),Integer::sum);onMap+=w.getValue();
                if(w.getValue()>most){most=w.getValue();best=w.getKey();}
            }
            matches+=onMap;
            if(best!=null)maps.add(new MapPick(e.getKey(),best,names.getOrDefault(best,best),most,onMap));
        }
        maps.sort(Comparator.comparingInt(MapPick::matches).reversed().thenComparing(MapPick::map));
        var top=totals.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(5).map(e->new WeaponCount(e.getKey(),names.getOrDefault(e.getKey(),e.getKey()),e.getValue())).toList();
        return new WeaponPicks(matches,top,List.copyOf(maps));
    }
    /** Weapon id → display name from the weapon catalog (primary and secondary: 근접전 uses some secondaries as primaries). */
    private static Map<String,String> weaponNames(){
        var names=new HashMap<String,String>();
        try{
            var all=Loadouts.load();
            for(var w:all.secondary())names.put(w.id(),w.name());
            for(var w:all.primary())names.put(w.id(),w.name());
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("[GunGang] Weapon names unavailable for statistics: {}",e.getMessage());}
        return names;
    }
    /**
     * The match with each player's current nickname and tag, looked up by UUID: the player DB, then the bot profiles.
     * Someone in neither keeps the name the file recorded, or a short UUID when it recorded none.
     */
    private static Match named(Match m){
        var records=ProgressionService.records();
        var players=new ArrayList<Player>(m.players().size());
        for(var p:m.players()){
            int bot=BotDatabase.slot(p.id());
            var record=records.get(p.id().toLowerCase(Locale.ROOT));
            if(bot>=0)players.add(p.named(BotManager.name(bot),BotManager.tag(bot)));
            else if(record!=null)players.add(p.named(record.displayName(),record.tag()));
            else players.add(p.named(p.name().isEmpty()?p.id().substring(0,Math.min(8,p.id().length())):p.name(),""));
        }
        return new Match(m.number(),m.started(),m.map(),m.mode(),m.winner(),m.alpha(),m.bravo(),m.seconds(),List.copyOf(players),m.weapons(),m.secondaries());
    }
    private MatchHistory() {}
}
