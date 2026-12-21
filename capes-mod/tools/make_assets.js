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

/** Frost: ice ferns growing up from the hem and in from the edges (a straight-ish stem with paired barbs leaning
 * forward, the barbs with little barbs of their own), plus a few six-pointed stars. */
const FROST_LINES = (() => {
	const r = rng(9001), segs = [];
	const line = (x, y, ang, len, w) => {
		const ex = x + Math.cos(ang) * len / ASPECT, ey = y + Math.sin(ang) * len;
		segs.push([x, y, ex, ey, w]);
		return [ex, ey];
	};
	const fern = (x, y, ang, len, w, sub) => {
		const steps = sub ? 2 : 5 + Math.floor(r() * 3);
		for (let i = 0; i < steps; i++) {
			const step = len / steps;
			const [nx, ny] = line(x, y, ang, step, w);
			const t = i / steps, barb = len * 0.3 * (1 - t * 0.7);
			if (i > 0 && !sub) for (const sgn of [-1, 1]) {
				const ba = ang + sgn * (0.85 + (r() - 0.5) * 0.15);
				if (barb > 0.07) fern(nx, ny, ba, barb, w * 0.65, true);
				else line(nx, ny, ba, barb, w * 0.65);
			}
			x = nx; y = ny; ang += (r() - 0.5) * 0.12;
		}
	};
	for (let i = 0; i < 5; i++) fern(0.1 + i * 0.2 + (r() - 0.5) * 0.04, 1.0, -Math.PI / 2 + (r() - 0.5) * 0.7, 0.2 + r() * 0.42, 1.0, false);
	for (let i = 0; i < 2; i++) fern(0.0, 0.34 + i * 0.26, -0.35 + (r() - 0.5) * 0.3, 0.2, 0.85, false);
	for (let i = 0; i < 2; i++) fern(1.0, 0.42 + i * 0.24, Math.PI + 0.35 + (r() - 0.5) * 0.3, 0.2, 0.85, false);
	const stars = [[0.28, 0.17, 0.065], [0.73, 0.11, 0.045], [0.58, 0.33, 0.055]];
	for (const [cx, cy, sz] of stars) {
		for (let k = 0; k < 6; k++) {
			const a = k * Math.PI / 3 + Math.PI / 6;
			line(cx, cy, a, sz, 0.8);
			const mx = cx + Math.cos(a) * sz * 0.55 / ASPECT, my = cy + Math.sin(a) * sz * 0.55;
			for (const sgn of [-1, 1]) line(mx, my, a + sgn * 0.9, sz * 0.32, 0.6);
		}
	}
	return segs;
})();
/** How strongly (0..1) a face point lies on a frost line; `px` = one pixel in face-u units (sets the line width). */
function frostLine(u, v, px) {
	let best = 0;
	for (const [ax, ay, bx, by, w] of FROST_LINES) {
		const d = segDist(u * ASPECT, v, ax * ASPECT, ay, bx * ASPECT, by);
		const width = 0.0045 * w + px * 0.3;
		best = Math.max(best, 1 - smooth(width * 0.5, width * 1.6, d));
		if (best >= 1) break;
	}
	return best;
}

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

// ---------------------------------------------------------------------------------------------------------- the capes

/** Folds and light on the cloth: vertical folds that deepen towards the hem, a shadow under the collar. */
function cloth(c, u, v) {
	const fold = Math.cos(u * Math.PI * 2 * 2.5 + v * 0.8);
	const k = (1 + fold * (0.035 + 0.075 * v)) * (v < 0.05 ? 0.82 : 1) * (1 - 0.1 * v * v);
	return mul(c, k);
}
const grain = (u, v, s, k = 0.06) => 1 + (hash2(Math.floor(u * 400), Math.floor(v * 640), s) - 0.5) * k * 2;

function hemBand(u, v, depth) { return v > 1 - depth; }

