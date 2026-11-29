package dev.gungang.acoustics.server;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Independent economy; reloaded once before each match, never during a purchase. */
public final class BaseDefenseConfig {
    /** Starting contribution per human participant, credited once to the shared team balance. */
    public int startingMoney=60,killReward=100,waveReward=300,missionReward=500;
    public int primaryPrice=600,secondaryPrice=300,repairPrice=250,fortifyPrice=700,medicalPrice=900;
    public int baseHealth=1000,maxEnemies=12,intermissionSeconds=60,preparationSeconds=60;
    public String enemyWeapon="";
    /** Issued free to every defender until another secondary is bought (empty: none). */
    public String defaultSecondary="82";
    /** Weapons the shop sells; null (omitted) sells the whole catalog, [] sells none. */
    public List<String> shopPrimary=null,shopSecondary=null;
    /** Price of one ammo purchase per weapon ID (default: weapon price / 6); IDs in ammoPerRound sell one round, others one magazine. */
    public Map<String,Integer> ammoPrices=new LinkedHashMap<>();
    public List<String> ammoPerRound=new ArrayList<>();
    public Map<String,Integer> primaryPrices=new LinkedHashMap<>(),secondaryPrices=new LinkedHashMap<>();
    public Map<String,Integer> primaryUnlocks=new LinkedHashMap<>(),secondaryUnlocks=new LinkedHashMap<>();
    public int wallPrice=350,turretPrice=1200,supplyPrice=800;
    public int wallUnlock=1,turretUnlock=3,supplyUnlock=2;
    public int maxFacilities=24,facilitiesPerPlayer=6,buildRadius=64;
    public int wallHealth=500,turretHealth=250,supplyHealth=200;
    public int turretDamage=7,turretIntervalTicks=8,turretRange=24,supplyCooldownSeconds=30;
    public int facilityRepairPrice=50,facilityRepairAmount=50;
    public int reconnectGraceSeconds=120;
    public double roundStatGrowth=.10;
    public static BaseDefenseConfig load(){
        Path path=ServerFiles.root().resolve("server/base-defense.json");
        try{
            BaseDefenseConfig c;
            if(Files.exists(path))c=ServerFiles.GSON.fromJson(Files.readString(path,StandardCharsets.UTF_8),BaseDefenseConfig.class);
            else {c=new BaseDefenseConfig();Files.createDirectories(path.getParent());Files.writeString(path,ServerFiles.GSON.toJson(c),StandardCharsets.UTF_8);}
            if(c!=null&&(c.reconnectGraceSeconds<0||c.reconnectGraceSeconds>600))throw new IllegalArgumentException("재접속 유예는 0~600초입니다.");
            if(c==null)throw new IllegalArgumentException("빈 설정");
            if(!Double.isFinite(c.roundStatGrowth)||c.roundStatGrowth<0||c.roundStatGrowth>1)throw new IllegalArgumentException("roundStatGrowth는 0~1입니다.");
            // Legacy files may still specify 30 seconds; the defense cycle now always uses a 60-second day.
            c.preparationSeconds=c.intermissionSeconds=BaseDefenseMatch.PREPARATION_SECONDS;
            for(int n:new int[]{c.startingMoney,c.killReward,c.waveReward,c.missionReward,c.primaryPrice,c.secondaryPrice,c.repairPrice,c.fortifyPrice,c.medicalPrice,c.wallPrice,c.turretPrice,c.supplyPrice})
                if(n<0||n>1000000)throw new IllegalArgumentException("금액은 0~1000000");
            if(c.baseHealth<100||c.baseHealth>1000000||c.maxEnemies<1||c.maxEnemies>32||c.intermissionSeconds<5||c.intermissionSeconds>300||c.preparationSeconds<5||c.preparationSeconds>300)
                throw new IllegalArgumentException("기지 체력 100~1000000, 동시 적 1~32, 정비·준비 5~300초");
            if(c.primaryPrices==null||c.secondaryPrices==null||c.enemyWeapon==null||c.defaultSecondary==null||c.ammoPrices==null||c.ammoPerRound==null)throw new IllegalArgumentException("null 설정");
            for(var n:c.ammoPrices.values())if(n==null||n<0||n>1000000)throw new IllegalArgumentException("잘못된 탄약 가격");
            for(var prices:List.of(c.primaryPrices,c.secondaryPrices))for(var n:prices.values())if(n==null||n<0||n>1000000)throw new IllegalArgumentException("잘못된 무기 가격");
            if(c.primaryUnlocks==null||c.secondaryUnlocks==null)throw new IllegalArgumentException("해금 설정은 null일 수 없습니다.");
            for(var unlocks:List.of(c.primaryUnlocks,c.secondaryUnlocks))for(var n:unlocks.values())if(n==null||n<1||n>16)throw new IllegalArgumentException("무기 해금 웨이브는 1~16");
            for(int n:new int[]{c.wallUnlock,c.turretUnlock,c.supplyUnlock})if(n<1||n>16)throw new IllegalArgumentException("시설 해금 웨이브는 1~16");
            for(int n:new int[]{c.wallHealth,c.turretHealth,c.supplyHealth})if(n<1||n>1024)throw new IllegalArgumentException("시설 체력은 1~1024");
            if(c.facilityRepairPrice<0||c.facilityRepairPrice>1000000||c.facilityRepairAmount<1||c.facilityRepairAmount>1024)throw new IllegalArgumentException("시설 수리 가격 0~1000000, 수리량 1~1024");
            if(c.maxFacilities<1||c.maxFacilities>32||c.facilitiesPerPlayer<1||c.facilitiesPerPlayer>12||c.buildRadius<12||c.buildRadius>128
                    ||c.turretDamage<1||c.turretDamage>1000||c.turretIntervalTicks<4||c.turretIntervalTicks>200||c.turretRange<4||c.turretRange>48||c.supplyCooldownSeconds<5||c.supplyCooldownSeconds>600)
                throw new IllegalArgumentException("시설 설정 범위: 전체 1~32, 개인 1~12, 반경 12~128, 포탑 피해 1~1000/간격 4~200틱/사거리 4~48, 보급 5~600초");
            return c;
        }catch(java.io.IOException|RuntimeException e){throw new IllegalArgumentException("기지방어 설정: "+e.getMessage(),e);}
    }
    public int price(boolean primary,String id){return (primary?primaryPrices:secondaryPrices).getOrDefault(id,primary?primaryPrice:secondaryPrice);}
    public boolean sells(boolean primary,String id){var list=primary?shopPrimary:shopSecondary;return list==null||list.contains(id);}
    public int ammoPrice(boolean primary,String id){Integer n=ammoPrices.get(id);return n!=null?n:Math.max(1,price(primary,id)/12);}
    public boolean perRound(String id){return ammoPerRound.contains(id);}
    public int unlock(boolean primary,String id){return (primary?primaryUnlocks:secondaryUnlocks).getOrDefault(id,1);}
}
