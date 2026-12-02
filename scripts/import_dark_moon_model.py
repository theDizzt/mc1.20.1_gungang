import bpy,json,pathlib
from mathutils import Vector
root=pathlib.Path(__file__).resolve().parent.parent;out=root/'src/main/resources/assets/gungang';
bpy.ops.wm.open_mainfile(filepath=str(root/'models/dark_moon/model/Dark_Moon.blend'))
objects=[o for o in bpy.data.objects if o.type=='MESH']
points=[o.matrix_world@v.co for o in objects for v in o.data.vertices]
lo=[min(v[i] for v in points) for i in range(3)];hi=[max(v[i] for v in points) for i in range(3)];print('BOUNDS',lo,hi)
image=bpy.data.images.get('Dark Moon • frost and tarnish');print('PACKED',bool(image.packed_file))
image.scale(512,2048)
image.filepath_raw=str(out/'textures/item/dark_moon.png');image.file_format='PNG';image.save()
# Blender +Z becomes item +Y; grip pivot is halfway down the handle (top of source model).
scale=2.4/(hi[2]-lo[2]);pivot=hi[2]-.8
lines=['o dark_moon','usemtl dark_moon'];offset=0
for o in objects:
 bpy.context.view_layer.objects.active=o
 mod=o.modifiers.new('Game mesh budget','DECIMATE');mod.ratio=.12
 deps=bpy.context.evaluated_depsgraph_get();obj=o.evaluated_get(deps);mesh=obj.to_mesh();mesh.calc_loop_triangles()
 uv=mesh.uv_layers.active
 for tri in mesh.loop_triangles:
  for li in tri.loops:
   loop=mesh.loops[li];v=o.matrix_world@mesh.vertices[loop.vertex_index].co;n=o.matrix_world.to_3x3()@loop.normal
   # Sword tip points up from the grip.
   lines.append(f'v {v.x*scale+.5:.6f} {(pivot-v.z)*scale+.5:.6f} {v.y*scale+.5:.6f}')
   tex=uv.data[li].uv if uv else (0,0);lines.append(f'vt {tex[0]:.6f} {tex[1]:.6f}')
   lines.append(f'vn {n.x:.6f} {-n.z:.6f} {n.y:.6f}')
  lines.append('f '+' '.join(f'{offset+i}/{offset+i}/{offset+i}' for i in (1,2,3)));offset+=3
 obj.to_mesh_clear()
print('TRIANGLES',offset//3)
display={'gui':{'rotation':[0,0,-35],'translation':[0,-5,0],'scale':[.4,.4,.4]},'ground':{'translation':[0,6,0],'scale':[.3,.3,.3]},'fixed':{'scale':[.5,.5,.5]},'thirdperson_righthand':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[1,1,1]},'thirdperson_lefthand':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[1,1,1]},'firstperson_righthand':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[.8,.8,.8]},'firstperson_lefthand':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[.8,.8,.8]}}
for i,kd in enumerate(['1 1 1','.20 .13 .30','.35 .48 1','.8 .08 .18']):
 name='dark_moon'+('' if i==0 else '_'+str(i))
 (out/'models'/f'{name}.obj').write_text('mtllib '+name+'.mtl\n'+'\n'.join(lines)+'\n',encoding='utf-8')
 (out/'models'/f'{name}.mtl').write_text(f'newmtl dark_moon\nKd {kd}\nd 1\nmap_Kd gungang:item/dark_moon\n',encoding='utf-8')
 model={'loader':'forge:obj','model':f'gungang:models/{name}.obj','automatic_culling':False,'flip_v':True,'render_type':'minecraft:cutout','textures':{'particle':'gungang:item/dark_moon'},'display':display}
 if i==0:model['overrides']=[{'predicate':{'gungang:moon':j},'model':f'gungang:item/dark_moon_{j}'} for j in (1,2,3)]
 (out/'models/item'/f'{name}.json').write_text(json.dumps(model,indent=2),encoding='utf-8')
