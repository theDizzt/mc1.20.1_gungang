"""Check runtime export invariants independently of Blockbench's renderer."""
from pathlib import Path
import json,math
from export_dark_moon_motion import rot
root=Path(__file__).resolve().parents[1]/'src/main/resources/assets/gungang/motions'
def distance(a,b):return math.dist(a,b)
def tip(bone,offset):return [a+b for a,b in zip(bone[:3],rot(bone[3:],offset))]
for path in (root/'dark_moon_first.json',root/'dark_moon_third.json'):
 data=json.loads(path.read_text());clips=data['clips']
 assert [c['name'] for c in clips]==['idle_twohand','attack_1','attack_2','attack_3']
 for clip in clips:
  for frame in clip['frames']:
   bones=frame['bones'];assert all(math.isfinite(v) for b in bones for v in b)
   for b in bones:assert abs(sum(q*q for q in b[3:])-1)<1e-5
   for upper,fore,hand,grip in [(1,2,3,1),(4,5,6,-2.4)]:
    assert distance(tip(bones[upper],[0,-6,0]),bones[fore][:3])<1e-4,(path,clip['name'],frame['time'],'elbow')
    assert distance(tip(bones[fore],[0,-6,0]),bones[hand][:3])<1e-4,(path,clip['name'],frame['time'],'wrist')
    assert distance(tip(bones[7],[0,grip,0]),bones[hand][:3])<1e-4,(path,clip['name'],frame['time'],'grip')
  if clip['name']!='idle_twohand':
   held=min(clip['frames'],key=lambda f:abs(f['time']-(clip['length']-.3)))
   assert held['bones']==clip['frames'][-1]['bones'],(path,clip['name'],'hold')
 # A linked attack must begin exactly where the preceding attack ends.
 for previous,next_ in [(clips[1],clips[2]),(clips[2],clips[3])]:
  for a,b in zip(previous['frames'][-1]['bones'],next_['frames'][0]['bones']):
   assert distance(a[:3],b[:3])<1e-4
   assert abs(abs(sum(x*y for x,y in zip(a[3:],b[3:])))-1)<1e-5
 print(path.name+': all poses keep both hands on the grip, preserve arm lengths and combo joins.')
