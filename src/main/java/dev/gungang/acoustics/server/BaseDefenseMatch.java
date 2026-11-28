package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** Timed defense with a validated per-map deployment plan and session economy. */
public final class BaseDefenseMatch {
    public static final String MODE="BASE_DEFENSE";
    public static final int WAVES=16,WAVE_TICKS=5*60*20;
    /** Maps offering 기지방어 for now: 프랑스 - 노르망디 (map id "03") only. */
    public static final Set<String> MAPS=Set.of("03");
    public static boolean supported(ArenaMap map){return map!=null&&MAPS.contains(map.id())&&DeathmatchRules.supported(map);}
    final BaseDefenseConfig config;
    private final MinecraftServer server;
    private final ServerLevel level;
    private final ArenaMap map;
    private final Loadouts catalog;
    private final BaseDefensePlan plan;
    private final UUID session=UUID.randomUUID();
    private final BaseDefenseRecord record=new BaseDefenseRecord();
    private final Map<UUID,Integer> disconnected=new HashMap<>();
    public void count(UUID id,String key,long amount){record.count(id,wave,key,amount);}
    public String statistics(ServerPlayer p){return record.summary(p.getUUID(),money.getOrDefault(p.getUUID(),0L));}
    public void leave(ServerPlayer p){if(participant(p)){disconnected.put(p.getUUID(),server.getTickCount()+config.reconnectGraceSeconds*20);count(p.getUUID(),"disconnects",1);}}
    public boolean canReconnect(ServerPlayer p){return !closed&&disconnected.containsKey(p.getUUID())&&server.getTickCount()<disconnected.get(p.getUUID());}
    public void reconnected(ServerPlayer p){disconnected.remove(p.getUUID());record.add(p);count(p.getUUID(),"reconnects",1);}
    private String outcome;
    public void finish(String result){if(outcome==null)outcome=result;if(!money.isEmpty())record.save(session,map.id(),outcome,wave,health,elapsed/20,money,config,plan);}
    private final Map<UUID,Integer> shopSequences=new HashMap<>();
    private final Map<UUID,Long> shopRequests=new HashMap<>();
    private final BaseDefenseFacilities facilities;
    private final BaseDefenseMissions missions;
    public BaseDefenseMissions missions(){return missions;}
    public void rewardMission(int amount){rewardAll(amount);}
    public void announceMission(String message){announce(message);}
    public void repaired(ServerPlayer p,double amount){count(p.getUUID(),"repairMilliHealth",Math.round(amount*1000));missions.repaired(amount);}
    public void spend(ServerPlayer p,int price){requirePlayer(p);if(money.get(p.getUUID())<price)throw new IllegalArgumentException("돈이 부족합니다. 필요 $"+price);money.compute(p.getUUID(),(id,balance)->balance-price);count(p.getUUID(),"spent",price);}
    public UUID session(){return session;}
    public BaseDefenseFacilities facilities(){return facilities;}
    public Vec3 basePosition(){return base();}
    public boolean protectedPlacement(Vec3 point){
        var spawn=map.alphaSpawn();
        return point.distanceToSqr(base())<9||point.distanceToSqr(spawn.x(),spawn.y(),spawn.z())<9
                ||plan.entrances().stream().anyMatch(e->point.distanceToSqr(e.spawn().vector())<36);
    }
    private final Map<BaseDefensePlan.Group,Loadouts.Weapon> groupWeapons=new HashMap<>();
    private final Map<BaseDefenseSoldier,Deployment> deployments=new IdentityHashMap<>();
    private static final TicketType<net.minecraft.world.level.ChunkPos> TICKET=TicketType.create("gungang_base_defense",Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),40);
    private final Set<net.minecraft.world.level.ChunkPos> chunks=new HashSet<>();
    private static final class Deployment {
        final BaseDefensePlan.Entrance entrance;
        final BaseDefensePlan.Group group;
        int waypoint,stalled;
        boolean warned;
        Vec3 last;
        Deployment(BaseDefensePlan.Entrance entrance,BaseDefensePlan.Group group,Vec3 position){this.entrance=entrance;this.group=group;last=position;}
    }
    private final Map<UUID,Long> money=new HashMap<>();
    private final Map<UUID,Loadouts.Weapon[]> bought=new HashMap<>();
    private final List<BaseDefenseSoldier> enemies=new ArrayList<>();
    private final net.minecraft.server.level.ServerBossEvent bar=new net.minecraft.server.level.ServerBossEvent(Component.literal("기지방어"),net.minecraft.world.BossEvent.BossBarColor.GREEN,net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS);
    private int wave=1,remaining=WAVE_TICKS,health,maxHealth,elapsed,kills,fortifications;
    private int spawnClock,blockedSince=-1;
    private boolean spawnWarning;
    private boolean started,resting,missionPaid,medical,closed;
    /** The wave's time is up: no more reinforcements, the wave ends once every soldier still on the field is down. */
    private boolean clearing;
    public BaseDefenseMatch(MinecraftServer server,ArenaMap map){
        this.server=server;this.map=map;config=BaseDefenseConfig.load();
        level=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,new net.minecraft.resources.ResourceLocation(map.dimension())));
        if(level==null)throw new IllegalArgumentException("기지방어 차원이 없습니다.");
        try{catalog=WeaponToggles.filter(Loadouts.load());}catch(java.io.IOException e){throw new IllegalArgumentException("기지방어 무기 설정을 읽을 수 없습니다.",e);}
        plan=BaseDefensePlan.load(map,config);
        validatePoint(plan.base(),"base");
        for(var entrance:plan.entrances())for(var p:BaseDefensePlan.points(entrance))validatePoint(p,"진입로 "+entrance.id());
        for(var w:plan.waves())for(var mission:w.missions())if(mission.location()!=null)validatePoint(mission.location(),"임무 "+mission.id());
        for(var w:plan.waves())for(var group:w.groups()){
            String id=group.weapon().isEmpty()?config.enemyWeapon:group.weapon();
            var weapon=catalog.primary().stream().filter(candidate->id.isEmpty()||candidate.id().equals(id)).filter(candidate->BotGun.supports(candidate.stack())).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("기지방어 "+map.id()+" / 웨이브 "+w.number()+" / "+group.name()+": TaCZ 총기 '"+id+"'를 사용할 수 없습니다."));
            groupWeapons.put(group,weapon);
        }
        maxHealth=health=config.baseHealth;
        facilities=new BaseDefenseFacilities(this,level,config);
        missions=new BaseDefenseMissions(this,level,plan);
    }
    private void validatePoint(BaseDefensePlan.Point p,String label){
        var pos=net.minecraft.core.BlockPos.containing(p.vector());
        if(p.y()<level.getMinBuildHeight()||p.y()>level.getMaxBuildHeight()-2||!level.getWorldBorder().isWithinBounds(pos))
            throw new IllegalArgumentException("기지방어 "+map.id()+" / "+label+": 차원 높이 또는 월드 경계 밖 좌표 "+p);
    }
    public String details(){
        var w=plan.wave(wave);
        return status()+" · 설정 "+BaseDefensePlan.path(map.id())+" · 기지 "+plan.base()+" · 진입로 "+String.join(", ",plan.entrances().stream().map(BaseDefensePlan.Entrance::id).toList())
                +" · 생성 "+w.spawnIntervalTicks()+"틱 / 최대 "+Math.min(config.maxEnemies,w.maxEnemies())+"명 · 병력 "+String.join(", ",w.groups().stream().map(g->g.name()+" ×"+g.weight()).toList())
                +" · 이동 정체 "+deployments.values().stream().filter(d->d.stalled>=300).count()+"명";
    }
    public static ArenaMap arena(ArenaMap map){return new DeathmatchRules(16*300,100).arena(map);}
    public boolean participant(ServerPlayer p){return money.containsKey(p.getUUID())&&LobbyManager.team(p.getUUID()).equals("ALPHA");}
    private List<ServerPlayer> players(){return server.getPlayerList().getPlayers().stream().filter(this::participant).toList();}
    private List<ServerPlayer> living(){return players().stream().filter(p->p.isAlive()&&!p.isSpectator()&&p.serverLevel()==level).toList();}
    /** Living defenders the soldiers shoot at: players and the defending AI bots. */
    private List<net.minecraft.world.entity.LivingEntity> defenders(){
        var list=new ArrayList<net.minecraft.world.entity.LivingEntity>(living());
        for(var bot:BotManager.entities())if(bot.level()==level&&BotManager.side(bot).equals("ALPHA"))list.add(bot);
        return list;
    }
    /** Live soldiers, for the defending bots' perception. */
    List<BaseDefenseSoldier> soldiers(){return enemies.stream().filter(e->e.isAlive()&&!e.isRemoved()).toList();}
    private static final double GUARD_RADIUS=12;
    /** The defending bots' mission: hold the base, contested while a soldier is inside the guard radius. */
    BotObjective botObjective(){
        var base=base();
        boolean attacked=enemies.stream().anyMatch(e->e.isAlive()&&e.distanceToSqr(base)<GUARD_RADIUS*GUARD_RADIUS);
        return BotObjective.guard(base,GUARD_RADIUS,attacked);
    }
    public void add(ServerPlayer p){record.add(p);money.putIfAbsent(p.getUUID(),(long)config.startingMoney);bought.putIfAbsent(p.getUUID(),new Loadouts.Weapon[2]);}
    public void equip(ServerPlayer p){
        if(!participant(p))return;
        LobbyManager.clearPlayerInventory(p);
        var weapons=bought.get(p.getUUID());
        for(int i=0;i<2;i++)if(weapons[i]!=null)LobbyManager.grantDefenseWeapon(p,weapons[i],i==0?0:40);
        sendShop(p,false,"",false); // hands the client this match's shop session, so the loadout key can open the shop
    }
    public void start(){if(started)return;started=true;missions.start(wave);announce("기지방어 시작 · 웨이브 1/16 · 5분 동안 기지를 지키세요.");}
    public int seconds(){return (remaining+19)/20;}
    public int wave(){return wave;}
    public String status(){return "기지방어 "+wave+"/16 · "+(!started?"준비":resting?"정비":clearing?"잔적 처리":"방어")+" · 기지 "+health+"/"+maxHealth+" · 적 "+enemies.size();}
    public void tick(boolean running){
        if(closed)return;
        facilities.tick(running&&!resting);
        if(server.getTickCount()%20==0){
            refreshChunks();
            var viewers=players();for(var p:List.copyOf(bar.getPlayers()))if(!viewers.contains(p))bar.removePlayer(p);
            for(var p:viewers){bar.addPlayer(p);p.displayClientMessage(Component.literal("$"+money.get(p.getUUID())+(resting||!started?" · 무기와 기지를 정비하세요":" · 적 "+kills+"/"+quota()+(missionPaid?" 완료":"")+" · "+missions.summary())+" · /gungang defense shop"),true);}
            bar.setName(Component.literal(status()+(started?" · "+MatchManager.format(seconds()):"")));bar.setProgress(Math.max(0,health/(float)maxHealth));
        }
        if(!running)return;
        elapsed++;
        if(players().isEmpty()&&disconnected.values().stream().noneMatch(deadline->server.getTickCount()<deadline)){LobbyManager.finish("BRAVO");return;}
        count(null,"runningTicks",1);for(var p:players())count(p.getUUID(),"onlineTicks",1);
        if(clearing)remaining=0;
        else if(--remaining<=0){
            if(resting){resting=false;remaining=WAVE_TICKS;kills=0;missionPaid=false;spawnClock=0;missions.start(wave);announce("웨이브 "+wave+"/16 시작 · 처치 임무 "+quota()+"명");}
            else {clearing=true;remaining=0;announce("웨이브 "+wave+" 시간 종료 · 적 증원 중지 · 남은 적 "+enemies.size()+"명을 모두 처치하세요.");}
        }
        if(resting)return;
        missions.tick();
        enemies.removeIf(e->!e.isAlive()||e.isRemoved());
        deployments.keySet().retainAll(enemies);
        if(clearing&&enemies.isEmpty()){waveCleared();return;}
        var wavePlan=plan.wave(wave);
        if(!clearing&&++spawnClock>=wavePlan.spawnIntervalTicks()){
            spawnClock=0;
            if(enemies.size()<Math.min(config.maxEnemies,wavePlan.maxEnemies())){
                if(spawn()){blockedSince=-1;spawnWarning=false;}
                else if(blockedSince<0)blockedSince=elapsed;
                else if(elapsed-blockedSince>=200&&!spawnWarning){spawnWarning=true;announce("적 생성 지점이 막혀 있습니다. /gungang defense status 와 서버 로그를 확인하세요.");}
                else if(elapsed-blockedSince>=1200){announce("적 생성이 60초 이상 실패하여 기지방어를 중단했습니다.");LobbyManager.finish("ABORTED");return;}
            }
        }
        var defenders=defenders();var base=base();
        for(var enemy:List.copyOf(enemies)){
            if(!enemy.isAlive()||!deployments.containsKey(enemy))continue;
            net.minecraft.world.entity.LivingEntity target=defenders.stream().filter(p->p.distanceToSqr(enemy)<enemy.detectionRange()*enemy.detectionRange()&&enemy.hasLineOfSight(p)).min(Comparator.comparingDouble(p->p.distanceToSqr(enemy))).orElse(null);
            var structure=facilities.target(enemy);
            if(structure!=null&&(target==null||enemy.distanceToSqr(structure)<enemy.distanceToSqr(target)))target=structure;
            if(elapsed%20==0){
                advance(enemy,target);
            }
            if(elapsed%4==0)enemy.fight(target);
            if(enemy.gunFailed()){announce("적 총기 API 오류로 기지방어를 중단했습니다. 서버 로그와 enemyWeapon을 확인하세요.");LobbyManager.finish("ABORTED");return;}
            var deployment=deployments.get(enemy);
            if(deployment==null)continue;
            if(elapsed%20==0&&deployment.waypoint>=deployment.entrance.route().size()&&enemy.distanceToSqr(base)<36){int damage=Math.min(health,deployment.group.baseDamage());health-=damage;count(null,"baseDamage",damage);}
        }
        if(medical&&elapsed%40==0)for(var p:defenders)if(p.distanceToSqr(base)<144)p.heal(5);
        if(elapsed%20==0)level.sendParticles(medical?ParticleTypes.HEART:ParticleTypes.HAPPY_VILLAGER,base.x,base.y+1,base.z,3,1,.5,1,0);
        if(health<=0)LobbyManager.finish("BRAVO");
    }
    /** Time is up and the field is clear: the wave is won (the last one wins the match), then the intermission. */
    private void waveCleared(){
        clearing=false;
        count(null,"cleared",1);count(null,"clearBaseHealth",health);missions.endWave();clearEnemies();rewardAll(config.waveReward);announce("웨이브 "+wave+" 방어 성공 · 각자 $"+config.waveReward);
        if(wave==WAVES){LobbyManager.finish("ALPHA");return;}
        wave++;resting=true;remaining=config.intermissionSeconds*20;
        for(var p:living()){p.setHealth(p.getMaxHealth());equip(p);}
    }
    private Vec3 base(){return plan.base().vector();}
    private void advance(BaseDefenseSoldier enemy,net.minecraft.world.entity.LivingEntity target){
        var d=deployments.get(enemy);var route=d.entrance.route();
        while(d.waypoint<route.size()&&enemy.distanceToSqr(route.get(d.waypoint).vector())<=4)d.waypoint++;
        var destination=d.waypoint<route.size()?route.get(d.waypoint).vector():base();
        if(target!=null&&enemy.sniper()&&enemy.distanceToSqr(target)<100){
            var back=enemy.position().subtract(target.position()).multiply(1,0,1).normalize().scale(6).add(enemy.position());
            enemy.getNavigation().moveTo(back.x,back.y,back.z,1.1);d.stalled=0;d.last=enemy.position();return;
        }
        if(target!=null&&enemy.distanceToSqr(target)<enemy.holdRange()*enemy.holdRange()||enemy.distanceToSqr(destination)<=4){
            enemy.getNavigation().stop();d.stalled=0;d.last=enemy.position();return;
        }
        d.stalled=enemy.position().distanceToSqr(d.last)<.25?d.stalled+20:0;d.last=enemy.position();
        if(d.stalled>=300&&!d.warned){
            d.warned=true;
            com.mojang.logging.LogUtils.getLogger().warn("[GunGang] PVE route stalled map={} entrance={} waypoint={} position={} destination={}",map.id(),d.entrance.id(),d.waypoint,enemy.position(),destination);
            for(var p:players())if(p.hasPermissions(2))p.sendSystemMessage(Component.literal("기지방어 경로 정체: "+d.entrance.id()+" 경유지 "+(d.waypoint+1)+" · 서버 로그 확인"));
        }
        enemy.getNavigation().moveTo(destination.x,destination.y,destination.z,1.1);
    }
    private void holdChunk(net.minecraft.world.level.ChunkPos chunk){level.getChunkSource().addRegionTicket(TICKET,chunk,3,chunk);chunks.add(chunk);}
    private void refreshChunks(){
        var wanted=new HashSet<net.minecraft.world.level.ChunkPos>();for(var e:enemies)wanted.add(e.chunkPosition());
        for(var facility:facilities.entities())wanted.add(facility.chunkPosition());
        for(var cargo:missions.entities())wanted.add(cargo.chunkPosition());
        for(var old:List.copyOf(chunks))if(!wanted.contains(old)){level.getChunkSource().removeRegionTicket(TICKET,old,3,old);chunks.remove(old);}
        for(var chunk:wanted)holdChunk(chunk);
    }
    private boolean spawn(){
        var groups=plan.wave(wave).groups();int roll=level.random.nextInt(groups.stream().mapToInt(BaseDefensePlan.Group::weight).sum());
        var group=groups.get(0);for(var candidate:groups){roll-=candidate.weight();if(roll<0){group=candidate;break;}}
        var allowed=group.entrances();var entrances=new ArrayList<>(plan.entrances().stream().filter(e->allowed.isEmpty()||allowed.contains(e.id())).toList());
        // Random starting lane, then try the others when a spawn is temporarily occupied.
        Collections.rotate(entrances,level.random.nextInt(entrances.size()));
        for(var entrance:entrances){
            var b=entrance.spawn();var pos=net.minecraft.core.BlockPos.containing(b.vector());holdChunk(new net.minecraft.world.level.ChunkPos(pos));level.getChunkAt(pos);
            var enemy=BaseDefenseSoldier.TYPE.get().create(level);if(enemy==null)return false;
            enemy.moveTo(b.x(),b.y(),b.z(),0,0);
            if(!level.noCollision(enemy)){enemy.discard();continue;}
            enemy.setItemSlot(EquipmentSlot.MAINHAND,groupWeapons.get(group).stack());enemy.setDropChance(EquipmentSlot.MAINHAND,0);
            enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(group.health());enemy.setHealth(enemy.getMaxHealth());
            enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(group.movementSpeed());
            enemy.role(group.role());
            enemy.setCustomName(Component.literal(group.name()+" · W"+wave));
            if(level.addFreshEntity(enemy)){count(null,"spawned",1);enemies.add(enemy);deployments.put(enemy,new Deployment(entrance,group,enemy.position()));return true;}
            enemy.discard();
        }
        if(!spawnWarning)com.mojang.logging.LogUtils.getLogger().warn("[GunGang] PVE spawn blocked map={} wave={} group={} entrances={}",map.id(),wave,group.name(),entrances.stream().map(BaseDefensePlan.Entrance::id).toList());
        return false;
    }
    public void killed(BaseDefenseSoldier enemy,net.minecraft.world.entity.Entity killer){
        if(!started||resting||!enemies.remove(enemy))return;
        var deployment=deployments.remove(enemy);
        if(killer instanceof ServerPlayer player&&participant(player)){
            int reward=deployment==null||deployment.group.killReward()==null?config.killReward:deployment.group.killReward();
            money.compute(player.getUUID(),(id,balance)->balance+reward);count(player.getUUID(),"kills",1);count(player.getUUID(),"killIncome",reward);if(deployment!=null)count(player.getUUID(),"kills:"+deployment.group.role(),1);kills++;
            completeKillMission();
        }else if(killer!=null&&BotManager.identity(killer.getUUID())){
            // A defending bot's kill (its body or its gadget fake player) counts toward the team's kill mission; bots earn no money.
            count(null,"botKills",1);kills++;completeKillMission();
        }
    }
    private void completeKillMission(){
        if(!missionPaid&&kills>=quota()){missionPaid=true;count(null,"killMissions",1);rewardAll(config.missionReward);announce("처치 임무 완료 · 각자 $"+config.missionReward);}
    }
    private int quota(){return plan.wave(wave).missionKills();}
    private void rewardAll(int amount){for(var p:players()){money.compute(p.getUUID(),(id,balance)->balance+amount);count(p.getUUID(),"teamIncome",amount);}}
    private void announce(String text){for(var p:players())p.sendSystemMessage(Component.literal(text));}
    public void shop(ServerPlayer p){
        requirePlayer(p);sendShop(p,true,"",false);
    }
    /** Before wave 1 starts, purchases may take the balance below $0 (paid back from rewards). */
    private boolean debtAllowed(){return !started&&wave==1;}
    private boolean affordable(long balance,int price){return debtAllowed()||balance>=price;}
    private void requirePlayer(ServerPlayer p){if(closed||!participant(p))throw new IllegalArgumentException("기지방어 참가자만 사용할 수 있습니다.");}
    private boolean nearShop(ServerPlayer p){return participant(p)&&p.isAlive()&&!p.isSpectator()&&p.serverLevel()==level&&p.distanceToSqr(base())<=144;}
    public void resupply(ServerPlayer p){
        requirePlayer(p);var primary=bought.get(p.getUUID())[0];if(primary==null)throw new IllegalArgumentException("먼저 주무기를 구매하세요.");
        LobbyManager.grantDefenseWeapon(p,primary,0);p.heal(25);
    }
    private void sendShop(ServerPlayer p,boolean open,String message,boolean placed){
        if(!participant(p))return;
        var rows=new ArrayList<BaseDefenseShop.Row>();boolean near=nearShop(p);long balance=money.get(p.getUUID());
        for(boolean primary:new boolean[]{true,false})for(var w:primary?catalog.primary():catalog.secondary())if(!w.commandOnly()){
            int price=config.price(primary,w.id()),unlock=config.unlock(primary,w.id());var owned=bought.get(p.getUUID())[primary?0:1];
            String description=w.description()==null?"":w.description();if(description.length()>180)description=description.substring(0,180);
            rows.add(new BaseDefenseShop.Row(primary?"primary":"secondary",w.id(),w.name(),description,price,unlock,0,owned!=null&&owned.id().equals(w.id()),near&&wave>=unlock&&affordable(balance,price)));
        }
        for(var kind:BaseDefenseFacility.Kind.values()){
            int price=facilities.price(kind),unlock=facilities.unlock(kind);
            String description=switch(kind){case WALL->"충돌·피격 가능한 1×1×2 방벽 · 체력 "+config.wallHealth;case TURRET->"적 병사 자동 사격 · 사거리 "+config.turretRange+" · 체력 "+config.turretHealth;case SUPPLY->"우클릭: 주무기 탄약·체력 +25 · 개인 보급 대기 "+config.supplyCooldownSeconds+"초";};
            rows.add(new BaseDefenseShop.Row("facility",kind.key(),kind.label,description,price,unlock,facilities.stock(p.getUUID(),kind),false,near&&wave>=unlock&&affordable(balance,price)&&facilities.room(p.getUUID())));
        }
        rows.add(new BaseDefenseShop.Row("upgrade","repair","기지 수리","기지 내구도 +250",config.repairPrice,1,0,false,near&&health<maxHealth&&affordable(balance,config.repairPrice)));
        rows.add(new BaseDefenseShop.Row("upgrade","fortify","기지 강화","최대·현재 내구도 +500 · "+fortifications+"/3",config.fortifyPrice,1,0,false,near&&fortifications<3&&affordable(balance,config.fortifyPrice)));
        rows.add(new BaseDefenseShop.Row("upgrade","medical","기지 의무시설","기지 반경 12블록 · 2초마다 체력 +5",config.medicalPrice,1,0,medical,near&&!medical&&affordable(balance,config.medicalPrice)));
        GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new BaseDefenseShop.View(session,true,open,placed,balance,wave,seconds(),near,message.isEmpty()?missions.summary():message,shopSequences.getOrDefault(p.getUUID(),0),rows))));
    }
    public void shopRequest(ServerPlayer p,int sequence,String action,String kind,String id){
        if(!participant(p)||closed||sequence<=shopSequences.getOrDefault(p.getUUID(),0))return;
        long now=level.getGameTime();if(now-shopRequests.getOrDefault(p.getUUID(),-100L)<2)return;
        shopRequests.put(p.getUUID(),now);shopSequences.put(p.getUUID(),sequence);
        String message="";boolean placed=false,open=false;
        try{
            switch(action){
                case "refresh"->{}
                case "open"->open=true;
                case "mission"->{message=missions.summary();p.sendSystemMessage(Component.literal(missions.details()));}
                case "buy"->{buy(p,kind.equals("upgrade")?id:kind,kind.equals("upgrade")?"":id);message="구매 완료";}
                case "place"->{facilities.place(p,BaseDefenseFacility.Kind.parse(id));message="배치 완료";placed=true;}
                default->throw new IllegalArgumentException("알 수 없는 상점 요청입니다.");
            }
        }catch(IllegalArgumentException e){message=e.getMessage();p.displayClientMessage(Component.literal(message),true);}
        sendShop(p,open,message,placed);
    }
    public void buy(ServerPlayer p,String kind,String id){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||p.serverLevel()!=level||p.distanceToSqr(base())>144)throw new IllegalArgumentException("살아 있는 상태로 기지 반경 12블록 안에서 구매하세요.");
        int price;Loadouts.Weapon weapon=null;boolean primary=kind.equals("primary");BaseDefenseFacility.Kind facility=null;
        switch(kind){
            case "primary","secondary"->{if(wave<config.unlock(primary,id))throw new IllegalArgumentException(config.unlock(primary,id)+"웨이브부터 구매할 수 있습니다.");weapon=(primary?catalog.primary():catalog.secondary()).stream().filter(w->w.id().equals(id)&&!w.commandOnly()).findFirst().orElseThrow(()->new IllegalArgumentException("구매 가능한 무기 ID가 아닙니다."));weapon.stack();price=config.price(primary,id);}
            case "facility"->{facility=BaseDefenseFacility.Kind.parse(id);if(wave<facilities.unlock(facility))throw new IllegalArgumentException(facilities.unlock(facility)+"웨이브부터 구매할 수 있습니다.");price=facilities.price(facility);}
            case "repair"->{if(health>=maxHealth)throw new IllegalArgumentException("기지 내구도가 가득 찼습니다.");price=config.repairPrice;}
            case "fortify"->{if(fortifications>=3)throw new IllegalArgumentException("방벽 강화는 최대 3회입니다.");price=config.fortifyPrice;}
            case "medical"->{if(medical)throw new IllegalArgumentException("의무시설이 이미 설치되어 있습니다.");price=config.medicalPrice;}
            default->throw new IllegalArgumentException("알 수 없는 상품입니다.");
        }
        if(!affordable(money.get(p.getUUID()),price))throw new IllegalArgumentException("돈이 부족합니다. 필요 $"+price);
        if(facility!=null)facilities.buy(p,facility);
        else if(weapon!=null){LobbyManager.grantDefenseWeapon(p,weapon,primary?0:40);bought.get(p.getUUID())[primary?0:1]=weapon;}
        else switch(kind){case "repair"->{int amount=Math.min(maxHealth-health,250);health+=amount;repaired(p,amount);}case "fortify"->{maxHealth+=500;health+=500;fortifications++;}case "medical"->medical=true;default->{}}
        money.compute(p.getUUID(),(key,balance)->balance-price);count(p.getUUID(),"spent",price);count(p.getUUID(),"purchase:"+kind+":"+id,1);
        p.sendSystemMessage(Component.literal("구매 완료 · 잔액 $"+money.get(p.getUUID())));
    }
    private void clearEnemies(){
        for(var e:enemies)e.discard();enemies.clear();deployments.clear();
        refreshChunks();
        blockedSince=-1;spawnWarning=false;
    }
    public void close(){
        if(closed)return;finish("ABORTED");closed=true;disconnected.clear();missions.endWave();facilities.close();clearEnemies();bar.removeAllPlayers();
        for(var id:money.keySet()){var p=server.getPlayerList().getPlayer(id);if(p!=null)GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new BaseDefenseShop.View(session,false,false,false,0,0,0,false,"경기 종료",0,List.of()))));}
        money.clear();bought.clear();shopSequences.clear();shopRequests.clear();
    }
}
