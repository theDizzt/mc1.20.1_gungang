package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Timed defense with a validated per-map deployment plan and session economy. */
public final class BaseDefenseMatch {
    public static final String MODE="BASE_DEFENSE";
    /** Longest wait between two scheduled spawn groups (ticks); base-defense.json timing.maxSpawnGapSeconds. */
    public static int MAX_SPAWN_GAP=6*20;
    /** The settings of the match being set up or played (static helpers read rewards from it). */
    private static BaseDefenseConfig active=new BaseDefenseConfig();
    /** The settings in effect (the running or last set-up match; defaults before any). */
    static BaseDefenseConfig tuning(){return active;}
    /** Wave clear bonus: rewards.waveClearBase + rewards.waveClearPerRound x round (default $75 + $25, $100 for round 1). */
    public static int waveReward(int wave){return active.rewards.waveClearBase+active.rewards.waveClearPerRound*wave;}
    /** Shared mission list for the shop and command. */
    String missionLine(){return missions.summary();}
    public static final int WAVES=32;
    /** Night length, day length and the spawn deadline; base-defense.json "timing", applied when a match is set up. */
    public static int WAVE_TICKS=210*20,PREPARATION_SECONDS=60,SPAWN_STOP_TICKS=30*20;
    /** Maps offering 기지방어, each with its own base-defense/maps/<id>.json: 일리오스, 리장타워, 어센트, 하이타워, 더스트 II. */
    public static final Set<String> MAPS=Set.of("01","02","06","07","09");
    public static boolean supported(ArenaMap map){return map!=null&&MAPS.contains(map.id())&&DeathmatchRules.supported(map);}
    final BaseDefenseConfig config;
    private final MinecraftServer server;
    private final ServerLevel level;
    private final ArenaMap map;
    private final Loadouts catalog;
    private final BaseDefensePlan plan;
    private final BaseDefenseObjectives objectives;
    private final Map<UUID,String> spawnSides=new HashMap<>();
    private final Set<UUID> dead=new HashSet<>();
    private final Set<net.minecraft.core.BlockPos> repairedPacks=new HashSet<>();
    /** Slime children waiting to spawn: the stage, and where their parent died (they split right there). */
    private record Split(int stage,Vec3 at){}
    private final ArrayDeque<Split> splitStages=new ArrayDeque<>();
    public void rememberSpawn(ServerPlayer p,String side){spawnSides.putIfAbsent(p.getUUID(),side);}
    public ArenaMap.Spawn spawn(ServerPlayer p){return "BRAVO".equals(spawnSides.get(p.getUUID()))?map.bravoSpawn():map.alphaSpawn();}
    public boolean dead(UUID id){return dead.contains(id);}
    public void died(ServerPlayer p){
        syncAmmo(p);dead.add(p.getUUID());
        // The body stays where it fell for a teammate's defibrillator (not after a fall into the void).
        if(p.serverLevel()==level&&p.getY()>level.getMinBuildHeight())DefenseCorpse.spawn(p);
    }
    boolean deadMember(UUID id){return dead.contains(id)&&!closed;}
    /** A teammate's defibrillator on {@code corpse}: its owner gets up where it lay with {@link #REVIVE_HEALTH} of their health. */
    public static final float REVIVE_HEALTH=.25f;
    boolean reviveAt(net.minecraft.world.entity.LivingEntity user,DefenseCorpse corpse){
        var owner=corpse.owner();if(owner==null||!dead.contains(owner)||closed)return false;
        var p=server.getPlayerList().getPlayer(owner);if(p==null||!members.contains(owner))return false;
        dead.remove(owner);LobbyManager.reviveDefense(p);
        p.teleportTo(level,corpse.getX(),corpse.getY(),corpse.getZ(),corpse.getYRot(),0);
        p.setHealth(Math.max(1,p.getMaxHealth()*REVIVE_HEALTH));
        corpse.discard();count(user.getUUID(),"revives",1);
        return true;
    }
    public void install(){objectives.install();}
    public boolean packAvailable(net.minecraft.world.level.Level world,net.minecraft.core.BlockPos pos){return world!=level||repairedPacks.contains(pos);}
    public void repairPack(ServerPlayer p){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||p.serverLevel()!=level)throw new IllegalArgumentException("살아 있는 참가자만 생명력 팩을 수리할 수 있습니다.");
        var hit=p.pick(4.5,1,false);
        if(!(hit instanceof net.minecraft.world.phys.BlockHitResult block)||hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK
            ||!(level.getBlockState(block.getBlockPos()).getBlock() instanceof StationBlock station)||!station.healthPack())throw new IllegalArgumentException("4.5블록 이내 생명력 팩을 바라보세요.");
        var pos=block.getBlockPos().immutable();
        if(repairedPacks.contains(pos))throw new IllegalArgumentException("이미 수리한 생명력 팩입니다.");
        int price=station.kind==StationBlock.Kind.SMALL?350:500;
        spend(p,price,"생명력 팩 수리");repairedPacks.add(pos);count(p.getUUID(),"healthPackRepairs",1);
        p.displayClientMessage(Component.literal("생명력 팩 수리 완료 · 이번 경기 동안 사용 가능"),true);
    }
    private final UUID session=UUID.randomUUID();
    private final BaseDefenseRecord record=new BaseDefenseRecord();
    private final Map<UUID,Integer> disconnected=new HashMap<>();
    public void count(UUID id,String key,long amount){record.count(id,wave,key,amount);}
    public String statistics(ServerPlayer p){return record.summary(p.getUUID(),teamMoney);}
    public void leave(ServerPlayer p){if(participant(p)){disconnected.put(p.getUUID(),server.getTickCount()+config.reconnectGraceSeconds*20);count(p.getUUID(),"disconnects",1);}}
    public boolean canReconnect(ServerPlayer p){return !closed&&disconnected.containsKey(p.getUUID())&&server.getTickCount()<disconnected.get(p.getUUID());}
    public void reconnected(ServerPlayer p){disconnected.remove(p.getUUID());record.add(p);count(p.getUUID(),"reconnects",1);}
    private String outcome;
    public void finish(String result){if(outcome==null)outcome=result;if(!members.isEmpty()&&!MatchManager.aborted(outcome))record.save(session,map.id(),outcome,wave,health,elapsed/20,teamMoney,config,plan);}
    private final Map<UUID,Integer> shopSequences=new HashMap<>();
    private final Map<UUID,Long> shopRequests=new HashMap<>();
    private final BaseDefenseFacilities facilities;
    private final BaseDefenseSupplies supplies;
    public BaseDefenseSupplies supplies(){return supplies;}
    private final BaseDefenseMissions missions;
    public BaseDefenseMissions missions(){return missions;}
    ArenaMap missionMap(){return map;}
    public int missionReward(int base){
        int players=missionPlayers();
        var s=config.scaling;
        return (int)(((long)base*(s.missionPlayerBase+(long)s.missionPlayerPer*players)+99)/100);
    }
    int missionPlayers(){return started?rosterPlayers:Math.max(1,members.size());}
    void payMission(int amount){rewardAll(amount);}
    boolean allGathered(){
        var present=new ArrayList<net.minecraft.world.entity.LivingEntity>(living().stream().filter(p->!dead.contains(p.getUUID())).toList());
        present.addAll(livingBots());
        if(present.size()!=members.size()||present.size()!=missionPlayers())return false;
        double r=config.missions.telepathyRadius;
        return objectives.sites().stream().anyMatch(s->s.health>0&&present.stream().allMatch(p->p.distanceToSqr(s.position)<=r*r));
    }
    public void announceMission(String message){announce(message);}
    public void repaired(ServerPlayer p,double amount){count(p.getUUID(),"repairMilliHealth",Math.round(amount*1000));}
    /** Pays {@code price} from the team balance and writes it on the team receipt as {@code item}. */
    public void spend(ServerPlayer p,int price,String item){requirePlayer(p);if(teamMoney<price)throw new IllegalArgumentException("팀 자금이 부족합니다. 필요 $"+price);teamMoney-=price;count(p.getUUID(),"spent",price);receipt(p,item,price);}
    // ---- tower modules: team-wide upgrades bought level by level in the shop's 송신탑 모듈 tab ----
    private final Map<String,Integer> moduleLevels=new HashMap<>();
    private boolean modulesDisabled;
    private int supplyClock,feeClock;
    int moduleLevel(String id){return moduleLevels.getOrDefault(id,0);}
    /** The bought level of module {@code id}, or null while it has none. */
    private BaseDefenseConfig.ModuleLevel moduleAt(String id){
        if(modulesDisabled)return null;
        var m=config.module(id);int level=moduleLevel(id);
        return m==null||level<=0?null:m.levels.get(Math.min(level,m.levels.size())-1);
    }
    private double moduleValue(String id){var l=moduleAt(id);return l==null?0:l.value;}
    /** A weapon, secondary-tab item or ammunition price after 방산비리. */
    int discounted(int price){double cut=moduleValue("discount");return price<=0||cut<=0?price:Math.max(1,(int)Math.round(price*(1-cut/100)));}
    /** Each extra starting player adds 90% of the base purchase price. */
    private double playerPriceMultiplier(){
        int players=started?rosterPlayers:Math.max(1,members.size());
        return 1+0.9*(players-1);
    }
    /** Weapon purchase prices; only primaries scale with player count, including 방산비리. */
    private int weaponPrice(boolean primary,int price){
        if(!primary)return discounted(price);
        return price<=0?price:Math.max(1,(int)Math.round(price*playerPriceMultiplier()*(1-Math.max(0,Math.min(100,moduleValue("discount")))/100)));
    }
    /** A module level's price after 용팔이의 비탄의 협곡. */
    private int modulePrice(BaseDefenseConfig.ModuleLevel l){
        return Math.max(0,(int)Math.round(l.price*playerPriceMultiplier()*(1-moduleValue("module_discount")/100)));
    }
    /** Kill money after 와정규의 인터폴 수배. */
    private int bounty(int reward){double bonus=moduleValue("bounty");return bonus<=0?reward:(int)Math.round(reward*(1+bonus/100));}
    /** AS 서비스 센터: barrier / construction block / body armor durability multiplier (1 without the module). */
    double material(){double v=moduleValue("material");return v<=0?1:v/100;}
    /** The running match's 신소재 multiplier, for entities set up outside the match. */
    static double materialFactor(){var m=MatchManager.baseDefense();return m==null?1:m.material();}
    /** 오버클록, by its levels: 1 turret health bonus, 2 ammo capacity bonus, 3 repair speed multiplier. */
    private double turretService(int level){var m=config.module("turret_service");return modulesDisabled||m==null||moduleLevel("turret_service")<level||m.levels.size()<level?0:m.levels.get(level-1).value;}
    static double turretHealthBonus(){var m=MatchManager.baseDefense();return m==null?0:m.turretService(1);}
    static int turretCapacityBonus(){var m=MatchManager.baseDefense();return m==null?0:(int)Math.round(m.turretService(2));}
    static float turretRepair(){var m=MatchManager.baseDefense();double x=m==null?0:m.turretService(3);return x<=0?1:(float)x;}
    /** Suspend passive stats as well as periodic effects, preserving current health ratios. */
    void setModulesDisabled(boolean disabled){
        if(modulesDisabled==disabled)return;
        double oldMaterial=material(),oldHealth=turretService(1);int oldCapacity=(int)Math.round(turretService(2));
        modulesDisabled=disabled;
        upgradeStanding("material",oldMaterial);
        double healthChange=turretService(1)-oldHealth;int capacityChange=(int)Math.round(turretService(2))-oldCapacity;
        for(var e:level.getAllEntities())if(e instanceof TurretEntity t&&t.isAlive()&&t.defense()&&BaseDefenseSupplies.active(t.owner())){
            var a=t.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if(a!=null){double before=t.getMaxHealth(),after=Math.max(1,before+healthChange);float hp=t.getHealth();a.setBaseValue(after);t.setHealth((float)(hp*after/before));}
            t.shiftModuleCapacity(capacityChange);
        }
        int bonus=0;var fortify=config.module("fortify");
        if(!disabled&&fortify!=null)for(int i=0;i<Math.min(moduleLevel("fortify"),fortify.levels.size());i++)bonus+=Math.max(1,Math.round((float)Math.round(fortify.levels.get(i).value)/objectives.sites().size()));
        objectives.moduleFortify(bonus);maxHealth=objectives.maximum();health=objectives.health();
        supplyClock=feeClock=0;
        announce(disabled?"정전 · 송신탑 모듈 60초간 비활성화":"전력 복구 · 송신탑 모듈 재활성화");
    }
    /** Puts a newly bought 신소재 / AS 서비스 level on everything already standing. */
    private void upgradeStanding(String id,double oldMaterial){
        if(id.equals("material")){
            double ratio=material()/oldMaterial;supplies.rescaleArmor(ratio);
            for(var e:level.getAllEntities()){
                if(e instanceof BaseDefenseFacility f&&f.isAlive()&&supplies.owns(f)||e instanceof DeployableEntity d&&d.isAlive()&&d.wall()&&BaseDefenseSupplies.active(d.owner()))
                    rescale((net.minecraft.world.entity.LivingEntity)e,ratio,0);
            }
        }else if(id.equals("turret_service")){
            int level=moduleLevel(id);
            for(var e:this.level.getAllEntities())if(e instanceof TurretEntity t&&t.isAlive()&&t.defense()&&BaseDefenseSupplies.active(t.owner())){
                if(level==1)rescale(t,1,turretService(1));
                if(level==2)t.addCapacity(turretCapacityBonus());
            }
        }
    }
    private static void rescale(net.minecraft.world.entity.LivingEntity e,double ratio,double add){
        var attribute=e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);if(attribute==null)return;
        float health=e.getHealth();attribute.setBaseValue(attribute.getBaseValue()*ratio+add);e.setHealth((float)Math.min(e.getMaxHealth(),health*ratio+add));
    }
    private static String number(double d){return d==Math.rint(d)?String.valueOf((long)d):String.format(Locale.ROOT,"%.1f",d);}
    /** What level {@code index} (0-based) of a module does, for the shop. */
    private String effect(BaseDefenseConfig.Module m,int index){
        var l=m.levels.get(index);
        return switch(m.id){
            case "fortify"->{double total=0;for(int i=0;i<=index;i++)total+=m.levels.get(i).value;yield "송신탑 체력 총합 +"+number(l.value)+" ("+number(BaseDefenseObjectives.baseTotal()+total)+")";}
            case "regen"->"모든 송신탑 초당 체력 +"+number(l.value);
            case "supply"->"웨이브 중 "+number(l.interval)+"초마다 사용 중인 무기 탄창 1개 지급";
            case "medic"->"송신탑 "+number(l.radius)+"블록 안 플레이어 초당 체력 +"+number(l.value);
            case "discount"->"주무기·보조무기·탄약 가격 "+number(l.value)+"% 인하";
            case "bounty"->"몹 처치 골드 +"+number(l.value)+"%";
            case "coin"->"라운드 종료 시 잔고가 "+number(l.min)+"%~"+number(l.max)+"%로 갱신";
            case "module_discount"->"모든 모듈 업그레이드 비용 "+number(l.value)+"% 인하";
            case "material"->{double before=index==0?100:m.levels.get(index-1).value;yield "방벽·건설 블록·방탄복 내구성 +"+number(l.value-before)+"% ("+number(l.value)+"%)";}
            case "turret_service"->index==0?"터렛 체력 +"+number(l.value):index==1?"터렛 최대 탄약 용량 +"+number(l.value):"터렛 수리 속도 "+number(l.value)+"배";
            case "spotlight"->index==0?"송신탑 "+number(l.radius)+"블록 안을 조명으로 밝힘"
                    :index==1?"자외선 램프 · 조명 안의 은신 몹을 드러냄"
                    :"눈부신 빛 · 조명 안의 적 이동속도·공격속도 "+number(l.value)+"% 감소";
            case "broadcast_fee"->"송신탑이 "+number(l.radius)+"블록 안 무작위 적 "+l.targets+"명에게 "+number(l.interval)+"초마다 레이저 피해 "+number(l.value);
            default->"";
        };
    }
    private void moduleRows(List<BaseDefenseShop.Row> rows,boolean near,long balance){
        int n=0;
        for(var m:config.modules){
            n++;int level=moduleLevel(m.id),max=m.levels.size();boolean maxed=level>=max;
            int price=maxed?0:modulePrice(m.levels.get(level));
            String now=level==0?"미설치":"현재: "+effect(m,level-1);
            String description=(maxed?"최대 레벨 · ":"다음 Lv."+(level+1)+": "+effect(m,level)+" · ")+now;
            if(modulesDisabled)description="정전 중 · 전력 복구 후 효과 적용 · "+description;
            rows.add(new BaseDefenseShop.Row("upgrade","module:"+m.id,String.format(Locale.ROOT,"[%02d] %s Lv.%d/%d",n,m.name,level,max),description,
                    price,1,level,maxed,near&&!maxed&&affordable(balance,price)));
        }
    }
    private void buyModule(ServerPlayer p,String id){
        var m=config.module(id);if(m==null)throw new IllegalArgumentException("알 수 없는 송신탑 모듈입니다.");
        int level=moduleLevel(id);if(level>=m.levels.size())throw new IllegalArgumentException(m.name+"은(는) 최대 레벨입니다.");
        var next=m.levels.get(level);int price=modulePrice(next);
        if(!affordable(teamMoney,price))throw new IllegalArgumentException("팀 자금이 부족합니다. 필요 $"+price);
        teamMoney-=price;count(p.getUUID(),"spent",price);count(p.getUUID(),"purchase:module:"+id,1);count(null,"module:"+id,1);
        receipt(p,m.name+" Lv."+(level+1),price);
        double oldMaterial=material();
        moduleLevels.put(id,level+1);
        upgradeStanding(id,oldMaterial);
        if(id.equals("fortify")&&!modulesDisabled){objectives.fortify((int)Math.round(next.value));maxHealth=objectives.maximum();health=objectives.health();}
        for(var other:players())other.displayClientMessage(Component.literal("송신탑 모듈 · "+m.name+" Lv."+(level+1)+" · "+effect(m,level)+" · "+p.getGameProfile().getName()),true);
    }
    /** Every second, day and night: 자가 수리, 적십자 구호현장 and 스포트라이트. */
    private void modulesEverySecond(){
        spotlight();
        int regen=(int)Math.round(moduleValue("regen"));
        if(regen>0){for(var site:objectives.sites())if(site.health>0&&site.health<site.maximum)objectives.repair(site,regen);health=objectives.health();}
        var medic=moduleAt("medic");
        if(medic!=null&&medic.value>0){
            double r2=medic.radius*medic.radius;
            var everyone=new ArrayList<net.minecraft.world.entity.LivingEntity>(living());everyone.addAll(livingBots());
            for(var p:everyone)if(!dead.contains(p.getUUID())&&p.getHealth()<p.getMaxHealth()&&objectives.sites().stream().anyMatch(s->s.health>0&&p.distanceToSqr(s.position)<=r2)){
                p.heal((float)medic.value);
                if(elapsed%40==0)level.sendParticles(ParticleTypes.HEART,p.getX(),p.getY()+2,p.getZ(),1,.2,.1,.2,0);
            }
        }
    }
    /** Every tick of a night: 보급 전문가 and the 수신료 broadcast. */
    private void modulesInWave(){
        var supply=moduleAt("supply");
        if(supply!=null&&++supplyClock>=Math.max(20,(int)Math.round(supply.interval*20))){supplyClock=0;for(var p:living())if(!dead.contains(p.getUUID()))giveMagazine(p);for(var bot:livingBots())botMagazine(bot.getUUID());}
        var fee=moduleAt("broadcast_fee");
        if(fee!=null&&++feeClock>=Math.max(10,(int)Math.round(fee.interval*20))){feeClock=0;broadcastFee(fee);}
    }
    /** 보급 전문가: one magazine (or round) for the bought weapon in hand; the primary when the laser pistol is held. */
    private void giveMagazine(ServerPlayer p){
        var weapons=bought.get(p.getUUID());if(weapons==null)return;
        boolean bonusSecondary=weapons[1]!=null&&!supplies.selected(p.getUUID());
        int index=bonusSecondary&&p.getMainHandItem()==LobbyManager.issuedStack(p,40)?1:weapons[0]!=null?0:bonusSecondary?1:-1;
        if(index<0||index==0&&durable(weapons[index]))return;
        addAmmo(p,index,unit(weapons[index]));count(p.getUUID(),"moduleMagazines",1);
        p.displayClientMessage(Component.literal("보급 전문가 · "+weapons[index].name()+" 탄창 +1"),true);
    }
    /** 보급 전문가 for a bot: one magazine for its bought primary (or bought secondary gun). */
    private void botMagazine(UUID id){
        var k=botKits.get(id);if(k==null)return;
        int index=k.primary!=null?0:k.secondary!=null&&BaseDefenseSupplies.product(k.secondary.id())==null?1:-1;if(index<0)return;
        BotManager.defenseSync(id);
        var w=index==0?k.primary:k.secondary;
        if(index==0&&durable(w))return;
        k.ammo[index*2+1]=(int)Math.min(Integer.MAX_VALUE,(long)k.ammo[index*2+1]+unit(w));count(id,"moduleMagazines",1);
        BotManager.defenseAmmo(id);
    }
    private final BaseDefenseSpotlight lights;
    /**
     * 스포트라이트: Lv.1 lights the ground around every standing tower, Lv.2 (UV) reveals invisible zombies in that
     * light, Lv.3 dazzles every enemy in it (movement and attack rate cut by the level's value %). Off in a blackout.
     */
    private void spotlight(){
        var m=config.module("spotlight");int lv=modulesDisabled||m==null?0:Math.min(moduleLevel("spotlight"),m.levels.size());
        double radius=lv>0?m.levels.get(lv-1).radius:0;
        lights.update(objectives.sites(),lv>0,radius);
        if(lv<2)return;
        double r2=radius*radius,slow=lv>=3?m.levels.get(lv-1).value:0;
        for(var enemy:enemies){
            if(!enemy.isAlive()||enemy.isRemoved())continue;
            if(objectives.sites().stream().noneMatch(s->s.health>0&&enemy.distanceToSqr(s.position)<=r2))continue;
            enemy.reveal();
            if(slow>0)enemy.dazzle(slow,30);
        }
    }
    /** TV가 없어도 납부하는 수신료의 가치: every standing tower lasers random enemies in its radius. */
    private void broadcastFee(BaseDefenseConfig.ModuleLevel fee){
        double r2=fee.radius*fee.radius;var random=new Random(level.random.nextLong());
        for(var site:objectives.sites()){
            if(site.health<=0)continue;
            var near=new ArrayList<>(enemies.stream().filter(e->e.isAlive()&&!e.isRemoved()&&!e.stealthed()&&e.distanceToSqr(site.position)<=r2).toList());
            Collections.shuffle(near,random);
            var top=site.position.add(0,3,0);
            for(var enemy:near.subList(0,Math.min(fee.targets,near.size()))){
                // A laser from the tower top (the LAS-5 beam effect), with a spark burst where it lands.
                var to=enemy.position().add(0,enemy.getBbHeight()/2,0);
                GungangNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.NEAR.with(()->new net.minecraftforge.network.PacketDistributor.TargetPoint(top.x,top.y,top.z,96,level.dimension())),
                        new GungangNetwork.Las5Shot(-1,top.x,top.y,top.z,to.x,to.y,to.z));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,to.x,to.y,to.z,6,.15,.15,.15,.05);
                level.playSound(null,top.x,top.y,top.z,TurretSounds.SHOT.get(),net.minecraft.sounds.SoundSource.BLOCKS,1.2f,1.25f+level.random.nextFloat()*.1f);
                int immunity=enemy.invulnerableTime;enemy.invulnerableTime=0;
                try{enemy.hurt(level.damageSources().magic(),(float)fee.value);}finally{enemy.invulnerableTime=immunity;}
                count(null,"broadcastFeeHits",1);
            }
        }
    }
    /** 비버니 코인: the balance after a round becomes min..max % of itself. */
    private void beaverCoin(){
        var coin=moduleAt("coin");if(coin==null||teamMoney<=0)return;
        double pct=coin.min+level.random.nextDouble()*(coin.max-coin.min);
        long delta=Math.round(teamMoney*pct/100)-teamMoney;
        if(delta>0)earn(delta);else teamMoney+=delta;
        count(null,"coinDelta",delta);
        announce(String.format(Locale.ROOT,"비버니 코인 · 잔고 %.1f%% · %s$%d · 팀 자금 $%d",pct,delta>=0?"+":"-",Math.abs(delta),teamMoney));
    }
    /** Right-click on a tower block: its health and the team's tower modules. */
    public void towerUse(ServerPlayer p,net.minecraft.core.BlockPos pos){
        var site=objectives.sites().stream().filter(s->s.block.equals(pos)).findFirst().orElse(null);if(site==null)return;
        var parts=new ArrayList<String>();for(var m:config.modules){int l=moduleLevel(m.id);if(l>0)parts.add(m.name+" "+l);}
        p.displayClientMessage(Component.literal("송신탑 "+site.name()+" "+Math.max(0,site.health)+"/"+site.maximum+" · "+(parts.isEmpty()?"모듈 없음 · 상점 송신탑 모듈 탭에서 업그레이드":String.join(" · ",parts))),true);
    }
    /** The teammate (name) who already bought weapon {@code id} in that slot, or "": bought weapons are one per team. */
    private String holder(ServerPlayer p,boolean primary,String id){
        // The default primary (laser pistol) is everyone's: never "taken".
        if(defaultPrimary!=null&&defaultPrimary.id().equals(id))return "";
        for(var entry:bought.entrySet()){
            if(entry.getKey().equals(p.getUUID())||!members.contains(entry.getKey()))continue;
            var w=entry.getValue()[primary?0:1];
            boolean holds=w!=null&&w.id().equals(id)||(primary?ownedPrimaries:ownedSecondaries).getOrDefault(entry.getKey(),new LinkedHashMap<>()).containsKey(id);
            if(holds){var other=server.getPlayerList().getPlayer(entry.getKey());return other!=null?other.getGameProfile().getName():"팀원";}
        }
        for(var entry:botKits.entrySet()){var w=primary?entry.getValue().primary:entry.getValue().secondary;if(w!=null&&w.id().equals(id))return BotManager.name(entry.getKey());}
        return "";
    }
    // ---- TAB statistics: damage to enemies, healing, assist credit ----
    private final Map<BaseDefenseSoldier,Set<UUID>> attackers=new WeakHashMap<>();
    /** Damage a participant dealt to an enemy, capped by the health it had left. */
    public void damaged(net.minecraft.world.entity.LivingEntity p,BaseDefenseSoldier enemy,float amount){
        if(!member(p)||amount<=0)return;
        float actual=Math.min(amount,Math.max(0,enemy.getHealth()));if(actual<=0)return;
        count(p.getUUID(),"damageMilli",Math.round(actual*1000));attackers.computeIfAbsent(enemy,e->new HashSet<>()).add(p.getUUID());
    }
    /** Any damage that is not the map's own (fall, void, walls, drowning) marks the enemy as attacked. */
    public void struck(BaseDefenseSoldier enemy,net.minecraft.world.damagesource.DamageSource source){
        var d=deployments.get(enemy);if(d==null)return;
        if(source.is(net.minecraft.world.damagesource.DamageTypes.FALL)||source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
            ||source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)||source.is(net.minecraft.world.damagesource.DamageTypes.DROWN)
            ||source.is(net.minecraft.world.damagesource.DamageTypes.CRAMMING)||source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL))return;
        d.attacked=true;
    }
    /**
     * An enemy in a death zone block or fallen off the map (well below its nearest tower): one never attacked is
     * spawned again on open ground; one already attacked dies (its kill credit goes to the last attacker).
     * Returns true when the enemy was handled.
     */
    private boolean fallen(BaseDefenseSoldier enemy,Deployment d){
        var site=objectives.nearest(enemy.position());
        if(!DeathZoneBlock.touching(enemy)&&enemy.getY()>=site.position.y-14&&enemy.getY()>=level.getMinBuildHeight())return false;
        if(d.attacked){enemy.kill();return true;}
        if(randomGround(enemy)){enemy.getNavigation().stop();enemy.setDeltaMovement(Vec3.ZERO);d.stalled=0;d.last=enemy.position();enemy.fallDistance=0;count(null,"spawnCorrections",1);}
        return true;
    }
    /**
     * TAB 힐량: health (or defibrillator bonus health) a participant gave to another participant, as it actually landed.
     * Healing oneself (potions, regeneration, a tower module) is not counted.
     */
    public void healedBy(UUID healer,net.minecraft.world.entity.LivingEntity target,float amount){
        if(healer==null||amount<=0||healer.equals(target.getUUID())||!members.contains(healer)||!member(target))return;
        count(healer,"healMilli",Math.round(amount*1000));
    }
    /** {@link #healedBy} for the running match, if any. */
    static void healCredit(net.minecraft.world.entity.Entity healer,net.minecraft.world.entity.LivingEntity target,float amount){
        var m=MatchManager.baseDefense();if(m!=null&&healer!=null)m.healedBy(healer.getUUID(),target,amount);
    }
    /**
     * Health a weapon drained into its own wielder (38 vampire knives' lifesteal): counts toward the wielder's healing,
     * unlike other self-heals (potions), which {@link #healedBy} leaves out.
     */
    static void lifestealCredit(net.minecraft.world.entity.LivingEntity wielder,float amount){
        var m=MatchManager.baseDefense();
        if(m!=null&&amount>0&&m.members.contains(wielder.getUUID())&&m.member(wielder))m.count(wielder.getUUID(),"healMilli",Math.round(amount*1000));
    }
    static void healCredit(UUID healer,net.minecraft.world.entity.LivingEntity target,float amount){
        var m=MatchManager.baseDefense();if(m!=null)m.healedBy(healer,target,amount);
    }
    /** Ammunition pricing is independent of the weapon purchase price. */
    int ammoPrice(boolean primary,Loadouts.Weapon w){return config.ammoPrice(primary,w.id());}
    private List<Loadouts.Weapon> primaryCatalog(){
        var result=new ArrayList<>(catalog.primary());
        if(result.stream().noneMatch(w->w.id().equals("88")))catalog.secondary().stream().filter(w->w.id().equals("88")).findFirst().ifPresent(result::add);
        return result;
    }
    /** Whether ammunition can be bought for {@code w}: TaCZ guns, the compound bow and own-magazine weapons. Others (toe, moon staff) have none. */
    private static boolean rationed(Loadouts.Weapon w){
        var stack=w==null?ItemStack.EMPTY:w.stack();
        return stack.hasTag()&&stack.getTag().contains("GunId")||CompoundBow.isBow(stack)||DefenseReserve.custom(stack);
    }
    private boolean durable(Loadouts.Weapon w){return w!=null&&config.weaponDurability.getOrDefault(w.id(),0)>0;}
    private int durabilityLeft(Loadouts.Weapon w,int stored){int max=config.weaponDurability.get(w.id());return stored<0?max:Math.max(0,Math.min(max,stored));}
    private int weaponRepairPrice(Loadouts.Weapon w,int stored){
        int max=config.weaponDurability.get(w.id()),missing=max-durabilityLeft(w,stored);
        return (int)Math.ceil(config.weaponRepairPrices.getOrDefault(w.id(),0)*(double)missing/max*(1-Math.max(0,Math.min(100,moduleValue("discount")))/100));
    }
    private String ammoUnitLabel(Loadouts.Weapon w){int n=unit(w);return config.ammoUnits.containsKey(w.id())||config.perRound(w.id())?n+"발":magazines(w)+"탄창 ("+n+"발)";}
    // ---- team receipt ----
    private static final int RECEIPT_ROWS=60;
    private final int createdTick;
    private long earned,spentTotal;
    private final ArrayDeque<BaseDefenseShop.Entry> receipt=new ArrayDeque<>();
    private final Map<String,long[]> itemSpending=new LinkedHashMap<>();
    /** Every income into the team balance (starting money, kills, wave/mission rewards). */
    private void earn(long amount){teamMoney+=amount;earned+=amount;}
    private String clock(){int s=Math.max(0,(server.getTickCount()-createdTick)/20);return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    private void receipt(ServerPlayer p,String item,long price){
        spentTotal+=price;var totals=itemSpending.computeIfAbsent(item,k->new long[2]);totals[0]++;totals[1]+=price;
        String name=p.getGameProfile().getName(),time=clock();
        // Every purchase of one item by one player is a single line with a count and the total paid; buying it again
        // moves the line to the top with the latest time.
        BaseDefenseShop.Entry previous=null;
        for(var it=receipt.iterator();it.hasNext();){var e=it.next();if(e.player().equals(name)&&e.item().equals(item)){previous=e;it.remove();break;}}
        receipt.addLast(new BaseDefenseShop.Entry(time,name,item,previous==null?1:previous.count()+1,(previous==null?0:previous.price())+price));
        while(receipt.size()>RECEIPT_ROWS)receipt.pollFirst();
    }
    private BaseDefenseShop.Receipt receiptView(){
        var top=itemSpending.entrySet().stream().sorted((a,b)->Long.compare(b.getValue()[1],a.getValue()[1])).limit(5)
                .map(e->new BaseDefenseShop.Top(e.getKey(),(int)e.getValue()[0],e.getValue()[1])).toList();
        var entries=new ArrayList<>(receipt);Collections.reverse(entries);
        return new BaseDefenseShop.Receipt(entries,earned,spentTotal,top);
    }
    public UUID session(){return session;}
    public BaseDefenseFacilities facilities(){return facilities;}
    public Vec3 basePosition(){return base();}
    public boolean protectedPlacement(Vec3 point){
        var spawn=map.alphaSpawn();
        return objectives.sites().stream().anyMatch(site->site.position.distanceToSqr(point)<9)||point.distanceToSqr(spawn.x(),spawn.y(),spawn.z())<9
                ||plan.entrances().stream().anyMatch(e->point.distanceToSqr(e.spawn().vector())<36);
    }
    private final Loadouts.Weapon defaultPrimary;
    private final Map<BaseDefenseSoldier,Deployment> deployments=new IdentityHashMap<>();
    private static final TicketType<net.minecraft.world.level.ChunkPos> TICKET=TicketType.create("gungang_base_defense",Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),40);
    private final Set<net.minecraft.world.level.ChunkPos> chunks=new HashSet<>();
    private static final class Deployment {
        final BaseDefensePlan.Entrance entrance;
        int waypoint,stalled;
        /** Damaged by anything but the map (falls, walls, the void): from then on it is never moved, only killed. */
        boolean warned,attacked;
        Vec3 last;
        Deployment(BaseDefensePlan.Entrance entrance,Vec3 position){this.entrance=entrance;last=position;}
    }
    /** Participants of this session (kept through disconnects) and the team's one shared balance. */
    private final Set<UUID> members=new LinkedHashSet<>();
    private long teamMoney;
    /**
     * Bought-weapon ammunition per player, kept across respawns and re-issues: {loaded, reserve} for the primary then
     * the secondary. Loaded -1 means a full magazine (fresh weapon). Reserve is TaCZ dummy ammo, or the compound
     * bow's arrow count; only purchases (and the supply station) add to it.
     */
    private final Map<UUID,int[]> ammo=new HashMap<>();
    private final Map<UUID,Loadouts.Weapon[]> bought=new HashMap<>();
    /**
     * Primaries each player has bought (equipped or not), with the ammunition {loaded, reserve} of those not in hand.
     * Buying adds one here; the shop's equip button puts it in hand (bought[0]) and stores the previous one's rounds.
     */
    private final Map<UUID,LinkedHashMap<String,int[]>> ownedPrimaries=new HashMap<>(),ownedSecondaries=new HashMap<>();
    private LinkedHashMap<String,int[]> owned(UUID id){return owned(id,true);}
    private LinkedHashMap<String,int[]> owned(UUID id,boolean primary){return (primary?ownedPrimaries:ownedSecondaries).computeIfAbsent(id,k->new LinkedHashMap<>());}
    /** Puts a bought weapon in hand (slot 0 primary, off hand secondary); the one it replaces keeps its rounds for later. */
    void equipWeapon(ServerPlayer p,String id,boolean primary){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||dead(p.getUUID()))throw new IllegalArgumentException("살아 있을 때 장착할 수 있습니다.");
        String slotName=primary?"주무기":"보조무기";int index=primary?0:1;
        var mine=owned(p.getUUID(),primary);if(!mine.containsKey(id))throw new IllegalArgumentException("먼저 이 "+slotName+"를 구매하세요.");
        var weapons=bought.get(p.getUUID());var current=weapons[index];
        if(current!=null&&current.id().equals(id)&&(primary||!supplies.selected(p.getUUID())))throw new IllegalArgumentException("이미 장착 중인 "+slotName+"입니다.");
        var weapon=(primary?primaryCatalog():catalog.secondary()).stream().filter(w->w.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("구매 가능한 무기 ID가 아닙니다."));
        syncAmmo(p);var state=ammo.get(p.getUUID());
        if(current!=null&&!current.id().equals(id))mine.put(current.id(),new int[]{state[index*2],state[index*2+1]});
        if(current==null||!current.id().equals(id)){int[] stored=mine.get(id);state[index*2]=stored[0];state[index*2+1]=stored[1];}
        weapons[index]=weapon;
        if(primary)switched.remove(p.getUUID());else supplies.deselect(p);
        LobbyManager.grantDefenseWeapon(p,weapon,primary?0:40);applyAmmo(p,index);
        // The bought primary took the laser pistol's slot: the pistol moves beside it.
        if(primary&&defaultPrimary!=null&&LobbyManager.issuedStack(p,LASER_SLOT).isEmpty())LobbyManager.grantDefenseWeapon(p,defaultPrimary,LASER_SLOT);
    }
    /** Back to the default primary (laser pistol): the bought one in hand is put away with its rounds. */
    void unequipPrimary(ServerPlayer p){
        var weapons=bought.get(p.getUUID());if(weapons==null||weapons[0]==null)return;
        syncAmmo(p);var state=ammo.get(p.getUUID());
        owned(p.getUUID(),true).put(weapons[0].id(),new int[]{state[0],state[1]});weapons[0]=null;state[0]=-1;state[1]=0;
        switched.remove(p.getUUID());
    }
    private final List<BaseDefenseSoldier> enemies=new ArrayList<>();
    private int wave=1,remaining=WAVE_TICKS,health,maxHealth,elapsed,kills,totalKills;
    /** Client HUD data: each tower's health (A, B, ... in order), enemies on the field, kills this match, team money. */
    public record View(List<SiteView> sites,int field,int killed,long money,int wave,int waves,boolean resting,
                       List<RosterLine> roster,int totalMobs,long killReward,int waveReward,int missionReward,int sideReward,
                       int missionKills,int missionQuota,boolean missionDone,
                       List<Stat> stats,String mapId,MapPreviewArea previewArea,List<Marker> players,List<Enemy> enemies,List<BaseDefenseMissions.View> missions,List<Boss> bosses) {
        public View(List<SiteView> sites,int field,int killed,long money,int wave,int waves,boolean resting,List<RosterLine> roster,int totalMobs,long killReward,int waveReward,int missionReward,int sideReward,int missionKills,int missionQuota,boolean missionDone){
            this(sites,field,killed,money,wave,waves,resting,roster,totalMobs,killReward,waveReward,missionReward,sideReward,missionKills,missionQuota,missionDone,List.of(),"",null,List.of(),List.of(),List.of(),List.of());
        }
    }
    public record SiteView(int index,int health,int maximum,double x,double z) {
        public SiteView(int index,int health,int maximum){this(index,health,maximum,0,0);}
    }
    /** TAB statistics per participant: enemy kills, deaths, assists, damage to enemies and health healed. */
    public record Stat(String id,String name,int kills,int deaths,int assists,double damage,double healing,boolean dead,float armor) {
        public Stat(String id,String name,int kills,int deaths,int assists,double damage,double healing,boolean dead){this(id,name,kills,deaths,assists,damage,healing,dead,0);}
    }
    /** Minimap: a participant (x, z, facing) or an enemy (boss: drawn larger). */
    public record Marker(String id,double x,double z,float yaw) {}
    public record Enemy(double x,double z,boolean boss) {}
    /** A living boss for the HUD's boss bars, oldest spawn first (the client reads live health from the entity when it is in range). */
    public record Boss(int entity,String label,int health,int maximum) {}
    /** One kind in the shown round: spawns, and every unit the kind brings (a large slime splits into 2, then 4). */
    public record RosterLine(String label,int count,int units,long reward) {}
    public View view(){
        // The shown round: the running night, or during the day / before wave 1 the night that comes next.
        int players=started?rosterPlayers:Math.max(1,members.size());
        var counts=new EnumMap<BaseDefenseRoster.Kind,Integer>(BaseDefenseRoster.Kind.class);
        for(var kind:BaseDefenseRoster.round(wave,players))counts.merge(kind,1,Integer::sum);
        var roster=new ArrayList<RosterLine>();int total=0;long killReward=0;
        for(var entry:counts.entrySet()){
            var kind=entry.getKey();int count=entry.getValue();
            boolean slime=kind==BaseDefenseRoster.Kind.SLIME;
            int units=slime?count*7:count;long reward=slime?count*4L*bounty(kind.reward):(long)count*bounty(kind.reward); // slime: only the 4 smallest pay
            roster.add(new RosterLine(kind.label,count,units,reward));total+=units;killReward+=reward;
        }
        if(missions.hasGolden(wave)){roster.add(new RosterLine("미니 황금 슬라임",1,1,0));total++;}
        var stats=new ArrayList<Stat>();
        for(var id:members)stats.add(new Stat(id.toString(),record.name(id),(int)record.counter(id,"kills"),(int)record.counter(id,"deaths"),(int)record.counter(id,"assists"),
                record.counter(id,"damageMilli")/1000.0,record.counter(id,"healMilli")/1000.0,dead.contains(id),supplies.armor(id)));
        stats.sort(Comparator.comparingInt(Stat::kills).reversed().thenComparing(Comparator.comparingDouble(Stat::damage).reversed()));
        var markers=new ArrayList<Marker>();
        for(var p:living())markers.add(new Marker(p.getUUID().toString(),p.getX(),p.getZ(),p.getYRot()));
        for(var b:livingBots())markers.add(new Marker(b.getUUID().toString(),b.getX(),b.getZ(),b.getYRot()));
        var foes=new ArrayList<Enemy>();
        for(var e:enemies)if(e.isAlive()&&!e.isRemoved()&&foes.size()<200)foes.add(new Enemy(e.getX(),e.getZ(),e.kind().boss()));
        return new View(objectives.sites().stream().map(s->new SiteView(s.index,Math.max(0,s.health),s.maximum,s.position.x,s.position.z)).toList(),
                (int)enemies.stream().filter(e->e.isAlive()&&!e.isRemoved()).count(),totalKills,teamMoney,wave,WAVES,!started||resting,
                roster,total,killReward,waveReward(wave),missions.killReward(wave),missions.sideReward(wave),Math.min(kills,quota()),quota(),missions.killDone(),
                stats,map.id(),map.previewArea(),markers,foes,missions.view(wave),bosses());
    }
    private List<Boss> bosses(){
        var list=new ArrayList<Boss>();
        for(var e:enemies)if(e.isAlive()&&!e.isRemoved()&&e.kind().boss())list.add(new Boss(e.getId(),e.kind().label,(int)Math.ceil(e.getHealth()),(int)Math.ceil(e.getMaxHealth())));
        list.sort(Comparator.comparingInt(Boss::entity));
        return list;
    }
    private int spawnClock,blockedSince=-1;
    private boolean spawnWarning;
    private boolean started,resting,closed;
    private boolean spawnStopped;
    private int rosterPlayers,totalScheduled,spawnedScheduled;
    private final ArrayDeque<BaseDefenseRoster.Kind> pending=new ArrayDeque<>();
    private record Burn(net.minecraft.world.entity.LivingEntity target,BaseDefenseSoldier owner,double damage,long next,int remaining){}
    private final Map<UUID,Burn> burns=new HashMap<>();
    private void prepareRoster(){
        var list=BaseDefenseRoster.round(wave,rosterPlayers);Collections.shuffle(list,new Random(level.random.nextLong()));
        list.sort(Comparator.comparing(kind->!kind.boss())); // bosses (mega zombies) open the wave; the rest stay shuffled
        pending.clear();pending.addAll(list);totalScheduled=list.size();spawnedScheduled=0;spawnClock=0;
    }
    /** Burns {@code target} for {@code damage} once a second, {@code seconds} times. */
    public void burn(net.minecraft.world.entity.LivingEntity target,BaseDefenseSoldier owner,double damage,int seconds){if(seconds>0&&damage>0)burns.put(target.getUUID(),new Burn(target,owner,damage,level.getGameTime()+20,seconds));}
    private void tickBurns(){
        long now=level.getGameTime();
        for(var burn:List.copyOf(burns.values())){
            var target=burn.target();
            if(!target.isAlive()||target.isRemoved()||target.isSpectator()||target.level()!=level){burns.remove(target.getUUID());continue;}
            if(now<burn.next())continue;
            level.sendParticles(ParticleTypes.FLAME,target.getX(),target.getY()+1,target.getZ(),8,.3,.4,.3,0);
            int immunity=target.invulnerableTime;target.invulnerableTime=0;
            try{CombatRules.quietly(()->target.hurt(level.damageSources().mobAttack(burn.owner()),(float)burn.damage()));}
            finally{target.invulnerableTime=immunity;}
            if(burn.remaining()<=1)burns.remove(target.getUUID());
            else burns.put(target.getUUID(),new Burn(target,burn.owner(),burn.damage(),now+20,burn.remaining()-1));
        }
    }
    public void explode(BaseDefenseSoldier enemy){
        if(closed||resting||!deployments.containsKey(enemy))return;
        double blast=config.combat.creeperBlastRadius;
        for(var target:level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,enemy.getBoundingBox().inflate(blast),e->!(e instanceof BaseDefenseSoldier)&&!e.isSpectator()&&e.isAlive()))
            if(enemy.distanceToSqr(target)<=blast*blast&&enemy.hasLineOfSight(target))target.hurt(level.damageSources().explosion(enemy,enemy),(float)enemy.damage());
        for(var site:objectives.sites())if(site.health>0&&enemy.distanceToSqr(site.position)<=blast*blast)damageBase(site,(int)Math.ceil(enemy.damage()*missions.damageMultiplier()));
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,enemy.getX(),enemy.getY(),enemy.getZ(),1,0,0,0,0);
        level.playSound(null,enemy.blockPosition(),net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.HOSTILE,2,1);
    }
    private void damageBase(BaseDefenseObjectives.Site site,int amount){boolean alive=site.health>0;int actual=objectives.damage(site,amount);health=objectives.health();count(null,"baseDamage",actual);if(alive&&site.health<=0)announce("송신탑 "+site.name()+" 함락!");}

    public BaseDefenseMatch(MinecraftServer server,ArenaMap map){
        this.server=server;this.map=map;config=BaseDefenseConfig.load();createdTick=server.getTickCount();
        // Everything editable in base-defense.json beyond the economy: timing, enemy kinds and behaviour, rounds.
        active=config;
        WAVE_TICKS=config.timing.waveSeconds*20;PREPARATION_SECONDS=config.timing.preparationSeconds;
        SPAWN_STOP_TICKS=config.timing.spawnStopSeconds*20;MAX_SPAWN_GAP=config.timing.maxSpawnGapSeconds*20;
        BaseDefenseRoster.configure(config);BaseDefenseSoldier.configure(config.enemies);
        remaining=WAVE_TICKS;
        level=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,new net.minecraft.resources.ResourceLocation(map.dimension())));
        if(level==null)throw new IllegalArgumentException("기지방어 차원이 없습니다.");
        try{catalog=WeaponToggles.filter(Loadouts.load());}catch(java.io.IOException e){throw new IllegalArgumentException("기지방어 무기 설정을 읽을 수 없습니다.",e);}
        plan=BaseDefensePlan.load(map,config);
        validatePoint(plan.base(),"base");
        for(var entrance:plan.entrances())for(var p:BaseDefensePlan.points(entrance))validatePoint(p,"진입로 "+entrance.id());
        for(var w:plan.waves())for(var mission:w.missions())if(mission.location()!=null)validatePoint(mission.location(),"임무 "+mission.id());
        for(var point:plan.sites())validatePoint(point,"송신탑");
        objectives=new BaseDefenseObjectives(level,plan);maxHealth=objectives.maximum();health=objectives.health();
        // base-defense.json keeps its old key "defaultSecondary"; the laser pistol it names is now the default primary.
        defaultPrimary=config.defaultSecondary.isEmpty()?null:catalog.secondary().stream().filter(w->w.id().equals(config.defaultSecondary)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("기지방어 기본 주무기 '"+config.defaultSecondary+"'를 찾을 수 없습니다."));
        facilities=new BaseDefenseFacilities(this,level,config);
        supplies=new BaseDefenseSupplies(this,catalog);lights=new BaseDefenseSpotlight(level);
        missions=new BaseDefenseMissions(this,level,plan);
    }
    private void validatePoint(BaseDefensePlan.Point p,String label){
        var pos=net.minecraft.core.BlockPos.containing(p.vector());
        if(p.y()<level.getMinBuildHeight()||p.y()>level.getMaxBuildHeight()-2||!level.getWorldBorder().isWithinBounds(pos))
            throw new IllegalArgumentException("기지방어 "+map.id()+" / "+label+": 차원 높이 또는 월드 경계 밖 좌표 "+p);
    }
    public String details(){
        return status()+" · 설정 "+BaseDefensePlan.path(map.id())+" · 기지 "+plan.base()+" · 진입로 "+String.join(", ",plan.entrances().stream().map(BaseDefensePlan.Entrance::id).toList())
                +" · 고정 편성 / 시작 인원 "+(started?rosterPlayers:members.size())+" · 예정 "+totalScheduled+" · 출현 "+spawnedScheduled+" · 미출현 "+pending.size()
                +" · 이동 정체 "+deployments.values().stream().filter(d->d.stalled>=300).count()+"명";
    }
    public static ArenaMap arena(ArenaMap map){return new DeathmatchRules(16*210,100).arena(map);}
    public boolean participant(UUID id){return id!=null&&members.contains(id);}
    public boolean participant(ServerPlayer p){return members.contains(p.getUUID())&&LobbyManager.team(p.getUUID()).equals("ALPHA");}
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
    /** Bots defend within bots.guardRadius of a tower and gather within bots.gatherRadius for 텔레파시. */
    /**
     * The defending bots' mission. While 텔레파시 runs, everyone meets at one tower: the one the living players are
     * already closest to (all together), so the bots join them. Otherwise the bots spread over the standing towers by
     * slot and guard each within bots.guardRadius, contested while a soldier is inside.
     */
    BotObjective botObjective(int slot){
        var live=objectives.sites().stream().filter(s->s.health>0).toList();
        double guardRadius=config.bots.guardRadius,gatherRadius=config.bots.gatherRadius;
        if(live.isEmpty())return BotObjective.guard(base(),guardRadius,true);
        if(missions.gathering()){
            var humans=living().stream().filter(p->!dead.contains(p.getUUID())).toList();
            var meet=live.stream().min(Comparator.comparingDouble(s->humans.isEmpty()?s.position.distanceToSqr(base()):humans.stream().mapToDouble(p->p.distanceToSqr(s.position)).sum())).get();
            return new BotObjective("텔레파시 집결",new net.minecraft.world.phys.AABB(meet.position,meet.position).inflate(gatherRadius),meet.position,gatherRadius,
                    BotObjective.Stance.CONTEST,true,"송신탑 "+meet.name()+" 집결",BotObjective.Act.NONE,null);
        }
        var site=live.get(Math.floorMod(slot,live.size()));
        return guardObjective(site);
    }
    private BotObjective guardObjective(BaseDefenseObjectives.Site site){
        double radius=config.bots.guardRadius;
        boolean attacked=enemies.stream().anyMatch(e->e.isAlive()&&e.distanceToSqr(site.position)<radius*radius);
        return BotObjective.guard(site.position,radius,attacked);
    }
    /** Enemies within bots.swarmRange count toward a swarm; a boss counts as bots.swarmBossWeight. */
    private int swarm(Vec3 at){
        int weight=0;double range=config.bots.swarmRange;
        for(var e:enemies)if(e.isAlive()&&!e.isRemoved()&&e.distanceToSqr(at)<range*range)weight+=e.kind().boss()?config.bots.swarmBossWeight:1;
        return weight;
    }
    /**
     * 텔레파시 gathering is not worth dying for: a bot with a swarm around it, or headed for a meeting tower that is
     * swarmed while it is still outside, drops the mission and fights for its life (cover, retreat, healing, plain
     * engagement as scored without a mission) until the crowd thins.
     */
    boolean swarmed(BotObjective gathering,Vec3 bot){
        if(swarm(bot)>=config.bots.swarmAroundBot)return true;
        return !gathering.contains(bot)&&swarm(gathering.center())>=config.bots.swarmAtTower;
    }
    static boolean gatheringObjective(BotObjective mission){return mission!=null&&mission.label().equals("텔레파시 집결");}
    public void add(ServerPlayer p){
        record.add(p);
        if(members.add(p.getUUID())){earn(config.startingMoney);count(p.getUUID(),"startingContribution",config.startingMoney);}
        bought.putIfAbsent(p.getUUID(),new Loadouts.Weapon[2]);ammo.putIfAbsent(p.getUUID(),new int[]{-1,0,-1,0});
    }
    private void requireAlive(ServerPlayer p){if(!p.isAlive()||p.isSpectator()||dead(p.getUUID()))throw new IllegalArgumentException("살아 있을 때 장착할 수 있습니다.");}
    public void equip(ServerPlayer p){
        if(!participant(p))return;
        syncAmmo(p);switched.remove(p.getUUID()); // re-issued: the primary is back in hand
        LobbyManager.clearPlayerInventory(p);
        var weapons=bought.get(p.getUUID());
        for(int i=0;i<2;i++)if(weapons[i]!=null){LobbyManager.grantDefenseWeapon(p,weapons[i],i==0?0:40);applyAmmo(p,i);}
        // The laser pistol (unlimited) is everyone's default primary: in the primary slot until a primary is bought,
        // then beside it in the second hotbar slot, where an empty bought primary falls back to it.
        if(defaultPrimary!=null)LobbyManager.grantDefenseWeapon(p,defaultPrimary,weapons[0]==null?0:LASER_SLOT);
        supplies.equip(p);
        facilities.syncKits(p); // the supply station kit comes back after every re-issue
        sendShop(p,false,"",false); // hands the client this match's shop session, so the loadout key can open the shop
    }
    // ---- ammunition ----
    private static final String LOADED="GunCurrentAmmoCount",DUMMY="DummyAmmo";
    /** Hotbar slot of the laser pistol while a bought primary holds slot 0. */
    private static final int LASER_SLOT=1;
    private static int slotOf(int index){return index==0?0:40;}
    /** Rounds one ammo purchase adds: ammoUnits, one round for per-round weapons, else ammoMagazines full magazines. */
    private int unit(Loadouts.Weapon w){
        if(config.ammoUnits.containsKey(w.id()))return config.ammoUnits.get(w.id());
        if(config.perRound(w.id()))return 1;
        var tag=w.stack().getTag();int loaded=tag==null?0:tag.getInt(LOADED);
        return magazines(w)*Math.max(1,loaded);
    }
    private int magazines(Loadouts.Weapon w){return Math.max(1,config.ammoMagazines.getOrDefault(w.id(),1));}
    /** Writes the stored ammunition onto the issued stack (TaCZ dummy reserve, or the bow's arrow count). */
    private void applyAmmo(ServerPlayer p,int index){
        var stack=LobbyManager.issuedStack(p,slotOf(index));if(stack.isEmpty())return;
        var weapon=bought.get(p.getUUID())[index];
        if(index==0&&durable(weapon))BaseDefenseDurability.initialize(stack,weapon.id(),config);
        if(writeAmmo(stack,ammo.get(p.getUUID()),index))p.inventoryMenu.broadcastChanges();
    }
    /** Writes {loaded, reserve} of weapon {@code index} onto a stack; false when the item has nothing to ration. */
    private static boolean writeAmmo(ItemStack stack,int[] state,int index){
        var tag=stack.getOrCreateTag();
        if(BaseDefenseDurability.managed(stack)){
            int left=state[index*2]<0?BaseDefenseDurability.maximum(stack):Math.max(0,Math.min(BaseDefenseDurability.maximum(stack),state[index*2]));
            tag.putInt(BaseDefenseDurability.LEFT,left);state[index*2]=left;state[index*2+1]=0;return true;
        }
        if(CompoundBow.isBow(stack))tag.putInt(CompoundBow.LIMIT,state[index*2+1]);
        else if(DefenseReserve.custom(stack)){ // own magazine (shuriken, glue gun) and the bought reserve it reloads from
            if(state[index*2]>=0)tag.putInt(DefenseReserve.magazineKey(stack),state[index*2]);
            tag.putInt(DefenseReserve.KEY,state[index*2+1]);
        }
        else if(tag.contains(LOADED)){ // TaCZ gun: the loaded magazine and the dummy reserve it reloads from
            if(state[index*2]>=0)tag.putInt(LOADED,state[index*2]);
            tag.putInt(DUMMY,state[index*2+1]);
        }else return false;
        return true;
    }
    /** Reads what is left on a stack back into {loaded, reserve} of weapon {@code index}. */
    private static void readAmmo(ItemStack stack,int[] state,int index){
        if(stack.isEmpty()||!stack.hasTag()||stack.getTag().getBoolean("GunGangDefenseSupply"))return;
        var tag=stack.getTag();
        if(BaseDefenseDurability.managed(stack)){state[index*2]=BaseDefenseDurability.remaining(stack);return;}
        if(CompoundBow.isBow(stack)){if(tag.contains(CompoundBow.LIMIT))state[index*2+1]=tag.getInt(CompoundBow.LIMIT);return;}
        if(DefenseReserve.custom(stack)){
            String key=DefenseReserve.magazineKey(stack);if(tag.contains(key))state[index*2]=tag.getInt(key);
            if(tag.contains(DefenseReserve.KEY))state[index*2+1]=tag.getInt(DefenseReserve.KEY);return;
        }
        if(tag.contains(LOADED))state[index*2]=tag.getInt(LOADED);
        if(tag.contains(DUMMY))state[index*2+1]=tag.getInt(DUMMY);
    }
    /** Reads what the player has left on the issued stacks back into the stored state. */
    private void syncAmmo(ServerPlayer p){
        var state=ammo.get(p.getUUID());var weapons=bought.get(p.getUUID());if(state==null||weapons==null)return;
        for(int i=0;i<2;i++){
            if(weapons[i]==null)continue;
            readAmmo(LobbyManager.issuedStack(p,slotOf(i)),state,i);
        }
    }
    /**
     * Every defender down at once: each online participant is waiting out the wave dead, and nobody who dropped out
     * alive can still come back. Fails the match straight away instead of at the end of the wave.
     */
    private boolean allDown(){
        if(!started||resting)return false;
        var online=new ArrayList<UUID>(players().stream().map(ServerPlayer::getUUID).toList());online.addAll(botIds());
        if(online.isEmpty()||!online.stream().allMatch(dead::contains))return false;
        int now=server.getTickCount();
        return disconnected.entrySet().stream().noneMatch(e->now<e.getValue()&&!dead.contains(e.getKey()));
    }
    /**
     * Only the default primary (the laser pistol) never runs dry: its magazine is topped back up to the issued load
     * and its reserve kept full. Bought weapons stay rationed by purchases.
     */
    private void refillDefault(ServerPlayer p){
        var weapons=bought.get(p.getUUID());if(defaultPrimary==null||weapons==null)return;
        var stack=LobbyManager.issuedStack(p,weapons[0]==null?0:LASER_SLOT);var issued=defaultPrimary.stack().getTag();
        if(stack.isEmpty()||!stack.hasTag()||issued==null||!issued.contains(LOADED))return;
        var tag=stack.getTag();if(!java.util.Objects.equals(tag.getString("GunId"),issued.getString("GunId")))return;
        int full=issued.getInt(LOADED);boolean changed=false;
        if(tag.getInt(LOADED)<full){tag.putInt(LOADED,full);tag.putBoolean("HasBulletInBarrel",true);changed=true;}
        if(tag.getInt(DUMMY)<full){tag.putInt(DUMMY,full);changed=true;}
        if(changed)p.inventoryMenu.broadcastChanges();
    }
    /** Players whose empty bought primary was swapped out for the secondary, to be swapped back once it has ammo. */
    private final Set<UUID> switched=new HashSet<>();
    /** No round left anywhere: magazine and chamber empty and no reserve (a bow: no bought arrows). */
    private static boolean empty(ItemStack stack){
        if(stack.isEmpty()||!stack.hasTag())return false;
        if(BaseDefenseDurability.managed(stack))return BaseDefenseDurability.blocked(stack);
        var tag=stack.getTag();
        if(CompoundBow.isBow(stack))return tag.contains(CompoundBow.LIMIT)&&tag.getInt(CompoundBow.LIMIT)<=0;
        if(DefenseReserve.custom(stack)){String key=DefenseReserve.magazineKey(stack);return tag.contains(DefenseReserve.KEY)&&tag.getInt(DefenseReserve.KEY)<=0&&tag.contains(key)&&tag.getInt(key)<DefenseReserve.perShot(stack);}
        if(!tag.contains(LOADED)||!tag.contains(DUMMY))return false;
        return tag.getInt(LOADED)<=0&&tag.getInt(DUMMY)<=0&&!tag.getBoolean("HasBulletInBarrel");
    }
    /** Hotbar index of {@code stack} (the same object), or -1 when it is not on the hotbar. */
    private static int hotbar(ServerPlayer p,ItemStack stack){
        for(int i=0;i<9;i++)if(p.getInventory().getItem(i)==stack)return i;
        return -1;
    }
    /** Selects hotbar slot {@code slot}, as a number key does. */
    private static void select(ServerPlayer p,int slot){
        if(p.isUsingItem())p.stopUsingItem();
        p.getInventory().selected=slot;p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(slot));
        CombatRules.refreshGunCache(p);
    }
    /**
     * A bought primary out of ammunition switches to the default primary (the laser pistol) by itself; once
     * ammunition is bought (or supplied) for it, the bought gun comes back to hand.
     */
    private void autoSwitch(ServerPlayer p){
        if(bought.get(p.getUUID())==null||bought.get(p.getUUID())[0]==null){switched.remove(p.getUUID());return;}
        var primary=LobbyManager.issuedStack(p,0);var laser=LobbyManager.issuedStack(p,LASER_SLOT);
        int primarySlot=hotbar(p,primary),laserSlot=hotbar(p,laser);
        if(primary.isEmpty()||laser.isEmpty()||primarySlot<0||laserSlot<0){switched.remove(p.getUUID());return;}
        var held=p.getInventory().getItem(p.getInventory().selected);
        if(held==primary&&empty(primary)){
            select(p,laserSlot);switched.add(p.getUUID());
            p.displayClientMessage(Component.literal((BaseDefenseDurability.rechargeable(primary)?"충전 소진 · ":"탄약 소진 · ")+laser.getHoverName().getString()+"(으)로 전환 · "+(BaseDefenseDurability.rechargeable(primary)?"상점에서 충전하세요":"상점에서 탄약을 구매하세요")),true);
        }else if(switched.contains(p.getUUID())&&held==laser&&!empty(primary)){
            select(p,primarySlot);switched.remove(p.getUUID());
            p.displayClientMessage(Component.literal((BaseDefenseDurability.rechargeable(primary)?"충전 완료 · ":"탄약 보충 · ")+primary.getHoverName().getString()+"(으)로 복귀"),true);
        }else if(switched.contains(p.getUUID())&&held!=laser)switched.remove(p.getUUID()); // the player switched by hand
    }
    private void addAmmo(ServerPlayer p,int index,int rounds){
        if(index==0&&durable(bought.get(p.getUUID())[index]))return;
        syncAmmo(p);var state=ammo.get(p.getUUID());
        state[index*2+1]=(int)Math.min(Integer.MAX_VALUE,(long)state[index*2+1]+rounds);
        applyAmmo(p,index);
    }
    /**
     * The match runs from its first tick: wave 1 opens with the same daytime preparation as every later wave (shop,
     * facilities, deployables), and what is placed then stays into the night. Wave 1 itself starts when it runs out.
     */
    public void start(){
        if(started)return;started=true;rosterPlayers=Math.max(1,members.size());
        resting=true;remaining=PREPARATION_SECONDS*20;MapEnvironment.override(6000L);
        announce("기지방어 시작 · 낮 · "+PREPARATION_SECONDS+"초 준비 후 웨이브 1/"+WAVES+" · 무기와 시설을 정비하세요.");
    }
    public int seconds(){return (remaining+19)/20;}
    public int wave(){return wave;}
    public String status(){return "기지방어 "+wave+"/"+WAVES+" · "+(!started||resting?"낮 · 준비":spawnStopped?"밤 · 방어 / 스폰 중지":"밤 · 방어")+" · "+objectives.status()+" · 적 "+enemies.size()+" · 미출현 "+pending.size();}
    public void tick(boolean running){
        if(closed)return;
        facilities.tick(running&&!resting);
        if(server.getTickCount()%4==0)for(var p:living())autoSwitch(p);
        if(server.getTickCount()%20==0){
            refreshChunks();
            // Tower health, enemies, kills, money and round are all on the client HUD (view()); no action bar text.
            for(var p:players()){syncAmmo(p);refillDefault(p);}
        }
        // Live team balance in open shops: a player's shop view is re-sent as soon as the balance differs from the last one sent.
        for(var p:players()){Long shown=shopMoney.get(p.getUUID());if(shown!=null&&shown!=teamMoney)sendShop(p,false,"",false);}
        if(!running)return;
        if(objectives.failed()){LobbyManager.finish("BRAVO");return;}
        elapsed++;
        if(players().isEmpty()&&disconnected.values().stream().noneMatch(deadline->server.getTickCount()<deadline)){LobbyManager.finish("BRAVO");return;}
        if(allDown()){announce("모든 플레이어가 쓰러져 기지방어에 실패했습니다.");LobbyManager.finish("BRAVO");return;}
        count(null,"runningTicks",1);for(var p:players())count(p.getUUID(),"onlineTicks",1);
        if(!resting)missions.tick();
        if(--remaining<=0){
            if(resting){resting=false;spawnStopped=false;MapEnvironment.override(18000L);remaining=WAVE_TICKS;kills=0;supplyClock=0;feeClock=0;spawnClock=0;prepareRoster();missions.start(wave);announce("웨이브 "+wave+"/"+WAVES+" 시작 · 처치 임무 "+quota()+"명");}
            // Time is up: side missions still open fail (a golden slime no longer holds the round), and the round ends.
            else{missions.timeUp();waveCleared();return;}
        }
        if(elapsed%20==0)modulesEverySecond();
        if(resting)return;
        modulesInWave();
        tickBurns();
        // A soldier that died without its death event reaching killed() (cancelled or skipped) is still credited here.
        for(var e:List.copyOf(enemies))if(!e.isRemoved()&&e.isDeadOrDying())killed(e,null);
        enemies.removeIf(e->!e.isAlive()||e.isRemoved());
        deployments.keySet().retainAll(enemies);
        if(!spawnStopped&&remaining<=SPAWN_STOP_TICKS){
            spawnStopped=true;
            if(!pending.isEmpty())announce("스폰 마감 · 대기 중인 몹 "+pending.size()+"마리는 이번 밤에 추가 생성하지 않습니다.");
            count(null,"spawnDeadlineSkipped",pending.size());pending.clear();
            announce("밤 종료까지 30초 · 몹 스폰 중지 · 남은 시간 동안 거점을 지키세요.");
        }
        if(pending.isEmpty()&&splitStages.isEmpty()&&enemies.isEmpty()&&!missions.blocksClear()){
            announce("남은 언데드 전멸 · 밤 방어 조기 완료");
            count(null,"earlyClear",1);waveCleared();return;
        }
        for(int n=0;n<8&&!splitStages.isEmpty()&&enemies.size()<255;n++){
            if(spawnSplit(splitStages.peekFirst())){splitStages.removeFirst();count(null,"slimeChildren",1);}else break;
        }
        if(enemies.size()>=255){blockedSince=-1;spawnWarning=false;}
        int nightElapsed=WAVE_TICKS-remaining;
        // Spread over the night until the spawn deadline, but never more than MAX_SPAWN_GAP between two spawns
        // (a small roster comes out faster than the even pace instead of one every 10+ seconds).
        // Enemies come in groups of one per starting player (2 players: 2 at a time, 3 players: 3 ...); the groups are
        // paced as single spawns used to be.
        int group=Math.max(1,rosterPlayers),batches=(totalScheduled+group-1)/group;
        int even=1+(int)((long)nightElapsed*batches/(WAVE_TICKS-SPAWN_STOP_TICKS)),paced=1+nightElapsed/MAX_SPAWN_GAP;
        int due=Math.min(totalScheduled,Math.max(even,paced)*group);
        for(int attempts=0;!spawnStopped&&!pending.isEmpty()&&spawnedScheduled<due&&enemies.size()<255&&attempts<Math.max(8,group);attempts++){
            if(spawnKind(pending.peekFirst(),0)){pending.removeFirst();spawnedScheduled++;blockedSince=-1;spawnWarning=false;}
            else {
                if(blockedSince<0)blockedSince=elapsed;
                if(elapsed-blockedSince>=200&&!spawnWarning){spawnWarning=true;announce("적 생성 지점이 막혀 있습니다. 진입로 공간을 확인하세요.");}
                if(elapsed-blockedSince>=1200){announce("적 생성이 60초 이상 실패하여 기지방어를 중단했습니다.");LobbyManager.finish("ABORTED");return;}
                break;
            }
        }
        var defenders=defenders();var base=base();
        for(var enemy:List.copyOf(enemies)){
            if(!enemy.isAlive()||!deployments.containsKey(enemy))continue;
            if(fallen(enemy,deployments.get(enemy)))continue;
            if(enemy.golden()){
                if(elapsed%10==0)moveGolden(enemy);
                continue;
            }
            net.minecraft.world.entity.LivingEntity target=defenders.stream().filter(p->p.distanceToSqr(enemy)<enemy.detectionRange()*enemy.detectionRange()&&enemy.hasLineOfSight(p)).min(Comparator.comparingDouble(p->p.distanceToSqr(enemy))).orElse(null);
            var structure=facilities.target(enemy);
            var gadget=supplies.target(enemy);
            if(gadget!=null&&(structure==null||enemy.distanceToSqr(gadget)<enemy.distanceToSqr(structure)))structure=gadget;
            if(structure!=null&&(target==null||enemy.distanceToSqr(structure)<enemy.distanceToSqr(target)))target=structure;
            if(elapsed%20==0){
                advance(enemy,target);
            }
            if(elapsed%4==0)enemy.fight(target);
            var deployment=deployments.get(enemy);
            if(deployment==null)continue;
            var site=objectives.nearest(enemy.position());
            if(elapsed%20==0&&enemy.distanceToSqr(site.position)<16&&seesSite(enemy,site)){
                if(enemy.kind().creeper())enemy.ignite();else damageBase(site,(int)Math.ceil(enemy.damage()*missions.damageMultiplier()));
            }
            // Stuck or strayed enemies are moved only while untouched: one that was attacked stays where it is.
            if(elapsed%100==0&&!deployment.attacked&&(enemy.distanceToSqr(site.position)>80*80||enemy.getY()>site.position.y+16||deployment.stalled>=100)){
                if(randomGround(enemy)){enemy.getNavigation().stop();deployment.stalled=0;deployment.last=enemy.position();enemy.fallDistance=0;count(null,"spawnCorrections",1);}
            }
        }
        if(elapsed%20==0)level.sendParticles(ParticleTypes.HAPPY_VILLAGER,base.x,base.y+1,base.z,3,1,.5,1,0);
        if(objectives.failed())LobbyManager.finish("BRAVO");
    }
    /** The full finite roster (including slime children) cleared, or night timed out: award once. */
    // ---- experience: per cleared wave 16 + performance 0..8, and 80 more for clearing all waves ----
    /** base-defense.json "experience". */
    private int waveXp(){return config.experience.perWave;}
    private int performanceXp(){return config.experience.performanceMax;}
    private int clearXp(){return config.experience.allClearBonus;}
    private final Map<UUID,Integer> waveKills=new HashMap<>(),experience=new HashMap<>();
    /**
     * Performance for one wave: up to 6 by kills against the wave's best player (any kill at all counts for something)
     * plus 2 for getting through the wave without dying.
     */
    /** Performance for one wave on a 0..max scale: three quarters by kills against the best player, a quarter for surviving. */
    static int performance(int kills,int best,boolean died,int max){
        int killPart=Math.round(max*.75f),alive=max-killPart;
        int share=best<=0||kills<=0?0:Math.max(Math.min(1,killPart),(int)Math.round((double)killPart*kills/best));
        return Math.min(max,share+(died?0:alive));
    }
    private void awardWave(boolean finalWave){
        int best=waveKills.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        for(var p:players()){
            int xp=waveXp()+performance(waveKills.getOrDefault(p.getUUID(),0),best,dead.contains(p.getUUID()),performanceXp())+(finalWave?clearXp():0);
            experience.merge(p.getUUID(),xp,Integer::sum);count(p.getUUID(),"experience",xp);
            p.sendSystemMessage(Component.literal("웨이브 "+wave+" 경험치 +"+xp+(finalWave?" (전 웨이브 클리어 +"+clearXp()+" 포함)":"")+" · 누적 "+experience.get(p.getUUID())));
        }
        for(var id:botIds()){
            int xp=waveXp()+performance(waveKills.getOrDefault(id,0),best,dead.contains(id),performanceXp())+(finalWave?clearXp():0);
            experience.merge(id,xp,Integer::sum);count(id,"experience",xp);
        }
        waveKills.clear();
    }
    /** Experience earned in this match by player id, given out by ProgressionService at the end whatever the outcome. */
    public Map<String,Integer> experience(){var result=new HashMap<String,Integer>();for(var id:members)result.put(id.toString(),experience.getOrDefault(id,0));return result;}
    /** Waves held to the end in this match (the ALPHA score and the match record's "waves survived"). */
    private int survived;
    public int survived(){return survived;}
    private void waveCleared(){
        survived++;
        supplies.repairArmor();
        awardWave(wave==WAVES);
        spawnStopped=false;
        count(null,"cleared",1);count(null,"clearBaseHealth",health);
        double moon=missions.moneyMultiplier();missions.endWave();clearEnemies();
        int bonus=(int)Math.round(waveReward(wave)*moon);rewardAll(bonus);
        announce("웨이브 "+wave+" 방어 성공 · 클리어 보너스 +$"+bonus);
        if(wave<WAVES)beaverCoin();
        if(wave==WAVES){LobbyManager.finish("ALPHA");return;}
        wave++;resting=true;remaining=PREPARATION_SECONDS*20;MapEnvironment.override(6000L);
        announce("낮 · "+PREPARATION_SECONDS+"초 준비 · 무기와 시설을 정비하세요.");
        for(var p:players()){if(dead.remove(p.getUUID()))LobbyManager.reviveDefense(p);else if(!p.isSpectator()){p.setHealth(p.getMaxHealth());equip(p);}}
        for(var bot:livingBots()){bot.setHealth(bot.getMaxHealth());BotManager.defenseLoadout(bot.getUUID());}
        dead.clear(); // dead bots respawn on their next tick
    }
    private Vec3 base(){return objectives.nearest(plan.base().vector()).position;}
    private Vec3 base(ServerPlayer p){return objectives.nearest(p.position()).position;}
    private boolean seesSite(BaseDefenseSoldier enemy,BaseDefenseObjectives.Site site){
        var hit=level.clip(new net.minecraft.world.level.ClipContext(enemy.getEyePosition(),site.position.add(0,1,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,enemy));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||hit.getBlockPos().equals(site.block);
    }
    private void advance(BaseDefenseSoldier enemy,net.minecraft.world.entity.LivingEntity target){
        var d=deployments.get(enemy);
        var destination=objectives.nearest(enemy.position()).position;
        if(enemy.kind()==BaseDefenseRoster.Kind.PHANTOM)destination=destination.add(0,1,0);
        if(target!=null&&enemy.distanceToSqr(target)<BaseDefenseSoldier.CHASE_RANGE*BaseDefenseSoldier.CHASE_RANGE)destination=target.position();
        if(enemy.kind().archer()&&target!=null&&enemy.distanceToSqr(target)<20*20){enemy.getNavigation().stop();d.stalled=0;d.last=enemy.position();return;}
        if(target!=null&&enemy.inMeleeRange(target)||target==null&&enemy.distanceToSqr(destination)<=4&&seesSite(enemy,objectives.nearest(enemy.position()))){enemy.getNavigation().stop();d.stalled=0;d.last=enemy.position();return;}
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
        var wanted=new HashSet<net.minecraft.world.level.ChunkPos>();if(!closed)for(var site:objectives.sites())wanted.add(new net.minecraft.world.level.ChunkPos(site.block));for(var e:enemies)wanted.add(e.chunkPosition());
        for(var facility:facilities.entities())wanted.add(facility.chunkPosition());
        for(var cargo:missions.entities())wanted.add(cargo.chunkPosition());
        for(var pos:missions.world().positions())wanted.add(new net.minecraft.world.level.ChunkPos(pos));
        for(var old:List.copyOf(chunks))if(!wanted.contains(old)){level.getChunkSource().removeRegionTicket(TICKET,old,3,old);chunks.remove(old);}
        for(var chunk:wanted)holdChunk(chunk);
    }
    private boolean randomGround(BaseDefenseSoldier enemy){
        var live=objectives.sites().stream().filter(site->site.health>0).toList();if(live.isEmpty())return false;
        var origin=enemy.position();
        for(int attempt=0;attempt<24;attempt++){
            var site=live.get(level.random.nextInt(live.size()));
            double radius=level.random.nextFloat()<.8f?10+level.random.nextDouble()*10:20+level.random.nextDouble()*16,angle=level.random.nextDouble()*Math.PI*2;
            int x=(int)Math.floor(site.position.x+Math.cos(angle)*radius),z=(int)Math.floor(site.position.z+Math.sin(angle)*radius);
            var chunk=new net.minecraft.world.level.ChunkPos(new net.minecraft.core.BlockPos(x,0,z));holdChunk(chunk);level.getChunk(x>>4,z>>4);
            for(int y=(int)site.position.y+6;y>=(int)site.position.y-10;y--){
                var floor=new net.minecraft.core.BlockPos(x,y-1,z);var at=new Vec3(x+.5,y,z+.5);
                if(objectives.excluded(at)||SafeZones.contains(level,at.x,at.y,at.z)||!level.getBlockState(floor).isFaceSturdy(level,floor,net.minecraft.core.Direction.UP)
                    ||!level.getFluidState(floor).isEmpty()||level.getBlockState(floor).is(net.minecraft.tags.BlockTags.LEAVES))continue;
                // No path test here: a mob not yet in the world is never on the ground, so ground navigation
                // refuses every path for it. Stuck enemies are moved again by the correction pass in tick().
                if(fits(enemy,at))return true;
            }
        }
        enemy.setPos(origin);return false;
    }
    private boolean fits(BaseDefenseSoldier enemy,Vec3 at){
        enemy.moveTo(at.x,at.y,at.z,0,0);
        return level.getWorldBorder().isWithinBounds(enemy.getBoundingBox())&&level.noCollision(enemy)&&!level.containsAnyLiquid(enemy.getBoundingBox());
    }
    /**
     * Like the 111 bee nest's bees: three fixed slots in a ring round an anchor, and the anchor itself when every slot
     * is blocked, so a spawn always lands. The anchor is a configured entrance spawn (map data, known to be open).
     */
    private BaseDefensePlan.Entrance ringSpawn(BaseDefenseSoldier enemy){
        var entrance=plan.entrances().get(level.random.nextInt(plan.entrances().size()));var anchor=entrance.spawn().vector();
        var chunk=new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(anchor));holdChunk(chunk);level.getChunk(chunk.x,chunk.z);
        int first=level.random.nextInt(3);
        for(int i=0;i<3;i++){double a=(first+i)*2.1;if(fits(enemy,anchor.add(Math.cos(a)*1.5,0,Math.sin(a)*1.5)))return entrance;}
        enemy.moveTo(anchor.x,anchor.y,anchor.z,0,0);return entrance;
    }
    /**
     * A slime child appears where its parent died, nudged a little sideways (a fixed ring, as the bee nest places its
     * bees) so the two do not overlap; inside a wall it falls back to the death spot, then to a normal spawn.
     */
    private boolean spawnSplit(Split split){
        if(enemies.size()>=255)return false;
        var enemy=createMonster(BaseDefenseRoster.Kind.SLIME,split.stage(),split.at());if(enemy==null)return false;
        boolean placed=false;int first=level.random.nextInt(3);
        for(int i=0;i<3&&!placed;i++){double a=(first+i)*2.1;placed=fits(enemy,split.at().add(Math.cos(a)*.6,0,Math.sin(a)*.6));}
        if(!placed)placed=fits(enemy,split.at());
        if(!placed&&!randomGround(enemy)){enemy.discard();return false;}
        if(level.addFreshEntity(enemy)){enemies.add(enemy);deployments.put(enemy,new Deployment(plan.entrances().get(0),enemy.position()));return true;}
        enemy.discard();return false;
    }
    private boolean spawnKind(BaseDefenseRoster.Kind kind,int stage){
        if(enemies.size()>=255)return false;
        var enemy=createMonster(kind,stage,base());if(enemy==null)return false;
        var entrance=randomGround(enemy)?plan.entrances().get(0):ringSpawn(enemy);
        if(level.addFreshEntity(enemy)){enemies.add(enemy);deployments.put(enemy,new Deployment(entrance,enemy.position()));if(stage==0)count(null,"spawned",1);return true;}
        enemy.discard();return false;
    }
    BaseDefenseSoldier spawnGoldenSlime(){
        var enemy=BaseDefenseSoldier.TYPE.get().create(level);if(enemy==null)return null;
        enemy.setupGolden(1+config.roundStatGrowth*(wave-1),missionPlayers());
        enemy.moveTo(base().x,base().y,base().z,0,0);
        var entrance=randomGround(enemy)?plan.entrances().get(0):ringSpawn(enemy);
        enemy.setCustomName(Component.literal("미니 황금 슬라임 · W"+wave));enemy.setCustomNameVisible(true);
        if(level.addFreshEntity(enemy)){enemies.add(enemy);deployments.put(enemy,new Deployment(entrance,enemy.position()));return enemy;}
        enemy.discard();return null;
    }
    private void moveGolden(BaseDefenseSoldier enemy){
        var d=deployments.get(enemy);var site=objectives.nearest(enemy.position());
        d.stalled=enemy.position().distanceToSqr(d.last)<.04?d.stalled+10:0;d.last=enemy.position();
        if(!d.attacked&&(enemy.distanceToSqr(site.position)>80*80||d.stalled>=100)){
            if(randomGround(enemy)){enemy.getNavigation().stop();d.stalled=0;enemy.fallDistance=0;}
        }
        var pursuer=living().stream().min(Comparator.comparingDouble(p->p.distanceToSqr(enemy))).orElse(null);
        Vec3 direction=pursuer!=null?enemy.position().subtract(pursuer.position()):new Vec3(level.random.nextDouble()-.5,0,level.random.nextDouble()-.5);
        direction=new Vec3(direction.x,0,direction.z);
        if(direction.lengthSqr()<.01)direction=new Vec3(1,0,0);
        Vec3 destination=enemy.position().add(direction.normalize().scale(8));
        if(enemy.getNavigation().isDone()||pursuer!=null&&pursuer.distanceToSqr(enemy)<144)enemy.getNavigation().moveTo(destination.x,destination.y,destination.z,1);
    }
    private BaseDefenseSoldier createMonster(BaseDefenseRoster.Kind kind,int stage,Vec3 position){
        var enemy=BaseDefenseSoldier.TYPE.get().create(level);if(enemy==null)return null;
        enemy.setup(kind,stage,1+config.roundStatGrowth*(wave-1),rosterPlayers,wave);
        enemy.moveTo(position.x,position.y,position.z,0,0);
        enemy.setCustomName(Component.literal(kind.label+(kind==BaseDefenseRoster.Kind.SLIME?" "+new String[]{"대","중","소"}[stage]:"")+" · W"+wave));
        return enemy;
    }
    public void killed(BaseDefenseSoldier enemy,net.minecraft.world.entity.Entity killer){killed(enemy,killer,false);}
    /** {@code toe}: the killing blow came from 39 발가락's spikes or body slam ([09] 꼬리물기). */
    public void killed(BaseDefenseSoldier enemy,net.minecraft.world.entity.Entity killer,boolean toe){
        if(!started||resting||!enemies.remove(enemy))return;
        var deployment=deployments.remove(enemy);
        if(enemy.kind()==BaseDefenseRoster.Kind.SLIME&&enemy.stage()<2&&deployment!=null){
            var at=enemy.position();splitStages.addLast(new Split(enemy.stage()+1,at));splitStages.addLast(new Split(enemy.stage()+1,at));
        }
        // The event's credit can be missing (a weapon whose damage source names no attacker): the soldier's own
        // last attacker is the fallback.
        if(killer==null)killer=enemy.getKillCredit();
        // Assists: every other participant who damaged this enemy.
        var helpers=attackers.remove(enemy);
        if(helpers!=null)for(var id:helpers)if(killer==null||!id.equals(killer.getUUID()))count(id,"assists",1);
        // Every soldier that dies counts for the team (kill mission, HUD) and pays its reward into the shared balance,
        // whoever or whatever killed it (players, bots, turrets, the map); players also get it in their own stats.
        int reward=(int)Math.round(bounty(enemy.reward())*missions.moneyMultiplier());
        earn(reward);kills++;totalKills++;
        if(killer instanceof net.minecraft.world.entity.LivingEntity living&&member(living)){
            waveKills.merge(living.getUUID(),1,Integer::sum);
            count(living.getUUID(),"kills",1);count(living.getUUID(),"killIncome",reward);count(living.getUUID(),"kills:"+enemy.kind().name().toLowerCase(Locale.ROOT),1);
            if(living instanceof BotEntity)count(null,"botKills",1);
        }else if(killer!=null&&BotManager.identity(killer.getUUID()))count(null,"botKills",1);
        else count(null,"otherKills",1);
        count(null,"killIncome",reward);
        missions.killed(enemy,toe);
    }
    private int quota(){return missionQuota(wave);}
    int missionQuota(int wave){
        int players=started?rosterPlayers:Math.max(1,members.size()),available=0;
        for(var kind:BaseDefenseRoster.round(wave,players))available+=kind==BaseDefenseRoster.Kind.SLIME?7:1;
        if(missions.hasGolden(wave))available++;
        return Math.max(1,(int)(((long)available*config.missions.killQuotaPercent+99)/100));
    }
    /** Team income: paid once into the shared balance. */
    private void rewardAll(int amount){earn(amount);count(null,"teamIncome",amount);}
    private void announce(String text){for(var p:players())p.sendSystemMessage(Component.literal(text));}
    public void shop(ServerPlayer p){
        requirePlayer(p);sendShop(p,true,"",false);
    }
    private static boolean affordable(long balance,int price){return balance>=price;}
    private void requirePlayer(ServerPlayer p){if(closed||!participant(p))throw new IllegalArgumentException("기지방어 참가자만 사용할 수 있습니다.");}
    private boolean nearShop(ServerPlayer p){return participant(p)&&p.isAlive()&&!p.isSpectator()&&p.serverLevel()==level&&p.distanceToSqr(base(p))<=shopReach();}
    private double shopReach(){return config.base.shopRadius*config.base.shopRadius;}
    private String shopRadiusText(){double r=config.base.shopRadius;return r==Math.rint(r)?Long.toString((long)r):Double.toString(r);}
    /** Supply station: one free ammo unit (magazine, or round) for the primary, and +25 health. */
    public void resupply(ServerPlayer p){resupply(p,null);}
    /** {@code station}: who set up the supply station; the health it gives a teammate counts as their healing. */
    public void resupply(ServerPlayer p,UUID station){
        requirePlayer(p);var primary=bought.get(p.getUUID())[0];if(primary==null)throw new IllegalArgumentException("먼저 주무기를 구매하세요.");
        addAmmo(p,0,unit(primary));
        float before=p.getHealth();p.heal(config.base.resupplyHeal);healedBy(station,p,p.getHealth()-before);
    }
    /** The team balance each player's shop view last showed (see tick). */
    private final Map<UUID,Long> shopMoney=new HashMap<>();
    private void sendShop(ServerPlayer p,boolean open,String message,boolean placed){
        if(!participant(p))return;
        if(message.isEmpty())message=missionLine();
        shopMoney.put(p.getUUID(),teamMoney);
        var rows=new ArrayList<BaseDefenseShop.Row>();boolean near=nearShop(p);long balance=teamMoney;
        supplies.rows(p,rows,near,balance);
        if(defaultPrimary!=null){
            boolean inHand=bought.get(p.getUUID())[0]==null;
            rows.add(new BaseDefenseShop.Row("primary","default","기본 "+defaultPrimary.name(),"모두가 기본으로 가진 무제한 주무기 · 구매한 주무기의 탄약이 떨어지면 자동 전환",0,1,0,true,false,"",inHand));
        }
        for(boolean primary:new boolean[]{true,false})for(var w:primary?primaryCatalog():catalog.secondary())if(!w.commandOnly()&&config.sells(primary,w.id())&&(primary||BaseDefenseSupplies.product(w.id())==null)&&(defaultPrimary==null||!defaultPrimary.id().equals(w.id()))){
            int price=weaponPrice(primary,config.price(primary,w.id())),unlock=config.unlock(primary,w.id());var inHand=bought.get(p.getUUID())[primary?0:1];
            String description=w.description()==null?"":w.description();if(description.length()>180)description=description.substring(0,180);
            String taken=holder(p,primary,w.id());
            boolean equipped=inHand!=null&&inHand.id().equals(w.id())&&(primary||!supplies.selected(p.getUUID())),has=inHand!=null&&inHand.id().equals(w.id())||owned(p.getUUID(),primary).containsKey(w.id());
            rows.add(new BaseDefenseShop.Row(primary?"primary":"secondary",w.id(),w.name(),description,price,unlock,0,has,!has&&near&&wave>=unlock&&affordable(balance,price)&&taken.isEmpty(),taken,equipped));
        }
        syncAmmo(p);var state=ammo.get(p.getUUID());
        for(int i=0;i<2;i++){
            var w=bought.get(p.getUUID())[i];if(w==null)continue;
            if(i==0&&durable(w)){
                int left=durabilityLeft(w,state[0]),max=config.weaponDurability.get(w.id()),price=weaponRepairPrice(w,left);
                rows.add(new BaseDefenseShop.Row("ammo","primary",w.name()+(config.rechargeableWeapons.contains(w.id())?" 충전":" 수리"),"내구도 "+left+"/"+max+" · 완전 복구",price,1,0,false,near&&left<max&&affordable(balance,price)));
                continue;
            }
            if(!rationed(w))continue;
            boolean primary=i==0;int price=discounted(ammoPrice(primary,w));
            String what=ammoUnitLabel(w);
            rows.add(new BaseDefenseShop.Row("ammo",primary?"primary":"secondary",w.name()+" 탄약",what+" · 예비 "+state[i*2+1]+"발",price,1,0,false,near&&affordable(balance,price)));
        }
        botAmmoRows(rows,near,balance);
        moduleRows(rows,near,balance);
        rows.add(new BaseDefenseShop.Row("upgrade","repair","송신탑 긴급 수리","가장 가까운 송신탑 내구도 +"+config.base.repairAmount,config.repairPrice,1,0,false,near&&objectives.nearest(p.position()).health<objectives.nearest(p.position()).maximum&&affordable(balance,config.repairPrice)));
        GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new BaseDefenseShop.View(session,true,open,placed,balance,wave,seconds(),near,message,shopSequences.getOrDefault(p.getUUID(),0),rows,receiptView(),botViews()))));
    }
    public void shopRequest(ServerPlayer p,int sequence,String action,String kind,String id){
        if(!participant(p)||closed)return;
        // Never drop a request without an answer: the client locks its buttons until a view arrives. A request too
        // soon after the previous one (e.g. a click on top of the 2-second refresh) still gets the current view, and
        // only refreshes may be skipped; an older sequence (a client that reconnected) is accepted again.
        long now=level.getGameTime();
        if(now-shopRequests.getOrDefault(p.getUUID(),-100L)<2&&action.equals("refresh")){sendShop(p,false,"",false);return;}
        shopRequests.put(p.getUUID(),now);shopSequences.put(p.getUUID(),sequence);
        String message="";boolean placed=false,open=false;
        try{
            switch(action){
                case "refresh"->{}
                case "open"->open=true;
                case "mission"->message=missionLine();
                case "equip"->{
                    if(kind.equals("primary")&&id.equals("default")){requireAlive(p);unequipPrimary(p);equip(p);message="기본 주무기 장착 완료";}
                    else if(kind.equals("primary")||kind.equals("secondary")){equipWeapon(p,id,kind.equals("primary"));message=(kind.equals("primary")?"주무기":"보조무기")+" 장착 완료";}
                    else{syncAmmo(p);supplies.select(p,id);message="보조무기 장착 완료";}
                }
                case "buy"->{
                    if(kind.equals("ammo")&&id.contains("@"))message=assignBot(p,kind,id);
                    else{buy(p,kind.equals("upgrade")?id:kind,kind.equals("upgrade")?"":id);message="구매 완료";}
                }
                case "bot"->message=assignBot(p,kind,id);
                case "place"->{facilities.place(p,BaseDefenseFacility.Kind.parse(id));message="배치 완료";placed=true;}
                default->throw new IllegalArgumentException("알 수 없는 상점 요청입니다.");
            }
        }catch(IllegalArgumentException e){message=e.getMessage();p.displayClientMessage(Component.literal(message),true);}
        sendShop(p,open,message,placed);
    }
    public void buy(ServerPlayer p,String kind,String id){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||p.serverLevel()!=level||p.distanceToSqr(base(p))>shopReach())throw new IllegalArgumentException("살아 있는 상태로 기지 반경 "+shopRadiusText()+"블록 안에서 구매하세요.");
        if(kind.equals("supply")||kind.equals("secondary")&&BaseDefenseSupplies.product(id)!=null){syncAmmo(p);supplies.buy(p,id);return;}
        if(kind.equals("ammo")&&id.equals("jet_fuel")){supplies.refuel(p);return;}
        if(kind.startsWith("module:")){buyModule(p,kind.substring("module:".length()));return;}
        if(kind.equals("ammo")&&id.equals("primary")&&durable(bought.get(p.getUUID())[0])){
            syncAmmo(p);var w=bought.get(p.getUUID())[0];var state=ammo.get(p.getUUID());
            int max=config.weaponDurability.get(w.id()),left=durabilityLeft(w,state[0]);
            if(left>=max)throw new IllegalArgumentException("내구도가 이미 가득 찼습니다.");
            spend(p,weaponRepairPrice(w,left),w.name()+" 수리·충전");state[0]=max;applyAmmo(p,0);return;
        }
        int price;Loadouts.Weapon weapon=null;boolean primary=kind.equals("primary");BaseDefenseFacility.Kind facility=null;
        switch(kind){
            case "primary","secondary"->{var inHand=bought.get(p.getUUID())[primary?0:1];if(owned(p.getUUID(),primary).containsKey(id)||inHand!=null&&inHand.id().equals(id))throw new IllegalArgumentException("이미 보유한 무기입니다. 장착 버튼으로 착용하세요.");String taken=holder(p,primary,id);if(!taken.isEmpty())throw new IllegalArgumentException(taken+" 님이 이미 보유한 무기입니다. 팀원끼리 같은 무기는 구매할 수 없습니다.");if(wave<config.unlock(primary,id))throw new IllegalArgumentException(config.unlock(primary,id)+"웨이브부터 구매할 수 있습니다.");weapon=(primary?primaryCatalog():catalog.secondary()).stream().filter(w->w.id().equals(id)&&!w.commandOnly()).findFirst().orElseThrow(()->new IllegalArgumentException("구매 가능한 무기 ID가 아닙니다."));weapon.stack();price=weaponPrice(primary,config.price(primary,id));}
            case "ammo"->{
                int index=id.equals("secondary")?1:0;weapon=bought.get(p.getUUID())[index];
                if(weapon==null)throw new IllegalArgumentException("먼저 "+(index==0?"주무기":"보조무기")+"를 구매하세요.");
                price=discounted(ammoPrice(index==0,weapon));
            }
            case "facility"->{facility=BaseDefenseFacility.Kind.parse(id);if(facility!=BaseDefenseFacility.Kind.SUPPLY)throw new IllegalArgumentException("방벽과 터렛은 보조무기 탭에서 구매하세요.");if(wave<facilities.unlock(facility))throw new IllegalArgumentException(facilities.unlock(facility)+"웨이브부터 구매할 수 있습니다.");price=facilities.price(facility);}
            case "repair"->{if(objectives.nearest(p.position()).health>=objectives.nearest(p.position()).maximum)throw new IllegalArgumentException("기지 내구도가 가득 찼습니다.");price=config.repairPrice;}
            case "fortify"->throw new IllegalArgumentException("송신탑 최대 체력은 거점 수에 따라 고정됩니다.");
            default->throw new IllegalArgumentException("알 수 없는 상품입니다.");
        }
        if(!affordable(teamMoney,price))throw new IllegalArgumentException("팀 자금이 부족합니다. 필요 $"+price);
        if(facility!=null)facilities.buy(p,facility);
        else if(kind.equals("ammo"))addAmmo(p,id.equals("secondary")?1:0,unit(weapon));
        else if(weapon!=null){
            // A new gun comes with its loaded magazine and no reserve; magazines are bought separately.
            // A primary goes into the player's owned list and is put in hand with the shop's equip button.
            // Bought weapons go into the player's owned list; the shop's equip button puts one in hand.
            owned(p.getUUID(),primary).put(weapon.id(),new int[]{-1,0});
        }
        else switch(kind){case "repair"->{int amount=objectives.repair(objectives.nearest(p.position()),config.base.repairAmount);health=objectives.health();repaired(p,amount);}default->{}}
        String item=weapon!=null?(kind.equals("ammo")?weapon.name()+" 탄약":weapon.name()):facility!=null?facility.label:kind.equals("repair")?"송신탑 긴급 수리":kind;
        teamMoney-=price;count(p.getUUID(),"spent",price);count(p.getUUID(),"purchase:"+kind+":"+id,1);receipt(p,item,price);
    }
    // ---- defending bots: players buy (or hand over) their weapons and supplies in the shop; bots never buy ----
    /** One bot's kit: bought primary and secondary (a weapon, or a supply with stock), and their rounds. */
    private static final class BotKit {
        Loadouts.Weapon primary,secondary;
        /** {loaded, reserve} of the primary then the secondary; loaded -1 is a full magazine. */
        final int[] ammo={-1,0,-1,0};
        /** Units left of a supply secondary (grenades, blocks, turrets ...). */
        int stock;
    }
    private final Map<UUID,BotKit> botKits=new HashMap<>();
    /** A defending AI bot of this match. */
    boolean botMember(UUID id){return id!=null&&BotManager.roster().stream().anyMatch(a->a.id.equals(id)&&a.team.equals("ALPHA"));}
    /** A participating player or defending bot: bots are members like players (head count, money, stats, XP). */
    boolean member(net.minecraft.world.entity.LivingEntity e){return e instanceof ServerPlayer p?participant(p):e instanceof BotEntity&&members.contains(e.getUUID());}
    /** Joins a defending bot as a player joins: starting money, stats, experience. */
    public void addBot(UUID id,String name){
        record.add(id,name);
        if(members.add(id)){earn(config.startingMoney);count(id,"startingContribution",config.startingMoney);}
    }
    /** Defending bots alive in the match's level and not out for the wave. */
    private List<BotEntity> livingBots(){
        return BotManager.entities().stream().filter(b->b.level()==level&&members.contains(b.getUUID())&&!dead.contains(b.getUUID())).toList();
    }
    private List<UUID> botIds(){return BotManager.roster().stream().map(a->a.id).filter(members::contains).toList();}
    /** A defending bot died: like a player, it stays out until the wave ends. */
    public void botDied(UUID id){if(!members.contains(id))return;count(id,"deaths",1);if(started&&!resting)dead.add(id);}
    boolean defaultWeapon(Loadouts.Weapon w){return w==null||defaultPrimary!=null&&defaultPrimary.id().equals(w.id());}
    private static boolean hasRounds(int[] state,int index){return state[index*2]!=0||state[index*2+1]>0;}
    /** The primary a bot carries: its bought gun while it has rounds left, otherwise the laser pistol. */
    Loadouts.Weapon botPrimary(UUID id){
        var k=botKits.get(id);
        if(k!=null&&k.primary!=null&&(hasRounds(k.ammo,0)||durable(k.primary)&&!config.rechargeableWeapons.contains(k.primary.id())))return k.primary;
        return defaultPrimary!=null?defaultPrimary:k!=null?k.primary:null;
    }
    /** The secondary players gave the bot, or null. */
    Loadouts.Weapon botSecondary(UUID id){var k=botKits.get(id);return k==null?null:k.secondary;}
    /** Writes a bot's stored rounds onto the stack issued for its bought weapon (0 primary, 1 secondary). */
    void botLoad(UUID id,int index,Loadouts.Weapon weapon,ItemStack stack){
        var k=botKits.get(id);if(k==null||weapon==null||stack.isEmpty())return;
        var mine=index==0?k.primary:k.secondary;if(mine==null||!mine.id().equals(weapon.id())||BaseDefenseSupplies.product(weapon.id())!=null)return;
        if(index==0&&durable(weapon))BaseDefenseDurability.initialize(stack,weapon.id(),config);
        writeAmmo(stack,k.ammo,index);
    }
    /** Reads what a bot has left on its bought weapon's stack back into its kit. */
    void botSync(UUID id,int index,Loadouts.Weapon weapon,ItemStack stack){
        var k=botKits.get(id);if(k==null||weapon==null||stack==null||stack.isEmpty())return;
        var mine=index==0?k.primary:k.secondary;if(mine==null||!mine.id().equals(weapon.id())||BaseDefenseSupplies.product(weapon.id())!=null)return;
        readAmmo(stack,k.ammo,index);
    }
    /** Whether the bot's bought weapon {@code index} still has a round anywhere. */
    boolean botHasRounds(UUID id,int index){var k=botKits.get(id);return k!=null&&(hasRounds(k.ammo,index)||index==0&&durable(k.primary)&&!config.rechargeableWeapons.contains(k.primary.id()));}
    /** Units left of the bot's supply secondary {@code item} (0 when it holds something else). */
    int botStock(UUID id,String item){var k=botKits.get(id);return k==null||k.secondary==null||!k.secondary.id().equals(item)?0:k.stock;}
    /** A non-supply secondary is always usable; a supply only while the bot has stock of it. */
    static boolean botSupplyReady(UUID bot,String item){
        var m=MatchManager.baseDefense();if(m==null||BaseDefenseSupplies.product(item)==null)return true;
        return m.botStock(bot,item)>0;
    }
    static void botSupplyUsed(UUID bot,String item){
        var m=MatchManager.baseDefense();if(m==null||BaseDefenseSupplies.product(item)==null)return;
        var k=m.botKits.get(bot);if(k!=null&&k.secondary!=null&&k.secondary.id().equals(item)&&k.stock>0)k.stock--;
    }
    /** Shop: every bot with what it was given. */
    private List<BaseDefenseShop.BotView> botViews(){
        var list=new ArrayList<BaseDefenseShop.BotView>();
        for(var a:BotManager.roster()){
            if(!a.team.equals("ALPHA"))continue;
            var k=botKits.get(a.id);var primary=k==null||k.primary==null?(defaultPrimary==null?"":defaultPrimary.name()):k.primary.name();
            var secondary=k==null||k.secondary==null?"":k.secondary.name();
            list.add(new BaseDefenseShop.BotView(a.slot,a.name(),primary,secondary,k==null?0:k.stock,a.bot!=null&&a.bot.isAlive()));
        }
        return list;
    }
    /** Ammunition tab: a magazine for each bot's bought guns. */
    private void botAmmoRows(List<BaseDefenseShop.Row> rows,boolean near,long balance){
        for(var a:BotManager.roster()){
            var k=botKits.get(a.id);if(k==null||!a.team.equals("ALPHA"))continue;
            BotManager.defenseSync(a.id);
            for(int i=0;i<2;i++){
                var w=i==0?k.primary:k.secondary;if(w==null||BaseDefenseSupplies.product(w.id())!=null)continue;
                if(i==0&&durable(w)){
                    int left=durabilityLeft(w,k.ammo[0]),max=config.weaponDurability.get(w.id()),price=weaponRepairPrice(w,left);
                    rows.add(new BaseDefenseShop.Row("ammo","primary@"+a.slot,"[봇 "+a.name()+"] "+w.name()+" 수리·충전","내구도 "+left+"/"+max,price,1,0,false,near&&left<max&&affordable(balance,price)));
                    continue;
                }
                if(!rationed(w))continue;
                int price=discounted(ammoPrice(i==0,w));
                String what=ammoUnitLabel(w);
                rows.add(new BaseDefenseShop.Row("ammo",(i==0?"primary":"secondary")+"@"+a.slot,"[봇 "+a.name()+"] "+w.name()+" 탄약",what+" · 예비 "+k.ammo[i*2+1]+"발",price,1,0,false,near&&affordable(balance,price)));
            }
        }
    }
    /**
     * The weapon the player hands to a bot instead of paying: one they own (in hand or put away), with its rounds;
     * null when they do not own it.
     */
    private int[] handOver(ServerPlayer p,boolean primary,String id){
        int index=primary?0:1;var weapons=bought.get(p.getUUID());var mine=owned(p.getUUID(),primary);
        if(weapons!=null&&weapons[index]!=null&&weapons[index].id().equals(id)){
            syncAmmo(p);var state=ammo.get(p.getUUID());int[] rounds={state[index*2],state[index*2+1]};
            weapons[index]=null;state[index*2]=-1;state[index*2+1]=0;if(primary)switched.remove(p.getUUID());
            if(p.isAlive()&&!p.isSpectator()&&!dead(p.getUUID()))equip(p);
            return rounds;
        }
        return mine.remove(id);
    }
    /**
     * Shop "봇" button: gives bot {@code slot} (from {@code item@slot}) a primary or secondary weapon, a supply, or a
     * magazine. A weapon the player owns is handed over for free; anything else is paid from the team balance.
     */
    private String assignBot(ServerPlayer p,String kind,String id){
        requirePlayer(p);
        if(!p.isAlive()||p.isSpectator()||p.serverLevel()!=level||p.distanceToSqr(base(p))>shopReach())throw new IllegalArgumentException("살아 있는 상태로 기지 반경 "+shopRadiusText()+"블록 안에서 배정하세요.");
        int at=id.lastIndexOf('@');if(at<=0)throw new IllegalArgumentException("봇을 선택하세요.");
        String item=id.substring(0,at);int slot;
        try{slot=Integer.parseInt(id.substring(at+1));}catch(NumberFormatException e){throw new IllegalArgumentException("봇 번호가 올바르지 않습니다.");}
        var agent=BotManager.agent(slot);if(agent==null||!agent.team.equals("ALPHA"))throw new IllegalArgumentException("이 경기의 방어팀 봇이 아닙니다.");
        var botId=agent.id;String botName=agent.name();
        BotManager.defenseSync(botId);
        var k=botKits.computeIfAbsent(botId,key->new BotKit());
        String result;
        switch(kind){
            case "primary","secondary"->{
                boolean primary=kind.equals("primary");int index=primary?0:1;
                if(item.equals("default"))throw new IllegalArgumentException("기본 레이저 피스톨은 모든 봇이 이미 가지고 있습니다.");
                var weapon=(primary?primaryCatalog():catalog.secondary()).stream().filter(w->w.id().equals(item)&&!w.commandOnly()).findFirst()
                        .orElseThrow(()->new IllegalArgumentException("배정할 수 있는 무기 ID가 아닙니다."));
                if(primary?!BotManager.supportedPrimary(weapon):!BotManager.supportedSecondary(weapon))throw new IllegalArgumentException("봇이 사용할 수 없는 무기입니다.");
                var current=primary?k.primary:k.secondary;
                if(current!=null&&current.id().equals(item))throw new IllegalArgumentException(botName+" 봇이 이미 사용 중인 무기입니다.");
                int[] rounds=handOver(p,primary,item);
                if(rounds==null){
                    String taken=holder(p,primary,item);if(!taken.isEmpty())throw new IllegalArgumentException(taken+" 님이 이미 보유한 무기입니다.");
                    if(wave<config.unlock(primary,item))throw new IllegalArgumentException(config.unlock(primary,item)+"웨이브부터 구매할 수 있습니다.");
                    int price=weaponPrice(primary,config.price(primary,item));
                    spend(p,price,weapon.name()+" → "+botName);count(p.getUUID(),"purchase:bot:"+kind+":"+item,1);
                    rounds=new int[]{-1,0};result=botName+" 봇에게 "+weapon.name()+" 구매·배정 완료";
                }else result=botName+" 봇에게 "+weapon.name()+" 전달 완료";
                if(primary)k.primary=weapon;else{k.secondary=weapon;k.stock=0;}
                k.ammo[index*2]=rounds[0];k.ammo[index*2+1]=rounds[1];
            }
            case "supply"->{
                var product=BaseDefenseSupplies.product(item);var weapon=supplies.weapon(item);
                if(product==null||weapon==null||item.equals("60"))throw new IllegalArgumentException(item.equals("60")?"방탄복은 봇에게 배정할 수 없습니다.":"배정할 수 없는 보조무기입니다.");
                if(!BotManager.supportedSecondary(weapon))throw new IllegalArgumentException("봇이 사용할 수 없는 보조무기입니다.");
                if(k.secondary==null||!k.secondary.id().equals(item)){k.secondary=weapon;k.stock=0;k.ammo[2]=-1;k.ammo[3]=0;}
                if(k.stock>=product.maximum())throw new IllegalArgumentException(botName+" 봇의 "+product.name()+" 보유 한도("+product.maximum()+")에 도달했습니다.");
                spend(p,discounted(product.price()),product.name()+" → "+botName);count(p.getUUID(),"purchase:bot:supply:"+item,1);
                k.stock++;result=botName+" 봇 "+product.name()+" "+k.stock+"/"+product.maximum();
            }
            case "ammo"->{
                int index=item.equals("secondary")?1:0;var weapon=index==0?k.primary:k.secondary;
                if(weapon==null||BaseDefenseSupplies.product(weapon.id())!=null)throw new IllegalArgumentException("먼저 봇에게 "+(index==0?"주무기":"보조무기")+"를 배정하세요.");
                if(index==0&&durable(weapon)){
                    int max=config.weaponDurability.get(weapon.id()),left=durabilityLeft(weapon,k.ammo[0]);
                    if(left>=max)throw new IllegalArgumentException("내구도가 이미 가득 찼습니다.");
                    spend(p,weaponRepairPrice(weapon,left),weapon.name()+" 수리·충전 → "+botName);k.ammo[0]=max;
                    BotManager.defenseLoadout(botId);return botName+" 봇 무기 수리·충전 완료";
                }
                int price=discounted(ammoPrice(index==0,weapon));
                spend(p,price,weapon.name()+" 탄약 → "+botName);count(p.getUUID(),"purchase:bot:ammo:"+item,1);
                k.ammo[index*2+1]=(int)Math.min(Integer.MAX_VALUE,(long)k.ammo[index*2+1]+unit(weapon));
                result=botName+" 봇 "+weapon.name()+" 탄약 보충 · 예비 "+k.ammo[index*2+1]+"발";
            }
            default->throw new IllegalArgumentException("봇에게 배정할 수 없는 상품입니다.");
        }
        BotManager.defenseLoadout(botId);
        return result;
    }
    /**
     * Where a defending bot with construction blocks sets the next one: a wall 5 blocks out from the nearest standing
     * tower, across the way to the nearest enemy entrance, five wide and two high (the bottom row first); null when
     * it stands complete or no cell is free.
     */
    net.minecraft.core.BlockPos botBuildSpot(net.minecraft.world.entity.LivingEntity bot){
        var site=objectives.sites().stream().filter(s->s.health>0).min(Comparator.comparingDouble(s->s.position.distanceToSqr(bot.position()))).orElse(null);
        if(site==null)return null;
        var from=site.position;
        var entrance=plan.entrances().stream().map(e->e.spawn().vector()).min(Comparator.comparingDouble(v->v.distanceToSqr(from))).orElse(null);
        Vec3 out=entrance==null?bot.position().subtract(from):entrance.subtract(from);out=new Vec3(out.x,0,out.z);
        if(out.lengthSqr()<1e-4)out=new Vec3(1,0,0);out=out.normalize();
        var side=new Vec3(-out.z,0,out.x);
        for(int layer=0;layer<2;layer++)for(int offset:new int[]{0,1,-1,2,-2}){
            var column=from.add(out.scale(5)).add(side.scale(offset));
            int x=net.minecraft.util.Mth.floor(column.x),z=net.minecraft.util.Mth.floor(column.z);
            var ground=groundAt(x,z,(int)Math.floor(from.y));if(ground==null)continue;
            var cell=ground.above(layer);
            if(layer==1&&!constructionAt(ground))continue; // the top row goes only on a block of the bottom row
            if(constructionAt(cell))continue;
            if(supplies.placeable(level,cell,bot))return cell;
        }
        return null;
    }
    /** The lowest open cell standing on solid ground (or a construction block) near height {@code y}; null if none. */
    private net.minecraft.core.BlockPos groundAt(int x,int z,int y){
        for(int at=y+3;at>=y-3;at--){
            var cell=new net.minecraft.core.BlockPos(x,at,z);var floor=cell.below();
            if(!level.getBlockState(cell).getCollisionShape(level,cell).isEmpty())continue;
            if(level.getBlockState(floor).isFaceSturdy(level,floor,net.minecraft.core.Direction.UP))return cell;
        }
        return null;
    }
    private boolean constructionAt(net.minecraft.core.BlockPos cell){
        return !level.getEntitiesOfClass(BaseDefenseFacility.class,new net.minecraft.world.phys.AABB(cell).deflate(.1),f->f.isAlive()&&f.construction()).isEmpty();
    }
    /** A defending bot sets one of its construction blocks at {@code cell} (one stock). */
    boolean botPlaceBlock(net.minecraft.world.entity.LivingEntity bot,net.minecraft.core.BlockPos cell){
        if(botStock(bot.getUUID(),"61")<=0||!supplies.placeable(level,cell,bot))return false;
        if(!supplies.placeFor(level,bot.getUUID(),cell))return false;
        botSupplyUsed(bot.getUUID(),"61");return true;
    }
    // ---- /gungang debug defense (operators) ----
    private void debugRequireStarted(){if(closed||!started)throw new IllegalArgumentException("기지방어 준비 시간이 끝난 뒤(웨이브 1 시작 후)에 사용할 수 있습니다.");}
    /** Ends the current phase on the next tick: a night is cleared (with its reward), a day starts the next night. */
    public String debugSkip(){debugRequireStarted();remaining=1;return resting?"낮 준비 시간을 건너뜁니다.":"현재 웨이브를 클리어 처리합니다.";}
    /** Jumps to wave {@code number}: the field is cleared and that wave starts on the next tick. */
    public String debugWave(int number){
        debugRequireStarted();if(number<1||number>WAVES)throw new IllegalArgumentException("웨이브는 1~"+WAVES+"입니다.");
        clearEnemies();missions.endWave();wave=number;resting=true;remaining=1;
        for(var p:players())if(dead.remove(p.getUUID()))LobbyManager.reviveDefense(p);
        dead.removeAll(botIds());
        return "웨이브 "+number+"/"+WAVES+"로 이동합니다.";
    }
    public String debugMoney(long amount){teamMoney=Math.max(0,teamMoney+amount);return "팀 자금 $"+teamMoney;}
    /** Removes every enemy on the field (no kill credit); those not yet spawned keep coming. */
    public String debugKill(){int n=enemies.size();for(var e:enemies)e.discard();enemies.clear();deployments.clear();return "필드의 적 "+n+"마리를 제거했습니다.";}
    public String debugSpawn(BaseDefenseRoster.Kind kind,int count){
        debugRequireStarted();int spawned=0;for(int i=0;i<count;i++)if(spawnKind(kind,0))spawned++;
        return kind.label+" "+spawned+"/"+count+"마리 생성";
    }
    public String debugTower(int index,int value){
        var sites=objectives.sites();if(index<0||index>=sites.size())throw new IllegalArgumentException("이 맵의 송신탑은 A~"+(char)('A'+sites.size()-1)+"입니다.");
        var site=sites.get(index);objectives.set(site,value);health=objectives.health();
        return "송신탑 "+site.name()+" 체력 "+site.health+"/"+site.maximum;
    }
    public String debugRevive(){int n=0;for(var p:players())if(dead.remove(p.getUUID())){LobbyManager.reviveDefense(p);n++;}for(var id:botIds())if(dead.remove(id))n++;return n+"명을 부활시켰습니다.";}
    private void clearEnemies(){
        count(null,"unspawned",pending.size());pending.clear();splitStages.clear();burns.clear();
        for(var arrow:level.getEntitiesOfClass(BaseDefenseArrow.class,new net.minecraft.world.phys.AABB(base(),base()).inflate(4096)))arrow.discard();
        for(var e:enemies)e.discard();enemies.clear();deployments.clear();
        refreshChunks();
        blockedSince=-1;spawnWarning=false;
    }
    public void close(){
        if(closed)return;finish("ABORTED");closed=true;supplies.close();lights.close();objectives.close();repairedPacks.clear();dead.clear();disconnected.clear();missions.endWave();facilities.close();clearEnemies();
        for(var id:members){var p=server.getPlayerList().getPlayer(id);if(p!=null)GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new BaseDefenseShop.View(session,false,false,false,0,0,0,false,"경기 종료",0,List.of()))));}
        members.clear();ammo.clear();switched.clear();bought.clear();botKits.clear();ownedPrimaries.clear();ownedSecondaries.clear();shopSequences.clear();shopRequests.clear();
    }
}
