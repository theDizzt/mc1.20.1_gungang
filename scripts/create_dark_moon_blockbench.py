"""Build an editable, self-contained Blockbench two-hand animation project."""
from pathlib import Path
import json,uuid,base64,math,struct,zlib,sys
FIRST_PERSON='--first-person' in sys.argv
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'models/dark_moon/blockbench';OUT.mkdir(parents=True,exist_ok=True)
def uid():return str(uuid.uuid4())
def add(a,b):return [a[i]+b[i] for i in range(3)]
def sub(a,b):return [a[i]-b[i] for i in range(3)]
def mul(a,s):return [v*s for v in a]
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def length(a):return math.sqrt(dot(a,a))
def unit(a):return mul(a,1/max(1e-9,length(a)))
def rotate(v,r):
 x,y,z=map(math.radians,r);a=[v[0],math.cos(x)*v[1]-math.sin(x)*v[2],math.sin(x)*v[1]+math.cos(x)*v[2]]
 b=[math.cos(y)*a[0]+math.sin(y)*a[2],a[1],-math.sin(y)*a[0]+math.cos(y)*a[2]]
 return [math.cos(z)*b[0]-math.sin(z)*b[1],math.sin(z)*b[0]+math.cos(z)*b[1],b[2]]
def down_rotation(v):
 d=unit(v);return [math.degrees(math.asin(max(-1,min(1,-d[2])))),0,math.degrees(math.atan2(d[0],-d[1]))]
def blade_roll(r,roll):
 axes=[rotate(rotate(axis,[0,roll,0]),r) for axis in ([1,0,0],[0,1,0],[0,0,1])]
 return [math.degrees(math.atan2(axes[1][2],axes[2][2])),math.degrees(math.asin(max(-1,min(1,-axes[0][2])))),math.degrees(math.atan2(axes[0][1],axes[0][0]))]
def png():
 raw=b''.join(b'\0'+b''.join(bytes((190,205,224,255) if x<8 else (53,78,113,255) if x<16 else (32,41,60,255) if x<24 else (205,167,136,255)) for x in range(32)) for y in range(32))
 def chunk(t,v):return struct.pack('>I',len(v))+t+v+struct.pack('>I',zlib.crc32(t+v)&0xffffffff)
 return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',32,32,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b'')
# Decode escape sequences only in the small source-generated PNG literals.
def palette_png():
 raw=bytearray()
 for y in range(32):
  raw.append(0)
  for x in range(32):raw.extend((190,205,224,255) if x<8 else (53,78,113,255) if x<16 else (32,41,60,255) if x<24 else (205,167,136,255))
 def c(t,v):return struct.pack('>I',len(v))+t+v+struct.pack('>I',zlib.crc32(t+v)&0xffffffff)
 return bytes([137,80,78,71,13,10,26,10])+c(b'IHDR',struct.pack('>IIBBBBB',32,32,8,6,0,0,0))+c(b'IDAT',zlib.compress(raw))+c(b'IEND',b'')
textures=[]
for name,data,w,h in [('dark_moon.png',(ROOT/'src/main/resources/assets/gungang/textures/item/dark_moon.png').read_bytes(),512,2048),('rig_palette.png',palette_png(),32,32)]:
 (OUT/name).write_bytes(data)
 # PNG header supplies the real dimensions.
 w,h=struct.unpack('>II',data[16:24])
 textures.append(dict(name=name,id=str(len(textures)),uuid=uid(),width=w,height=h,uv_width=w,uv_height=h,source='data:image/png;base64,'+base64.b64encode(data).decode(),relative_path=name))
elements=[];groups={};tree=[]
def group(name,origin=(0,0,0)):
 g=dict(name=name,origin=list(origin),rotation=[0,0,0],uuid=uid(),export=True,isOpen=True,visibility=True,children=[]);groups[name]=g;tree.append(g);return g
def cube(g,name,lo,hi,palette):
 e=dict(name=name,type='cube',uuid=uid(),from_=lo,to=hi,origin=g['origin'],rotation=[0,0,0],box_uv=False,rescale=False,autouv=0,visibility=True,export=True,color=palette,faces={side:dict(uv=[palette*8,0,palette*8+8,8],texture=1) for side in ['north','east','south','west','up','down']})
 e['from']=e.pop('from_');elements.append(e);g['children'].append(e['uuid'])
