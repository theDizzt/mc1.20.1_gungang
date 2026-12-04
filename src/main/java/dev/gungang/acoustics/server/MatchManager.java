package dev.gungang.acoustics.server;

import com.mojang.logging.LogUtils;
import dev.gungang.acoustics.GungangAcoustics;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GungangAcoustics.ID)
public final class MatchManager {
    private record Payload(MatchSnapshot snapshot,GungangNetwork.Match packet){}
    private static final Map<String,Payload> PAYLOADS=new HashMap<>();
    // Player objects distinguish reconnects and respawns, which must receive a fresh initial snapshot.
    private static final Map<ServerPlayer,Payload> SENT=new WeakHashMap<>();
    private static MinecraftServer server;
    private static ArenaMap map;
    private static MatchLedger ledger;
    private static CaptureGame capture;
    private static NormandyGame normandy;
    private static DeathmatchRules deathmatch;
    private static FreeForAllMatch freeForAll;
    private static PropHuntMatch propHunt;
    private static BaseDefenseMatch baseDefense;
    public static BaseDefenseMatch baseDefense(){return baseDefense;}
    /** The running prop hunt, or else the /gungang debug prop session, so every prop hook serves both. */
    public static PropHuntMatch propHunt(){return propHunt!=null?propHunt:PropHuntMatch.testMatch();}
    /** Only a real prop hunt match (no debug session). */
    public static PropHuntMatch realPropHunt(){return propHunt;}
    public static FreeForAllMatch freeForAll(){return freeForAll;}
    private static BombMatch bomb;
    private static EscortMatch escort;
    public static EscortMatch escort(){return escort;}
    public static boolean isEscortCart(EscortCart cart){return escort!=null&&escort.cart==cart;}
    public static BombMatch bomb(){return bomb;}
    /**
     * While a match prepares, the defending team that roams freely and may pass its own spawn gate
     * (escort BRAVO, Normandy ALPHA, bomb defenders); "" shuts every gate, null leaves gates as in play.
     */
    public static String preparationGate(){
        if(map==null||propHunt!=null||freeForAll!=null||baseDefense!=null)return null;
        if(bomb!=null)return bomb.game.phase()==BombGame.Phase.PREPARING?bomb.game.defender():null;
        if(running)return null;
        return escort!=null?"BRAVO":normandy!=null?"ALPHA":"";
    }
    public static boolean active(){return map!=null;}
    private static long learningMatch;
    static long learningMatch(){return learningMatch;}
    static String learningMode(){return map==null?"NONE":baseDefense!=null?BaseDefenseMatch.MODE:propHunt!=null?"PROP_HUNT":freeForAll!=null?"FREE_FOR_ALL":bomb!=null?"BOMB":escort!=null?"ESCORT":normandy!=null?"NORMANDY":deathmatch!=null?"DEATHMATCH":"CONTROL";}
    public static void deathZone(ServerPlayer player){
        if(map==null||!java.util.Set.of("ALPHA","BRAVO").contains(LobbyManager.team(player.getUUID()))||player.isSpectator()||!player.isAlive())return;
        if(freeForAll!=null&&freeForAll.opening()){freeForAll.openingDeath(player);return;}
        if(propHunt!=null){propHunt.eliminate(player,null);return;}
        var pusher=DamageCredit.pusher(player);float health=player.getHealth();
        boolean died;
        if(bomb!=null){
            if(bomb.dead(player.getUUID())||bomb.game.phase()==BombGame.Phase.ROUND_END)return;
            bomb.eliminate(player);died=true;
            for(var p:server.getPlayerList().getPlayers())p.sendSystemMessage(deathZoneMessage(player));
        }else died=LobbyManager.beginRespawn(player,null,true);
        if(died)fallDamage(pusher,player,health);
        if(died&&freeForAll!=null)freeForAll.death(player,null);
        if(died)ledger.death(player.getUUID(),player.getUUID(),server.getTickCount(),deathmatch!=null);
    }
    private static boolean contested,alphaOnPoint,bravoOnPoint;
    /** Bots take part: team deathmatch, free-for-all, 이동점령, 호위, 폭탄전, 숨바꼭질, or plain capture (쟁탈전) with no other mode on the map. */
    private static boolean bots;
    private static ZonedDateTime started;
    private static boolean running;
    private static WeaponUsage weapons=new WeaponUsage();
    private static int ticks;
    private static final CaptureFloor floor = new CaptureFloor();
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tickCaptureFloor(net.minecraftforge.event.TickEvent.ServerTickEvent event){
        if(event.phase==net.minecraftforge.event.TickEvent.Phase.END)floor.tick();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void restoreCaptureFloor(net.minecraftforge.event.server.ServerStoppingEvent event){floor.shutdown();}
    private static final CapturePresence presence = new CapturePresence();
    public static void prepare(MinecraftServer s, ArenaMap arena, DeathmatchRules teamDeathmatch) {
        if(arena.escort()!=null)throw new IllegalArgumentException("호위 경로 검사를 완료한 뒤 준비해야 합니다.");
        prepare(s,arena,teamDeathmatch,null);
    }
    static void prepare(MinecraftServer s,ArenaMap arena,DeathmatchRules teamDeathmatch,EscortRoute escortRoute){
        prepare(s,arena,teamDeathmatch,escortRoute,LobbyManager.defenseMode()?new BaseDefenseMatch(s,arena):null);
    }
    static void prepare(MinecraftServer s,ArenaMap arena,DeathmatchRules teamDeathmatch,EscortRoute escortRoute,BaseDefenseMatch preparedDefense){
        baseDefense=preparedDefense;
        if(arena.escort()!=null)EscortMatch.validate(arena,Objects.requireNonNull(escortRoute));
        PAYLOADS.clear();SENT.clear();
        learningMatch++;
        TeamPoints.clear(s);
        PropHuntMatch.endTest();
        BombDrops.clear(s);
        // Before EscortMatch records its own marker flags, so its close restores to the hidden state first.
        EscortTracks.hideMarkers(s);
        if(preparedDefense!=null)EscortTracks.hideRails(s);else EscortTracks.showRails(s);
        // Every mode starts with escort spawn gates off; only an EscortMatch turns its stage on.
        EscortSpawnGateBlock.deactivate(s);
        GimmickEpoch.reset(s);
        MapEnvironment.begin(s,arena);
        if(baseDefense!=null){MapEnvironment.override(6000L);baseDefense.install();}
        deathmatch=teamDeathmatch;
        if(arena.propHunt()!=null)try {propHunt=new PropHuntMatch(s,arena,PropHuntMatch.validate(s,arena,Loadouts.load()));}catch(java.io.IOException e){throw new IllegalStateException(e);}
        freeForAll=arena.freeForAll()==null?null:new FreeForAllMatch(s,arena);
        if(freeForAll!=null)for(var p:s.getPlayerList().getPlayers())if(java.util.Set.of("ALPHA","BRAVO").contains(LobbyManager.team(p.getUUID())))freeForAll.add(p);
        server=s; map=arena; ledger=new MatchLedger(); capture=new CaptureGame(); weapons=new WeaponUsage(); ticks=0; running=false;
        if(baseDefense!=null)for(var p:s.getPlayerList().getPlayers())if(LobbyManager.team(p.getUUID()).equals("ALPHA"))baseDefense.add(p);
        // Defending bots take part as players do: head count, starting money, stats and experience.
        if(baseDefense!=null)for(var id:BotManager.lobbyIds())if(BotManager.team(id).equals("ALPHA"))baseDefense.addBot(id,BotManager.name(id));
        normandy=arena.normandy()==null?null:new NormandyGame(arena.normandy(),LobbyManager.options().game().normandyTicks(arena.normandy()));
        bomb=arena.bomb()==null?null:new BombMatch(s,arena);
        escort=escortRoute==null?null:new EscortMatch(s,arena,escortRoute);
        presence.clear(); contested=false;
        started=ZonedDateTime.now();
        for (var p:s.getPlayerList().getPlayers()) ledger.add(p.getUUID(),ProgressionService.name(p),freeForAll!=null&&freeForAll.participant(p.getUUID())?p.getUUID().toString():LobbyManager.team(p.getUUID()));
        alphaOnPoint=bravoOnPoint=false;
        bots=baseDefense!=null||deathmatch!=null||freeForAll!=null||normandy!=null||escort!=null||bomb!=null||propHunt!=null||arena.capture()!=null&&normandy==null&&bomb==null&&escort==null&&freeForAll==null;
        if(bots)BotManager.prepare(s,arena);else BotManager.close();
        floor.prepare(s,arena);
        NormandyBeacon.get(s).activate(s,arena,0);
        send(snapshot(false,"",LobbyManager.preparationSeconds(arena)));
        LogUtils.getLogger().info("[GunGang] MATCH PREPARE date={} map={} ({}) dimension={} timeLimitSeconds={}",started,map.name(),map.id(),map.dimension(),map.timeLimitSeconds());
    }
    public static void start() { if(bots&&normandy!=null)BotManager.launchAttackers(map.normandy().attackLaunch()); TeamPoints.clear(server);if(freeForAll!=null)freeForAll.start(); BombDrops.clear(server);GimmickEpoch.reset(server);if(!running)started=ZonedDateTime.now();running=true; LogUtils.getLogger().info("[GunGang] MATCH START date={} map={} ({})",started,map.name(),map.id()); }
    public static void tick(int preparationSeconds) {
        if(map==null)return;
        // 숨바꼭질 hands out its own weapons, so it leaves no loadout statistics (기지방어 counts what players buy).
        if(running&&propHunt==null&&server.getTickCount()%20==0)weapons.sample(server);
        if(baseDefense!=null){
            // 기지방어 elapsed time counts from the first preparation tick, not from wave 1.
            ticks++;
            if(running){baseDefense.start();for(var p:server.getPlayerList().getPlayers())if(baseDefense.participant(p))ledger.played(p.getUUID());}
            baseDefense.tick(running);
            // Defending AI bots, after the match tick (which may have just finished the match).
            if(bots&&map!=null){BotManager.tick(running);if(running&&map!=null)for(var id:BotManager.activeIds())ledger.played(id);}
            if(map!=null&&server.getTickCount()%2==0)send(snapshot(false,"",preparationSeconds));
            return;
        }
        if(bots){BotManager.tick(running);if(map==null)return;if(running)for(var id:BotManager.activeIds())ledger.played(id);}
        if(propHunt!=null){if(running){if(propHunt.game.phase()==PropHuntGame.Phase.HIDING||propHunt.game.phase()==PropHuntGame.Phase.HUNTING)ticks++;propHunt.tick();}if(map!=null&&server.getTickCount()%4==0)send(snapshot(false,"",preparationSeconds));return;}
        if(escort!=null){
            if(running){ticks++;for(var p:server.getPlayerList().getPlayers())if(!LobbyManager.team(p.getUUID()).equals("SPECTATOR"))ledger.played(p.getUUID());}
            escort.tick(running);
            if(map!=null&&server.getTickCount()%4==0)send(snapshot(false,"",preparationSeconds));
            return;
        }
        if(bomb!=null){
            if(running){ticks++;for(var p:server.getPlayerList().getPlayers())if(!LobbyManager.team(p.getUUID()).equals("SPECTATOR"))ledger.played(p.getUUID());}
            bomb.tick();
            if(map!=null&&server.getTickCount()%4==0)send(snapshot(false,"",preparationSeconds));
            return;
        }
        if(running)ticks++;
        WeaponRotation.tick(running,ticks);
        if(running) {
            if(freeForAll!=null){freeForAll.tick();String winner=freeForAll.winner(ticks>=map.timeLimitSeconds()*20);if(!winner.isEmpty()){LobbyManager.finish(winner);return;}}
            if(deathmatch!=null) {
                String winner=deathmatch.winner(alphaScore(),bravoScore(),ticks>=map.timeLimitSeconds()*20);
                if(!winner.isEmpty()) {LobbyManager.finish(winner);return;}
            }
            for(var p:server.getPlayerList().getPlayers()) if(!LobbyManager.team(p.getUUID()).equals("SPECTATOR")) ledger.played(p.getUUID());
            var c=map.capture();
            if(normandy!=null) {
                boolean attack=false,defend=false;
                var point=normandy.point(); var center=point.center();
                for(var p:server.getPlayerList().getPlayers()) if(p.isAlive()&&!p.isSpectator()
                        &&p.level().dimension().location().toString().equals(map.dimension())
                        &&p.distanceToSqr(center.x(),center.y(),center.z())<=point.radius()*point.radius()) {
                    attack |= LobbyManager.team(p.getUUID()).equals("BRAVO");
                    defend |= LobbyManager.team(p.getUUID()).equals("ALPHA");
                }
                // Bots count on the point exactly like players.
                for(var bot:BotManager.entities()) if(bot.distanceToSqr(center.x(),center.y(),center.z())<=point.radius()*point.radius()) {
                    attack |= BotManager.side(bot).equals("BRAVO");
                    defend |= BotManager.side(bot).equals("ALPHA");
                }
                alphaOnPoint=defend;bravoOnPoint=attack;
                contested=attack&&defend;
                if(normandy.tick(attack,defend)) {
                    for(var p:server.getPlayerList().getPlayers()) p.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                            point.name()+" 거점 점령 완료"+(normandy.complete()?"":" · 다음 거점: "+normandy.point().name())));
                    if(normandy.complete()) { LobbyManager.finish("BRAVO"); return; }
                    NormandyBeacon.get(server).activate(server,map,normandy.stage());
                }
                if(ticks%20==0) markObjective();
            }
            if(c!=null) {
                var a=c.area(); var box=new AABB(a.minX(),a.minY(),a.minZ(),a.maxX(),a.maxY(),a.maxZ());
                boolean alpha=false,bravo=false;
                Set<UUID> eligible=new HashSet<>();
                for(var p:server.getPlayerList().getPlayers()) if(p.isAlive()&&!p.isSpectator()&&p.level().dimension().location().toString().equals(map.dimension())) {
                    String team=LobbyManager.team(p.getUUID());
                    if(!team.equals("ALPHA")&&!team.equals("BRAVO"))continue;
                    eligible.add(p.getUUID());
                    if(presence.update(p.getUUID(),p.getBoundingBox(),box)) {
                        alpha |= team.equals("ALPHA"); bravo |= team.equals("BRAVO");
                    }
                }
                // Bots stand on the point exactly like players do.
                for(var bot:BotManager.entities()) {
                    String team=BotManager.side(bot);
                    if(!team.equals("ALPHA")&&!team.equals("BRAVO"))continue;
                    eligible.add(bot.getUUID());
                    if(presence.update(bot.getUUID(),bot.getBoundingBox(),box)) {alpha |= team.equals("ALPHA"); bravo |= team.equals("BRAVO");}
                }
                presence.retain(eligible);alphaOnPoint=alpha;bravoOnPoint=bravo;
                // 점령 시간 override: seconds from neutral to fully held, 100 steps.
                var custom=LobbyManager.options().game().control().captureSeconds();
                capture.tick(alpha,bravo,custom==null?c.captureStepTicks():custom*20/100.0,c.scoreIntervalTicks());
                contested=alpha&&bravo;
                floor.color(capture.scoringOwner());
                String winner=capture.winner(c.winningScore());
                if(!winner.isEmpty()) { LobbyManager.finish(winner); return; }
            }
            if(map.timeLimitSeconds()>0&&ticks>=map.timeLimitSeconds()*20) { LobbyManager.finish(normandy==null?capture.leader():"ALPHA"); return; }
        }
        if(server.getTickCount()%4==0) send(snapshot(false,"",preparationSeconds));
    }
    private static MatchSnapshot snapshot(boolean result,String winner,int preparation) {
        int seconds=result?ticks/20:!running?preparation:map.timeLimitSeconds()==0?ticks/20:Math.max(0,map.timeLimitSeconds()-(ticks/20));
        var point=map.capture()==null?null:new MatchSnapshot.Capture(map.capture().name(),capture.progress(),contested,capture.scoringOwner(),map.capture().winningScore());
        if(normandy!=null) point=new MatchSnapshot.Capture(normandy.point().name(),-normandy.percent(),contested,-1,4,"NORMANDY",normandy.stage());
        if(propHunt!=null){point=new MatchSnapshot.Capture("숨바꼭질",0,false,0,0,"PROP_HUNT",0);if(!result)seconds=(propHunt.game.remaining()+19)/20;}
        if(freeForAll!=null)point=new MatchSnapshot.Capture("",0,false,0,map.freeForAll().winningScore(),"FREE_FOR_ALL",0);
        if(deathmatch!=null) point=new MatchSnapshot.Capture("",0,false,0,deathmatch.winningKills(),"DEATHMATCH",0);
        if(escort!=null){point=new MatchSnapshot.Capture("호위",0,false,0,escort.game.checkpoints.size(),"ESCORT",escort.game.completed);if(!result&&running)seconds=(escort.game.remainingTicks+19)/20;}
        if(bomb!=null){point=new MatchSnapshot.Capture("",0,false,0,map.bomb().winsRequired(),"BOMB",bomb.game.round());if(!result)seconds=(bomb.game.remainingTicks()+19)/20;}
        if(baseDefense!=null){point=new MatchSnapshot.Capture(baseDefense.status(),0,false,0,16,BaseDefenseMatch.MODE,baseDefense.wave());if(!result&&running)seconds=baseDefense.seconds();}
        return new MatchSnapshot(!result,result,map.name(),bomb!=null?bomb.game.phase().name():running?"RUNNING":"PREPARING",seconds,!running||map.timeLimitSeconds()>0,winner,alphaScore(),bravoScore(),propHunt!=null?propHunt.rows(ledger.rows()):freeForAll==null?ledger.rows():freeForAll.rows(ledger.rows()),point,LobbyManager.options(),LobbyManager.respawns(),ticks/20,map.weather(),map.dimension(),bomb==null?null:bomb.view(),MapEnvironment.timeOfDay(map.timeOfDay()),escort==null?null:escort.view(),baseDefense==null?null:baseDefense.view());
    }
    private static int alphaScore() { return baseDefense!=null?baseDefense.survived():escort!=null?escort.game.completed+(escort.game.winner.equals("ALPHA")?1:0):bomb!=null?bomb.game.alphaScore():deathmatch!=null?ledger.kills("ALPHA"):normandy==null?capture.alphaScore():4-normandy.stage(); }
    private static int bravoScore() { return baseDefense!=null?0:escort!=null?(escort.game.winner.equals("BRAVO")?1:0):bomb!=null?bomb.game.bravoScore():deathmatch!=null?ledger.kills("BRAVO"):normandy==null?capture.bravoScore():normandy.stage(); }
    public static ArenaMap.Spawn attackSpawn() { return normandy==null?null:normandy.point().attackSpawn(); }
    private static void markObjective() {
        var p=normandy.point(); var c=p.center();
        var level=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,new net.minecraft.resources.ResourceLocation(map.dimension())));
        if(level==null)return;
        for(int i=0;i<24;i++) {
            double angle=i*Math.PI/12;
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,c.x()+Math.cos(angle)*p.radius(),c.y()+1.2,c.z()+Math.sin(angle)*p.radius(),1,0,0,0,0);
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,c.x(),c.y()+2,c.z(),12,0.1,2,0.1,0);
    }
    private static void send(MatchSnapshot value) {
        // Minimap positions are team-only, so each team (and everyone else) gets its own copy.
        var packets=new HashMap<String,Payload>();
        for(var p:server.getPlayerList().getPlayers()){
            if(!GungangNetwork.installed(p))continue;
            String team=value.bomb()==null?"":LobbyManager.team(p.getUUID());
            if(!team.equals("ALPHA")&&!team.equals("BRAVO"))team="";
            var payload=packets.computeIfAbsent(team,t->{
                var snapshot=value.bomb()==null?value:value.withBomb(value.bomb().forTeam(t));
                var cached=PAYLOADS.get(t);
                if(cached==null||!cached.snapshot().equals(snapshot)){
                    cached=new Payload(snapshot,new GungangNetwork.Match(ServerFiles.GSON.toJson(snapshot)));
                    PAYLOADS.put(t,cached);
                }
                return cached;
            });
            if(SENT.get(p)!=payload){GungangNetwork.send(p,payload.packet());SENT.put(p,payload);}
        }
        PAYLOADS.keySet().retainAll(packets.keySet());
        SENT.keySet().retainAll(server.getPlayerList().getPlayers());
    }
    @SubscribeEvent public static void clearSnapshotCache(net.minecraftforge.event.server.ServerStoppedEvent event){PAYLOADS.clear();SENT.clear();floor.clear();}
    public static void end(String winner) {
        TeamPoints.clear(server);
        BombDrops.clear(server);
        WeaponRotation.end();
        if(map==null)return;
        MapEnvironment.restore();
        GimmickEpoch.reset(server);
        var result=snapshot(true,winner,0); var ended=ZonedDateTime.now();
        // A match stopped part-way (ABORTED) leaves no player/bot statistics, match history or bot-learning data.
        boolean aborted=aborted(winner);
        BotLearning.matchEnd(winner,alphaScore(),bravoScore());
        BotManager.close();
        if(aborted)BotManager.broadcastProfiles();
        else{
            BotManager.finish(result,baseDefense==null?null:baseDefense.experience());
            ProgressionService.finish(server,result,baseDefense==null?null:baseDefense.experience());
        }
        LogUtils.getLogger().info("[GunGang] MATCH END date={} started={} map={} ({}) dimension={} winner={} score={}:{} playTime={}",ended,started,map.name(),map.id(),map.dimension(),winner,alphaScore(),bravoScore(),format(ticks/20));
        if(aborted){
            LogUtils.getLogger().info("[GunGang] Aborted match: result, statistics and learning data not recorded");
            for(var p:server.getPlayerList().getPlayers())if(result.players().stream().anyMatch(r->r.id().equals(p.getUUID().toString())))
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[GunGang] 중단된 경기는 전적에 기록되지 않습니다."));
        } else try {
            // 기지방어 kills, deaths, assists, damage and healing are against monsters: its own record, not the PvP ledger.
            var report=baseDefense==null?result:result.withPlayers(defenseRows(result.players(),baseDefense.view().stats()));
            Path file=MatchReport.save(ServerFiles.root().resolve("result"),map,report,started,ended,weapons.seconds(),weapons.secondarySeconds());
            LogUtils.getLogger().info("[GunGang] Result saved: {}",file.toAbsolutePath());
        } catch(Exception error) { LogUtils.getLogger().error("[GunGang] Could not save match result",error); }
        if(propHunt!=null)propHunt.close();propHunt=null;
        if(baseDefense!=null){baseDefense.finish(winner);baseDefense.close();}baseDefense=null;
        if(freeForAll!=null)freeForAll.close();freeForAll=null;
        bots=false;floor.reset();NormandyBeacon.get(server).restore(server);presence.clear(); send(result);if(bomb!=null)bomb.close();bomb=null;if(escort!=null)escort.close();escort=null;EscortTracks.showMarkers();EscortTracks.showRails(server); map=null; running=false;
    }
    /**
     * Healing for the match statistics: {@code healer} restored {@code amount} of {@code target}'s health. Counted while
     * the match runs, for the healer themselves or a teammate; {@code support} (41 moon staff, defibrillator, command
     * flag) also lets a healed teammate's kills give the healer an assist.
     */
    public static void heal(java.util.UUID healer,net.minecraft.world.entity.LivingEntity target,double amount,boolean support){
        if(!running||map==null||ledger==null||healer==null||target==null||amount<=0)return;
        ledger.heal(healer,target.getUUID(),amount,server.getTickCount(),support);
    }
    private static List<MatchSnapshot.Row> defenseRows(List<MatchSnapshot.Row> rows,List<BaseDefenseMatch.Stat> stats){
        var byId=new HashMap<String,BaseDefenseMatch.Stat>();for(var s:stats)byId.put(s.id(),s);
        return rows.stream().map(r->{var s=byId.get(r.id());return s==null?r:new MatchSnapshot.Row(r.id(),r.name(),r.team(),s.kills(),s.deaths(),s.assists(),s.damage(),r.playSeconds(),
                r.score(),r.color(),r.protectionTicks(),r.protectionTotal(),r.skin(),s.healing());}).toList();
    }
    /** The winner a match stopped part-way ends with (lobby reset, admin stop, base defense spawn failure). */
    static final String ABORTED="ABORTED";
    static boolean aborted(String winner){return ABORTED.equals(winner);}
    public static String format(int seconds) { return MatchReport.time(seconds); }
    /**
     * A push (blower, knockback shotgun) into a death zone or the void kills without a damage event; the health the
     * victim still had counts toward the pusher's damage, as a falling hit's damage does.
     */
    private static void fallDamage(net.minecraft.world.entity.Entity pusher,net.minecraft.world.entity.LivingEntity victim,float health){
        if(!running||map==null||pusher==null||pusher==victim||!(health>0))return;
        if(!(pusher instanceof ServerPlayer||BotManager.owns(pusher)))return;
        if(BotManager.owns(pusher)&&ledger.enemies(pusher.getUUID(),victim.getUUID()))BotManager.damageDealt(pusher,health);
        ledger.damage(pusher.getUUID(),victim.getUUID(),health,server.getTickCount());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void damage(LivingDamageEvent event) {
        if(!running||map==null||event.isCanceled())return;
        var victim=event.getEntity();var attacker=DamageCredit.attacker(victim,event.getSource());
        if(BotManager.owns(attacker)&&(victim instanceof ServerPlayer||BotManager.owns(victim))&&ledger.enemies(attacker.getUUID(),victim.getUUID()))
            BotManager.damageDealt(attacker,Math.min(victim.getHealth(),event.getAmount()));
        if((victim instanceof ServerPlayer||BotManager.owns(victim))&&(attacker instanceof ServerPlayer||BotManager.owns(attacker)))
            ledger.damage(attacker.getUUID(),victim.getUUID(),Math.min(victim.getHealth(),event.getAmount()),server.getTickCount());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(LivingDeathEvent event) {
        if(!running||map==null||event.isCanceled())return;
        if(BotManager.owns(event.getEntity())){
            event.setCanceled(true);var killer=DamageCredit.attacker(event.getEntity(),event.getSource());
            botDeath(event.getEntity().getUUID(),killer==null?null:killer.getUUID());return;
        }
        if(event.getEntity() instanceof ServerPlayer victim) {
            if(freeForAll!=null&&!freeForAll.participant(victim.getUUID()))return;
            if(freeForAll!=null&&freeForAll.opening()){freeForAll.openingDeath(victim);event.setCanceled(true);return;}
            if(bomb!=null){
                if(!java.util.Set.of("ALPHA","BRAVO").contains(LobbyManager.team(victim.getUUID())))return;
                if(bomb.dead(victim.getUUID())||!bomb.activePlay()){victim.setHealth(victim.getMaxHealth());event.setCanceled(true);return;}
                var killer=DamageCredit.attacker(victim,event.getSource());
                ledger.death(victim.getUUID(),killer==null?null:killer.getUUID(),server.getTickCount(),false);
                var message=deathMessage(victim,killer);bomb.eliminate(victim);event.setCanceled(true);
                for(var p:server.getPlayerList().getPlayers())p.sendSystemMessage(message);
                return;
            }
            if(LobbyManager.respawning(victim.getUUID())) {
                victim.setHealth(victim.getMaxHealth()); event.setCanceled(true); return;
            }
            var source=DamageCredit.attacker(victim,event.getSource());
            var killer=source instanceof ServerPlayer player?player:null;
            var killerId=source!=null&&BotManager.identity(source.getUUID())?source.getUUID():killer==null?(freeForAll!=null?victim.getUUID():null):killer.getUUID();
            ledger.death(victim.getUUID(),killerId,server.getTickCount(),deathmatch!=null);
            if(freeForAll!=null)freeForAll.death(victim.getUUID(),killerId); // bot kills score like player kills
            // A bot's kill (gun, or a gadget thrown by its fake player) lets the victim watch that bot's view.
            net.minecraft.world.entity.LivingEntity watch=killer!=null&&!BotManager.identity(killer.getUUID())?killer:killerId!=null&&BotManager.identity(killerId)?BotManager.body(killerId):killer;
            if(LobbyManager.beginRespawn(victim,watch)) event.setCanceled(true);
            if(freeForAll!=null){String winner=freeForAll.winner(false);if(!winner.isEmpty())LobbyManager.finish(winner);}
            if(deathmatch!=null) {
                String winner=deathmatch.winner(alphaScore(),bravoScore(),false);
                if(!winner.isEmpty())LobbyManager.finish(winner);
            }
        }
    }
    public static void participant(ServerPlayer player) {
        if (map!=null) ledger.add(player.getUUID(),ProgressionService.name(player),freeForAll!=null&&freeForAll.participant(player.getUUID())?player.getUUID().toString():LobbyManager.team(player.getUUID()));
    }
    static boolean botRunning(){return running&&map!=null&&bots;}
    /** In free-for-all a bot is its own side, keyed by its UUID like a player. */
    static void botParticipant(UUID bot,String name,String team){if(map!=null&&bots)ledger.add(bot,name,freeForAll!=null?bot.toString():team);}
    static void botDeath(UUID bot,UUID killer){
        if(!botRunning())return;
        Neurotoxin.sourceDied(server,bot); // a 36 bot's toxin ends with it
        // Free-for-all opening grace: a fall costs nothing, the bot just goes back to a spawn (as players do).
        if(freeForAll!=null&&freeForAll.opening()){BotManager.openingDeath(bot);return;}
        // 폭탄전: nobody dies between rounds (players are healed the same way).
        if(bomb!=null&&!bomb.activePlay()){BotManager.revive(bot);return;}
        // A death zone or void fall (no killer): health the bot still had counts as its pusher's damage.
        if(killer==null){var alive=BotManager.body(bot);if(alive!=null)fallDamage(DamageCredit.pusher(alive),alive,alive.getHealth());}
        var body=BotManager.deathBody(bot);
        if(body!=null){
            net.minecraft.world.entity.Entity attacker=killer==null?null:server.getPlayerList().getPlayer(killer);
            if(attacker==null&&killer!=null)attacker=BotManager.body(killer);
            var message=deathMessage(body,attacker);
            for(var player:server.getPlayerList().getPlayers())player.sendSystemMessage(message);
        }
        ledger.death(bot,killer,server.getTickCount(),deathmatch!=null);
        if(baseDefense!=null)baseDefense.botDied(bot);
        if(freeForAll!=null)freeForAll.death(bot,killer);
        BotManager.died(bot,killer);
        if(bomb!=null){bomb.botDied(bot);BotManager.bench(bot);return;} // out until the next round, like an eliminated player
        if(freeForAll!=null){String winner=freeForAll.winner(false);if(!winner.isEmpty())LobbyManager.finish(winner);return;}
        if(deathmatch==null)return;
        String winner=deathmatch.winner(alphaScore(),bravoScore(),false);if(!winner.isEmpty())LobbyManager.finish(winner);
    }
    static Component deathMessage(net.minecraft.world.entity.LivingEntity victim,net.minecraft.world.entity.Entity killer){
        if(killer==null||killer.getUUID().equals(victim.getUUID()))return victim.getCombatTracker().getDeathMessage();
        // A death.* translation (not plain text), so the client's kill log recognizes it like a vanilla death message.
        return Component.translatable("death.gungang.kill",victim.getDisplayName(),killer.getDisplayName());
    }
    /** Suicide in a death zone, as a death.* message for the kill log. */
    static Component deathZoneMessage(net.minecraft.world.entity.LivingEntity victim){return Component.translatable("death.gungang.death_zone",victim.getDisplayName());}
    /** The mission bots of {@code team} work toward in the running mode, or null (team deathmatch). */
    static BotObjective botObjective(String team,int slot){
        if(map==null||!bots||deathmatch!=null||freeForAll!=null)return null;
        if(baseDefense!=null)return baseDefense.botObjective(slot);
        if(bomb!=null)return bomb.game.phase()==BombGame.Phase.PREPARING||bomb.activePlay()?bomb.objective(team,slot):null;
        if(escort!=null) {
            if(!escort.game.winner.isEmpty())return null;
            // A side with no human player on it: its bots coordinate on their own around the cart.
            boolean botsOnly=server.getPlayerList().getPlayers().stream().noneMatch(p->LobbyManager.team(p.getUUID()).equals(team));
            return BotObjective.escort(escort.cart.position(),escort.game.rules.radius(),team,escort.escortsAtCart,escort.defendersAtCart,escort.game.distance>escort.floor()+1e-6,botsOnly);
        }
        if(normandy!=null) {
            if(normandy.complete())return null;
            var point=normandy.point();var c=point.center();
            return BotObjective.assault(point.name(),new net.minecraft.world.phys.Vec3(c.x(),c.y(),c.z()),point.radius(),team,bravoOnPoint,alphaOnPoint);
        }
        if(!running||map.capture()==null)return null;
        var a=map.capture().area();
        return BotObjective.capture(map.capture().name(),new AABB(a.minX(),a.minY(),a.minZ(),a.maxX(),a.maxY(),a.maxZ()),team,capture.progress(),alphaOnPoint,bravoOnPoint);
    }
    private MatchManager() {}
}
