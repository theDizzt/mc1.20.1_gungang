package dev.gungang.acoustics.client;

import dev.gungang.acoustics.AcousticConfig;
import dev.gungang.acoustics.server.TurretSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/** One local stream per listener, even when several Full Moon domains overlap. */
final class DarkMoonMusic {
    private static final ResourceLocation FILE=new ResourceLocation("gungang","sounds/nameless_song.ogg");
    private static Track track;
    private static long retryAt;
    static void update(boolean inside){
        var mc=Minecraft.getInstance();
        if(!inside||mc.level==null||mc.player==null||!mc.player.isAlive()||AcousticConfig.DARK_MOON_MUSIC_VOLUME.get()==0){stop();return;}
        if(track!=null&&!track.isStopped()&&mc.getSoundManager().isActive(track))return;
        if(mc.level.getGameTime()<retryAt)return;
        retryAt=mc.level.getGameTime()+20;
        if(mc.getResourceManager().getResource(FILE).isEmpty())return;
        track=new Track();mc.getSoundManager().play(track);
    }
    static void stop(){
        if(track!=null){Minecraft.getInstance().getSoundManager().stop(track);track=null;}
        retryAt=0;
    }
    private static final class Track extends AbstractTickableSoundInstance {
        Track(){
            super(TurretSounds.DARK_MOON_DOMAIN_MUSIC.get(),SoundSource.MUSIC,SoundInstance.createUnseededRandom());
            looping=true;delay=0;relative=true;attenuation=SoundInstance.Attenuation.NONE;
            volume=AcousticConfig.DARK_MOON_MUSIC_VOLUME.get()/100f;pitch=1;
        }
        @Override public void tick(){volume=AcousticConfig.DARK_MOON_MUSIC_VOLUME.get()/100f;}
    }
    private DarkMoonMusic(){}
}