body=group('body',[0,12,0]);cube(body,'torso',[-4,12,-2],[4,24,2],1)
head=group('head',[0,24,0]);cube(head,'head',[-4,24,-4],[4,32,4],3)
# A small front visor makes the viewing direction (-Z) unambiguous.
cube(head,'front_visor',[-3,27,-4.1],[3,29,-4.02],2)
for name,x in [('right_leg',-2),('left_leg',2)]:
 g=group(name,[x,12,0]);cube(g,name,[x-2,0,-2],[x+2,12,2],2)
for side in ['right','left']:
 g=group(side+'_upper_arm');cube(g,side+'_upper_arm',[-1.7,-6,-1.7],[1.7,0,1.7],1)
 g=group(side+'_forearm');cube(g,side+'_forearm',[-1.4,-6,-1.4],[1.4,0,1.4],0)
 g=group(side+'_hand');cube(g,side+'_hand',[-1.35,-.9,-1.35],[1.35,.9,1.35],3)
weapon=group('weapon')
verts=[];uv=[];faces=[]
for line in (ROOT/'src/main/resources/assets/gungang/models/dark_moon.obj').read_text().splitlines():
 a=line.split()
 if not a:continue
 if a[0]=='v':verts.append([(float(n)-.5)*16 for n in a[1:4]])
 elif a[0]=='vt':uv.append(list(map(float,a[1:3])))
 elif a[0]=='f':faces.append([tuple(int(n) if n else 0 for n in token.split('/')) for token in a[1:]])
mesh=dict(name='Dark Moon Greatsword',type='mesh',uuid=uid(),origin=[0,0,0],rotation=[0,0,0],vertices={'v'+str(i):v for i,v in enumerate(verts)},faces={})
w,h=textures[0]['width'],textures[0]['height']
for i,face in enumerate(faces):
 ids=['v'+str(a[0]-1) for a in face]
 mesh['faces']['f'+str(i)]={'vertices':ids,'uv':{key:[uv[a[1]-1][0]*w,(1-uv[a[1]-1][1])*h] for key,a in zip(ids,face)},'texture':0}
elements.append(mesh);weapon['children'].append(mesh['uuid'])
# Pose = hand grip world position, sword XYZ degrees. Character faces -Z; player-right is -X.
idle=([0,18,-6],[-15,0,0])
right=([0,17.5,-5],[-98,60,0]);left=([0,17.5,-5],[-98,-60,0])
clips={
'idle_twohand':[(0,*idle),(2,*idle)],
'attack_1':[(0,*idle),(.12,[0,21.2,-5],[-70,62,0]),(.36,[0,17.7,-5],[-97,-57,0]),(.45,*left),(.75,*left)],
'attack_2':[(0,*left),(.12,[0,21.2,-5],[-70,-62,0]),(.36,[0,17.7,-5],[-97,57,0]),(.45,*right),(.75,*right)],
'attack_3':[(0,*right),(.2,[0,25,-4],[25,0,0]),(.32,[0,26,-4],[15,0,0]),(.46,[0,19,-6],[-95,0,0]),(.6,[0,19,-6],[-105,0,0]),(.9,[0,19,-6],[-105,0,0])]
}
if not FIRST_PERSON:
 # Third-person overhead cut: upper-right preparation into a diagonal
 # leftward follow-through, still stopping in front of the torso.
 clips['attack_3']=[(0,*right),(.2,[0,25,-4],[25,28,20]),
  (.32,[0,26,-4],[15,28,20]),(.46,[0,19.8,-6],[-92,-12,20]),
  (.6,[0,19,-6],[-105,-32,20]),(.9,[0,19,-6],[-105,-32,20])]
# Longer anticipation, brief acceleration, then a slower follow-through.
# Keep clip lengths and the final 0.3-second combo holds unchanged.
for name in ('attack_1','attack_2'):
 clips[name]=[(.22 if t==.12 else t,p,r) for t,p,r in clips[name]]
clips['attack_3']=[(.28 if t==.2 else .40 if t==.32 else .52 if t==.46 else t,p,r) for t,p,r in clips['attack_3']]
max_error=0
swing=group('shoulder_swing',[0,22,0])
def pose_at(keys,t):
 for a,b in zip(keys,keys[1:]):
  if t<=b[0]+1e-8:
   f=max(0,min(1,(t-a[0])/(b[0]-a[0])));f=f*f*(3-2*f)
   return [[a[j][k]*(1-f)+b[j][k]*f for k in range(3)] for j in [1,2]]
 return keys[-1][1:]