// Each cape: main / lining / trim colours and paint(u, v) for the outer face. Most draw their own hem and edges.
const CAPES = {
	// ---------------------------------------------------------------- common
	wanderer: {
		name: "Wanderer's Cape", rarity: 'common', lining: 0x4a3420, trim: 0x3d2a17,
		paint(u, v) {
			let c = C(0x7a5634);
			const n = fbm(u * 8, v * 12, 11, 3);
			c = mul(c, 0.88 + n * 0.24);
			if (Math.abs(u - 0.21) < 0.035 || Math.abs(u - 0.79) < 0.035) c = mix(c, C(0xa9814f), 0.85);
			if (v > 0.86) c = C(0x4a321c);
			const zig = 0.905 + Math.abs(mod(u * 14, 2) - 1) * 0.02;
			if (Math.abs(v - zig) < 0.007) c = C(0xc9a46a);
			return c;
		},
	},
	miner: {
		name: "Miner's Cape", rarity: 'common', lining: 0x26272b, trim: 0x1b1c1f,
		paint(u, v, px, py) {
			let c = mul(C(0x3a3b40), 0.8 + fbm(u * 10, v * 16, 21, 3) * 0.4);
			const cell = hash2(Math.floor(px / 3), Math.floor(py / 3), 22);
			if (cell > 0.9 && v < 0.84) {
				const ores = [0xf2c94c, 0x5ce6e0, 0xd8322b, 0x3bcb6a, 0x2f55c9];
				const ore = ores[Math.floor(hash2(Math.floor(px / 3), Math.floor(py / 3), 23) * ores.length)];
				if (hash2(px, py, 24) > 0.35) c = mul(C(ore), 0.8 + hash2(px, py, 25) * 0.4);
			}
			if (v > 0.86) c = mod(Math.floor((px + py) / 4), 2) ? C(0xf2a91e) : C(0x1a1a1a);
			return c;
		},
	},
	squire: {
		name: "Squire's Cape", rarity: 'common', lining: 0x15275a, trim: 0xb3261e,
		paint(u, v) {
			let c = C(0x1f3a7a);
			if (v > 0.3 && v < 0.4) c = C(0xc9ced6);
			if (Math.abs(v - 0.3) < 0.008 || Math.abs(v - 0.4) < 0.008) c = C(0x8d939c);
			const dx = Math.abs(u - 0.5) * ASPECT, dy = Math.abs(v - 0.66);
			if (dx + dy < 0.09) c = dx + dy > 0.065 ? C(0x8d939c) : C(0xdfe3e8);
			if (u < 0.05 || u > 0.95 || v > 0.93) c = C(0xb3261e);
			return mul(c, grain(u, v, 31, 0.03));
		},
	},
	guard: {
		name: "Guard's Cape", rarity: 'common', lining: 0x5e1010, trim: 0xc79a2e,
		paint(u, v, px) {
			let c = mul(C(0x8e1b1b), 0.92 + fbm(u * 6, v * 9, 41, 2) * 0.16);
			const bar = mod(px, 8) < 2 && px > 2 && px < 37;
			const point = 0.86 - Math.abs(mod(px, 8) - 0.5) * 0.004;
			if (bar && v > 0.38 && v < point) c = C(0x2a0f0f);
			if (Math.abs(v - 0.44) < 0.012) c = C(0x2a0f0f);
			if (v > 0.9) c = C(0xc79a2e);
			return c;
		},
	},
	sailor: {
		name: "Sailor's Cape", rarity: 'common', lining: 0x1c2d5a, trim: 0xc0392b,
		paint(u, v, px, py) {
			let c = mod(py, 8) < 3 ? C(0x1c2d5a) : C(0xf1f1ec);
			if (v < 0.14) c = C(0x1c2d5a);
			if (v < 0.14 && Math.abs(v - 0.1) < 0.01) c = C(0xf1f1ec);
			if (v > 0.91) c = C(0xc0392b);
			return mul(c, grain(u, v, 51, 0.03));
		},
	},
	// -------------------------------------------------------------- uncommon
	ranger: {
		name: "Ranger's Cloak", rarity: 'uncommon', lining: 0x1d3a1c, trim: 0x5b3e22,
		paint(u, v) {
			let c = mul(C(0x2f5e2e), 0.9 + fbm(u * 7, v * 11, 61, 3) * 0.2);
			const ch = mod(v * 9 + Math.abs(u - 0.5) * 2.4, 1);
			if (ch < 0.16) c = C(0x4d8b3a);
			else if (ch < 0.24) c = C(0x234522);
			const edge = 0.89 + Math.abs(mod(u * 10, 2) - 1) * 0.05;
			if (v > edge) c = C(0x5b3e22);
			return c;
		},
	},
	prospector: {
		name: "Prospector's Cape", rarity: 'uncommon', lining: 0x6b4a1e, trim: 0x6b4a1e,
		paint(u, v) {
			let c = mul(C(0xb0813a), 0.9 + fbm(u * 8, v * 12, 71, 3) * 0.2);
			for (const row of [0.25, 0.5, 0.75]) {
				const zig = row + (Math.abs(mod(u * 8, 2) - 1) - 0.5) * 0.05;
				const d = Math.abs(v - zig);
				if (d < 0.011) c = C(0xf3d36b);
				else if (d < 0.022) c = C(0x6b4a1e);
			}
			if (v > 0.91) c = C(0x6b4a1e);
			return c;
		},
	},
	berserker: {
		name: "Berserker's Cape", rarity: 'uncommon', lining: 0x2e0708, trim: 0x150506,
		paint(u, v) {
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
			const edge = 0.9 + hash2(Math.floor(u * 10), 3, 82) * 0.05;
			if (v > edge) c = C(0x150506);
			return c;
		},
	},
	sentinel: {
		name: "Sentinel's Cape", rarity: 'uncommon', lining: 0x2c333b, trim: 0x2c333b,
		paint(u, v, px, py) {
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
			if (u < 0.04 || u > 0.96 || v > 0.93) c = C(0x2c333b);
			return mul(c, grain(u, v, 91, 0.03));
		},
	},
	herbalist: {
		name: "Herbalist's Cape", rarity: 'uncommon', lining: 0x4e6b3f, trim: 0x4e6b3f,
		paint(u, v) {
			let c = mul(C(0x7e9c6b), 0.92 + fbm(u * 6, v * 9, 101, 3) * 0.16);
			const vine = 0.5 + Math.sin(v * 14) * 0.22;
			if (Math.abs(u - vine) * ASPECT < 0.012) c = C(0x4e6b3f);
			const r = rng(1234), petals = [0xf4f1e6, 0xa77bca, 0xe58fb0, 0xf4f1e6];
			for (let i = 0; i < 14; i++) {
				const fx = r(), fy = 0.06 + r() * 0.78, col = petals[i % petals.length];
				const dx = (u - fx) * ASPECT, dy = v - fy, d = Math.hypot(dx, dy);
				const a = Math.atan2(dy, dx);
				const petal = 0.028 * (0.6 + 0.4 * Math.abs(Math.cos(a * 2.5)));
				if (d < 0.009) c = C(0xf2c94c);
				else if (d < petal) c = C(col);
			}
			if (v > 0.91) c = C(0x4e6b3f);
			return c;
		},
	},
	// ------------------------------------------------------------------ rare
	gale: {
		name: 'Gale Cape', rarity: 'rare', lining: 0x3b8fd9, trim: 0x3b8fd9,
		paint(u, v) {
			let c = mix(C(0x6ec6ff), C(0xe9f6ff), v);
			// wind swirls: spirals
			for (const [cx, cy, s] of [[0.3, 0.3, 1], [0.7, 0.58, -1], [0.35, 0.8, 1]]) {
				const dx = (u - cx) * ASPECT, dy = v - cy, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx) * s;
				const spiral = mod(a / (Math.PI * 2) - d * 9, 1);
				if (d < 0.17 && spiral < 0.12) c = mix(c, C(0xffffff), 0.8 * (1 - d / 0.17));
			}
			if (v > 0.92) c = C(0x3b8fd9);
			return c;
		},
	},
	knight: {
		name: "Knight's Cape", rarity: 'rare', lining: 0x16226b, trim: 0xe2b13c,
		paint(u, v) {
			let c = mul(C(0x22339a), 0.94 + fbm(u * 6, v * 10, 121, 2) * 0.12);
			const ch = v - (0.42 + Math.abs(u - 0.5) * 0.5);
			if (ch > 0 && ch < 0.1) c = C(0xe2b13c);
			if ((ch > -0.012 && ch <= 0) || (ch >= 0.1 && ch < 0.112)) c = C(0x7a5a14);
			const dx = (u - 0.5) * ASPECT, dy = v - 0.24, a = Math.atan2(dy, dx), d = Math.hypot(dx, dy);
			if (d < 0.07 * (0.45 + 0.55 * Math.pow(Math.abs(Math.cos(a * 2.5)), 6))) c = C(0xe2b13c);
			if (u < 0.045 || u > 0.955 || v > 0.93) c = C(0xe2b13c);
			return c;
		},
	},
	delver: {
		name: "Delver's Cape", rarity: 'rare', lining: 0x16102a, trim: 0x16102a,
		paint(u, v) {
			let c = mul(C(0x2b1b47), 0.8 + fbm(u * 9, v * 14, 131, 3) * 0.4);
			const r = rng(555);
			for (let i = 0; i < 9; i++) {
				const bx = 0.06 + r() * 0.88, h = 0.16 + r() * 0.3, w = 0.035 + r() * 0.03, lean = (r() - 0.5) * 0.5;
				const top = 0.92 - h;
				if (v > top && v < 0.92) {
					const t = (v - top) / h, cx = bx + lean * (1 - t) * 0.2;
					const half = w * Math.min(1, t * 3);
					const dx = (u - cx) * ASPECT;
					if (Math.abs(dx) < half) c = dx < -half * 0.3 ? C(0x7a4bc2) : dx > half * 0.4 ? C(0xe0c3ff) : C(0xb07cf0);
				}
			}
			if (v > 0.92) c = C(0x16102a);
			return c;
		},
	},
	lifebloom: {
		name: 'Lifebloom Cape', rarity: 'rare', lining: 0xa8324f, trim: 0xa8324f,
		paint(u, v) {
			let c = mix(C(0xe86a8a), C(0xf7b6c8), v);
			const r = rng(7777);
			for (let i = 0; i < 18; i++) {
				const px = r(), py = r() * 0.88, a = r() * Math.PI;
				const dx = (u - px) * ASPECT, dy = v - py;
				const x = dx * Math.cos(a) + dy * Math.sin(a), y = -dx * Math.sin(a) + dy * Math.cos(a);
				if ((x * x) / 0.0006 + (y * y) / 0.00018 < 1) c = mix(c, C(i % 3 ? 0xffd1dc : 0xffffff), 0.85);
			}
			const dx = (u - 0.5) * ASPECT, dy = v - 0.5, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
			const bloom = 0.11 * (0.55 + 0.45 * Math.abs(Math.cos(a * 2.5)));
			if (d < 0.025) c = C(0xffe08a);
			else if (d < bloom) c = mix(C(0xfff0f4), C(0xff8fab), d / bloom);
			if (Math.abs(dy - 0.16) < 0.04 && Math.abs(dx) < 0.012 && dy > 0) c = C(0x5aa04a);
			if (v > 0.92) c = C(0xa8324f);
			return c;
		},
	},
	tidecaller: {
		name: "Tidecaller's Cape", rarity: 'rare', lining: 0x0a2e3d, trim: 0x0a2e3d,
		paint(u, v) {
			let c = mix(C(0x0e6b73), C(0x0a3d52), v);
			for (let row = 0; row < 7; row++) {
				const y0 = 0.1 + row * 0.12, wave = y0 + Math.sin(u * Math.PI * 4 + row * 1.3) * 0.025;
				const d = v - wave;
				if (d > 0 && d < 0.018) c = C(0xcff5f2);
				else if (d >= 0.018 && d < 0.05) c = mix(c, C(0x2aa4a8), 0.6);
			}
			if (v > 0.93) c = C(0x0a2e3d);
			return mul(c, grain(u, v, 141, 0.03));
		},
	},
	// ------------------------------------------------------------------ epic
	sunforged: {
		name: 'Sunforged Cape', rarity: 'epic', lining: 0x6e2a08, trim: 0xffd25a,
		paint(u, v) {
			const dx = (u - 0.5) * ASPECT, dy = v - 0.98, d = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
			let c = mod(Math.floor((a + Math.PI) / (Math.PI / 14)), 2) ? C(0xf6c344) : C(0xe2771b);
			c = mix(c, C(0xb34a0d), smooth(0.25, 0.95, d));
			if (d < 0.2) c = mix(C(0xfff4c0), C(0xffe38a), d / 0.2);
			else if (d < 0.215) c = C(0xffd25a);
			if (u < 0.04 || u > 0.96) c = C(0xffd25a);
			return c;
		},
	},
	aegis: {
		name: 'Aegis Cape', rarity: 'epic', lining: 0x2a3a52, trim: 0xd4a936,
		paint(u, v) {
			const x = u * ASPECT * 7, y = v * 7;
			const a = mod(x + y, 1), b = mod(x - y, 1);
			let c = (Math.floor(x + y) + Math.floor(x - y)) % 2 ? C(0xeef2f6) : C(0x8eb4d6);
			if (a < 0.06 || b < 0.06) c = C(0xbfc6ce);
			const dx = (u - 0.5) * ASPECT, dy = v - 0.42;
			if (Math.abs(dx) + Math.abs(dy) * 0.8 < 0.07) c = Math.abs(dx) + Math.abs(dy) * 0.8 < 0.05 ? C(0x2d63c8) : C(0xd4a936);
			if (u < 0.05 || u > 0.95 || v > 0.92 || v < 0.03) c = C(0xd4a936);
			return mul(c, grain(u, v, 151, 0.03));
		},
	},
	windrunner: {
		name: "Windrunner's Cape", rarity: 'epic', lining: 0x075c45, trim: 0x075c45,
		paint(u, v) {
			let c = mix(C(0x0f8f6a), C(0x2fd1c5), clamp(u * 0.5 + v * 0.6));
			const r = rng(31337);
			for (let i = 0; i < 16; i++) {
				const y0 = r(), x0 = r() * 0.6, len = 0.2 + r() * 0.4;
				const y = y0 + (u - x0) * 0.25;
				if (u > x0 && u < x0 + len && Math.abs(v - y) < 0.006 + 0.004 * (1 - (u - x0) / len)) c = mix(c, C(0xffffff), 0.75 * (1 - (u - x0) / len));
			}
			if (v > 0.92) c = C(0x075c45);
			return c;
		},
	},
	// ------------------------------------------------------------- legendary
	glacius: {
		name: 'Frostmantle of Glacius', rarity: 'legendary', lining: 0x9fcdf2, trim: 0x5e9bd1,
		source: 'Won by felling Glacius, Dragon of Frost',
		paint(u, v) {
			let c = mix(C(0xdcf2ff), C(0x7fb8e8), v * 0.9);
			c = mul(c, 0.93 + fbm(u * 6, v * 10, 161, 3) * 0.14);
			c = mix(c, C(0xffffff), frostLine(u, v, 1 / 40) * 0.7);
			// icicle hem
			const tooth = 0.9 + Math.abs(mod(u * 8, 2) - 1) * 0.07;
			if (v > tooth) c = mix(C(0x5e9bd1), C(0xc8ecff), (v - tooth) * 8);
			return c;
		},
	},
	vorgrath: {
		name: 'Ashen Mantle of Vorgrath', rarity: 'legendary', lining: 0x3a0b06, trim: 0x1a1514,
		source: 'Won by felling Vorgrath, the Ashen Tyrant',
		paint(u, v) {
			let c = mul(C(0x2a2524), 0.75 + fbm(u * 8, v * 13, 171, 4) * 0.5);
			const k = crack(u, v);
			c = mix(c, mix(C(0x8a2a10), C(0xd0501a), v), k);
			if (v > 0.93) c = mix(C(0x1a1514), C(0xa0300e), hash2(Math.floor(u * 40), Math.floor(v * 64), 172) * 0.6);
			return c;
		},
	},
	mythrax: {
		name: 'Stormcloak of Mythrax', rarity: 'legendary', lining: 0x1b1f3a, trim: 0xc9a227,
		source: 'Won by felling Mythrax, Lord of Dragons',
		paint(u, v) {
			let c = mix(C(0x2b3340), C(0x3a4558), fbm(u * 5, v * 8, 181, 4));
			c = mix(c, C(0x1c222c), smooth(0.55, 0.8, fbm(u * 3 + 7, v * 5, 182, 3)) * 0.6);
			c = mix(c, C(0x4a4220), veinGlow(STORM_BASE, u, v, 0.02) * 0.3);
			c = mix(c, C(0x9a8226), veinAt(STORM_BASE, u, v, 1 / 40, 0.55) * 0.6);
			if (v > 0.93 || u < 0.03 || u > 0.97) c = C(0xc9a227);
			if (v > 0.93 && Math.abs(mod(u * 10, 1) - 0.5) < 0.12) c = C(0x7a6214);
			return c;
		},
	},
	// ---------------------------------------------------------------- mythic
	dark_matter: {
		name: 'Dark Matter Cape', rarity: 'mythic', lining: 0x12081f, trim: 0x6b2fd1,
		source: 'Won by slaying the Ender Dragon',
		paint(u, v, px, py) {
			let c = C(0x0b0614);
			const n = fbm(u * 3, v * 5, 191, 5), m = fbm(u * 4 + 3, v * 6, 192, 4);
			c = mix(c, C(0x3a1468), smooth(0.45, 0.8, n));
			c = mix(c, C(0x7a1f8f), smooth(0.6, 0.85, m) * 0.7);
			const s = hash2(px, py, 193);
			if (s > 0.985) c = mix(c, C(0xffffff), 0.6 + hash2(px, py, 194) * 0.4);
			const edge = Math.min(u, 1 - u) * ASPECT, glow = Math.exp(-Math.min(edge, 1 - v) / 0.02);
			c = mix(c, C(0x9b5cff), glow * 0.8);
			return c;
		},
	},
};
const ORDER = Object.keys(CAPES);

