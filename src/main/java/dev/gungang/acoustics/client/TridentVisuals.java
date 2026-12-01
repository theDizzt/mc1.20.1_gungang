package dev.gungang.acoustics.client;

/** Remove only the LAS-16 model's baked yellow laser geometry; the server beam replaces it in both views. */
public final class TridentVisuals {
    private static final java.util.Set<Object> PREPARED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static boolean warned;
    public static void prepare(Object model){
        if(model==null||PREPARED.contains(model))return;
        // Marked first: a model this cannot walk is left as the pack drew it, never retried every frame.
        PREPARED.add(model);
        try{strip(model.getClass().getMethod("getRootNode").invoke(model),false);}
        catch(ReflectiveOperationException|RuntimeException failure){
            // Rendering (the loadout screen's icons, the held gun) must never crash over a cosmetic strip.
            if(!warned){warned=true;com.mojang.logging.LogUtils.getLogger().warn("[GunGang] Cannot remove the LAS-16 baked laser geometry",failure);}
        }
    }
    private static void strip(Object part,boolean laser)throws ReflectiveOperationException{
        if(part==null)return;var type=part.getClass();
        // Bedrock model bones may be unnamed (null).
        laser|="lasers_illuminated".equals(type.getField("name").get(part));
        if(laser){
            var cubes=type.getField("cubes").get(part);if(cubes instanceof java.util.Collection<?> list)list.clear();
            type.getField("visible").setBoolean(part,false);
        }
        var children=type.getField("children").get(part);
        if(children instanceof Iterable<?> list)for(Object child:list)strip(child,laser);
    }
    private TridentVisuals(){}
}
