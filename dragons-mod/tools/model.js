// Box-model kit for the dragons: bones + cubes designed in absolute coordinates, automatic UV packing,
// procedural 3D texturing, keyframe animations, and a software renderer for previews.
//
// Design space: model units (1/16 block before the renderer's scale), y UP, ground at y = 0, the dragon faces -z.
// Exported (Minecraft model space): y DOWN, ground at y = 24, offsets relative to the parent bone's pivot.
// Rotations are Minecraft's: degrees about x / y / z, applied Z * Y * X; +x rotation = front end down / back end up.
'use strict';
const png = require('./png');

const DEG = Math.PI / 180;

function hash3(x, y, z, salt = 0) {
	let h = (Math.imul(x | 0, 374761393) + Math.imul(y | 0, 668265263) + Math.imul(z | 0, 1440662683) + Math.imul(salt | 0, 362437)) >>> 0;
	h = Math.imul(h ^ (h >>> 13), 1274126177) >>> 0;
	h = Math.imul(h ^ (h >>> 16), 2246822519) >>> 0;
	return ((h ^ (h >>> 13)) >>> 0) / 4294967296;
}
const clamp = (v, a, b) => v < a ? a : v > b ? b : v;
const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
const smooth = (a, b, x) => { const t = clamp((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); };

// ---- model ----------------------------------------------------------------------------------------------

class Model {
	constructor({ texWidth = 256, density = 2 } = {}) {
		this.bones = [];
		this.map = new Map();
		this.texWidth = texWidth;
		this.density = density;
	}

	/** pivot: absolute design position; rot: rest rotation in degrees (Minecraft convention). */
	bone(name, parent, pivot, rot = [0, 0, 0]) {
		if (this.map.has(name)) throw new Error('duplicate bone ' + name);
		if (parent && !this.map.has(parent)) throw new Error('unknown parent ' + parent + ' for ' + name);
		const b = { name, parent, pivot, rot, cubes: [] };
		this.bones.push(b);
		this.map.set(name, b);
		return name;
	}

	/** from: absolute design min corner (y up), size [w, h, d] (integers). opts: inflate, top (only the upward face, for membranes). */
	box(bone, from, size, mat, opts = {}) {
		const b = this.map.get(bone);
		if (!b) throw new Error('unknown bone ' + bone);
		if (size.some(v => v !== Math.round(v) || v < 0)) throw new Error('box sizes must be whole: ' + bone + ' ' + size);
		b.cubes.push({ bone: b, from, size, mat, inflate: opts.inflate || 0, top: !!opts.top, opts });
	}

	/** Minecraft absolute pivot (y down). */
	mcPivot(b) { return [b.pivot[0], 24 - b.pivot[1], b.pivot[2]]; }

	/** Local offset of a bone relative to its parent (Minecraft space). */
	offset(b) {
		const p = this.mcPivot(b);
		if (!b.parent) return p;
		const q = this.mcPivot(this.map.get(b.parent));
		return [p[0] - q[0], p[1] - q[1], p[2] - q[2]];
	}

	/** Cube origin in the bone's local Minecraft space. */
	origin(c) {
		const p = c.bone.pivot;
		return [c.from[0] - p[0], p[1] - c.from[1] - c.size[1], c.from[2] - p[2]];
	}

	pack() {
		const cubes = [];
		for (const b of this.bones) for (const c of b.cubes) {
			const [w, h, d] = c.size;
			if (c.top) { c.bw = w; c.bh = d; } else { c.bw = 2 * (d + w); c.bh = d + h; }
			cubes.push(c);
		}
		cubes.sort((a, b) => b.bh - a.bh || b.bw - a.bw);
		let x = 0, y = 0, shelf = 0;
		for (const c of cubes) {
			if (c.bw > this.texWidth) throw new Error('cube too wide for the texture: ' + c.bone.name);
			if (x + c.bw > this.texWidth) { y += shelf; x = 0; shelf = 0; }
			c.slot = [x, y];
			// a top-only cube shows just the DOWN face, whose slot starts d to the right of texOffs
			c.uv = c.top ? [x - c.size[2], y] : [x, y];
			x += c.bw;
			shelf = Math.max(shelf, c.bh);
		}
		const used = y + shelf;
		let h = 16;
		while (h < used) h *= 2;
		this.texHeight = h;
		return { width: this.texWidth, height: h, used };
	}

	/** Faces of a cube as vanilla builds them: [{dir, verts (local, Minecraft), uv: [u1, v1, u2, v2]}]. */
	faces(c) {
		let [x0, y0, z0] = this.origin(c);
		const [w, h, d] = c.size, g = c.inflate;
		let x1 = x0 + w, y1 = y0 + h, z1 = z0 + d;
		x0 -= g; y0 -= g; z0 -= g; x1 += g; y1 += g; z1 += g;
		const v7 = [x0, y0, z0], v0 = [x1, y0, z0], v1 = [x1, y1, z0], v2 = [x0, y1, z0];
		const v3 = [x0, y0, z1], v4 = [x1, y0, z1], v5 = [x1, y1, z1], v6 = [x0, y1, z1];
		const [u, v] = c.uv;
		const f4 = u, f5 = u + d, f6 = u + d + w, f7 = u + d + w + w, f8 = u + d + w + d, f9 = u + d + w + d + w;
		const f10 = v, f11 = v + d, f12 = v + d + h;
		const all = [
			{ dir: 'down', verts: [v4, v3, v7, v0], uv: [f5, f10, f6, f11], n: [0, -1, 0] },
			{ dir: 'up', verts: [v1, v2, v6, v5], uv: [f6, f11, f7, f10], n: [0, 1, 0] },
			{ dir: 'west', verts: [v7, v3, v6, v2], uv: [f4, f11, f5, f12], n: [-1, 0, 0] },
			{ dir: 'north', verts: [v0, v7, v2, v1], uv: [f5, f11, f6, f12], n: [0, 0, -1] },
			{ dir: 'east', verts: [v4, v0, v1, v5], uv: [f6, f11, f8, f12], n: [1, 0, 0] },
			{ dir: 'south', verts: [v3, v4, v5, v6], uv: [f8, f11, f9, f12], n: [0, 0, 1] },
		];
		return c.top ? all.filter(f => f.dir === 'down') : all;
	}

	/** Paints the texture(s): mats[name](ctx) -> {c: [r,g,b], a?, glow?: [r,g,b], glow2?: [r,g,b]}. */
	paint(mats) {
		const D = this.density, W = this.texWidth * D, H = this.texHeight * D;
		const tex = png.create(W, H), glow = png.create(W, H), glow2 = png.create(W, H);
		for (const b of this.bones) for (const c of b.cubes) {
			const mat = mats[c.mat];
			if (!mat) throw new Error('unknown material ' + c.mat);
			const mp = this.mcPivot(b);
			for (const f of this.faces(c)) {
				const [u1, v1, u2, v2] = f.uv;
				const ua = Math.min(u1, u2) * D, ub = Math.max(u1, u2) * D, va = Math.min(v1, v2) * D, vb = Math.max(v1, v2) * D;
				// design-space (y up) normal: Minecraft's y is flipped
				const dir = { down: 'up', up: 'down', west: 'west', east: 'east', north: 'north', south: 'south' }[f.dir];
				for (let py = Math.round(va); py < Math.round(vb); py++) for (let px = Math.round(ua); px < Math.round(ub); px++) {
					if (px < 0 || py < 0 || px >= W || py >= H) continue;
					const U = (px + 0.5) / D, V = (py + 0.5) / D;
					const s = (U - u1) / (u2 - u1), t = (V - v1) / (v2 - v1);
					const P = [0, 1, 2].map(k => {
						const top = f.verts[1][k] + (f.verts[0][k] - f.verts[1][k]) * s;
						const bot = f.verts[2][k] + (f.verts[3][k] - f.verts[2][k]) * s;
						return top + (bot - top) * t;
					});
					const p = [P[0] + mp[0], 24 - (P[1] + mp[1]), P[2] + mp[2]];
					const r = mat({ p, dir, cube: c, s, t, px, py, D, from: c.from, size: c.size });
					if (!r) continue;
					const o = (py * W + px) * 4;
					const a = r.a === undefined ? 255 : r.a;
					tex.data[o] = clamp(Math.round(r.c[0]), 0, 255);
					tex.data[o + 1] = clamp(Math.round(r.c[1]), 0, 255);
					tex.data[o + 2] = clamp(Math.round(r.c[2]), 0, 255);
					tex.data[o + 3] = a;
					for (const [img, g] of [[glow, r.glow], [glow2, r.glow2 || r.glow]]) {
						if (!g || a === 0) continue;
						img.data[o] = clamp(Math.round(g[0]), 0, 255);
						img.data[o + 1] = clamp(Math.round(g[1]), 0, 255);
						img.data[o + 2] = clamp(Math.round(g[2]), 0, 255);
						img.data[o + 3] = 255;
					}
				}
			}
		}
		this.tex = tex;
		return { tex, glow, glow2 };
	}

	toJson() {
		return {
			texture: [this.texWidth, this.texHeight],
			bones: this.bones.map(b => ({
				name: b.name,
				parent: b.parent || null,
				pivot: this.offset(b).map(r4),
				rot: b.rot.map(r4),
				cubes: b.cubes.map(c => {
					const o = { uv: c.uv, origin: this.origin(c).map(r4), size: c.size };
					if (c.inflate) o.inflate = c.inflate;
					if (c.top) o.top = true;
					return o;
				}),
			})),
		};
	}
}
const r4 = v => Math.round(v * 10000) / 10000;

// ---- animations ---------------------------------------------------------------------------------------
// A pose = { bone: { r: [x,y,z] degrees added to the rest rotation, ra: absolute rotation, p: [x,y,z] design offset (y up), s: [x,y,z] scale } }.
// anim(model, length, loop, [[time, pose, interp?], ...]) -> channels per bone (relative to rest, Minecraft space).

function anim(model, length, loop, keys, defInterp = 'c') {
	const bones = new Set();
	for (const [, pose] of keys) for (const b of Object.keys(pose)) {
		if (!model.map.has(b)) throw new Error('animation names unknown bone ' + b);
		bones.add(b);
	}
	const out = { length, loop, bones: {} };
	for (const name of bones) {
		const rest = model.map.get(name).rot;
		const ch = { rotation: [], position: [], scale: [] };
		let usesP = false, usesS = false, usesR = false;
		for (const [, pose] of keys) {
			const e = pose[name];
			if (!e) continue;
			if (e.r || e.ra) usesR = true;
			if (e.p) usesP = true;
			if (e.s) usesS = true;
		}
		for (const [t, pose, interp] of keys) {
			const e = pose[name] || {};
			const i = interp || defInterp;
			if (usesR) {
				const r = e.ra ? e.ra.map((v, k) => v - rest[k]) : (e.r || [0, 0, 0]);
				ch.rotation.push([t, ...r.map(r4), i]);
			}
			if (usesP) {
				const p = e.p || [0, 0, 0];
				ch.position.push([t, r4(p[0]), r4(-p[1]), r4(p[2]), i]);
			}
			if (usesS) ch.scale.push([t, ...(e.s || [1, 1, 1]).map(r4), i]);
		}
		for (const k of ['rotation', 'position', 'scale']) if (!ch[k].length) delete ch[k];
		out.bones[name] = ch;
	}
	return out;
}

/** Merges poses (later ones win per bone field; r and p add up). */
function pose(...parts) {
	const out = {};
	for (const part of parts) for (const [b, e] of Object.entries(part)) {
		const cur = out[b] || (out[b] = {});
		if (e.r) cur.r = cur.r ? cur.r.map((v, i) => v + e.r[i]) : [...e.r];
		if (e.p) cur.p = cur.p ? cur.p.map((v, i) => v + e.p[i]) : [...e.p];
		if (e.ra) cur.ra = [...e.ra];
		if (e.s) cur.s = [...e.s];
	}
	return out;
}

// vanilla KeyframeAnimation sampling (for previews)
function catmull(f, a, b, c, d) {
	return 0.5 * (2 * b + (c - a) * f + (2 * a - 5 * b + 4 * c - d) * f * f + (3 * b - a - 3 * c + d) * f * f * f);
}
function sampleChannel(keys, t) {
	let i = 0;
	while (i + 1 < keys.length && keys[i + 1][0] <= t) i++;
	const j = Math.min(keys.length - 1, i + 1);
	const k0 = keys[i], k1 = keys[j];
	const f = j !== i ? clamp((t - k0[0]) / (k1[0] - k0[0]), 0, 1) : 0;
	const out = [0, 0, 0];
	for (let c = 0; c < 3; c++) {
		if (k1[4] === 'l') out[c] = k0[c + 1] + (k1[c + 1] - k0[c + 1]) * f;
		else {
			const a = keys[Math.max(0, i - 1)][c + 1], d = keys[Math.min(keys.length - 1, j + 1)][c + 1];
			out[c] = catmull(f, a, k0[c + 1], k1[c + 1], d);
		}
	}
	return out;
}
/** Pose offsets of an exported animation at time t (seconds). */
function sample(a, t) {
	if (a.loop) t = t % a.length;
	const pose = {};
	for (const [b, ch] of Object.entries(a.bones)) {
		const e = pose[b] = {};
		if (ch.rotation) e.rot = sampleChannel(ch.rotation, t).map(v => v * DEG);
		if (ch.position) e.pos = sampleChannel(ch.position, t);
		if (ch.scale) e.scale = sampleChannel(ch.scale, t);
	}
	return pose;
}

// ---- software renderer (previews) ------------------------------------------------------------------------

const mat4 = {
	ident: () => [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1],
	mul(a, b) {
		const o = new Array(16).fill(0);
		for (let r = 0; r < 4; r++) for (let c = 0; c < 4; c++) for (let k = 0; k < 4; k++) o[r * 4 + c] += a[r * 4 + k] * b[k * 4 + c];
		return o;
	},
	trans: (x, y, z) => [1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z, 0, 0, 0, 1],
	scale: (x, y, z) => [x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0, 0, 0, 0, 1],
	rx: a => { const c = Math.cos(a), s = Math.sin(a); return [1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0, 0, 0, 0, 1]; },
	ry: a => { const c = Math.cos(a), s = Math.sin(a); return [c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, 0, 0, 0, 1]; },
	rz: a => { const c = Math.cos(a), s = Math.sin(a); return [c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]; },
	apply: (m, v) => [m[0] * v[0] + m[1] * v[1] + m[2] * v[2] + m[3], m[4] * v[0] + m[5] * v[1] + m[6] * v[2] + m[7], m[8] * v[0] + m[9] * v[1] + m[10] * v[2] + m[11]],
	dir: (m, v) => [m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[4] * v[0] + m[5] * v[1] + m[6] * v[2], m[8] * v[0] + m[9] * v[1] + m[10] * v[2]],
};

/**
 * Renders the model. view: {yaw, pitch (degrees), size (px), zoom (px per unit), center: [x,y,z] design}, pose from sample().
 * Returns an RGBA image.
 */
function render(model, view, poseOffsets = {}, bg = [40, 44, 52]) {
	const size = view.size || 512, img = png.create(size, size), zb = new Float32Array(size * size).fill(-Infinity);
	for (let i = 0; i < size * size; i++) { img.data[i * 4] = bg[0]; img.data[i * 4 + 1] = bg[1]; img.data[i * 4 + 2] = bg[2]; img.data[i * 4 + 3] = 255; }
	// ground grid
	const mats = new Map();
	for (const b of model.bones) {
		const off = model.offset(b), po = poseOffsets[b.name] || {};
		const pos = po.pos || [0, 0, 0], rot = po.rot || [0, 0, 0], sc = po.scale || [1, 1, 1];
		const r = b.rot.map((v, i) => v * DEG + rot[i]);
		let m = mat4.mul(b.parent ? mats.get(b.parent) : mat4.ident(), mat4.trans(off[0] + pos[0], off[1] + pos[1], off[2] + pos[2]));
		m = mat4.mul(m, mat4.mul(mat4.rz(r[2]), mat4.mul(mat4.ry(r[1]), mat4.rx(r[0]))));
		if (sc[0] !== 1 || sc[1] !== 1 || sc[2] !== 1) m = mat4.mul(m, mat4.scale(sc[0], sc[1], sc[2]));
		mats.set(b.name, m);
	}
	// model space -> renderer (scale -1,-1,1, ground at 0) -> view rotation
	const yaw = (view.yaw || 0) * DEG, pitch = (view.pitch || 0) * DEG;
	const cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
	const ctr = view.center || [0, 20, 0], zoom = view.zoom || 3;
	const toView = v => {
		let x = -v[0] - (-ctr[0]), y = (24 - v[1]) - ctr[1], z = v[2] - ctr[2];
		const x1 = x * cy - z * sy, z1 = x * sy + z * cy;
		const y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;
		return [size / 2 + x1 * zoom, size / 2 - y2 * zoom, z2];
	};
	const L = [0.35, 0.85, -0.4], ll = Math.hypot(...L);
	const tex = model.tex, D = model.density, TW = tex.width, TH = tex.height;
	for (const b of model.bones) {
		const m = mats.get(b.name);
		for (const c of b.cubes) for (const f of model.faces(c)) {
			const pv = f.verts.map(v => toView(mat4.apply(m, v)));
			const nm = mat4.dir(m, f.n);
			const nd = [-nm[0], -nm[1], nm[2]];
			const shade = 0.5 + 0.5 * Math.abs((nd[0] * L[0] + nd[1] * L[1] + nd[2] * L[2]) / ll);
			const [u1, v1, u2, v2] = f.uv;
			const uvs = [[u2, v1], [u1, v1], [u1, v2], [u2, v2]];
			for (const tri of [[0, 1, 2], [0, 2, 3]]) {
				const A = pv[tri[0]], B = pv[tri[1]], C = pv[tri[2]];
				const ta = uvs[tri[0]], tb = uvs[tri[1]], tc = uvs[tri[2]];
				const area = (B[0] - A[0]) * (C[1] - A[1]) - (B[1] - A[1]) * (C[0] - A[0]);
				if (Math.abs(area) < 1e-6) continue;
				const minX = Math.max(0, Math.floor(Math.min(A[0], B[0], C[0]))), maxX = Math.min(size - 1, Math.ceil(Math.max(A[0], B[0], C[0])));
				const minY = Math.max(0, Math.floor(Math.min(A[1], B[1], C[1]))), maxY = Math.min(size - 1, Math.ceil(Math.max(A[1], B[1], C[1])));
				for (let y = minY; y <= maxY; y++) for (let x = minX; x <= maxX; x++) {
					const px = x + 0.5, py = y + 0.5;
					const w0 = ((B[0] - px) * (C[1] - py) - (B[1] - py) * (C[0] - px)) / area;
					const w1 = ((C[0] - px) * (A[1] - py) - (C[1] - py) * (A[0] - px)) / area;
					const w2 = 1 - w0 - w1;
					if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) continue;
					const z = w0 * A[2] + w1 * B[2] + w2 * C[2];
					const o = y * size + x;
					if (z <= zb[o]) continue;
					const U = w0 * ta[0] + w1 * tb[0] + w2 * tc[0], V = w0 * ta[1] + w1 * tb[1] + w2 * tc[1];
					const tx = clamp(Math.floor(U * D), 0, TW - 1), ty = clamp(Math.floor(V * D), 0, TH - 1), to = (ty * TW + tx) * 4;
					if (tex.data[to + 3] < 128) continue;
					zb[o] = z;
					img.data[o * 4] = tex.data[to] * shade;
					img.data[o * 4 + 1] = tex.data[to + 1] * shade;
					img.data[o * 4 + 2] = tex.data[to + 2] * shade;
				}
			}
		}
	}
	return img;
}

/** Lays images out in a grid. */
function sheet(images, cols, bg = [20, 20, 24]) {
	const w = images[0].width, h = images[0].height, rows = Math.ceil(images.length / cols);
	const out = png.create(w * cols, h * rows);
	for (let i = 0; i < out.data.length; i += 4) { out.data[i] = bg[0]; out.data[i + 1] = bg[1]; out.data[i + 2] = bg[2]; out.data[i + 3] = 255; }
	images.forEach((img, i) => {
		const ox = (i % cols) * w, oy = Math.floor(i / cols) * h;
		for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
			const s = (y * w + x) * 4, d = ((oy + y) * out.width + ox + x) * 4;
			for (let k = 0; k < 4; k++) out.data[d + k] = img.data[s + k];
		}
	});
	return out;
}

module.exports = { Model, anim, pose, sample, render, sheet, hash3, clamp, mix, smooth, DEG };
