# 암월의 대검 (40)

현재 모션: 일반 마인크래프트 검 휘두르기. 1인칭 ItemInHandRenderer의 기본 공격 변환과 3인칭 HumanoidModel의 기본 팔 공격을 사용한다. 슬레지해머 키프레임·별도 복귀/연결 모션은 사용하지 않는다. 1인칭은 사용자 참고 사진처럼 화면 오른쪽 위로 기울어진 검날 면을 보여주며, 3인칭은 정면을 향하는 장착 자세를 유지한다. 서버 공격 간격 8틱과 기존 피해 판정은 유지한다. 타수별 보정·속도 설정·모션 편집기를 제거하고 게임 자체의 검 휘두르기를 사용한다. Better Combat 전용 키프레임과 1인칭 양팔 렌더링은 제거했다.

- 아이템: `gungang:dark_moon`, 주무기 분류: 근접무기.
- 미지정 기본 능력치는 체력 100, 이동속도 100%로 설정했다.
- 최초 서버 로드 시 `config/gungang/server/weapons/40_dark-moon.json`을 등록한다. 기존 40번 정의는 덮어쓰지 않는다.
- 좌클릭 유지: 세 타 모두 기본 검 공격 모션. 공격 간격은 8틱(0.4초), 적월에서는 1.3배 빨라진다.
- 공격 범위는 높이×폭×전방 깊이로 해석했다. 1·2·3타의 근접 범위 피해와 범위 표시는 제거했다. 검기는 가로 4×세로 1×높이 1, 전진 10블록이며 1틱당 1블록을 이동한다.
- 확인된 상태 전환: **암월 남은 시간 30초 → 만월 / 만월 실제 경과 30초 → 적월**.
- 플레이어에 귀속된 상태여서 보조무기로 바꿔도 타이머와 피격·처치 보너스가 유지된다.
- 피해와 흡혈은 서버에서 처리한다. 보호막 피해는 흡혈 계산에서 제외하고, 체력 회복 후 남은 흡혈만 적월 보호막으로 전환한다.
- 검기마다 대상 집합을 보관하고, 동일 대상에 대한 시간 연장은 플레이어별 10틱 간격으로 제한한다.
- 만월강림은 시전자 중심 반경 10블록의 정육면체이며 피해 주체가 속한 플레이어를 기준으로 보조무기·설치물 경계도 확인한다. 실제 월드 시간을 변경하지 않는다.
- 사망/리스폰 처리, 로그아웃, 차원 이동 시 진행 중 공격·검기·그림자·영역을 정리한다.

## 모델과 모션

사용자가 제공한 `Dark_Moon_Pack.zip` 원본은 `models/dark_moon`에 보관한다. `.blend`의 메시와 내장 텍스처를 사용하며, 공격은 마인크래프트 기본 검 모션으로 표시한다.

검기 경로에 상태 색상 잔상을 3틱간 표시한다. 테두리는 암월 색상이다.

변환: Blender에서 `scripts/import_dark_moon_model.py` 실행. 사용자 파일에 포함된 스크립트는 실행하지 않으며 Blender 자동 실행을 끈다. 약 9,878개 삼각형의 OBJ와 512×2048 텍스처, 상태별 재질을 출력한다. 모드에 Blender 실행 파일을 포함하지 않는다.

## 조작

T는 암월 진입, 우클릭은 현재 상태 기술, 좌클릭은 연속 베기다. 머리 위 달 아이콘과 보조 HUD로 상태·시간을 표시한다. 그림자와 검기는 서버 신호로 표시되며 벽 충돌·사망 시 종료 신호를 보낸다.





검기는 발사 시점의 눈 위치에서 정규화된 시선 방향(상하 조준 포함)으로 10블록 이동한다. 추가 검기는 최초 발사의 방향을 유지하며 일반 상태의 진행 경로의 벽에서 소멸하며 만월강림 중에는 관통한다.

기본 공격 애니메이션을 사용하기 위해 DarkMoonItem.onEntitySwing은 false를 반환한다. 좌클릭 입력과 피해는 기존 서버 로직이 처리하고, 승인된 공격의 LivingEntity.swing 패킷은 소유자와 주변 플레이어에게 정상 전달된다.

