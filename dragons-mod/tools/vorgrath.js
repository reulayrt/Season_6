// Vorgrath, the Ashen Tyrant: geometry, materials and animations.
// Look: a hulking, low-slung dragon of ash-grey basalt scales with ember cracks, tall slab plates down the spine,
// a heavy brow, two great horns that sweep out and forward, a chin of basalt spikes, a burning maw and furnace
// seams on the chest, tattered dark red wings with smouldering edges, and a spiked basalt club at the tail tip.
// Phase 2: the cracks, seams and wing edges blaze.
// Same skeleton as Glacius, so the moves both dragons share reuse its animations.
'use strict';
const { Model, anim, pose, hash3, mix, smooth } = require('./model');
const glacius = require('./glacius');
const { sym, WINGS_UP, WINGS_DOWN, WINGS_SPREAD, WINGS_FLARE, WINGS_BACK, WINGS_HALF, LEGS_TUCKED, LEGS_DANGLE, TAIL_STREAM, tailCurl,
	REST, ROAR_UP, ROAR_FWD, INHALE, REAR, SLAM, CROUCH, WINGS_WRAP, flaps, scales, faceUV } = glacius.poses;

// ---- geometry ------------------------------------------------------------------------------------------

const SIDES = [['l', -1], ['r', 1]];
const mx = (s, from, size) => s < 0 ? from : [-(from[0] + size[0]), from[1], from[2]];
const mp = (s, p) => s < 0 ? p : [-p[0], p[1], p[2]];
const mr = (s, r) => s < 0 ? r : [r[0], -r[1], -r[2]];

