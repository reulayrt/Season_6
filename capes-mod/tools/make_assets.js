// Generates the capes mod's assets: cape textures (4× vanilla's 64×32 cape layout), the dragon capes' animated
// overlay textures, item icons, the slot icon and frame, particle sprites, item models, particle definitions and the
// English lang file. No dependencies: node tools/make_assets.js [--preview]  (--preview writes upscaled sheets to
// %TEMP%\capes_preview).
'use strict';
const fs = require('fs');
const path = require('path');
const os = require('os');
const png = require('./png');

const ROOT = path.join(__dirname, '..', 'src', 'main', 'resources', 'assets', 'capes');
const PREVIEW = process.argv.includes('--preview');
const PREVIEW_DIR = path.join(os.tmpdir(), 'capes_preview');

// ---------------------------------------------------------------------------------------------------------------- math

function rng(seed) { // mulberry32 (an LCG on doubles overflows and repeats: see CLAUDE.md)
	let a = seed >>> 0;
	return () => {
		a = (a + 0x6d2b79f5) >>> 0;
		let t = a;
		t = Math.imul(t ^ (t >>> 15), t | 1);
		t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
		return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
	};
}
function hash2(x, y, s) {
	let h = (Math.imul(x | 0, 374761393) + Math.imul(y | 0, 668265263) + Math.imul(s | 0, 1440662683)) | 0;
	h = Math.imul(h ^ (h >>> 13), 1274126177);
	return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}
const mod = (a, n) => ((a % n) + n) % n;
/** Value noise; px / py > 0 make it repeat every px / py cells. */
function vnoise(x, y, s, px = 0, py = 0) {
	const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
	const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
	const w = (a, b) => hash2(px ? mod(a, px) : a, py ? mod(b, py) : b, s);
	const a = w(xi, yi), b = w(xi + 1, yi), c = w(xi, yi + 1), d = w(xi + 1, yi + 1);
	return a + (b - a) * sx + (c - a) * sy + (a - b - c + d) * sx * sy;
}
function fbm(x, y, s, oct = 4, px = 0, py = 0) {
	let sum = 0, amp = 0.5, f = 1, norm = 0;
	for (let i = 0; i < oct; i++) {
		sum += amp * vnoise(x * f, y * f, s + i * 31, px * f, py * f);
		norm += amp;
		amp *= 0.5;
		f *= 2;
	}
	return sum / norm;
}
const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x));
const smooth = (a, b, x) => { const t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); };
const lerp = (a, b, t) => a + (b - a) * t;
const rgb = (hex) => [(hex >> 16) & 255, (hex >> 8) & 255, hex & 255];
const mix = (a, b, t) => [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)];
const mul = (c, k) => [c[0] * k, c[1] * k, c[2] * k];
const C = (hex) => rgb(hex);

/** Distance from (x, y) to the segment a-b. */
function segDist(x, y, ax, ay, bx, by) {
	const dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
	const t = l2 ? clamp(((x - ax) * dx + (y - ay) * dy) / l2) : 0;
	const qx = ax + t * dx - x, qy = ay + t * dy - y;
	return Math.sqrt(qx * qx + qy * qy);
}

// --------------------------------------------------------------------------------------------------------------- image

function image(w, h) { return png.create(w, h); }
function put(im, x, y, c, a = 255) {
	if (x < 0 || y < 0 || x >= im.width || y >= im.height) return;
	const i = (y * im.width + x) * 4;
	im.data[i] = clamp(Math.round(c[0]), 0, 255);
	im.data[i + 1] = clamp(Math.round(c[1]), 0, 255);
	im.data[i + 2] = clamp(Math.round(c[2]), 0, 255);
	im.data[i + 3] = clamp(Math.round(a), 0, 255);
}
function get(im, x, y) {
	const i = (y * im.width + x) * 4;
	return [im.data[i], im.data[i + 1], im.data[i + 2], im.data[i + 3]];
}
/** Paints w×h at (x0, y0) with f(u, v, px, py) → [r, g, b] or [r, g, b, a] (u, v at pixel centres, 0..1). */
function fill(im, x0, y0, w, h, f) {
	for (let py = 0; py < h; py++) for (let px = 0; px < w; px++) {
		const c = f((px + 0.5) / w, (py + 0.5) / h, px, py);
		put(im, x0 + px, y0 + py, c, c.length > 3 ? c[3] : 255);
	}
}
function save(rel, im) {
	const file = path.join(ROOT, rel);
	fs.mkdirSync(path.dirname(file), { recursive: true });
	png.write(file, im);
}
function json(rel, obj) {
	const file = path.join(ROOT, rel);
	fs.mkdirSync(path.dirname(file), { recursive: true });
	fs.writeFileSync(file, JSON.stringify(obj, null, '\t') + '\n');
}

// ---------------------------------------------------------------------------------------------------- shared patterns
// Face coordinates: u across the outer face (0 = texture left), v down it (0 = collar, 1 = hem). The face is 10 × 16
// cape pixels, so a round shape needs u scaled by ASPECT.
const ASPECT = 10 / 16;

/** Fire: cracks between cooled basalt plates (Voronoi cell borders), wider and hotter towards the hem. */
const CRACK_SEEDS = (() => {
	const r = rng(4242), pts = [];
	while (pts.length < 22) {
		const p = [r(), r() * 1.05 - 0.02];
		if (pts.every(([x, y]) => Math.hypot((x - p[0]) * ASPECT * 1.15, y - p[1]) > 0.11)) pts.push(p);
	}
	return pts;
})();
function crack(u, v) {
	let d1 = 9, d2 = 9;
	for (const [sx, sy] of CRACK_SEEDS) {
		const dx = (u - sx) * ASPECT * 1.15, dy = v - sy, d = Math.sqrt(dx * dx + dy * dy);
		if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) d2 = d;
	}
	const edge = d2 - d1, width = 0.008 + 0.022 * v;
	return 1 - smooth(width * 0.4, width, edge);
}

/** Storm: lightning veins forking down the cape; frame 0 is the base (dim in the cape texture). */
function stormVeins(frame) {
	const segs = [];
	const r = rng(777 + frame * 131), base = rng(777);
	const trunk = (x0, y0, x1, y1, jag, depth, w, br) => {
		// midpoint displacement; the base shape is shared, each frame jitters it a little
		let pts = [[x0, y0], [x1, y1]];
		for (let pass = 0; pass < 5; pass++) {
			const out = [pts[0]];
			for (let i = 1; i < pts.length; i++) {
				const [ax, ay] = pts[i - 1], [bx, by] = pts[i];
				const off = (br() - 0.5) * jag * Math.hypot(bx - ax, by - ay) + (frame ? (r() - 0.5) * jag * 0.35 * Math.hypot(bx - ax, by - ay) : 0);
				out.push([(ax + bx) / 2 + off, (ay + by) / 2 + off * 0.2 * ASPECT]);
				out.push([bx, by]);
			}
			pts = out;
		}
		for (let i = 1; i < pts.length; i++) segs.push([pts[i - 1][0], pts[i - 1][1], pts[i][0], pts[i][1], w]);
		if (depth < 2) {
			for (let i = 4; i < pts.length - 4; i += 6) {
				if (br() < 0.45) {
					const [px, py] = pts[i], dir = br() < 0.5 ? -1 : 1;
					trunk(px, py, clamp(px + dir * (0.18 + br() * 0.25)), Math.min(1.02, py + 0.12 + br() * 0.2), jag, depth + 1, w * 0.6, br);
				}
			}
		}
	};
	trunk(0.45, -0.02, 0.38, 1.02, 1.1, 0, 1.0, base);
	trunk(0.8, 0.08, 0.88, 0.85, 1.1, 1, 0.75, base);
	trunk(0.15, 0.2, 0.06, 0.95, 1.0, 1, 0.7, base);
	return segs;
}
const STORM_BASE = stormVeins(0);
function veinAt(segs, u, v, px, widthK = 1) {
	let best = 0;
	for (const [ax, ay, bx, by, w] of segs) {
		const d = segDist(u * ASPECT, v, ax * ASPECT, ay, bx * ASPECT, by);
		const width = (0.006 * w + px * 0.35) * widthK;
		best = Math.max(best, 1 - smooth(width * 0.5, width * 1.8, d));
		if (best >= 1) break;
	}
	return best;
}
function veinGlow(segs, u, v, reach) {
	let d = 9;
	for (const [ax, ay, bx, by] of segs) d = Math.min(d, segDist(u * ASPECT, v, ax * ASPECT, ay, bx * ASPECT, by));
	return Math.exp(-d / reach);
}

