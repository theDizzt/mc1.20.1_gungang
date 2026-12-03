package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Session-owned stock, independent of the single equipped secondary and inventory reissues. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class BaseDefenseSupplies {
    public record Product(String id,String name,int price,int maximum,int seconds){}
    public static final List<Product> PRODUCTS=List.of(
        new Product("60","방탄복",420,1,0),new Product("61","건설 블록",15,64,0),
        new Product("75","지휘 깃발",1080,1,75),new Product("78","제세동기",840,3,30),
        new Product("79","화살 분열 수류탄",120,8,5),new Product("81","화염병",60,16,5),
        new Product("84","수류탄",60,16,5),new Product("86","지뢰",80,8,5),
        new Product("90","터렛",840,1,120),new Product("91","회복약",60,5,20),
        new Product("92","생명 유지 장치",720,1,120),new Product("93","제트팩",720,1,20),
        new Product("94","방벽",40,8,20),new Product("95","아드레날린",60,5,20),
        new Product("74","헤르메스의 신발",720,1,0));
    /** Bought once and kept: uses are not counted down and the item keeps its own charges and recharge time. */
    private static final Set<String> PERMANENT=Set.of("74");
    public static Product product(String id){var base=PRODUCTS.stream().filter(x->x.id().equals(id)).findFirst().orElse(null);var match=MatchManager.baseDefense();if(base==null||match==null)return base;var override=match.config.supplies.get(id);return override==null?base:new Product(base.id(),base.name(),override.price,override.maximum,override.seconds);}
    private static final class Stock {
        final Map<String,Integer> count=new HashMap<>();
        final Map<String,Long> cooldown=new HashMap<>();
        String selected="";int fuel;float armor;
    }
    private final BaseDefenseMatch match;
    private final Map<UUID,Stock> stocks=new HashMap<>();
    private final Map<String,Loadouts.Weapon> weapons=new HashMap<>();
    private final Set<BaseDefenseFacility> blocks=new HashSet<>();
    public boolean owns(BaseDefenseFacility block){return blocks.contains(block);}
    /** Body armor and construction block durability, after AS 서비스 센터. */
    float armorMax(){return (float)(50*match.material());}
    private float blockMax(){return (float)Math.round(100*match.material());}
    void rescaleArmor(double ratio){for(var s:stocks.values())s.armor=(float)(s.armor*ratio);}
    public void placeBlock(ServerPlayer p,ItemStack stack){
        if(!ready(p,stack)||!match.participant(p)||!p.isAlive()||p.isSpectator())return;
        var hit=p.pick(6,1,false);var from=p.getEyePosition();var end=from.add(p.getLookAngle().scale(6));
        var entityHit=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(p.level(),p,from,end,new net.minecraft.world.phys.AABB(from,end).inflate(.1),e->e instanceof BaseDefenseFacility f&&f.construction()&&f.isAlive());
        net.minecraft.core.BlockPos pos;
        if(entityHit!=null&&(hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||from.distanceToSqr(entityHit.getLocation())<from.distanceToSqr(hit.getLocation()))){
            var block=entityHit.getEntity();var relative=entityHit.getLocation().subtract(block.getBoundingBox().getCenter());
            var face=net.minecraft.core.Direction.getNearest((float)relative.x,(float)relative.y,(float)relative.z);
            pos=block.blockPosition().relative(face);
        }else if(hit instanceof net.minecraft.world.phys.BlockHitResult b&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)pos=b.getBlockPos().relative(b.getDirection());
        else throw new IllegalArgumentException("6블록 이내의 블록 표면을 바라보세요.");
        var level=p.serverLevel();
        if(!placeable(level,pos,p))throw new IllegalArgumentException("송신탑·스폰·안전지대와 다른 개체를 피해 설치하세요.");
        if(placeFor(level,p.getUUID(),pos))SecondaryRuntime.commit(p,stack);
    }
    /** A construction block may go in cell {@code pos}: away from towers, spawns and safe zones, empty and dry. */
    boolean placeable(net.minecraft.server.level.ServerLevel level,net.minecraft.core.BlockPos pos,net.minecraft.world.entity.Entity placer){
        var box=new net.minecraft.world.phys.AABB(pos);
        return !(match.protectedPlacement(box.getCenter())||SafeZones.contains(level,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)||!level.getWorldBorder().isWithinBounds(box)||pos.getY()<level.getMinBuildHeight()||pos.getY()>=level.getMaxBuildHeight()||!level.noCollision(box.deflate(.001))||!level.getEntities(placer,box,e->!e.isSpectator()).isEmpty()||box.intersects(placer.getBoundingBox())||level.containsAnyLiquid(box));
    }
    /** Sets a construction block owned by {@code owner} (a player or a defending bot) in cell {@code pos}. */
    boolean placeFor(net.minecraft.server.level.ServerLevel level,UUID owner,net.minecraft.core.BlockPos pos){
        var entity=BaseDefenseFacility.TYPE.get().create(level);if(entity==null)return false;
        entity.construction(true);entity.setup(BaseDefenseFacility.Kind.WALL,owner,blockMax(),blockMax());
        entity.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        blocks.add(entity);if(!level.addFreshEntity(entity)){blocks.remove(entity);entity.discard();return false;}
        level.playSound(null,pos,net.minecraft.sounds.SoundEvents.STONE_PLACE,net.minecraft.sounds.SoundSource.BLOCKS,1,1);
        return true;
    }
    public void repairBlock(ServerPlayer p,BaseDefenseFacility block){
        if(!match.participant(p)||!p.isAlive()||p.isSpectator()||!owns(block)||p.distanceToSqr(block)>36||!p.hasLineOfSight(block))return;
        block.setHealth(block.getMaxHealth());p.displayClientMessage(Component.literal("건설 블록 수리 완료 · "+(int)block.getMaxHealth()+"/"+(int)block.getMaxHealth()+" · 무료"),true);
    }
    BaseDefenseSupplies(BaseDefenseMatch match,Loadouts catalog){
        this.match=match;
        for(var w:catalog.secondary())if(product(w.id())!=null)weapons.put(w.id(),w);
        weapons.put("61",new Loadouts.Weapon("61","{id:'gungang:defense_block',Count:1b}","건설 블록","체력 100 · 우클릭 설치 · 설치물 우클릭 무료 수리",null,"","기지방어",100d,100d,0d));
    }
    private Stock stock(UUID id){return stocks.computeIfAbsent(id,k->new Stock());}
    public int count(UUID id,String item){return stock(id).count.getOrDefault(item,0);}
    public float armor(UUID id){var s=stocks.get(id);return s==null?0:Math.max(0,s.armor);}
    public boolean selected(UUID id){return !stock(id).selected.isEmpty();}
    public boolean selected(UUID id,String item){return stock(id).selected.equals(item);}
    public void deselect(ServerPlayer p){stock(p.getUUID()).selected="";}
    public static BaseDefenseSupplies of(Player p){var m=MatchManager.baseDefense();return m!=null&&m.participant(p.getUUID())?m.supplies():null;}
    /** A defender's own (a player's or a defending bot's) device or block. */
    public static boolean active(UUID owner){var m=MatchManager.baseDefense();return m!=null&&(m.participant(owner)||m.botMember(owner));}
    Loadouts.Weapon weapon(String id){return weapons.get(id);}
    public void rows(ServerPlayer p,List<BaseDefenseShop.Row> rows,boolean near,long money){
        var s=stock(p.getUUID());
        rows.add(new BaseDefenseShop.Row("supply","default","기존 보조무기 장착","보급품을 내려놓고 구매한 일반 보조무기로 전환",0,1,1,s.selected.isEmpty(),false));
        for(var base:PRODUCTS){var item=product(base.id());
            int n=count(p.getUUID(),item.id());
            String detail="보유 "+n+"/"+item.maximum()+" · 대기 "+item.seconds()+"초";
            if(item.id().equals("60"))detail+=" · 임시 체력 "+(int)s.armor+"/"+(int)armorMax()+" · 웨이브 종료 자동 수리";
            if(item.id().equals("61"))detail+=" · 내구도 "+(int)blockMax()+" · 우클릭 무료 수리";
            if(item.id().equals("93"))detail+=" · 연료 "+s.fuel+"/8";
            int price=match.discounted(item.price());
            rows.add(new BaseDefenseShop.Row("supply",item.id(),item.name()+" ["+item.id()+"]",detail,price,1,n,selected(p.getUUID(),item.id()),near&&n<item.maximum()&&money>=price&&(item.id().equals("60")||weapons.containsKey(item.id()))));
        }
        int fuelPrice=match.discounted(40);
        if(count(p.getUUID(),"93")>0)rows.add(new BaseDefenseShop.Row("ammo","jet_fuel","제트팩 1회 충전","연료 "+s.fuel+"/8",fuelPrice,1,s.fuel,false,near&&s.fuel<8&&money>=fuelPrice));
    }
    public void buy(ServerPlayer p,String id){
        var item=product(id);if(item==null)throw new IllegalArgumentException("없는 보조무기입니다.");
        if(!id.equals("60")&&SurvivalGadgets.jetting(p))throw new IllegalArgumentException("제트팩 비행을 마친 뒤 보조무기를 구매하세요.");
        var s=stock(p.getUUID());int n=count(p.getUUID(),id);
        if(n>=item.maximum())throw new IllegalArgumentException("개인 보유 한도에 도달했습니다.");
        if(!id.equals("60")){var w=weapons.get(id);if(w==null)throw new IllegalArgumentException("서버에 보조무기 정의가 없습니다: "+id);w.stack();}
        match.spend(p,match.discounted(item.price()),item.name());s.count.put(id,n+1);
        if(id.equals("60"))s.armor=armorMax();
        else {if(id.equals("93"))s.fuel=8;select(p,id);}
        match.count(p.getUUID(),"purchase:supply:"+id,1);
    }
    public void refuel(ServerPlayer p){var s=stock(p.getUUID());if(count(p.getUUID(),"93")==0||s.fuel>=8)throw new IllegalArgumentException("제트팩을 보유하고 연료가 부족할 때 충전할 수 있습니다.");match.spend(p,match.discounted(40),"제트팩 연료");s.fuel++;update(p);}
    public void select(ServerPlayer p,String id){
        if(!p.isAlive()||p.isSpectator()||match.dead(p.getUUID())||SurvivalGadgets.jetting(p))throw new IllegalArgumentException("살아 있고 제트팩 비행 중이 아닐 때 장착할 수 있습니다.");
        if(id.equals("default")){deselect(p);match.equip(p);return;}
        if(id.equals("60"))throw new IllegalArgumentException("방탄복은 구매 즉시 자동 착용됩니다.");
        if(count(p.getUUID(),id)<=0||!weapons.containsKey(id))throw new IllegalArgumentException("보유한 보조무기가 없습니다.");
        stock(p.getUUID()).selected=id;equip(p);
    }
    public void equip(ServerPlayer p){
        var s=stock(p.getUUID());if(s.selected.isEmpty())return;
        var w=weapons.get(s.selected);if(w==null)return;
        LobbyManager.grantDefenseWeapon(p,w,40);update(p);
    }
    private void update(ServerPlayer p){
        var s=stock(p.getUUID());var stack=LobbyManager.issuedStack(p,40);if(stack.isEmpty()||s.selected.isEmpty())return;
        configure(p,stack,s.selected);p.inventoryMenu.broadcastChanges();
    }
    public void configure(Player p,ItemStack stack,String id){
        var product=product(id);if(product==null)return;
        var s=stock(p.getUUID());var tag=stack.getOrCreateTag();
        tag.putBoolean("GunGangDefenseSupply",true);
        if(!PERMANENT.contains(id)){tag.putInt("GunGangCooldownTicks",product.seconds()*20);tag.putLong("GunGangCooldownEnd",s.cooldown.getOrDefault(id,0L));}
        tag.putInt("GunGangDefenseStock",count(p.getUUID(),id));tag.putInt("GunGangDefenseFuel",s.fuel);
        stack.setCount(1);
    }
    public static boolean ready(Player p,ItemStack stack){
        if(!stack.hasTag()||!stack.getTag().getBoolean("GunGangDefenseSupply"))return true;
        String id=stack.getTag().getString("GunGangSecondaryId");
        if(p.level().isClientSide)return stack.getTag().getInt("GunGangDefenseStock")>0&&(!id.equals("93")||stack.getTag().getInt("GunGangDefenseFuel")>0);
        var supplies=of(p);if(supplies==null)return false;
        var s=supplies.stock(p.getUUID());return s.selected.equals(id)&&supplies.count(p.getUUID(),id)>0&&(!id.equals("93")||s.fuel>0)&&p.level().getGameTime()>=s.cooldown.getOrDefault(id,0L);
    }
    public static void consumed(Player p,ItemStack stack,long end){
        var supplies=of(p);if(supplies==null||!stack.hasTag()||!stack.getTag().getBoolean("GunGangDefenseSupply"))return;
        var s=supplies.stock(p.getUUID());String id=stack.getTag().getString("GunGangSecondaryId");
        if(product(id)==null||PERMANENT.contains(id))return;
        s.cooldown.put(id,end);
        if(id.equals("93"))s.fuel=Math.max(0,s.fuel-1);
        else s.count.put(id,Math.max(0,supplies.count(p.getUUID(),id)-1));
        supplies.configure(p,stack,id);
        if(p instanceof ServerPlayer sp)sp.displayClientMessage(Component.literal(product(id).name()+" · 잔여 "+(id.equals("93")?s.fuel+"/8회":supplies.count(p.getUUID(),id)+"개")),true);
    }
    public void gauges(ServerPlayer p,List<CombatGadgets.Gauge> gauges){var s=stock(p.getUUID());if(count(p.getUUID(),"60")>0)gauges.add(new CombatGadgets.Gauge("defense_armor",s.armor,armorMax(),false));if(!s.selected.isEmpty()){var item=product(s.selected);if(item!=null)gauges.add(new CombatGadgets.Gauge(s.selected.equals("93")?"defense_fuel":"defense_stock",s.selected.equals("93")?s.fuel:count(p.getUUID(),s.selected),s.selected.equals("93")?8:item.maximum(),false));}}
    public void repairArmor(){for(var s:stocks.values())if(s.count.getOrDefault("60",0)>0)s.armor=armorMax();}
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void damage(net.minecraftforge.event.entity.living.LivingDamageEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return;
        var supplies=of(p);if(supplies==null)return;var s=supplies.stock(p.getUUID());
        float absorb=Math.min(s.armor,e.getAmount());if(absorb<=0)return;
        s.armor-=absorb;e.setAmount(e.getAmount()-absorb);p.displayClientMessage(Component.literal("방탄복 · 임시 체력 "+(int)Math.ceil(s.armor)+"/"+(int)supplies.armorMax()),true);
    }
    public static long placed(Player p,String kind){
        if(!(p.level() instanceof net.minecraft.server.level.ServerLevel level))return 0;
        if(kind.equals("landmine")||kind.equals("barrier"))return DeployableLedger.get(level.getServer()).defenseCount(kind.equals("barrier"));
        long n=0;for(var e:level.getAllEntities())if(e.isAlive()&&!e.isRemoved()&&switch(kind){
            case "command_flag"->e instanceof CommandFlagEntity f&&active(f.owner());
            case "turret"->e instanceof TurretEntity t&&active(t.owner());
            case "landmine"->e instanceof DeployableEntity d&&!d.wall()&&active(d.owner());
            case "barrier"->e instanceof DeployableEntity d&&d.wall()&&active(d.owner());default->false;})n++;
        return n;
    }
    public LivingEntity target(BaseDefenseSoldier enemy){return enemy.level().getEntitiesOfClass(LivingEntity.class,enemy.getBoundingBox().inflate(24),e->e.isAlive()&&(e instanceof BaseDefenseFacility b&&owns(b)||e instanceof TurretEntity t&&active(t.owner())||e instanceof CommandFlagEntity f&&active(f.owner())||e instanceof DeployableEntity d&&d.wall()&&active(d.owner()))&&enemy.hasLineOfSight(e)).stream().min(Comparator.comparingDouble(enemy::distanceToSqr)).orElse(null);}
    public void close(){
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if(server!=null)for(var owner:stocks.keySet())GadgetManager.clearOwned(server,owner);
        for(var block:blocks)block.discard();blocks.clear();stocks.clear();
    }
}
