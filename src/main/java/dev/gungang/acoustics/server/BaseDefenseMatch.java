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
    final BaseDefenseConfig config;
    private final MinecraftServer server;
    private final ServerLevel level;
    private final ArenaMap map;
    private final Loadouts catalog;
    private final BaseDefensePlan plan;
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
    public BaseDefenseMatch(MinecraftServer server,ArenaMap map){
        this.server=server;this.map=map;config=BaseDefenseConfig.load();
        level=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,new net.minecraft.resources.ResourceLocation(map.dimension())));
        if(level==null)throw new IllegalArgumentException("기지방어 차원이 없습니다.");
        try{catalog=WeaponToggles.filter(Loadouts.load());}catch(java.io.IOException e){throw new IllegalArgumentException("기지방어 무기 설정을 읽을 수 없습니다.",e);}
        plan=BaseDefensePlan.load(map,config);
        validatePoint(plan.base(),"base");
        for(var entrance:plan.entrances())for(var p:BaseDefensePlan.points(entrance))validatePoint(p,"진입로 "+entrance.id());
        for(var w:plan.waves())for(var group:w.groups()){
            String id=group.weapon().isEmpty()?config.enemyWeapon:group.weapon();
            var weapon=catalog.primary().stream().filter(candidate->id.isEmpty()||candidate.id().equals(id)).filter(candidate->BotGun.supports(candidate.stack())).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("기지방어 "+map.id()+" / 웨이브 "+w.number()+" / "+group.name()+": TaCZ 총기 '"+id+"'를 사용할 수 없습니다."));
            groupWeapons.put(group,weapon);
        }
        maxHealth=health=config.baseHealth;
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
    public void add(ServerPlayer p){money.putIfAbsent(p.getUUID(),(long)config.startingMoney);bought.putIfAbsent(p.getUUID(),new Loadouts.Weapon[2]);}
    public void equip(ServerPlayer p){
        if(!participant(p))return;
        LobbyManager.clearPlayerInventory(p);
        var weapons=bought.get(p.getUUID());
        for(int i=0;i<2;i++)if(weapons[i]!=null)LobbyManager.grantDefenseWeapon(p,weapons[i],i==0?0:40);
    }
    public void start(){if(started)return;started=true;announce("기지방어 시작 · 웨이브 1/16 · 5분 동안 기지를 지키세요.");}
    public int seconds(){return (remaining+19)/20;}
    public int wave(){return wave;}
    public String status(){return "기지방어 "+wave+"/16 · "+(!started?"준비":resting?"정비":"방어")+" · 기지 "+health+"/"+maxHealth+" · 적 "+enemies.size();}
    public void tick(boolean running){
        if(closed)return;
        if(server.getTickCount()%20==0){
            var viewers=players();for(var p:List.copyOf(bar.getPlayers()))if(!viewers.contains(p))bar.removePlayer(p);
            for(var p:viewers){bar.addPlayer(p);p.displayClientMessage(Component.literal("$"+money.get(p.getUUID())+(resting||!started?" · 무기와 기지를 정비하세요":" · 임무: 적 "+kills+"/"+quota()+" 처치"+(missionPaid?" (완료)":""))+" · /gungang defense shop"),true);}
            bar.setName(Component.literal(status()+(started?" · "+MatchManager.format(seconds()):"")));bar.setProgress(Math.max(0,health/(float)maxHealth));
        }
        if(!running)return;
        elapsed++;
        if(players().isEmpty()){LobbyManager.finish("BRAVO");return;}
        if(--remaining<=0){
            if(resting){resting=false;remaining=WAVE_TICKS;kills=0;missionPaid=false;spawnClock=0;announce("웨이브 "+wave+"/16 시작 · 처치 임무 "+quota()+"명");}
            else {
                clearEnemies();rewardAll(config.waveReward);announce("웨이브 "+wave+" 방어 성공 · 각자 $"+config.waveReward);
                if(wave==WAVES){LobbyManager.finish("ALPHA");return;}
                wave++;resting=true;remaining=config.intermissionSeconds*20;
                for(var p:living()){p.setHealth(p.getMaxHealth());equip(p);}
            }
        }
        if(resting)return;
        enemies.removeIf(e->!e.isAlive()||e.isRemoved());
        deployments.keySet().retainAll(enemies);
        if(elapsed%20==0)refreshChunks();
        var wavePlan=plan.wave(wave);
        if(++spawnClock>=wavePlan.spawnIntervalTicks()){
            spawnClock=0;
            if(enemies.size()<Math.min(config.maxEnemies,wavePlan.maxEnemies())){
                if(spawn()){blockedSince=-1;spawnWarning=false;}
                else if(blockedSince<0)blockedSince=elapsed;
                else if(elapsed-blockedSince>=200&&!spawnWarning){spawnWarning=true;announce("적 생성 지점이 막혀 있습니다. /gungang defense status 와 서버 로그를 확인하세요.");}
                else if(elapsed-blockedSince>=1200){announce("적 생성이 60초 이상 실패하여 기지방어를 중단했습니다.");LobbyManager.finish("ABORTED");return;}
            }
        }
        var defenders=living();var base=base();
        for(var enemy:List.copyOf(enemies)){
            if(!enemy.isAlive()||!deployments.containsKey(enemy))continue;
            var target=defenders.stream().filter(p->p.distanceToSqr(enemy)<48*48&&enemy.hasLineOfSight(p)).min(Comparator.comparingDouble(p->p.distanceToSqr(enemy))).orElse(null);
            if(elapsed%20==0){
                advance(enemy,target);
            }
            if(elapsed%4==0)enemy.fight(target);
            if(enemy.gunFailed()){announce("적 총기 API 오류로 기지방어를 중단했습니다. 서버 로그와 enemyWeapon을 확인하세요.");LobbyManager.finish("ABORTED");return;}
            var deployment=deployments.get(enemy);
            if(deployment==null)continue;
            if(elapsed%20==0&&deployment.waypoint>=deployment.entrance.route().size()&&enemy.distanceToSqr(base)<36)health=Math.max(0,health-deployment.group.baseDamage());
        }
        if(medical&&elapsed%40==0)for(var p:defenders)if(p.distanceToSqr(base)<144)p.heal(5);
        if(elapsed%20==0)level.sendParticles(medical?ParticleTypes.HEART:ParticleTypes.HAPPY_VILLAGER,base.x,base.y+1,base.z,3,1,.5,1,0);
        if(health<=0)LobbyManager.finish("BRAVO");
    }
    private Vec3 base(){return plan.base().vector();}
    private void advance(BaseDefenseSoldier enemy,ServerPlayer target){
        var d=deployments.get(enemy);var route=d.entrance.route();
        while(d.waypoint<route.size()&&enemy.distanceToSqr(route.get(d.waypoint).vector())<=4)d.waypoint++;
        var destination=d.waypoint<route.size()?route.get(d.waypoint).vector():base();
        if(target!=null&&enemy.distanceToSqr(target)<24*24||enemy.distanceToSqr(destination)<=4){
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
            enemy.setCustomName(Component.literal(group.name()+" · W"+wave));
            if(level.addFreshEntity(enemy)){enemies.add(enemy);deployments.put(enemy,new Deployment(entrance,group,enemy.position()));return true;}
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
            money.compute(player.getUUID(),(id,balance)->balance+reward);kills++;
            if(!missionPaid&&kills>=quota()){missionPaid=true;rewardAll(config.missionReward);announce("처치 임무 완료 · 각자 $"+config.missionReward);}
        }
    }
    private int quota(){return plan.wave(wave).missionKills();}
    private void rewardAll(int amount){for(var p:players())money.compute(p.getUUID(),(id,balance)->balance+amount);}
    private void announce(String text){for(var p:players())p.sendSystemMessage(Component.literal(text));}
    public void shop(ServerPlayer p){
        requirePlayer(p);p.sendSystemMessage(Component.literal("기지방어 상점 · 잔액 $"+money.get(p.getUUID())+" · 기지 반경 12블록에서 구매"));
        for(boolean primary:new boolean[]{true,false})for(var w:primary?catalog.primary():catalog.secondary())if(!w.commandOnly())
            offer(p,(primary?"primary":"secondary")+" "+w.id(),w.name(),config.price(primary,w.id()));
        offer(p,"repair","기지 수리 (+250)",config.repairPrice);offer(p,"fortify","기지 방벽 강화 (+500 내구도, 최대 3회)",config.fortifyPrice);offer(p,"medical","기지 의무시설 (반경 12, 2초마다 체력 +5)",config.medicalPrice);
    }
    private void offer(ServerPlayer p,String key,String name,int price){p.sendSystemMessage(Component.literal("[구매] "+name+" · $"+price).withStyle(style->style.withColor(net.minecraft.ChatFormatting.GREEN).withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND,"/gungang defense buy "+key))));}
    private void requirePlayer(ServerPlayer p){if(!participant(p))throw new IllegalArgumentException("기지방어 참가자만 사용할 수 있습니다.");}
    public void buy(ServerPlayer p,String kind,String id){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||p.serverLevel()!=level||p.distanceToSqr(base())>144)throw new IllegalArgumentException("살아 있는 상태로 기지 반경 12블록 안에서 구매하세요.");
        int price;Loadouts.Weapon weapon=null;boolean primary=kind.equals("primary");
        switch(kind){
            case "primary","secondary"->{weapon=(primary?catalog.primary():catalog.secondary()).stream().filter(w->w.id().equals(id)&&!w.commandOnly()).findFirst().orElseThrow(()->new IllegalArgumentException("구매 가능한 무기 ID가 아닙니다."));weapon.stack();price=config.price(primary,id);}
            case "repair"->{if(health>=maxHealth)throw new IllegalArgumentException("기지 내구도가 가득 찼습니다.");price=config.repairPrice;}
            case "fortify"->{if(fortifications>=3)throw new IllegalArgumentException("방벽 강화는 최대 3회입니다.");price=config.fortifyPrice;}
            case "medical"->{if(medical)throw new IllegalArgumentException("의무시설이 이미 설치되어 있습니다.");price=config.medicalPrice;}
            default->throw new IllegalArgumentException("알 수 없는 상품입니다.");
        }
        if(money.get(p.getUUID())<price)throw new IllegalArgumentException("돈이 부족합니다. 필요 $"+price);
        if(weapon!=null){LobbyManager.grantDefenseWeapon(p,weapon,primary?0:40);bought.get(p.getUUID())[primary?0:1]=weapon;}
        else switch(kind){case "repair"->health=Math.min(maxHealth,health+250);case "fortify"->{maxHealth+=500;health+=500;fortifications++;}case "medical"->medical=true;default->{}}
        money.compute(p.getUUID(),(key,balance)->balance-price);
        p.sendSystemMessage(Component.literal("구매 완료 · 잔액 $"+money.get(p.getUUID())));
    }
    private void clearEnemies(){
        for(var e:enemies)e.discard();enemies.clear();deployments.clear();
        for(var chunk:chunks)level.getChunkSource().removeRegionTicket(TICKET,chunk,3,chunk);chunks.clear();
        blockedSince=-1;spawnWarning=false;
    }
    public void close(){closed=true;clearEnemies();bar.removeAllPlayers();money.clear();bought.clear();}
}
