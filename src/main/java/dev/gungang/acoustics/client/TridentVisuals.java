package dev.gungang.acoustics.client;

/** Remove only a model's baked laser bone (LAS-16 yellow, Z-150 orange); the server beam replaces it in both views. */
public final class TridentVisuals {
    private static final java.util.Set<Object> PREPARED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static boolean warned;
    public static void prepare(Object model){prepare(model,"lasers_illuminated");}
    public static void prepare(Object model,String bone){
        if(model==null||PREPARED.contains(model))return;
        // Marked first: a model this cannot walk is left as the pack drew it, never retried every frame.
        PREPARED.add(model);
        try{strip(model.getClass().getMethod("getRootNode").invoke(model),bone,false);}
        catch(ReflectiveOperationException|RuntimeException failure){
            // Rendering (the loadout screen's icons, the held gun) must never crash over a cosmetic strip.
            if(!warned){warned=true;com.mojang.logging.LogUtils.getLogger().warn("[GunGang] Cannot remove the baked laser geometry ({})",bone,failure);}
        }
    }
    private static void strip(Object part,String bone,boolean laser)throws ReflectiveOperationException{
        if(part==null)return;var type=part.getClass();
        // Bedrock model bones may be unnamed (null).
        laser|=bone.equals(type.getField("name").get(part));
        if(laser){
            var cubes=type.getField("cubes").get(part);if(cubes instanceof java.util.Collection<?> list)list.clear();
            type.getField("visible").setBoolean(part,false);
        }
        var children=type.getField("children").get(part);
        if(children instanceof Iterable<?> list)for(Object child:list)strip(child,bone,laser);
    }
    private TridentVisuals(){}
}
