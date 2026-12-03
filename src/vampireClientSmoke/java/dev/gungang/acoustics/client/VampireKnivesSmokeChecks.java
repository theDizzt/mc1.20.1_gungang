package dev.gungang.acoustics.client;

import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.GadgetItems;
import dev.gungang.acoustics.server.VampireKnives;
import dev.gungang.acoustics.server.VampireKnivesItem;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 38 vampire knives client smoke ({@code -PgungangVampireClientSmoke runClient}): checks the fan mesh and the dagger
 * load with their textures and that the knives render through GeckoLib, then opens a flat creative world, holds the
 * knives in front of a zombie and throws, casts the dark orb and reloads through the real server code. Screenshots of
 * each moment (first person, and third person from the front) go to build/vampire-client-smoke/vampire-*.png.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public class VampireKnivesSmokeChecks {
    private static boolean checked,creating,done;
    private static int inWorld;
    private static net.minecraft.world.entity.monster.Zombie ZOMBIE;

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END||done)return;var mc=Minecraft.getInstance();
        try{
            if(!checked){
                if(mc.screen==null||mc.getOverlay()!=null)return;
                check(mc,mc.getModelManager().getModel(VampireKnivesRenderer.MESH),"fan mesh");
                check(mc,mc.getItemRenderer().getModel(new ItemStack(GadgetItems.VAMPIRE_DAGGER.get()),null,null,0),"dagger");
                if(!mc.getItemRenderer().getModel(new ItemStack(GadgetItems.VAMPIRE_KNIVES.get()),null,null,0).isCustomRenderer())throw new AssertionError("Knives are not drawn by GeckoLib");
                checked=true;
            }
            if(mc.level==null||mc.player==null){
                if(!creating){creating=true;createWorld(mc);}
                return;
            }
            var server=mc.getSingleplayerServer();if(server==null)return;
            inWorld++;
            if(mc.screen!=null)mc.setScreen(null);
            var id=mc.player.getUUID();
            switch(inWorld){
                case 40->server.execute(()->{
                    var p=server.getPlayerList().getPlayer(id);if(p==null)return;
                    p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    int ground=p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,0,6);
                    p.teleportTo(p.serverLevel(),.5,ground,.5,0,0);
                    p.getInventory().clearContent();
                    p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(GadgetItems.VAMPIRE_KNIVES.get()));
                    p.setHealth(p.getMaxHealth());
                    p.serverLevel().setDayTime(6000);
                });
                case 60->server.execute(()->{
                    var p=server.getPlayerList().getPlayer(id);if(p==null)return;
                    server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                            "summon zombie 0.5 ~ 6.5 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"gungang_spawn_allowed\"],Attributes:[{Name:\"generic.max_health\",Base:400d}],Health:400f}");
                    ZOMBIE=p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class,p.getBoundingBox().inflate(16)).stream().findFirst().orElse(null);
                    System.out.println("VAMPIRE_SMOKE zombie="+ZOMBIE);
                });
                case 80->shot(mc,"idle");
                case 81->server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null){p.hurt(p.damageSources().generic(),8);VampireKnives.attack(p);}});
                case 83->shot(mc,"throw-early");
                case 90->System.out.println("VAMPIRE_SMOKE after throw: player="+mc.player.getHealth()+" zombie="+(ZOMBIE==null?"none":ZOMBIE.getHealth()+" alive="+ZOMBIE.isAlive()+" removed="+ZOMBIE.getRemovalReason()+" at="+ZOMBIE.position()));
                case 85->{
                    shot(mc,"throw-hit");
                    int left=VampireKnivesItem.ammo(mc.player.getMainHandItem());
                    if(left!=25)throw new AssertionError("A throw of 5 knives should spend 5 rounds: "+left+" left");
                }
                case 100->server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)VampireKnives.orb(p);});
                case 104->shot(mc,"orb-cast");
                case 130->{shot(mc,"orb-drain");System.out.println("VAMPIRE_SMOKE during orb: player="+mc.player.getHealth()+" zombie="+(ZOMBIE==null?"none":ZOMBIE.getHealth()+" alive="+ZOMBIE.isAlive()+" removed="+ZOMBIE.getRemovalReason()+" at="+ZOMBIE.position()));}
                case 120->server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null){VampireKnives.fan(p,1,false);VampireKnives.fan(p,1,false);VampireKnives.fan(p,1,false);VampireKnives.fan(p,1,true);}});
                case 125->{
                    int level=VampireKnivesItem.fanLevel(mc.player.getMainHandItem());
                    if(level!=0)throw new AssertionError("Fan: two wider (clamped at 5) then a key press should wrap to 1, got "+(level+1));
                    shot(mc,"fan-narrowest");
                }
                case 131->server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null){p.getMainHandItem().getOrCreateTag().putInt(VampireKnivesItem.AMMO,3);VampireKnives.reload(p);}});
                case 137->shot(mc,"reload");
                case 160->{mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);mc.options.hideGui=true;}
                case 165->shot(mc,"third-person");
                case 166->server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)VampireKnives.attack(p);});
                case 169->shot(mc,"third-person-throw");
                case 175->{
                    var stack=mc.player.getMainHandItem();
                    if(!VampireKnivesItem.is(stack))throw new AssertionError("Knives not held");
                    if(VampireKnivesItem.throwsDone(stack)<2||VampireKnivesItem.orbsDone(stack)<1)throw new AssertionError("Throws/orbs did not register: "+stack.getTag());
                    System.out.println("VAMPIRE_KNIVES_MODEL_PASS health="+mc.player.getHealth()+" tag="+stack.getTag());
                    done=true;mc.stop();
                }
                default->{}
            }
        }catch(Throwable failure){failure.printStackTrace();System.out.println("VAMPIRE_KNIVES_MODEL_FAIL");done=true;mc.stop();}
    }
    private static void createWorld(Minecraft mc){
        var settings=new net.minecraft.world.level.LevelSettings("vampire_smoke",net.minecraft.world.level.GameType.CREATIVE,false,net.minecraft.world.Difficulty.EASY,true,
                new net.minecraft.world.level.GameRules(),net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
        var options=new net.minecraft.world.level.levelgen.WorldOptions(1L,false,false);
        mc.createWorldOpenFlows().createFreshLevel("vampire_smoke_"+System.currentTimeMillis(),settings,options,
                access->access.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                        .getHolderOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT).value().createWorldDimensions());
    }
    private static void shot(Minecraft mc,String name){
        try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(java.nio.file.Path.of("vampire-"+name+".png"));}
        catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    private static void check(Minecraft mc,net.minecraft.client.resources.model.BakedModel model,String what){
        var quads=model.getQuads(null,null,net.minecraft.util.RandomSource.create());
        if(model==mc.getModelManager().getMissingModel()||quads.isEmpty())throw new AssertionError("Missing "+what+" geometry");
        for(var quad:quads)if(quad.getSprite().contents().name().getPath().contains("missingno"))throw new AssertionError("Missing "+what+" texture");
    }
}