// ---------------------------------------------------------------------------------------------------------- shapes
// A cape isn't a rectangle: it's gathered round the neck (a little over half as wide at the top), falls open over the
// shoulders and ends in a hem of its own (flames, icicles, a jagged bolt, battlements, leaves...). The shape is cut out
// of the texture's alpha (vanilla's cutout cape layer drops the rest; the inner face is its mirror image), and written
// to cape_shapes.txt, from which the renderer cuts the animated capes' glowing layers to the same outline.

/** Width at the collar (of the full 10 pixels) and how far down (face v) it has fallen open to the full width. */
const NECK = 0.5, TAPER_END = 0.62;
/** Half the cape's width at height v, in face u (0.5 = the full width). CapeFx has the same curve (particle spots). */
function taper(v) {
	const t = clamp(v / TAPER_END);
	return 0.5 * (NECK + (1 - NECK) * (1 - Math.pow(1 - t, 1.6)));
}
/** 0 at whole numbers, 1 halfway between. */
const tri = (x) => 1 - Math.abs(2 * mod(x, 1) - 1);
/** A point `len` long hanging at c, `w` either side; k > 1 makes its sides concave (sharper). */
const spike = (u, c, w, len, k = 1) => { const x = Math.abs(u - c) / w; return x < 1 ? len * Math.pow(1 - x, k) : 0; };
/** Straight lines through [u, v] points. */
function polyline(pts, u) {
	for (let i = 1; i < pts.length; i++) if (u <= pts[i][0]) {
		const [a, ha] = pts[i - 1], [b, hb] = pts[i];
		return lerp(ha, hb, (u - a) / (b - a));
	}
	return pts[pts.length - 1][1];
}
/** Whether a point of the outer face (u across from the texture's left, v down from the collar) is cloth. */
function inside(id, u, v) {
	return Math.abs(u - 0.5) <= taper(v) && v <= CAPES[id].hem(u);
}

/**
 * The cape's outline at W×H (texel centres; W / H = 10 / 16, so texels are square), and per texel its distances (face
 * v units, capped) to the sides (the taper and the box's sides) and to the hem: paints use them to run trims and glows
 * along the real edges. at(x, y) → { side, hem, edge (the nearer one), hemV (where the hem is in this column) }.
 */
const FIELDS = new Map();
function field(id, W, H) {
	const key = `${id}:${W}x${H}`;
	if (FIELDS.has(key)) return FIELDS.get(key);
	const mask = new Uint8Array(W * H);
	for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) mask[y * W + x] = inside(id, (x + 0.5) / W, (y + 0.5) / H) ? 1 : 0;
	// cut-outs above this row are the taper's, below it the hem's
	const R = Math.ceil(0.16 * H), split = Math.floor(TAPER_END * 1.05 * H);
	const side = new Float32Array(W * H).fill(R / H), hem = new Float32Array(W * H).fill(R / H);
	for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
		if (!mask[y * W + x]) continue;
		let ds = Math.min(x + 0.5, W - x - 0.5, R), dh = Math.min(H - y - 0.5, R);
		for (let dy = -R; dy <= R; dy++) {
			const yy = y + dy;
			if (yy < 0 || yy >= H) continue;
			for (let dx = -R; dx <= R; dx++) {
				const xx = x + dx;
				if (xx < 0 || xx >= W || mask[yy * W + xx]) continue;
				const d = Math.hypot(dx, dy) - 0.5;
				if (yy < split) { if (d < ds) ds = d; } else if (d < dh) dh = d;
			}
		}
		side[y * W + x] = ds / H;
		hem[y * W + x] = dh / H;
	}
	const f = {
		W, H, mask,
		at(x, y) {
			const i = y * W + x;
			return { side: side[i], hem: hem[i], edge: Math.min(side[i], hem[i]), hemV: CAPES[id].hem((x + 0.5) / W) };
		},
	};
	FIELDS.set(key, f);
	return f;
}

/** Glacius' icicles: [centre, half-width, length], longer towards the middle. */
const ICICLES = (() => {
	const r = rng(1616), out = [];
	for (let i = 0; i < 11; i++) {
		const c = (i + 0.5) / 11 + (r() - 0.5) * 0.03, mid = 1 - Math.abs(c - 0.5) * 1.3;
		out.push([c, 0.032 + r() * 0.025, 0.05 + r() * 0.08 + mid * 0.06]);
	}
	return out;
})();
/** Vorgrath's flame tongues: [centre, half-width, length, where the tip leans (-1..1 of the half-width)]; big tongues and
 * small licks between them. */
const FLAMES = [
	[0.1, 0.14, 0.2, 0.35], [0.36, 0.16, 0.28, -0.3], [0.63, 0.15, 0.24, 0.3], [0.89, 0.13, 0.2, -0.35],
	[0.23, 0.05, 0.11, 0.45], [0.5, 0.05, 0.13, -0.45], [0.76, 0.05, 0.1, 0.45],
];
/** One flame tongue: bulging near the base, drawn out to a thin tip that leans to one side. */
function flameTongue(u, c, w, len, lean) {
	const x = (u - c) / w;
	if (x <= -1 || x >= 1) return 0;
	const k = x < lean ? (x + 1) / (lean + 1) : (1 - x) / (1 - lean);
	return len * (1 - Math.pow(1 - k, 0.75));
}
/** The delver's crystal points: [centre, half-width, length]. */
const DELVER_POINTS = [[0.07, 0.06, 0.06], [0.2, 0.07, 0.09], [0.33, 0.05, 0.05], [0.46, 0.08, 0.09], [0.59, 0.06, 0.07],
	[0.71, 0.07, 0.09], [0.83, 0.05, 0.05], [0.94, 0.06, 0.07]];
/** Mythrax's hem: a jagged zigzag like a bolt, deepest in the middle. */
const BOLT_HEM = [[0, 0.9], [0.07, 0.97], [0.13, 0.86], [0.22, 0.99], [0.27, 0.9], [0.36, 0.97], [0.43, 0.84], [0.5, 1.0], [0.55, 0.88],
	[0.63, 0.96], [0.7, 0.86], [0.78, 0.99], [0.84, 0.9], [0.92, 0.97], [1, 0.88]];
/** The dark matter cape's tendrils of drifting void: [centre, half-width, length], round-tipped. */
const TENDRILS = [[0.1, 0.035, 0.1], [0.23, 0.045, 0.155], [0.36, 0.03, 0.08], [0.5, 0.05, 0.16], [0.63, 0.035, 0.12], [0.77, 0.045, 0.15], [0.9, 0.035, 0.09]];

// ---------------------------------------------------------------------------------------------------------- the capes

/** Folds and light on the cloth: vertical folds that deepen towards the hem, a shadow under the collar. */
function cloth(c, u, v) {
	const fold = Math.cos(u * Math.PI * 2 * 2.5 + v * 0.8);
	const k = (1 + fold * (0.035 + 0.075 * v)) * (v < 0.05 ? 0.82 : 1) * (1 - 0.1 * v * v);
	return mul(c, k);
}
const grain = (u, v, s, k = 0.06) => 1 + (hash2(Math.floor(u * 400), Math.floor(v * 640), s) - 0.5) * k * 2;

