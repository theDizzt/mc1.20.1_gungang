import fs from 'node:fs/promises';
export async function convert(source,root){
 const data=await fs.readFile(source),jsonSize=data.readUInt32LE(12),g=JSON.parse(data.subarray(20,20+jsonSize)),bin=data.subarray(28+jsonSize);
 const a=root+'/src/main/resources/assets/gungang';
 const view=i=>{const v=g.bufferViews[i];return bin.subarray(v.byteOffset||0,(v.byteOffset||0)+v.byteLength);};
 function accessor(i){const x=g.accessors[i],v=g.bufferViews[x.bufferView],n={SCALAR:1,VEC2:2,VEC3:3,VEC4:4}[x.type],bytes={5126:4,5125:4,5123:2,5121:1}[x.componentType],out=[];
  for(let j=0;j<x.count;j++){const row=[];for(let k=0;k<n;k++){const off=(v.byteOffset||0)+(x.byteOffset||0)+j*(v.byteStride||bytes*n)+k*bytes;row.push(x.componentType===5126?bin.readFloatLE(off):x.componentType===5125?bin.readUInt32LE(off):x.componentType===5123?bin.readUInt16LE(off):bin[off]);}out.push(row);}return out;
 }
 const identity=[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1];
 const mul=(a,b)=>Array.from({length:16},(_,i)=>{let s=0;for(let k=0;k<4;k++)s+=a[k*4+i%4]*b[Math.floor(i/4)*4+k];return s;});
 const transform=(v,m,w)=>[0,1,2].map(i=>v[0]*m[i]+v[1]*m[4+i]+v[2]*m[8+i]+w*m[12+i]);
 const parts=[];
 function walk(i,parent){const n=g.nodes[i],m=mul(parent,n.matrix||identity);if(n.mesh!==undefined)for(const p of g.meshes[n.mesh].primitives)parts.push({p:accessor(p.attributes.POSITION).map(v=>transform(v,m,1)),n:accessor(p.attributes.NORMAL).map(v=>{const q=transform(v,m,0),l=Math.hypot(...q);return q.map(x=>x/l);}),uv:accessor(p.attributes.TEXCOORD_0),f:accessor(p.indices).flat(),material:p.material});for(const c of n.children||[])walk(c,m);}
 for(const i of g.scenes[g.scene||0].nodes)walk(i,identity);
 let lo=[Infinity,Infinity,Infinity],hi=[-Infinity,-Infinity,-Infinity];for(const p of parts)for(const v of p.p)for(let i=0;i<3;i++){lo[i]=Math.min(lo[i],v[i]);hi[i]=Math.max(hi[i],v[i]);}
 // Original GLB uses Z-up after its scene transforms. Stand its longest axis upright.
 const up=hi.map((x,i)=>x-lo[i]).indexOf(Math.max(...hi.map((x,i)=>x-lo[i])));
 const turn=v=>up===1?v:up===2?[v[0],v[2],-v[1]]:[-v[1],v[0],v[2]];
 for(const p of parts){p.p=p.p.map(turn);p.n=p.n.map(turn);}
 lo=[Infinity,Infinity,Infinity];hi=[-Infinity,-Infinity,-Infinity];for(const p of parts)for(const v of p.p)for(let i=0;i<3;i++){lo[i]=Math.min(lo[i],v[i]);hi[i]=Math.max(hi[i],v[i]);}
 const scale=3/Math.max(hi[0]-lo[0],hi[2]-lo[2]),center=[(hi[0]+lo[0])/2,lo[1],(hi[2]+lo[2])/2];
 let lines=['mtllib broadcast_tower.mtl'],offset=1;
 for(const [i,p] of parts.entries()){lines.push('o tower_'+i,'usemtl material_'+p.material);for(const v of p.p)lines.push('v '+v.map((x,j)=>((x-center[j])*scale+(j===1?0:.5)).toFixed(7)).join(' '));for(const v of p.uv)lines.push('vt '+v[0]+' '+(1-v[1]));for(const v of p.n)lines.push('vn '+v.join(' '));for(let j=0;j<p.f.length;j+=3)lines.push('f '+p.f.slice(j,j+3).map(v=>[v+offset,v+offset,v+offset].join('/')).join(' '));offset+=p.p.length;}
 await fs.mkdir(root+'/models/broadcast_tower',{recursive:true});await fs.copyFile(source,root+'/models/broadcast_tower/broadcast_tower_game_ready.glb');
 await fs.mkdir(a+'/textures/block',{recursive:true});await fs.writeFile(a+'/models/broadcast_tower.obj',lines.join('\n')+'\n');
 const mtl=[];for(const [i,m] of g.materials.entries()){const image=g.images[g.textures[m.pbrMetallicRoughness.baseColorTexture.index].source],ext=image.mimeType==='image/jpeg'?'jpg':'png';await fs.writeFile(a+'/textures/block/broadcast_tower_'+i+'.'+ext,view(image.bufferView));mtl.push('newmtl material_'+i,'Kd 1 1 1','map_Kd gungang:block/broadcast_tower_'+i);}
 await fs.writeFile(a+'/models/broadcast_tower.mtl',mtl.join('\n')+'\n');
 await fs.writeFile(a+'/models/block/broadcast_tower.json',JSON.stringify({loader:'forge:obj',model:'gungang:models/broadcast_tower.obj',automatic_culling:false,flip_v:true,render_type:'minecraft:cutout',textures:{particle:'gungang:block/broadcast_tower_0'}},null,2));
 await fs.writeFile(a+'/blockstates/broadcast_tower.json',JSON.stringify({variants:{'':{model:'gungang:block/broadcast_tower'}}},null,2));
 await fs.mkdir(root+'/src/main/resources/META-INF/licenses',{recursive:true});
 await fs.writeFile(root+'/src/main/resources/META-INF/licenses/broadcast_tower.txt',g.asset.extras.title+'\nAuthor: '+g.asset.extras.author+'\nLicense: '+g.asset.extras.license+'\nSource: '+g.asset.extras.source+'\nChanges: GLB converted to OBJ, reoriented upright and scaled to a 3x3-block footprint (about 15 blocks tall); base-color textures retained; normal/metallic maps omitted.\n');
 return {vertices:offset-1,triangles:parts.reduce((n,p)=>n+p.f.length/3,0),bounds:[lo,hi],height:(hi[1]-lo[1])*scale};
}