## 현재 검기·범위 표시

- 검기는 가로 4×세로 1×높이 1이며 시선 방향으로 10블록 이동한다. 눈높이에서 발사한다. 진행 경로의 벽에서 소멸하며 만월강림 중에는 관통한다.
- 모든 타수는 기본 검 휘두르기를 사용한다. 좌우 전용 베기/손잡이 회전/상단베기 모션은 사용하지 않는다. 근접 범위 피해는 없으며, 1·2타는 시선상 3블록 내 가장 가까운 적 1명에게 22 피해를 준다. 블록과 다른 생명체 뒤의 적은 맞히지 않는다. 검기 피해는 유지한다.
- 다음 타수가 3타일 때 검 메시 자체에 현재 검기 색상의 발광 오버레이가 표시된다. 3타 발동, 사망/상태 초기화 시 해제한다. 1인칭과 3인칭 모두 적용한다.


## 관리자 상태 고정 명령어

- `/gungang moon lock 무|암월|만월|적월 [대상]`: 해당 상태로 변경하고 고정한다. 영문 none/dark/full/blood도 사용 가능하다.
- `/gungang moon unlock [대상]`: 현재 상태와 남은 시간을 유지하고 자연 감소·전환을 재개한다.
- 대상 생략 시 자신에게 적용한다. 관리자 권한 2가 필요하다.
- 고정 중에는 시간 감소·증가·자동 진화와 T키 상태 변경이 멈춘다. 적월의 비워내기는 고정을 해제한 후 사용할 수 있다. 그 외 기술의 지속시간과 쿨타임은 정상 동작한다.
- 상태 지정 시 기존 공격·검기·그림자·영역·보호막을 정리한다. 사망·리스폰·로그아웃 등 기존 초기화 시 고정도 해제된다.

## 검기 발사 규칙

허공을 포함한 승인된 좌클릭 공격에서 즉시 발사한다. 무 상태의 공격 횟수는 쉬는 동안에도 유지된다.
- 무: 두 번 공격 후 다음(세 번째) 공격에 검기 1개, 피해 33.
- 암월: 매 공격 검기 1개, 피해 33. 그림자 기술의 추가 검기는 유지한다.
- 만월: 매 공격 2개, 피해 33 / 16.5, 2틱 간격.
- 적월: 매 공격 3개, 피해 33 / 16.5 / 3.3, 2틱 간격.
검기의 적 피해 영역은 가로 4×세로 1×높이 1이며, 블록 충돌은 중심 진행 경로로 판정하여 주변 바닥에 닿아 즉시 소멸하는 것을 방지한다. 일반 상태에서는 진행 경로의 벽·반블록에 닿으면 그 지점에서 소멸한다. 아래쪽 지형은 검사하지 않는다. 만월강림 활성 중에는 모든 벽을 관통하며 기존 관통 후 피해 65% 규칙은 유지한다.

## 현재 초승달 검기 외형

기존 겹친 판 모양 검기를 제거하고 가로 4×세로 1×높이 1블록의 끝이 뾰족한 초승달형 검기로 교체했다. 이는 엘든링 암월의 대검의 달빛 검기를 참고하여 마인크래프트용으로 조정한 크기다. 상태색 및 보이드 블랙 테두리, 3틱 잔상을 유지한다. 피해 판정 외곽 크기도 같은 값으로 조정하고 눈높이에서 발사한다. 피해량·발사 횟수·거리·지형 관통은 그대로다.

검기 축은 가로=좌우, 세로=진행 방향, 높이=상하이며 크기는 4×1×1블록이다. 뒤집혀 있던 상하 기저를 수정했다. 단색 테두리 띠와 겹친 평면 대신 앞뒤 곡면이 가장자리에서 만나는 형태로 만들고, 암월색 테두리에서 상태별 본체색으로 정점 색상을 보간한다. 잔상에도 같은 그라데이션을 적용한다.

## 상태 아이콘 및 효과음