// Each cape: main / lining / trim colours, hem(u) (where its lower edge is in face v at u: 1 = the box's bottom) and
// paint(u, v, px, py, g) for the outer face, g = the outline distances from field() (trims follow the real edges).
const CAPES = {
	// ---------------------------------------------------------------- common
	wanderer: {
		name: "Wanderer's Cape", rarity: 'common', lining: 0x4a3420, trim: 0x3d2a17,
		hem(u) { // tattered: a frayed edge, torn in three places
			let h = 0.95 + (fbm(u * 9, 3.3, 11, 3) - 0.5) * 0.1 + (hash2(Math.floor(u * 40), 0, 12) - 0.5) * 0.03;
			for (const [c, w, top] of [[0.27, 0.045, 0.74], [0.58, 0.035, 0.82], [0.83, 0.05, 0.72]]) {
				const x = Math.abs(u - c) / w;
				if (x < 1) h = Math.min(h, lerp(top, h, Math.pow(x, 0.8)));
			}
			return h;
		},
		paint(u, v, px, py, g) {
			let c = C(0x7a5634);
			const n = fbm(u * 8, v * 12, 11, 3);
			c = mul(c, 0.88 + n * 0.24);
			if (Math.abs(g.side - 0.13) < 0.022) c = mix(c, C(0xa9814f), 0.85);
			if (v > 0.83) c = C(0x4a321c);
			const zig = 0.805 + Math.abs(mod(u * 14, 2) - 1) * 0.02;
			if (Math.abs(v - zig) < 0.007) c = C(0xc9a46a);
			if (g.hem < 0.03) c = mul(C(0x3a2715), 0.85 + hash2(px, py, 13) * 0.3);
			return c;
		},
	},
	miner: {
		name: "Miner's Cape", rarity: 'common', lining: 0x26272b, trim: 0x1b1c1f,
		hem(u) { // chipped
			const k = hash2(Math.floor(u * 20), 1, 26);
			return k > 0.7 ? 0.93 - (k - 0.7) * 0.4 : k > 0.45 ? 0.96 : 1.0;
		},
		paint(u, v, px, py, g) {
			let c = mul(C(0x3a3b40), 0.8 + fbm(u * 10, v * 16, 21, 3) * 0.4);
			const cell = hash2(Math.floor(px / 3), Math.floor(py / 3), 22);
			if (cell > 0.9 && v < 0.78) {
				const ores = [0xf2c94c, 0x5ce6e0, 0xd8322b, 0x3bcb6a, 0x2f55c9];
				const ore = ores[Math.floor(hash2(Math.floor(px / 3), Math.floor(py / 3), 23) * ores.length)];
				if (hash2(px, py, 24) > 0.35) c = mul(C(ore), 0.8 + hash2(px, py, 25) * 0.4);
			}
			if (v > 0.82) c = mod(Math.floor((px + py) / 4), 2) ? C(0xf2a91e) : C(0x1a1a1a);
			return c;
		},
	},
	squire: {
		name: "Squire's Cape", rarity: 'common', lining: 0x15275a, trim: 0xb3261e,
		hem: (u) => 0.78 + 0.22 * (1 - Math.abs(u - 0.5) * 2), // a pennant's point
		paint(u, v, px, py, g) {
			let c = C(0x1f3a7a);
			if (v > 0.3 && v < 0.4) c = C(0xc9ced6);
			if (Math.abs(v - 0.3) < 0.008 || Math.abs(v - 0.4) < 0.008) c = C(0x8d939c);
			const dx = Math.abs(u - 0.5) * ASPECT, dy = Math.abs(v - 0.62);
			if (dx + dy < 0.09) c = dx + dy > 0.065 ? C(0x8d939c) : C(0xdfe3e8);
			if (g.side < 0.03 || g.hem < 0.045) c = C(0xb3261e);
			return mul(c, grain(u, v, 31, 0.03));
		},
	},
	guard: {
		name: "Guard's Cape", rarity: 'common', lining: 0x5e1010, trim: 0xc79a2e,
		hem: (u) => mod(u * 40, 8.7) < 5.2 ? 1.0 : 0.89, // battlements
		paint(u, v, px, py, g) {
			let c = mul(C(0x8e1b1b), 0.92 + fbm(u * 6, v * 9, 41, 2) * 0.16);
			const bar = mod(px, 8) < 2 && px > 2 && px < 37;
			const point = 0.8 - Math.abs(mod(px, 8) - 0.5) * 0.004;
			if (bar && v > 0.38 && v < point) c = C(0x2a0f0f);
			if (Math.abs(v - 0.44) < 0.012) c = C(0x2a0f0f);
			if (g.hem < 0.05) c = C(0xc79a2e);
			return c;
		},
	},
	sailor: {
		name: "Sailor's Cape", rarity: 'common', lining: 0x1c2d5a, trim: 0xc0392b,
		hem: (u) => 0.9 + 0.1 * Math.sqrt(Math.sin(Math.PI * mod(u * 5, 1))), // scallops
		paint(u, v, px, py, g) {
			let c = mod(py, 8) < 3 ? C(0x1c2d5a) : C(0xf1f1ec);
			if (v < 0.14) c = C(0x1c2d5a);
			if (v < 0.14 && Math.abs(v - 0.1) < 0.01) c = C(0xf1f1ec);
			if (g.hem < 0.045) c = C(0xc0392b);
			return mul(c, grain(u, v, 51, 0.03));
		},
	},
	// -------------------------------------------------------------- uncommon
	ranger: {
		name: "Ranger's Cloak", rarity: 'uncommon', lining: 0x1d3a1c, trim: 0x5b3e22,
		hem: (u) => 0.81 + 0.19 * Math.pow(tri(u * 6), 0.6), // leaf tips
		paint(u, v, px, py, g) {
			let c = mul(C(0x2f5e2e), 0.9 + fbm(u * 7, v * 11, 61, 3) * 0.2);
			const ch = mod(v * 9 + Math.abs(u - 0.5) * 2.4, 1);
			if (ch < 0.16) c = C(0x4d8b3a);
			else if (ch < 0.24) c = C(0x234522);
			if (g.hem < 0.04) c = C(0x5b3e22);
			return c;
		},
	},
	prospector: {
		name: "Prospector's Cape", rarity: 'uncommon', lining: 0x6b4a1e, trim: 0x6b4a1e,
		hem(u) { // jagged, like broken rock
			return 0.9 + (0.05 + hash2(Math.floor(u * 9), 2, 72) * 0.05) * tri(u * 9);
		},
		paint(u, v, px, py, g) {
			let c = mul(C(0xb0813a), 0.9 + fbm(u * 8, v * 12, 71, 3) * 0.2);
			for (const row of [0.25, 0.5, 0.75]) {
				const zig = row + (Math.abs(mod(u * 8, 2) - 1) - 0.5) * 0.05;
				const d = Math.abs(v - zig);
				if (d < 0.011) c = C(0xf3d36b);
				else if (d < 0.022) c = C(0x6b4a1e);
			}
			if (g.hem < 0.04) c = C(0x6b4a1e);
			return c;
		},
	},
	berserker: {
		name: "Berserker's Cape", rarity: 'uncommon', lining: 0x2e0708, trim: 0x150506,
		hem(u) { // torn into strips of different lengths
			const s = Math.floor(u * 6 + (vnoise(u * 3, 0.5, 83) - 0.5) * 1.6);
			return 0.79 + hash2(s, 4, 84) * 0.19 + (hash2(Math.floor(u * 40), 5, 85) - 0.5) * 0.035;
		},
		paint(u, v, px, py, g) {
			let c = mul(C(0x5a0f12), 0.85 + fbm(u * 6, v * 10, 81, 3) * 0.3);
			for (let k = 0; k < 3; k++) {
				// three claw slashes, top right to lower left
				const x = u * ASPECT + v * 0.55 - (0.62 + k * 0.1);
				const along = clamp((v - 0.12) / 0.62);
				const w = 0.022 * Math.sin(Math.PI * along);
				if (v > 0.12 && v < 0.74) {
					if (Math.abs(x) < w) c = C(0x150506);
					else if (Math.abs(x) < w + 0.01) c = C(0x9e1f22);
				}
			}
			if (g.hem < 0.035) c = C(0x150506);
			return c;
		},
	},
	sentinel: {
		name: "Sentinel's Cape", rarity: 'uncommon', lining: 0x2c333b, trim: 0x2c333b,
		hem: (u) => 0.77 + 0.23 * Math.pow(1 - Math.abs(u - 0.5) * 2, 0.55), // a shield's point
		paint(u, v, px, py, g) {
			let c = mod(Math.floor(px / 5) + Math.floor(py / 5), 2) ? C(0x5d6b7a) : C(0x48535f);
			// shield emblem
			const sx = (u - 0.5) * ASPECT, sy = v - 0.45;
			const inShield = Math.abs(sx) < 0.16 - Math.max(0, sy) * 0.55 && sy > -0.17 && sy < 0.24;
			if (inShield) {
				c = C(0xc9d3dd);
				if (Math.abs(sx) < 0.025 || Math.abs(sy - 0.0) < 0.025) c = C(0x2f5fa8);
				const inner = Math.abs(sx) < 0.16 - Math.max(0, sy) * 0.55 - 0.018 && sy > -0.152 && sy < 0.215;
				if (!inner) c = C(0x2c333b);
			}
			if (g.side < 0.025 || g.hem < 0.04) c = C(0x2c333b);
			return mul(c, grain(u, v, 91, 0.03));
		},
	},
	herbalist: {
		name: "Herbalist's Cape", rarity: 'uncommon', lining: 0x4e6b3f, trim: 0x4e6b3f,
		hem: (u) => 0.9 + 0.1 * Math.pow(Math.sin(Math.PI * mod(u * 7, 1)), 0.6), // petals
		paint(u, v, px, py, g) {
			let c = mul(C(0x7e9c6b), 0.92 + fbm(u * 6, v * 9, 101, 3) * 0.16);
			const vine = 0.5 + Math.sin(v * 14) * 0.22;
			if (Math.abs(u - vine) * ASPECT < 0.012) c = C(0x4e6b3f);
			const r = rng(1234), petals = [0xf4f1e6, 0xa77bca, 0xe58fb0, 0xf4f1e6];
			for (let i = 0; i < 14; i++) {
				const fx = 0.2 + r() * 0.6, fy = 0.08 + r() * 0.74, col = petals[i % petals.length];
				const dx = (u - fx) * ASPECT, dy = v - fy, d = Math.hypot(dx, dy);
				const a = Math.atan2(dy, dx);
				const petal = 0.028 * (0.6 + 0.4 * Math.abs(Math.cos(a * 2.5)));
				if (d < 0.009) c = C(0xf2c94c);
				else if (d < petal) c = C(col);
			}
			if (g.hem < 0.035) c = C(0x4e6b3f);
			return c;
		},
	},
	// ------------------------------------------------------------------ rare
	gale: {
		name: 'Gale Cape', rarity: 'rare', lining: 0x3b8fd9, trim: 0x3b8fd9,
		hem(u) { // streamers swept sideways by the wind
			const base = lerp(0.82, 0.92, u);
			let h = base;
			for (const [c, len] of [[0.12, 0.15], [0.38, 0.14], [0.62, 0.1], [0.86, 0.07]]) {
				const x = u - c, k = x < 0 ? 1 + x / 0.03 : 1 - x / 0.15;
				if (k > 0) h = Math.max(h, base + len * Math.pow(k, 1.4));
			}
			return Math.min(1, h);
		},
		paint(u, v, px, py, g) {
			let c = mix(C(0x6ec6ff), C(0xe9f6ff), v);
			// wind swirls: spirals
			for (const [cx, cy, s] of [[0.32, 0.3, 1], [0.68, 0.56, -1], [0.38, 0.78, 1]]) {
				const dx = (u - cx) * ASPECT, dy = v - cy, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx) * s;
				const spiral = mod(a / (Math.PI * 2) - d * 9, 1);
				if (d < 0.17 && spiral < 0.12) c = mix(c, C(0xffffff), 0.8 * (1 - d / 0.17));
			}
			if (g.hem < 0.035) c = C(0x3b8fd9);
			return c;
		},
	},
	knight: {
		name: "Knight's Cape", rarity: 'rare', lining: 0x16226b, trim: 0xe2b13c,
		hem: (u) => 1.0 - 0.21 * (1 - Math.abs(u - 0.5) * 2), // a swallow-tail
		paint(u, v, px, py, g) {
			let c = mul(C(0x22339a), 0.94 + fbm(u * 6, v * 10, 121, 2) * 0.12);
			const ch = v - (0.42 + Math.abs(u - 0.5) * 0.5);
			if (ch > 0 && ch < 0.1) c = C(0xe2b13c);
			if ((ch > -0.012 && ch <= 0) || (ch >= 0.1 && ch < 0.112)) c = C(0x7a5a14);
			const dx = (u - 0.5) * ASPECT, dy = v - 0.24, a = Math.atan2(dy, dx), d = Math.hypot(dx, dy);
			if (d < 0.07 * (0.45 + 0.55 * Math.pow(Math.abs(Math.cos(a * 2.5)), 6))) c = C(0xe2b13c);
			if (g.side < 0.028 || g.hem < 0.045) c = C(0xe2b13c);
			return c;
		},
	},
	delver: {
		name: "Delver's Cape", rarity: 'rare', lining: 0x16102a, trim: 0x16102a,
		hem(u) { // crystal points
			let h = 0.87;
			for (const [c, w, len] of DELVER_POINTS) h = Math.max(h, 0.87 + spike(u, c, w, len * 1.45));
			return h;
		},
		paint(u, v, px, py, g) {
			let c = mul(C(0x2b1b47), 0.8 + fbm(u * 9, v * 14, 131, 3) * 0.4);
			const r = rng(555);
			for (let i = 0; i < 9; i++) {
				const bx = 0.1 + r() * 0.8, h = 0.16 + r() * 0.28, w = 0.035 + r() * 0.03, lean = (r() - 0.5) * 0.5;
				const foot = 0.85, top = foot - h;
				if (v > top && v < foot) {
					const t = (v - top) / h, cx = bx + lean * (1 - t) * 0.2;
					const half = w * Math.min(1, t * 3);
					const dx = (u - cx) * ASPECT;
					if (Math.abs(dx) < half) c = dx < -half * 0.3 ? C(0x7a4bc2) : dx > half * 0.4 ? C(0xe0c3ff) : C(0xb07cf0);
				}
			}
			// the crystal points of the hem are crystal too: a dark facet and a bright one
			if (v > 0.86) {
				let near = DELVER_POINTS[0];
				for (const p of DELVER_POINTS) if (Math.abs(u - p[0]) < Math.abs(u - near[0])) near = p;
				c = u < near[0] ? C(0x7a4bc2) : C(0xd2b0ff);
			}
			if (g.hem < 0.022) c = C(0x16102a);
			return c;
		},
	},
	lifebloom: {
		name: 'Lifebloom Cape', rarity: 'rare', lining: 0xa8324f, trim: 0xa8324f,
		hem: (u) => 0.86 + 0.14 * Math.pow(Math.sin(Math.PI * mod(u * 4, 1)), 0.5), // petals
		paint(u, v, px, py, g) {
			let c = mix(C(0xe86a8a), C(0xf7b6c8), v);
			const r = rng(7777);
			for (let i = 0; i < 18; i++) {
				const fx = 0.15 + r() * 0.7, fy = r() * 0.86, a = r() * Math.PI;
				const dx = (u - fx) * ASPECT, dy = v - fy;
				const x = dx * Math.cos(a) + dy * Math.sin(a), y = -dx * Math.sin(a) + dy * Math.cos(a);
				if ((x * x) / 0.0006 + (y * y) / 0.00018 < 1) c = mix(c, C(i % 3 ? 0xffd1dc : 0xffffff), 0.85);
			}
			const dx = (u - 0.5) * ASPECT, dy = v - 0.5, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
			const bloom = 0.11 * (0.55 + 0.45 * Math.abs(Math.cos(a * 2.5)));
			if (d < 0.025) c = C(0xffe08a);
			else if (d < bloom) c = mix(C(0xfff0f4), C(0xff8fab), d / bloom);
			if (Math.abs(dy - 0.16) < 0.04 && Math.abs(dx) < 0.012 && dy > 0) c = C(0x5aa04a);
			if (g.hem < 0.035) c = C(0xa8324f);
			return c;
		},
	},
	tidecaller: {
		name: "Tidecaller's Cape", rarity: 'rare', lining: 0x0a2e3d, trim: 0x0a2e3d,
		hem(u) { // breaking waves: a slow swell, then the crest falls
			const p = mod(u * 4 + 0.1, 1);
			return 0.86 + 0.14 * (p < 0.8 ? Math.pow(p / 0.8, 1.7) : 1 - (p - 0.8) / 0.2);
		},
		paint(u, v, px, py, g) {
			let c = mix(C(0x0e6b73), C(0x0a3d52), v);
			for (let row = 0; row < 7; row++) {
				const y0 = 0.1 + row * 0.12, wave = y0 + Math.sin(u * Math.PI * 4 + row * 1.3) * 0.025;
				const d = v - wave;
				if (d > 0 && d < 0.018) c = C(0xcff5f2);
				else if (d >= 0.018 && d < 0.05) c = mix(c, C(0x2aa4a8), 0.6);
			}
			if (g.hem < 0.03) c = C(0xcff5f2);
			return mul(c, grain(u, v, 141, 0.03));
		},
	},
	// ------------------------------------------------------------------ epic
	sunforged: {
		name: 'Sunforged Cape', rarity: 'epic', lining: 0x6e2a08, trim: 0xffd25a,
		hem(u) { // sun rays, long and short
			return 0.85 + (Math.floor(u * 9) % 2 ? 0.09 : 0.15) * Math.pow(tri(u * 9), 1.5);
		},
		paint(u, v, px, py, g) {
			const dx = (u - 0.5) * ASPECT, dy = v - 0.98, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
			let c = mod(Math.floor((a + Math.PI) / (Math.PI / 14)), 2) ? C(0xf6c344) : C(0xe2771b);
			c = mix(c, C(0xb34a0d), smooth(0.25, 0.95, d));
			if (d < 0.2) c = mix(C(0xfff4c0), C(0xffe38a), d / 0.2);
			else if (d < 0.215) c = C(0xffd25a);
			if (g.edge < 0.022) c = C(0xffd25a);
			return c;
		},
	},
	aegis: {
		name: 'Aegis Cape', rarity: 'epic', lining: 0x2a3a52, trim: 0xd4a936,
		hem: (u) => 0.83 + Math.max(spike(u, 0.5, 0.22, 0.17), spike(u, 0.15, 0.16, 0.1), spike(u, 0.85, 0.16, 0.1)), // three points
		paint(u, v, px, py, g) {
			const x = u * ASPECT * 7, y = v * 7;
			const a = mod(x + y, 1), b = mod(x - y, 1);
			let c = (Math.floor(x + y) + Math.floor(x - y)) % 2 ? C(0xeef2f6) : C(0x8eb4d6);
			if (a < 0.06 || b < 0.06) c = C(0xbfc6ce);
			const dx = (u - 0.5) * ASPECT, dy = v - 0.42;
			if (Math.abs(dx) + Math.abs(dy) * 0.8 < 0.07) c = Math.abs(dx) + Math.abs(dy) * 0.8 < 0.05 ? C(0x2d63c8) : C(0xd4a936);
			if (g.side < 0.03 || g.hem < 0.045 || v < 0.03) c = C(0xd4a936);
			return mul(c, grain(u, v, 151, 0.03));
		},
	},
	windrunner: {
		name: "Windrunner's Cape", rarity: 'epic', lining: 0x075c45, trim: 0x075c45,
		hem(u) { // five ribbons of different lengths, each with a notched end, slit apart
			const x = u * 5, i = Math.min(4, Math.floor(x)), f = x - i, k = Math.round(x);
			if (k >= 1 && k <= 4 && Math.abs(x - k) < 0.07) return 0.72;
			return [0.9, 1.0, 0.86, 0.96, 0.84][i] - 0.05 * tri(f);
		},
		paint(u, v, px, py, g) {
			let c = mix(C(0x0f8f6a), C(0x2fd1c5), clamp(u * 0.5 + v * 0.6));
			const r = rng(31337);
			for (let i = 0; i < 16; i++) {
				const y0 = r(), x0 = r() * 0.6, len = 0.2 + r() * 0.4;
				const y = y0 + (u - x0) * 0.25;
				if (u > x0 && u < x0 + len && Math.abs(v - y) < 0.006 + 0.004 * (1 - (u - x0) / len)) c = mix(c, C(0xffffff), 0.75 * (1 - (u - x0) / len));
			}
			if (g.hem < 0.035) c = C(0x075c45);
			return c;
		},
	},
	// ------------------------------------------------------------- legendary
	glacius: {
		name: 'Frostmantle of Glacius', rarity: 'legendary', lining: 0x9fcdf2, trim: 0x7fc0ec,
		source: 'Won by felling Glacius, Dragon of Frost',
		hem(u) { // icicles
			let h = 0.81 + (vnoise(u * 12, 1.5, 162) - 0.5) * 0.03;
			for (const [c, w, len] of ICICLES) h = Math.max(h, 0.81 + spike(u, c, w, len, 1.3));
			return Math.min(1, h);
		},
		paint(u, v, px, py, g) {
			// pale glacier blue, frosted, a little deeper towards the hem, with soft light moving through the ice
			let c = mix(C(0xbfe8ff), C(0x86c6f2), smooth(0.0, 1.0, v));
			c = mul(c, 0.95 + fbm(u * 5, v * 8, 161, 4) * 0.1);
			const sheen = Math.pow(Math.max(0, Math.sin((u * ASPECT * 2.6 + v * 1.3) * Math.PI * 2 + fbm(u * 3, v * 4, 163, 2) * 2.5)), 8);
			c = mix(c, C(0xf4fcff), sheen * 0.3);
			c = mix(c, C(0xb6e3ff), smooth(0.55, 0.8, fbm(u * 3 + 5, v * 5, 164, 3)) * 0.35);
			// frost whitening the edges, the icicles pale and clear
			c = mix(c, C(0xe6f7ff), Math.exp(-g.edge / 0.028) * 0.45);
			if (v > 0.81) c = mix(c, C(0xd6f1ff), 0.25 + 0.3 * (v - 0.81) / 0.19);
			if (hash2(px, py, 165) > 0.988) c = mix(c, C(0xffffff), 0.7);
			return c;
		},
	},
	vorgrath: {
		name: 'Ashen Mantle of Vorgrath', rarity: 'legendary', lining: 0x3a0b06, trim: 0x1a1514,
		source: 'Won by felling Vorgrath, the Ashen Tyrant',
		hem(u) { // flame tongues
			let h = 0.72 + 0.015 * Math.sin(u * 23 + 1.3);
			for (const [c, w, len, lean] of FLAMES) h = Math.max(h, 0.72 + flameTongue(u, c, w, len, lean));
			return Math.min(1, h);
		},
		paint(u, v, px, py, g) {
			let c = mul(C(0x2a2524), 0.75 + fbm(u * 8, v * 13, 171, 4) * 0.5);
			const k = crack(u, v);
			c = mix(c, mix(C(0x8a2a10), C(0xd0501a), v), k);
			// the tongues glow from within, hottest at their tips
			c = mix(c, mix(C(0xa0300e), C(0xff8a2a), clamp((v - 0.72) / 0.28)), smooth(0.64, 0.8, v) * 0.55);
			if (g.hem < 0.025) c = mix(C(0xff9a3a), C(0xffd070), hash2(px, py, 172));
			return c;
		},
	},
	mythrax: {
		name: 'Stormcloak of Mythrax', rarity: 'legendary', lining: 0x1b1f3a, trim: 0xc9a227,
		source: 'Won by felling Mythrax, Lord of Dragons',
		hem: (u) => 1 - (1 - polyline(BOLT_HEM, u)) * 1.45, // a jagged bolt
		paint(u, v, px, py, g) {
			let c = mix(C(0x2b3340), C(0x3a4558), fbm(u * 5, v * 8, 181, 4));
			c = mix(c, C(0x1c222c), smooth(0.55, 0.8, fbm(u * 3 + 7, v * 5, 182, 3)) * 0.6);
			c = mix(c, C(0x4a4220), veinGlow(STORM_BASE, u, v, 0.02) * 0.3);
			c = mix(c, C(0x9a8226), veinAt(STORM_BASE, u, v, 1 / 40, 0.55) * 0.6);
			if (g.hem < 0.035 || g.side < 0.02) c = C(0xc9a227);
			return c;
		},
	},
	// ---------------------------------------------------------------- mythic
	dark_matter: {
		name: 'Dark Matter Cape', rarity: 'mythic', lining: 0x12081f, trim: 0x6b2fd1,
		source: 'Won by slaying the Ender Dragon',
		hem(u) { // tendrils of drifting void
			let h = 0.78 + 0.03 * Math.sin(u * 17 + 0.6) + 0.015 * Math.sin(u * 41);
			for (const [c, w, len] of TENDRILS) {
				const x = (u - c) / w;
				if (Math.abs(x) < 1) h = Math.max(h, 0.78 + len * 1.38 * Math.pow(1 - x * x, 0.35));
			}
			return Math.min(1, h);
		},
		paint(u, v, px, py, g) {
			let c = C(0x0b0614);
			const n = fbm(u * 3, v * 5, 191, 5), m = fbm(u * 4 + 3, v * 6, 192, 4);
			c = mix(c, C(0x3a1468), smooth(0.45, 0.8, n));
			c = mix(c, C(0x7a1f8f), smooth(0.6, 0.85, m) * 0.7);
			const s = hash2(px, py, 193);
			if (s > 0.985) c = mix(c, C(0xffffff), 0.6 + hash2(px, py, 194) * 0.4);
			c = mix(c, C(0x9b5cff), Math.exp(-g.edge / 0.02) * 0.8);
			return c;
		},
	},
};
const ORDER = Object.keys(CAPES);

