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
        Map.entry("roundStatGrowth","라운드별 몹 능력 증가율 (0.07 = 라운드당 +7%)"),Map.entry("reconnectGraceSeconds","재접속 유예 (초)"),
        Map.entry("defaultSecondary","기본 주무기 ID (레이저 피스톨, 비우면 없음)"),Map.entry("shopPrimary","상점 주무기 ID 목록 (null = 전체)"),Map.entry("shopSecondary","상점 보조무기 ID 목록 (null = 전체)"),
        Map.entry("ammoPerRound","탄약을 1발 단위로 파는 무기 ID 목록"),
        Map.entry("supplyPrice","보급소 키트 가격"),Map.entry("supplyUnlock","보급소 해금 웨이브"),Map.entry("supplyHealth","보급소 내구도"),Map.entry("supplyCooldownSeconds","보급소 재사용 대기 (초/인)"),
        Map.entry("maxFacilities","전체 시설 설치 한도"),Map.entry("facilitiesPerPlayer","개인 시설 한도"),Map.entry("buildRadius","시설 건설 반경 (블록)"),
        Map.entry("facilityRepairPrice","시설·방벽 수리 1회 가격"),Map.entry("facilityRepairAmount","시설·방벽 수리 1회 회복량"),
        Map.entry("bossPlayerBase","보스 체력 · 인원 가중치 기본 %"),Map.entry("bossPlayerPer","보스 체력 · 인원 1명당 %"),Map.entry("bossRoundBase","보스 체력 · 라운드 가중치 기본 %"),Map.entry("bossRoundPer","보스 체력 · 라운드당 %"),
        Map.entry("missionPlayerBase","미션 보상 · 인원 가중치 기본 %"),Map.entry("missionPlayerPer","미션 보상 · 인원 1명당 %"),Map.entry("missionRoundBase","미션 보상 · 라운드 가중치 기본 %"),Map.entry("missionRoundPer","미션 보상 · 라운드당 %"),
        Map.entry("goldenPlayerBase","황금 슬라임 체력 · 인원 가중치 기본 %"),Map.entry("goldenPlayerPer","황금 슬라임 체력 · 인원 1명당 %"),
        Map.entry("killQuotaPercent","킬 미션 · 목표 비율 (전체 몹 %)"),Map.entry("killRewardPerTarget","킬 미션 · 목표 1마리당 기본 보상"),
        Map.entry("deliveryReward","배달의 민족 · 기본 보상"),Map.entry("safeReward","와정규의 금고 · 기본 보상"),Map.entry("slotsReward","강원랜드 · 기본 보상"),Map.entry("sideLimitSeconds","신규 보조미션 · 제한 시간 (초)"),Map.entry("safeRevealSeconds","금고 · 암호 출현 시간 (초)"),
        Map.entry("telepathyReward","텔레파시 · 기본 보상"),Map.entry("telepathyHoldSeconds","텔레파시 · 집결 유지 시간 (초)"),Map.entry("telepathyLimitSeconds","텔레파시 · 제한 시간 (초)"),Map.entry("telepathyRadius","텔레파시 · 집결 반경 (블록)"),
        Map.entry("blackoutReward","정전 · 기본 보상"),
        Map.entry("lateMissionsFromRound","[08]~[11] 보조미션 · 등장 라운드"),Map.entry("cleanupReward","환경미화 · 기본 보상"),Map.entry("cleanupStains","환경미화 · 얼룩 수"),
        Map.entry("tailReward","꼬리물기 · 기본 보상"),Map.entry("tailKills","꼬리물기 · 발가락 처치 목표"),
        Map.entry("lightingReward","점등 · 기본 보상"),Map.entry("lightingCoils","점등 · 미션 코일 수"),Map.entry("lightingDelaySeconds","점등 · 코일 설치 시간 (초)"),Map.entry("lightingSpacing","점등 · 코일 최소 간격 (블록)"),
        Map.entry("redMoonDamageMultiplier","붉은 달 · 적 피해 배수"),Map.entry("redMoonMoneyMultiplier","붉은 달 · 획득 자금 배수"),Map.entry("blackoutSeconds","정전 · 모듈 비활성 시간 (초)"),
        Map.entry("goldenReward","황금 슬라임 · 기본 보상"),Map.entry("goldenSpawnSeconds","황금 슬라임 · 종료 몇 초 전 출현"),Map.entry("goldenHealth","황금 슬라임 · 기본 체력"),Map.entry("goldenSpeedMultiplier","황금 슬라임 · 속도 배수 (슬라임 기준)"),
        Map.entry("magmaBurnDamage","마그마 메가 좀비 · 화상 초당 피해"),Map.entry("magmaBurnSeconds","마그마 메가 좀비 · 화상 시간 (초)"),
        Map.entry("fireArrowBurnDamage","불화살 · 화상 초당 피해"),Map.entry("fireArrowBurnSeconds","불화살 · 화상 시간 (초)"),
        Map.entry("creeperBlastRadius","크리퍼 · 폭발 반경 (블록)"),Map.entry("creeperFuseTicks","크리퍼 · 점화 후 폭발 (틱)"),
        Map.entry("arrowHeadshotMultiplier","화살 헤드샷 배수"),Map.entry("bossKnockbackResistance","보스 넉백 저항 (0~1)"),
        Map.entry("towerHealth","송신탑 시작 체력 총합 (탑 수로 나눔)"),Map.entry("repairAmount","긴급 수리 회복량"),Map.entry("resupplyHeal","보급소 체력 회복량"),Map.entry("shopRadius","상점 이용 반경 (블록)"),
        Map.entry("guardRadius","봇 · 송신탑 방어 반경"),Map.entry("gatherRadius","봇 · 텔레파시 집결 반경"),Map.entry("swarmRange","봇 · 몰림 판정 거리"),
        Map.entry("swarmAroundBot","봇 · 주변 몰림 기준 (마리)"),Map.entry("swarmAtTower","봇 · 집결 송신탑 몰림 기준 (마리)"),Map.entry("swarmBossWeight","봇 · 보스 1마리 환산 수"),
        Map.entry("waveSeconds","밤 방어 시간 (초)"),Map.entry("preparationSeconds","낮 준비 시간 (초)"),Map.entry("spawnStopSeconds","종료 전 스폰 중지 (초)"),Map.entry("maxSpawnGapSeconds","최대 스폰 간격 (초)"),
        Map.entry("waveClearBase","웨이브 클리어 기본 보상"),Map.entry("waveClearPerRound","웨이브 클리어 라운드당 추가 보상"),
        Map.entry("perWave","웨이브 경험치"),Map.entry("performanceMax","성과 경험치 상한"),Map.entry("allClearBonus","전체 클리어 경험치"),
        Map.entry("health","기본 체력"),Map.entry("damage","기본 피해"),Map.entry("speed","기본 이동 속도"),Map.entry("reward","처치 보상"),Map.entry("label","이름"),
        Map.entry("speedMultiplier","이동 속도 배수"),Map.entry("meleeCooldownTicks","근접 공격 간격 (틱)"),Map.entry("rangedCooldownTicks","원거리 공격 간격 (틱)"),
        Map.entry("playerSight","플레이어 감지 거리"),Map.entry("skeletonSight","스켈레톤 감지 거리"),Map.entry("facilitySight","시설 감지 거리"),Map.entry("chaseRange","추적 거리"),
        Map.entry("maximum","개인 보유 한도"),Map.entry("seconds","쿨타임 (초)"),Map.entry("repairPrice","송신탑 긴급 수리 가격"),Map.entry("price","가격"),Map.entry("value","효과 수치"),Map.entry("radius","반경"),Map.entry("interval","작동 간격 (초)"),Map.entry("targets","대상 수"),Map.entry("min","최솟값"),Map.entry("max","최댓값"));
    private static LinkedHashMap<String,Page> pages(BaseDefenseConfig c,Loadouts loadouts){
        var pages=new LinkedHashMap<String,Page>();var full=ServerFiles.GSON.toJsonTree(c).getAsJsonObject();
        var common=new LinkedHashMap<String,Field>();
        for(String key:List.of("startingMoney","primaryPrice","secondaryPrice","repairPrice","defaultAmmoPrice","defaultSecondary","shopPrimary","shopSecondary","ammoPerRound","rechargeableWeapons","reconnectGraceSeconds"))
            common.put(key,new Field(LABELS.getOrDefault(key,key)+ (full.get(key)==null?" (JSON null/배열)":""),full.has(key)?full.get(key):JsonNull.INSTANCE,false));
        pages.put("general",new Page("기본 경제·상점",common));
        var growth=new LinkedHashMap<String,Field>();
        growth.put("roundStatGrowth",new Field(LABELS.get("roundStatGrowth"),full.get("roundStatGrowth"),false));
        flatten("scaling",full.get("scaling"),growth);
        pages.put("scaling",new Page("라운드·인원 가중치",growth));
        for(String section:List.of("timing","rewards","experience","missions","combat","base","bots")){
            var fields=new LinkedHashMap<String,Field>();flatten(section,full.get(section),fields);
            pages.put(section,new Page(switch(section){case "timing"->"낮·밤 시간";case "rewards"->"웨이브 보상";case "experience"->"경험치";case "missions"->"라운드 미션";
                case "combat"->"몬스터 특수 공격";case "base"->"송신탑·상점";default->"봇 행동";},fields));
        }
        var facilities=new LinkedHashMap<String,Field>();
        for(String key:List.of("supplyPrice","supplyUnlock","supplyHealth","supplyCooldownSeconds","maxFacilities","facilitiesPerPlayer","buildRadius","facilityRepairPrice","facilityRepairAmount"))
            facilities.put(key,new Field(LABELS.getOrDefault(key,key),full.get(key),false));
        pages.put("facilities",new Page("보급소·시설",facilities));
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
            for(var kind:BaseDefenseRoster.Kind.values())fields.put("rounds."+i+"."+kind.name(),new Field(kind.defaultLabel+(kind.boss()?" (팀 고정 수)":" (1인당 수)"),new JsonPrimitive(c.rounds.get(i).getOrDefault(kind.name(),0)),false));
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
            for(String key:List.of(price,"ammoPrices."+w.id(),"ammoMagazines."+w.id(),"ammoUnits."+w.id(),"weaponDurability."+w.id(),"weaponRepairPrices."+w.id(),unlock)){
                JsonElement value=ConfigModify.value(full,key);
                fields.put(key,new Field(key.startsWith("ammoMagazines")?"탄약 1구매 탄창 수 (비우면 1탄창)":key.startsWith("ammoUnits")?"탄약 1구매 발수 (탄창 수보다 우선)":key.startsWith("weaponDurability")?"최대 내구도 (비우면 내구도 없음)":key.startsWith("weaponRepairPrices")?"내구도 100% 수리 가격":key.startsWith("ammo")?"탄약 1구매 가격 (할인 전)":key.contains("Unlocks")?"해금 웨이브":"무기 구매 가격 (할인 전)",value,true));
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
        // Grouped by category (the screen lists them as collapsible headers); categories appear in the order of their first page.
        var grouped=new LinkedHashMap<String,List<WeaponPatch.Entry>>();
        for(var e:pages(BaseDefenseConfig.load(),loadouts).entrySet())
            grouped.computeIfAbsent(category(e.getKey()),k->new ArrayList<>()).add(new WeaponPatch.Entry(e.getKey(),e.getValue().name(),category(e.getKey()),null,100,WeaponPatch.DEFENSE));
        for(var list:grouped.values())entries.addAll(list);
    }
    /** The list category a page belongs to. */
    private static String category(String id){
        if(id.startsWith("enemy_"))return "몬스터";
        if(id.startsWith("round_"))return "웨이브 출현표";
        if(id.startsWith("module_"))return "모듈";
        if(id.startsWith("supply_"))return "보급품";
        if(id.startsWith("weapon_"))return "주무기";
        if(id.startsWith("secondary_"))return "보조무기";
        return switch(id){
            case "general","rewards","experience","facilities"->"경제·보상";
            case "enemies","combat"->"몬스터";
            default->"경기 진행";
        };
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
                var primitive=field.value().getAsJsonPrimitive();Class<?> type=primitive.isBoolean()?Boolean.class:primitive.isString()?String.class:integer(primitive)?Integer.class:Double.class;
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
    /** Whole-number settings: the Java field is an int (the page tree is built from the config object, so types survive). */
    private static boolean integer(JsonPrimitive value){
        var n=value.getAsNumber();return n instanceof Integer||n instanceof Long||n instanceof Short||n instanceof Byte;
    }
    private BaseDefenseEditor(){}
}