직접 제작한 32×32 픽셀 도형 아이콘을 머리 위에 카메라 방향으로 표시한다. 무는 빈 고리와 중심 마름모, 암월은 보랏빛 초승달, 만월은 분화구가 있는 푸른 보름달, 적월은 균열이 갈라진 붉은 달이다. 색과 실루엣으로 구별하며 행별 도형을 미리 합쳐 렌더링 비용을 줄인다.

검기가 나가는 공격에만 새 합성 효과음을 재생한다. 0.85초 모노 OGG 3종을 무작위 선택하며 추가 검기마다 소리를 겹치지 않는다. 무 상태 1·2타의 일반 휘두르기 소리는 유지한다. `scripts/make_dark_moon_sound.py`로 제작했으며 외부 게임 녹음이나 샘플을 사용하지 않는다.

## 공격형 오브젝트 상호작용

기본 공격은 3블록 내 조준한 균열 벽·유리·널빤지·가스통·불발탄 등 기존 기믹을 타격한다(1·2타 22, 3타 33). 앞에 생명체가 있으면 뒤의 오브젝트를 동시에 때리지 않는다. 검기는 실제 피해 범위와 겹친 기믹에 검기 피해를 주며, 검기 하나당 각 기믹은 한 번만 처리한다. 가스통의 상·하단은 하나로 취급한다. 일반 상태의 벽 차단과 만월강림 관통을 유지하며 일반 블록의 우클릭 기능을 자동 실행하지 않는다.

## 만월강림 영역 음악 (음원 연결 대기)

`assets/gungang/sounds/nameless_song.ogg` 음원이 필요하다. 영역 안에 있는 각 클라이언트에서 음악을 한 개씩 반복 재생하며, 영역 밖 이동·영역 종료·사망·접속 종료·차원 변경 시 중단한다. 겹친 영역에서는 마지막 영역을 벗어날 때까지 재생한다. 모드 소리 설정의 만월강림 음악 볼륨(0~100%, 기본 50%)을 재생 중에도 반영한다. 기본 게임 음악 및 전체 음량 설정도 적용된다. 음원이 없을 때는 재생을 시도하지 않는다.

## 첨부 Moon_Slash_Complete 적용 이후 현재 규칙

- 첨부 white/void/nebula/crimson Blockbench 메시·UV·PNG와 OGG를 상태별로 적용한다. 기존 절차형 검기와 경로 잔상은 제거한다.
- 모델 및 피해 판정 크기: 가로(좌우) 2.5 × 세로(진행 방향) 1.5 × 높이 0.2블록. 검기 후미가 벽 또는 사거리 10블록 끝에 도달할 때 제거한다. 만월강림의 벽 관통은 유지한다.
- 만월 추가 검기는 공격 10틱 뒤, 적월 추가 검기는 10틱·20틱 뒤에 발사한다. 그림자는 공격 10틱 뒤 발사한다. 기존 피해 33/16.5/3.3, 그림자 9.9 유지.
- 검기마다 최초 유효 체력 피해에만 유지시간 +1초. 만월의 추가 검기는 명중·처치 시간 증가 표식을 남기지 않는다. 같은 검기의 다중 대상 명중으로 시간을 중복 획득하지 않는다.
- 만월은 경과시간이 아니라 남은 시간 100초에 도달하면 적월이 된다. 적월 시작 시 남은 시간은 30초다.
- 검 자체는 원래 재질을 유지하며, 상태색의 부드러운 안개를 검 주변에 표시한다.
- 근접 사거리는 2.5블록이다. 이 무기의 기본 공격·검기는 피해 처리 전후 기본 피격 무적시간을 제거한다.
- Nameless Song 음원은 이번 첨부 폴더에도 없으므로 영역 음악은 음원 연결 대기 상태다.

검기는 최초 1블록 이동 중 모델을 렌더링하지 않는다. 서버 피해 판정은 유지한다. 첨부된 상태별 OGG는 검기가 실제 생성되는 시점마다 재생하며, 10틱 뒤 추가 검기와 그림자 검기도 포함한다. 기존 합성 효과음 이벤트도 첨부 white 음원으로 연결한다.

## Blockbench 전용 모션 적용