const LINING_NOISE = 0.05;
/** The full 256×128 cape texture (4× vanilla's 64×32 layout), transparent outside the cape's outline. */
function capeTexture(id) {
	const cape = CAPES[id], im = image(256, 128), F = field(id, 40, 64);
	const lining = (u, v) => mul(C(cape.lining), (1 - LINING_NOISE) + fbm(u * 6, v * 9, 300, 2) * LINING_NOISE * 2 - 0.04 * v);
	const trim = C(cape.trim);
	const on = (x, y) => x >= 0 && x < 40 && y >= 0 && y < 64 && F.mask[y * 40 + x] === 1;
	for (let y = 0; y < 64; y++) for (let x = 0; x < 40; x++) {
		const u = (x + 0.5) / 40, v = (y + 0.5) / 64;
		// outer face (north): u 1..11, v 1..17 (cape pixels)
		if (on(x, y)) put(im, 4 + x, 4 + y, cloth(cape.paint(u, v, x, y, F.at(x, y)), u, v));
		// inner face (south): u 12..22; seen from the wearer's back, so its texture is the outer face's mirror image
		if (on(39 - x, y)) put(im, 48 + x, 4 + y, cloth(lining(u, v), 1 - u, v));
	}
	// the box's sides only where the cloth reaches them; top and bottom only under cloth (mirrored too: either way round)
	for (let y = 0; y < 64; y++) for (let k = 0; k < 4; k++) {
		if (on(0, y)) put(im, k, 4 + y, mul(trim, 0.85));
		if (on(39, y)) put(im, 44 + k, 4 + y, mul(trim, 0.85));
	}
	for (let x = 0; x < 40; x++) for (let k = 0; k < 4; k++) {
		if (on(x, 0) || on(39 - x, 0)) put(im, 4 + x, k, mul(trim, 0.7));
		if (on(x, 63) || on(39 - x, 63)) put(im, 44 + x, k, mul(trim, 0.9));
	}
	return im;
}

