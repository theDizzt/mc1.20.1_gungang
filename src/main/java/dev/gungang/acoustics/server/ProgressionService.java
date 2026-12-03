package dev.gungang.acoustics.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.gungang.acoustics.GungangAcoustics;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class ProgressionService {
    private static PlayerDatabase database;
    private static XpTable table=XpTable.defaults();
    private static final Set<String> FIELDS=Set.of("xp","matches","wins","kills","deaths","damage","heal","playSeconds");
    /** Opens player-db.json on its own so a broken weapon/map/xp config cannot leave every player without records. */
    public static void open() throws java.io.IOException {
        if(database==null)database=PlayerDatabase.background(ServerFiles.root().resolve("player-db.json"));
    }
    public static void configure(MinecraftServer server) throws java.io.IOException {
        open();
        Path file=ServerFiles.root().resolve("xp.json");ConfigLayout.writeNew(file,ServerFiles.GSON.toJson(XpTable.defaults()));
        if(Files.size(file)>65536)throw new java.io.IOException("xp.json is too large");
        XpTable candidate=ServerFiles.GSON.fromJson(Files.readString(file),XpTable.class);
        if(candidate==null)throw new java.io.IOException("Empty xp.json");
        table=candidate;
        for(var p:server.getPlayerList().getPlayers())sync(p);
        broadcastLevels(server);
    }
    public static void sync(ServerPlayer player) {
        if(database==null)return;
        var record=database.get(player.getUUID().toString(),player.getGameProfile().getName());
        GungangNetwork.send(player,new GungangNetwork.Progression(ServerFiles.GSON.toJson(table.progress(record.experience()))));
    }
    /** Level for any XP total under the server's table (bots use it for their own career XP). */
    static XpTable.Progress progress(long experience) {return table.progress(experience);}
    /** Every online player's level and every bot's, for the Tab player list and the in-match stats tables. */
    static void broadcastLevels(MinecraftServer server) {
        if(database==null||server==null)return;
        Map<String,Integer> levels=new HashMap<>();
        for(var p:server.getPlayerList().getPlayers())levels.put(p.getUUID().toString(),table.progress(record(p).experience()).level());
        for(int slot=0;slot<BotManager.PROFILES;slot++){var id=BotDatabase.id(slot);levels.put(id.toString(),table.progress(BotManager.experience(id)).level());}
        String json=ServerFiles.GSON.toJson(levels);
        for(var p:server.getPlayerList().getPlayers())GungangNetwork.send(p,new GungangNetwork.Levels(json));
    }
    /** Every stored player record by lower-case UUID (empty when the DB is unavailable): names for saved match results. */
    static Map<String,PlayerRecord> records() {
        if(database==null)return Map.of();
        var map=new HashMap<String,PlayerRecord>();for(var r:database.all())map.put(r.id().toLowerCase(Locale.ROOT),r);
        return map;
    }
    static PlayerRecord record(ServerPlayer player) {
        if(database==null)throw new IllegalStateException("플레이어 DB가 로드되지 않았습니다.");
        return database.get(player.getUUID().toString(),player.getGameProfile().getName());
    }
    static void store(PlayerRecord record) throws java.io.IOException {
        if(database==null)throw new IllegalStateException("플레이어 DB가 로드되지 않았습니다.");
        database.update(record);
    }
    /** Preset applied at match start, or null when none is set or the database is unavailable. */
    static PlayerRecord.Preset defaultPreset(ServerPlayer player) {return database==null?null:record(player).defaultLoadout();}
    /** A player's nickname (see {@link #name(ServerPlayer)}); any other entity's own name. */
    public static String name(net.minecraft.world.entity.Entity entity) {return entity instanceof ServerPlayer player?name(player):entity.getName().getString();}
    public static String name(ServerPlayer player) {return database==null?player.getGameProfile().getName():record(player).displayName();}
    public static void nickname(ServerPlayer player,String value) {
        if(player==null)return;
        try {
            open();
            if(record(player).nickname().isEmpty())store(record(player).withNickname(value));
            player.refreshDisplayName();player.refreshTabListName();
            GungangNetwork.send(player,new GungangNetwork.Nickname(false,""));
        } catch(IllegalArgumentException e) {
            GungangNetwork.send(player,new GungangNetwork.Nickname(true,e.getMessage()));
        } catch(Exception e) {
            com.mojang.logging.LogUtils.getLogger().error("[GunGang] Nickname save failed",e);
            GungangNetwork.send(player,new GungangNetwork.Nickname(true,"저장에 실패했습니다. 다시 시도해 주세요."));
        }
    }
    /**
     * Stats screen 닉네임 변경 (lobby action {@code changeNickname}): replaces the nickname, refreshes the name shown in
     * chat, the tab list and HUDs, and re-sends the stats screen with the new name. Errors come back as a message.
     */
    public static void changeNickname(ServerPlayer player,String value) {
        if(player==null||database==null)return;
        try {
            var old=record(player);var updated=old.withNickname(value);
            if(updated.nickname().equals(old.nickname())){player.displayClientMessage(Component.literal("현재 닉네임과 같습니다.").withStyle(net.minecraft.ChatFormatting.GRAY),true);return;}
            store(updated);
            player.refreshDisplayName();player.refreshTabListName();sync(player);broadcastLevels(player.server);
            player.displayClientMessage(Component.literal("닉네임을 '"+updated.nickname()+"'(으)로 변경했습니다.").withStyle(net.minecraft.ChatFormatting.GREEN),true);
            sendStats(player,database.get(player.getUUID().toString(),player.getGameProfile().getName()));
        } catch(IllegalArgumentException e) {
            player.displayClientMessage(Component.literal(e.getMessage()).withStyle(net.minecraft.ChatFormatting.RED),true);
        } catch(Exception e) {
            com.mojang.logging.LogUtils.getLogger().error("[GunGang] Nickname change failed",e);
            player.displayClientMessage(Component.literal("닉네임 저장에 실패했습니다. 다시 시도해 주세요.").withStyle(net.minecraft.ChatFormatting.RED),true);
        }
    }
    /** Opens (or refreshes) the stats screen of {@code row} on the viewer's client. */
    private static void sendStats(ServerPlayer viewer,PlayerRecord row) {
        var progress=table.progress(row.experience());
        var view=new StatsView(row.id(),row.displayName(),row.tag(),progress.level(),progress.current(),progress.required(),
                row.matches(),row.wins(),row.kills(),row.deaths(),row.damage(),row.playSeconds(),row.heal(),MatchHistory.detail(row.id()));
        GungangNetwork.send(viewer,new GungangNetwork.PlayerStats(ServerFiles.GSON.toJson(view)));
    }
    @SubscribeEvent public static void displayName(PlayerEvent.NameFormat event) {
        // Chat, name tags and death messages: the nickname with its small 4-digit tag (PlayerTag).
        if(event.getEntity() instanceof ServerPlayer p&&database!=null)event.setDisplayname(PlayerTag.named(name(p),record(p).tag()));
    }
    @SubscribeEvent public static void tabName(PlayerEvent.TabListNameFormat event) {
        if(event.getEntity() instanceof ServerPlayer p&&database!=null)event.setDisplayName(PlayerTag.named(name(p),record(p).tag()));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if(!(event.getEntity() instanceof ServerPlayer p)||database==null)return;
        try {database.update(database.get(p.getUUID().toString(),p.getGameProfile().getName()).named(p.getGameProfile().getName()));sync(p);broadcastLevels(p.server);
            p.refreshDisplayName();p.refreshTabListName();
            GungangNetwork.send(p,new GungangNetwork.Nickname(record(p).nickname().isEmpty(),""));
        }
        catch(Exception e) {com.mojang.logging.LogUtils.getLogger().error("[GunGang] Player database login failed",e);}
    }
    private static boolean saveFailureReported;
    @SubscribeEvent public static void saving(net.minecraftforge.event.TickEvent.ServerTickEvent event){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END||database==null||event.getServer().getTickCount()%20!=0)return;
        // player-db.json edited by hand while the server runs: reload it (instead of overwriting it later) and resend levels.
        if(database.refresh()){for(var p:event.getServer().getPlayerList().getPlayers())sync(p);broadcastLevels(event.getServer());}
        boolean failed=database.saveFailure()!=null;
        if(failed&&!saveFailureReported)for(var p:event.getServer().getPlayerList().getPlayers())if(p.hasPermissions(2))
            p.sendSystemMessage(Component.literal("[GunGang] 플레이어 DB 저장에 실패해 재시도 중입니다. 서버 로그와 저장 공간을 확인하세요.").withStyle(net.minecraft.ChatFormatting.RED));
        saveFailureReported=failed;
    }
    // Stopped runs after LobbyManager's stopping handler records the final match statistics.
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        try{if(database!=null)database.close();}
        catch(java.io.IOException error){com.mojang.logging.LogUtils.getLogger().error("[GunGang] Final player database save failed",error);}
        finally{database=null;table=XpTable.defaults();saveFailureReported=false;}
    }
    public static void finish(MinecraftServer server,MatchSnapshot match) {finish(server,match,null);}
    /** {@code fixed}: experience already earned per player id (기지방어), replacing the win/contribution formula. */
    public static void finish(MinecraftServer server,MatchSnapshot match,Map<String,Integer> fixed) {
        if(database==null) {com.mojang.logging.LogUtils.getLogger().error("[GunGang] Player database unavailable; match statistics not saved");return;}
        try {
            var rewards=database.match(match.players().stream().filter(row->BotDatabase.slot(row.id())<0).toList(),match.winner(),LobbyManager.options().experience(),fixed);
            for(var p:server.getPlayerList().getPlayers()) {
                Integer xp=rewards.get(p.getUUID().toString());
                if(xp!=null) {sync(p);p.sendSystemMessage(Component.literal("[GunGang] 경기 전적 저장 · 경험치 +"+xp));}
            }
            broadcastLevels(server);
        } catch(Exception e) {com.mojang.logging.LogUtils.getLogger().error("[GunGang] Could not commit match statistics to player-db.json",e);}
    }
    private static PlayerRecord resolve(CommandSourceStack source,String target) throws Exception {
        if(database==null)throw new IllegalStateException("플레이어 DB가 로드되지 않았습니다.");
        if(target==null) {var p=source.getPlayerOrException();return database.get(p.getUUID().toString(),p.getGameProfile().getName());}
        var player=source.getServer().getPlayerList().getPlayerByName(target);
        if(player!=null)return database.get(player.getUUID().toString(),player.getGameProfile().getName());
        return database.all().stream().filter(r->r.id().equalsIgnoreCase(target)||r.name().equalsIgnoreCase(target)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("접속 중이거나 DB에 기록된 플레이어 이름/UUID를 입력하세요."));
    }
    private static void show(CommandSourceStack source,String target,boolean full) throws Exception {
        var row=resolve(source,target);var progress=table.progress(row.experience());
        if(full&&source.getEntity() instanceof ServerPlayer viewer&&GungangNetwork.installed(viewer)){
            sendStats(viewer,row);
            return;
        }
        String xp="Lv. "+progress.level()+" · 경험치 "+(progress.level()==91?"MAX":progress.current()+"/"+progress.required());
        String stats=full?String.format(Locale.ROOT,"\n통산 %d경기 · %d승 · %d킬 / %d데스 · 딜량 %.1f · 힐량 %.1f · 경기 플레이 %d시간 %d분 %d초",
                row.matches(),row.wins(),row.kills(),row.deaths(),row.damage(),row.heal(),row.playSeconds()/3600,row.playSeconds()/60%60,row.playSeconds()%60):"";
        // Explicit queries must remain visible even when sendCommandFeedback is disabled.
        var message=Component.literal(row.displayName()).append(PlayerTag.component(row.tag())).append(Component.literal(" · "+xp+stats));
        if(source.getEntity() instanceof ServerPlayer player)player.sendSystemMessage(message);
        else source.sendSystemMessage(message);
    }
    public record StatsView(String id,String name,String tag,int level,long current,long required,long matches,long wins,
                            long kills,long deaths,double damage,long playSeconds,double heal,MatchHistory.PlayerDetail detail) {}
    private static void modify(CommandSourceStack source,String target,String field,String value,boolean add) throws Exception {
        if(!FIELDS.contains(field))throw new IllegalArgumentException("필드: xp, matches, wins, kills, deaths, damage, heal, playSeconds");
        var old=resolve(source,target);
        if(add)value=Long.toString(Math.addExact(old.experience(),Long.parseLong(value)));
        var updated=old.set(field,value);database.update(updated);
        var player=source.getServer().getPlayerList().getPlayer(UUID.fromString(updated.id()));if(player!=null)sync(player);
        broadcastLevels(source.getServer());
        source.sendSuccess(()->Component.literal(updated.name()+"의 "+field+" 값을 저장했습니다."),true);
    }
    private interface Work {void run() throws Exception;}
    private static int run(CommandSourceStack source,Work work) {
        try {work.run();return 1;}catch(Exception e) {source.sendFailure(Component.literal("전적 처리 실패: "+e.getMessage()));return 0;}
    }
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,String> playerArgument() {
        return Commands.argument("player",StringArgumentType.word()).suggests((c,b)->{
            Set<String> names=new TreeSet<>();if(database!=null)database.all().forEach(r->names.add(r.name()));
            c.getSource().getServer().getPlayerList().getPlayers().forEach(p->names.add(p.getGameProfile().getName()));
            return SharedSuggestionProvider.suggest(names,b);
        });
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        var root=Commands.literal("gungang");
        root.then(Commands.literal("nickname")
                .executes(c->{
                    c.getSource().sendSystemMessage(Component.literal("사용법: /gungang nickname <새 닉네임> (한글·영문 등 최대 8글자)"));
                    return 1;
                })
                .then(Commands.argument("nickname",StringArgumentType.greedyString()).executes(c->{
                    try {
                        var player=c.getSource().getPlayerOrException();
                        open();
                        var updated=record(player).withNickname(StringArgumentType.getString(c,"nickname"));
                        store(updated);
                        player.refreshDisplayName();player.refreshTabListName();
                        MatchManager.participant(player);
                        GungangNetwork.send(player,new GungangNetwork.Nickname(false,""));
                        player.sendSystemMessage(Component.literal("닉네임을 '"+updated.nickname()+"'(으)로 변경했습니다."));
                        return 1;
                    } catch(Exception e) {
                        c.getSource().sendFailure(Component.literal("닉네임 변경 실패: "+e.getMessage()));
                        return 0;
                    }
                })));
        var stats=Commands.literal("stats").executes(c->run(c.getSource(),()->show(c.getSource(),null,true)))
                .then(playerArgument().executes(c->run(c.getSource(),()->show(c.getSource(),StringArgumentType.getString(c,"player"),true))));
        stats.then(Commands.literal("set").requires(s->s.hasPermission(2)).then(playerArgument().then(
                Commands.argument("field",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(FIELDS,b)).then(
                        Commands.argument("value",StringArgumentType.word()).executes(c->run(c.getSource(),()->modify(c.getSource(),StringArgumentType.getString(c,"player"),
                                StringArgumentType.getString(c,"field"),StringArgumentType.getString(c,"value"),false)))))));
        root.then(stats);
        var xp=Commands.literal("xp").executes(c->run(c.getSource(),()->show(c.getSource(),null,false)))
                .then(playerArgument().executes(c->run(c.getSource(),()->show(c.getSource(),StringArgumentType.getString(c,"player"),false))));
        for(String action:List.of("set","add"))xp.then(Commands.literal(action).requires(s->s.hasPermission(2)).then(playerArgument().then(
                Commands.argument("value",StringArgumentType.word()).executes(c->run(c.getSource(),()->modify(c.getSource(),StringArgumentType.getString(c,"player"),"xp",StringArgumentType.getString(c,"value"),action.equals("add")))))));
        root.then(xp);
        root.then(Commands.literal("level").executes(c->run(c.getSource(),()->show(c.getSource(),null,false)))
                .then(playerArgument().executes(c->run(c.getSource(),()->show(c.getSource(),StringArgumentType.getString(c,"player"),false)))));
        root.then(Commands.literal("emblem").executes(c->run(c.getSource(),()->{
            var p=c.getSource().getPlayerOrException();
            if(!GungangNetwork.installed(p))throw new IllegalStateException("엠블럼 목록은 GunGang 클라이언트 모드가 필요합니다.");
            GungangNetwork.send(p,new GungangNetwork.Emblems());
        })));
        event.getDispatcher().register(root);
    }
    private ProgressionService() { }
}