3인칭은 Dark_Moon_TwoHand_Combo_v11.bbmodel, 1인칭은 Dark_Moon_FirstPerson_v3.bbmodel을 사용한다. scripts/export_dark_moon_motion.py로 계층과 키프레임을 실행용 위치/회전 트랙으로 내보낸다. DarkMoonMotion이 서버의 공격 단계·시작 시간·속도에 맞춰 두 시점의 대기 및 1/2/3타를 재생하며 기본 팔/아이템 렌더링을 대체한다. 플레이어 스킨, 왼손 설정, 리소스 재로딩, 3틱 잔상을 지원한다.

타격과 검기 생성 시점은 일반 상태에서 공격 시작 후 1/2타 6틱, 3타 10틱이다. 다음 공격은 각각 9틱/12틱 뒤부터 가능하다. 적월은 1.3배 속도를 적용한다. 마지막 공격 시작에서 1초가 지나면 콤보는 1타로 초기화되며 무기를 바꾸면 예약 타격을 취소한다.

scripts/check_dark_moon_motion.py는 모든 프레임의 양손 그립, 팔 길이, 콤보 연결, 마지막 0.3초 유지 구간을 확인한다. 게임 화면에서의 최종 시야 확인은 별도로 필요하다.

### u603 모션 연결 보정

- 모델 공간 Y축 반전은 yaw 부호를 뒤집지 않으므로 상체 yaw를 팔/검과 같은 방향으로 수정했다. 왼손 반전만 별도로 반영한다.
- 공격 간격을 전체 모션 길이(1/2타 0.75초, 3타 0.9초)로 맞추며 적월 속도 보정 후 틱 수를 올림하여 모션이 잘리지 않게 한다.
- 다음 공격이 복귀 보간 중 시작하면 해당 중간 자세에서 이어진다. 이전처럼 대기 자세를 시작점으로 강제 선택하지 않는다.
- 애니메이션 검 안개를 공용 렌더 버퍼로 합쳐 개별 flush를 없앴다. 잔상의 포즈 샘플링은 구간 끝점을 재사용해 프레임당 24회에서 7회로 줄였다. 화면 프레임 사이 위치 보간과 quaternion 회전 보간을 유지한다.
- DarkMoonMotionTimingTest는 두 시점의 실제 JSON 길이와 일반/적월 공격 간격, 복귀 구간 연결 조건을 검증한다. 실제 게임 FPS 측정은 수행하지 않았다.

### u604 오른팔 팔꿈치 보정

3타 준비 후반부터 오른팔의 완전 신전을 완화하고 팔꿈치 굽힘 방향을 아래로 조정했다. 1·3인칭 모두 타격 구간에서 기존보다 팔꿈치가 모델 좌표 약 1.1픽셀 낮아진다. 두 손의 손잡이 접촉과 팔 길이는 유지하며 1/2타·대기는 변경하지 않았다. 원본은 Dark_Moon_TwoHand_Combo_v12.bbmodel 및 Dark_Moon_FirstPerson_v4.bbmodel이다.

### u605 모션 시계·검 테두리·연속 베기 판정

모션은 새 공격 수신 시 시점을 잡고 렌더 프레임의 단조 시간으로 진행한다. 동일 공격의 상태 동기화나 월드 시간 보정으로 팔/검 시간을 반복 재설정하지 않는다. 일시정지 시에는 멈추며 화면 위치·회전 보간은 유지한다.

검 안개 호출을 제거하고 원본 검날 윤곽을 따라 얇은 상태색 테두리를 그린다. 기존 3틱 공격 잔상은 유지한다.

근접 판정을 단일 시점 조준선에서 매 틱 검날 경로 검사로 변경했다. 실행용 3인칭 무기 트랙을 서버에서도 사용하고 틱 사이 경로를 0.01초 간격으로 검사한다. 공격 모션 동안 들어온 적을 인원 제한 없이 공격당 대상별 한 번 타격한다. 1/2타는 22, 3타 근접은 33이다. 아군 제외, 2.5블록 근접 사거리 주변 0.18블록 검날 두께 여유, 벽 차단 및 기믹 상호작용을 유지한다. 검기는 원래 시점에 한 번만 생성한다.