/** cape_shapes.txt: per cape, the outer face's 64 rows (top first), each the runs of cloth as from-to column pairs of 40. */
function shapesFile() {
	const lines = ['# Generated by tools/make_assets.js. Per cape: 64 rows of the outer face, collar first, separated by "/";',
		'# each row the columns (of 40, from the texture\'s left) that are cloth, as from-to (to exclusive) pairs.'];
	for (const id of ORDER) {
		const F = field(id, 40, 64), rows = [];
		for (let y = 0; y < 64; y++) {
			const spans = [];
			for (let x = 0; x < 40;) {
				if (!F.mask[y * 40 + x]) { x++; continue; }
				const a = x;
				while (x < 40 && F.mask[y * 40 + x]) x++;
				spans.push(`${a}-${x}`);
			}
			rows.push(spans.join(','));
		}
		lines.push(`${id} ${rows.join('/')}`);
	}
	return lines.join('\n') + '\n';
}

// ------------------------------------------------------------------------------------------------ overlay textures

/** frost_fx 256²: cold glow (0,0,80,128, in Glacius' outline), icy mist tile (128,0), sparkle tile (128,128). */
function frostFx() {
	const im = image(256, 256), F = field('glacius', 80, 128);
	// cold glow (0,0,80,128): brightest along the edges and down the icicles, soft drifting patches across the ice
	for (let y = 0; y < 128; y++) for (let x = 0; x < 80; x++) {
		if (!F.mask[y * 80 + x]) continue;
		const u = (x + 0.5) / 80, v = (y + 0.5) / 128, g = F.at(x, y);
		const rim = Math.exp(-g.edge / 0.035), patch = smooth(0.5, 0.85, fbm(u * 4, v * 6, 404, 4));
		const icicle = v > 0.81 ? 0.5 : 0;
		const a = clamp(rim * 0.8 + patch * 0.35 + icicle * 0.4 + 0.06);
		put(im, x, y, mix(C(0x8fdcff), C(0xf4fcff), clamp(rim * 0.8 + patch * 0.3 + icicle * 0.4)), a * 255);
	}
	// a plain wash (88,0,32,32): under a shader pack a light ice-blue glow over the whole cape
	fill(im, 88, 0, 32, 32, () => [255, 255, 255, 255]);
	// icy mist (128,0), tiles both ways (it drifts)
	fill(im, 128, 0, 128, 128, (u, v) => {
		const w = fbm(u * 4, v * 4, 400, 3, 4, 4);
		const n = fbm(u * 4 + w * 1.5, v * 4 + w * 0.8, 401, 5, 4, 4);
		const a = smooth(0.36, 0.76, n);
		return [...mix(C(0xb4e4ff), C(0xffffff), a), a * 225];
	});
	fill(im, 128, 128, 128, 128, () => [255, 255, 255, 0]);
	const r = rng(402);
	for (let i = 0; i < 20; i++) sparkle(im, 128, 128, 128, 128, r() * 128, r() * 128, 1.5 + r() * 3, C(0xe6f8ff));
	return im;
}
/** A four-pointed sparkle into a tile (wraps at the tile's edges). */
function sparkle(im, x0, y0, w, h, cx, cy, size, col) {
	const R = Math.ceil(size * 2);
	for (let dy = -R; dy <= R; dy++) for (let dx = -R; dx <= R; dx++) {
		const ax = Math.abs(dx), ay = Math.abs(dy);
		const k = Math.max(Math.exp(-ax / (size * 0.18)) * Math.exp(-ay / size), Math.exp(-ay / (size * 0.18)) * Math.exp(-ax / size), Math.exp(-(ax * ax + ay * ay) / (size * 0.6)));
		if (k < 0.03) continue;
		const x = x0 + mod(Math.round(cx + dx), w), y = y0 + mod(Math.round(cy + dy), h);
		const [r, g, b, a] = get(im, x, y);
		const na = Math.max(a, k * 255);
		put(im, x, y, mix([r, g, b], col, k > a / 255 ? 1 : 0.5), na);
	}
}
/** fire_fx 256²: ember cracks (0,0,80,128), rising flames tile (128,0), sparks tile (128,128). */
function fireFx() {
	const im = image(256, 256);
	fill(im, 0, 0, 80, 128, (u, v) => {
		const k = crack(u, v);
		const hot = 0.5 + 0.5 * v;
		return [...mix(C(0xff5a10), C(0xffd070), k * hot), k * 255 * (0.55 + 0.45 * v)];
	});
	fill(im, 128, 0, 128, 128, (u, v) => {
		// tongues of flame: noise stretched upward, repeating both ways (it scrolls); dense, with ragged gaps
		const w = fbm(u * 6, v * 2, 500, 3, 6, 2);
		const n = fbm(u * 6 + w * 0.6, v * 2 + w * 1.2, 501, 4, 6, 2);
		const t = smooth(0.3, 0.8, n);
		const col = t < 0.5 ? mix(C(0xa81c05), C(0xff6a10), t * 2) : mix(C(0xff6a10), C(0xffe08a), (t - 0.5) * 2);
		return [...col, smooth(0.0, 0.35, t) * 245];
	});
	fill(im, 128, 128, 128, 128, () => [255, 255, 255, 0]);
	const r = rng(502);
	for (let i = 0; i < 40; i++) {
		const cx = r() * 128, cy = r() * 128, s = 0.8 + r() * 1.6, col = r() < 0.5 ? C(0xffd060) : C(0xff7a20);
		for (let dy = -3; dy <= 3; dy++) for (let dx = -3; dx <= 3; dx++) {
			const k = Math.exp(-(dx * dx + dy * dy) / (s * s));
			if (k < 0.04) continue;
			const x = 128 + mod(Math.round(cx + dx), 128), y = 128 + mod(Math.round(cy + dy), 128);
			put(im, x, y, mix(col, C(0xffffff), k * 0.5), Math.max(get(im, x, y)[3], k * 255));
		}
	}
	return im;
}
/** storm_fx 512×256: six vein frames (i×80, 0, 80, 128), static tile (0, 128). */
function stormFx() {
	const im = image(512, 256);
	for (let f = 0; f < 6; f++) {
		const segs = stormVeins(f);
		fill(im, f * 80, 0, 80, 128, (u, v) => {
			const core = veinAt(segs, u, v, 1 / 80);
			const glow = veinGlow(segs, u, v, 0.018) * 0.6;
			const a = Math.max(core, glow);
			return [...mix(C(0xffc61a), C(0xfffbe0), core), a * 255];
		});
	}
	fill(im, 0, 128, 128, 128, () => [255, 255, 255, 0]);
	const r = rng(601);
	for (let i = 0; i < 22; i++) {
		// little arcs: a jagged line of 4-8 px
		let x = r() * 128, y = r() * 128;
		const n = 3 + Math.floor(r() * 4);
		for (let s = 0; s < n; s++) {
			const nx = x + (r() - 0.5) * 6, ny = y + (r() - 0.5) * 6;
			for (let t = 0; t <= 1; t += 0.1) {
				const px = Math.round(lerp(x, nx, t)), py = Math.round(lerp(y, ny, t));
				for (const [dx, dy, k] of [[0, 0, 1], [1, 0, 0.35], [-1, 0, 0.35], [0, 1, 0.35], [0, -1, 0.35]]) {
					const X = mod(px + dx, 128), Y = 128 + mod(py + dy, 128);
					put(im, X, Y, k === 1 ? C(0xfffbe0) : C(0xffd23a), Math.max(get(im, X, Y)[3], k * 255));
				}
			}
			x = nx; y = ny;
		}
	}
	for (let i = 0; i < 60; i++) put(im, Math.floor(r() * 128), 128 + Math.floor(r() * 128), C(0xfff2a0), 120 + r() * 135);
	return im;
}
/** void_fx 256²: glowing rim (0,0,80,128, in the dark matter cape's outline), nebula tile (128,0), stars tile (128,128). */
function voidFx() {
	const im = image(256, 256), F = field('dark_matter', 80, 128);
	// a violet glow round the outline, tendrils included (0,0,80,128)
	for (let y = 0; y < 128; y++) for (let x = 0; x < 80; x++) {
		if (!F.mask[y * 80 + x]) continue;
		const k = Math.exp(-F.at(x, y).edge / 0.025);
		put(im, x, y, mix(C(0x7b3cff), C(0xe6ccff), k * k), clamp(k) * 255);
	}
	fill(im, 128, 0, 128, 128, (u, v) => {
		const w = fbm(u * 3, v * 3, 700, 3, 3, 3);
		const n = fbm(u * 3 + w * 1.4, v * 3 - w, 701, 5, 3, 3);
		const m = fbm(u * 4 + 2, v * 4 + 5, 702, 4, 4, 4);
		let col = mix(C(0x3a1a9e), C(0x9b3cff), smooth(0.4, 0.7, n));
		col = mix(col, C(0xe04fd8), smooth(0.55, 0.8, m) * 0.7);
		col = mix(col, C(0x2a49d8), smooth(0.6, 0.85, 1 - m) * 0.5);
		const a = smooth(0.35, 0.75, n) * 0.85 + smooth(0.55, 0.8, m) * 0.15;
		return [...col, a * 255];
	});
	fill(im, 128, 128, 128, 128, () => [255, 255, 255, 0]);
	const r = rng(703);
	for (let i = 0; i < 70; i++) {
		const x = r() * 128, y = r() * 128, big = r();
		const col = r() < 0.6 ? C(0xffffff) : r() < 0.5 ? C(0xd7b8ff) : C(0xa9c8ff);
		if (big > 0.88) sparkle(im, 128, 128, 128, 128, x, y, 2.5 + r() * 2.5, col);
		else {
			const X = 128 + Math.floor(x), Y = 128 + Math.floor(y);
			put(im, X, Y, col, 150 + big * 105);
			if (big > 0.6) for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
				const xx = 128 + mod(Math.floor(x) + dx, 128), yy = 128 + mod(Math.floor(y) + dy, 128);
				put(im, xx, yy, col, Math.max(get(im, xx, yy)[3], 70));
			}
		}
	}
	return im;
}
/**
 * void_trail 256×64: the dark matter cape's trail, a band of open space (u along it, repeating; v across it): a dark core
 * with drifting nebula and stars, bright violet edges, a soft glow outside them.
 */