function geometry() {
	const m = new Model({ texWidth: 256, density: 2 });
	const box = (bone, from, size, mat, o) => m.box(bone, from, size, mat, o);
	const sbox = (s, bone, from, size, mat, o) => m.box(bone, mx(s, from, size), size, mat, o);

	m.bone('base', null, [0, 0, 0]);
	m.bone('body', 'base', [0, 22, 15]);
	box('body', [-10, 14, -12], [20, 17, 28], 'hide');
	box('body', [-9, 15, 14], [18, 15, 8], 'hide');
	// slab plates down the spine, and lower ones along the flanks
	for (const [z, h] of [[-7, 7], [0, 8], [7, 6], [13, 5], [19, 3]]) box('body', [-1, 31, z], [2, h, 5], 'plate');
	for (const s of [-1, 1]) for (const [z, h] of [[-5, 3], [3, 3], [10, 2]]) sbox(s, 'body', [-7, 30, z], [2, h, 4], 'plate');

	m.bone('chest', 'body', [0, 24, -8]);
	box('chest', [-11, 15, -19], [22, 19, 10], 'chest');
	for (const [z, h] of [[-18, 6], [-12, 8]]) box('chest', [-1, 34, z], [2, h, 5], 'plate');

	// neck and head (same joints as Glacius: the breath leaves from the same mouth point)
	m.bone('neck1', 'chest', [0, 27, -16], [-35, 0, 0]);
	box('neck1', [-6, 21.5, -27], [12, 11, 12], 'hide');
	box('neck1', [-1, 32.5, -25], [2, 5, 5], 'plate');
	box('neck1', [-1, 32.5, -19.5], [2, 4, 4], 'plate');
	m.bone('neck2', 'neck1', [0, 27, -26], [-12, 0, 0]);
	box('neck2', [-5, 22, -36], [10, 10, 11], 'hide');
	box('neck2', [-1, 32, -34], [2, 4, 4], 'plate');
	m.bone('head', 'neck2', [0, 27, -35], [47, 0, 0]);
	box('head', [-7, 22, -46], [14, 11, 12], 'skull');
	box('head', [-5, 23, -57], [10, 7, 12], 'snout');
	box('head', [-7.5, 31, -47], [15, 4, 6], 'brow');
	box('head', [-1.5, 30, -56], [3, 2, 9], 'brow');
	box('head', [-1, 32, -54], [2, 3, 2], 'horn');
	box('head', [-4.5, 22, -56.5], [9, 2, 11], 'teeth_up');
	m.bone('jaw', 'head', [0, 24, -38]);
	box('jaw', [-4.5, 20, -56], [9, 4, 18], 'jaw');
	box('jaw', [-4, 24, -55], [8, 2, 10], 'teeth_low');
	box('jaw', [-3.5, 16, -52], [7, 4, 10], 'spikes');
	for (const [k, s] of SIDES) {
		// great horns: out to the side, then sweeping forward and up
		m.bone('horn_' + k, 'head', mp(s, [-6, 31, -41]), mr(s, [0, 0, -24]));
		sbox(s, 'horn_' + k, [-15, 29, -43], [9, 4, 4], 'horn');
		m.bone('horn2_' + k, 'horn_' + k, mp(s, [-14, 31, -41]), mr(s, [-32, -12, 0]));
		sbox(s, 'horn2_' + k, [-15.5, 29.5, -50], [3, 3, 9], 'horn');
		sbox(s, 'horn2_' + k, [-15, 30, -55], [2, 2, 5], 'horn');
		sbox(s, 'horn2_' + k, [-14.5, 30.5, -58], [1, 1, 3], 'horn');
		// a row of short spikes along the back of the skull, cheek spurs
		for (const [z, h] of [[-40, 3], [-37, 2]]) sbox(s, 'head', [-4.5, 33, z], [1, h, 2], 'horn');
		m.bone('cheek_' + k, 'head', mp(s, [-6.5, 25, -38]), mr(s, [6, -24, 0]));
		sbox(s, 'cheek_' + k, [-8, 24, -38.5], [2, 2, 6], 'horn');
	}

	// wings: a little longer than Glacius's, same joints (so the shared poses fit)
	for (const [k, s] of SIDES) {
		m.bone('wing_' + k, 'chest', mp(s, [-8, 31, -8]), mr(s, [-25, 62, 58]));
		sbox(s, 'wing_' + k, [-34, 29.5, -9.5], [26, 3, 3], 'wingbone');
		sbox(s, 'wing_' + k, [-34, 31, -7], [26, 0, 28], 'membrane_in', { top: true });
		for (const x of [-16, -25]) sbox(s, 'wing_' + k, [x, 32.5, -9], [2, 2, 2], 'claws');
		m.bone('hand_' + k, 'wing_' + k, mp(s, [-34, 31, -8]), mr(s, [0, 28, 8]));
		sbox(s, 'hand_' + k, [-66, 30, -9], [32, 2, 2], 'wingbone');
		sbox(s, 'hand_' + k, [-66, 31, -7], [32, 0, 32], 'membrane_out', { top: true });
		sbox(s, 'hand_' + k, [-37, 31, -12.5], [2, 2, 4], 'claws');
	}

	// legs: thicker than Glacius's
	for (const [k, s] of SIDES) {
		m.bone('arm_' + k, 'chest', mp(s, [-12.5, 26, -13]));
		sbox(s, 'arm_' + k, [-16, 13, -17], [7, 15, 8], 'hide');
		m.bone('forearm_' + k, 'arm_' + k, mp(s, [-12.5, 14, -13]));
		sbox(s, 'forearm_' + k, [-15.5, 4, -16], [6, 11, 6], 'leg');
		sbox(s, 'forearm_' + k, [-16.5, 9, -11], [1, 2, 3], 'horn');
		m.bone('hand_f_' + k, 'forearm_' + k, mp(s, [-12.5, 4, -13]));
		sbox(s, 'hand_f_' + k, [-16, 0, -20], [7, 4, 9], 'leg');
		sbox(s, 'hand_f_' + k, [-16, 0, -22], [7, 2, 2], 'claws');

		m.bone('thigh_' + k, 'body', mp(s, [-13, 24, 15]));
		sbox(s, 'thigh_' + k, [-17, 12, 8], [8, 16, 13], 'hide');
		m.bone('shin_' + k, 'thigh_' + k, mp(s, [-13, 13, 17]));
		sbox(s, 'shin_' + k, [-16, 5, 14], [6, 9, 7], 'leg');
		m.bone('foot_' + k, 'shin_' + k, mp(s, [-13, 5, 15]));
		sbox(s, 'foot_' + k, [-16.5, 0, 9], [7, 5, 9], 'leg');
		sbox(s, 'foot_' + k, [-16.5, 0, 7], [7, 2, 2], 'claws');
	}

	// tail: thick, ending in a spiked basalt club
	const tail = [[21, 14, 11, 11, -8], [30, 12, 9, 11, -7], [40, 10, 8, 11, -6], [50, 8, 7, 11, -4], [60, 6, 5, 10, -2], [69, 5, 4, 7, 0]];
	let parent = 'body';
	tail.forEach(([z, w, h, d, rx], i) => {
		const name = 'tail' + (i + 1);
		m.bone(name, parent, [0, 25, z], [rx, 0, 0]);
		box(name, [-w / 2, 25 - h / 2, z - (i ? 1 : 0)], [w, h, d], 'hide');
		parent = name;
	});
	box('tail1', [-1, 30.5, 23], [2, 4, 4], 'plate');
	box('tail2', [-1, 29.5, 33], [2, 3, 4], 'plate');
	box('tail3', [-1, 28.5, 43], [2, 3, 3], 'plate');
	box('tail4', [-1, 28, 53], [2, 2, 3], 'plate');
	box('tail6', [-4.5, 21.5, 72], [9, 7, 8], 'club');
	for (const s of [-1, 1]) sbox(s, 'tail6', [-7.5, 24, 74], [3, 2, 3], 'horn');
	box('tail6', [-1, 28.5, 74], [2, 3, 3], 'horn');
	box('tail6', [-1, 23.5, 80], [2, 2, 3], 'horn');
	return m;
}

// ---- materials -------------------------------------------------------------------------------------------

const HIDE_TOP = [128, 120, 114], HIDE_MID = [80, 72, 70], HIDE_LOW = [48, 42, 42], HIDE_DARK = [30, 26, 28];
const ASH = [182, 174, 166], BELLY = [62, 46, 40], SEAM = [226, 104, 30];
const CRACK = [168, 54, 16], CRACK_HOT = [255, 176, 72];
const GLOW_CRACK = [96, 30, 6], GLOW_CRACK2 = [255, 124, 30], GLOW_EYE = [255, 176, 60], GLOW_MAW = [190, 64, 10], GLOW_MAW2 = [255, 140, 40];
const GLOW_SEAM = [130, 44, 8], GLOW_SEAM2 = [255, 132, 36];
const PLATE = [52, 48, 52], PLATE_TOP = [158, 150, 144];
const HORN_BASE = [36, 30, 34], HORN_TIP = [200, 190, 176], HORN_RING = [22, 18, 22];
const MEMBRANE = [82, 28, 22], MEMBRANE_HI = [116, 42, 28], VEIN = [44, 15, 13], EDGE = [255, 112, 34];
const BONE = [224, 210, 186], MAW = [150, 36, 8], TONGUE = [96, 22, 14];
const EYE = [255, 196, 80], EYE_CORE = [255, 246, 200], PUPIL = [40, 8, 4];

