// The Fire Drake: the common hatchling. Same skeleton (bones, joints) as the bosses, so it plays Vorgrath's animations
// (the client shrinks it and gives it a baby's big head). Its colours come from its genes, so the texture is painted
// in layers the game tints: body (main colour), markings + wing membranes (second colour, one texture per pattern),
// horns / claws / spines (horn colour), details that keep their own colour (teeth, maw, nostrils), and emissive eyes
// (eye colour) and ember cracks (the rare "ember" look). Horns, spines and tail tips come in several shapes, each in
// its own bones the game shows or hides: horns h0 swept, h1 ram, h2 crown, h3 nose; spines s0 spikes, s1 sail,
// s2 plates; tail t0 spade, t1 club, t2 plain.
'use strict';
const { Model, hash3, mix, smooth } = require('./model');
const glacius = require('./glacius');
const { scales, faceUV } = glacius.poses;

const SIDES = [['l', -1], ['r', 1]];
const mx = (s, from, size) => s < 0 ? from : [-(from[0] + size[0]), from[1], from[2]];
const mp = (s, p) => s < 0 ? p : [-p[0], p[1], p[2]];
const mr = (s, r) => s < 0 ? r : [r[0], -r[1], -r[2]];

/** Pivots of the bones the spines ride on (they move with them). */
const RIDGE = { neck1: [0, 27, -16], neck2: [0, 27, -26], chest: [0, 24, -8], body: [0, 22, 15], tail1: [0, 25, 21], tail2: [0, 25, 31], tail3: [0, 25, 42], tail4: [0, 25, 53] };