function voidTrail() {
	const im = image(256, 64), r = rng(720);
	for (let y = 0; y < 64; y++) for (let x = 0; x < 256; x++) {
		const u = (x + 0.5) / 256, v = (y + 0.5) / 64, t = Math.abs(v - 0.5) * 2;
		const w = fbm(u * 8, v * 2, 723, 3, 8, 0);
		const n = fbm(u * 8 + w * 1.2, v * 2.5, 721, 5, 8, 0), m = fbm(u * 12 + 3, v * 3, 722, 4, 12, 0);
		let col = mix(C(0x05020c), C(0x341691), smooth(0.42, 0.8, n) * 0.85);
		col = mix(col, C(0xb04fe0), smooth(0.58, 0.85, m) * 0.6);
		col = mix(col, C(0x2a49d8), smooth(0.62, 0.85, 1 - m) * 0.35);
		const rim = Math.exp(-Math.abs(t - 0.76) / 0.06);
		col = mix(col, C(0xcfa6ff), rim * 0.9);
		const a = t < 0.76 ? 0.92 : 0.92 * Math.exp(-(t - 0.76) / 0.09);
		put(im, x, y, col, clamp(Math.max(a, rim * 0.95)) * 255);
	}
	for (let i = 0; i < 160; i++) {
		const x = Math.floor(r() * 256), y = Math.floor(16 + r() * 32), big = r();
		const col = r() < 0.65 ? C(0xffffff) : r() < 0.5 ? C(0xd7b8ff) : C(0xa9c8ff);
		if (big > 0.92) sparkle(im, 0, 16, 256, 32, x, y - 16, 2 + r() * 1.5, col);
		else put(im, x, y, mix(get(im, x, y), col, 0.6 + big * 0.4), 255);
	}
	return im;
}
/** bolt_trail 16×64: a bolt's cross-section (v across), white-hot core, yellow, golden glow; for shader packs only. */
function boltTrail() {
	const im = image(16, 64);
	for (let y = 0; y < 64; y++) for (let x = 0; x < 16; x++) {
		const t = Math.abs((y + 0.5) / 64 - 0.5) * 2;
		const core = Math.exp(-Math.pow(t / 0.12, 2)), body = Math.exp(-Math.pow(t / 0.32, 2)), glow = Math.exp(-t / 0.28) * (1 - t);
		const col = mix(mix(C(0xffa81e), C(0xffdc3c), body), C(0xfffff2), core);
		put(im, x, y, col, clamp(Math.max(core, body * 0.85, glow * 0.4)) * 255);
	}
	return im;
}

