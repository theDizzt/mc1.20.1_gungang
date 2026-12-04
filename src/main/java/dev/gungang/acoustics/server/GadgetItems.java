package dev.gungang.acoustics.server;
import dev.gungang.acoustics.GungangAcoustics;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.*;
import net.minecraftforge.registries.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;

public final class GadgetItems {
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"gungang");
    private static final DeferredRegister<net.minecraft.world.effect.MobEffect> EFFECTS=DeferredRegister.create(ForgeRegistries.MOB_EFFECTS,"gungang");
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,GungangAcoustics.ID);
    public static final RegistryObject<Item> DEFENSE_BLOCK=ITEMS.register("defense_block",()->new GadgetItem("defense_block"));
    /** 기지방어 supply station kit: right-click a floor to set it up; the owner takes it back with sneak + right-click. */
    public static final RegistryObject<Item> SUPPLY_KIT=ITEMS.register("supply_kit",()->new GadgetItem("supply_kit"));
    public static final RegistryObject<Item> BOMB=ITEMS.register("bomb",()->new BombItem(false));
    public static final RegistryObject<Item> SPATIAL_WAND=ITEMS.register("spatial_wand",SpatialWand::new);
    public static final RegistryObject<Item> SECRET_WAND=ITEMS.register("secret_wand",SecretWand::new);
    public static final RegistryObject<Item> DEFUSER=ITEMS.register("defuser",()->new BombItem(true));
    public static final RegistryObject<Item> LANDMINE=ITEMS.register("landmine",()->new GadgetItem("landmine"));
    public static final RegistryObject<Item> RECOVERY=ITEMS.register("recovery_potion",()->new GadgetItem("recovery_potion"));
    public static final RegistryObject<Item> ADRENALINE=ITEMS.register("adrenaline",()->new GadgetItem("adrenaline"));
    public static final RegistryObject<Item> BARRIER=ITEMS.register("barrier",()->new GadgetItem("barrier"));
    public static final RegistryObject<Item> SCANNER=ITEMS.register("infrared_scanner",()->new GadgetItem("infrared_scanner"));
    public static final RegistryObject<Item> SHIELD=ITEMS.register("shield",()->new GadgetItem("shield"));
    public static final RegistryObject<Item> MOLOTOV=ITEMS.register("molotov",()->new GadgetItem("molotov"));
    public static final RegistryObject<Item> ARROW_GRENADE=ITEMS.register("arrow_grenade",()->new GadgetItem("arrow_grenade"));
    public static final RegistryObject<EntityType<ArrowGrenadeEntity>> ARROW_GRENADE_PROJECTILE=ENTITIES.register("arrow_grenade",()->EntityType.Builder.<ArrowGrenadeEntity>of(ArrowGrenadeEntity::new,MobCategory.MISC).sized(.3f,.3f).clientTrackingRange(8).updateInterval(1).build("gungang_acoustics:arrow_grenade"));
    public static final RegistryObject<EntityType<ArrowFragmentEntity>> ARROW_FRAGMENT=ENTITIES.register("arrow_fragment",()->EntityType.Builder.<ArrowFragmentEntity>of(ArrowFragmentEntity::new,MobCategory.MISC).sized(.25f,.25f).clientTrackingRange(8).updateInterval(1).build("gungang_acoustics:arrow_fragment"));
    public static final RegistryObject<Item> ORBITAL_STRIKE=ITEMS.register("orbital_strike",()->new GadgetItem("orbital_strike"));
    public static final RegistryObject<Item> LIFE_SUPPORT=ITEMS.register("life_support",()->new GadgetItem("life_support"));
    public static final RegistryObject<Item> LIFE_SUPPORT_MK2=ITEMS.register("life_support_mk2",()->new GadgetItem("life_support_mk2"));
    public static final RegistryObject<Item> BEAR_TRAP=ITEMS.register("bear_trap",()->new GadgetItem("bear_trap"));
    public static final RegistryObject<Item> TURRET=ITEMS.register("turret",()->new GadgetItem("turret"));
    public static final RegistryObject<EntityType<TurretEntity>> TURRET_ENTITY=ENTITIES.register("turret",()->EntityType.Builder.<TurretEntity>of(TurretEntity::new,MobCategory.MISC).sized(2,2).clientTrackingRange(12).updateInterval(1).build("gungang_acoustics:turret"));
    public static final RegistryObject<Item> HAND_AXE=ITEMS.register("hand_axe",HandAxeItem::new);
    public static final RegistryObject<Item> DEFIBRILLATOR=ITEMS.register("defibrillator",DefibrillatorItem::new);
    public static final RegistryObject<Item> DARK_MOON=ITEMS.register("dark_moon",DarkMoonItem::new);
    public static final RegistryObject<Item> RAPIER=ITEMS.register("rapier",RapierItem::new);
    public static final RegistryObject<Item> SHURIKEN=ITEMS.register("shuriken",ShurikenItem::new);
    public static final RegistryObject<Item> MAGIC_BOOK=ITEMS.register("magic_book",MagicBookItem::new);
    public static final RegistryObject<Item> TOE=ITEMS.register("toe",ToeItem::new);
    public static final RegistryObject<Item> MOON_STAFF=ITEMS.register("moon_staff",MoonStaffItem::new);
    /** 38 vampire knives (GeckoLib), its thrown knife (model holder of the projectile) and its dark orb. */
    public static final RegistryObject<Item> VAMPIRE_KNIVES=ITEMS.register("vampire_knives",VampireKnivesItem::new);
    public static final RegistryObject<Item> VAMPIRE_DAGGER=ITEMS.register("vampire_dagger",()->new Item(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<EntityType<VampireKnifeEntity>> VAMPIRE_KNIFE=ENTITIES.register("vampire_knife",()->EntityType.Builder.<VampireKnifeEntity>of(VampireKnifeEntity::new,MobCategory.MISC).sized(.3f,.3f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:vampire_knife"));
    public static final RegistryObject<EntityType<VampireOrbEntity>> VAMPIRE_ORB=ENTITIES.register("vampire_orb",()->EntityType.Builder.<VampireOrbEntity>of(VampireOrbEntity::new,MobCategory.MISC).sized(.8f,.8f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:vampire_orb"));
    /** 37 glue gun, its rounds, its pools and the pools' glued effect. */
    public static final RegistryObject<Item> GLUE_GUN=ITEMS.register("glue_gun",GlueGunItem::new);
    public static final RegistryObject<EntityType<GlueShotEntity>> GLUE_SHOT=ENTITIES.register("glue_shot",()->EntityType.Builder.<GlueShotEntity>of(GlueShotEntity::new,MobCategory.MISC).sized(.25f,.25f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:glue_shot"));
    public static final RegistryObject<EntityType<GluePoolEntity>> GLUE_POOL=ENTITIES.register("glue_pool",()->EntityType.Builder.<GluePoolEntity>of(GluePoolEntity::new,MobCategory.MISC).sized(1,.1f).clientTrackingRange(10).updateInterval(20).build("gungang_acoustics:glue_pool"));
    public static final RegistryObject<net.minecraft.world.effect.MobEffect> GLUED=EFFECTS.register("glued",GluedEffect::new);
    public static final RegistryObject<EntityType<ToeTrailEntity>> TOE_TRAIL=ENTITIES.register("toe_trail",()->EntityType.Builder.<ToeTrailEntity>of(ToeTrailEntity::new,MobCategory.MISC).sized(1,1).clientTrackingRange(12).updateInterval(2).build("gungang_acoustics:toe_trail"));
    public static final RegistryObject<EntityType<ShurikenEntity>> SHURIKEN_PROJECTILE=ENTITIES.register("shuriken",()->EntityType.Builder.<ShurikenEntity>of(ShurikenEntity::new,MobCategory.MISC).sized(.35f,.35f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:shuriken"));
    public static final RegistryObject<Item> JETPACK=ITEMS.register("jetpack",()->new GadgetItem("jetpack"));
    public static final RegistryObject<Item> HERMES_BOOTS=ITEMS.register("hermes_boots",()->new GadgetItem("hermes_boots"));
    /** 60 방탄복 as a loadout secondary: passive, +25 % max health while it is the secondary ({@link LoadoutAttributes}). */
    public static final RegistryObject<Item> BODY_ARMOR=ITEMS.register("body_armor",()->new GadgetItem("body_armor"));
    public static final RegistryObject<Item> AIR_ASSAULT=ITEMS.register("air_assault",()->new GadgetItem("air_assault"));
    public static final RegistryObject<Item> COMMAND_FLAG=ITEMS.register("command_flag",()->new GadgetItem("command_flag"));
    public static final RegistryObject<EntityType<CommandFlagEntity>> COMMAND_FLAG_ENTITY=ENTITIES.register("command_flag",()->EntityType.Builder.<CommandFlagEntity>of(CommandFlagEntity::new,MobCategory.MISC).sized(.7f,2.5f).clientTrackingRange(32).updateInterval(1).build("gungang_acoustics:command_flag"));
    public static final RegistryObject<Item> VOID_ANCHOR=ITEMS.register("void_anchor",()->new GadgetItem("void_anchor"));
    public static final RegistryObject<EntityType<VoidAnchorEntity>> VOID_ANCHOR_ENTITY=ENTITIES.register("void_anchor",()->EntityType.Builder.<VoidAnchorEntity>of(VoidAnchorEntity::new,MobCategory.MISC).sized(.45f,2f).clientTrackingRange(12).updateInterval(1).build("gungang_acoustics:void_anchor"));
    public static final RegistryObject<EntityType<MolotovEntity>> MOLOTOV_PROJECTILE=ENTITIES.register("molotov",()->EntityType.Builder.<MolotovEntity>of(MolotovEntity::new,MobCategory.MISC).sized(.25f,.25f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:molotov"));
    public static final RegistryObject<EntityType<HandAxeEntity>> HAND_AXE_PROJECTILE=ENTITIES.register("hand_axe",()->EntityType.Builder.<HandAxeEntity>of(HandAxeEntity::new,MobCategory.MISC).sized(.4f,.4f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:hand_axe"));
    /** 73 경계 감시 포격: the walkie-talkie that calls the barrage, and the barrage itself (server-side effects only). */
    public static final RegistryObject<Item> PERIMETER_BARRAGE=ITEMS.register("perimeter_barrage",()->new GadgetItem("perimeter_barrage"));
    public static final RegistryObject<EntityType<BarrageEntity>> BARRAGE=ENTITIES.register("perimeter_barrage",()->EntityType.Builder.<BarrageEntity>of(BarrageEntity::new,MobCategory.MISC).sized(.1f,.1f).clientTrackingRange(16).updateInterval(20).build("gungang_acoustics:perimeter_barrage"));
    public static final RegistryObject<EntityType<OrdnanceEntity>> ORDNANCE=ENTITIES.register("ordnance",()->EntityType.Builder.<OrdnanceEntity>of(OrdnanceEntity::new,MobCategory.MISC).sized(.1f,.1f).clientTrackingRange(16).updateInterval(1).build("gungang_acoustics:ordnance"));
    public static final RegistryObject<EntityType<DeployableEntity>> DEPLOYABLE=ENTITIES.register("deployable",()->EntityType.Builder.<DeployableEntity>of(DeployableEntity::new,MobCategory.MISC).sized(0.7f,0.15f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:deployable"));
    public static final RegistryObject<EntityType<BearTrapEntity>> BEAR_TRAP_ENTITY=ENTITIES.register("bear_trap",()->EntityType.Builder.<BearTrapEntity>of(BearTrapEntity::new,MobCategory.MISC).sized(.9f,.2f).clientTrackingRange(10).updateInterval(1).build("gungang_acoustics:bear_trap"));
    /** 43 Voltaic SMG coil: a lightning rod scaled to 1 × 1.25 × 1. */
    public static final RegistryObject<EntityType<VoltaicCoilEntity>> VOLTAIC_COIL=ENTITIES.register("voltaic_coil",()->EntityType.Builder.<VoltaicCoilEntity>of(VoltaicCoilEntity::new,MobCategory.MISC).sized(1f,VoltaicCoilEntity.HEIGHT).clientTrackingRange(10).updateInterval(20).build("gungang:voltaic_coil"));
    public static void register(IEventBus bus) { ITEMS.register(bus);ENTITIES.register(bus);EFFECTS.register(bus);TurretSounds.register(bus);bus.addListener(GadgetItems::attributes); }
    private static void attributes(EntityAttributeCreationEvent e) {
        e.put(COMMAND_FLAG_ENTITY.get(),LivingEntity.createLivingAttributes().add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH,100).add(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE,1).build());
        e.put(VOID_ANCHOR_ENTITY.get(),LivingEntity.createLivingAttributes().add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH,60).add(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE,1).build());
        e.put(DEPLOYABLE.get(),LivingEntity.createLivingAttributes().add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH,200).build());
        e.put(VOLTAIC_COIL.get(),LivingEntity.createLivingAttributes().add(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE,1).build());
        e.put(TURRET_ENTITY.get(),LivingEntity.createLivingAttributes().add(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH,150).build());
    }
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=GungangAcoustics.ID,bus=net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE)
    public static final class LegacyItems {
        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void remap(MissingMappingsEvent event) {
            for(var mapping:event.getMappings(ForgeRegistries.Keys.ITEMS,GungangAcoustics.ID)) {
                Item item=switch(mapping.getKey().getPath()) {
                    case "landmine" -> LANDMINE.get(); case "recovery_potion" -> RECOVERY.get();
                    case "adrenaline" -> ADRENALINE.get(); case "barrier" -> BARRIER.get(); default -> null;
                };
                if(item!=null)mapping.remap(item);
            }
        }
    }
    private GadgetItems() { }
}