function geometry() {
	const m = new Model({ texWidth: 256, density: 2 });
	const box = (bone, from, size, mat, o) => m.box(bone, from, size, mat, o);
	const sbox = (s, bone, from, size, mat, o) => m.box(bone, mx(s, from, size), size, mat, o);

	m.bone('base', null, [0, 0, 0]);
	m.bone('body', 'base', [0, 22, 15]);
	box('body', [-9, 15, -12], [18, 15, 28], 'hide');
	box('body', [-8, 16, 14], [16, 13, 8], 'hide');
	box('body', [-7, 14, -10], [14, 1, 30], 'belly');

	m.bone('chest', 'body', [0, 24, -8]);
	box('chest', [-10, 16, -19], [20, 17, 10], 'chest');

	m.bone('neck1', 'chest', [0, 27, -16], [-35, 0, 0]);
	box('neck1', [-5, 22, -27], [10, 10, 12], 'hide');
	m.bone('neck2', 'neck1', [0, 27, -26], [-12, 0, 0]);
	box('neck2', [-4.5, 22.5, -36], [9, 9, 11], 'hide');
	m.bone('head', 'neck2', [0, 27, -35], [47, 0, 0]);
	box('head', [-6, 22, -46], [12, 10, 12], 'skull');
	box('head', [-4.5, 23, -57], [9, 7, 12], 'snout');
	box('head', [-6.5, 31, -47], [13, 2, 5], 'brow');
	box('head', [-4, 22, -56.5], [8, 2, 11], 'teeth_up');
	m.bone('jaw', 'head', [0, 24, -38]);
	box('jaw', [-4, 20, -56], [8, 4, 18], 'jaw');
	box('jaw', [-3.5, 24, -55], [7, 2, 10], 'teeth_low');

	// horn anchors (named like the bosses'), each holding the four horn shapes
	for (const [k, s] of SIDES) {
		m.bone('horn_' + k, 'head', mp(s, [-4, 32, -40]), mr(s, [18, -12, 0]));
		m.bone('horn2_' + k, 'horn_' + k, mp(s, [-4, 32, -28.5]), mr(s, [10, -4, 0]));
		m.bone('cheek_' + k, 'head', mp(s, [-5, 27, -38]), mr(s, [6, -22, 0]));
		// h0: swept back, two segments
		m.bone('h0_' + k, 'horn_' + k, mp(s, [-4, 32, -40]));
		sbox(s, 'h0_' + k, [-5.5, 30.5, -40], [3, 3, 10], 'horn');
		sbox(s, 'h0_' + k, [-5, 31, -30], [2, 2, 6], 'horn');
		sbox(s, 'h0_' + k, [-4.5, 31.5, -24], [1, 1, 4], 'horn');
		// h1: ram horns curling out, back and down
		m.bone('h1_' + k, 'head', mp(s, [-5, 31, -41]), mr(s, [0, 0, -30]));
		sbox(s, 'h1_' + k, [-11, 29, -43], [6, 4, 4], 'horn');
		sbox(s, 'h1_' + k, [-13, 25, -42], [3, 6, 4], 'horn');
		sbox(s, 'h1_' + k, [-12.5, 23, -46], [3, 3, 4], 'horn');
		sbox(s, 'h1_' + k, [-12, 23.5, -48], [2, 2, 2], 'horn');
		// h3: little brow nubs (with the nose horn)
		m.bone('h3_' + k, 'head', mp(s, [-4, 32, -42]));
		sbox(s, 'h3_' + k, [-5, 32, -43], [2, 2, 2], 'horn');
		// cheek spurs: every drake has them
		sbox(s, 'cheek_' + k, [-7, 25.5, -38.5], [2, 2, 5], 'horn');
	}
	// h2: a crown of short spikes round the back of the skull
	m.bone('h2', 'head', [0, 32, -40]);
	for (const [x, z, h] of [[-5, -40, 3], [-2.5, -38.5, 4], [1.5, -38.5, 4], [4, -40, 3], [-0.5, -42, 3]]) box('h2', [x, 32, z], [1, h, 2], 'horn');
	// h3: a horn on the nose
	m.bone('h3', 'head', [0, 30, -52]);
	box('h3', [-1, 30, -53], [2, 3, 3], 'horn');
	box('h3', [-0.5, 33, -52.5], [1, 2, 2], 'horn');

	// wings
	for (const [k, s] of SIDES) {
		m.bone('wing_' + k, 'chest', mp(s, [-8, 31, -8]), mr(s, [-25, 62, 58]));
		sbox(s, 'wing_' + k, [-34, 29.5, -9.5], [26, 3, 3], 'wingbone');
		sbox(s, 'wing_' + k, [-34, 31, -7], [26, 0, 24], 'membrane_in', { top: true });
		sbox(s, 'wing_' + k, [-25, 32.5, -9], [2, 2, 2], 'claws');
		m.bone('hand_' + k, 'wing_' + k, mp(s, [-34, 31, -8]), mr(s, [0, 28, 8]));
		sbox(s, 'hand_' + k, [-66, 30, -9], [32, 2, 2], 'wingbone');
		sbox(s, 'hand_' + k, [-66, 31, -7], [32, 0, 28], 'membrane_out', { top: true });
		sbox(s, 'hand_' + k, [-37, 31, -12.5], [2, 2, 4], 'claws');
	}

	// legs
	for (const [k, s] of SIDES) {
		m.bone('arm_' + k, 'chest', mp(s, [-12, 26, -13]));
		sbox(s, 'arm_' + k, [-15, 13, -16.5], [6, 15, 7], 'hide');
		m.bone('forearm_' + k, 'arm_' + k, mp(s, [-12, 14, -13]));
		sbox(s, 'forearm_' + k, [-14.5, 4, -15.5], [5, 11, 5], 'leg');
		m.bone('hand_f_' + k, 'forearm_' + k, mp(s, [-12, 4, -13]));
		sbox(s, 'hand_f_' + k, [-15, 0, -20], [6, 4, 9], 'leg');
		sbox(s, 'hand_f_' + k, [-15, 0, -22], [6, 2, 2], 'claws');
		m.bone('thigh_' + k, 'body', mp(s, [-12.5, 24, 15]));
		sbox(s, 'thigh_' + k, [-16.5, 12, 8.5], [8, 16, 12], 'hide');
		m.bone('shin_' + k, 'thigh_' + k, mp(s, [-12.5, 13, 17]));
		sbox(s, 'shin_' + k, [-15, 5, 14], [5, 9, 6], 'leg');
		m.bone('foot_' + k, 'shin_' + k, mp(s, [-12.5, 5, 15]));
		sbox(s, 'foot_' + k, [-15.5, 0, 9], [6, 5, 9], 'leg');
		sbox(s, 'foot_' + k, [-15.5, 0, 7], [6, 2, 2], 'claws');
	}

	// tail, and its three tips
	const tail = [[21, 12, 10, 11, -8], [31, 10, 8, 12, -7], [42, 8, 7, 12, -6], [53, 6, 5, 12, -4], [64, 5, 4, 11, -2], [74, 4, 3, 8, 0]];
	let parent = 'body';
	tail.forEach(([z, w, h, d, rx], i) => {
		const name = 'tail' + (i + 1);
		m.bone(name, parent, [0, 25, z], [rx, 0, 0]);
		box(name, [-w / 2, 25 - h / 2, z - (i ? 1 : 0)], [w, h, d], i >= 4 ? 'tailtip' : 'hide');
		parent = name;
	});
	m.bone('t0', 'tail6', [0, 25, 81]);
	box('t0', [-4, 24.5, 80], [8, 1, 6], 'tip');
	box('t0', [-2.5, 24.5, 86], [5, 1, 2], 'tip');
	box('t0', [-1, 24.5, 88], [2, 1, 1], 'tip');
	m.bone('t1', 'tail6', [0, 25, 81]);
	box('t1', [-3.5, 22, 80], [7, 6, 6], 'club');
	for (const s of [-1, 1]) sbox(s, 't1', [-5.5, 24, 82], [2, 2, 2], 'horn');
	box('t1', [-1, 28, 82], [2, 2, 2], 'horn');
	m.bone('t2', 'tail6', [0, 25, 81]);
	box('t2', [-1.5, 24, 80], [3, 2, 4], 'tailtip');
	box('t2', [-0.5, 24.5, 84], [1, 1, 3], 'tailtip');
	// spines along the ridge: s0 spikes, s1 a sail, s2 plates
	const ridge = {
		neck1: [[-25, 4], [-20, 3]], neck2: [[-34, 3]], chest: [[-18, 4], [-13, 5]], body: [[-8, 5], [-1, 6], [6, 5], [12, 4], [18, 3]],
		tail1: [[23, 3]], tail2: [[33, 3]], tail3: [[44, 2]], tail4: [[55, 2]],
	};
	const topOf = { neck1: 32, neck2: 31.5, chest: 33, body: 30, tail1: 29.5, tail2: 28.5, tail3: 28, tail4: 27.5 };
	for (const [bone, list] of Object.entries(ridge)) {
		for (const n of [0, 1, 2]) m.bone(`s${n}_${bone}`, bone, RIDGE[bone]);
		const y = topOf[bone];
		for (const [z, h] of list) {
			box(`s0_${bone}`, [-0.5, y, z], [1, h, 2], 'spike');
			box(`s1_${bone}`, [-0.5, y, z - 1], [1, h + 2, 6], 'sail');
			box(`s2_${bone}`, [-1, y, z - 1], [2, Math.max(1, h - 1), 4], 'plate');
		}
	}

	return m;
}

