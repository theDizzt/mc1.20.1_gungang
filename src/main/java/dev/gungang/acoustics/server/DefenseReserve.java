package dev.gungang.acoustics.server;

import net.minecraft.world.item.ItemStack;

/**
 * 기지방어 reserve for weapons that keep their own magazine (33 shuriken, 37 glue gun, 38 vampire knives). Outside the mode they reload
 * for free; a stack issued by the base defense shop carries a bought reserve, and a reload only takes what is left.
 */
public final class DefenseReserve {
    public static final String KEY="GunGangDefenseReserve";
    public static boolean custom(ItemStack stack){return stack!=null&&(stack.getItem() instanceof ShurikenItem||stack.getItem() instanceof GlueGunItem||stack.getItem() instanceof VampireKnivesItem);}
    /** The stack's own magazine tag. */
    public static String magazineKey(ItemStack stack){return stack.getItem() instanceof ShurikenItem?ShurikenItem.AMMO:stack.getItem() instanceof VampireKnivesItem?VampireKnivesItem.AMMO:GlueGunItem.AMMO;}
    /** Rounds one shot needs: a shuriken throw may spend several. */
    public static int perShot(ItemStack stack){return stack.getItem() instanceof ShurikenItem?ShurikenItem.perThrow(stack):1;}
    static boolean rationed(ItemStack stack){return stack!=null&&stack.hasTag()&&stack.getTag().contains(KEY);}
    /** Whether a reload may start: always outside base defense, otherwise only with reserve left. */
    public static boolean canReload(ItemStack stack){return !rationed(stack)||stack.getTag().getInt(KEY)>0;}
    /** A finished reload: the magazine after it, taking the rounds from the reserve when rationed. */
    public static int refill(ItemStack stack,int current,int capacity){
        if(!rationed(stack))return capacity;
        var tag=stack.getTag();int reserve=Math.max(0,tag.getInt(KEY)),take=Math.max(0,Math.min(capacity-current,reserve));
        tag.putInt(KEY,reserve-take);
        return current+take;
    }
    private DefenseReserve(){}
}