def elbow_drop(t):
 f=max(0,min(1,(t-.28)/.12));return f*f*(3-2*f)
def transforms(p,r,extension=0,yaw=0,drop=0):
 # Keep both hands on one rigid grip. Extend the weapon until the farther
 # wrist reaches 91% of arm length, preserving a safe bend in both elbows.
 p=list(p)
 grips=[('right',-1,[0,1,0]),('left',1,[0,-2.4,0])]
 limits=[]
 for side,sign,offset in grips:
  q=rotate(offset,r)
  radial=(p[0]+q[0]-sign*5)**2+(p[1]+q[1]-22)**2
  assert radial<10.9**2
  limits.append(-math.sqrt(10.9**2-radial)-q[2])
 p[2]=max(limits)
 if extension:
  # Intersect the two wrist-reach circles in the horizontal plane. This
  # extends BOTH arms equally without stretching limbs or releasing the grip.
  centers=[];radii=[]
  for side,sign,offset in grips:
   q=rotate(offset,r)
   centers.append([sign*5-q[0],-q[2]])
   reach=11.75-.75*drop if side=='right' else 11.75
   radii.append(math.sqrt(reach**2-(p[1]+q[1]-22)**2))
  a,b=centers;dx=b[0]-a[0];dz=b[1]-a[1];distance=math.hypot(dx,dz)
  along=(radii[0]**2-radii[1]**2+distance**2)/(2*distance)
  height=math.sqrt(max(0,radii[0]**2-along**2))
  mid=[a[0]+along*dx/distance,a[1]+along*dz/distance]
  candidates=[[mid[0]+sign*height*(-dz)/distance,mid[1]+sign*height*dx/distance] for sign in [-1,1]]
  target=min(candidates,key=lambda v:v[1])
  p[0]=p[0]*(1-extension)+target[0]*extension
  p[2]=p[2]*(1-extension)+target[1]*extension
 result={'weapon':(p,r),'shoulder_swing':([0,22,0],[0,yaw,0])}
 for side,sign,offset in grips:
  shoulder=[sign*5,22,0];hand=add(p,rotate(offset,r));delta=sub(hand,shoulder);d=length(delta)
  assert d<11.99,(side,d,p,r)
  axis=unit(delta);pole=[sign*(.35-.20*drop),-1,.15*(1-drop)] if side=='right' else [sign*.35,-1,.15]
  normal=unit(sub(pole,mul(axis,dot(pole,axis))))
  elbow=add(add(shoulder,mul(axis,d/2)),mul(normal,math.sqrt(36-d*d/4)))
  result[side+'_upper_arm']=(shoulder,down_rotation(sub(elbow,shoulder)))
  result[side+'_forearm']=(elbow,down_rotation(sub(hand,elbow)))
  result[side+'_hand']=(hand,r)
  for origin,rotation,target in [(shoulder,result[side+'_upper_arm'][1],elbow),(elbow,result[side+'_forearm'][1],hand)]:
   error=length(sub(add(origin,rotate([0,-6,0],rotation)),target));assert error<1e-6,error
 return result
