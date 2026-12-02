package dev.gungang.acoustics.server;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.*;

public final class TurretSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,"gungang");
    public static final RegistryObject<SoundEvent> SHOT=sound("turret_shot");
    /** Heal cues: start (0.7 s), a 2 s loop while a heal runs, and end (0.85 s). */
    public static final RegistryObject<SoundEvent> HEAL_START=sound("heal_start"),HEAL_LOOP=sound("heal_loop"),HEAL_END=sound("heal_end");
    public static final RegistryObject<SoundEvent> STIM_START=sound("stim_start");
    /** A secondary's cooldown is over (played on the owner's client only, client/CooldownCue). */
    public static final RegistryObject<SoundEvent> COOLDOWN_READY=sound("cooldown_ready");
    /** Played to a player an enemy M95 scope pulse has just revealed (ScanAlert). */
    public static final RegistryObject<SoundEvent> SCAN=sound("scan");
    /** A shuriken landed on a body: played to its thrower (ShurikenEntity). */
    public static final RegistryObject<SoundEvent> SHURIKEN_HIT=sound("shuriken_hit");
    public static final RegistryObject<SoundEvent> DARK_MOON_WAVE=sound("dark_moon_wave");
    public static final RegistryObject<SoundEvent> DARK_MOON_DOMAIN_MUSIC=sound("dark_moon_domain_music");
    public static final RegistryObject<SoundEvent> MOON_WHITE=sound("dark_moon_white"),MOON_VOID=sound("dark_moon_void"),MOON_NEBULA=sound("dark_moon_nebula"),MOON_CRIMSON=sound("dark_moon_crimson");
    public static SoundEvent moonWave(int mode){return switch(mode){case 1->MOON_VOID.get();case 2->MOON_NEBULA.get();case 3->MOON_CRIMSON.get();default->MOON_WHITE.get();};}
    private static RegistryObject<SoundEvent> sound(String id){return SOUNDS.register(id,()->SoundEvent.createVariableRangeEvent(new ResourceLocation("gungang",id)));}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){SOUNDS.register(bus);}
    private TurretSounds(){}
}
