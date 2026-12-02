package dev.gungang.acoustics.server;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.*;

public final class LoadoutAttributes {
    private static final UUID HEALTH=UUID.fromString("117c11c7-8d1b-4a30-a5a6-b884df81cb17"), SPEED=UUID.fromString("87779744-a60f-43e6-ab7b-77846ed35d98");
    /** Weapon max health after the team scale, rounded up to a whole point (187.25 -> 188). */
    public static double maxHealth(double base,double scale) {return Math.ceil(base*scale-1e-9);}
    /** 60 방탄복 (loadout secondary): max health +25 %, rounded up (150 -> 187.5 -> 188). */
    public static final String ARMOR="60";
    public static final double ARMOR_BONUS=.25;
    public static double armored(double maxHealth) {return Math.ceil(maxHealth*(1+ARMOR_BONUS)-1e-9);}
    /** Players whose current loadout secondary is the body armor, and the primary their health was last set from. */
    private static final java.util.Set<UUID> ARMORED=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Map<UUID,Loadouts.Weapon> PRIMARY=new java.util.concurrent.ConcurrentHashMap<>();
    /** The loadout secondary was (re)issued: {@code weapon} null when the player gets none. Re-applies the primary's health. */
    public static void secondary(ServerPlayer player,Loadouts.Weapon weapon) {
        boolean armor=weapon!=null&&ARMOR.equals(weapon.id());
        boolean changed=armor?ARMORED.add(player.getUUID()):ARMORED.remove(player.getUUID());
        var primary=PRIMARY.get(player.getUUID());
        if(changed&&primary!=null&&active(player))apply(player,primary);
    }
    public static void apply(ServerPlayer player,Loadouts.Weapon weapon) {
        PRIMARY.put(player.getUUID(),weapon);
        boolean needsRecovery=SurvivalGadgets.needsRecovery(player);
        float ratio=player.getHealth()/player.getMaxHealth();
        var health=player.getAttribute(Attributes.MAX_HEALTH); var speed=player.getAttribute(Attributes.MOVEMENT_SPEED);
        health.removeModifier(HEALTH);
        health.addTransientModifier(new AttributeModifier(HEALTH,"GunGang primary health",target(player,weapon)-health.getBaseValue(),AttributeModifier.Operation.ADDITION));
        speed.removeModifier(SPEED);
        speed.addTransientModifier(new AttributeModifier(SPEED,"GunGang primary speed",weapon.movementSpeed()/100-1,AttributeModifier.Operation.MULTIPLY_TOTAL));
        player.setHealth(needsRecovery?SurvivalRules.LIFE_HEALTH:Math.max(1,Math.min(player.getMaxHealth(),ratio*player.getMaxHealth())));
    }
    private static double target(ServerPlayer player,Loadouts.Weapon weapon) {
        double max=maxHealth(weapon.maxHealth(),LobbyManager.healthScale(player.getUUID()));
        return ARMORED.contains(player.getUUID())?armored(max):max;
    }
    /** Movement speed multiplier the primary weapon gives (1.2 for 120%), or 1 without one. */
    public static double primarySpeed(net.minecraft.world.entity.LivingEntity entity) {
        var speed=entity.getAttribute(Attributes.MOVEMENT_SPEED);var modifier=speed==null?null:speed.getModifier(SPEED);
        return modifier==null?1:1+modifier.getAmount();
    }
    /** Whether the player currently carries a primary weapon's health/speed bonus. */
    public static boolean active(ServerPlayer player) {
        var speed=player.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed!=null&&speed.getModifier(SPEED)!=null;
    }
    public static void clear(ServerPlayer player) {
        ARMORED.remove(player.getUUID());PRIMARY.remove(player.getUUID());
        player.getAttribute(Attributes.MAX_HEALTH).removeModifier(HEALTH);
        player.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED);
        player.setHealth(Math.min(player.getHealth(),player.getMaxHealth()));
    }
    private LoadoutAttributes() { }
}
