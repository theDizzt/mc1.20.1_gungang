package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.LivingEntity;
import static dev.gungang.acoustics.server.BaseDefenseFacility.Kind;

public final class BaseDefenseFacilities {
    private record Kit(Kind kind,float health){}
    private final BaseDefenseMatch match;
    private final ServerLevel level;
    private final BaseDefenseConfig config;
    private final Map<UUID,List<Kit>> kits=new HashMap<>();
    private final Map<UUID,Long> supplied=new HashMap<>();
    private final Map<UUID,Long> repaired=new HashMap<>();
    private final Set<BaseDefenseFacility> placed=new LinkedHashSet<>();
    BaseDefenseFacilities(BaseDefenseMatch match,ServerLevel level,BaseDefenseConfig config){this.match=match;this.level=level;this.config=config;}
    public boolean owns(BaseDefenseFacility facility){return placed.contains(facility);}
    public int stock(UUID owner,Kind kind){return (int)kits.getOrDefault(owner,List.of()).stream().filter(k->k.kind()==kind).count();}
    public boolean room(UUID owner){return kits.getOrDefault(owner,List.of()).size()+placed.stream().filter(e->e.isAlive()&&!e.isRemoved()&&owner.equals(e.owner())).count()<config.facilitiesPerPlayer;}
    public int price(Kind kind){return switch(kind){case WALL->config.wallPrice;case TURRET->config.turretPrice;case SUPPLY->config.supplyPrice;};}
    public int unlock(Kind kind){return switch(kind){case WALL->config.wallUnlock;case TURRET->config.turretUnlock;case SUPPLY->config.supplyUnlock;};}
    private int health(Kind kind){return switch(kind){case WALL->config.wallHealth;case TURRET->config.turretHealth;case SUPPLY->config.supplyHealth;};}
    public void buy(ServerPlayer p,Kind kind){
        if(!room(p.getUUID()))throw new IllegalArgumentException("보유 키트와 설치 시설은 개인당 "+config.facilitiesPerPlayer+"개까지입니다.");
        kits.computeIfAbsent(p.getUUID(),id->new ArrayList<>()).add(new Kit(kind,health(kind)));
        syncKits(p);
    }
    /**
     * The supply station kit in the inventory mirrors the kits the player holds: one kit item while at least one
     * supply station is unplaced (right-click a floor with it to set one up), none otherwise.
     */
    public void syncKits(ServerPlayer p){
        boolean has=kits.getOrDefault(p.getUUID(),List.of()).stream().anyMatch(k->k.kind()==Kind.SUPPLY);
        var item=GadgetItems.SUPPLY_KIT.get();var inventory=p.getInventory();boolean present=false;
        for(int i=0;i<inventory.getContainerSize();i++){
            var stack=inventory.getItem(i);if(!stack.is(item))continue;
            if(has&&!present)present=true;else inventory.setItem(i,net.minecraft.world.item.ItemStack.EMPTY);
        }
        if(has&&!present)inventory.add(new net.minecraft.world.item.ItemStack(item));
        p.inventoryMenu.broadcastChanges();
    }
    public static AABB bounds(net.minecraft.world.level.Level level,BlockPos pos,Kind kind){double y=PlacementSurface.height(level,pos);return new AABB(pos.getX(),y,pos.getZ(),pos.getX()+1,y+(kind==Kind.WALL?2:1.25),pos.getZ()+1);}
    public void place(ServerPlayer p,Kind kind){
        require(p);var inventory=kits.getOrDefault(p.getUUID(),List.of());var kit=inventory.stream().filter(k->k.kind()==kind).findFirst().orElseThrow(()->new IllegalArgumentException("먼저 상점에서 시설 키트를 구매하세요."));
        placed.removeIf(e->{if(!e.isRemoved()&&e.isAlive())return false;match.count(e.owner(),"facilityLosses",1);return true;});
        if(placed.size()>=config.maxFacilities)throw new IllegalArgumentException("전체 설치 한도 "+config.maxFacilities+"개에 도달했습니다.");
        var pos=GadgetManager.target(p,6);if(pos==null)throw new IllegalArgumentException("6블록 이내의 바닥 윗면을 바라보세요.");
        var box=bounds(level,pos,kind);var center=box.getCenter();
        if(center.distanceToSqr(match.basePosition())>config.buildRadius*config.buildRadius||match.protectedPlacement(center))throw new IllegalArgumentException("기지 건설 반경 안에서 스폰 지점과 기지 중심을 피해 배치하세요.");
        if(!level.hasChunkAt(pos)||!level.getWorldBorder().isWithinBounds(box)||box.minY<level.getMinBuildHeight()||box.maxY>level.getMaxBuildHeight()
                ||!PlacementSurface.supports(level,pos,box.minY)||!level.noCollision(box.deflate(1e-5))||!level.getEntities((net.minecraft.world.entity.Entity)null,box,e->!e.isSpectator()).isEmpty())throw new IllegalArgumentException("바닥이 평평하고 시설과 사람이 없는 공간에 배치하세요.");
        for(var cell:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX-.001,box.maxY-.001,box.maxZ-.001)))
            if(!level.getFluidState(cell).isEmpty()||SafeZones.contains(level,cell.getX()+.5,cell.getY()+.5,cell.getZ()+.5))throw new IllegalArgumentException("물이나 비무장 지대에는 배치할 수 없습니다.");
        var entity=BaseDefenseFacility.TYPE.get().create(level);if(entity==null)throw new IllegalArgumentException("시설 생성에 실패했습니다.");
        entity.setup(kind,p.getUUID(),health(kind),kit.health());entity.moveTo(pos.getX()+.5,box.minY,pos.getZ()+.5,p.getYRot(),0);
        entity.setCustomName(Component.literal(kind.label));entity.setCustomNameVisible(true);placed.add(entity);
        if(!level.addFreshEntity(entity)){placed.remove(entity);entity.discard();throw new IllegalArgumentException("시설을 배치하지 못했습니다.");}
        inventory.remove(kit);match.count(p.getUUID(),"placements",1);syncKits(p);p.displayClientMessage(Component.literal(kind.label+" 설치 완료 · 웅크리고 우클릭하면 회수"),true);
    }
    private void require(ServerPlayer p){if(!match.participant(p)||!p.isAlive()||p.isSpectator()||p.serverLevel()!=level||SafeZones.contains(p))throw new IllegalArgumentException("기지방어 전투 참가자만 사용할 수 있습니다.");}
    public void interact(ServerPlayer p,BaseDefenseFacility facility){
        require(p);
        if(!owns(facility)||!facility.isAlive()||facility.isRemoved()||p.distanceToSqr(facility)>25||!p.hasLineOfSight(facility))throw new IllegalArgumentException("시설 가까이에서 사용하세요.");
        if(facility.module()){supply(p,facility.owner());return;}
        if(p.isShiftKeyDown()){
            if(!p.getUUID().equals(facility.owner()))throw new IllegalArgumentException("설치자만 시설을 회수할 수 있습니다.");
            kits.computeIfAbsent(p.getUUID(),id->new ArrayList<>()).add(new Kit(facility.kind(),facility.getHealth()));placed.remove(facility);facility.discard();match.count(p.getUUID(),"recoveries",1);
            syncKits(p);p.displayClientMessage(Component.literal(facility.kind().label+" 회수 완료 · 키트를 들고 바닥을 우클릭하면 다시 설치"),true);return;
        }
        if(facility.kind()!=Kind.SUPPLY){p.displayClientMessage(Component.literal(facility.kind().label+" · 내구도 "+(int)facility.getHealth()+"/"+(int)facility.getMaxHealth()+" · 설치자: 웅크리고 우클릭하여 회수"),true);return;}
        supply(p,facility.owner());
    }
    /** One resupply (bought primary ammunition and +25 health), once per player per supplyCooldownSeconds. */
    public void supply(ServerPlayer p,java.util.UUID station){
        require(p);
        long now=level.getGameTime(),ready=supplied.getOrDefault(p.getUUID(),0L);
        if(now<ready)throw new IllegalArgumentException("보급 대기 "+((ready-now+19)/20)+"초");
        match.resupply(p,station);match.count(p.getUUID(),"resupplies",1);supplied.put(p.getUUID(),now+config.supplyCooldownSeconds*20L);
        p.displayClientMessage(Component.literal("보급 완료 · 구매한 주무기 탄약 보충 및 체력 +25"),true);
    }
    public List<BaseDefenseFacility> entities(){return placed.stream().filter(e->e.isAlive()&&!e.isRemoved()).toList();}
    public void repair(ServerPlayer p){
        require(p);long now=level.getGameTime();if(now<repaired.getOrDefault(p.getUUID(),0L))throw new IllegalArgumentException("시설 수리는 1초마다 사용할 수 있습니다.");
        var from=p.getEyePosition();var to=from.add(p.getLookAngle().scale(5));
        var target=entities().stream().filter(e->e.getBoundingBox().clip(from,to).isPresent()&&p.hasLineOfSight(e)).min(Comparator.comparingDouble(p::distanceToSqr)).orElseThrow(()->new IllegalArgumentException("5블록 이내의 아군 시설을 바라보세요."));
        double amount=Math.min(config.facilityRepairAmount,target.getMaxHealth()-target.getHealth());
        if(amount<=0)throw new IllegalArgumentException("시설 내구도가 가득 찼습니다.");
        match.spend(p,config.facilityRepairPrice,"시설 수리");target.heal((float)amount);repaired.put(p.getUUID(),now+20);match.repaired(p,amount);
        p.displayClientMessage(Component.literal("시설 내구도 +"+(int)amount+" · $"+config.facilityRepairPrice+" 사용"),true);
    }
    public LivingEntity target(BaseDefenseSoldier soldier){return entities().stream().filter(e->!e.module()&&soldier.distanceToSqr(e)<BaseDefenseSoldier.FACILITY_SIGHT*BaseDefenseSoldier.FACILITY_SIGHT&&soldier.hasLineOfSight(e)).min(Comparator.comparingDouble(soldier::distanceToSqr)).orElse(null);}
    public void tick(boolean fighting){
        placed.removeIf(e->{if(!e.isRemoved()&&e.isAlive())return false;match.count(e.owner(),"facilityLosses",1);return true;});
        for(var facility:List.copyOf(placed)){
            var pos=BlockPos.containing(facility.getX(),Math.ceil(facility.getY()-.0001),facility.getZ());
            if(!PlacementSurface.supports(level,pos,facility.getY())){facility.discard();placed.remove(facility);match.count(facility.owner(),"facilityLosses",1);continue;}
            if(fighting&&facility.kind()==Kind.TURRET&&level.getGameTime()%config.turretIntervalTicks==0)fire(facility);
        }
    }
    private void fire(BaseDefenseFacility turret){
        Vec3 from=turret.position().add(0,1.05,0);
        var owner=level.getServer().getPlayerList().getPlayer(turret.owner());
        var target=level.getEntitiesOfClass(BaseDefenseSoldier.class,turret.getBoundingBox().inflate(config.turretRange),e->e.isAlive()&&(!e.isInvisible()||e.hasGlowingTag()||owner!=null&&CombatGadgets.teamScanning(owner))&&turret.distanceToSqr(e)<=config.turretRange*config.turretRange)
                .stream().sorted(Comparator.comparingDouble(turret::distanceToSqr)).filter(e->{
                    var to=e.getBoundingBox().getCenter();if(level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,turret)).getType()!=HitResult.Type.MISS)return false;
                    var hit=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level,turret,from,to,new AABB(from,to).inflate(.1),other->other!=turret&&other.isPickable()&&!other.isSpectator());return hit!=null&&hit.getEntity()==e;
                }).findFirst().orElse(null);
        if(target==null)return;
        var key=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,new net.minecraft.resources.ResourceLocation("gungang","turret_bullet"));
        var source=new net.minecraft.world.damagesource.DamageSource(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(key),turret,owner==null?turret:owner);
        Turrets.bullet(target,source,config.turretDamage);
        Vec3 to=target.getBoundingBox().getCenter();for(int i=0;i<8;i++){var at=from.lerp(to,i/8.0);level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,at.x,at.y,at.z,1,0,0,0,0);}
        level.playSound(null,turret.blockPosition(),net.minecraft.sounds.SoundEvents.DISPENSER_LAUNCH,net.minecraft.sounds.SoundSource.BLOCKS,.5f,1.5f);
    }
    public void close(){for(var e:placed)e.discard();placed.clear();kits.clear();supplied.clear();repaired.clear();}
}