const LINING_NOISE = 0.05;
/** The full 256×128 cape texture (4× vanilla's 64×32 layout). */
function capeTexture(id) {
	const cape = CAPES[id], im = image(256, 128), S = 4;
	const lining = (u, v) => mul(C(cape.lining), (1 - LINING_NOISE) + fbm(u * 6, v * 9, 300, 2) * LINING_NOISE * 2 - 0.04 * v);
	const trim = C(cape.trim);
	// outer face (north): u 1..11, v 1..17
	fill(im, 1 * S, 1 * S, 10 * S, 16 * S, (u, v, px, py) => cloth(cape.paint(u, v, px, py), u, v));
	// inner face (south): u 12..22; seen from the wearer's back, mirrored
	fill(im, 12 * S, 1 * S, 10 * S, 16 * S, (u, v) => cloth(lining(u, v), 1 - u, v));
	// side edges, top and bottom
	fill(im, 0, 1 * S, 1 * S, 16 * S, () => mul(trim, 0.85));
	fill(im, 11 * S, 1 * S, 1 * S, 16 * S, () => mul(trim, 0.85));
	fill(im, 1 * S, 0, 10 * S, 1 * S, () => mul(trim, 0.7));
	fill(im, 11 * S, 0, 10 * S, 1 * S, () => mul(trim, 0.9));
	return im;
}

