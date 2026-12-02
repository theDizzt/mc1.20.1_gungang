package dev.gungang.acoustics.server;

import java.io.IOException;
import java.nio.file.*;
import com.google.gson.*;

/** Repair the initial ID 40 definition, which omitted the mandatory primary specs. */
final class DarkMoonLoadout {
    static void ensure(Path directory)throws IOException{
        DefaultWeapons.ensure(directory,"40","40_dark-moon.json");
        JsonObject defaults;
        try(var stream=DarkMoonLoadout.class.getResourceAsStream("/gungang/defaults/40_dark-moon.json")){
            if(stream==null)throw new IOException("Missing Dark Moon loadout");
            defaults=JsonParser.parseString(new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        try(var paths=Files.list(directory)){
            for(var path:paths.filter(p->Files.isRegularFile(p)&&p.toString().endsWith(".json")).toList()){
                if(Files.size(path)>65536)continue;
                JsonObject json;
                try{json=JsonParser.parseString(Files.readString(path)).getAsJsonObject();}
                catch(RuntimeException malformed){continue;} // The normal reader reports invalid files.
                if(!json.has("id")||!json.get("id").isJsonPrimitive()||!"40".equals(json.get("id").getAsString()))continue;
                var nbt=json.has("itemNbt")?json.get("itemNbt"):json.get("nbt");
                if(nbt==null||!nbt.isJsonPrimitive()||!nbt.getAsString().contains("gungang:dark_moon"))continue;
                boolean changed=false;
                if(!json.has("specs")||!json.get("specs").isJsonObject()){
                    json.add("specs",defaults.get("specs").deepCopy());changed=true;
                }else{
                    var specs=json.getAsJsonObject("specs");
                    for(var entry:defaults.getAsJsonObject("specs").entrySet())if(!specs.has(entry.getKey())||specs.get(entry.getKey()).isJsonNull()){
                        specs.add(entry.getKey(),entry.getValue().deepCopy());changed=true;
                    }
                }
                if(!json.has("category")||!json.get("category").isJsonPrimitive()||!"근접무기".equals(json.get("category").getAsString())){
                    json.addProperty("category","근접무기");changed=true;
                }
                if(json.has("description")&&json.get("description").isJsonPrimitive()){
                    String before=json.get("description").getAsString(),after=before.replace("높이 3×폭 1,","높이 1×폭 4×깊이 1,").replace("높이 4×폭 1×깊이 1,","높이 1×폭 4×깊이 1,");
                    after=after.replace("높이 1×폭 4×깊이 1,","높이 4×폭 4×깊이 1,").replace("가로 베기 22 / 22, 상단 베기 33","기본 검 공격 22 / 22 / 33");
                    if(!after.contains("다음 공격이 3타면")&&!after.contains("검의 원래 색"))after=after.replace("검기는 적을 관통하되","다음 공격이 3타면 현재 검기 색으로 무기가 발광합니다. 근접 범위와 검기 잔상은 3틱 유지되며 테두리는 보이드 블랙입니다. 검기는 적을 관통하되");
                    after=after.replace("3연타 범위 공격: 기본 검 공격 22 / 22 / 33.","3연타 기본 검 모션: 근접 범위 피해 없음.").replace("근접 범위와 검기 잔상은","검기 잔상은");
                    after=after.replace("3연타 기본 검 모션: 근접 범위 피해 없음.","3연타 기본 검 모션: 1·2타는 조준한 적 1명에게 각각 22 피해(근접 3블록), 근접 범위 피해 없음.");
                    if(!after.contains("진행 경로의 벽에 닿으면"))after=after.replace("검기는 지형과 적을 관통하되","검기는 적을 관통하되").replace("검기는 적을 관통하되","검기는 일반 상태에서 진행 경로의 벽에 닿으면 사라지며, 만월강림 중에는 벽을 관통합니다. 검기는 적을 관통하되");
                    after=after.replace("높이 4×폭 4×깊이 1,","높이 1×폭 4×깊이 0.4의 초승달형,");
                    after=after.replace("높이 1×폭 4×깊이 0.4의 초승달형,","가로 4×세로 1×높이 1블록의 초승달형,");
                    if(!before.equals(after)){json.addProperty("description",after);changed=true;}
                }
                var specs=json.getAsJsonObject("specs");
                if(specs.has("damage")&&"1·2타 단일 대상 22 / 검기 33".equals(specs.get("damage").getAsString())){
                    specs.add("damage",defaults.getAsJsonObject("specs").get("damage").deepCopy());changed=true;
                }
                if(specs.has("fireRate")&&"3연타 (0.4 / 0.4 / 0.4초)".equals(specs.get("fireRate").getAsString())){
                    specs.add("fireRate",defaults.getAsJsonObject("specs").get("fireRate").deepCopy());changed=true;
                }
                if(json.has("stats")&&json.get("stats").isJsonArray())for(var stat:json.getAsJsonArray("stats")){
                    if(stat.isJsonObject()&&stat.getAsJsonObject().has("value")&&"33 / 10블록".equals(stat.getAsJsonObject().get("value").getAsString())){
                        stat.getAsJsonObject().addProperty("value","33 / 15블록");changed=true;
                    }
                }
                for(String key:java.util.List.of("damage","accuracy","range")){
                    String old=switch(key){case "damage"->"22 / 22 / 33 · 검기 33";case "accuracy"->"범위 공격";default->"근접 1.5블록 / 검기 10블록";};
                    if(specs.has(key)&&specs.get(key).isJsonPrimitive()&&old.equals(specs.get(key).getAsString())){
                        specs.add(key,defaults.getAsJsonObject("specs").get(key).deepCopy());changed=true;
                    }
                }
                for(String key:java.util.List.of("damage","range")){
                    String old=key.equals("damage")?"검기 33 (근접 범위 피해 없음)":"검기 10블록";
                    if(specs.has(key)&&specs.get(key).isJsonPrimitive()&&old.equals(specs.get(key).getAsString())){
                        specs.add(key,defaults.getAsJsonObject("specs").get(key).deepCopy());changed=true;
                    }
                }
                if(specs.has("fireRate")&&specs.get("fireRate").isJsonPrimitive()&&(java.util.Set.of("3연타 (1.15 / 1.15 / 1.35초)","3연타 (0.75 / 0.75 / 1.25초)").contains(specs.get("fireRate").getAsString()))){
                    specs.add("fireRate",defaults.getAsJsonObject("specs").get("fireRate").deepCopy());changed=true;
                }
                for(String field:java.util.List.of("description","usage")){
                    if(json.has(field)&&json.get(field).isJsonPrimitive()){
                        String before=json.get(field).getAsString(),after=latestText(before);
                        if(!before.equals(after)){json.addProperty(field,after);changed=true;}
                    }
                }
                if(specs.has("range")&&specs.get("range").isJsonPrimitive()){
                    String before=specs.get("range").getAsString(),after=latestText(before);
                    if(!before.equals(after)){specs.addProperty("range",after);changed=true;}
                }
                if(changed)Files.writeString(path,ServerFiles.GSON.toJson(json));
            }
        }
    }
    static String latestText(String text){
        text=text.replace("근접 3블록","근접 2.5블록");
        text=text.replace("가로 4×세로 1×높이 1블록","가로 2.5×세로 0.5×높이 1.5블록");
        text=text.replace("다음 공격이 3타면 현재 검기 색으로 무기가 발광합니다. 검기 잔상은 3틱 유지되며 테두리는 보이드 블랙입니다.","검의 원래 색은 유지하며 상태색의 안개가 검 주위를 감쌉니다. 첨부 모델 검기는 뒷부분이 벽에 도달하면 소멸합니다.");
        text=text.replace("검기 명중 +2초(동일 대상 0.5초 간격)","검기 하나의 최초 유효 명중 +1초(같은 검기로 여러 적을 맞혀도 1회)");
        text=text.replace("2틱 후 50% 검기를 추가 발사합니다. 명중·처치 연장은 암월과 같습니다. 실제 30초 유지 시 적월.","10틱 후 50% 검기를 추가 발사합니다. 추가 검기는 유지시간 증가에 기여하지 않습니다. 남은 유지시간 100초에 적월로 진화.");
        text=text.replace("2틱 간격 100%·50%·10% 검기","10틱 간격 100%·50%·10% 검기");
        text=text.replaceAll("(?:공격 (?:10|5)틱 뒤 )*같은 방향으로 30% 검기 발사","공격 5틱 뒤 같은 방향으로 30% 검기 발사");
        text=text.replace("가로 2.5×세로 0.5×높이 1.5블록","가로 2.5×세로 1.5×높이 0.5블록");
        text=text.replace("가로 2.5×세로 1.5×높이 0.5블록","가로 2.5×세로 1.5×높이 0.2블록");
        text=text.replace("1·2타는 조준한 적 1명에게 각각 22 피해(근접 2.5블록), 근접 범위 피해 없음.","1·2타는 3.7블록 안의 베기 영역에 들어온 모든 적에게 각각 22 피해. 횡베기 판정은 모션 종료까지 유지됩니다. 3타 근접 사거리는 2.5블록입니다.");
        text=text.replace("근접 2.5블록","근접 1·2타 3.7블록 / 3타 2.5블록");
        text=text.replace("사거리 10블록","사거리 15블록").replace("검기 10블록","검기 15블록");
        text=text.replace("10틱 후 50%","5틱 후 50%").replace("10틱 간격 100%","5틱 간격 100%");
        text=text.replace("상태색의 안개가 검 주위를 감쌉니다.","검 테두리에 상태색 잔상이 표시됩니다.");
        return text;
    }
    private DarkMoonLoadout(){}
}
