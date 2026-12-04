package dev.gungang.acoustics.client;

import dev.gungang.acoustics.GungangAcoustics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = GungangAcoustics.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientSetup {
    @SubscribeEvent public static void turretModels(net.minecraftforge.client.event.ModelEvent.RegisterAdditional event){event.register(TurretRenderer.BASE);event.register(TurretRenderer.HEAD);event.register(VampireKnivesRenderer.MESH);event.register(VampireKnivesRenderer.GLOW_MESH);}
    @SubscribeEvent public static void moonMotions(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event){
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)DarkMoonMotion::reload);
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)CryoVisuals::reload);
    }
    @SubscribeEvent public static void layers(net.minecraftforge.client.event.EntityRenderersEvent.AddLayers event) {
        for(String skin:event.getSkins()) {
            net.minecraft.client.renderer.entity.player.PlayerRenderer renderer=event.getSkin(skin);
            if(renderer!=null){renderer.addLayer(new ShieldRenderLayer(renderer));renderer.addLayer(new JetpackBackLayer<>(renderer));renderer.addLayer(new BodyArmorLayer<>(renderer));renderer.addLayer(new HermesBootsLayer<>(renderer));renderer.addLayer(new ToeBootsLayer<>(renderer));renderer.addLayer(new DarkMoonMotion.Layer(renderer));}
        }
    }
    @SubscribeEvent public static void renderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.HologramBlocks.ENTITY.get(),HologramRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.BroadcastTowerBlock.ENTITY.get(),BroadcastTowerRenderer::new);
        // Only 방벽 판자 among the gimmicks draws through it; the rest keep their block models.
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.GimmickBlocks.ENTITY.get(),BarrierPlankRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.DeskBlocks.CLOCK_ENTITY.get(),DeskClockRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.ToyBlocks.AQUARIUM_ENTITY.get(),AquariumRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.ToyBlocks.NUKE_ENTITY.get(),NukeRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.ToyBlocks.EASEL_ENTITY.get(),EaselRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.PartyBlocks.ENTITY.get(),PartyRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.ShutterBlocks.ENTITY.get(),ShutterRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.BotEntity.TYPE.get(),BotRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.BaseDefenseSoldier.TYPE.get(),BaseDefenseSoldierRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.DefenseCorpse.TYPE.get(),DefenseCorpseRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.BaseDefenseSoldier.ARROW.get(),BaseDefenseArrowRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.BaseDefenseFacility.TYPE.get(),BaseDefenseFacilityRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.PropEntity.TYPE.get(),PropRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.PropSummonEntity.TYPE.get(),PropSummonRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.EscortBlocks.CART.get(),EscortRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.EscortBlocks.RAIL.get(),EscortRenderer.Rail::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GimmickBlocks.PUDDLE_OVERLAY.get(),PuddleRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GimmickBlocks.ACID_PUDDLE_OVERLAY.get(),PuddleRenderer::new);
        event.registerBlockEntityRenderer(dev.gungang.acoustics.server.StationBlocks.ENTITY.get(),StationRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.DEPLOYABLE.get(),DeployableRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.BEAR_TRAP_ENTITY.get(),BearTrapRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.TURRET_ENTITY.get(),TurretRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.MOLOTOV_PROJECTILE.get(),net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.ARROW_GRENADE_PROJECTILE.get(),ArrowGrenadeRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.ARROW_FRAGMENT.get(),ArrowFragmentRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.ORDNANCE.get(),OrdnanceRenderer::new);
        // 73 경계 감시 포격: smoke, missiles and blasts are server particles; the entity itself draws nothing.
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.BARRAGE.get(),net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.HAND_AXE_PROJECTILE.get(),HandAxeRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.SHURIKEN_PROJECTILE.get(),ShurikenRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.VAMPIRE_KNIFE.get(),VampireKnifeRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.VAMPIRE_ORB.get(),VampireOrbRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.TOE_TRAIL.get(),ToeTrailRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.GLUE_SHOT.get(),net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.GLUE_POOL.get(),GluePoolRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.VOID_ANCHOR_ENTITY.get(),VoidAnchorRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.COMMAND_FLAG_ENTITY.get(),CommandFlagRenderer::new);
        event.registerEntityRenderer(dev.gungang.acoustics.server.GadgetItems.VOLTAIC_COIL.get(),VoltaicCoilRenderer::new);
    }
    @SubscribeEvent public static void blockColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Block event) {
        // In bomb mode a gate takes the colour of the side currently using its spawn (attackers / defenders).
        event.register((state,level,pos,tint)->gateColor(dev.gungang.acoustics.server.StationBlocks.ALPHA_GATE.get()),dev.gungang.acoustics.server.StationBlocks.ALPHA_GATE.get());
        event.register((state,level,pos,tint)->gateColor(dev.gungang.acoustics.server.StationBlocks.BRAVO_GATE.get()),dev.gungang.acoustics.server.StationBlocks.BRAVO_GATE.get());
        event.register((state,level,pos,tint)->LobbyClient.options.color("ALPHA"),dev.gungang.acoustics.server.StationBlocks.ESCORT_ALPHA_GATE.get());
        event.register((state,level,pos,tint)->LobbyClient.options.color("BRAVO"),dev.gungang.acoustics.server.StationBlocks.ESCORT_BRAVO_GATE.get());
        event.register((state,level,pos,tint)->level!=null&&pos!=null?net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level,pos):0x3F76E4,dev.gungang.acoustics.server.GimmickBlocks.PUDDLE.get());
        event.register((state,level,pos,tint)->level!=null&&pos!=null?net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level,pos):0x3F76E4,dev.gungang.acoustics.server.ToyBlocks.FOUNTAIN.get());
        event.register((state,level,pos,tint)->LobbyClient.options.color("ALPHA"),dev.gungang.acoustics.server.StationBlocks.ALPHA.get());
        event.register((state,level,pos,tint)->LobbyClient.options.color("BRAVO"),dev.gungang.acoustics.server.StationBlocks.BRAVO.get());
        event.register((state,level,pos,tint)->level!=null&&pos!=null?net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(level,pos):net.minecraft.world.level.GrassColor.getDefaultColor(),dev.gungang.acoustics.server.PropExtraBlocks.BIG_GRASS_BLOCK.get());
    }
    private static int gateColor(dev.gungang.acoustics.server.SpawnGateBlock gate){
        String rule=MatchHud.gateRule();
        return LobbyClient.options.color("ALPHA".equals(rule)||"BRAVO".equals(rule)?gate.owner(rule):gate.team);
    }
    @SubscribeEvent public static void itemColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack,tint)->{
            var player=net.minecraft.client.Minecraft.getInstance().player;
            return tint==0&&player!=null?TeamHud.teamColor(player):0xFFFFFF;
        },dev.gungang.acoustics.server.GadgetItems.COMMAND_FLAG.get());
        event.register((stack,tint)->LobbyClient.options.color("ALPHA"),dev.gungang.acoustics.server.StationBlocks.ALPHA_GATE.get());
        event.register((stack,tint)->0x3F76E4,dev.gungang.acoustics.server.ToyBlocks.FOUNTAIN.get());
        event.register((stack,tint)->tint==0?0x3F76E4:0xFFFFFF,dev.gungang.acoustics.server.ToyBlocks.AQUARIUM.get());
        event.register((stack,tint)->LobbyClient.options.color("BRAVO"),dev.gungang.acoustics.server.StationBlocks.BRAVO_GATE.get());
        event.register((stack,tint)->LobbyClient.options.color("ALPHA"),dev.gungang.acoustics.server.StationBlocks.ESCORT_ALPHA_GATE.get());
        event.register((stack,tint)->LobbyClient.options.color("BRAVO"),dev.gungang.acoustics.server.StationBlocks.ESCORT_BRAVO_GATE.get());
        event.register(new net.minecraftforge.client.model.DynamicFluidContainerModel.Colors(),dev.gungang.acoustics.server.GimmickBlocks.ACID_BUCKET.get());
        event.register(new net.minecraftforge.client.model.DynamicFluidContainerModel.Colors(),dev.gungang.acoustics.server.HotSpringContent.BUCKET.get());
        event.register((stack,tint)->0x3F76E4,dev.gungang.acoustics.server.GimmickBlocks.PUDDLE.get());
        event.register((stack,tint)->tint==0?0xCC2020:0xFFFFFF,dev.gungang.acoustics.server.GadgetItems.MOLOTOV.get());
        event.register((stack,tint)->tint==0?0xFFE033:0xFFFFFF,dev.gungang.acoustics.server.GadgetItems.ADRENALINE.get());
        event.register((stack,tint)->LobbyClient.options.color("ALPHA"),dev.gungang.acoustics.server.StationBlocks.ALPHA.get());
        event.register((stack,tint)->LobbyClient.options.color("BRAVO"),dev.gungang.acoustics.server.StationBlocks.BRAVO.get());
        event.register((stack,tint)->net.minecraft.world.level.GrassColor.getDefaultColor(),dev.gungang.acoustics.server.PropExtraBlocks.BIG_GRASS_BLOCK.get());
    }
    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(TeamPointHud.POINT);
        event.register(OffhandMacro.ATTACK);
        event.register(OffhandMacro.USE);
        event.register(LobbyClient.LOADOUT);
        event.register(LobbyClient.LOBBY);
        event.register(BombWorldHud.KEY);
        event.register(ItemNbtCopy.COPY);
        for(var key:EmoteClient.KEYS)event.register(key);
    }
    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerBelow(VanillaGuiOverlay.HOTBAR.id(), "damage_vignette", DamageVignette::render);
        event.registerBelow(VanillaGuiOverlay.HOTBAR.id(), "scan_alert", ScanAlert::render);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "shooter_hud", ShooterHud::render);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "rapier_energy", TaczAmmoHud::rapier);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "shuriken_ammo", TaczAmmoHud::shuriken);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "magic_book_mana", TaczAmmoHud::magicBook);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "moon_staff_target", TaczAmmoHud::moonStaff);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "vampire_knives_ammo", TaczAmmoHud::vampireKnives);
        // 빙결: the frozen player looks out through ice, beneath every HUD element.
        CryoClient.init();
        event.registerBelowAll("cryo_frozen_screen", CryoClient::screen);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "toe_length", TaczAmmoHud::toe);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "glue_gun_ammo", TaczAmmoHud::glueGun);
    }
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        RapierBodyAnimation.register();
        dev.gungang.acoustics.server.PropDimensions.clientProp=PropHuntClient::prop;
        dev.gungang.acoustics.server.PropEntity.clientBook=PropBook::read;
        dev.gungang.acoustics.server.ToyBlocks.Easel.clientPaint=(pos,pixels)->EaselRenderer.paint(pixels,value->dev.gungang.acoustics.server.GungangNetwork.CHANNEL.sendToServer(new dev.gungang.acoustics.server.GungangNetwork.EaselPaint(pos,value)));
        dev.gungang.acoustics.server.SpawnGateBlock.clientRule=MatchHud::gateRule;
        dev.gungang.acoustics.server.SpawnGateBlock.clientPreparation=MatchHud::gatePreparation;
        dev.gungang.acoustics.server.EscortSpawnGateBlock.clientEditing=()->dev.gungang.acoustics.server.EscortSpawnGateBlock.editing(net.minecraft.client.Minecraft.getInstance().player);
        dev.gungang.acoustics.server.DeathZoneBlock.clientHolding=()->dev.gungang.acoustics.server.DeathZoneBlock.holding(net.minecraft.client.Minecraft.getInstance().player);
        event.enqueueWork(()->{
            net.minecraft.client.renderer.item.ItemProperties.register(dev.gungang.acoustics.server.GadgetItems.DARK_MOON.get(),new net.minecraft.resources.ResourceLocation("gungang","moon"),(stack,level,entity,seed)->stack.hasTag()?stack.getTag().getInt("DarkMoonMode"):0);
            net.minecraft.client.gui.screens.MenuScreens.register(dev.gungang.acoustics.server.HologramBlocks.MENU.get(),HologramScreen::new);
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.HotSpringContent.SOURCE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.HotSpringContent.FLOWING.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.StationBlocks.ALPHA_GATE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.StationBlocks.BRAVO_GATE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.StationBlocks.ESCORT_ALPHA_GATE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.StationBlocks.ESCORT_BRAVO_GATE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.GimmickBlocks.ACID_SOURCE.get(),net.minecraft.client.renderer.RenderType.translucent());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(dev.gungang.acoustics.server.GimmickBlocks.ACID_FLOWING.get(),net.minecraft.client.renderer.RenderType.translucent());
        });
        event.enqueueWork(()->net.minecraft.client.renderer.item.ItemProperties.register(
                dev.gungang.acoustics.server.GadgetItems.SHIELD.get(),new net.minecraft.resources.ResourceLocation("gungang","blocking"),
                (stack,level,entity,seed)->entity instanceof net.minecraft.world.entity.player.Player player
                        &&player.getMainHandItem()==stack
                        &&dev.gungang.acoustics.server.CombatGadgets.holdingShield(player)?1:0));
        ModList.get().getModContainerById(GungangAcoustics.ID).orElseThrow().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new AcousticConfigScreen(parent)));
    }
    private ClientSetup() { }
}