// ---- layers ---------------------------------------------------------------------------------------------------

const PATTERNS = ['none', 'stripes', 'spots', 'saddle', 'belly', 'tipped'];
const BONE = [238, 228, 204], MAW = [120, 30, 22], TONGUE = [150, 50, 58], SOCKET = [26, 18, 16], NOSTRIL = [30, 20, 18];
const grey = v => ({ c: [v, v, v] });
const greyC = c => ({ c: [c, c, c].map(x => Math.round(x)) });

function vnoise(x, y, salt) {
	const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
	const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
	const v = (a, b) => hash3(a, b, salt, 61);
	const top = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, bot = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
	return top + (bot - top) * sy;
}

/** Scaled hide as a grey value (the tint gives it its colour): lighter on top, darker low down. */
function hideValue(ctx, lo = 150, hi = 230) {
	const [, y] = ctx.p;
	let v = lo + (hi - lo) * smooth(10, 34, y);
	if (ctx.dir === 'up') v = hi;
	if (ctx.dir === 'down') v = lo * 0.85;
	return scales(ctx, [v, v, v], 5)[0];
}

/** Belly plates: wide bands across the underside and the chest front, lighter than the hide. */
function plates(ctx) {
	const [, v] = faceUV(ctx);
	const band = ((v % 2.5) + 2.5) % 2.5;
	return band < 0.35 ? 170 : 232 + 16 * (band / 2.5);
}

const isBelly = ctx => ctx.cube.mat === 'belly' || ctx.cube.mat === 'chest' && (ctx.dir === 'down' || ctx.dir === 'north')
	|| ctx.cube.mat === 'jaw' && ctx.dir === 'down';

/** The eye on each side of the skull: 0 outside, else how close to its centre (0-1). */
function eyeAt(ctx) {
	if (ctx.cube.mat !== 'skull' || (ctx.dir !== 'west' && ctx.dir !== 'east')) return 0;
	const [, y, z] = ctx.p;
	const ex = (z + 42.5) / 2.2, ey = (y - 29) / 1.5;
	const r = ex * ex + ey * ey * 1.3;
	return r < 1 ? 1 - r : 0;
}

/** Membrane outline: a scalloped trailing edge between the finger bones. */
function memAlpha(ctx) {
	return ctx.t > 0.88 && Math.sin(ctx.s * Math.PI * 4) > 0.2 ? 0 : 255;
}