function vnoise(x, y, salt) {
	const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
	const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
	const v = (a, b) => hash3(a, b, salt, 61);
	const top = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, bot = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
	return top + (bot - top) * sy;
}

/**
 * Ember cracks: a sparse network of lines along the borders of jittered cells (like cracked cooling lava), only some
 * borders burning. 0 = none, 1 = the crack's hot centre. density widens the lines and lights more borders.
 */
function crack(ctx, density = 1) {
	const [u0, v0] = faceUV(ctx);
	const salt = ctx.dir.length * 7;
	const CELL = 4.5;
	const u = u0 / CELL, v = v0 / CELL;
	const ci = Math.floor(u), cj = Math.floor(v);
	let d1 = 1e9, d2 = 1e9, a = null, b = null;
	for (let i = ci - 1; i <= ci + 1; i++) for (let j = cj - 1; j <= cj + 1; j++) {
		const px = i + 0.15 + 0.7 * hash3(i, j, salt, 71), py = j + 0.15 + 0.7 * hash3(i, j, salt, 72);
		const d = Math.hypot(u - px, v - py);
		if (d < d1) { d2 = d1; b = a; d1 = d; a = [i, j]; } else if (d < d2) { d2 = d; b = [i, j]; }
	}
	const w = 0.07 * density;
	const gap = d2 - d1;
	if (gap > w) return 0;
	// only some borders burn (order-independent hash of the two cells)
	const lo = a[0] * 7919 + a[1] < b[0] * 7919 + b[1] ? a : b, hi = lo === a ? b : a;
	if (hash3(lo[0] * 31 + hi[0], lo[1] * 37 + hi[1], salt, 73) > 0.3 * density) return 0;
	return 1 - gap / w;
}

function ash(ctx, c, amount) {
	return hash3(ctx.px, ctx.py, 9, 5) < amount ? mix(c, ASH, 0.55) : c;
}

function withCrack(ctx, c, density = 1) {
	const k = crack(ctx, density);
	if (k <= 0) return { c };
	return { c: mix(CRACK, CRACK_HOT, k), glow: GLOW_CRACK.map(v => v * (0.5 + 0.5 * k)), glow2: mix(GLOW_CRACK2, [255, 210, 120], k * 0.6) };
}

function hide(ctx) {
	const [, y] = ctx.p;
	if (ctx.dir === 'down') return withCrack(ctx, ash(ctx, HIDE_DARK, 0.03), 0.8);
	let base = mix(HIDE_LOW, HIDE_TOP, smooth(12, 36, y));
	if (ctx.dir === 'up') base = HIDE_TOP;
	let c = scales(ctx, base, 1);
	c = ash(ctx, c, ctx.dir === 'up' ? 0.16 : 0.05);
	return withCrack(ctx, c);
}

function leg(ctx) {
	const y = ctx.p[1];
	let c = scales(ctx, mix(HIDE_DARK, HIDE_MID, smooth(0, 16, y)), 2);
	if (ctx.dir === 'down') c = HIDE_DARK;
	return withCrack(ctx, ash(ctx, c, 0.03), 1.2);
}

/** Chest: furnace seams glowing between dark plates on the front and underside; hide elsewhere. */
function chest(ctx) {
	if (ctx.dir !== 'down' && ctx.dir !== 'north') return hide(ctx);
	const [u, v] = faceUV(ctx);
	const vw = v + 0.7 * Math.sin(u * 0.55 + Math.floor(v / 3.5) * 1.3);
	const band = ((vw % 3.5) + 3.5) % 3.5;
	if (band < 0.4) return { c: SEAM, glow: GLOW_SEAM, glow2: GLOW_SEAM2 };
	let c = mix(BELLY, [92, 70, 60], 0.25 + 0.5 * (band / 3.5));
	if (Math.abs(((u % 4) + 4) % 4 - 2) < 0.2) c = mix(c, HIDE_DARK, 0.6);
	return { c: ash(ctx, c, 0.04) };
}

function plate(ctx) {
	const [u] = faceUV(ctx);
	if (ctx.dir === 'up') return { c: ash(ctx, PLATE_TOP, 0.2) };
	// basalt slab: vertical ridges, ash dusting toward the top, a hot seam up the middle in phase 2
	let c = mix(PLATE, PLATE_TOP, smooth(0.65, 0.0, ctx.t) * 0.6);
	if (Math.abs(((u % 1.5) + 1.5) % 1.5 - 0.75) < 0.12) c = c.map(v => v * 0.75);
	const seam = (ctx.dir === 'west' || ctx.dir === 'east') && Math.abs(ctx.s - 0.5) < 0.09 && ctx.t > 0.3;
	if (seam) return { c: mix(c, CRACK, 0.6), glow2: GLOW_CRACK2 };
	return { c: ash(ctx, c, 0.05) };
}

function skull(ctx) {
	const [, y, z] = ctx.p;
	if ((ctx.dir === 'west' || ctx.dir === 'east') && y >= 28 && y < 31 && z >= -45 && z < -41) {
		// molten eye with a slit pupil, under the heavy brow
		const ex = (z + 43) / 2, ey = (y - 29.5) / 1.5;
		const r = ex * ex + ey * ey * 1.4;
		if (r < 1.0) {
			if (Math.abs(ex) < 0.16 && Math.abs(ey) < 0.85) return { c: PUPIL, glow: [60, 14, 2] };
			return { c: r < 0.3 ? EYE_CORE : EYE, glow: GLOW_EYE };
		}
	}
	return hide(ctx);
}

