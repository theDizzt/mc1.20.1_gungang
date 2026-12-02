"""Original synthesized moonlight blade sound. No game recordings or sampled assets."""
from pathlib import Path
import array, math, random, subprocess, sys, wave
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'.tools/audio'))
import imageio_ffmpeg
OUT=ROOT/'src/main/resources/assets/gungang/sounds'
OUT.mkdir(parents=True,exist_ok=True)
work=ROOT/'build/moon-sound';work.mkdir(parents=True,exist_ok=True)
rate=44100;duration=.85
for variant in range(3):
    rng=random.Random(940+variant);samples=[];low=0.;phase=0.
    for i in range(int(rate*duration)):
        t=i/rate;attack=min(1,t/.012);fade=max(0,1-t/duration)**1.6
        noise=rng.uniform(-1,1);low+=.075*(noise-low)
        sweep=math.exp(-((t-.095)/.085)**2)
        phase+=2*math.pi*(1150*math.exp(-t*8)+140+variant*9)/rate
        air=(noise-low)*.12*sweep+low*1.2*math.exp(-t*7)
        body=math.sin(phase)*.23*math.exp(-t*5)+math.sin(2*math.pi*82*t)*.13*math.exp(-t*7)
        crystal=sum(math.sin(2*math.pi*f*t)*a for f,a in [(740+variant*8,.065),(1110,.04),(1483,.025)])*math.exp(-t*4)
        samples.append((air+body+crystal)*attack*fade)
    # Subtle, decaying magical reflection rather than a long combat-obscuring tail.
    dry=samples[:]
    for seconds,gain in [(.065,.22),(.13,.11)]:
        delay=int(rate*seconds)
        for i in range(delay,len(samples)):samples[i]+=dry[i-delay]*gain
    peak=max(abs(v) for v in samples);pcm=array.array('h',(int(v/peak*.75*32767) for v in samples))
    wav=work/f'wave_{variant}.wav'
    with wave.open(str(wav),'wb') as f:
        f.setnchannels(1);f.setsampwidth(2);f.setframerate(rate);f.writeframes(pcm.tobytes())
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-y','-loglevel','error','-i',str(wav),'-c:a','libvorbis','-q:a','5',str(OUT/f'dark_moon_wave_{variant}.ogg')],check=True)
print('Created three original mono OGG effects (0.85 seconds each).')