/** Whether a hide pixel is covered by markings of this pattern (0-1). */
function marking(ctx, pattern) {
	const [x, y, z] = ctx.p;
	const mat = ctx.cube.mat;
	const bone = ctx.cube.bone.name;
	const top = ctx.dir === 'up' || y > 24;
	switch (pattern) {
		case 'stripes': {
			if (!top || ctx.dir === 'down') return 0;
			const along = bone.startsWith('neck') || bone === 'head' ? -z * 1.0 : z;
			const w = ((along % 6) + 6) % 6;
			return w < 2.2 ? 1 : 0;
		}
		case 'spots': {
			if (ctx.dir === 'down') return 0;
			const [u, v] = faceUV(ctx);
			return vnoise(u / 2.6, v / 2.6, 31) > 0.68 ? 1 : 0;
		}
		case 'saddle': {
			if (!(bone === 'body' || bone === 'chest' || bone.startsWith('tail1'))) return 0;
			if (ctx.dir === 'down') return 0;
			return y > 25 + 2 * Math.sin(z * 0.35) ? 1 : 0;
		}
		case 'belly':
			return isBelly(ctx) || (mat === 'hide' && ctx.dir === 'down') || mat === 'jaw' && ctx.dir !== 'up' ? 1 : 0;
		case 'tipped':
			return bone === 'tail5' || bone === 'tail6' || bone.startsWith('foot_') || bone.startsWith('hand_f_') || mat === 'snout' && z < -52
				|| bone.startsWith('h') && mat === 'horn' ? 1 : 0;
		default:
			return 0;
	}
}

/** Ember cracks (the rare look): lines along the borders of jittered cells, some of them glowing. */
function crack(ctx) {
	const [u0, v0] = faceUV(ctx);
	const salt = ctx.dir.length * 7;
	const CELL = 4.0, u = u0 / CELL, v = v0 / CELL;
	const ci = Math.floor(u), cj = Math.floor(v);
	let d1 = 1e9, d2 = 1e9, a = null, b = null;
	for (let i = ci - 1; i <= ci + 1; i++) for (let j = cj - 1; j <= cj + 1; j++) {
		const px = i + 0.15 + 0.7 * hash3(i, j, salt, 71), py = j + 0.15 + 0.7 * hash3(i, j, salt, 72);
		const d = Math.hypot(u - px, v - py);
		if (d < d1) { d2 = d1; b = a; d1 = d; a = [i, j]; } else if (d < d2) { d2 = d; b = [i, j]; }
	}
	const w = 0.08, gap = d2 - d1;
	if (gap > w) return 0;
	const lo = a[0] * 7919 + a[1] < b[0] * 7919 + b[1] ? a : b, hi = lo === a ? b : a;
	if (hash3(lo[0] * 31 + hi[0], lo[1] * 37 + hi[1], salt, 73) > 0.35) return 0;
	return 1 - gap / w;
}

const HIDE_MATS = new Set(['hide', 'leg', 'chest', 'belly', 'skull', 'snout', 'jaw', 'brow', 'wingbone', 'tailtip']);
const HORN_MATS = new Set(['horn', 'claws', 'spike', 'plate', 'tip', 'club']);

/** Grey horn: ringed, lighter toward the tip. */
function hornValue(ctx) {
	const [u, v] = faceUV(ctx);
	const along = ctx.dir === 'west' || ctx.dir === 'east' ? ctx.s : 0.5;
	let g = 150 + 100 * smooth(0.0, 0.9, along);
	const ring = ctx.dir === 'west' || ctx.dir === 'east' ? u : v;
	if (((ring % 2) + 2) % 2 < 0.45) g *= 0.8;
	if (ctx.dir === 'down') g *= 0.85;
	if (ctx.cube.mat === 'claws') g = 225;
	return g;
}

/** Teeth: a row of points; the rest of the strip is see-through. */
function teeth(ctx, hang) {
	if (ctx.dir === 'up' || ctx.dir === 'down') return null;
	const [u] = faceUV(ctx);
	const along = ((u % 2) + 2) % 2 / 2, tip = hang ? ctx.t : 1 - ctx.t;
	return Math.abs(along - 0.5) > 0.5 * (1 - tip * 0.85) ? null : mix(BONE, [255, 248, 230], tip);
}

/**
 * Materials for one layer: 'body', 'mark:<pattern>', 'horn', 'detail', 'eyes', 'ember'. A material returns null where
 * the layer leaves the pixel see-through (the layer under it shows).
 */
