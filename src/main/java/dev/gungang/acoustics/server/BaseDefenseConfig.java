package dev.gungang.acoustics.server;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Independent economy; reloaded once before each match, never during a purchase. */
public final class BaseDefenseConfig {
    public int startingMoney=1000,killReward=100,waveReward=300,missionReward=500;
    public int primaryPrice=600,secondaryPrice=300,repairPrice=250,fortifyPrice=700,medicalPrice=900;
    public int baseHealth=1000,maxEnemies=12,intermissionSeconds=30;
    public String enemyWeapon="";
    public Map<String,Integer> primaryPrices=new LinkedHashMap<>(),secondaryPrices=new LinkedHashMap<>();
    public static BaseDefenseConfig load(){
        Path path=ServerFiles.root().resolve("server/base-defense.json");
        try{
            BaseDefenseConfig c;
            if(Files.exists(path))c=ServerFiles.GSON.fromJson(Files.readString(path,StandardCharsets.UTF_8),BaseDefenseConfig.class);
            else {c=new BaseDefenseConfig();Files.createDirectories(path.getParent());Files.writeString(path,ServerFiles.GSON.toJson(c),StandardCharsets.UTF_8);}
            if(c==null)throw new IllegalArgumentException("빈 설정");
            for(int n:new int[]{c.startingMoney,c.killReward,c.waveReward,c.missionReward,c.primaryPrice,c.secondaryPrice,c.repairPrice,c.fortifyPrice,c.medicalPrice})
                if(n<0||n>1000000)throw new IllegalArgumentException("금액은 0~1000000");
            if(c.baseHealth<100||c.baseHealth>1000000||c.maxEnemies<1||c.maxEnemies>32||c.intermissionSeconds<5||c.intermissionSeconds>300)
                throw new IllegalArgumentException("기지 체력 100~1000000, 동시 적 1~32, 정비 5~300초");
            if(c.primaryPrices==null||c.secondaryPrices==null||c.enemyWeapon==null)throw new IllegalArgumentException("null 설정");
            for(var prices:List.of(c.primaryPrices,c.secondaryPrices))for(var n:prices.values())if(n==null||n<0||n>1000000)throw new IllegalArgumentException("잘못된 무기 가격");
            return c;
        }catch(java.io.IOException|RuntimeException e){throw new IllegalArgumentException("기지방어 설정: "+e.getMessage(),e);}
    }
    public int price(boolean primary,String id){return (primary?primaryPrices:secondaryPrices).getOrDefault(id,primary?primaryPrice:secondaryPrice);}
}