animations=[]
def animation(name,keys,length_,loop):
 anim=dict(uuid=uid(),name=name,loop=loop,override=True,length=length_,snapping=40,anim_time_update='',blend_weight='',animators={})
 times=sorted(set([round(i*.025,4) for i in range(round(length_*40)+1)]+[k[0] for k in keys]))
 previous={}
 for t in times:
  p,r=pose_at(keys,t)
  # Horizontal cutting comes from the torso/shoulders, not twisting the
  # wrists around a stationary grip. Both arms and the sword share this pivot.
  yaw=r[1];r=[r[0],0,r[2]]
  extension=0 if name=='idle_twohand' else min(1,t/.22) if name in ('attack_1','combo_preview') else 1
  extension=extension*extension*(3-2*extension)
  slash_time=t if name=='attack_3' else t-1.5 if name=='combo_preview' else -1
  if FIRST_PERSON and (name=='idle_twohand' or name in ('attack_1','combo_preview') and t<.22):
   amount=1 if name=='idle_twohand' else 1-extension
   r=blade_roll(r,90*amount)
  if slash_time>=0:
   roll=min(1,slash_time/.2);roll=90*roll*roll*(3-2*roll)
   # Roll about the blade's LOCAL long axis, retaining its swing direction.
   axes=[rotate(rotate(axis,[0,roll,0]),r) for axis in ([1,0,0],[0,1,0],[0,0,1])]
   r=[math.degrees(math.atan2(axes[1][2],axes[2][2])),math.degrees(math.asin(max(-1,min(1,-axes[0][2])))),math.degrees(math.atan2(axes[0][1],axes[0][0]))]
  posed=transforms(p,r,extension,yaw,elbow_drop(slash_time) if slash_time>=0 else 0)
  if slash_time>=0:
   # During the overhead cut, align wrists with the forearms instead of
   # forcing both wrists to copy the blade's pitched/rolled orientation.
   # Finish the alignment before the downward stroke begins at 0.40 s.
   wrist=min(1,max(0,slash_time/.28));wrist=wrist*wrist*(3-2*wrist)
   for side in ('right','left'):
    hand_pos,hand_rot=posed[side+'_hand']
    forearm_rot=posed[side+'_forearm'][1]
    target=[v+360*round((hand_rot[i]-v)/360) for i,v in enumerate(forearm_rot)]
    posed[side+'_hand']=(hand_pos,[a+(b-a)*wrist for a,b in zip(hand_rot,target)])
  for bone,(position,rotation) in posed.items():
   # Unwrap Euler seams so interpolation never takes a full turn.
   if bone in previous:
    rotation=[v+360*round((previous[bone][i]-v)/360) for i,v in enumerate(rotation)]
   previous[bone]=rotation
   animator=anim['animators'].setdefault(groups[bone]['uuid'],dict(name=bone,type='bone',keyframes=[]))
   for channel,values in [('position',position),('rotation',rotation)]:
    animator['keyframes'].append(dict(uuid=uid(),channel=channel,time=t,color=-1,interpolation='linear',data_points=[dict(zip(['x','y','z'],[round(v,6) for v in values]))]))
 return anim
for name,keys in clips.items():animations.append(animation(name,keys,keys[-1][0],'loop' if name=='idle_twohand' else 'hold'))
combo=[];offset=0
for name in ['attack_1','attack_2','attack_3']:
 for t,p,r in clips[name]:
  if combo and t==0:continue
  combo.append((round(offset+t,4),p,r))
 offset+=clips[name][-1][0]
animations.append(animation('combo_preview',combo,round(offset,4),'hold'))
# Store the idle pose as the editable rest pose as well, so opening in Edit mode is useful.
rest=transforms(idle[0],blade_roll(idle[1],90) if FIRST_PERSON else idle[1])
for bone,(position,rotation) in rest.items():
 g=groups[bone];g['origin']=position;g['rotation']=rotation
 for element in elements:
  if element['uuid'] not in g['children']:continue
  element['origin']=position
  if element.get('type')=='mesh':pass # Mesh vertices are local to their origin, unlike cube bounds.
  else:
   element['from']=add(element['from'],position);element['to']=add(element['to'],position)
 for anim in animations:
  for key in anim['animators'][g['uuid']]['keyframes']:
   values=key['data_points'][0];base=position if key['channel']=='position' else rotation
   for axis,v in zip(['x','y','z'],base):values[axis]=round(values[axis]-v,6)
# Legacy 4.10 keyframes use inverted position X and rotation X/Y.
# Blockbench 5 converts these on import; older versions apply them directly.
for anim in animations:
 for animator in anim['animators'].values():
  for key in animator['keyframes']:
   for point in key['data_points']:
    if key['channel'] in ('position','rotation'):point['x']=-point['x']
    if key['channel']=='rotation':point['y']=-point['y']
# A common shoulder pivot preserves grip order throughout interpolated frames.
children=[g for g in tree if g['name'] in rest and g is not swing or g['name']=='body']
swing['children']=children
tree=[g for g in tree if g not in children]
# Short, animated ribbons follow the swept blade, retaining only 0.15 seconds.
# Separate scale-keyed frames keep the effect editable in vanilla Blockbench.
def trail_png():
 raw=b'\x00'+bytes([190,225,255,85])
 def c(t,v):return struct.pack('>I',len(v))+t+v+struct.pack('>I',zlib.crc32(t+v)&0xffffffff)
 return bytes([137,80,78,71,13,10,26,10])+c(b'IHDR',struct.pack('>IIBBBBB',1,1,8,6,0,0,0))+c(b'IDAT',zlib.compress(raw))+c(b'IEND',b'')