// ------------------------------------------------------------------------------------------------- icons and sprites

/** 16×16 item icon: the cape in its own outline (gathered at the collar, its hem), on a hanger bar, in its design. */
function itemIcon(id) {
	const cape = CAPES[id], im = image(16, 16), F = field(id, 40, 64);
	const X0 = 3, Y0 = 3, W = 10, H = 12;
	const cover = (x, y) => {
		if (x < X0 || x >= X0 + W || y < Y0 || y >= Y0 + H) return false;
		let n = 0;
		for (let sy = 0; sy < 4; sy++) for (let sx = 0; sx < 4; sx++) if (inside(id, (x - X0 + (sx + 0.5) / 4) / W, (y - Y0 + (sy + 0.5) / 4) / H)) n++;
		return n >= 7;
	};
	for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
		if (!cover(x, y)) continue;
		const u = (x - X0 + 0.5) / W, v = (y - Y0 + 0.5) / H;
		const tx = clamp(Math.floor(u * 40), 0, 39), ty = clamp(Math.floor(v * 64), 0, 63);
		let c = cloth(cape.paint(u, v, tx, ty, F.at(tx, ty)), u, v);
		if (!cover(x - 1, y) || !cover(x + 1, y) || !cover(x, y + 1)) c = mul(c, 0.55);
		put(im, x, y, c);
	}
	// collar bar + clasp
	for (let x = 5; x <= 10; x++) put(im, x, 2, mul(C(cape.trim), 0.75));
	put(im, 7, 2, C(0xf2d16b));
	put(im, 8, 2, C(0xf2d16b));
	const glow = { glacius: 0xbfeaff, vorgrath: 0xff7a20, mythrax: 0xffe14a, dark_matter: 0xb57bff }[id];
	if (glow) for (const [x, y] of [[2, 12], [13, 11], [5, 15], [10, 15]]) if (!cover(x, y)) put(im, x, y, C(glow), 170);
	return im;
}
function slotIcon() {
	const im = image(16, 16), col = [85, 85, 85];
	const halfW = (y) => 2.5 + (y - 3) * 0.33;
	const inside = (x, y) => y >= 3 && y <= 13 && Math.abs(x + 0.5 - 8) <= halfW(y);
	for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
		if (!inside(x, y)) continue;
		if (!inside(x - 1, y) || !inside(x + 1, y) || !inside(x, y + 1) || !inside(x, y - 1)) put(im, x, y, col);
	}
	for (let x = 4; x <= 11; x++) put(im, x, 2, col);
	return im;
}
function slotFrame() {
	const im = image(18, 18);
	for (let y = 0; y < 18; y++) for (let x = 0; x < 18; x++) {
		let c = C(0x8b8b8b);
		if ((x === 0 || y === 0) && !(x === 17 || y === 17)) c = C(0x373737);
		if ((x === 17 || y === 17) && !(x === 0 || y === 0)) c = C(0xffffff);
		put(im, x, y, c);
	}
	return im;
}
/** Particle sprites, white (the particles tint them): 32×32 so big puffs stay soft, 16×16 dots. */
function particle(kind, n) {
	const N = kind === 'dot' ? 16 : 32, im = image(N, N), r = rng(900 + n * 17 + kind.length * 101);
	const c0 = (N - 1) / 2;
	for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
		const dx = (x - c0) / (N / 2), dy = (y - c0) / (N / 2), d = Math.hypot(dx, dy);
		let a = 0, c = [255, 255, 255];
		if (kind === 'puff') {
			// a soft round cloud, its edge broken up a little
			const nz = fbm(x / 9 + n * 7, y / 9, 910 + n, 3);
			const edge = 0.78 + 0.22 * nz;
			a = Math.pow(1 - smooth(0.0, edge, d), 1.6) * (0.7 + 0.45 * nz);
		} else if (kind === 'glint') {
			const rot = n === 1 ? Math.SQRT1_2 : 0;
			const rx = rot ? Math.abs(dx + dy) * rot : Math.abs(dx), ry = rot ? Math.abs(dx - dy) * rot : Math.abs(dy);
			a = Math.max(Math.exp(-rx / 0.06) * Math.exp(-ry / 0.5), Math.exp(-ry / 0.06) * Math.exp(-rx / 0.5), Math.exp(-(d * d) / 0.04));
			a *= 1 - smooth(0.85, 1.0, d);
		} else if (kind === 'flame') {
			const t = (y + 0.5) / N; // 0 top .. 1 bottom
			const width = Math.pow(Math.sin(Math.PI * Math.pow(1 - t, 0.75)), 0.9) * (0.34 + 0.05 * n); // round at the base, a long tip on top
			const sway = Math.sin(t * 5 + n * 1.7) * 0.08 * (1 - t);
			const off = Math.abs((x + 0.5) / N - 0.5 - sway) * 2;
			a = (1 - smooth(0.35, 1.0, off / Math.max(0.01, width))) * smooth(0.0, 0.3, t) * (1 - smooth(0.85, 1.0, t));
			c = mix([255, 120, 60], [255, 255, 230], clamp(1.25 - 1.5 * off / Math.max(0.01, width)) * smooth(0.2, 0.6, t)); // a red rim round a hot core low down
		} else if (kind === 'dot') {
			a = Math.exp(-(d * d) / 0.12);
		}
		if (a > 0.01) put(im, x, y, c, a * 255);
	}
	if (kind === 'arc') {
		// a jagged bolt with a soft glow round it
		const pts = [];
		let x = 2, y = 6 + r() * 20;
		pts.push([x, y]);
		while (x < N - 3) {
			x = Math.min(N - 2, x + 3 + r() * 4);
			y = clamp(y + (r() - 0.5) * 12, 3, N - 4);
			pts.push([x, y]);
		}
		for (let py = 0; py < N; py++) for (let px = 0; px < N; px++) {
			let dist = 99;
			for (let i = 1; i < pts.length; i++) dist = Math.min(dist, segDist(px, py, pts[i - 1][0], pts[i - 1][1], pts[i][0], pts[i][1]));
			const a2 = Math.max(1 - smooth(0.4, 1.3, dist), 0.45 * Math.exp(-dist / 2.2));
			if (a2 > 0.01) put(im, px, py, [255, 255, 255], a2 * 255);
		}
	}
	return im;
}
const PARTICLES = { puff: 4, glint: 2, flame: 4, dot: 1, arc: 4 };

