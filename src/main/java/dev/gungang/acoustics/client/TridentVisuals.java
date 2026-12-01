package dev.gungang.acoustics.client;

/** Remove only the LAS-16 model's baked yellow laser geometry; the server beam replaces it in both views. */
public final class TridentVisuals {
    private static final java.util.Set<Object> PREPARED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static void prepare(Object model){
        if(model==null||PREPARED.contains(model))return;
        try{strip(model.getClass().getMethod("getRootNode").invoke(model),false);PREPARED.add(model);}
        catch(ReflectiveOperationException failure){throw new IllegalStateException("Cannot replace Trident laser geometry",failure);}
    }
    private static void strip(Object part,boolean laser)throws ReflectiveOperationException{
        if(part==null)return;var type=part.getClass();String name=(String)type.getField("name").get(part);
        laser|=name.equals("lasers_illuminated");
        if(laser){((java.util.Collection<?>)type.getField("cubes").get(part)).clear();type.getField("visible").setBoolean(part,false);}
        for(Object child:(Iterable<?>)type.getField("children").get(part))strip(child,laser);
    }
    private TridentVisuals(){}
}
