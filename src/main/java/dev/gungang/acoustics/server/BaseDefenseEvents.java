package dev.gungang.acoustics.server;

import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;

@Mod.EventBusSubscriber(modid="gungang")
public final class BaseDefenseEvents {
    @SubscribeEvent public static void commands(net.minecraftforge.event.RegisterCommandsEvent event){
        var root=Commands.literal("defense").then(Commands.literal("shop").executes(c->run(c,false,"","")));
        root.then(Commands.literal("stats").executes(c->{var match=MatchManager.baseDefense();if(match==null){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("진행 중인 기지방어 경기가 없습니다."));return 0;}var p=c.getSource().getPlayerOrException();c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(match.statistics(p)),false);return 1;}));
        root.then(Commands.literal("mission").executes(c->{var match=MatchManager.baseDefense();if(match==null)return 0;c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(match.missions().details()),false);return 1;}));
        root.then(Commands.literal("repairfacility").executes(c->{
            var p=c.getSource().getPlayerOrException();var match=MatchManager.baseDefense();
            try{if(match==null)throw new IllegalArgumentException("기지방어 경기가 없습니다.");match.facilities().repair(p);return 1;}
            catch(IllegalArgumentException e){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal(e.getMessage()));return 0;}
        }));
        root.then(Commands.literal("status").executes(c->{
            var match=MatchManager.baseDefense();
            if(match==null){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("진행 중인 기지방어 경기가 없습니다."));return 0;}
            c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(match.details()),false);return 1;
        }));
        root.then(Commands.literal("check").requires(source->source.hasPermission(2)).then(Commands.argument("map",StringArgumentType.word())
                .suggests((c,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(LobbyManager.mapIds(),b))
                .executes(c->{
                    try{
                        var match=new BaseDefenseMatch(c.getSource().getServer(),LobbyManager.defenseMap(StringArgumentType.getString(c,"map")));
                        String description=match.details();match.close();
                        c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("기지방어 설정 확인 완료 · "+description),false);return 1;
                    }catch(RuntimeException failure){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal(String.valueOf(failure.getMessage())));return 0;}
                })));
        var buy=Commands.literal("buy");
        for(String kind:java.util.List.of("primary","secondary","facility","ammo"))buy.then(Commands.literal(kind).then(Commands.argument("id",StringArgumentType.word()).executes(c->run(c,true,kind,StringArgumentType.getString(c,"id")))));
        root.then(Commands.literal("place").then(Commands.argument("kind",StringArgumentType.word()).suggests((c,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("wall","turret","supply"),b)).executes(c->{
            var p=c.getSource().getPlayerOrException();var match=MatchManager.baseDefense();
            try{if(match==null)throw new IllegalArgumentException("기지방어 경기가 없습니다.");match.facilities().place(p,BaseDefenseFacility.Kind.parse(StringArgumentType.getString(c,"kind")));return 1;}
            catch(IllegalArgumentException e){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal(e.getMessage()));return 0;}
        })));
        for(String kind:java.util.List.of("repair","fortify","medical"))buy.then(Commands.literal(kind).executes(c->run(c,true,kind,"")));
        event.getDispatcher().register(Commands.literal("gungang").then(root.then(buy)));
    }
    private static int run(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c,boolean buy,String kind,String id)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var p=c.getSource().getPlayerOrException();var match=MatchManager.baseDefense();
        try{if(match==null)throw new IllegalArgumentException("기지방어 경기가 진행 중이 아닙니다.");if(buy)match.buy(p,kind,id);else match.shop(p);return 1;}
        catch(IllegalArgumentException e){c.getSource().sendFailure(net.minecraft.network.chat.Component.literal(e.getMessage()));return 0;}
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void death(net.minecraftforge.event.entity.living.LivingDeathEvent event){
        var match=MatchManager.baseDefense();if(match!=null&&!event.isCanceled()&&event.getEntity() instanceof BaseDefenseSoldier soldier)match.killed(soldier,DamageCredit.attacker(soldier,event.getSource()));
    }
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppingEvent event){var match=MatchManager.baseDefense();if(match!=null)match.close();}
    @SubscribeEvent public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        var match=MatchManager.baseDefense();if(match==null)return;
        var attacker=DamageCredit.attacker(event.getEntity(),event.getSource());
        if(event.getEntity() instanceof BaseDefenseSoldier&&attacker instanceof BaseDefenseSoldier)event.setCanceled(true);
        if(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer victim&&attacker instanceof net.minecraft.server.level.ServerPlayer player
                &&victim!=player&&match.participant(victim)&&match.participant(player))event.setCanceled(true);
    }
    /** TAB statistics: final damage a participant deals to an enemy soldier. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void damage(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        var match=MatchManager.baseDefense();if(match==null||event.isCanceled()||!(event.getEntity() instanceof BaseDefenseSoldier soldier))return;
        match.struck(soldier,event.getSource());
        var attacker=DamageCredit.attacker(soldier,event.getSource());
        if(attacker instanceof net.minecraft.server.level.ServerPlayer||attacker instanceof BotEntity)match.damaged((net.minecraft.world.entity.LivingEntity)attacker,soldier,event.getAmount());
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void heal(net.minecraftforge.event.entity.living.LivingHealEvent event){
        var match=MatchManager.baseDefense();if(match==null||event.isCanceled())return;
        if(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer||event.getEntity() instanceof BotEntity)match.healed(event.getEntity(),event.getAmount());
    }
    private BaseDefenseEvents(){}
}