// ------------------------------------------------------------------------------------------------------------- lang

const RARITY = { common: 'Common', uncommon: 'Uncommon', rare: 'Rare', epic: 'Epic', legendary: 'Legendary', mythic: 'Mythic' };
function lang() {
	const out = { 'itemGroup.capes': 'Capes' };
	for (const id of ORDER) {
		out[`item.capes.${id}_cape`] = CAPES[id].name;
		if (CAPES[id].source) out[`item.capes.${id}_cape.source`] = CAPES[id].source;
	}
	for (const [k, v] of Object.entries(RARITY)) out[`capes.rarity.${k}`] = `${v} Cape`;
	Object.assign(out, {
		'capes.tooltip.worn': 'When worn:',
		'capes.buff.attack': '+%s Attack Damage',
		'capes.buff.resistance': '-%s Damage Taken',
		'capes.buff.speed': '+%s Speed',
		'capes.buff.attack_speed': '+%s Attack Speed',
		'capes.buff.mining': '+%s Mining Speed',
		'capes.buff.health': '+%s Max Health',
		'capes.buff.regen': 'Heals ½ a heart every %s s',
		'capes.buff.knockback': '+%s Knockback Resistance',
		'capes.buff.swim': '+%s Swim Speed',
		'capes.buff.oxygen': '+%s Oxygen Bonus',
		'capes.buff.submerged_mining': 'Mines at full speed underwater',
		'capes.buff.safe_fall': '+%s Safe Fall Distance',
		'capes.buff.luck': '+%s Luck',
		'capes.perk.ember_strikes': 'Ember Strikes: melee hits set foes alight',
		'capes.perk.frostbound': 'Frostbound: never freezes, walks on powder snow',
		'capes.perk.frost_armor': 'Frost Armor: slows whoever hits you in melee',
		'capes.slot.empty': 'Empty Cape Slot',
		'subtitles.capes.equip': 'Cape fastened',
	});
	return out;
}

// ------------------------------------------------------------------------------------------------------------- main

function main() {
	for (const id of ORDER) {
		save(`textures/entity/cape/${id}.png`, capeTexture(id));
		save(`textures/item/${id}_cape.png`, itemIcon(id));
		json(`items/${id}_cape.json`, { model: { type: 'minecraft:model', model: `capes:item/${id}_cape` } });
		json(`models/item/${id}_cape.json`, { parent: 'minecraft:item/generated', textures: { layer0: `capes:item/${id}_cape` } });
	}
	const fx = { frost: frostFx(), fire: fireFx(), storm: stormFx(), void: voidFx() };
	for (const [k, im] of Object.entries(fx)) save(`textures/entity/cape/${k}_fx.png`, im);
	save('textures/entity/cape/void_trail.png', voidTrail());
	save('textures/entity/cape/bolt_trail.png', boltTrail());
	fs.writeFileSync(path.join(ROOT, 'cape_shapes.txt'), shapesFile());
	save('textures/gui/sprites/container/slot/cape.png', slotIcon());
	save('textures/gui/sprites/container/cape_slot.png', slotFrame());
	for (const [kind, n] of Object.entries(PARTICLES)) {
		const names = [];
		for (let i = 0; i < n; i++) {
			save(`textures/particle/${kind}_${i}.png`, particle(kind, i));
			names.push(`capes:${kind}_${i}`);
		}
		json(`particles/${kind}.json`, { textures: names });
	}
	json('lang/en_us.json', lang());
	console.log(`capes: ${ORDER.length} capes and their shapes, 4 overlay textures, 2 trail textures, ${Object.values(PARTICLES).reduce((a, b) => a + b)} particle sprites`);

	if (PREVIEW) {
		fs.mkdirSync(PREVIEW_DIR, { recursive: true });
		// all outer faces in two rows, 3× (each face 40×64 → 120×192), with item icons under them
		const cols = 11, fw = 40 * 3, fh = 64 * 3, pad = 8;
		const sheet = image(cols * (fw + pad) + pad, 2 * (fh + 16 * 4 + pad * 2) + pad);
		for (let i = 0; i < sheet.width * sheet.height; i++) { sheet.data[i * 4] = 40; sheet.data[i * 4 + 1] = 40; sheet.data[i * 4 + 2] = 46; sheet.data[i * 4 + 3] = 255; }
		ORDER.forEach((id, i) => {
			const tex = capeTexture(id), icon = itemIcon(id);
			const ox = pad + (i % cols) * (fw + pad), oy = pad + Math.floor(i / cols) * (fh + 16 * 4 + pad * 2);
			for (let y = 0; y < fh; y++) for (let x = 0; x < fw; x++) {
				const p = get(tex, 4 + Math.floor(x / 3), 4 + Math.floor(y / 3));
				if (p[3]) put(sheet, ox + x, oy + y, p, 255);
			}
			for (let y = 0; y < 64; y++) for (let x = 0; x < 64; x++) {
				const p = get(icon, Math.floor(x / 4), Math.floor(y / 4));
				if (p[3]) put(sheet, ox + x, oy + fh + pad + y, p, 255);
			}
		});
		png.write(path.join(PREVIEW_DIR, 'capes.png'), sheet);
		// overlays on black, 2×
		for (const [k, im] of Object.entries(fx)) {
			const out = image(im.width * 2, im.height * 2);
			for (let y = 0; y < out.height; y++) for (let x = 0; x < out.width; x++) {
				const [r, g, b, a] = get(im, x >> 1, y >> 1);
				const bg = ((x >> 4) + (y >> 4)) % 2 ? 24 : 34;
				put(out, x, y, mix([bg, bg, bg], [r, g, b], a / 255), 255);
			}
			png.write(path.join(PREVIEW_DIR, `${k}_fx.png`), out);
		}
		console.log('preview:', PREVIEW_DIR);
	}
}
main();
