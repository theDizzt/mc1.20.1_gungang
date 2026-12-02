package dev.gungang.acoustics.server;

import java.io.IOException;
import java.util.Map;
import com.google.gson.JsonObject;

/** Editable combat values; movementSpeed in the weapon file remains the base movement speed. */
public final class DarkMoonConfig {
    public record Values(double firstDamage,double secondDamage,double thirdDamage,
        double meleeRange,double thirdMeleeRange,double waveRange,double waveDamage,
        double firstExtraDamage,double secondExtraDamage,double waveSpeed,
        double hitDurationSeconds,int waveIntervalTicks,int shadowDelayTicks,
        double darkDurationSeconds,double fullThresholdSeconds,double bloodThresholdSeconds,double bloodDurationSeconds,
        double fullMovementPercent,double bloodDamageTakenPercent,double bloodAttackSpeedPercent,
        double bloodLifestealPercent,double bloodMaxShield,double bloodMovementPercent,double emptyGuardSeconds,double baseAttackSpeedPercent){}
    public static final Values DEFAULTS=new Values(22,22,33,3.7,2.5,15,33,16.5,3.3,45,1,5,5,15,30,100,30,10,50,30,10,25,30,3,100);
    public static Values values=DEFAULTS;
    static void load(Map<String,JsonObject> overrides,boolean apply)throws IOException{
        var v=GadgetConfig.read("dark_moon",Values.class,DEFAULTS,overrides,apply);
        var migration=ServerFiles.root().resolve("item/.dark_moon_speed_45");
        boolean upgrade=!java.nio.file.Files.exists(migration)&&!overrides.containsKey("dark_moon")&&(v.waveSpeed()==20||v.waveSpeed()==75);
        if(upgrade){
            var json=ServerFiles.GSON.toJsonTree(v).getAsJsonObject();
            json.addProperty("waveSpeed",45);
            v=ServerFiles.GSON.fromJson(json,Values.class);
        }
        validate(v);if(apply)values=v;
        if(apply&&!java.nio.file.Files.exists(migration)){
            if(upgrade){
                try{AreaEditor.atomicWrite(ServerFiles.root().resolve("item/dark_moon.json"),ServerFiles.GSON.toJson(v));}
                catch(Exception e){throw new IOException("Cannot update Dark Moon wave speed",e);}
            }
            java.nio.file.Files.writeString(migration,"Default wave speed updated to 45 blocks per second.");
        }
    }
    static void validate(Values v){
        GadgetConfig.bounded(v.baseAttackSpeedPercent(),25,300);
        for(double n:new double[]{v.firstDamage(),v.secondDamage(),v.thirdDamage(),v.waveDamage(),v.firstExtraDamage(),v.secondExtraDamage()})GadgetConfig.bounded(n,0,10000);
        GadgetConfig.bounded(v.meleeRange(),.1,16);GadgetConfig.bounded(v.thirdMeleeRange(),.1,16);
        GadgetConfig.bounded(v.waveRange(),.1,128);GadgetConfig.bounded(v.waveSpeed(),.1,80);
        GadgetConfig.bounded(v.hitDurationSeconds(),0,600);
        GadgetConfig.bounded(v.waveIntervalTicks(),1,200);GadgetConfig.bounded(v.shadowDelayTicks(),1,200);
        for(double n:new double[]{v.darkDurationSeconds(),v.fullThresholdSeconds(),v.bloodThresholdSeconds(),v.bloodDurationSeconds()})GadgetConfig.bounded(n,.05,3600);
        if(v.fullThresholdSeconds()<=v.darkDurationSeconds()||v.bloodThresholdSeconds()<=v.fullThresholdSeconds())throw new IllegalArgumentException("상태 전환 시간은 암월 시작 시간 < 만월 전환 시간 < 적월 전환 시간이어야 합니다.");
        for(double n:new double[]{v.fullMovementPercent(),v.bloodDamageTakenPercent(),v.bloodAttackSpeedPercent(),v.bloodMovementPercent()})GadgetConfig.bounded(n,0,500);
        GadgetConfig.bounded(v.bloodLifestealPercent(),0,100);GadgetConfig.bounded(v.bloodMaxShield(),0,10000);GadgetConfig.bounded(v.emptyGuardSeconds(),0,60);
    }
    static int ticks(double seconds){return (int)Math.round(seconds*20);}
    static float attackRate(Values v,boolean blood){return (float)(v.baseAttackSpeedPercent()/100*(blood?1+v.bloodAttackSpeedPercent()/100:1));}
    private DarkMoonConfig(){}
}