textures.append(dict(name='blade_trail.png',id=str(len(textures)),uuid=uid(),width=1,height=1,uv_width=1,uv_height=1,source='data:image/png;base64,'+base64.b64encode(trail_png()).decode()))
def blade_edge(keys,t,overhead=False):
 p,r=pose_at(keys,t);yaw=r[1];r=[r[0],0,r[2]]
 p,_=transforms(p,r,1,drop=elbow_drop(t) if overhead else 0)['weapon']
 return [add([0,22,0],rotate(sub(add(p,rotate([0,y,0],r)),[0,22,0]),[0,yaw,0])) for y in (5,32)]
for attack,start,end,offset in [('attack_1',.22,.45,0),('attack_2',.22,.45,.75),('attack_3',.40,.6,1.5)]:
 for frame in range(math.ceil(start*40),math.ceil((end+.15)*40)):
  t=frame/40;lo=max(start,t-.15);hi=min(end,t)
  if hi<=lo:continue
  g=group('trail_'+attack+'_'+str(frame))
  vertices={};ribbon_faces={}
  for j in range(7):
   for k,v in enumerate(blade_edge(clips[attack],lo+(hi-lo)*j/6,attack=='attack_3')):vertices[f'{j}_{k}']=v
  for j in range(6):
   ids=[f'{j}_0',f'{j}_1',f'{j+1}_1',f'{j+1}_0']
   for side in range(2):
    order=ids if side==0 else list(reversed(ids))
    ribbon_faces[f'{j}_{side}']=dict(vertices=order,uv={v:[.5,.5] for v in order},texture=2)
  e=dict(name=g['name'],type='mesh',uuid=uid(),origin=[0,0,0],rotation=[0,0,0],vertices=vertices,faces=ribbon_faces)
  elements.append(e);g['children'].append(e['uuid'])
  for anim in animations:
   events=[(0,0)]
   if anim['name'] in (attack,'combo_preview'):
    shift=offset if anim['name']=='combo_preview' else 0
    events.extend([(round(t+shift,4),1),(round(t+.025+shift,4),0)])
   anim['animators'][g['uuid']]=dict(name=g['name'],type='bone',keyframes=[dict(uuid=uid(),channel='scale',time=time,interpolation='step',data_points=[dict(x=value,y=value,z=value)]) for time,value in events])
if FIRST_PERSON:
 # Camera is at (0,0,0), looking toward -Z. Move the complete arm rig to
 # the lower-right of that view, retaining the original attack timings.
 shift=[5.5,-28,0]
 def move_groups(nodes):
  for g in nodes:
   if not isinstance(g,dict):continue
   g['origin']=add(g['origin'],shift)
   move_groups(g.get('children',[]))
 move_groups(tree)
 hidden={g['uuid'] for g in (body,head,groups['right_leg'],groups['left_leg'])}
 hidden_elements={i for g in (body,head,groups['right_leg'],groups['left_leg']) for i in g['children']}
 for e in elements:
  e['origin']=add(e.get('origin',[0,0,0]),shift)
  if e.get('type')=='cube':
   e['from']=add(e['from'],shift);e['to']=add(e['to'],shift)
  if e['uuid'] in hidden_elements:e['visibility']=False
name='Dark_Moon_FirstPerson_v4' if FIRST_PERSON else 'Dark_Moon_TwoHand_Combo_v12'
project=dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=name,model_identifier='dark_moon_firstperson' if FIRST_PERSON else 'dark_moon_twohand',resolution=dict(width=512,height=2048),elements=elements,outliner=tree,textures=textures,animations=animations)
path=OUT/(name+'.bbmodel');path.write_text(json.dumps(project,ensure_ascii=False,separators=(',',':')),encoding='utf-8')
for anim in animations[1:4]:
 for bone in anim['animators'].values():
  for channel in ['position','rotation']:
   k=[v for v in bone['keyframes'] if v['channel']==channel]
   if not k:continue
   a=min(k,key=lambda q:abs(q['time']-(anim['length']-.3)));assert a['data_points']==k[-1]['data_points'],(anim['name'],bone['name'])
print(path.resolve());print(len(faces),'sword faces;',len(animations),'animations; IK endpoints and 0.3-second final holds verified.')
