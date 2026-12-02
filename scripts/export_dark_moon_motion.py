"""Bake the approved Blockbench rigs into small runtime pose tracks (no textures/mesh duplication)."""
from pathlib import Path
import json, math
ROOT=Path(__file__).resolve().parents[1]
NAMES=['shoulder_swing','right_upper_arm','right_forearm','right_hand','left_upper_arm','left_forearm','left_hand','weapon']
def add(a,b):return [x+y for x,y in zip(a,b)]
def sub(a,b):return [x-y for x,y in zip(a,b)]
def mul(a,b):
 x,y,z,w=a;X,Y,Z,W=b
 return [w*X+x*W+y*Z-z*Y,w*Y-x*Z+y*W+z*X,w*Z+x*Y-y*X+z*W,w*W-x*X-y*Y-z*Z]
def rot(q,v):return mul(mul(q,[*v,0]),[-q[0],-q[1],-q[2],q[3]])[:3]
def quat(r):
 q=[0,0,0,1]
 for i in (2,1,0):
  a=math.radians(r[i])/2;axis=[0,0,0,math.cos(a)];axis[i]=math.sin(a);q=mul(q,axis)
 return q
def channel(anim,uuid,kind,t):
 keys=[k for k in anim['animators'].get(uuid,{}).get('keyframes',[]) if k['channel']==kind]
 if not keys:return [0,0,0]
 a=max((k for k in keys if k['time']<=t+1e-7),key=lambda k:k['time'],default=keys[0])
 b=min((k for k in keys if k['time']>=t-1e-7),key=lambda k:k['time'],default=keys[-1])
 f=0 if a['time']==b['time'] else (t-a['time'])/(b['time']-a['time'])
 v=[float(a['data_points'][0][axis])*(1-f)+float(b['data_points'][0][axis])*f for axis in ('x','y','z')]
 v[0]*=-1
 if kind=='rotation':v[1]*=-1
 return v
def export(filename,out):
 data=json.loads((ROOT/'models/dark_moon/blockbench'/filename).read_text(encoding='utf-8'))
 groups={};parents={}
 def walk(nodes,parent=None):
  for g in nodes:
   if isinstance(g,dict):groups[g['name']]=g;parents[g['name']]=parent;walk(g['children'],g['name'])
 walk(data['outliner'])
 tracks=[]
 for anim in data['animations']:
  if anim['name']=='combo_preview':continue
  times=sorted({0,anim['length']}|{k['time'] for a in anim['animators'].values() for k in a['keyframes'] if k['channel']=='rotation'})
  frames=[]
  for t in times:
   cache={}
   def pose(name):
    if name in cache:return cache[name]
    g=groups[name];parent=parents[name]
    r=quat(add(g['rotation'],channel(anim,g['uuid'],'rotation',t)))
    p=add(g['origin'],channel(anim,g['uuid'],'position',t))
    if parent:
     pp,pq=pose(parent);p=add(pp,rot(pq,sub(p,groups[parent]['origin'])));r=mul(pq,r)
    cache[name]=(p,r);return p,r
   frames.append({'time':t,'bones':[[round(v,7) for v in (*pose(n)[0],*pose(n)[1])] for n in NAMES]})
  tracks.append({'name':anim['name'],'length':anim['length'],'frames':frames})
 target=ROOT/'src/main/resources/assets/gungang/motions'/out;target.parent.mkdir(parents=True,exist_ok=True)
 target.write_text(json.dumps({'bones':NAMES,'clips':tracks},separators=(',',':')),encoding='utf-8')
 print(target)
if __name__=='__main__':
 export('Dark_Moon_TwoHand_Combo_v12.bbmodel','dark_moon_third.json')
 export('Dark_Moon_FirstPerson_v4.bbmodel','dark_moon_first.json')