피해 전 기본 invulnerableTime을 0으로 만들고 성공 후에도 0으로 유지한다. 공격당 중복 타격 방지와 마인크래프트 피격 무적시간은 별도 처리다. DarkMoonSweepTest 및 DarkMoonMotionTimingTest 5개 검증 통과. 실제 게임 FPS/체감 확인은 수행하지 않았다.

## 2026-12-02: reach, echoes and Full Moon domain
- First and second swings extend the blade hit segment by 1.2 blocks (reach limit 2.5 -> 3.7, plus existing contact tolerance). Their swept segments remain active until the attack clip ends; each target is still damaged at most once per attack. Third swing reach is unchanged.
- Full/Blood extra waves emit at +5/+10 ticks after the primary wave; the Dark shadow follows at +5 ticks. Wave trailing edge expires at 15 blocks on server and client.
- Full -> Blood uses remaining duration >= 2000 ticks (100 seconds), checked both on extensions and before natural decay. It is not an elapsed-time transition. Fixed-state commands remain fixed.
- Domain time override covers all rendering passes, including shader time reads, but is disabled during ticking so artificial midnight cannot overwrite the actual world clock. Existing one-second sky restoration remains.
- Domain cross-boundary damage is checked at both attack and hurt events. Wall penetration is restricted to the active domain; the existing single 65% multiplier is preserved.
- Legacy descriptions migrate to current reach and 5-tick intervals without repeatedly adding the shadow-delay prefix.
- Targeted unit tests cover reach extension, three swing tracks, timing and idempotent description migration. Actual in-game rendering and shader compatibility still need playtesting.

## 2026-12-02: editable Dark Moon values and replacement sounds
- `/gungang modify ui 40` exposes 24 combat settings via `item/dark_moon.json`; base movement speed remains the existing weapon `movementSpeed` row. Item settings use the existing lobby-only save/reload workflow.
- Separate first/second/third melee damage, horizontal/third reach, primary/first-extra/second-extra wave damage, wave range and speed (blocks/second), duration gained per wave, echo interval and shadow delay (ticks).
- Dark starting duration, Full/Blood remaining-duration thresholds, Blood duration; Full/Blood movement bonuses, Blood incoming damage/attack speed/lifesteal/shield cap, Empty guard waiting duration.
- Wave speed/range are captured at emission and sent to clients; quarter-block collision substeps prevent fast waves skipping walls. Extension eligibility is explicit, independent of editable damage values.
- Replaced state OGG assets with supplied Wuxia_Slash_Sounds (13): white -> None, void -> Dark, nebula -> Full, crimson -> Blood. Verified mono Vorbis and byte-for-byte equality with supplied OGG files.
- Existing base values are preserved until edited. Validation rejects invalid ranges, zero speed/delay and reversed state thresholds.

- Wave speed default changed to 45 blocks/second (15-block travel: 1/3 second). Existing 20 or 75 defaults migrate once; later modify edits remain configurable.

- Removed universal first-block wave hiding. Third-person and other observers see waves from emission. First-person rendering alone omits a wave while its oriented bounds intersect a 0.5-block camera clearance; damage, range, textures and opacity are unchanged.

- Wave visuals now use the pause-aware monotonic render clock instead of synchronized game time, avoiding time-packet jumps. Speed remains 45 blocks/second. Mesh dimensions/UVs are cached at load; vertex rendering no longer creates intermediate Vec3 objects. Repeated stationary blade segments are deduplicated without removing the retained sweep.

- Jump hit correction: melee and wave combat bounds now allow 1.1 blocks vertically without expanding horizontal reach or changing the visible wave. Melee visibility/reach checks clamp the contact back onto the real victim bounds so the tolerance cannot create a line of sight through walls. Added airborne-attacker/target and outside-range regression checks.

- Added baseAttackSpeedPercent (25..300, default 100) to modify UI attack-speed group. Base rate multiplies the Blood state speed bonus and drives both client animation and server contact/emission/cooldown timing. This field alone can be saved live. Slow attack clips retain a usable combo window beyond their longer cooldown. Existing configs inherit 100%.

- Dark Moon melee and all wave damage now run inside CombatRules.quietly: cancels vanilla knockback and prevents the deferred knockback repair from queuing a replacement push. Existing damage, immunity bypass, and unrelated attacks retain their behavior.
