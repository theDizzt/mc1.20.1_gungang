package dev.gungang.acoustics.server;

import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Live weapon patching for administrators ({@code /gungang modify ui}). GunGang equipment fields are saved to the
 * weapon JSON and re-applied to players using that weapon; TaCZ gun stats are written into the gun pack's data file
 * (values only, comments kept) and TaCZ re-reads its packs, which syncs the new numbers to every client.
 * Secondaries ({@code kind} "secondary") edit their weapon file and, for GunGang's built-in items, the item effect
 * settings (damage, range, duration ...); those are saved through the lobby-only settings reload.
 */
public final class WeaponPatch {
    /** Rows of the screen. {@code key} is {@code gg:<field>} or {@code tacz:<path>}. */
    public record Row(String key, String label, String group, boolean numeric, String value, String help) {
        public Row(String key, String label, String group, boolean numeric, String value) { this(key, label, group, numeric, value, null); }
        Row withHelp(String text) { return new Row(key, label, group, numeric, value, text); }
    }
    /** {@code weight} is the TaCZ gun weight in kg (null: not a TaCZ gun or its data file was not found); {@code kind}: "weapon" or "secondary". */
    public record Entry(String id, String name, String category, Double weight, double movementSpeed, String kind, boolean disabled) {
        public Entry(String id, String name, String category, Double weight, double movementSpeed, String kind) { this(id, name, category, weight, movementSpeed, kind, false); }
    }
    /** {@code falloff}: the TaCZ gun's current damage_adjust bands {distance (-1: open-ended), damage}; null when not a TaCZ gun. */
    /** {@code enabled}: whether the selected primary / secondary is offered in the lobby ({@link WeaponToggles}); null on other tabs. */
    public record View(List<Entry> weapons, String id, String name, String gunId, String file, List<Row> rows, String message, String error, String phase, double weightMultiplier, String kind, List<double[]> falloff, Boolean enabled) {
        public View(List<Entry> weapons, String id, String name, String gunId, String file, List<Row> rows, String message, String error, String phase, double weightMultiplier, String kind) {
            this(weapons, id, name, gunId, file, rows, message, error, phase, weightMultiplier, kind, null, null);
        }
        public View(List<Entry> weapons, String id, String name, String gunId, String file, List<Row> rows, String message, String error, String phase, double weightMultiplier, String kind, List<double[]> falloff) {
            this(weapons, id, name, gunId, file, rows, message, error, phase, weightMultiplier, kind, falloff, null);
        }
    }
    /** {@code kind} null means a primary weapon (older clients). */
    public record Request(String id, Map<String, String> changes, String kind) {
        public Request(String id, Map<String, String> changes) { this(id, changes, null); }
    }
    public static final String PRIMARY = "weapon", SECONDARY = "secondary", GENERAL = "general", MAP = "map", DEFENSE = "defense";
    private static final String MAP_CATEGORY = "맵";
    /** Map tab: top-level fields shown first, in this order; the rest follow alphabetically. */
    private static final List<String> MAP_TOP = List.of("name", "description", "enabled", "releaseDate", "timeLimitSeconds", "propHuntMinutes",
            "gameMode", "dimension", "weather", "timeOfDay", "previewImage");
    /** Map tab: nested groups in display order, with their headers; others show their path. */
    private static final Map<String, String> MAP_GROUPS = mapGroups();
    private static Map<String, String> mapGroups() {
        var names = new LinkedHashMap<String, String>();
        names.put("previewArea", "맵 영역 (미리보기 범위)"); names.put("spectatorSpawn", "관전자 스폰");
        names.put("alphaSpawn", "알파팀 스폰"); names.put("alphaArea", "알파팀 스폰 영역");
        names.put("bravoSpawn", "브라보팀 스폰"); names.put("bravoArea", "브라보팀 스폰 영역");
        names.put("bomb", "폭탄전 · 규칙");
        names.put("bomb.attackSpawn", "폭탄전 · 공격팀 스폰"); names.put("bomb.attackArea", "폭탄전 · 공격팀 스폰 영역");
        names.put("bomb.defenseSpawn", "폭탄전 · 수비팀 스폰"); names.put("bomb.defenseArea", "폭탄전 · 수비팀 스폰 영역");
        names.put("bomb.areaA", "폭탄전 · A 지점 영역"); names.put("bomb.areaB", "폭탄전 · B 지점 영역");
        names.put("bomb.pointA", "폭탄전 · A 지점"); names.put("bomb.pointB", "폭탄전 · B 지점");
        names.put("capture", "쟁탈전 · 거점"); names.put("capture.area", "쟁탈전 · 거점 영역");
        names.put("normandy", "이동점령"); names.put("escort", "호위"); names.put("freeForAll", "개인전"); names.put("propHunt", "숨바꼭질");
        return Collections.unmodifiableMap(names);
    }
    private static final Map<String, String> MAP_LABELS = Map.ofEntries(
            Map.entry("name", "이름"), Map.entry("description", "설명"), Map.entry("enabled", "사용 (true/false)"),
            Map.entry("releaseDate", "출시일 (yyyy-MM-dd)"), Map.entry("timeLimitSeconds", "제한 시간 (초)"),
            Map.entry("propHuntMinutes", "숨바꼭질 제한 시간 (분, 비우면 10)"), Map.entry("gameMode", "게임 모드 (adventure/survival/creative)"),
            Map.entry("dimension", "차원"), Map.entry("weather", "날씨 (clear/fog/rain/snow)"), Map.entry("timeOfDay", "시간대 (day/dusk/night/dawn)"),
            Map.entry("previewImage", "미리보기 이미지 파일"), Map.entry("rounds", "라운드 수"), Map.entry("swapEveryRounds", "공수 교대 주기 (라운드)"),
            Map.entry("preparationSeconds", "준비 시간 (초)"), Map.entry("winningScore", "승리 점수"), Map.entry("captureStepTicks", "점령 단계 간격 (틱)"),
            Map.entry("scoreIntervalTicks", "점수 간격 (틱)"), Map.entry("yaw", "yaw (좌우 방향)"), Map.entry("pitch", "pitch (상하 방향)"),
            Map.entry("minX", "최소 X"), Map.entry("minY", "최소 Y"), Map.entry("minZ", "최소 Z"), Map.entry("maxX", "최대 X"), Map.entry("maxY", "최대 Y"), Map.entry("maxZ", "최대 Z"));
    private static final List<String> MAP_LEAF_ORDER = List.of("x", "y", "z", "yaw", "pitch", "minX", "minY", "minZ", "maxX", "maxY", "maxZ");
    /** The 전역 설정 tab's settings (item effect files). */
    private static final Map<String, String> GENERAL_SETTINGS = Map.of("health_regeneration", "체력 재생", "combat", "전투");
    /** GunGang block settings ({@code /gungang modify block}) listed in the same tab, after the item ones, by name. */
    private static final Map<String, String> BLOCK_SETTINGS = blockSettings();
    private static Map<String, String> blockSettings() {
        var names = new LinkedHashMap<String, String>();
        names.put("small_health_pack", "블록 · 소형 힐팩"); names.put("large_health_pack", "블록 · 대형 힐팩");
        names.put("uxo", "블록 · 불발탄"); names.put("gas_barrel", "블록 · 가스통");
        names.put("acid", "블록 · 산성 용액"); names.put("acid_nozzle", "블록 · 산성 분수 노즐"); names.put("nozzle", "블록 · 물 분수 노즐"); names.put("puddle", "블록 · 물웅덩이");
        names.put("cracked_oak_planks", "블록 · 금 간 참나무 판자"); names.put(BarrierPlankBlock.ID, "블록 · 방벽 판자"); names.put("cracked_glass", "블록 · 금 간 유리"); names.put("cracked_glass_pane", "블록 · 금 간 유리판");
        var colors = Map.ofEntries(Map.entry("white", "흰색"), Map.entry("orange", "주황색"), Map.entry("magenta", "자홍색"), Map.entry("light_blue", "하늘색"),
                Map.entry("yellow", "노란색"), Map.entry("lime", "연두색"), Map.entry("pink", "분홍색"), Map.entry("gray", "회색"), Map.entry("light_gray", "회백색"),
                Map.entry("cyan", "청록색"), Map.entry("purple", "보라색"), Map.entry("blue", "파란색"), Map.entry("brown", "갈색"), Map.entry("green", "초록색"),
                Map.entry("red", "빨간색"), Map.entry("black", "검은색"));
        for (var color : net.minecraft.world.item.DyeColor.values())
            names.put("cracked_" + color.getName() + "_concrete", "블록 · 금 간 " + colors.getOrDefault(color.getName(), color.getName()) + " 콘크리트");
        return Collections.unmodifiableMap(names);
    }
    /** The settings kind behind a 전역 tab entry: "block" or "item". */
    private static String generalKind(String id) { return BLOCK_SETTINGS.containsKey(id) ? "block" : "item"; }
    private static String generalName(String id) { return BLOCK_SETTINGS.getOrDefault(id, GENERAL_SETTINGS.get(id)); }
    private static final String GENERAL_CATEGORY = "전역";
    private static final Map<String, String> ELEMENT_LABELS = Map.of(
            "elements.burnDamage", "화상 피해 (1회당)", "elements.witherDamage", "위더 피해 (1회당)",
            "elements.poisonDamage", "독 피해 (1회당)", "elements.bleedDamage", "출혈 초당 피해", "elements.bleedSeconds", "출혈 시간 (초, 비우면 5)", "elements.explosionMultiplier", "폭발 피해 배수 (이 무기 · 전역 배수에 곱함)");
    /** Secondary weapon-file fields shown, in order (stats.N.value rows follow, labelled by their stat name). */
    private static final List<String> SECONDARY_FIELDS = List.of("name", "nameEn", "category", "cooldownSeconds", "plantSeconds", "fuseSeconds", "defuseSeconds", "releaseDate", "description", "usage");
    /** Display stat rows of a secondary ({@code stats.N.name} / {@code stats.N.value}); blank rows after them add new ones. */
    private static final java.util.regex.Pattern STAT_KEY = java.util.regex.Pattern.compile("stats\\.(\\d+)\\.(name|value)");
    /** Empty stat rows offered after a secondary's own (to add display lines), and the most a weapon may have. */
    private static final int NEW_STATS = 2, MAX_STATS = 12;
    /** Max health and movement speed are not edited for secondaries: neither offered nor accepted. */
    private static final Set<String> SECONDARY_HIDDEN = Set.of("maxHealth", "movementSpeed");
    private static final Map<String, String> SECONDARY_LABELS = Map.of("nameEn", "영어 이름 (비우면 한글 이름)", "cooldownSeconds", "쿨타임 (초)", "plantSeconds", "설치 시간 (초)", "fuseSeconds", "폭발 시간 (초)", "defuseSeconds", "해체 시간 (초)");
    /** Labels for one item's own fields ("setting.field"), ahead of {@link #ITEM_LABELS}, where the shared name would mislead. */
    private static final Map<String, String> ITEM_LABELS_OF = Map.ofEntries(
            Map.entry("glue_gun.magazine","장탄수"),
            Map.entry("glue_gun.reloadSeconds","재장전 시간 (초)"),
            Map.entry("glue_gun.roundsPerMinute","연사력 (RPM)"),
            Map.entry("glue_gun.directDamage","직격 피해"),
            Map.entry("glue_gun.projectileSpeed","탄환 속도 (블록/틱)"),
            Map.entry("glue_gun.projectileGravity","탄환 낙하 (블록/틱²)"),
            Map.entry("glue_gun.spreadDegrees","탄 퍼짐 (°)"),
            Map.entry("glue_gun.zoomSpreadDegrees","줌 탄 퍼짐 (°)"),
            Map.entry("glue_gun.range","사거리 (블록)"),
            Map.entry("glue_gun.poolRadius","글루 장판 반경 (블록)"),
            Map.entry("glue_gun.poolSeconds","글루 장판 유지 시간 (초)"),
            Map.entry("glue_gun.poolDamagePerSecond","장판 초당 피해"),
            Map.entry("glue_gun.damageIntervalSeconds","장판 피해 간격 (초)"),
            Map.entry("glue_gun.slowPercent","장판 이동 속도 감소 (%)"),
            Map.entry("glue_gun.poolDropDistance","바닥 탐색 거리 (블록)"),
            Map.entry("glue_gun.zoomFovMultiplier","줌 시야 배율"),
            Map.entry("vampire_knives.magazine","장탄수"),
            Map.entry("vampire_knives.reloadSeconds","재장전 시간 (초)"),
            Map.entry("vampire_knives.attackIntervalSeconds","투척 간격 (초)"),
            Map.entry("vampire_knives.knivesPerThrow","1회 투척 칼날 수"),
            Map.entry("life_support_mk2.temporaryHealth","임시 체력"),
            Map.entry("life_support_mk2.durationSeconds","사망까지 시간 (초)"),
            Map.entry("life_support_mk2.drainIntervalSeconds","임시 체력 감소 간격 (초)"),
            Map.entry("life_support_mk2.killHeal","처치 시 회복 체력"),
            Map.entry("life_support_mk2.keepTemporaryHealthOnKill","처치 시 남은 임시 체력 유지"),
            Map.entry("life_support_mk2.cooldownSeconds","쿨타임 (초)"),
            Map.entry("vampire_knives.fanAngle","칼날 부채꼴 간격 · 기본 3단계 (°)"),
            Map.entry("vampire_knives.fanAngleNarrowest","칼날 부채꼴 간격 · 가장 좁은 1단계 (°)"),
            Map.entry("vampire_knives.fanAngleWidest","칼날 부채꼴 간격 · 가장 넓은 5단계 (°)"),
            Map.entry("vampire_knives.knifeDamage","칼날 1개 피해"),
            Map.entry("vampire_knives.knifeLifesteal","칼날 1개 흡혈량"),
            Map.entry("vampire_knives.projectileSpeed","칼날 속도 (블록/틱)"),
            Map.entry("vampire_knives.flightSeconds","칼날 비행 시간 (초)"),
            Map.entry("vampire_knives.spreadDegrees","칼날 탄 퍼짐 (°)"),
            Map.entry("vampire_knives.orbHealthCost","암흑 구체 체력 소모"),
            Map.entry("vampire_knives.orbRange","암흑 구체 이동 거리 (블록)"),
            Map.entry("vampire_knives.orbSpeed","암흑 구체 속도 (블록/초)"),
            Map.entry("vampire_knives.orbRadius","암흑 구체 흡혈 반경 (블록)"),
            Map.entry("vampire_knives.orbDrainPerSecond","암흑 구체 초당 흡혈 피해"),
            Map.entry("vampire_knives.orbDrainIntervalSeconds","암흑 구체 흡혈 간격 (초)"),
            Map.entry("vampire_knives.orbLifestealPercent","암흑 구체 회복 비율 (%)"),
            Map.entry("vampire_knives.orbCooldownSeconds","암흑 구체 쿨타임 (초)"),
            Map.entry("vampire_knives.orbLineOfSight","암흑 구체 벽 너머 차단"),
            Map.entry("vampire_knives.orbStopsAtWalls","암흑 구체 벽에 닿으면 소멸"),
            Map.entry("toe.initialLength","시작 가시 길이 (블록)"),Map.entry("toe.maximumLength","최대 가시 길이 (블록)"),
            Map.entry("toe.criticalLength","끝 크리티컬 길이 (블록)"),Map.entry("toe.growthSeconds","1블록 성장 간격 (초)"),
            Map.entry("toe.damagePerSecond","시작 길이 일반 가시 초당 피해"),Map.entry("toe.damagePerSecondPerLength","1블록당 초당 피해 증가"),
            Map.entry("toe.criticalMultiplier","크리티컬 피해 배수"),Map.entry("toe.sprintLengthPerSecond","좌클릭 초당 길이 소모"),
            Map.entry("toe.sprintMovementSpeed","좌클릭 이동 속도 (%)"),Map.entry("toe.sprintCooldownSeconds","좌클릭 쿨타임 (초)"),
            Map.entry("toe.damageIntervalSeconds","피해 적용 간격 (초)"),Map.entry("toe.stationaryGraceSeconds","정지 후 자신 피해 유예 (초)"),
            Map.entry("toe.jumpHeight","점프 높이 (블록)"),Map.entry("toe.spikeWidth","가시 폭 (블록)"),Map.entry("toe.spikeHeight","가시 높이 (블록)"),
            Map.entry("hermes_boots.dashDistance", "돌진 거리 (블록)"), Map.entry("hermes_boots.dashSeconds", "돌진 시간 (초)"),
            Map.entry("hermes_boots.maxCharges", "최대 충전 횟수"), Map.entry("hermes_boots.chargeSeconds", "1회 충전 시간 (초)"),
            Map.entry("hermes_boots.trailSeconds", "글로우 잔상 유지 시간 (초)"),
            Map.entry("perimeter_barrage.radius", "포격 범위 반경 (블록)"), Map.entry("perimeter_barrage.delaySeconds", "연막 후 포격 시작까지 (초)"),
            Map.entry("perimeter_barrage.durationSeconds", "포격 지속 시간 (초)"), Map.entry("perimeter_barrage.volleySize", "1회 일제 사격 미사일 수"),
            Map.entry("perimeter_barrage.volleyIntervalSeconds", "일제 사격 간격 (초)"), Map.entry("perimeter_barrage.damage", "미사일 1발 폭발 피해"),
            Map.entry("perimeter_barrage.blastRadius", "미사일 폭발 반경 (블록)"), Map.entry("perimeter_barrage.flightSeconds", "미사일 낙하 시간 (초)"),
            Map.entry("perimeter_barrage.range", "포격 지정 최대 거리 (블록)"),
            Map.entry("trident.directDamage","직격 피해 (탄환 1개)"),Map.entry("trident.toxinInitialDamage","신경독 최초 피해"),Map.entry("trident.toxinDamageStep","신경독 매회 피해 증가량"),Map.entry("trident.toxinIntervalSeconds","신경독 피해 간격 (초)"),Map.entry("trident.range","최대 사거리 (블록 · 거리별 피해 감소 없음)"),Map.entry("trident.beamSeconds","광선 표시 시간 (초)"),Map.entry("trident.beamColor","광선 RGB 색상 (10진수 · 아쿠아 65535)"),
            Map.entry("acid_sprayer.magazine", "탄창 (최대 장탄)"), Map.entry("acid_sprayer.cloudRadius", "산성가스 반경 (블록)"),
            Map.entry("acid_sprayer.cloudSeconds", "산성가스 유지 시간 (초)"), Map.entry("acid_sprayer.damage", "가스 접촉 피해 (1회)"),
            Map.entry("acid_sprayer.damageIntervalSeconds", "가스 피해 간격 (초)"), Map.entry("acid_sprayer.lingerPoisonSeconds", "가스에서 나온 뒤 독 지속 (초)"),
            Map.entry("acid_sprayer.pushAmmoCost", "우클릭 밀어내기 탄약 소모"), Map.entry("acid_sprayer.pushRange", "밀어내기 최대 거리 (블록)"),
            Map.entry("acid_sprayer.pushSeconds", "밀어내기 이동 시간 (초)"), Map.entry("acid_sprayer.sprayDistance", "좌클릭 가스 생성 거리 (총구 앞, 블록)"),
            Map.entry("acid_sprayer.regenDelaySeconds", "탄약 재생 대기 (미사용 시간, 초)"), Map.entry("acid_sprayer.regenIntervalSeconds", "탄약 1발 재생 간격 (초)"));
    private static String itemLabel(String item, String field) {
        if(item.equals("dark_moon"))return switch(field){
            case "baseAttackSpeedPercent" -> "기본 공격속도 (%, 100=기존 속도, 25~300)";
            case "firstDamage" -> "1타 근접 피해";
            case "secondDamage" -> "2타 근접 피해";
            case "thirdDamage" -> "3타 근접 피해";
            case "meleeRange" -> "1·2타 근접 사거리 (블록)";
            case "thirdMeleeRange" -> "3타 근접 사거리 (블록)";
            case "waveRange" -> "검기 사거리 (블록)";
            case "waveDamage" -> "기본 검기 피해";
            case "firstExtraDamage" -> "1차 추가 검기 피해";
            case "secondExtraDamage" -> "2차 추가 검기 피해";
            case "waveSpeed" -> "검기 속도 (블록/초)";
            case "hitDurationSeconds" -> "검기당 획득 유지시간 (초)";
            case "waveIntervalTicks" -> "추가 검기 간격 (틱)";
            case "shadowDelayTicks" -> "그림자 검기 지연 (틱)";
            case "darkDurationSeconds" -> "암월 시작 유지시간 (초)";
            case "fullThresholdSeconds" -> "만월 전환에 필요한 남은 시간 (초)";
            case "bloodThresholdSeconds" -> "적월 전환에 필요한 남은 시간 (초)";
            case "bloodDurationSeconds" -> "적월 유지시간 (초)";
            case "fullMovementPercent" -> "만월 이동속도 증가율 (%)";
            case "bloodDamageTakenPercent" -> "적월 받는 피해 증가율 (%)";
            case "bloodAttackSpeedPercent" -> "적월 공격속도 증가율 (%)";
            case "bloodLifestealPercent" -> "적월 흡혈량 (실제 피해의 %)";
            case "bloodMaxShield" -> "적월 최대 보호막";
            case "bloodMovementPercent" -> "적월 이동속도 증가율 (%)";
            case "emptyGuardSeconds" -> "비워내기 공격 무효화 대기시간 (초)";
            default -> field;
        };
        return ITEM_LABELS_OF.getOrDefault(item + "." + field, ITEM_LABELS.getOrDefault(field, field));
    }
    /** Item effect setting labels; anything not listed shows its field name. */
    private static final Map<String, String> ITEM_LABELS = Map.ofEntries(
            Map.entry("placementRange", "설치 최대 거리 (블록)"),
            Map.entry("baseRadius", "깃발 기본 효과 반경 (블록)"),
            Map.entry("baseHealPerSecond", "깃발 기본 초당 회복량"),
            Map.entry("healingUpgradeSeconds", "회복 강화까지 생존 시간 (초)"),
            Map.entry("upgradedHealPerSecond", "깃발 강화 초당 회복량"),
            Map.entry("healingRadius", "회복 강화 후 반경 (블록)"),
            Map.entry("defenseUpgradeSeconds", "피해 감소 활성화까지 생존 시간 (초)"),
            Map.entry("defenseRadius", "피해 감소 활성화 후 반경 (블록)"),
            Map.entry("damageReductionPercent", "받는 피해 감소율 (%)"),
            Map.entry("globalUpgradeSeconds", "모든 아군 적용까지 생존 시간 (초)"),
            Map.entry("piercingDamage", "관통탄 기본 피해"),
            Map.entry("normalHitCharge", "일반탄 명중 시 관통력 획득량"),
            Map.entry("smallDamageFalloff", "1단계 관통탄 거리 피해 감소 적용"),Map.entry("largeDamageFalloff", "2단계 관통탄 거리 피해 감소 적용"),
            Map.entry("thirdDamageFalloff", "3단계 관통탄 거리 피해 감소 적용"),Map.entry("unlimitedDamageFalloff", "무제한 관통탄 거리 피해 감소 적용"),
            Map.entry("smallHitPadding", "1단계 명중 여유 (블록)"),Map.entry("largeHitPadding", "2단계 명중 여유 (블록)"),
            Map.entry("thirdHitPadding", "3단계 명중 여유 (블록)"),Map.entry("unlimitedHitPadding", "무제한 관통 명중 여유 (블록)"),
            Map.entry("centerSize", "중심 정사각형 한 변 (블록)"),Map.entry("outerSize", "외곽 정사각형 한 변 (블록)"),Map.entry("shockwaveSize", "충격파 정사각형 한 변 (블록)"),
            Map.entry("outerDamage", "외곽 피해"),Map.entry("shockwaveDamage", "충격파 피해"),Map.entry("hoverSeconds", "공중 대기 시간 (초)"),
            Map.entry("diveRange", "급강하 최대 사거리 (블록)"),Map.entry("diveSeconds", "급강하 시간 (초)"),Map.entry("airborneReductionPercent", "공중 피해 감소율 (%)"),
            Map.entry("hitSpeedBonusPercent", "적 명중 시 이동속도 증가율 (%)"),Map.entry("hitSpeedSeconds", "명중 이동속도 증가 시간 (초)"),
            Map.entry("pullRange", "끌어당길 적 탐색 반경 (블록)"),Map.entry("maxTargets", "끌어당길 적 최대 인원"),Map.entry("pullBlocksPerSecond", "끌어당기기 속도 (블록/초)"),
            Map.entry("emissionIntervalSeconds", "전방향 화살 발사 간격 (초)"),
            Map.entry("headshotMultiplier", "헤드샷 배율"),Map.entry("scopeRevealSeconds", "줌 유지 후 투시 대기 시간 (초)"),Map.entry("magazine", "M95 탄창 용량"),
            Map.entry("rechargePerSecond", "초당 관통력 충전"),Map.entry("maximumCharge", "최대 관통력"),
            Map.entry("smallThreshold", "1단계 관통력 비용"),Map.entry("smallBlocks", "1단계 관통 블록 수"),
            Map.entry("largeThreshold", "2단계 관통력 비용"),Map.entry("largeBlocks", "2단계 관통 블록 수"),
            Map.entry("thirdThreshold", "3단계 관통력 비용"),Map.entry("thirdBlocks", "3단계 관통 블록 수"),
            Map.entry("unlimitedThreshold", "무제한 블록 관통 비용"),Map.entry("hitscanRange", "히트스캔 사거리 (블록)"),
            Map.entry("damage", "피해"), Map.entry("radius", "반경 (블록)"), Map.entry("range", "범위 (블록)"), Map.entry("durationSeconds", "지속 시간 (초)"),
            Map.entry("cooldownSeconds", "쿨타임 (초)"), Map.entry("health", "체력"), Map.entry("heal", "회복량"), Map.entry("speed", "속도"),
            Map.entry("capacity", "용량·탄약"), Map.entry("projectileRange", "투사체 사거리 (블록)"), Map.entry("projectileSpeed", "투사체 속도"),
            Map.entry("throwSpeed", "투척 속도"), Map.entry("throwDamage", "투척 피해"), Map.entry("emissionIntervalTicks", "발사 간격 (틱)"),
            Map.entry("burnSeconds", "화상 시간 (초)"), Map.entry("burnDamage", "화상 피해"), Map.entry("knockback", "넉백"),
            Map.entry("detectionRange", "감지 반경 (블록)"), Map.entry("fireIntervalTicks", "사격 간격 (틱)"), Map.entry("reloadPerSecond", "초당 재장전"),
            Map.entry("absorption", "추가 체력"), Map.entry("triggerRadius", "작동 반경 (블록)"), Map.entry("delaySeconds", "지연 (초)"),
            Map.entry("centerDamage", "중심 피해"), Map.entry("edgeDamage", "가장자리 피해"), Map.entry("collisionDamage", "충돌 피해"),
            Map.entry("maxPlaced", "최대 설치 수"), Map.entry("dashDistance", "대시 이동 거리 (블록)"), Map.entry("energyCost", "대시 에너지 소모"), Map.entry("energyRegenPerSecond", "초당 에너지 재생량"), Map.entry("energyRegenDelaySeconds", "대시 후 재생 대기시간 (초, 0은 항상 재생)"), Map.entry("killEnergyGain", "처치 시 에너지 회복량"),
            Map.entry("rightClickDamage", "우클릭 피해"), Map.entry("percentPerSecond", "초당 회복 (최대 체력 %)"), Map.entry("bleedDamagePerSecond", "출혈 초당 피해"), Map.entry("bleedSeconds", "출혈 시간 (초)"), Map.entry("rootSeconds", "속박 시간 (초)"), Map.entry("slowSeconds", "둔화 시간 (초)"),
            Map.entry("explosionPlayerMultiplier", "폭발 피해 배수 (TaCZ: 모든 대상)"), Map.entry("startDamage", "첫 피해"), Map.entry("damageStep", "콤보마다 증가"),
            Map.entry("maxDamage", "최대 피해"), Map.entry("intervalSeconds", "간격 (초)"), Map.entry("motion1Damage", "공격 모션 1 피해"),
            Map.entry("motion2Damage", "공격 모션 2 피해"), Map.entry("motion3Damage", "공격 모션 3 피해"), Map.entry("motion4Damage", "공격 모션 4 피해"),
            Map.entry("motion5Damage", "공격 모션 5 피해"), Map.entry("motion6Damage", "공격 모션 6 피해"), Map.entry("slashAngle", "베기 각도 (°)"),
            Map.entry("thrustAngle", "찌르기 각도 (모션 6, °)"), Map.entry("guardMovementSpeed", "방어 중 이동 속도 (%)"),
            Map.entry("attackIntervalSeconds", "공격 간격 (초)"), Map.entry("arcDamage", "전격 피해 (주변)"),
            Map.entry("arcRadius", "전격 반경 (블록)"), Map.entry("glowSeconds", "발광 시간 (초)"),
            Map.entry("tier1Damage", "콤보 1단 피해"), Map.entry("tier2Damage", "콤보 2단 피해"), Map.entry("tier3Damage", "콤보 3단 피해"),
            Map.entry("tier4Damage", "콤보 4단 피해"), Map.entry("tier5Damage", "콤보 5단 피해 (최대)"),
            Map.entry("guardReductionPercent", "방어 피해 경감 (%)"), Map.entry("guardAngle", "방어 각도 (정면, °)"),
            Map.entry("respawnSeconds", "다시 생기는 시간 (초)"), Map.entry("soundVolume", "소리 크기"), Map.entry("soundIntervalTicks", "발소리 간격 (틱)"),
            Map.entry("poisonSeconds", "독 시간 (초)"), Map.entry("amplifier", "효과 단계 (0=I)"), Map.entry("height", "높이 (블록)"),
            Map.entry("particlesPerSecond", "초당 입자 수"),
            Map.entry("windRange", "좌클릭 송풍 사거리 (블록)"), Map.entry("windConeAngle", "좌클릭 바람 원뿔 각도 (°)"), Map.entry("windMaxSpeed", "좌클릭 바람 최대 속도 (블록/틱)"), Map.entry("cannonAmmoCost", "공기대포 탄약 소모"), Map.entry("cannonDamage", "공기대포 피해"),
            Map.entry("cannonKnockbackMultiplier", "공기대포 넉백 배수"), Map.entry("cannonSelfKnockback", "공기대포 사용자 반동 (블록/틱)"),
            Map.entry("cannonRange", "공기대포 사거리 (블록)"), Map.entry("cannonRadius", "공기대포 범위 반경 (블록)"), Map.entry("cannonCooldownSeconds", "공기대포 쿨타임 (초)"), Map.entry("damageIntervalTicks", "피해 간격 (틱)"),
            Map.entry("ammoPerThrow", "1회 투척 탄약 소모"), Map.entry("reloadSeconds", "재장전 시간 (초)"), Map.entry("spreadDegrees", "탄퍼짐 (°)"),
            Map.entry("flightSeconds", "최대 비행 시간 (초)"), Map.entry("semiDamage", "Semi · 수리검 1개 피해"), Map.entry("semiIntervalTicks", "Semi · 연속 투척 간격 (틱)"),
            Map.entry("burstDamage", "Burst · 수리검 1개 피해"), Map.entry("burstAngle", "Burst · 방사 각도 (°)"),
            Map.entry("ricochetDamage1", "Ricochet · 1번째 대상 피해"), Map.entry("ricochetDamage2", "Ricochet · 2번째 대상 피해"),
            Map.entry("ricochetDamage3", "Ricochet · 3번째 대상 피해"), Map.entry("ricochetRadius", "Ricochet · 도탄 반경 (블록)"),
            Map.entry("doubleJumpVelocity", "2단 점프 세기 (블록/틱)"), Map.entry("wallClimbVelocity", "벽타기 한 걸음 세기 (블록/틱)"));
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("windStrength", "송풍기 바람 세기 (0.01 단위)"),
            Map.entry("name", "이름"), Map.entry("nameEn", "영어 이름 (비우면 한글 이름)"), Map.entry("category", "분류"), Map.entry("maxHealth", "최대 체력"), Map.entry("movementSpeed", "이동 속도 (%)"),
            Map.entry("description", "표시 · 설명 (줄바꿈 \\n)"), Map.entry("usage", "표시 · 사용방법 (줄바꿈 \\n)"), Map.entry("releaseDate", "출시일 (yyyy-MM-dd)"),
            Map.entry("specs.damage", "표시 · 피해"), Map.entry("specs.accuracy", "표시 · 정확도"), Map.entry("specs.stability", "표시 · 안정성"),
            Map.entry("specs.range", "표시 · 사거리"), Map.entry("specs.fireRate", "표시 · 연사력"));
    /** Multi-line text fields: one-line edit boxes carry each line break as the two characters \n (a literal \n as \\n). */
    private static final Set<String> MULTILINE = Set.of("description", "usage");
    static String escapeLines(String text) { return text.replace("\\n", "\\\\n").replace("\n", "\\n"); }
    static String unescapeLines(String text) {
        var out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 2 < text.length() && text.charAt(i + 1) == '\\' && text.charAt(i + 2) == 'n') { out.append("\\n"); i += 2; }
            else if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == 'n') { out.append('\n'); i++; }
            else out.append(c);
        }
        return out.toString();
    }
    private static final Map<UUID, Long> LAST_APPLY = new HashMap<>();
    private static final long COOLDOWN_MS = 1500;

    public static void open(ServerPlayer player, String id) throws Exception { open(player, PRIMARY, id); }
    public static void open(ServerPlayer player, String kind, String id) throws Exception {
        requireAdmin(player);
        if (!GungangNetwork.installed(player)) throw new IllegalArgumentException("패치 화면은 GunGang 모드가 설치된 클라이언트에서만 열 수 있습니다.");
        send(player, kindOf(kind), id, "", "");
    }
    private static String kindOf(String kind) { return DEFENSE.equals(kind) ? DEFENSE : SECONDARY.equals(kind) ? SECONDARY : GENERAL.equals(kind) ? GENERAL : MAP.equals(kind) ? MAP : PRIMARY; }
    /** Server-thread handler for the screen's requests: {@code open} (select a weapon) or {@code apply}. */
    public static void receive(ServerPlayer player, String action, String json) {
        if (player == null) return;
        String id = "", kind = PRIMARY;
        try {
            requireAdmin(player);
            var request = ServerFiles.GSON.fromJson(json, Request.class);
            if (request == null || request.id() == null) throw new IllegalArgumentException("잘못된 요청입니다.");
            id = request.id();
            kind = kindOf(request.kind());
            switch (action) {
                case "open" -> send(player, kind, id, "", "");
                case "toggle" -> send(player, kind, id, toggle(player, kind, id, request.changes()), "");
                case "apply" -> {
                    long now = System.currentTimeMillis(), last = LAST_APPLY.getOrDefault(player.getUUID(), 0L);
                    if (now - last < COOLDOWN_MS) throw new IllegalStateException("잠시 후 다시 적용하세요.");
                    LAST_APPLY.put(player.getUUID(), now);
                    var changes = request.changes() == null ? Map.<String, String>of() : request.changes();
                    send(player, kind, id, kind.equals(DEFENSE) ? BaseDefenseEditor.apply(id, changes) : kind.equals(SECONDARY) ? applySecondary(player, id, changes) : kind.equals(GENERAL) ? applyGeneral(player, id, changes)
                            : kind.equals(MAP) ? applyMap(player, id, changes) : apply(player, id, changes), "");
                }
                default -> throw new IllegalArgumentException("알 수 없는 요청입니다.");
            }
        } catch (Exception failure) {
            String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            try { send(player, kind, id, "", message); }
            catch (Exception again) { player.sendSystemMessage(Component.literal("무기 패치 실패: " + message)); }
        }
    }
    /** Switches the selected primary / secondary on or off for the lobby (lobby only; selections are re-checked). */
    private static String toggle(ServerPlayer player, String kind, String id, Map<String, String> changes) throws Exception {
        if (!kind.equals(PRIMARY) && !kind.equals(SECONDARY)) throw new IllegalArgumentException("주무기와 보조무기만 사용 여부를 바꿀 수 있습니다.");
        String value = changes == null ? null : changes.get("enabled");
        if (!"true".equals(value) && !"false".equals(value)) throw new IllegalArgumentException("잘못된 요청입니다.");
        if (!LobbyManager.phase().equals("LOBBY")) throw new IllegalStateException("경기 준비/진행 중에는 무기 사용 여부를 바꿀 수 없습니다.");
        boolean primary = kind.equals(PRIMARY), enabled = Boolean.parseBoolean(value);
        var loadouts = Loadouts.load();
        var weapon = weapon(primary ? loadouts.primary() : loadouts.secondary(), id).orElseThrow(() -> new IllegalArgumentException("해당 무기가 없습니다: " + id));
        WeaponToggles.set(primary, id, enabled, primary ? loadouts.primary() : loadouts.secondary());
        LobbyManager.refreshModifiedSettings();
        LogUtils.getLogger().info("GunGang weapon {} by {}: {} {}", enabled ? "enabled" : "disabled", player.getGameProfile().getName(), kind, id);
        return (primary ? "주무기 " : "보조무기 ") + weapon.name() + (enabled ? " 사용 설정 · 무기 선택 목록에 표시됩니다." : " 사용 안 함 · 무기 선택·랜덤·프리셋에서 제외됩니다.");
    }
    private static void requireAdmin(ServerPlayer player) {
        if (!player.hasPermissions(2)) throw new IllegalStateException("무기 패치는 OP 2 이상만 사용할 수 있습니다.");
    }
    private static Optional<Loadouts.Weapon> weapon(List<Loadouts.Weapon> weapons, String id) {
        return weapons.stream().filter(w -> w.id().equals(id)).findFirst();
    }
    static String gunId(Loadouts.Weapon weapon) {
        try {
            var stack = weapon.stack();
            return stack.hasTag() && stack.getTag().contains("GunId") ? stack.getTag().getString("GunId") : "";
        } catch (RuntimeException invalid) { return ""; }
    }
    /** The lrtactical melee weapon id of a weapon ("katana:katanagai"), or "". */
    static String meleeId(Loadouts.Weapon weapon) {
        try {
            var stack = weapon.stack();
            return stack.hasTag() && stack.getTag().contains("MeleeWeaponId") ? stack.getTag().getString("MeleeWeaponId") : "";
        } catch (RuntimeException invalid) { return ""; }
    }
    private static Path packs() { return net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("tacz").toAbsolutePath().normalize(); }

    private static void send(ServerPlayer player, String kind, String requested, String message, String error) throws Exception {
        var loadouts = Loadouts.load();
        var entries = new ArrayList<Entry>();
        for (var w : loadouts.primary()) entries.add(new Entry(w.id(), w.name(), w.category(), weight(w), w.movementSpeed(), PRIMARY, WeaponToggles.disabled(true, w.id())));
        for (var w : loadouts.secondary()) entries.add(new Entry(w.id(), w.name(), w.category(), weight(w), w.movementSpeed(), SECONDARY, WeaponToggles.disabled(false, w.id())));
        for (var setting : new TreeMap<>(GENERAL_SETTINGS).entrySet()) entries.add(new Entry(setting.getKey(), setting.getValue(), GENERAL_CATEGORY, null, 100, GENERAL));
        for (var setting : BLOCK_SETTINGS.entrySet()) entries.add(new Entry(setting.getKey(), setting.getValue(), GENERAL_CATEGORY, null, 100, GENERAL));
        if(kind.equals(DEFENSE)){
            BaseDefenseEditor.entries(entries,loadouts);
            GungangNetwork.send(player,new GungangNetwork.WeaponPatchView(ServerFiles.GSON.toJson(BaseDefenseEditor.view(entries,requested,message,error,loadouts))));return;
        }
        var maps = ConfigModify.maps();
        for (var map : maps.entrySet()) entries.add(new Entry(map.getKey(), map.getValue()[0], MAP_CATEGORY, null, 100, MAP));
        if (kind.equals(MAP)) {
            if (maps.isEmpty()) throw new IllegalStateException("등록된 맵이 없습니다.");
            String id = maps.containsKey(requested) ? requested : maps.keySet().iterator().next();
            var rows = mapRows(id);
            var view = new View(entries, id, maps.get(id)[0], "", "server/maps/" + maps.get(id)[1], rows, message, error, LobbyManager.phase(), weightMultiplier(), kind);
            GungangNetwork.send(player, new GungangNetwork.WeaponPatchView(ServerFiles.GSON.toJson(view)));
            return;
        }
        if (kind.equals(GENERAL)) {
            String id = GENERAL_SETTINGS.containsKey(requested) || BLOCK_SETTINGS.containsKey(requested) ? requested : new TreeMap<>(GENERAL_SETTINGS).firstKey();
            String settings = generalKind(id);
            var rows = new ArrayList<Row>();
            for (var field : ConfigModify.editable(settings, id).entrySet())
                rows.add(new Row("item:" + field.getKey(), ITEM_LABELS.getOrDefault(field.getKey(), field.getKey()), settings.equals("block") ? "block" : "general",
                        ConfigModify.numeric(settings, id, field.getKey()), number(text(field.getValue()))));
            rows.replaceAll(row -> row.withHelp(PatchHelp.of(row.key(), id)));
            var view = new View(entries, id, generalName(id), "", "", rows, message, error, LobbyManager.phase(), weightMultiplier(), kind);
            GungangNetwork.send(player, new GungangNetwork.WeaponPatchView(ServerFiles.GSON.toJson(view)));
            return;
        }
        var weapons = kind.equals(SECONDARY) ? loadouts.secondary() : loadouts.primary();
        if (weapons.isEmpty()) throw new IllegalStateException(kind.equals(SECONDARY) ? "등록된 보조무기가 없습니다." : "등록된 주무기가 없습니다.");
        String id = weapon(weapons, requested).map(Loadouts.Weapon::id).orElse(weapons.get(0).id());
        var weapon = weapon(weapons, id).orElseThrow();
        var rows = new ArrayList<Row>();
        if (kind.equals(SECONDARY)) secondaryRows(id, weapon, rows);
        else {
            var fields = ConfigModify.weaponFields(id);
            for (var field : fields.entrySet()) {
                String key = field.getKey();
                if (key.matches("stats\\.\\d+\\.name")) continue;
                String text = text(field.getValue());
                String label = key.matches("stats\\.\\d+\\.value") ? "표시 · " + text(fields.get(key.replace(".value", ".name")))
                        : LABELS.getOrDefault(key, ELEMENT_LABELS.getOrDefault(key, key));
                boolean display = key.startsWith("specs.") || key.startsWith("stats.") || MULTILINE.contains(key);
                rows.add(new Row("gg:" + key, label, display ? "display" : key.startsWith("elements.") ? "element" : "gear",
                        ConfigModify.numeric("weapon", id, key), MULTILINE.contains(key) ? escapeLines(text) : number(text)));
            }
        }
        if (kind.equals(PRIMARY)) itemRows(weapon, rows);
        String gun = gunId(weapon), file = "";
        List<double[]> falloff = null;
        if (!gun.isEmpty()) {
            try {
                var data = TaczGunFile.find(gun);
                file = packs().relativize(data.path()).toString().replace('\\', '/');
                for (var field : data.editable().values())
                    rows.add(new Row("tacz:" + field.path(), field.label(), "tacz", true, data.current(field.path())));
                if (data.current("bullet.damage") != null) falloff = data.falloff();
            } catch (IllegalArgumentException missing) { file = "! " + missing.getMessage(); }
        }
        String melee = meleeId(weapon);
        if (!melee.isEmpty()) {
            try {
                var data = TaczGunFile.findMelee(melee);
                file = packs().relativize(data.path()).toString().replace('\\', '/');
                for (var field : data.editable().values())
                    rows.add(new Row("melee:" + field.path(), field.label(), "melee", true, data.values().get(field.path()).text()));
            } catch (IllegalArgumentException missing) { file = "! " + missing.getMessage(); }
        }
        if(M95.is(weapon.stack())){
            // These values are owned by the M95 item settings, not the pack's ballistic defaults.
            rows.removeIf(row->Set.of("tacz:ammo_amount","tacz:bullet.extra_damage.head_shot_multiplier").contains(row.key()));
            // The auto-fill editor needs the pack's baseline to build its shared falloff curve.
            // Actual normal/piercing base damage remains independently owned by the item settings.
            rows.replaceAll(row->row.key().equals("tacz:bullet.damage")
                    ?new Row(row.key(),"거리별 피해 감소 기준값 (TaCZ)",row.group(),row.numeric(),row.value()):row);
        }
        speedFirst(rows);
        String setting = itemSetting(weapon);
        rows.replaceAll(row -> row.withHelp(PatchHelp.of(row.key(), setting)));
        var view = new View(entries, id, weapon.name(), gun, file, rows, message, error, LobbyManager.phase(), weightMultiplier(), kind, falloff,
                !WeaponToggles.disabled(kind.equals(PRIMARY), id));
        GungangNetwork.send(player, new GungangNetwork.WeaponPatchView(ServerFiles.GSON.toJson(view)));
    }
    /** Rows that set how fast the weapon attacks: TaCZ fire rate, melee pack cooldowns, GunGang item attack intervals. */
    static boolean attackSpeed(String key) {
        return key.equals("tacz:rpm") || key.matches("melee:data\\.attack\\.attack_(left|right)\\.cooldown")
                || key.startsWith("item:") && ConfigModify.ATTACK_SPEED_ITEM_FIELDS.contains(key.substring(5));
    }
    /** Moves the attack speed rows to the top, in their own group (all of them apply live, even mid-match). */
    private static void speedFirst(List<Row> rows) {
        var speed = new ArrayList<Row>();
        for (var it = rows.iterator(); it.hasNext(); ) {
            var row = it.next();
            if (attackSpeed(row.key())) { speed.add(new Row(row.key(), row.label(), "speed", row.numeric(), row.value(), row.help())); it.remove(); }
        }
        rows.addAll(0, speed);
    }
    private static String text(com.google.gson.JsonElement value) {
        return value == null || value.isJsonNull() ? "" : value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : value.toString();
    }
    /** The GunGang item effect setting behind a secondary ("turret" for gungang:turret), or null. */
    static String itemSetting(Loadouts.Weapon weapon) {
        try {
            var stack = weapon.stack();
            if (Trident.is(stack)) return "trident";
            if (Cryo.is(stack)) return "cryo_beam";
            if (Voltaic.is(stack)) return "voltaic_smg";
            if (M95.is(stack)) return "m95";
            if (KatanaSpin.katana(stack)) return "katana";
            if (TwinBlades.is(stack)) return "twin_blades";
            if (Fallout.is(stack)) return "fallout";
            if (ArcThrower.is(stack)) return "arc_thrower";
            if (WindBlower.is(stack)) return "wind_blower";
            if (AcidSprayer.is(stack)) return "acid_sprayer";
            var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(weapon.stack().getItem());
            return key != null && key.getNamespace().equals("gungang") && ConfigModify.exists("item", key.getPath()) ? key.getPath() : null;
        } catch (Exception invalid) { return null; }
    }
    /** Weapon-file fields, then the item effect settings (when it is a GunGang item). TaCZ rows are added by the caller. */
    private static void secondaryRows(String id, Loadouts.Weapon weapon, List<Row> rows) throws Exception {
        var fields = ConfigModify.editable(SECONDARY, id);
        for (String key : SECONDARY_FIELDS) if (fields.containsKey(key)) {
            boolean multiline = MULTILINE.contains(key);
            rows.add(new Row("gg:" + key, SECONDARY_LABELS.getOrDefault(key, LABELS.getOrDefault(key, key)), multiline ? "display" : "secondary",
                    ConfigModify.numeric(SECONDARY, id, key), multiline ? escapeLines(text(fields.get(key))) : number(text(fields.get(key)))));
        }
        // Display stats on the loadout card: name and value of each, then blank rows to add more (clear both to remove one).
        var stats = weapon.stats();
        for (int i = 0; i < Math.min(MAX_STATS, stats.size() + NEW_STATS); i++) {
            boolean exists = i < stats.size();
            String label = exists ? "표시 항목 " + (i + 1) : "새 표시 항목";
            rows.add(new Row("gg:stats." + i + ".name", label + " · 이름 (이름·값 비우면 삭제)", "display", false, exists ? stats.get(i).name() : ""));
            rows.add(new Row("gg:stats." + i + ".value", label + " · 값", "display", false, exists ? stats.get(i).value() : ""));
        }
        for (String key : ConfigModify.ELEMENT_FIELDS) if (fields.containsKey(key) && !fields.get(key).isJsonNull())
            rows.add(new Row("gg:" + key, ELEMENT_LABELS.get(key), "element", true, number(text(fields.get(key)))));
        itemRows(weapon, rows);
    }
    /** Item effect settings of a GunGang item (rapier, turret ...); nothing for other items. */
    private static void itemRows(Loadouts.Weapon weapon, List<Row> rows) throws Exception {
        String item = itemSetting(weapon);
        if (item == null) return;
        for (var field : ConfigModify.editable("item", item).entrySet())
            rows.add(new Row("item:" + field.getKey(), item.equals("m95")&&field.getKey().equals("damage")?"일반탄 기본 피해":itemLabel(item, field.getKey()), "item", ConfigModify.numeric("item", item, field.getKey()), number(text(field.getValue()))));
    }
    /** Secondary changes: weapon file and item effect settings (lobby only, like /gungang modify), then TaCZ data. */
    private static String applySecondary(ServerPlayer player, String id, Map<String, String> changes) throws Exception {
        if (changes.isEmpty()) throw new IllegalArgumentException("변경한 항목이 없습니다.");
        if (changes.size() > 128) throw new IllegalArgumentException("항목이 너무 많습니다.");
        var weapon = weapon(Loadouts.load().secondary(), id).orElseThrow(() -> new IllegalArgumentException("해당 보조무기가 없습니다: " + id));
        var gear = new LinkedHashMap<String, String>();
        var item = new LinkedHashMap<String, String>();
        var tacz = new LinkedHashMap<String, String>();
        var melee = new LinkedHashMap<String, String>();
        String falloff = null;
        for (var change : changes.entrySet()) {
            String key = change.getKey(), value = change.getValue() == null ? "" : change.getValue();
            boolean multiline = key.startsWith("gg:") && MULTILINE.contains(key.substring(3));
            if (value.length() > (key.equals(FALLOFF) || multiline ? 1000 : 200)) throw new IllegalArgumentException("값이 너무 깁니다: " + key);
            if (key.startsWith("gg:")) gear.put(key.substring(3), multiline ? unescapeLines(value) : value);
            else if (key.startsWith("item:")) item.put(key.substring(5), value);
            else if (key.equals(FALLOFF)) falloff = value;
            else if (key.startsWith("tacz:")) tacz.put(key.substring(5), value);
            else if (key.startsWith("melee:")) melee.put(key.substring(6), value);
            else throw new IllegalArgumentException("알 수 없는 항목: " + key);
        }
        // Attack speed item fields alone are live; everything else in the secondary files waits for the lobby.
        if (!gear.isEmpty() || !item.isEmpty() && !ConfigModify.attackSpeedOnly("item", item)) LobbyManager.requireMapEditing();
        var fields = ConfigModify.editable(SECONDARY, id);
        var stats = stats(weapon, gear);
        for (String field : gear.keySet()) if (!fields.containsKey(field) || SECONDARY_HIDDEN.contains(field)) throw new IllegalArgumentException("수정할 수 없는 항목: " + field);
        String setting = itemSetting(weapon);
        if (!item.isEmpty() && setting == null) throw new IllegalArgumentException("이 보조무기에는 아이템 효과 설정이 없습니다.");
        TaczGunFile data = null;
        String patched = null;
        if (!tacz.isEmpty() || falloff != null) {
            if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) throw new IllegalStateException("서버에 TaCZ가 설치되어 있지 않습니다.");
            data = TaczGunFile.find(gunId(weapon));
            patched = tacz.isEmpty() ? data.source() : data.patched(tacz); // throws before anything is saved
            if (falloff != null) patched = withFalloff(data, patched, falloff);
            else patched = followBase(data, patched);
        }
        TaczGunFile meleeData = null;
        String meleePatched = null;
        if (!melee.isEmpty()) {
            meleeData = TaczGunFile.findMelee(meleeId(weapon));
            meleePatched = meleeData.patched(melee); // throws before anything is saved
        }
        var done = new ArrayList<String>();
        if (!gear.isEmpty() || stats != null) {
            ConfigModify.apply(SECONDARY, id, gear, stats == null ? Map.of() : Map.of("stats", stats));
            done.add("장비 " + gear.size() + "개" + (stats != null ? " · 표시 항목 " + stats.size() + "줄" : ""));
        }
        if (!item.isEmpty()) { ConfigModify.apply("item", setting, item); done.add("아이템 효과 " + item.size() + "개"); }
        if (data != null) { writeTacz(player, data, patched); done.add("TaCZ " + tacz.size() + "개" + (falloff != null ? " · 거리별 피해 자동 채움" : "")); }
        if (meleeData != null) { writeTacz(player, meleeData, meleePatched); done.add("근접 " + melee.size() + "개"); }
        LogUtils.getLogger().info("GunGang secondary patch by {}: {} {}", player.getGameProfile().getName(), id, changes);
        return "패치 완료: " + weapon.name() + " · " + String.join(", ", done) + " · 다음 지급·장비 선택부터 적용됩니다.";
    }
    /**
     * Takes the {@code stats.N.name/value} edits out of {@code gear} and returns the secondary's whole new stats list
     * (null when none was edited). A row whose name and value are both blank is dropped; a half-filled row is refused.
     */
    private static com.google.gson.JsonArray stats(Loadouts.Weapon weapon, Map<String, String> gear) {
        var names = new TreeMap<Integer, String>(); var values = new TreeMap<Integer, String>();
        for (var it = gear.entrySet().iterator(); it.hasNext(); ) {
            var change = it.next(); var match = STAT_KEY.matcher(change.getKey());
            if (!match.matches()) continue;
            int index = Integer.parseInt(match.group(1));
            if (index >= MAX_STATS) throw new IllegalArgumentException("표시 항목은 최대 " + MAX_STATS + "개입니다.");
            (match.group(2).equals("name") ? names : values).put(index, change.getValue().strip());
            it.remove();
        }
        if (names.isEmpty() && values.isEmpty()) return null;
        var current = weapon.stats();
        int size = Math.max(current.size(), Math.max(names.isEmpty() ? 0 : names.lastKey() + 1, values.isEmpty() ? 0 : values.lastKey() + 1));
        var out = new com.google.gson.JsonArray();
        for (int i = 0; i < size; i++) {
            String name = names.getOrDefault(i, i < current.size() ? current.get(i).name() : "");
            String value = values.getOrDefault(i, i < current.size() ? current.get(i).value() : "");
            if (name.isEmpty() && value.isEmpty()) continue;
            if (name.isEmpty() || value.isEmpty()) throw new IllegalArgumentException("표시 항목 " + (i + 1) + ": 이름과 값을 모두 입력하세요 (둘 다 비우면 삭제).");
            if (name.length() > 24 || value.length() > 40) throw new IllegalArgumentException("표시 항목 " + (i + 1) + ": 이름은 24자, 값은 40자 이하여야 합니다.");
            var row = new com.google.gson.JsonObject(); row.addProperty("name", name); row.addProperty("value", value); out.add(row);
        }
        return out;
    }
    /** 맵 tab rows: every value field of the map file, grouped by the object it sits in (spawns, areas, bomb sites ...). */
    private static List<Row> mapRows(String id) throws Exception {
        var fields = ConfigModify.typedFields(MAP, id);
        var keys = new ArrayList<>(fields.keySet());
        keys.removeIf(key -> key.startsWith("deathZones.")); // legacy, replaced by death zone blocks
        keys.sort(WeaponPatch::compareMapKeys);
        var rows = new ArrayList<Row>();
        for (String key : keys) {
            var field = fields.get(key);
            int dot = key.lastIndexOf('.');
            String parent = dot < 0 ? "" : key.substring(0, dot), leaf = key.substring(dot + 1);
            rows.add(new Row("map:" + key, MAP_LABELS.getOrDefault(leaf, leaf), mapGroup(parent), field.getValue(), number(text(field.getKey()))));
        }
        return rows;
    }
    /** Header of a map row group: its known name, or the nearest known parent's name and the rest of the path. */
    private static String mapGroup(String parent) {
        if (parent.isEmpty()) return "맵 기본 정보";
        for (String at = parent; ; ) {
            if (MAP_GROUPS.containsKey(at)) {
                if (at.equals(parent)) return MAP_GROUPS.get(at);
                var rest = new ArrayList<String>();
                for (String part : parent.substring(at.length() + 1).split("\\.")) rest.add(part.matches("\\d+") ? "#" + (Integer.parseInt(part) + 1) : part);
                return MAP_GROUPS.get(at) + " · " + String.join(" ", rest);
            }
            int dot = at.lastIndexOf('.');
            if (dot < 0) return parent;
            at = at.substring(0, dot);
        }
    }
    private static int mapGroupRank(String parent) {
        var order = new ArrayList<>(MAP_GROUPS.keySet());
        for (String at = parent; ; ) {
            int index = order.indexOf(at);
            if (index >= 0) return index * 2 + (at.equals(parent) ? 0 : 1);
            int dot = at.lastIndexOf('.');
            if (dot < 0) return 1000;
            at = at.substring(0, dot);
        }
    }
    /** Top-level fields first, then groups in display order; numbered list items in number order; x/y/z before yaw/pitch. */
    private static int compareMapKeys(String a, String b) {
        int da = a.lastIndexOf('.'), db = b.lastIndexOf('.');
        String pa = da < 0 ? "" : a.substring(0, da), pb = db < 0 ? "" : b.substring(0, db);
        String la = a.substring(da + 1), lb = b.substring(db + 1);
        if (pa.isEmpty() != pb.isEmpty()) return pa.isEmpty() ? -1 : 1;
        if (pa.isEmpty()) {
            int ra = MAP_TOP.indexOf(la), rb = MAP_TOP.indexOf(lb);
            ra = ra < 0 ? MAP_TOP.size() : ra; rb = rb < 0 ? MAP_TOP.size() : rb;
            return ra != rb ? Integer.compare(ra, rb) : la.compareTo(lb);
        }
        if (!pa.equals(pb)) {
            int ga = mapGroupRank(pa), gb = mapGroupRank(pb);
            if (ga != gb) return Integer.compare(ga, gb);
            String[] sa = pa.split("\\."), sb = pb.split("\\.");
            for (int i = 0; i < Math.min(sa.length, sb.length); i++) {
                if (sa[i].equals(sb[i])) continue;
                if (sa[i].matches("\\d+") && sb[i].matches("\\d+")) return Integer.compare(Integer.parseInt(sa[i]), Integer.parseInt(sb[i]));
                return sa[i].compareTo(sb[i]);
            }
            return Integer.compare(sa.length, sb.length);
        }
        int ra = MAP_LEAF_ORDER.indexOf(la), rb = MAP_LEAF_ORDER.indexOf(lb);
        ra = ra < 0 ? MAP_LEAF_ORDER.size() : ra; rb = rb < 0 ? MAP_LEAF_ORDER.size() : rb;
        return ra != rb ? Integer.compare(ra, rb) : la.compareTo(lb);
    }
    /** 맵 tab: map file fields (lobby only, like /gungang modify map); the edited maps are reloaded after saving. */
    private static String applyMap(ServerPlayer player, String id, Map<String, String> changes) throws Exception {
        if (!ConfigModify.exists(MAP, id)) throw new IllegalArgumentException("해당 맵이 없습니다: " + id);
        if (changes.isEmpty()) throw new IllegalArgumentException("변경한 항목이 없습니다.");
        if (changes.size() > 128) throw new IllegalArgumentException("항목이 너무 많습니다.");
        var fields = new LinkedHashMap<String, String>();
        for (var change : changes.entrySet()) {
            String key = change.getKey(), value = change.getValue() == null ? "" : change.getValue();
            if (!key.startsWith("map:") || value.length() > 1000) throw new IllegalArgumentException("알 수 없는 항목: " + key);
            fields.put(key.substring(4), value);
        }
        ConfigModify.apply(MAP, id, fields);
        LogUtils.getLogger().info("GunGang map patch by {}: {} {}", player.getGameProfile().getName(), id, changes);
        return "맵 설정 저장: " + id + " · " + fields.size() + "개 항목 · 맵을 다시 불러왔습니다.";
    }
    /** 전역 설정 tab: item effect settings such as health_regeneration (lobby only, like /gungang modify item). */
    private static String applyGeneral(ServerPlayer player, String id, Map<String, String> changes) throws Exception {
        if (!GENERAL_SETTINGS.containsKey(id) && !BLOCK_SETTINGS.containsKey(id)) throw new IllegalArgumentException("해당 설정이 없습니다: " + id);
        if (changes.isEmpty()) throw new IllegalArgumentException("변경한 항목이 없습니다.");
        var item = new LinkedHashMap<String, String>();
        for (var change : changes.entrySet()) {
            String key = change.getKey(), value = change.getValue() == null ? "" : change.getValue();
            if (!key.startsWith("item:") || value.length() > 200) throw new IllegalArgumentException("알 수 없는 항목: " + key);
            item.put(key.substring(5), value);
        }
        ConfigModify.apply(generalKind(id), id, item);
        LogUtils.getLogger().info("GunGang general setting patch by {}: {} {}", player.getGameProfile().getName(), id, changes);
        return "전역 설정 저장: " + generalName(id) + " · " + item.size() + "개 항목";
    }
    /** The weapon's TaCZ weight; a data file without the field weighs 0 kg, as TaCZ reads it. */
    private static Double weight(Loadouts.Weapon weapon) {
        String gun = gunId(weapon);
        if (gun.isEmpty()) return null;
        try {
            var value = TaczGunFile.find(gun).values().get("weight");
            return value == null || !value.number() ? 0d : Double.parseDouble(value.text());
        } catch (Exception missing) { return null; }
    }
    /** TaCZ's speed loss per kg (server config WeightSpeedMultiplier, default 0.015; negative disables it). */
    static double weightMultiplier() {
        try {
            var config = Class.forName("com.tacz.guns.config.sync.SyncConfig").getField("WEIGHT_SPEED_MULTIPLIER").get(null);
            double value = ((net.minecraftforge.common.ForgeConfigSpec.DoubleValue) config).get();
            return value > 0 ? value : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return 0.015; }
    }
    private static String number(String text) {
        return text.matches("-?[0-9]+\\.0") ? text.substring(0, text.length() - 2) : text;
    }

    /** Validates everything first, then saves GunGang fields and the TaCZ file; returns the status line. */
    private static String apply(ServerPlayer player, String id, Map<String, String> changes) throws Exception {
        if (changes.isEmpty()) throw new IllegalArgumentException("변경한 항목이 없습니다.");
        if (changes.size() > 128) throw new IllegalArgumentException("항목이 너무 많습니다.");
        var weapon = weapon(Loadouts.load().primary(), id).orElseThrow(() -> new IllegalArgumentException("해당 무기가 없습니다: " + id));
        var gear = new LinkedHashMap<String, String>();
        var item = new LinkedHashMap<String, String>();
        var tacz = new LinkedHashMap<String, String>();
        var melee = new LinkedHashMap<String, String>();
        String falloff = null;
        for (var change : changes.entrySet()) {
            String key = change.getKey(), value = change.getValue() == null ? "" : change.getValue();
            boolean multiline = key.startsWith("gg:") && MULTILINE.contains(key.substring(3));
            if (value.length() > (key.equals(FALLOFF) || multiline ? 1000 : 200)) throw new IllegalArgumentException("값이 너무 깁니다: " + key);
            if (key.startsWith("gg:")) gear.put(key.substring(3), multiline ? unescapeLines(value) : value);
            else if (key.startsWith("item:")) item.put(key.substring(5), value);
            else if (key.equals(FALLOFF)) falloff = value;
            else if (key.startsWith("tacz:")) tacz.put(key.substring(5), value);
            else if (key.startsWith("melee:")) melee.put(key.substring(6), value);
            else throw new IllegalArgumentException("알 수 없는 항목: " + key);
        }
        for (String field : gear.keySet())
            if (!ConfigModify.weaponFields(id).containsKey(field)) throw new IllegalArgumentException("수정할 수 없는 항목: " + field);
        String setting = itemSetting(weapon);
        if (!item.isEmpty() && setting == null) throw new IllegalArgumentException("이 무기에는 아이템 효과 설정이 없습니다.");
        if (!item.isEmpty() && !ConfigModify.attackSpeedOnly("item", item)) LobbyManager.requireMapEditing();
        TaczGunFile data = null;
        String patched = null;
        if (!tacz.isEmpty() || falloff != null) {
            if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) throw new IllegalStateException("서버에 TaCZ가 설치되어 있지 않습니다.");
            data = TaczGunFile.find(gunId(weapon));
            patched = tacz.isEmpty() ? data.source() : data.patched(tacz); // throws before anything is saved
            if (falloff != null) patched = withFalloff(data, patched, falloff);
            else patched = followBase(data, patched);
        }
        TaczGunFile meleeData = null;
        String meleePatched = null;
        if (!melee.isEmpty()) {
            meleeData = TaczGunFile.findMelee(meleeId(weapon));
            meleePatched = meleeData.patched(melee); // throws before anything is saved
        }
        var done = new ArrayList<String>();
        if (!gear.isEmpty()) {
            ConfigModify.apply("weapon", id, gear);
            done.add("장비 " + gear.size() + "개");
        }
        if (!item.isEmpty()) {
            ConfigModify.apply("item", setting, item);
            done.add("아이템 효과 " + item.size() + "개");
        }
        if (data != null) {
            writeTacz(player, data, patched);
            done.add("TaCZ " + tacz.size() + "개" + (falloff != null ? " · 거리별 피해 자동 채움" : ""));
        }
        if (meleeData != null) {
            writeTacz(player, meleeData, meleePatched);
            done.add("근접 " + melee.size() + "개");
        }
        LogUtils.getLogger().info("GunGang weapon patch by {}: {} {}", player.getGameProfile().getName(), id, changes);
        String summary = "실시간 패치 완료: " + weapon.name() + " · " + String.join(", ", done);
        if (data != null || meleeData != null) summary += " · 총기팩을 다시 읽어 접속자에게 동기화했습니다";
        return summary + ".";
    }
    /** Change key carrying a {@link DamageFalloff} as JSON: regenerates the gun's damage_adjust list. */
    public static final String FALLOFF = "falloff";
    /** Applies a falloff curve on top of the other TaCZ edits, using the (possibly just changed) base damage. */
    private static String withFalloff(TaczGunFile data, String patched, String json) {
        DamageFalloff curve;
        try { curve = ServerFiles.GSON.fromJson(json, DamageFalloff.class); }
        catch (RuntimeException malformed) { throw new IllegalArgumentException("거리별 피해 설정을 읽을 수 없습니다."); }
        if (curve == null) throw new IllegalArgumentException("거리별 피해 설정이 비어 있습니다.");
        var edited = TaczGunFile.parse(data.path(), patched);
        String base = edited.current("bullet.damage");
        if (base == null || !new TaczGunFile.Value("", base, 0, 0).number()) throw new IllegalArgumentException("기본 피해(bullet.damage)가 없는 총기입니다.");
        return edited.withFalloff(curve.bands(Double.parseDouble(base)));
    }
    /**
     * A gun whose damage_adjust list leaves every distance at the base damage has falloff turned off ("사용 안 함").
     * When an edit changes its base damage, the list is rewritten at the new damage so it stays off; TaCZ would
     * otherwise keep dealing the old damage at every distance.
     */
    private static String followBase(TaczGunFile data, String patched) {
        String before = data.current("bullet.damage");
        var bands = data.falloff();
        if (before == null || bands.isEmpty() || !new TaczGunFile.Value("", before, 0, 0).number()) return patched;
        if (!DamageFalloff.flat(bands, Double.parseDouble(before))) return patched;
        var edited = TaczGunFile.parse(data.path(), patched);
        String after = edited.current("bullet.damage");
        if (after == null || after.equals(before) || !new TaczGunFile.Value("", after, 0, 0).number()) return patched;
        return edited.withFalloff(DamageFalloff.off().bands(Double.parseDouble(after)));
    }
    /** Backs the original pack file up once, writes the patch, and has TaCZ re-read (and re-sync) its packs. */
    private static void writeTacz(ServerPlayer player, TaczGunFile data, String patched) throws Exception {
        Path relative = packs().relativize(data.path());
        Path backup = ServerFiles.root().resolve("backups/tacz").resolve(relative.toString()).toAbsolutePath().normalize();
        if (!Files.exists(backup)) { Files.createDirectories(backup.getParent()); Files.copy(data.path(), backup); }
        AreaEditor.atomicWrite(data.path(), patched);
        var server = player.server;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "tacz reload");
    }
    private WeaponPatch() { }
}
