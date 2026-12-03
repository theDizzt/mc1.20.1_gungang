package dev.gungang.acoustics.server;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * server.properties allows animals and monsters (Mohist otherwise refuses this mod's own living entities, such as
 * 기지방어 soldiers and 숨바꼭질 summons), so this blocks every newly spawned vanilla mob instead: monsters, animals,
 * wandering traders, villagers and golems alike, from natural spawning, spawners, eggs, breeding or /summon.
 * This mod's entities (gungang namespace) and other mods' (e.g. CustomNpcs) are untouched. A vanilla mob that must
 * appear on purpose carries the {@link #ALLOW} tag, e.g. {@code /summon pig ~ ~ ~ {Tags:["gungang_spawn_allowed"]}}.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class VanillaMobBlock {
    public static final String ALLOW="gungang_spawn_allowed";
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void join(EntityJoinLevelEvent event){
        if(event.getLevel().isClientSide()||event.loadedFromDisk()||!(event.getEntity() instanceof Mob mob))return;
        var id=ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if(id!=null&&id.getNamespace().equals("minecraft")&&!mob.getTags().contains(ALLOW))event.setCanceled(true);
    }
    /** Natural spawn passes would only be cancelled one by one: switch them off outright in every dimension. */
    @SubscribeEvent
    public static void started(ServerStartedEvent event){
        for(var level:event.getServer().getAllLevels()){
            var rules=level.getGameRules();
            for(var rule:java.util.List.of(GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_DO_TRADER_SPAWNING,GameRules.RULE_DO_PATROL_SPAWNING,GameRules.RULE_DOINSOMNIA,GameRules.RULE_DO_WARDEN_SPAWNING))
                rules.getRule(rule).set(false,event.getServer());
        }
    }
    private VanillaMobBlock(){}
}