function layer(name) {
	const [kind, pattern] = name.split(':');
	const mat = name => ctx => paint(kind, pattern, name, ctx);
	const out = {};
	for (const n of ['hide', 'leg', 'chest', 'belly', 'skull', 'snout', 'jaw', 'brow', 'wingbone', 'tailtip', 'horn', 'claws', 'spike', 'sail',
		'plate', 'tip', 'club', 'membrane_in', 'membrane_out', 'teeth_up', 'teeth_low']) out[n] = mat(n);
	return out;
}

function paint(kind, pattern, mat, ctx) {
	const membrane = mat === 'membrane_in' || mat === 'membrane_out';
	const teethMat = mat === 'teeth_up' || mat === 'teeth_low';
	switch (kind) {
		case 'body': {
			if (membrane) {
				const a = memAlpha(ctx);
				return { c: [200, 200, 200], a };
			}
			if (teethMat) {
				const t = teeth(ctx, mat === 'teeth_up');
				return t ? { c: t } : { c: [0, 0, 0], a: 0 };
			}
			if (HORN_MATS.has(mat)) return grey(hornValue(ctx));
			if (mat === 'sail') return grey(210);
			if (isBelly(ctx)) return grey(plates(ctx));
			const lo = mat === 'leg' ? 130 : 150;
			return greyC(hideValue(ctx, lo, 232));
		}
		case 'mark': {
			if (membrane) {
				if (!memAlpha(ctx)) return null;
				// veins fanning out from the bone, lighter toward the edge
				const vein = Math.abs(Math.sin(ctx.s * Math.PI * 4)) < 0.12 ? 0.78 : 1.0;
				return greyC((175 + 70 * ctx.t) * vein);
			}
			if (mat === 'sail') {
				const rib = ((faceUV(ctx)[0] % 2) + 2) % 2 < 0.4 ? 0.8 : 1.0;
				return greyC((200 + 50 * ctx.t) * rib);
			}
			if (!HIDE_MATS.has(mat) && !(pattern === 'tipped' && HORN_MATS.has(mat))) return null;
			if (eyeAt(ctx) > 0) return null;
			if (marking(ctx, pattern) <= 0) return null;
			return isBelly(ctx) ? grey(plates(ctx)) : greyC(hideValue(ctx, 175, 245));
		}
		case 'horn':
			if (!HORN_MATS.has(mat)) return null;
			return grey(hornValue(ctx));
		case 'detail': {
			if (teethMat) {
				const t = teeth(ctx, mat === 'teeth_up');
				return t ? { c: t } : null;
			}
			const [x, y] = ctx.p;
			if (mat === 'snout' && ctx.dir === 'down') return { c: MAW };
			if (mat === 'jaw' && ctx.dir === 'up') return { c: Math.abs(x) < 1.6 ? TONGUE : MAW };
			if (mat === 'snout' && ctx.dir === 'north' && y >= 27 && y < 29 && Math.abs(Math.abs(x) - 2.2) < 0.8) return { c: NOSTRIL };
			const e = eyeAt(ctx);
			if (e > 0) return { c: SOCKET };
			return null;
		}
		case 'eyes': {
			const e = eyeAt(ctx);
			if (e <= 0) return null;
			// slit pupil: dark (adds nothing), the iris glows, hotter at the centre
			const [, y, z] = ctx.p;
			if (Math.abs(z + 42.5) < 0.32 && Math.abs(y - 29) < 1.2) return { c: [0, 0, 0] };
			const g = 170 + 85 * e;
			return { c: [g, g, g] };
		}
		case 'ember': {
			if (!HIDE_MATS.has(mat)) return null;
			const k = crack(ctx);
			if (k <= 0) return null;
			const g = 120 + 135 * k;
			return { c: [g, g, g] };
		}
	}
	return null;
}

// ---- the egg -------------------------------------------------------------------------------------------------

/** The egg block's model: stacked boxes making an egg 8 wide and 11 tall (game units: 1/16 block). */
function egg() {
	const m = new Model({ texWidth: 64, density: 1 });
	m.bone('egg', null, [0, 0, 0]);
	for (const [y, h, w] of [[0, 1, 6], [1, 5, 8], [6, 2, 7], [8, 2, 6], [10, 1, 4]]) m.box('egg', [-w / 2, y, -w / 2], [w, h, w], 'shell');
	return m;
}

module.exports = { name: 'fire_drake', geometry, layer, PATTERNS, egg, vnoise };
