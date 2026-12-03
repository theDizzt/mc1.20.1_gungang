package dev.gungang.acoustics.server;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Identity and career of the {@link #PROFILES} bot profiles, independent of human XP and contribution rewards. Up to
 * {@code BotManager.MAX} of them are in a lobby at once. Each profile has a fixed UUID, so renaming keeps its record,
 * and a 4-digit tag like a player's ({@link PlayerTag}), handed out once. Profile 1 keeps the original single-bot UUID;
 * a pre-multi-bot file holding one profile is read as profile 1, and missing profiles start from defaults.
 */
public final class BotDatabase {
    public static final String DEFAULT_SKIN="minecraft:textures/entity/player/wide/steve.png";
    public static final int PROFILES=12;
    private static final UUID[] IDS={UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c016"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c017"),
            UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c018"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c019"),
            UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01a"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01b"),
            UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01c"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01d"),
            UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01e"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c01f"),
            UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c020"),UUID.fromString("87feab0f-4160-4ec8-a993-bcf41039c021")};
    public static UUID id(int slot){return IDS[slot];}
    /** Slot index (0-based) of a bot UUID, or -1 for anyone else. */
    public static int slot(UUID id){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(id))return i;return -1;}
    static int slot(String id){try{return slot(UUID.fromString(id));}catch(IllegalArgumentException notUuid){return -1;}}
    public record Profile(String name,String skin,PlayerRecord statistics) {
        public Profile {
            if(name==null||name.isBlank()||name.length()>24||name.chars().anyMatch(c->Character.isISOControl(c)||c=='§'))
                throw new IllegalArgumentException("봇 이름은 제어 문자 없이 1~24자로 입력하세요.");
            if(skin==null||skin.length()>200||!(skin.matches("[a-z0-9_.-]+:textures/[a-z0-9_./-]+\\.png")||BotSkinFiles.valid(skin))||skin.contains(".."))
                throw new IllegalArgumentException("스킨은 namespace:textures/...png 또는 file:이름.png 형식으로 입력하세요.");
            if(statistics==null||BotDatabase.slot(statistics.id())<0)throw new IllegalArgumentException("Invalid bot statistics");
            statistics=statistics.named(name);
        }
        /** Shown as-is, like a player name; bots are told apart by their profile skin, not a name prefix. */
        public String displayName(){return name;}
        public Profile named(String value){return new Profile(value,skin,statistics);}
        public Profile skinned(String value){return new Profile(name,value,statistics);}
        /** The 4-digit tag ("0427", no '#'). */
        public String tag(){return statistics.tag();}
        int slot(){return BotDatabase.slot(statistics.id());}
    }
    public static Profile defaults(){return defaults(0);}
    public static Profile defaults(int slot){
        String name=slot==0?"Rookie":"Rookie "+(slot+1);
        return new Profile(name,DEFAULT_SKIN,PlayerRecord.empty(IDS[slot].toString(),name));
    }
    private record Data(List<Profile> bots) { }
    private final Path file;
    private final Profile[] profiles=new Profile[PROFILES];
    /** The file's modification time and size after the last load or write; anything else means a hand edit. */
    private record Stamp(long modified,long size){}
    private Stamp known;
    private Stamp stamp(){
        try{return Files.exists(file)?new Stamp(Files.getLastModifiedTime(file).toMillis(),Files.size(file)):null;}
        catch(IOException e){return null;}
    }
    public BotDatabase(Path file)throws IOException{
        this.file=file;
        for(int i=0;i<PROFILES;i++)profiles[i]=defaults(i);
        if(!Files.exists(file)){tag();write(profiles);return;}
        load();
    }
    /**
     * A file edited by hand since the last load or write is read again before saving, so a match result updates only
     * the bots that played and never puts back the values the edit replaced. An unreadable edit is kept as it is.
     */
    private void reloadIfEdited()throws IOException{
        var now=stamp();if(now==null||now.equals(known))return;
        var before=profiles.clone();
        try{for(int i=0;i<PROFILES;i++)profiles[i]=defaults(i);load();
            com.mojang.logging.LogUtils.getLogger().info("[GunGang] Reloaded hand-edited {}",file);}
        catch(IOException|RuntimeException error){
            System.arraycopy(before,0,profiles,0,PROFILES);
            throw new IOException(file+" was edited but cannot be read; not overwriting it: "+error.getMessage(),error);
        }
    }
    private void load()throws IOException{
        if(Files.size(file)>65536)throw new IOException("bot-db.json is too large");
        var root=com.google.gson.JsonParser.parseString(Files.readString(file));
        if(!root.isJsonObject())throw new IOException("Invalid bot-db.json");
        var object=root.getAsJsonObject();
        List<Profile> stored;
        boolean redundant=false;
        if(object.has("bots")&&object.get("bots").isJsonArray())for(var bot:object.getAsJsonArray("bots")){
            if(!(bot instanceof com.google.gson.JsonObject profile)||!(profile.get("statistics") instanceof com.google.gson.JsonObject statistics))continue;
            redundant|=UNSTORED.stream().anyMatch(statistics::has);
            // The record's name is not stored (it repeats the profile's); the record needs one to load.
            if(profile.get("name") instanceof com.google.gson.JsonPrimitive name)statistics.add("name",name);
        }
        if(object.has("bots"))stored=ServerFiles.GSON.fromJson(object,Data.class).bots();
        else if(object.has("name"))stored=List.of(ServerFiles.GSON.fromJson(object,Profile.class)); // single-bot format
        else throw new IOException("bot-db.json has no bot profiles");
        if(stored==null)throw new IOException("bot-db.json has no bot profiles");
        var seen=new HashSet<Integer>();
        for(var profile:stored){
            if(profile==null||!seen.add(profile.slot()))throw new IOException("Duplicate or empty bot profile in bot-db.json");
            profiles[profile.slot()]=profile;
        }
        // Older files hold fewer profiles, untagged ones or the fields no longer stored: store the filled-in set once.
        known=stamp();
        if(tag()||stored.size()<PROFILES||redundant)write(profiles);
    }
    /**
     * Player-record fields a bot profile does not store: the name repeats the profile's own (and is restored from it on
     * load), and bots have no nickname.
     */
    private static final List<String> UNSTORED=List.of("name","nickname");
    /** Gives every profile without a tag a free one; returns whether any changed. */
    private boolean tag(){
        var used=new HashSet<String>();for(var p:profiles)if(!p.tag().isEmpty())used.add(p.tag());
        boolean changed=false;
        for(int i=0;i<PROFILES;i++){
            if(!profiles[i].tag().isEmpty())continue;
            String value=PlayerTag.allocate(IDS[i],used);used.add(value);
            var p=profiles[i];profiles[i]=new Profile(p.name(),p.skin(),p.statistics().withTag(value));changed=true;
        }
        return changed;
    }
    public Profile profile(){return profiles[0];}
    public Profile profile(int slot){return profiles[slot];}
    /** Saves the profile into the slot its statistics id belongs to. */
    public void update(Profile value)throws IOException{
        reloadIfEdited();
        var next=profiles.clone();next[value.slot()]=value;
        write(next);
        profiles[value.slot()]=value;
    }
    private void write(Profile[] values)throws IOException{
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temp=file.resolveSibling(file.getFileName()+".tmp");
        var json=ServerFiles.GSON.toJsonTree(new Data(List.of(values))).getAsJsonObject();
        for(var bot:json.getAsJsonArray("bots"))UNSTORED.forEach(bot.getAsJsonObject().getAsJsonObject("statistics")::remove);
        Files.writeString(temp,ServerFiles.GSON.toJson(json));
        if(Files.exists(file))Files.copy(file,file.resolveSibling(file.getFileName()+".bak"),StandardCopyOption.REPLACE_EXISTING);
        try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
        known=stamp();
    }
    public void finish(MatchSnapshot match)throws IOException{finish(match,ExperienceRules.defaults());}
    /**
     * Adds the match to every bot that actually took part. Bots earn XP by the same rules as players (result plus
     * share of the team's contribution, counting the human teammates), kept here only: it never enters player-db.json
     * and players' own rewards are computed without bot rows.
     */
    public void finish(MatchSnapshot match,ExperienceRules rules)throws IOException{finish(match,rules,null);}
    /** {@code fixed}: experience already earned per participant id (기지방어 waves), used instead of the formula. */
    public void finish(MatchSnapshot match,ExperienceRules rules,Map<String,Integer> fixed)throws IOException{
        reloadIfEdited(); // results add onto the edited records, not the ones loaded at startup
        var eligible=match.players().stream().filter(r->Set.of("ALPHA","BRAVO").contains(r.team())&&(r.playSeconds()>0||r.kills()>0||r.deaths()>0||r.damage()>0)).toList();
        Map<String,Double> totals=new HashMap<>();
        for(var r:eligible)totals.merge(r.team(),rules.contribution(r),Double::sum);
        boolean reward=Set.of("ALPHA","BRAVO","DRAW").contains(match.winner());
        for(var row:eligible){
            int slot=slot(row.id());if(slot<0)continue;
            boolean won=row.team().equals(match.winner());
            int xp=fixed!=null?fixed.getOrDefault(row.id(),0):reward?rules.reward(won,rules.contribution(row),totals.getOrDefault(row.team(),0d)):0;
            var profile=profiles[slot];
            // 기지방어 (fixed experience) keeps its kills and deaths out of the career totals, as for players.
            update(new Profile(profile.name(),profile.skin(),profile.statistics().match(fixed!=null?row.withoutKillsDeaths():row,xp,won)));
        }
    }
}
