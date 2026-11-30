package dev.gungang.acoustics.server;

import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The defense tab edits the next match's configuration; never mutates a running match. */
final class BaseDefenseEditor {
    private record Page(String name,LinkedHashMap<String,Field> fields){}
    private record Field(String label,JsonElement value,boolean optional){}
    private static Path path(){return ServerFiles.root().resolve("server/base-defense.json");}
    private static final Map<String,String> LABELS=Map.ofEntries(
        Map.entry("defaultAmmoPrice","기본 탄약 1구매 가격"),Map.entry("rechargeableWeapons","충전식 무기 ID 목록"),Map.entry("startingMoney","시작 자금 / 인"),Map.entry("primaryPrice","주무기 기본 가격"),Map.entry("secondaryPrice","일반 보조무기 기본 가격"),
        Map.entry("missionReward","처치 임무 보상"),Map.entry("roundStatGrowth","라운드별 능력 증가율"),Map.entry("reconnectGraceSeconds","재접속 유예 (초)"),
        Map.entry("waveSeconds","밤 방어 시간 (초)"),Map.entry("preparationSeconds","낮 준비 시간 (초)"),Map.entry("spawnStopSeconds","종료 전 스폰 중지 (초)"),Map.entry("maxSpawnGapSeconds","최대 스폰 간격 (초)"),
        Map.entry("defaultDivisor","일반 탄약 가격 나눗수"),Map.entry("pistolShotgunDivisor","권총·산탄총 탄약 가격 나눗수"),Map.entry("pistolShotgunExcept","권총·산탄총 예외 이름 목록 (JSON)"),
        Map.entry("waveClearBase","웨이브 기본 보상"),Map.entry("waveClearPerRound","라운드당 추가 보상"),Map.entry("sideMission","웨이브 부가 보상"),
        Map.entry("perWave","웨이브 경험치"),Map.entry("performanceMax","성과 경험치 상한"),Map.entry("allClearBonus","전체 클리어 경험치"),
        Map.entry("health","기본 체력"),Map.entry("damage","기본 피해"),Map.entry("speed","기본 이동 속도"),Map.entry("reward","처치 보상"),Map.entry("label","이름"),
        Map.entry("speedMultiplier","이동 속도 배수"),Map.entry("meleeCooldownTicks","근접 공격 간격 (틱)"),Map.entry("rangedCooldownTicks","원거리 공격 간격 (틱)"),
        Map.entry("playerSight","플레이어 감지 거리"),Map.entry("skeletonSight","스켈레톤 감지 거리"),Map.entry("facilitySight","시설 감지 거리"),Map.entry("chaseRange","추적 거리"),
        Map.entry("maximum","개인 보유 한도"),Map.entry("seconds","쿨타임 (초)"),Map.entry("repairPrice","송신탑 긴급 수리 가격"),Map.entry("price","가격"),Map.entry("value","효과 수치"),Map.entry("radius","반경"),Map.entry("interval","작동 간격 (초)"),Map.entry("targets","대상 수"),Map.entry("min","최솟값"),Map.entry("max","최댓값"));
    private static LinkedHashMap<String,Page> pages(BaseDefenseConfig c,Loadouts loadouts){
        var pages=new LinkedHashMap<String,Page>();var full=ServerFiles.GSON.toJsonTree(c).getAsJsonObject();
        var common=new LinkedHashMap<String,Field>();
        for(String key:List.of("startingMoney","primaryPrice","secondaryPrice","repairPrice","missionReward","roundStatGrowth","reconnectGraceSeconds","defaultSecondary","shopPrimary","shopSecondary","ammoPerRound","defaultAmmoPrice","rechargeableWeapons"))
            common.put(key,new Field(LABELS.getOrDefault(key,key)+ (full.get(key)==null?" (JSON null/배열)":""),full.has(key)?full.get(key):JsonNull.INSTANCE,false));
        pages.put("general",new Page("기본 경제·상점",common));
        for(String section:List.of("timing","rewards","experience")){
            var fields=new LinkedHashMap<String,Field>();flatten(section,full.get(section),fields);
            pages.put(section,new Page(switch(section){case "timing"->"낮·밤 시간";case "rewards"->"웨이브 보상";case "experience"->"경험치";default->"탄창 가격 계산 규칙";},fields));
        }
        var behavior=new LinkedHashMap<String,Field>();
        for(var e:full.getAsJsonObject("enemies").entrySet())if(!e.getKey().equals("kinds"))flatten("enemies."+e.getKey(),e.getValue(),behavior);
        pages.put("enemies",new Page("몬스터 행동",behavior));
        for(var kind:BaseDefenseRoster.Kind.values()){
            var fields=new LinkedHashMap<String,Field>();String prefix="enemies.kinds."+kind.name();
            var stats=c.enemies.kinds.getOrDefault(kind.name(),new BaseDefenseConfig.KindStats(kind));flatten(prefix,ServerFiles.GSON.toJsonTree(stats),fields);
            pages.put("enemy_"+kind.name(),new Page("몬스터 · "+stats.label,fields));
        }
        for(int i=0;i<c.rounds.size();i++){
            var fields=new LinkedHashMap<String,Field>();
            for(var kind:BaseDefenseRoster.Kind.values())fields.put("rounds."+i+"."+kind.name(),new Field(kind.defaultLabel+(kind==BaseDefenseRoster.Kind.MEGA||kind==BaseDefenseRoster.Kind.MAGMA?" (팀 고정 수)":" (1인당 수)"),new JsonPrimitive(c.rounds.get(i).getOrDefault(kind.name(),0)),false));
            pages.put("round_"+(i+1),new Page("웨이브 "+(i+1),fields));
        }
        for(int i=0;i<c.modules.size();i++){
            var m=c.modules.get(i);var fields=new LinkedHashMap<String,Field>();
            for(int j=0;j<m.levels.size();j++){
                var values=ServerFiles.GSON.toJsonTree(m.levels.get(j)).getAsJsonObject();
                for(var e:values.entrySet())fields.put("modules."+i+".levels."+j+"."+e.getKey(),new Field((j+1)+"단계 · "+LABELS.getOrDefault(e.getKey(),e.getKey()),e.getValue(),false));
            }
            pages.put("module_"+m.id,new Page("모듈 · "+m.name,fields));
        }
        for(var product:BaseDefenseSupplies.PRODUCTS){
            var fields=new LinkedHashMap<String,Field>();var setting=c.supplies.getOrDefault(product.id(),new BaseDefenseConfig.Supply(product));
            flatten("supplies."+product.id(),ServerFiles.GSON.toJsonTree(setting),fields);
            pages.put("supply_"+product.id(),new Page("보급품 "+product.id()+" · "+product.name(),fields));
        }
        var primaries=new ArrayList<>(loadouts.primary());
        if(primaries.stream().noneMatch(w->w.id().equals("88")))loadouts.secondary().stream().filter(w->w.id().equals("88")).findFirst().ifPresent(primaries::add);
        for(boolean primary:new boolean[]{true,false})for(var w:primary?primaries:loadouts.secondary()){
            // Supply prices currently belong to BaseDefenseSupplies, not the generic weapon-price maps.
            if(!primary&&BaseDefenseSupplies.product(w.id())!=null)continue;
            var fields=new LinkedHashMap<String,Field>();
            String price=(primary?"primaryPrices.":"secondaryPrices.")+w.id(),unlock=(primary?"primaryUnlocks.":"secondaryUnlocks.")+w.id();
            for(String key:List.of(price,"ammoPrices."+w.id(),"ammoUnits."+w.id(),"weaponDurability."+w.id(),"weaponRepairPrices."+w.id(),unlock)){
                JsonElement value=ConfigModify.value(full,key);
                fields.put(key,new Field(key.startsWith("ammoUnits")?"탄약 1구매 발수 (비우면 1탄창)":key.startsWith("weaponDurability")?"최대 내구도 (비우면 내구도 없음)":key.startsWith("weaponRepairPrices")?"내구도 100% 수리 가격":key.startsWith("ammo")?"탄약 1구매 가격 (할인 전)":key.contains("Unlocks")?"해금 웨이브":"무기 구매 가격 (할인 전)",value,true));
            }
            pages.put((primary?"weapon_":"secondary_")+w.id(),new Page((primary?"주무기 ":"보조 ")+w.id()+" · "+w.name(),fields));
        }
        return pages;
    }
    private static void flatten(String prefix,JsonElement value,LinkedHashMap<String,Field> fields){
        if(value.isJsonObject()){for(var e:value.getAsJsonObject().entrySet())flatten(prefix+"."+e.getKey(),e.getValue(),fields);return;}
        String leaf=prefix.substring(prefix.lastIndexOf('.')+1);
        fields.put(prefix,new Field(LABELS.getOrDefault(leaf,leaf),value,false));
    }
    static void entries(List<WeaponPatch.Entry> entries,Loadouts loadouts)throws Exception{
        for(var e:pages(BaseDefenseConfig.load(),loadouts).entrySet())entries.add(new WeaponPatch.Entry(e.getKey(),e.getValue().name(),"기지방어",null,100,WeaponPatch.DEFENSE));
    }
    static WeaponPatch.View view(List<WeaponPatch.Entry> entries,String requested,String message,String error,Loadouts loadouts)throws Exception{
        var pages=pages(BaseDefenseConfig.load(),loadouts);String id=pages.containsKey(requested)?requested:"general";var page=pages.get(id);
        var rows=new ArrayList<WeaponPatch.Row>();
        for(var e:page.fields.entrySet()){
            var f=e.getValue();var v=f.value();boolean numeric=f.optional()||v.isJsonPrimitive()&&v.getAsJsonPrimitive().isNumber();
            String value=f.optional()&&v.isJsonNull()?"":v.isJsonPrimitive()?v.getAsString():v.toString();
            rows.add(new WeaponPatch.Row("defense:"+e.getKey(),f.label(),"기지방어 · 다음 경기부터 적용",numeric,value,
                "server/base-defense.json · "+e.getKey()+(f.optional()?" · 비우면 개별 설정 삭제 후 기본 설정 사용. 탄약 가격은 무기 가격과 독립적입니다.":" · 목록은 JSON 배열로 입력하세요.")));
        }
        return new WeaponPatch.View(entries,id,page.name(),"","server/base-defense.json",rows,message,error,LobbyManager.phase(),1,WeaponPatch.DEFENSE);
    }
    static String apply(String id,Map<String,String> changes)throws Exception{
        LobbyManager.requireMapEditing();
        if(changes.isEmpty())return "변경된 값이 없습니다.";
        var c=BaseDefenseConfig.load();var page=pages(c,Loadouts.load()).get(id);if(page==null)throw new IllegalArgumentException("없는 기지방어 설정입니다.");
        byte[] before=Files.readAllBytes(path());var candidate=JsonParser.parseString(new String(before,StandardCharsets.UTF_8)).getAsJsonObject();
        var full=ServerFiles.GSON.toJsonTree(c).getAsJsonObject();
        for(var e:changes.entrySet()){
            if(!e.getKey().startsWith("defense:"))throw new IllegalArgumentException("잘못된 항목");String key=e.getKey().substring(8);var field=page.fields.get(key);
            if(field==null)throw new IllegalArgumentException("수정할 수 없는 항목: "+key);
            String text=e.getValue();if(text==null||text.length()>4096)throw new IllegalArgumentException("값이 너무 깁니다.");
            if(field.optional()&&text.isBlank()){
                int dot=key.lastIndexOf('.');var parent=ConfigModify.value(candidate,key.substring(0,dot));if(parent.isJsonObject())parent.getAsJsonObject().remove(key.substring(dot+1));continue;
            }
            JsonElement value;
            if(field.optional())value=ConfigModify.parse(text,Integer.class);
            else if(field.value().isJsonPrimitive()){
                var primitive=field.value().getAsJsonPrimitive();Class<?> type=primitive.isBoolean()?Boolean.class:primitive.isString()?String.class:integer(key)?Integer.class:Double.class;
                value=ConfigModify.parse(text,type);
            }else{
                value=JsonParser.parseString(text);
                if(!value.isJsonArray()&&!value.isJsonNull())throw new IllegalArgumentException("JSON 배열 또는 null을 입력하세요.");
                if(value.isJsonArray())for(var item:value.getAsJsonArray())if(!item.isJsonPrimitive()||!item.getAsJsonPrimitive().isString())throw new IllegalArgumentException("목록에는 문자열만 입력하세요.");
            }
            ConfigModify.set(candidate,full,key,value);
        }
        var validated=ServerFiles.GSON.fromJson(candidate,BaseDefenseConfig.class);
        BaseDefenseConfig.validate(validated);
        if(!validated.defaultSecondary.isEmpty()&&Loadouts.load().secondary().stream().noneMatch(w->w.id().equals(validated.defaultSecondary)))throw new IllegalArgumentException("기본 보조무기 ID가 없습니다: "+validated.defaultSecondary);
        Path temp=Files.createTempFile(path().getParent(),"base-defense-",".tmp");
        try{Files.writeString(temp,ServerFiles.GSON.toJson(candidate),StandardCharsets.UTF_8);try{Files.move(temp,path(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,path(),StandardCopyOption.REPLACE_EXISTING);}}
        finally{Files.deleteIfExists(temp);}
        return "기지방어 "+changes.size()+"개 항목 저장 완료 · 다음 경기 준비부터 적용";
    }
    private static boolean integer(String key){
        if(key.startsWith("rounds."))return true;
        if(key.startsWith("enemies.kinds."))return key.endsWith(".reward");
        if(key.startsWith("modules."))return key.endsWith(".price")||key.endsWith(".targets");
        String leaf=key.substring(key.lastIndexOf('.')+1);
        return !Set.of("roundStatGrowth","speedMultiplier","playerSight","skeletonSight","facilitySight","chaseRange").contains(leaf);
    }
    private BaseDefenseEditor(){}
}