// ------------------------------------------------------------------------------------------------ overlay textures

/** frost_fx 256²: glow lines (0,0,80,128), mist tile (128,0), sparkle tile (128,128). */
function frostFx() {
	const im = image(256, 256);
	fill(im, 0, 0, 80, 128, (u, v) => {
		const k = frostLine(u, v, 1 / 80);
		const a = k;
		return [...mix(C(0x8fd8ff), C(0xffffff), k), a * 255];
	});
	fill(im, 128, 0, 128, 128, (u, v) => {
		const w = fbm(u * 4, v * 4, 400, 3, 4, 4);
		const n = fbm(u * 4 + w * 1.5, v * 4 + w * 0.8, 401, 5, 4, 4);
		const a = smooth(0.42, 0.78, n);
		return [...mix(C(0xa8dcff), C(0xffffff), a), a * 200];
	});
	fill(im, 128, 128, 128, 128, () => [255, 255, 255, 0]);
	const r = rng(402);
	for (let i = 0; i < 26; i++) sparkle(im, 128, 128, 128, 128, r() * 128, r() * 128, 2 + r() * 4, C(0xe6f8ff));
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
		// tongues of flame: noise stretched upward, repeating both ways (it scrolls)
		const w = fbm(u * 6, v * 2, 500, 3, 6, 2);
		const n = fbm(u * 6 + w * 0.6, v * 2 + w * 1.2, 501, 4, 6, 2);
		const t = smooth(0.38, 0.85, n);
		const col = t < 0.5 ? mix(C(0x9e1a05), C(0xff6a10), t * 2) : mix(C(0xff6a10), C(0xffe08a), (t - 0.5) * 2);
		return [...col, smooth(0.0, 0.45, t) * 235];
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
/** void_fx 256²: glowing rim (0,0,80,128), nebula tile (128,0), stars tile (128,128). */
function voidFx() {
	const im = image(256, 256);
	fill(im, 0, 0, 80, 128, (u, v) => {
		const edge = Math.min(Math.min(u, 1 - u) * ASPECT, Math.min(v, 1 - v));
		const k = Math.exp(-edge / 0.025);
		return [...mix(C(0x7b3cff), C(0xe6ccff), k * k), clamp(k) * 255];
	});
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

// ------------------------------------------------------------------------------------------------- icons and sprites

/** 16×16 item icon: a cape on a hanger bar, filled with the cape's own design. */
function itemIcon(id) {
	const cape = CAPES[id], im = image(16, 16);
	const halfW = (y) => 3.2 + (y - 3) * 0.32; // flares towards the hem
	const inside = (x, y) => y >= 3 && y <= 14 && Math.abs(x + 0.5 - 8) <= halfW(y);
	for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
		if (!inside(x, y)) continue;
		const w = halfW(y), u = (x + 0.5 - 8 + w) / (2 * w), v = (y - 3 + 0.5) / 12;
		let c = cloth(cape.paint(clamp(u), clamp(v), Math.floor(u * 40), Math.floor(v * 64)), u, v);
		const edge = !inside(x - 1, y) || !inside(x + 1, y) || !inside(x, y + 1);
		if (edge) c = mul(c, 0.55);
		put(im, x, y, c);
	}
	// collar bar + clasp
	for (let x = 4; x <= 11; x++) put(im, x, 2, mul(C(cape.trim), 0.75));
	put(im, 7, 2, C(0xf2d16b));
	put(im, 8, 2, C(0xf2d16b));
	const glow = { glacius: 0xbfeaff, vorgrath: 0xff7a20, mythrax: 0xffe14a, dark_matter: 0xb57bff }[id];
	if (glow) for (const [x, y] of [[3, 13], [12, 12], [6, 15], [10, 15]]) if (!inside(x, y)) put(im, x, y, C(glow), 170);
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
			const width = Math.pow(Math.sin(Math.PI * Math.pow(t, 0.75)), 0.9) * (0.5 + 0.08 * n);
			const sway = Math.sin(t * 5 + n * 1.7) * 0.08 * (1 - t);
			const off = Math.abs((x + 0.5) / N - 0.5 - sway) * 2;
			a = (1 - smooth(0.35, 1.0, off / Math.max(0.01, width))) * smooth(0.0, 0.3, t) * (1 - smooth(0.85, 1.0, t));
			c = mix([255, 200, 150], [255, 255, 255], clamp(a * 1.2));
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
	console.log(`capes: ${ORDER.length} capes, 4 overlay textures, ${Object.values(PARTICLES).reduce((a, b) => a + b)} particle sprites`);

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
				put(sheet, ox + x, oy + y, p, 255);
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
