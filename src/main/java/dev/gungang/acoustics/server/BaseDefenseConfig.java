package dev.gungang.acoustics.server;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Independent economy; reloaded once before each match, never during a purchase. */
public final class BaseDefenseConfig {
    /** Starting contribution per human participant, credited once to the shared team balance. */
    public int startingMoney=60;
    /** Fallback weapon prices for IDs without an entry in primaryPrices / secondaryPrices; repairPrice buys 긴급 수리. */
    public int primaryPrice=600,secondaryPrice=300,repairPrice=250;
    /** Issued free to every defender until another secondary is bought (empty: none). */
    public String defaultSecondary="82";
    /** Weapons the shop sells; null (omitted) sells the whole catalog, [] sells none. */
    public List<String> shopPrimary=null,shopSecondary=null;
    /** Price of one ammo purchase per weapon ID, independent of weapon price; ammoUnits overrides magazine size. */
    public int defaultAmmoPrice=20;
    public Map<String,Integer> ammoPrices=defaultAmmoPrices();
    /** Explicit rounds per purchase (overrides ammoMagazines); absent IDs buy issued magazines. */
    public Map<String,Integer> ammoUnits=new LinkedHashMap<>(Map.of("26",16,"19",3,"21",3,"30",3,"05",5,"33",36,"37",40));
    /** Issued magazines per purchase for weapons without ammoUnits; absent IDs buy one. */
    public Map<String,Integer> ammoMagazines=defaultAmmoMagazines();
    public static Map<String,Integer> defaultAmmoMagazines(){
        var m=new LinkedHashMap<String,Integer>();
        for(String id:new String[]{"08","01","02","09","07","13","04","06","25","03","22","20","34"})m.put(id,2);
        m.put("15",5);m.put("17",3);
        return m;
    }
    public Map<String,Integer> weaponDurability=new LinkedHashMap<>(Map.of("88",255,"16",255,"29",384,"31",512,"27",512,"32",384));
    public Map<String,Integer> weaponRepairPrices=new LinkedHashMap<>(Map.of("88",60,"16",90,"29",110,"31",130,"27",100,"32",110));
    public List<String> rechargeableWeapons=new ArrayList<>(List.of("27","32"));
    public List<String> ammoPerRound=new ArrayList<>();
    public Map<String,Integer> primaryPrices=defaultPrimaryPrices(),secondaryPrices=new LinkedHashMap<>();
    public static Map<String,Integer> defaultPrimaryPrices(){
        var m=new LinkedHashMap<String,Integer>();
        String[] ids={"08","01","02","09","15","17","07","13","04","06","25","26","18","24","34","19","21","30","88","16","29","31","27","32","03","22","20","14","05"};
        int[] prices={180,240,240,240,270,270,300,300,390,390,390,450,600,600,600,720,720,720,360,450,660,780,600,660,390,450,450,600,840};
        for(int i=0;i<ids.length;i++)m.put(ids[i],prices[i]);return m;
    }
    public static Map<String,Integer> defaultAmmoPrices(){
        var m=new LinkedHashMap<String,Integer>();
        String[] ids={"08","01","02","09","15","17","07","13","04","06","25","26","18","24","34","19","21","30","03","22","20","14","05"};
        int[] prices={10,15,15,15,16,16,18,18,24,24,24,14,36,36,36,45,45,45,24,28,14,36,52};
        for(int i=0;i<ids.length;i++)m.put(ids[i],prices[i]);return m;
    }
    public Map<String,Integer> primaryUnlocks=new LinkedHashMap<>(),secondaryUnlocks=new LinkedHashMap<>();
    /** The supply station kit (/defense buy facility supply): price, unlock wave, health, and seconds between resupplies per player. */
    public int supplyPrice=800,supplyUnlock=2,supplyHealth=200,supplyCooldownSeconds=30;
    /** Placed facilities: total and per-player limits, and how far from the base they may stand. */
    public int maxFacilities=24,facilitiesPerPlayer=6,buildRadius=64;
    /** Repairing a facility or a construction-block wall (looking at it): price and health per use. */
    public int facilityRepairPrice=50,facilityRepairAmount=50;
    public int reconnectGraceSeconds=120;
    public double roundStatGrowth=.07;
    // ---- sections editable in base-defense.json (added to an older file with their defaults on load) ----
    /** Night length, day (preparation) length, spawn deadline before the night ends, and the longest gap between spawn groups, in seconds. */
    /** One level of a tower module: its price and what it does (fields a module does not use stay 0). */
    public static final class ModuleLevel{
        public int price;public double value,min,max,radius,interval;public int targets;
        public ModuleLevel(){}
        static ModuleLevel of(int price,double value){var l=new ModuleLevel();l.price=price;l.value=value;return l;}
    }
    /**
     * A tower module bought level by level in the shop. Known ids: fortify (value: total tower health added),
     * regen (value: health per second per tower), supply (interval: seconds per magazine), medic (value: health per
     * second, radius), discount (value: weapon / ammo price cut %), bounty (value: kill money +%), coin (min..max %:
     * balance after each round), module_discount (value: module price cut %), broadcast_fee (value: damage, radius,
     * targets per tower, interval seconds), spotlight (radius: lit area; level 3 value: enemy slow %).
     */
    public static final class Module{public String id,name;public List<ModuleLevel> levels=new ArrayList<>();
        public Module(){}
        Module(String id,String name,ModuleLevel... levels){this.id=id;this.name=name;this.levels=new ArrayList<>(List.of(levels));}
    }
    static final Set<String> MODULE_IDS=Set.of("fortify","regen","supply","medic","discount","bounty","coin","module_discount","broadcast_fee","material","turret_service","spotlight");
    static List<Module> defaultModules(){
        var L=new ArrayList<Module>();
        L.add(new Module("fortify","견고한 타워",ModuleLevel.of(750,600),ModuleLevel.of(1500,600),ModuleLevel.of(2250,600)));
        L.add(new Module("regen","자가 수리",ModuleLevel.of(500,1),ModuleLevel.of(750,2),ModuleLevel.of(1250,3),ModuleLevel.of(2000,4),ModuleLevel.of(3000,5)));
        var supply=new Module("supply","보급 전문가",ModuleLevel.of(800,0),ModuleLevel.of(1600,0),ModuleLevel.of(3200,0));
        double[] gaps={30,24,18};for(int i=0;i<3;i++)supply.levels.get(i).interval=gaps[i];L.add(supply);
        var medic=new Module("medic","적십자 구호현장",ModuleLevel.of(400,1),ModuleLevel.of(600,2),ModuleLevel.of(900,3),ModuleLevel.of(1300,4),ModuleLevel.of(1800,5),ModuleLevel.of(2400,5));
        for(int i=0;i<6;i++)medic.levels.get(i).radius=i<5?12:24;L.add(medic);
        L.add(new Module("discount","방산비리",ModuleLevel.of(400,5),ModuleLevel.of(800,10),ModuleLevel.of(1200,20),ModuleLevel.of(1600,40)));
        L.add(new Module("bounty","와정규의 인터폴 수배",ModuleLevel.of(500,15),ModuleLevel.of(1000,30),ModuleLevel.of(1600,50),ModuleLevel.of(2300,75),ModuleLevel.of(3000,100)));
        var coin=new Module("coin","비버니 코인",ModuleLevel.of(300,0),ModuleLevel.of(800,0),ModuleLevel.of(1500,0),ModuleLevel.of(2200,0));
        double[][] range={{95,105},{94,108},{91,117},{86,132}};for(int i=0;i<4;i++){coin.levels.get(i).min=range[i][0];coin.levels.get(i).max=range[i][1];}L.add(coin);
        L.add(new Module("module_discount","용팔이의 비탄의 협곡",ModuleLevel.of(600,10),ModuleLevel.of(1200,20),ModuleLevel.of(2500,40)));
        var fee=new Module("broadcast_fee","TV가 없어도 납부하는 수신료의 가치",ModuleLevel.of(1000,12),ModuleLevel.of(1800,17),ModuleLevel.of(2700,24),ModuleLevel.of(3900,24),ModuleLevel.of(5500,24));
        for(int i=0;i<5;i++){var l=fee.levels.get(i);l.radius=i<3?24:32;l.targets=i<3?3:i<4?4:8;l.interval=1;}L.add(fee);
        // value: durability of barriers, construction blocks and body armor in % of the normal one (cumulative).
        L.add(new Module("material","AS 서비스 센터",ModuleLevel.of(1000,125),ModuleLevel.of(1500,160),ModuleLevel.of(2250,210),ModuleLevel.of(3000,275)));
        // Level 1: turret health +value, level 2: turret ammo capacity +value, level 3: turret repair speed x value.
        L.add(new Module("turret_service","오버클록",ModuleLevel.of(1500,100),ModuleLevel.of(2200,60),ModuleLevel.of(3000,2)));
        L.add(spotlight());
        return L;
    }
    /** radius: lit area around each tower; level 3 value: enemy movement / attack rate cut %. */
    static Module spotlight(){
        var light=new Module("spotlight","스포트라이트",ModuleLevel.of(500,0),ModuleLevel.of(2500,0),ModuleLevel.of(5000,15));
        for(var l:light.levels)l.radius=24;
        return light;
    }
    /** Tower modules in shop order ([01], [02], ...). */
    public List<Module> modules=defaultModules();
    public Module module(String id){return modules.stream().filter(m->m.id.equals(id)).findFirst().orElse(null);}
    public static final class Timing{public int waveSeconds=210,preparationSeconds=60,spawnStopSeconds=30,maxSpawnGapSeconds=6;}
    /** Wave clear bonus = waveClearBase + waveClearPerRound x round. */
    public static final class Rewards{public int waveClearBase=75,waveClearPerRound=25;}
    /** Per cleared wave: perWave + performance (0..performanceMax); clearing every wave adds allClearBonus. */
    public static final class Experience{public int perWave=16,performanceMax=8,allClearBonus=80;}
    /**
     * Scaling weights in percent: weight = base + per x (players or round). Bosses (mega, magma): health =
     * ceil(ceil(health x player weight) x round weight). Missions: reward = ceil(ceil(base x round weight) x player
     * weight) (the kill mission skips the round weight). Golden slime: ceil(goldenHealth x player weight) x the
     * ordinary round growth.
     */
    public static final class Scaling{
        public int bossPlayerBase=25,bossPlayerPer=75,bossRoundBase=45,bossRoundPer=55;
        public int missionPlayerBase=15,missionPlayerPer=85,missionRoundBase=45,missionRoundPer=55;
        public int goldenPlayerBase=25,goldenPlayerPer=75;
    }
    /** Round missions: the kill quota and every side mission's goal, time and base reward. */
    public static final class Missions{
        public int killQuotaPercent=80,killRewardPerTarget=8;
        public int telepathyReward=125,telepathyHoldSeconds=16,telepathyLimitSeconds=240;public double telepathyRadius=12;
        public int blackoutReward=85,blackoutSeconds=60;
        public int deliveryReward=200,safeReward=165,slotsReward=150,sideLimitSeconds=240,safeRevealSeconds=60;
        public int goldenReward=185,goldenSpawnSeconds=120;public double goldenHealth=333,goldenSpeedMultiplier=2.4;
        /** [08]~[11]: from which round they can be drawn. */
        public int lateMissionsFromRound=8;
        public int cleanupReward=175,cleanupStains=32;
        public int tailReward=175,tailKills=32;
        public int lightingReward=175,lightingCoils=20,lightingDelaySeconds=60,lightingSpacing=8;
        public double redMoonDamageMultiplier=2,redMoonMoneyMultiplier=2;
    }
    /** Enemy attacks beyond kind stats: burns (damage per second, x round growth), creeper blasts, arrow headshots, boss knockback. */
    public static final class Combat{
        public double magmaBurnDamage=7;public int magmaBurnSeconds=5;
        public double fireArrowBurnDamage=3;public int fireArrowBurnSeconds=5;
        public double creeperBlastRadius=12;public int creeperFuseTicks=30;
        public double arrowHeadshotMultiplier=1.5,bossKnockbackResistance=.75;
    }
    /** Towers and the shop: total starting tower health (split between towers), 긴급 수리 amount, supply station healing, shop reach. */
    public static final class Base{
        public int towerHealth=1200,repairAmount=250,resupplyHeal=25;public double shopRadius=12;
    }
    /** Defending bots: guard radius around a tower, 텔레파시 meeting radius, and when a swarm makes them drop the meeting to survive. */
    public static final class Bots{
        public double guardRadius=32,gatherRadius=8,swarmRange=12;
        public int swarmAroundBot=6,swarmAtTower=8,swarmBossWeight=4;
    }
    /** One enemy kind: name shown, base health / damage / movement speed, and kill reward. */
    public static final class KindStats{
        public String label;public double health,damage,speed;public int reward;
        public KindStats(){}
        KindStats(BaseDefenseRoster.Kind k){label=k.defaultLabel;health=k.defaultHealth;damage=k.defaultDamage;speed=k.defaultSpeed;reward=k.defaultReward;}
    }
    /** Enemy behaviour: movement multiplier, ticks between attacks, sight ranges (blocks) and how close a seen target is chased; per-kind stats. */
    public static final class Enemies{
        public double speedMultiplier=1.15,playerSight=44,skeletonSight=52,facilitySight=28,chaseRange=28;
        public int meleeCooldownTicks=16,rangedCooldownTicks=32;
        public Map<String,KindStats> kinds=defaultKinds();
    }
    static Map<String,KindStats> defaultKinds(){var m=new LinkedHashMap<String,KindStats>();for(var k:BaseDefenseRoster.Kind.values())m.put(k.name(),new KindStats(k));return m;}
    public static final class Supply {public int price,maximum,seconds;public Supply(){}Supply(BaseDefenseSupplies.Product p){price=p.price();maximum=p.maximum();seconds=p.seconds();}}
    public Map<String,Supply> supplies=defaultSupplies();
    static Map<String,Supply> defaultSupplies(){var map=new LinkedHashMap<String,Supply>();for(var p:BaseDefenseSupplies.PRODUCTS)map.put(p.id(),new Supply(p));return map;}
    public Timing timing=new Timing();
    public Rewards rewards=new Rewards();
    public Experience experience=new Experience();
    public Enemies enemies=new Enemies();
    public Scaling scaling=new Scaling();
    public Missions missions=new Missions();
    public Combat combat=new Combat();
    public Base base=new Base();
    public Bots bots=new Bots();
    /** Rounds 1-32: enemy kind -> count per starting player (MEGA and MAGMA: per match, their health scales with players instead). */
    public List<Map<String,Integer>> rounds=BaseDefenseRoster.defaultRounds();
    /** Settings nothing reads any more, removed from older files on load. */
    private static final List<String> OBSOLETE=List.of("killReward","waveReward","missionReward","fortifyPrice","medicalPrice","baseHealth","maxEnemies","intermissionSeconds","preparationSeconds","enemyWeapon","ammoRules",
            "wallPrice","turretPrice","wallUnlock","turretUnlock","wallHealth","turretHealth","turretDamage","turretIntervalTicks","turretRange");
    private static final List<String> SECTIONS=List.of("timing","rewards","experience","enemies","scaling","missions","combat","base","bots","rounds","modules","supplies","defaultAmmoPrice","ammoUnits","ammoMagazines","weaponDurability","weaponRepairPrices","rechargeableWeapons");
    public static BaseDefenseConfig load(){
        Path path=ServerFiles.root().resolve("server/base-defense.json");
        try{
            BaseDefenseConfig c;
            if(Files.exists(path))c=ServerFiles.GSON.fromJson(Files.readString(path,StandardCharsets.UTF_8),BaseDefenseConfig.class);
            else {c=new BaseDefenseConfig();Files.createDirectories(path.getParent());Files.writeString(path,ServerFiles.GSON.toJson(c),StandardCharsets.UTF_8);}
            validate(c);
            addMissingSections(path,c);
            return c;
        }catch(java.io.IOException|RuntimeException e){throw new IllegalArgumentException("기지방어 설정: "+e.getMessage(),e);}
    }
    public static void validate(BaseDefenseConfig c){
            if(c!=null&&(c.reconnectGraceSeconds<0||c.reconnectGraceSeconds>600))throw new IllegalArgumentException("재접속 유예는 0~600초입니다.");
            if(c==null)throw new IllegalArgumentException("빈 설정");
            if(c.defaultAmmoPrice<0||c.defaultAmmoPrice>1000000||c.ammoUnits==null||c.weaponDurability==null||c.weaponRepairPrices==null||c.rechargeableWeapons==null)throw new IllegalArgumentException("탄약·내구도 설정을 확인하세요.");
            for(var map:List.of(c.ammoUnits,c.weaponDurability))for(var value:map.values())if(value==null||value<1||value>1000000)throw new IllegalArgumentException("구매 발수와 내구도는 1~1000000입니다.");
            if(c.ammoMagazines==null)c.ammoMagazines=defaultAmmoMagazines();
            for(var value:c.ammoMagazines.values())if(value==null||value<1||value>1000)throw new IllegalArgumentException("구매 탄창 수는 1~1000입니다.");
            for(var value:c.weaponRepairPrices.values())if(value==null||value<0||value>1000000)throw new IllegalArgumentException("수리 가격은 0~1000000입니다.");
            for(String id:c.weaponDurability.keySet())if(!c.weaponRepairPrices.containsKey(id))throw new IllegalArgumentException("내구도 무기의 수리 가격이 없습니다: "+id);
            for(String id:c.rechargeableWeapons)if(!c.weaponDurability.containsKey(id))throw new IllegalArgumentException("충전 무기의 내구도가 없습니다: "+id);
            validateSections(c);
            if(!Double.isFinite(c.roundStatGrowth)||c.roundStatGrowth<0||c.roundStatGrowth>1)throw new IllegalArgumentException("roundStatGrowth는 0~1입니다.");
            for(int n:new int[]{c.startingMoney,c.primaryPrice,c.secondaryPrice,c.repairPrice,c.supplyPrice})
                if(n<0||n>1000000)throw new IllegalArgumentException("금액은 0~1000000");
            if(c.primaryPrices==null||c.secondaryPrices==null||c.defaultSecondary==null||c.ammoPrices==null||c.ammoPerRound==null)throw new IllegalArgumentException("null 설정");
            for(var n:c.ammoPrices.values())if(n==null||n<0||n>1000000)throw new IllegalArgumentException("잘못된 탄약 가격");
            for(var prices:List.of(c.primaryPrices,c.secondaryPrices))for(var n:prices.values())if(n==null||n<0||n>1000000)throw new IllegalArgumentException("잘못된 무기 가격");
            if(c.primaryUnlocks==null||c.secondaryUnlocks==null)throw new IllegalArgumentException("해금 설정은 null일 수 없습니다.");
            for(var unlocks:List.of(c.primaryUnlocks,c.secondaryUnlocks))for(var n:unlocks.values())if(n==null||n<1||n>BaseDefenseMatch.WAVES)throw new IllegalArgumentException("무기 해금 웨이브는 1~"+BaseDefenseMatch.WAVES);
            for(int n:new int[]{c.supplyUnlock})if(n<1||n>BaseDefenseMatch.WAVES)throw new IllegalArgumentException("시설 해금 웨이브는 1~"+BaseDefenseMatch.WAVES);
            for(int n:new int[]{c.supplyHealth})if(n<1||n>1024)throw new IllegalArgumentException("시설 체력은 1~1024");
            if(c.facilityRepairPrice<0||c.facilityRepairPrice>1000000||c.facilityRepairAmount<1||c.facilityRepairAmount>1024)throw new IllegalArgumentException("시설 수리 가격 0~1000000, 수리량 1~1024");
            if(c.maxFacilities<1||c.maxFacilities>32||c.facilitiesPerPlayer<1||c.facilitiesPerPlayer>12||c.buildRadius<12||c.buildRadius>128
                    ||c.supplyCooldownSeconds<5||c.supplyCooldownSeconds>600)
                throw new IllegalArgumentException("시설 설정 범위: 전체 1~32, 개인 1~12, 반경 12~128, 보급 5~600초");
    }
    private static void validateSections(BaseDefenseConfig c){
        if(c.timing==null)c.timing=new Timing();if(c.rewards==null)c.rewards=new Rewards();if(c.experience==null)c.experience=new Experience();
        if(c.enemies==null)c.enemies=new Enemies();
        if(c.scaling==null)c.scaling=new Scaling();if(c.missions==null)c.missions=new Missions();if(c.combat==null)c.combat=new Combat();
        if(c.base==null)c.base=new Base();if(c.bots==null)c.bots=new Bots();if(c.rounds==null)c.rounds=BaseDefenseRoster.defaultRounds();
        if(c.supplies==null)c.supplies=defaultSupplies();
        for(var entry:c.supplies.entrySet()){
            var p=entry.getValue();if(BaseDefenseSupplies.PRODUCTS.stream().noneMatch(s->s.id().equals(entry.getKey()))||p==null||p.price<0||p.price>1000000||p.maximum<1||p.maximum>64||p.seconds<0||p.seconds>3600)throw new IllegalArgumentException("supplies: 등록 ID, 가격 0~1000000, 보유 1~64, 쿨타임 0~3600초");
            if((entry.getKey().equals("60")||entry.getKey().equals("93"))&&p.maximum!=1)throw new IllegalArgumentException("방탄복과 제트팩 보유 한도는 1입니다.");
        }
        for(var entry:defaultSupplies().entrySet())c.supplies.putIfAbsent(entry.getKey(),entry.getValue());
        var t=c.timing;
        if(t.waveSeconds<30||t.waveSeconds>1800||t.preparationSeconds<5||t.preparationSeconds>300||t.spawnStopSeconds<0||t.spawnStopSeconds>=t.waveSeconds||t.maxSpawnGapSeconds<1||t.maxSpawnGapSeconds>120)
            throw new IllegalArgumentException("timing: 밤 30~1800초, 준비 5~300초, 스폰 마감 0~(밤 길이 미만)초, 최대 스폰 간격 1~120초");
        var r=c.rewards;for(int n:new int[]{r.waveClearBase,r.waveClearPerRound})if(n<0||n>1000000)throw new IllegalArgumentException("rewards: 금액은 0~1000000");
        var x=c.experience;if(x.perWave<0||x.perWave>1000||x.performanceMax<0||x.performanceMax>1000||x.allClearBonus<0||x.allClearBonus>100000)throw new IllegalArgumentException("experience: 웨이브 0~1000, 퍼포먼스 0~1000, 전 웨이브 클리어 0~100000");
        var sc=c.scaling;
        for(int n:new int[]{sc.bossPlayerBase,sc.bossPlayerPer,sc.bossRoundBase,sc.bossRoundPer,sc.missionPlayerBase,sc.missionPlayerPer,sc.missionRoundBase,sc.missionRoundPer,sc.goldenPlayerBase,sc.goldenPlayerPer})
            if(n<0||n>10000)throw new IllegalArgumentException("scaling: 가중치는 0~10000%");
        var ms=c.missions;
        if(ms.killQuotaPercent<1||ms.killQuotaPercent>100||ms.killRewardPerTarget<0||ms.killRewardPerTarget>100000)throw new IllegalArgumentException("missions: 킬 미션 비율 1~100%, 목표당 보상 0~100000");
        for(int n:new int[]{ms.telepathyReward,ms.blackoutReward,ms.goldenReward,ms.deliveryReward,ms.safeReward,ms.slotsReward})if(n<0||n>1000000)throw new IllegalArgumentException("missions: 보상은 0~1000000");
        if(ms.telepathyHoldSeconds<1||ms.telepathyHoldSeconds>ms.telepathyLimitSeconds||ms.telepathyLimitSeconds>1800||!(ms.telepathyRadius>=1&&ms.telepathyRadius<=128))
            throw new IllegalArgumentException("missions: 텔레파시 유지 1초~제한 시간, 제한 1800초 이하, 반경 1~128");
        if(ms.sideLimitSeconds<1||ms.sideLimitSeconds>1800||ms.safeRevealSeconds<0||ms.safeRevealSeconds>=ms.sideLimitSeconds)throw new IllegalArgumentException("missions: 보조미션 제한 1~1800초, 암호 출현은 제한 시간 미만");
        if(ms.blackoutSeconds<1||ms.blackoutSeconds>1800||ms.goldenSpawnSeconds<1||ms.goldenSpawnSeconds>1800)throw new IllegalArgumentException("missions: 정전·황금 슬라임 시간은 1~1800초");
        if(!(ms.goldenHealth>=1&&ms.goldenHealth<=100000)||!(ms.goldenSpeedMultiplier>=.1&&ms.goldenSpeedMultiplier<=10))throw new IllegalArgumentException("missions: 황금 슬라임 체력 1~100000, 속도 배수 0.1~10");
        for(int n:new int[]{ms.cleanupReward,ms.tailReward,ms.lightingReward})if(n<0||n>1000000)throw new IllegalArgumentException("missions: 보상은 0~1000000");
        if(ms.lateMissionsFromRound<1||ms.lateMissionsFromRound>1000||ms.cleanupStains<1||ms.cleanupStains>256||ms.tailKills<1||ms.tailKills>10000||ms.lightingCoils<1||ms.lightingCoils>128
                ||ms.lightingDelaySeconds<0||ms.lightingDelaySeconds>1800||ms.lightingSpacing<1||ms.lightingSpacing>64)
            throw new IllegalArgumentException("missions: [08]~[11] 등장 라운드 1~1000, 얼룩 1~256, 처치 1~10000, 코일 1~128, 설치 시간 0~1800초, 간격 1~64");
        if(!(ms.redMoonDamageMultiplier>=0&&ms.redMoonDamageMultiplier<=100)||!(ms.redMoonMoneyMultiplier>=0&&ms.redMoonMoneyMultiplier<=100))throw new IllegalArgumentException("missions: 붉은 달 배수 0~100");
        var cb=c.combat;
        if(!(cb.magmaBurnDamage>=0&&cb.magmaBurnDamage<=10000)||!(cb.fireArrowBurnDamage>=0&&cb.fireArrowBurnDamage<=10000)||cb.magmaBurnSeconds<0||cb.magmaBurnSeconds>60||cb.fireArrowBurnSeconds<0||cb.fireArrowBurnSeconds>60)
            throw new IllegalArgumentException("combat: 화상 피해 0~10000, 화상 시간 0~60초");
        if(!(cb.creeperBlastRadius>=1&&cb.creeperBlastRadius<=64)||cb.creeperFuseTicks<1||cb.creeperFuseTicks>200||!(cb.arrowHeadshotMultiplier>=0&&cb.arrowHeadshotMultiplier<=10)||!(cb.bossKnockbackResistance>=0&&cb.bossKnockbackResistance<=1))
            throw new IllegalArgumentException("combat: 크리퍼 폭발 반경 1~64, 점화 1~200틱, 헤드샷 배수 0~10, 보스 넉백 저항 0~1");
        var b=c.base;
        if(b.towerHealth<1||b.towerHealth>1000000||b.repairAmount<1||b.repairAmount>1000000||b.resupplyHeal<0||b.resupplyHeal>1000||!(b.shopRadius>=1&&b.shopRadius<=128))
            throw new IllegalArgumentException("base: 송신탑 체력 1~1000000, 수리량 1~1000000, 보급 회복 0~1000, 상점 반경 1~128");
        var bt=c.bots;
        if(!(bt.guardRadius>=4&&bt.guardRadius<=256)||!(bt.gatherRadius>=1&&bt.gatherRadius<=128)||!(bt.swarmRange>=1&&bt.swarmRange<=64)||bt.swarmAroundBot<1||bt.swarmAroundBot>500||bt.swarmAtTower<1||bt.swarmAtTower>500||bt.swarmBossWeight<0||bt.swarmBossWeight>100)
            throw new IllegalArgumentException("bots: 방어 반경 4~256, 집결 반경 1~128, 몰림 판정 거리 1~64, 몰림 기준 1~500마리, 보스 가중치 0~100");
        var e=c.enemies;
        if(!(e.speedMultiplier>=.1&&e.speedMultiplier<=5)||e.meleeCooldownTicks<1||e.meleeCooldownTicks>200||e.rangedCooldownTicks<1||e.rangedCooldownTicks>400)throw new IllegalArgumentException("enemies: 속도 배수 0.1~5, 공격 간격 1~200 / 1~400틱");
        for(double d:new double[]{e.playerSight,e.skeletonSight,e.facilitySight,e.chaseRange})if(!(d>=1&&d<=128))throw new IllegalArgumentException("enemies: 감지·추적 거리는 1~128블록");
        if(e.kinds==null)e.kinds=defaultKinds();
        for(var entry:e.kinds.entrySet()){
            BaseDefenseRoster.Kind.valueOf(entry.getKey());var k=entry.getValue();
            if(k==null||!(k.health>=1&&k.health<=100000)||!(k.damage>=0&&k.damage<=10000)||!(k.speed>0&&k.speed<=2)||k.reward<0||k.reward>1000000)
                throw new IllegalArgumentException("enemies.kinds."+entry.getKey()+": 체력 1~100000, 피해 0~10000, 속도 0~2, 보상 0~1000000");
        }
        if(c.modules==null)c.modules=defaultModules();
        var seen=new HashSet<String>();
        for(var m:c.modules){
            if(m==null||m.id==null||!MODULE_IDS.contains(m.id))throw new IllegalArgumentException("modules: 알 수 없는 모듈 id "+(m==null?null:m.id)+" (사용 가능: "+new TreeSet<>(MODULE_IDS)+")");
            if(!seen.add(m.id))throw new IllegalArgumentException("modules: 중복된 모듈 id "+m.id);
            if(m.name==null||m.name.isBlank())m.name=m.id;
            if(m.levels==null||m.levels.isEmpty()||m.levels.size()>10)throw new IllegalArgumentException("modules."+m.id+": 레벨은 1~10개");
            for(var l:m.levels){
                if(l==null||l.price<0||l.price>10000000)throw new IllegalArgumentException("modules."+m.id+": 가격은 0~10000000");
                if(m.id.equals("supply")&&!(l.interval>=1&&l.interval<=600))throw new IllegalArgumentException("modules.supply: interval 1~600초");
                if(m.id.equals("broadcast_fee")&&(!(l.interval>=.5&&l.interval<=600)||!(l.radius>=1&&l.radius<=128)||l.targets<1||l.targets>64))throw new IllegalArgumentException("modules.broadcast_fee: interval 0.5~600초, radius 1~128, targets 1~64");
                if(m.id.equals("spotlight")&&(!(l.radius>=1&&l.radius<=64)||!(l.value>=0&&l.value<=95)))throw new IllegalArgumentException("modules.spotlight: radius 1~64, value(감속 %) 0~95");
                if(m.id.equals("medic")&&!(l.radius>=1&&l.radius<=128))throw new IllegalArgumentException("modules.medic: radius 1~128");
                if(m.id.equals("coin")&&!(l.min>=0&&l.min<=l.max&&l.max<=1000))throw new IllegalArgumentException("modules.coin: 0 <= min <= max <= 1000 (%)");
                if((m.id.equals("discount")||m.id.equals("module_discount"))&&!(l.value>=0&&l.value<=95))throw new IllegalArgumentException("modules."+m.id+": 인하율 0~95%");
                if(m.id.equals("material")&&!(l.value>=100&&l.value<=1000))throw new IllegalArgumentException("modules.material: 내구성 100~1000%");
                if(!(l.value>=0&&l.value<=100000))throw new IllegalArgumentException("modules."+m.id+": value 0~100000");
            }
        }
        // The 16-round table of older files is replaced by the 32-round default (addMissingSections writes it back).
        if(c.rounds.size()==16)c.rounds=BaseDefenseRoster.defaultRounds();
        if(c.rounds.size()!=BaseDefenseMatch.WAVES)throw new IllegalArgumentException("rounds는 1~"+BaseDefenseMatch.WAVES+"라운드, 정확히 "+BaseDefenseMatch.WAVES+"개입니다.");
        for(int i=0;i<BaseDefenseMatch.WAVES;i++){
            var round=c.rounds.get(i);if(round==null)throw new IllegalArgumentException("rounds "+(i+1)+"라운드가 비어 있습니다.");
            for(var entry:round.entrySet()){
                try{BaseDefenseRoster.Kind.valueOf(entry.getKey());}catch(IllegalArgumentException bad){throw new IllegalArgumentException("rounds "+(i+1)+"라운드: 없는 몹 종류 "+entry.getKey()+" (사용 가능: "+Arrays.toString(BaseDefenseRoster.Kind.values())+")");}
                if(entry.getValue()==null||entry.getValue()<0||entry.getValue()>500)throw new IllegalArgumentException("rounds "+(i+1)+"라운드: 마릿수는 0~500");
            }
            if(round.values().stream().mapToInt(Integer::intValue).sum()==0)throw new IllegalArgumentException("rounds "+(i+1)+"라운드에 몹이 없습니다.");
        }
    }
    /** An older base-defense.json gets the sections it lacks, with their defaults, so every setting can be edited there. */
    private static void addMissingSections(Path path,BaseDefenseConfig c)throws java.io.IOException{
        var tree=com.google.gson.JsonParser.parseString(Files.readString(path,StandardCharsets.UTF_8));
        if(!tree.isJsonObject())return;var object=tree.getAsJsonObject();
        var full=ServerFiles.GSON.toJsonTree(c).getAsJsonObject();boolean changed=false;
        for(String key:SECTIONS)if(!object.has(key)){object.add(key,full.get(key));changed=true;}
        for(String key:OBSOLETE)if(object.remove(key)!=null)changed=true;
        if(object.get("rewards") instanceof com.google.gson.JsonObject rewards&&rewards.remove("sideMission")!=null)changed=true;
        if(object.get("rounds") instanceof com.google.gson.JsonArray rounds&&rounds.size()!=c.rounds.size()){object.add("rounds",full.get("rounds"));changed=true;}
        // 스포트라이트 came after the module list was written: an older file gets it appended.
        if(object.get("modules") instanceof com.google.gson.JsonArray modules&&c.modules.stream().noneMatch(m->m.id.equals("spotlight"))){
            var light=spotlight();modules.add(ServerFiles.GSON.toJsonTree(light));c.modules.add(light);changed=true;
        }
        // Kinds missing from enemies.kinds (an older or trimmed file) are written out too.
        if(object.get("enemies") instanceof com.google.gson.JsonObject enemies){
            for(var key:full.getAsJsonObject("enemies").keySet())if(!enemies.has(key)){enemies.add(key,full.getAsJsonObject("enemies").get(key));changed=true;}
            if(enemies.get("kinds") instanceof com.google.gson.JsonObject kinds)
                for(var k:BaseDefenseRoster.Kind.values())if(!kinds.has(k.name())){kinds.add(k.name(),ServerFiles.GSON.toJsonTree(new KindStats(k)));c.enemies.kinds.put(k.name(),new KindStats(k));changed=true;}
        }
        if(changed)Files.writeString(path,ServerFiles.GSON.toJson(object),StandardCharsets.UTF_8);
    }
    public int price(boolean primary,String id){return (primary?primaryPrices:secondaryPrices).getOrDefault(id,primary?primaryPrice:secondaryPrice);}
    public boolean sells(boolean primary,String id){var list=primary?shopPrimary:shopSecondary;return list==null||list.contains(id);}
    public int ammoPrice(boolean primary,String id){return ammoPrices.getOrDefault(id,defaultAmmoPrice);}
    public boolean perRound(String id){return ammoPerRound.contains(id);}
    public int unlock(boolean primary,String id){return (primary?primaryUnlocks:secondaryUnlocks).getOrDefault(id,1);}
}