function snout(ctx) {
	const [x, y] = ctx.p;
	if (ctx.dir === 'down') return { c: MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	// smouldering nostrils
	if (ctx.dir === 'north' && y >= 27.5 && y < 29.5 && Math.abs(Math.abs(x) - 2.5) < 0.9) return { c: CRACK, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	return hide(ctx);
}

function jaw(ctx) {
	if (ctx.dir === 'up') {
		const mid = Math.abs(ctx.p[0]) < 2.0;
		return { c: mid ? TONGUE : MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	}
	return hide(ctx);
}

function brow(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_TOP : HIDE_MID, 4);
	return withCrack(ctx, ash(ctx, mix(c, HIDE_DARK, 0.3), 0.12), 1.3);
}

function teeth(hang) {
	return ctx => {
		if (ctx.dir === 'up' || ctx.dir === 'down') return { c: BONE, a: 0 };
		const [u] = faceUV(ctx);
		const along = ((u % 2) + 2) % 2 / 2;
		const tip = hang ? ctx.t : 1 - ctx.t;
		const half = 0.5 * (1 - tip * 0.85);
		if (Math.abs(along - 0.5) > half) return { c: BONE, a: 0 };
		return { c: mix(BONE, [252, 240, 214], tip) };
	};
}

/** Chin spikes: basalt spikes hanging down, ember-tipped. */
function spikes(ctx) {
	if (ctx.dir === 'down') return { c: PLATE, a: 0 };
	if (ctx.dir === 'up') return { c: PLATE };
	const [u] = faceUV(ctx);
	const col = Math.floor(u * 1.5);
	const len = 0.45 + hash3(col, 2, 4, 8) * 0.55;
	if (ctx.t > len) return { c: PLATE, a: 0 };
	const k = ctx.t / len;
	const f = ((u * 1.5) % 1 + 1) % 1;
	if (Math.abs(f - 0.5) > 0.5 * (1 - k * 0.85)) return { c: PLATE, a: 0 };
	if (k > 0.82) return { c: CRACK_HOT, glow: GLOW_CRACK, glow2: GLOW_CRACK2 };
	return { c: mix(PLATE, HIDE_DARK, k) };
}

function horn(ctx) {
	const [u, v] = faceUV(ctx);
	const along = ctx.dir === 'west' || ctx.dir === 'east' ? ctx.s : 0.5;
	let c = mix(HORN_BASE, HORN_TIP, smooth(0.05, 0.8, along));
	const ringPos = ctx.dir === 'west' || ctx.dir === 'east' ? u : v;
	if (((ringPos % 2) + 2) % 2 < 0.45) c = mix(c, HORN_RING, 0.55);
	if (ctx.dir === 'down') c = c.map(x => x * 0.8);
	return { c };
}

function wingbone(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_MID : HIDE_LOW, 5);
	return withCrack(ctx, ash(ctx, c, 0.06), 1.2);
}

/** Tattered membranes: torn holes, dark veins from the joint, a smouldering trailing edge. */
function membrane(inner) {
	return ctx => {
		const [x, , z] = ctx.p;
		const ax = Math.abs(x);
		let edge;
		if (inner) {
			const f = (ax - 8) / 26;
			edge = 4 + 16 * smooth(0, 0.7, f) - 4 * Math.abs(Math.sin(f * Math.PI * 1.5)) * smooth(0.1, 0.3, f);
		} else {
			const f = (ax - 34) / 32;
			edge = 20 - f * 27 - 3.6 * Math.abs(Math.sin(f * Math.PI * 2.0));
			if (f > 0.93) edge = Math.min(edge, -7 + (1 - f) * 40);
		}
		// ragged edge: deep notches
		edge -= 2.2 * Math.max(0, vnoise(ax * 0.35, 3, inner ? 5 : 6) - 0.45) * 3;
		if (z > edge) return { c: MEMBRANE, a: 0 };
		// torn holes
		const hx = ax * 0.22, hz = z * 0.22;
		if (vnoise(hx, hz, inner ? 7 : 8) > 0.8 && edge - z > 2) return { c: MEMBRANE, a: 0 };
		const fromEdge = edge - z;
		let c = mix(MEMBRANE, MEMBRANE_HI, vnoise(ax * 0.4, z * 0.4, 2) * 0.5);
		const jx = inner ? 8 : 34, jz = -7;
		const dx = ax - jx, dz = z - jz;
		const ang = Math.atan2(dz, dx);
		for (const r of inner ? [0.9, 1.35] : [0.35, 0.75, 1.15]) if (Math.abs(ang - r) * Math.hypot(dx, dz) < 0.5) c = VEIN;
		if (fromEdge < 1.6) {
			const k = 1 - fromEdge / 1.6;
			return { c: mix(c, EDGE, 0.85 * k), glow: GLOW_CRACK.map(v => v * k), glow2: mix(GLOW_CRACK2, [255, 200, 110], k * 0.5) };
		}
		return { c };
	};
}

function claws(ctx) {
	const [x] = ctx.p;
	const f = ((Math.abs(x) - 0.5) % 2 + 2) % 2;
	if (f > 1.0) return { c: HIDE_DARK, a: 0 };
	return { c: mix([30, 26, 28], [70, 64, 66], ctx.dir === 'north' ? 0.6 : 0.2) };
}

function club(ctx) {
	const [u, v] = faceUV(ctx);
	const chunk = hash3(Math.floor(u / 1.5), Math.floor(v / 1.5), ctx.dir.length, 12);
	const c = mix(PLATE, HIDE_MID, chunk * 0.6);
	return withCrack(ctx, ash(ctx, c, 0.08), 2.2);
}

const materials = {
	hide, leg, chest, plate, skull, snout, jaw, brow, spikes, horn, wingbone, claws, club,
	teeth_up: teeth(true), teeth_low: teeth(false),
	membrane_in: membrane(true), membrane_out: membrane(false),
};

// ---- animations ----------------------------------------------------------------------------------------------
// Shared moves reuse Glacius's animations (same skeleton, same timings on the server); the rest are Vorgrath's own.

function animations(m) {
	const G = glacius.animations(m);
	const A = {};
	for (const k of ['sleep', 'fly', 'wake', 'bite', 'bite2', 'tail', 'roar', 'death']) A[k] = G[k];
	A.eruption = G.spikes; // forelimbs slammed down at 0.8 s
	A.strafe = G.glide; // fire pass: same flight as the glide
	A.meteor = G.dive; // sky dive
	A.meteors = G.hail; // roars at the sky while meteors fall
	const a = (name, length, loop, keys, interp) => { A[name] = anim(m, length, loop, keys, interp); };

	// claw swipe with the right forelimb: wind up (0.45 s), swipe across the front at 0.8 s
	a('claw', 2.0, false, [
		[0, REST],
		[0.45, pose({ body: { r: [0, -14, 0] }, chest: { r: [0, -8, 0] }, arm_r: { r: [-80, -60, 0] }, forearm_r: { r: [35, 0, 0] }, hand_f_r: { r: [-20, 0, 0] },
			neck1: { r: [0, 12, 0] }, head: { r: [0, 6, 0] }, jaw: { r: [18, 0, 0] } }, sym('thigh', { r: [-6, 0, 0] }), WINGS_HALF, tailCurl(10, 4))],
		[0.8, pose({ body: { r: [0, 18, 0] }, chest: { r: [0, 10, 0] }, arm_r: { r: [-70, 48, 0] }, forearm_r: { r: [10, 0, 0] }, hand_f_r: { r: [10, 0, 0] },
			neck1: { r: [10, -14, 0] }, jaw: { r: [34, 0, 0] } }, sym('wing', { r: [4, -20, -30] }), tailCurl(-12, 4)), 'l'],
		[1.05, pose({ body: { r: [0, 14, 0] }, chest: { r: [0, 8, 0] }, arm_r: { r: [-30, 50, 0] }, forearm_r: { r: [8, 0, 0] }, neck1: { r: [6, -10, 0] }, jaw: { r: [22, 0, 0] } }, tailCurl(-8, 2))],
		[1.5, pose({ arm_r: { r: [-8, 10, 0] }, jaw: { r: [8, 0, 0] } })],
		[2.0, REST],
	]);

	// flame breath: charge until 1.1 s (as Glacius), breathes until 3.1 s
	const FIRE = { neck1: { r: [20, 0, 0] }, neck2: { r: [5, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [40, 0, 0] }, body: { p: [0, 0, -1] } };
	a('breath', 4.0, false, [[0, REST], [0.9, pose(INHALE, { neck1: { r: [-8, 0, 0] }, body: { p: [0, 0, 2] } }, WINGS_HALF)],
		[1.1, pose(FIRE), 'l'], [2.1, pose(FIRE, { jaw: { r: [3, 0, 0] } })], [3.1, pose(FIRE)], [3.4, pose({ neck1: { r: [8, 0, 0] }, jaw: { r: [6, 0, 0] } })], [4.0, REST]]);

	// magma bombs: rears its head back (0.65 s) and spits at 1.0 s
	a('bombs', 3.0, false, [
		[0, REST],
		[0.65, pose(INHALE, { neck1: { r: [-24, 0, 0] }, neck2: { r: [-10, 0, 0] }, head: { r: [-6, 0, 0] }, jaw: { r: [16, 0, 0] }, chest: { s: [1.06, 1.08, 1.04] }, body: { p: [0, 0, 1.5] } }, WINGS_HALF)],
		[1.0, pose({ neck1: { r: [24, 0, 0] }, neck2: { r: [8, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [50, 0, 0] }, body: { p: [0, 0, -1.5] } }, sym('arm', { r: [-8, 0, 0] })), 'l'],
		[1.3, pose({ neck1: { r: [12, 0, 0] }, jaw: { r: [28, 0, 0] } })],
		[2.0, pose({ jaw: { r: [10, 0, 0] } })],
		[3.0, REST],
	]);

	// charge: paws the ground with its head down (0 - 1.0 s), gallops (1.0 - 2.4 s), skids to a stop, shakes its head
	const LOW = { base: { p: [0, -2, 0] }, body: { r: [6, 0, 0] }, neck1: { r: [30, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [8, 0, 0] } };
	const STRIDE_A = pose(LOW, sym('arm', { r: [-42, 0, 0] }), sym('forearm', { r: [10, 0, 0] }), sym('thigh', { r: [34, 0, 0] }), sym('shin', { r: [8, 0, 0] }),
		{ body: { r: [3, 0, 0] } }, sym('wing', { r: [4, -12, -18] }), TAIL_STREAM);
	const STRIDE_B = pose(LOW, sym('arm', { r: [30, 0, 0] }), sym('forearm', { r: [-24, 0, 0] }), sym('thigh', { r: [-34, 0, 0] }), sym('shin', { r: [30, 0, 0] }),
		{ base: { p: [0, 1.5, 0] }, body: { r: [-3, 0, 0] } }, sym('wing', { r: [4, -12, -18] }), TAIL_STREAM);
	const gallop = [];
	for (let t = 1.0, i = 0; t <= 2.4 + 1e-6; t += 0.15, i++) gallop.push([Math.round(t * 100) / 100, i % 2 ? STRIDE_B : STRIDE_A]);
	a('charge', 3.6, false, [
		[0, REST],
		[0.25, pose(LOW, { arm_r: { r: [-40, 0, 0] }, forearm_r: { r: [50, 0, 0] } })], [0.45, pose(LOW, { arm_r: { r: [12, 0, 0] } })],
		[0.65, pose(LOW, { arm_r: { r: [-40, 0, 0] }, forearm_r: { r: [50, 0, 0] } })], [0.85, pose(LOW, { arm_r: { r: [12, 0, 0] }, jaw: { r: [20, 0, 0] } })],
		...gallop,
		[2.6, pose({ base: { p: [0, -2, 0] }, body: { r: [-12, 0, 0] }, neck1: { r: [6, 0, 0] }, jaw: { r: [24, 0, 0] } }, sym('arm', { r: [-50, 0, 0] }), sym('forearm', { r: [20, 0, 0] }),
			sym('thigh', { r: [-26, 0, 0] }), WINGS_FLARE), 'l'],
		[2.85, pose({ neck1: { r: [10, 16, 0] }, head: { r: [0, 10, 0] }, jaw: { r: [14, 0, 0] } }, WINGS_HALF)],
		[3.1, pose({ neck1: { r: [10, -16, 0] }, head: { r: [0, -10, 0] }, jaw: { r: [10, 0, 0] } }, WINGS_HALF)],
		[3.6, REST],
	]);

	// ember rain: launch at 0.4 s, hovers, spits fire at 1.4, 1.8, 2.2, 2.6, 3.0, 3.4 s, sinks (4.2 s), lands at 5.0 s
	const HOVER = pose(LEGS_DANGLE, { body: { r: [-12, 0, 0] }, tail1: { r: [-6, 0, 0] } });
	const LAUNCH = pose({ body: { r: [-12, 0, 0] } }, sym('thigh', { r: [30, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('arm', { r: [-40, 0, 0] }), WINGS_DOWN);
	const CLIMB = pose(LEGS_DANGLE, TAIL_STREAM, { body: { r: [-16, 0, 0] }, neck1: { r: [-6, 0, 0] } });
	const spit = (s, up) => [
		[s - 0.2, pose(HOVER, up ? WINGS_UP : WINGS_DOWN, { neck1: { r: [-18, 0, 0] }, neck2: { r: [-8, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [14, 0, 0] } })],
		[s, pose(HOVER, up ? WINGS_DOWN : WINGS_UP, { neck1: { r: [22, 0, 0] }, neck2: { r: [8, 0, 0] }, head: { r: [-12, 0, 0] }, jaw: { r: [48, 0, 0] } }), 'l'],
	];
	a('rain', 5.4, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)], [0.4, LAUNCH, 'l'],
		...flaps(CLIMB, 0.55, 1.15, 0.4),
		...spit(1.4, true), ...spit(1.8, false), ...spit(2.2, true), ...spit(2.6, false), ...spit(3.0, true), ...spit(3.4, false),
		[3.6, pose(HOVER, { neck1: { r: [8, 0, 0] }, jaw: { r: [20, 0, 0] } }, WINGS_HALF)],
		...flaps(HOVER, 3.8, 4.2, 0.4),
		[4.4, pose(LEGS_DANGLE, WINGS_DOWN, sym('arm', { r: [-20, 0, 0] }))], [4.7, pose(LEGS_DANGLE, WINGS_UP)], [4.9, pose(sym('arm', { r: [-25, 0, 0] }), sym('thigh', { r: [-10, 0, 0] }), WINGS_FLARE)],
		[5.0, pose(CROUCH, WINGS_HALF), 'l'], [5.4, REST],
	]);

	// ring of fire: rears and slams three times (0.9, 1.9, 2.9 s), each slam sends a ring of fire rolling out; roars (3.3 s)
	const RAISE = pose(REAR, { neck1: { r: [-8, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [30, 0, 0] } }, WINGS_FLARE);
	const HIT = pose(SLAM, { jaw: { r: [34, 0, 0] } }, sym('wing', { r: [-5, -30, -60] }));
	const slam = s => [[s - 0.45, RAISE], [s, HIT, 'l'], [s + 0.2, pose(SLAM, { jaw: { r: [24, 0, 0] } })]];
	a('ring', 5.0, false, [
		[0, REST], ...slam(0.9), ...slam(1.9), ...slam(2.9),
		[3.3, pose({ body: { r: [-14, 0, 0] } }, sym('thigh', { r: [14, 0, 0] }), sym('arm', { r: [-20, 0, 0] }), ROAR_UP, { jaw: { r: [48, 0, 0] } }, WINGS_FLARE), 'l'],
		[4.1, pose(ROAR_FWD, { jaw: { r: [30, 0, 0] } }, WINGS_HALF)],
		[5.0, REST],
	]);
	// soaring circles over the arena (the sky siege): long glides on spread wings, one slow beat, head down to the floor
	const GLIDE = pose(LEGS_TUCKED, TAIL_STREAM, WINGS_SPREAD, { body: { r: [4, 0, 0] }, neck1: { r: [12, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [6, 0, 0] } });
	a('soar', 2.4, true, [[0, GLIDE], [0.9, pose(GLIDE, { jaw: { r: [10, 0, 0] } })], [1.25, pose(GLIDE, WINGS_UP)], [1.65, pose(GLIDE, WINGS_DOWN)],
		[2.0, pose(GLIDE, sym('wing', { ra: [0, 2, -6] }))], [2.4, GLIDE]]);

	// clinging head-down to the crater wall (the renderer turns the whole body nose-down; this is the pose on top):
	// flies in (0 - 1.1 s), grabs the rock (1.7 s), roars at the arena (2.2 s), breathes 2.8 - 5.5 s, spits fire at
	// 5.9, 6.5, 7.1 s, pushes off (7.5 s) and flies (8.1 s). Legs grip the rock (they point at the wall), wings spread
	// flat against it, the neck arched back so the head looks out over the arena.
	const GRIP = pose(sym('arm', { r: [-24, 0, 0] }), sym('forearm', { r: [18, 0, 0] }), sym('hand_f', { r: [10, 0, 0] }),
		sym('thigh', { r: [16, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('foot', { r: [12, 0, 0] }),
		sym('wing', { ra: [6, 6, -10] }), sym('hand', { ra: [0, 4, 6] }), tailCurl(5, -4));
	const LOOK = { neck1: { r: [-30, 0, 0] }, neck2: { r: [-12, 0, 0] }, head: { r: [-10, 0, 0] } };
	const CLING_FIRE = pose(GRIP, LOOK, { jaw: { r: [40, 0, 0] } });
	const AIR = pose(LEGS_DANGLE, TAIL_STREAM, { body: { r: [-8, 0, 0] } });
	const cspit = s => [
		[s - 0.2, pose(GRIP, LOOK, { neck1: { r: [-42, 0, 0] }, neck2: { r: [-16, 0, 0] }, jaw: { r: [14, 0, 0] } })],
		[s, pose(GRIP, LOOK, { neck1: { r: [-22, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [48, 0, 0] } }), 'l'],
		[s + 0.3, pose(GRIP, LOOK, { jaw: { r: [18, 0, 0] } })],
	];
	a('cling', 8.5, false, [
		[0, pose(AIR, WINGS_UP)], ...flaps(AIR, 0.3, 0.9, 0.4),
		[1.1, pose(AIR, WINGS_FLARE, sym('arm', { r: [-40, 0, 0] }), sym('thigh', { r: [24, 0, 0] }), { neck1: { r: [-10, 0, 0] } })],
		[1.7, pose(GRIP, { neck1: { r: [-16, 0, 0] }, jaw: { r: [16, 0, 0] } }, sym('wing', { ra: [4, 10, 4] })), 'l'],
		[1.85, pose(GRIP, { neck1: { r: [-20, 0, 0] } })],
		[2.05, pose(GRIP, LOOK, { jaw: { r: [20, 0, 0] } })],
		[2.2, pose(GRIP, LOOK, { neck1: { r: [-38, 0, 0] }, head: { r: [-16, 0, 0] }, jaw: { r: [50, 0, 0] } }, sym('wing', { ra: [10, 2, 8] })), 'l'],
		[2.6, pose(GRIP, LOOK, { neck1: { r: [-40, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [46, 0, 0] } }, sym('wing', { ra: [10, 2, 8] }))],
		[2.8, CLING_FIRE, 'l'], [4.1, pose(CLING_FIRE, { jaw: { r: [3, 0, 0] } })], [5.5, CLING_FIRE],
		[5.7, pose(GRIP, LOOK, { jaw: { r: [12, 0, 0] } })],
		...cspit(5.9), ...cspit(6.5), ...cspit(7.1),
		[7.5, pose(GRIP, LOOK, sym('arm', { r: [10, 0, 0] }), sym('thigh', { r: [30, 0, 0] }), WINGS_UP), 'l'],
		[7.8, pose(AIR, WINGS_DOWN, { neck1: { r: [-12, 0, 0] } })],
		[8.1, pose(AIR, WINGS_UP)], [8.5, pose(AIR, WINGS_DOWN)],
	]);

	// phase change (1.6.0, 12.5 s; server ticks in brackets): rises (0 - 1.5 s), roars at the sky (1.65 s [33]), then
	// channels (2.0 - 7.5 s [40 - 150]): hangs in the air reared back, wings and arms spread wide while fire streams
	// into her chest, slowly drawing them in around it, trembling more and more; curls up tight in her wings (7.5 -
	// 8.15 s), bursts open at 8.2 s [164] roaring at the sky, beats her wings, dives (10.0 s [200]), crashes at 10.8 s
	// [216], roars on the ground (11.1 s [222])
	const CH_HOVER = pose(LEGS_DANGLE, { body: { r: [-10, 0, 0] }, neck1: { r: [6, 0, 0] }, head: { r: [-6, 0, 0] }, tail1: { r: [-6, 0, 0] } });
	const CH_CLIMB = pose(LEGS_DANGLE, TAIL_STREAM, { body: { r: [-16, 0, 0] }, neck1: { r: [-6, 0, 0] } });
	const SUMMON = pose(CH_HOVER, ROAR_UP, { body: { r: [-18, 0, 0] }, head: { r: [-36, 0, 0] }, jaw: { r: [52, 0, 0] } }, WINGS_FLARE);
	const OPEN = (k = 0) => pose({ body: { r: [-24 + k * 8, 0, 0] }, chest: { s: [1.05 + k * 0.03, 1.07 + k * 0.03, 1.03] },
		neck1: { r: [-12 + k * 14, 0, 0] }, neck2: { r: [-6 + k * 6, 0, 0] }, head: { r: [-10 + k * 6, 0, 0] }, jaw: { r: [30 - k * 8, 0, 0] } },
		sym('arm', { r: [-58 + k * 8, 0, 26 - k * 30] }), sym('forearm', { r: [20 + k * 30, 0, 0] }), sym('thigh', { r: [20, 0, 0] }), sym('shin', { r: [14, 0, 0] }),
		sym('wing', { ra: [-6 - k * 8, -10 - k * 40, 38 - k * 20] }), sym('hand', { ra: [0, 4 - k * 30, -6] }), { tail1: { r: [-14, 0, 0] } }, tailCurl(6 * k, -4));
	const shudder = (base, t, amp) => [
		[t, pose(base, { body: { r: [0, 0, amp] }, neck1: { r: [0, -amp * 1.5, 0] } })],
		[t + 0.1, pose(base, { body: { r: [0, 0, -amp] }, neck1: { r: [0, amp * 1.5, 0] } })],
	];
	const COCOON = pose({ base: { p: [0, -1, 0] }, body: { r: [8, 0, 0] }, neck1: { r: [36, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [14, 0, 0] }, jaw: { r: [0, 0, 0] } },
		WINGS_WRAP, sym('arm', { r: [-30, 0, -10] }), sym('forearm', { r: [70, 0, 0] }), LEGS_DANGLE, tailCurl(16, -16));
	const BURST = pose({ base: { p: [0, 1, 0] }, body: { r: [-28, 0, 0] }, chest: { s: [1.08, 1.1, 1.05] } }, ROAR_UP, { head: { r: [-36, 0, 0] }, jaw: { r: [56, 0, 0] } },
		sym('arm', { r: [-44, 0, 34] }), sym('forearm', { r: [10, 0, 0] }), sym('thigh', { r: [26, 0, 0] }), sym('wing', { ra: [-4, -22, 44] }), sym('hand', { ra: [0, 4, -14] }),
		{ tail1: { r: [18, 0, 0] }, tail2: { r: [8, 0, 0] } });
	const DIVE = k => pose(WINGS_BACK, sym('arm', { r: [-50 - k * 5, 0, 0] }), sym('thigh', { r: [-20 - k * 5, 0, 0] }),
		{ body: { r: [26 + k * 2, 0, 0] }, neck1: { r: [18 + k * 2, 0, 0] }, head: { r: [-24, 0, 0] }, jaw: { r: [30 + k * 6, 0, 0] } }, TAIL_STREAM);
	a('phase', 12.5, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)], [0.4, pose({ body: { r: [-12, 0, 0] } }, sym('thigh', { r: [30, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('arm', { r: [-40, 0, 0] }), WINGS_DOWN), 'l'],
		...flaps(CH_CLIMB, 0.55, 1.35, 0.4),
		[1.5, pose(SUMMON, { jaw: { r: [-30, 0, 0] } })], [1.65, SUMMON, 'l'], [1.95, pose(SUMMON, { jaw: { r: [-6, 0, 0] } })],
		// channelling: open wide, breathing the fire in (slow wing swells), arms gathering in toward the chest
		[2.4, OPEN(0)], [3.1, pose(OPEN(0), sym('wing', { ra: [0, 0, -6] }))], [3.8, OPEN(0.1)], [4.5, pose(OPEN(0.2), sym('wing', { ra: [0, 0, -6] }))],
		[5.2, OPEN(0.35)], [5.8, pose(OPEN(0.5), sym('wing', { ra: [0, 0, -5] }))],
		...shudder(OPEN(0.6), 6.2, 1.5), ...shudder(OPEN(0.7), 6.5, 2), ...shudder(OPEN(0.8), 6.8, 2.5), ...shudder(OPEN(0.9), 7.1, 3),
		[7.35, OPEN(1)],
		// the hush: wrapped tight round the fire
		[7.75, COCOON], ...shudder(COCOON, 7.85, 1.5), [8.1, pose(COCOON, { base: { p: [0, -1.5, 0] } }, sym('wing', { r: [-6, -10, 0] }))],
		// the burst
		[8.2, BURST, 'l'], [8.9, pose(BURST, { jaw: { r: [-4, 0, 0] } })], [9.5, pose(BURST, { body: { r: [8, 0, 0] } }, { jaw: { r: [-10, 0, 0] } })],
		...flaps(pose(CH_HOVER, { jaw: { r: [20, 0, 0] } }), 9.6, 9.9, 0.3),
		[10.0, DIVE(0)], [10.65, DIVE(1)],
		[10.8, pose(CROUCH, { base: { p: [0, -6, 0] }, jaw: { r: [20, 0, 0] } }, sym('wing', { r: [5, -35, -60] })), 'l'],
		[11.1, pose({ body: { r: [-18, 0, 0] } }, sym('thigh', { r: [18, 0, 0] }), sym('arm', { r: [-28, 0, 0] }), sym('forearm', { r: [24, 0, 0] }), ROAR_UP, WINGS_FLARE, { tail1: { r: [14, 0, 0] } }), 'l'],
		[11.9, pose({ body: { r: [-14, 0, 0] } }, sym('thigh', { r: [14, 0, 0] }), ROAR_UP, { jaw: { r: [40, 0, 0] } }, WINGS_FLARE)],
		[12.5, REST],
	]);
	return A;
}

module.exports = { name: 'vorgrath', geometry, materials, animations };
