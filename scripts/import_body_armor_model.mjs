// Import the supplied GLB as a Forge OBJ, preserving node transforms and its embedded texture.
import fs from 'node:fs/promises';
const root = new URL('../', import.meta.url);
const assets = new URL('src/main/resources/assets/gungang/', root);
const file = await fs.readFile(new URL('models/body_armor/usa_mutlicam_vest.glb', root));
if (file.readUInt32LE(0) !== 0x46546c67 || file.readUInt32LE(4) !== 2) throw Error('Expected GLB 2');
let scene, binary;
for (let offset = 12; offset < file.length;) {
    const length = file.readUInt32LE(offset), type = file.readUInt32LE(offset + 4);
    const chunk = file.subarray(offset + 8, offset + 8 + length);
    if (type === 0x4e4f534a) scene = JSON.parse(chunk.toString('utf8'));
    if (type === 0x004e4942) binary = chunk;
    offset += 8 + length;
}
function read(index) {
    const a = scene.accessors[index], v = scene.bufferViews[a.bufferView];
    const width = {SCALAR: 1, VEC2: 2, VEC3: 3}[a.type];
    const [size, method] = {5126: [4, 'readFloatLE'], 5125: [4, 'readUInt32LE'], 5123: [2, 'readUInt16LE'], 5121: [1, 'readUInt8']}[a.componentType];
    return Array.from({length: a.count}, (_, r) => Array.from({length: width}, (_, c) =>
        binary[method]((v.byteOffset || 0) + (a.byteOffset || 0) + r * (v.byteStride || width * size) + c * size)));
}
const identity = [1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1];
function multiply(a, b) {
    return Array.from({length: 16}, (_, i) => {
        const row = i % 4, col = Math.floor(i / 4);
        return [0,1,2,3].reduce((sum, k) => sum + a[k * 4 + row] * b[col * 4 + k], 0);
    });
}
function transform(m, p, w) {
    return [0,1,2].map(r => m[r] * p[0] + m[4+r] * p[1] + m[8+r] * p[2] + m[12+r] * w);
}
const parts = [];
function visit(index, parent) {
    const node = scene.nodes[index];
    if (node.translation || node.rotation || node.scale) throw Error('This source uses matrices; add TRS handling before importing another model');
    const matrix = multiply(parent, node.matrix || identity);
    if (node.mesh !== undefined) for (const p of scene.meshes[node.mesh].primitives) {
        if (p.mode !== undefined && p.mode !== 4) throw Error('Expected triangles');
        parts.push({positions: read(p.attributes.POSITION).map(v => transform(matrix, v, 1)),
            normals: read(p.attributes.NORMAL).map(v => transform(matrix, v, 0)),
            uv: read(p.attributes.TEXCOORD_0), indices: read(p.indices).flat()});
    }
    for (const child of node.children || []) visit(child, matrix);
}
for (const node of scene.scenes[scene.scene || 0].nodes) visit(node, identity);
// Source body pivot is at y=1.5. Keep its original block scale and align that neck pivot
// to the item centre; the wear layer flips Y/Z into Minecraft's humanoid body space.
const lines = ['mtllib body_armor.mtl', 'o multicam_vest', 'usemtl vest'];
let base = 0;
for (const p of parts) {
    for (const [x,y,z] of p.positions) lines.push(`v ${x + .5} ${y - 1.5 + .5} ${z + .5}`);
    for (const uv of p.uv) lines.push(`vt ${uv.join(' ')}`);
    for (const n of p.normals) {
        const length = Math.hypot(...n);
        lines.push(`vn ${n.map(v => v / length).join(' ')}`);
    }
    for (let i = 0; i < p.indices.length; i += 3) lines.push('f ' + p.indices.slice(i, i + 3).map(n => `${base+n+1}/${base+n+1}/${base+n+1}`).join(' '));
    base += p.positions.length;
}
await fs.writeFile(new URL('models/body_armor.obj', assets), lines.join('\n') + '\n');
await fs.writeFile(new URL('models/body_armor.mtl', assets), 'newmtl vest\nKd 1 1 1\nd 1\nmap_Kd gungang:item/body_armor\n');
const image = scene.images[scene.textures[scene.materials[0].pbrMetallicRoughness.baseColorTexture.index].source];
if (image.mimeType !== 'image/png') throw Error('Expected embedded PNG');
const view = scene.bufferViews[image.bufferView];
await fs.writeFile(new URL('textures/item/body_armor.png', assets), binary.subarray(view.byteOffset || 0, (view.byteOffset || 0) + view.byteLength));
const display = {gui: {rotation: [15, -30, 0], translation: [0, 5, 0], scale: [1.25,1.25,1.25]},
    ground: {translation: [0, 5, 0], scale: [.6,.6,.6]}, fixed: {translation: [0, 5, 0]}};
for (const hand of ['firstperson_righthand', 'firstperson_lefthand', 'thirdperson_righthand', 'thirdperson_lefthand']) display[hand] = {scale: [0,0,0]};
await fs.writeFile(new URL('models/item/body_armor.json', assets), JSON.stringify({loader: 'forge:obj', model: 'gungang:models/body_armor.obj',
    automatic_culling: false, flip_v: true, render_type: 'minecraft:cutout', textures: {particle: 'gungang:item/body_armor'}, display}, null, 2) + '\n');
const vertices = parts.flatMap(p => p.positions);
export const summary = {parts: parts.length, vertices: base, min: [0,1,2].map(i => Math.min(...vertices.map(p => p[i]))),
    max: [0,1,2].map(i => Math.max(...vertices.map(p => p[i])))};
