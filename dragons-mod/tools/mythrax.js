// Mythrax, Lord of Dragons: geometry, materials and animations.
// Look: a lean, long-necked storm dragon built for speed: dark storm-slate scales split by forked yellow lightning
// veins, a dull gold belly, thin blade fins down the spine with gold edges, two long swept-back horns tipped with
// gold like lightning rods, long narrow swept wings of deep indigo with lightning running through them, and a long
// tail ending in a forked blade. Phase 2: the veins, fins and wing veins blaze.
// Same skeleton (bones, joints) as Glacius and Vorgrath, so the moves the dragons share reuse their animations and
// his mouth is where theirs is (the server's breath points).
'use strict';
const { Model, anim, pose, hash3, mix, smooth } = require('./model');
const glacius = require('./glacius');
const vorgrath = require('./vorgrath');
const { sym, WINGS_UP, WINGS_DOWN, WINGS_SPREAD, WINGS_FLARE, WINGS_BACK, WINGS_HALF, LEGS_TUCKED, LEGS_DANGLE, TAIL_STREAM, tailCurl,
	REST, ROAR_UP, ROAR_HIGH, ROAR_FWD, INHALE, REAR, SLAM, CROUCH, flaps, scales, faceUV } = glacius.poses;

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
	box('body', [-8, 16, -12], [16, 14, 28], 'hide');
	box('body', [-7.5, 17, 14], [15, 12, 8], 'hide');
	// blade fins down the spine
	for (const [z, h] of [[-8, 7], [-1, 8], [6, 7], [12, 5], [18, 3]]) box('body', [-0.5, 30, z], [1, h, 5], 'fin');

	m.bone('chest', 'body', [0, 24, -8]);
	box('chest', [-9.5, 17, -18], [19, 15, 9], 'chest');
	for (const [z, h] of [[-17, 5], [-12, 7]]) box('chest', [-0.5, 32, z], [1, h, 5], 'fin');

	// neck and head: slimmer than the others, same joints (the breath leaves from the same mouth point)
	m.bone('neck1', 'chest', [0, 27, -16], [-35, 0, 0]);
	box('neck1', [-4.5, 22.5, -27], [9, 9, 12], 'hide');
	box('neck1', [-0.5, 31.5, -25], [1, 5, 5], 'fin');
	box('neck1', [-0.5, 31.5, -19.5], [1, 4, 4], 'fin');
	m.bone('neck2', 'neck1', [0, 27, -26], [-12, 0, 0]);
	box('neck2', [-4, 23, -36], [8, 8, 11], 'hide');
	box('neck2', [-0.5, 31, -34], [1, 4, 5], 'fin');
	m.bone('head', 'neck2', [0, 27, -35], [47, 0, 0]);
	box('head', [-5.5, 23, -45], [11, 9, 11], 'skull');
	box('head', [-4, 24, -57], [8, 6, 12], 'snout');
	box('head', [-6, 30, -46], [12, 3, 5], 'brow');
	box('head', [-0.5, 30, -55], [1, 2, 9], 'fin');
	box('head', [-3.5, 22, -56.5], [7, 2, 11], 'teeth_up');
	m.bone('jaw', 'head', [0, 24, -38]);
	box('jaw', [-3.5, 20, -56], [7, 4, 18], 'jaw');
	box('jaw', [-3, 24, -55], [6, 2, 10], 'teeth_low');
	for (const [k, s] of SIDES) {
		// long horns swept straight back from the brow, gold-tipped
		m.bone('horn_' + k, 'head', mp(s, [-4, 32, -40]), mr(s, [18, -12, 0]));
		sbox(s, 'horn_' + k, [-5.5, 30.5, -40], [3, 3, 12], 'horn');
		m.bone('horn2_' + k, 'horn_' + k, mp(s, [-4, 32, -28.5]), mr(s, [10, -4, 0]));
		sbox(s, 'horn2_' + k, [-5, 31, -29], [2, 2, 10], 'horn');
		sbox(s, 'horn2_' + k, [-4.5, 31.5, -19.5], [1, 1, 5], 'horn');
		// a second, shorter pair under them, and swept cheek fins
		m.bone('cheek_' + k, 'head', mp(s, [-5, 27, -38]), mr(s, [6, -22, 0]));
		sbox(s, 'cheek_' + k, [-6.5, 26, -38.5], [2, 2, 8], 'horn');
		sbox(s, 'cheek_' + k, [-6, 26.5, -31], [1, 1, 4], 'horn');
		sbox(s, 'cheek_' + k, [-6.5, 22, -38], [1, 4, 6], 'fin');
	}

	// wings: long and narrow, swept back (same joints as the others, so the shared poses fit)
	for (const [k, s] of SIDES) {
		m.bone('wing_' + k, 'chest', mp(s, [-8, 31, -8]), mr(s, [-25, 62, 58]));
		sbox(s, 'wing_' + k, [-34, 29.5, -9.5], [26, 3, 3], 'wingbone');
		sbox(s, 'wing_' + k, [-34, 31, -7], [26, 0, 22], 'membrane_in', { top: true });
		sbox(s, 'wing_' + k, [-25, 32.5, -9], [2, 2, 2], 'claws');
		m.bone('hand_' + k, 'wing_' + k, mp(s, [-34, 31, -8]), mr(s, [0, 28, 8]));
		sbox(s, 'hand_' + k, [-70, 30, -9], [36, 2, 2], 'wingbone');
		sbox(s, 'hand_' + k, [-70, 31, -7], [36, 0, 26], 'membrane_out', { top: true });
		sbox(s, 'hand_' + k, [-37, 31, -12.5], [2, 2, 4], 'claws');
	}

	// legs: long and lean
	for (const [k, s] of SIDES) {
		m.bone('arm_' + k, 'chest', mp(s, [-11.5, 26, -13]));
		sbox(s, 'arm_' + k, [-14.5, 14, -16], [6, 14, 6], 'hide');
		m.bone('forearm_' + k, 'arm_' + k, mp(s, [-11.5, 14, -13]));
		sbox(s, 'forearm_' + k, [-14, 4, -15.5], [5, 11, 5], 'leg');
		sbox(s, 'forearm_' + k, [-14.5, 8, -11], [1, 4, 3], 'fin');
		m.bone('hand_f_' + k, 'forearm_' + k, mp(s, [-11.5, 4, -13]));
		sbox(s, 'hand_f_' + k, [-14.5, 0, -20], [6, 4, 9], 'leg');
		sbox(s, 'hand_f_' + k, [-14.5, 0, -22], [6, 2, 2], 'claws');

		m.bone('thigh_' + k, 'body', mp(s, [-12, 24, 15]));
		sbox(s, 'thigh_' + k, [-15.5, 13, 9], [7, 15, 11], 'hide');
		m.bone('shin_' + k, 'thigh_' + k, mp(s, [-12, 14, 17]));
		sbox(s, 'shin_' + k, [-14.5, 5, 14], [5, 10, 6], 'leg');
		m.bone('foot_' + k, 'shin_' + k, mp(s, [-12, 5, 15]));
		sbox(s, 'foot_' + k, [-15, 0, 9], [6, 5, 9], 'leg');
		sbox(s, 'foot_' + k, [-15, 0, 7], [6, 2, 2], 'claws');
	}

	// tail: long and whip-thin, ending in a forked blade
	const tail = [[21, 11, 9, 11, -8], [31, 9, 7, 12, -7], [42, 7, 6, 12, -6], [53, 5, 5, 12, -4], [64, 4, 3, 11, -2], [74, 3, 2, 9, 0]];
	let parent = 'body';
	tail.forEach(([z, w, h, d, rx], i) => {
		const name = 'tail' + (i + 1);
		m.bone(name, parent, [0, 25, z], [rx, 0, 0]);
		box(name, [-w / 2, 25 - h / 2, z - (i ? 1 : 0)], [w, h, d], 'hide');
		parent = name;
	});
	box('tail1', [-0.5, 29.5, 23], [1, 4, 5], 'fin');
	box('tail2', [-0.5, 28.5, 33], [1, 3, 5], 'fin');
	box('tail3', [-0.5, 28, 44], [1, 3, 4], 'fin');
	box('tail4', [-0.5, 27.5, 55], [1, 2, 4], 'fin');
	for (const [k, s] of SIDES) {
		m.bone('fork_' + k, 'tail6', mp(s, [-1, 25, 80]), mr(s, [0, -24, 0]));
		sbox(s, 'fork_' + k, [-1.5, 22, 79], [1, 6, 12], 'blade');
	}
	return m;
}

// ---- materials -------------------------------------------------------------------------------------------

const HIDE_TOP = [86, 96, 128], HIDE_MID = [52, 58, 84], HIDE_LOW = [32, 36, 56], HIDE_DARK = [20, 22, 34];
const BELLY = [168, 150, 104], BELLY_DARK = [98, 86, 62];
const VEIN = [255, 222, 92], VEIN_HOT = [255, 252, 214], GLOW_VEIN = [90, 74, 16], GLOW_VEIN2 = [255, 228, 104];
const FIN = [36, 40, 62], FIN_HI = [74, 82, 112], FIN_EDGE = [236, 196, 74], GLOW_FIN = [150, 118, 26], GLOW_FIN2 = [255, 232, 116];
const HORN_BASE = [30, 32, 46], HORN_TIP = [240, 206, 100], HORN_RING = [22, 22, 32], GLOW_HORN = [200, 160, 40];
const MEMBRANE = [32, 34, 64], MEMBRANE_HI = [54, 58, 100], MVEIN = [214, 176, 70], GLOW_MVEIN = [64, 50, 10], GLOW_MVEIN2 = [255, 222, 100];
const EYE = [255, 236, 130], EYE_CORE = [255, 255, 232], PUPIL = [44, 32, 10], GLOW_EYE = [255, 232, 124];
const MAW = [58, 46, 30], TONGUE = [86, 48, 58], GLOW_MAW = [150, 118, 28], GLOW_MAW2 = [255, 230, 120];
const BONE = [236, 226, 196], CLAW = [214, 190, 124];

/**
 * Forked lightning veins: on some lanes across a face a zigzag line runs for a stretch, with short forks branching
 * off at some of its corners. 0 = none, 1 = the vein's hot centre. density widens the lines and lights more lanes.
 */
function vein(ctx, density = 1) {
	const [u, v] = faceUV(ctx);
	const salt = ctx.dir.length * 13 + Math.round(ctx.cube.from[1]);
	const L = 7, SEG = 2.8;
	let best = 0;
	for (const off of [0, L / 2]) { // two staggered lane grids so the veins don't line up in rows
		const lane = Math.floor((v + off) / L);
		if (hash3(lane, off ? 7 : 3, salt, 81) > 0.34 * density) continue;
		const run = Math.floor((u + lane * 5) / 20);
		if (hash3(run, lane, salt, 83) > 0.7) continue;
		const mid = lane * L - off + L / 2;
		const yAt = i => mid + (hash3(i, lane, salt, 82) - 0.5) * L * 0.5;
		const i = Math.floor(u / SEG), f = u / SEG - i;
		const y0 = yAt(i), y1 = yAt(i + 1), slope = (y1 - y0) / SEG;
		const d = Math.abs(v - (y0 + (y1 - y0) * f)) / Math.sqrt(1 + slope * slope);
		const w = 0.26 * density;
		if (d < w) best = Math.max(best, 1 - d / w);
		// a fork off this corner: a short spur at 50 degrees, thinner
		for (const j of [i, i - 1]) {
			if (hash3(j, lane, salt, 84) > 0.35) continue;
			const bx = j * SEG, by = yAt(j), dir = hash3(j, lane, salt, 85) < 0.5 ? -1 : 1, len = 1.6 + hash3(j, lane, salt, 86) * 1.6;
			const du = u - bx, dv = v - by;
			const along = (du + dir * dv * 1.2) / Math.hypot(1, 1.2);
			if (along < 0 || along > len) continue;
			const across = Math.abs(du * 1.2 - dir * dv) / Math.hypot(1, 1.2);
			const ww = w * 0.75 * (1 - along / len * 0.6);
			if (across < ww) best = Math.max(best, (1 - across / ww) * (1 - along / len * 0.5));
		}
	}
	return best;
}

function withVein(ctx, c, density = 1) {
	const k = vein(ctx, density);
	if (k <= 0) return { c };
	return { c: mix(VEIN, VEIN_HOT, k), glow: GLOW_VEIN.map(x => x * (0.5 + 0.5 * k)), glow2: mix(GLOW_VEIN2, [255, 255, 220], k * 0.5) };
}

/** A faint metallic sheen: a few lighter scales. */
function sheen(ctx, c, amount) {
	return hash3(ctx.px >> 1, ctx.py >> 1, 17, 5) < amount ? mix(c, [150, 162, 196], 0.35) : c;
}

function hide(ctx) {
	const [, y] = ctx.p;
	if (ctx.dir === 'down') return withVein(ctx, mix(HIDE_DARK, BELLY_DARK, 0.2), 0.7);
	let base = mix(HIDE_LOW, HIDE_TOP, smooth(12, 34, y));
	if (ctx.dir === 'up') base = HIDE_TOP;
	const c = sheen(ctx, scales(ctx, base, 3), ctx.dir === 'up' ? 0.12 : 0.05);
	return withVein(ctx, c);
}

function leg(ctx) {
	const y = ctx.p[1];
	let c = scales(ctx, mix(HIDE_DARK, HIDE_MID, smooth(0, 16, y)), 6);
	if (ctx.dir === 'down') c = HIDE_DARK;
	return withVein(ctx, c, 1.1);
}

/** Chest: gold belly plates on the front and underside; hide elsewhere. */
function chest(ctx) {
	if (ctx.dir !== 'down' && ctx.dir !== 'north') return hide(ctx);
	const [u, v] = faceUV(ctx);
	const band = ((v % 3) + 3) % 3;
	let c = mix(BELLY_DARK, BELLY, smooth(0.2, 1.6, band));
	if (band < 0.35) c = mix(c, HIDE_DARK, 0.5);
	if (Math.abs(((u % 5) + 5) % 5 - 2.5) < 0.15) c = mix(c, BELLY_DARK, 0.6);
	return { c };
}

/** Blade fins: dark steel, lighter toward the top, a glowing gold edge along the top and the tip. */
function fin(ctx) {
	if (ctx.dir === 'up') return { c: FIN_EDGE, glow: GLOW_FIN, glow2: GLOW_FIN2 };
	if (ctx.dir === 'down') return { c: FIN };
	const edge = ctx.dir === 'west' || ctx.dir === 'east' ? ctx.t < 0.2 : ctx.t < 0.25;
	if (edge) return { c: mix(FIN_EDGE, [255, 244, 180], 0.3), glow: GLOW_FIN, glow2: GLOW_FIN2 };
	const c = mix(FIN_HI, FIN, smooth(0.2, 1.0, ctx.t));
	const [u] = faceUV(ctx);
	return { c: Math.abs(((u % 1.6) + 1.6) % 1.6 - 0.8) < 0.12 ? c.map(x => x * 0.8) : c };
}

function skull(ctx) {
	const [, y, z] = ctx.p;
	if ((ctx.dir === 'west' || ctx.dir === 'east') && y >= 27.5 && y < 30.5 && z >= -45 && z < -40.5) {
		// narrow, blazing eyes swept back
		const ex = (z + 42.8) / 2.2, ey = (y - 29 + (z + 42.8) * 0.18) / 1.0;
		const r = ex * ex + ey * ey * 1.6;
		if (r < 1.0) {
			if (Math.abs(ex) < 0.12 && Math.abs(ey) < 0.7) return { c: PUPIL, glow: [80, 60, 10] };
			return { c: r < 0.35 ? EYE_CORE : EYE, glow: GLOW_EYE };
		}
	}
	return hide(ctx);
}

function snout(ctx) {
	const [x, y] = ctx.p;
	if (ctx.dir === 'down') return { c: MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	if (ctx.dir === 'north' && y >= 27 && y < 28.5 && Math.abs(Math.abs(x) - 2.2) < 0.8) return { c: VEIN, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	return hide(ctx);
}

function jaw(ctx) {
	if (ctx.dir === 'up') return { c: Math.abs(ctx.p[0]) < 1.6 ? TONGUE : MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	return hide(ctx);
}

function brow(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_TOP : HIDE_MID, 4);
	return withVein(ctx, mix(c, HIDE_DARK, 0.25), 1.3);
}

function teeth(hang) {
	return ctx => {
		if (ctx.dir === 'up' || ctx.dir === 'down') return { c: BONE, a: 0 };
		const [u] = faceUV(ctx);
		const along = ((u % 1.6) + 1.6) % 1.6 / 1.6;
		const tip = hang ? ctx.t : 1 - ctx.t;
		if (Math.abs(along - 0.5) > 0.5 * (1 - tip * 0.9)) return { c: BONE, a: 0 };
		return { c: mix(BONE, [255, 248, 222], tip) };
	};
}

/** Horns: gunmetal at the root, ringed, polished gold toward the tip; the tip glows. */
function horn(ctx) {
	const [u, v] = faceUV(ctx);
	const along = ctx.dir === 'west' || ctx.dir === 'east' || ctx.dir === 'up' || ctx.dir === 'down' ? ctx.s : 0.5;
	const k = ctx.cube.size[2] >= 8 ? along * 0.55 : ctx.cube.size[2] >= 5 ? 0.55 + along * 0.3 : 0.85 + along * 0.15;
	let c = mix(HORN_BASE, HORN_TIP, smooth(0.25, 0.95, k));
	const ringPos = ctx.dir === 'west' || ctx.dir === 'east' ? u : v;
	if (k < 0.7 && ((ringPos % 1.8) + 1.8) % 1.8 < 0.35) c = mix(c, HORN_RING, 0.6);
	if (ctx.dir === 'down') c = c.map(x => x * 0.8);
	return k > 0.82 ? { c, glow: GLOW_HORN.map(x => x * (k - 0.6) * 2.5), glow2: [255, 230, 120] } : { c };
}

function wingbone(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_MID : HIDE_LOW, 5);
	return withVein(ctx, sheen(ctx, c, 0.06), 1.2);
}

/**
 * Swept membranes: deep indigo, lighter near the bones, a clean trailing edge with a few nicks; lightning veins fork
 * out from the joint across the membrane.
 */
function membrane(inner) {
	return ctx => {
		const [x, , z] = ctx.p;
		const ax = Math.abs(x);
		let edge;
		if (inner) {
			const f = (ax - 8) / 26;
			edge = 5 + 12 * smooth(0, 0.8, f) - 2.5 * Math.abs(Math.sin(f * Math.PI * 1.5)) * smooth(0.15, 0.35, f);
		} else {
			const f = (ax - 34) / 36;
			edge = 17 - f * 24 - 2.4 * Math.abs(Math.sin(f * Math.PI * 2.0));
			if (f > 0.92) edge = Math.min(edge, -8 + (1 - f) * 45);
		}
		if (z > edge) return { c: MEMBRANE, a: 0 };
		const fromEdge = edge - z;
		if (fromEdge < 0.7 && hash3(Math.floor(ax * 2), Math.floor(z * 2), 4, 8) < 0.22) return { c: MEMBRANE, a: 0 };
		let c = mix(MEMBRANE, MEMBRANE_HI, smooth(6, 0, z + 7) * 0.6 + hash3(ctx.px >> 1, ctx.py >> 1, 6, 9) * 0.1);
		// lightning: rays from the joint, each a zigzag, with spurs
		const jx = inner ? 8 : 34, jz = -7;
		const dx = ax - jx, dz = z - jz, r = Math.hypot(dx, dz);
		const ang = Math.atan2(dz, dx);
		let k = 0;
		const rays = inner ? [0.75, 1.25] : [0.3, 0.62, 0.95, 1.3];
		rays.forEach((ray, i) => {
			const zig = 0.09 * (((r * 0.55 + i * 0.37) % 1) < 0.5 ? ((r * 0.55 + i * 0.37) % 1) * 2 : 2 - ((r * 0.55 + i * 0.37) % 1) * 2) - 0.045;
			const d = Math.abs(ang - ray - zig) * r;
			if (r > 1 && d < 0.42) k = Math.max(k, 1 - d / 0.42);
			// spurs every few units
			const seg = Math.floor(r / 5);
			if (seg > 0 && hash3(seg, i, inner ? 1 : 2, 87) < 0.5) {
				const sr = seg * 5, side = hash3(seg, i, 3, 88) < 0.5 ? -1 : 1;
				const ra = ray + side * (r - sr) * 0.06;
				const ds = Math.abs(ang - ra) * r;
				if (r > sr && r < sr + 3.2 && ds < 0.3) k = Math.max(k, (1 - ds / 0.3) * 0.8);
			}
		});
		if (k > 0) return { c: mix(MVEIN, [255, 246, 200], k * 0.6), glow: GLOW_MVEIN.map(x => x * k), glow2: mix(GLOW_MVEIN2, [255, 255, 220], k * 0.4) };
		if (fromEdge < 1.0) c = mix(c, [86, 92, 136], 0.6);
		return { c };
	};
}

function claws(ctx) {
	const [x] = ctx.p;
	const f = ((Math.abs(x) - 0.5) % 2 + 2) % 2;
	if (f > 1.0) return { c: CLAW, a: 0 };
	return { c: mix(CLAW, [255, 236, 170], ctx.dir === 'north' ? 0.5 : 0.1) };
}

/** The tail's forked blade: dark steel with glowing gold edges. */
function blade(ctx) {
	if (ctx.dir === 'up' || ctx.dir === 'down') return { c: FIN_EDGE, glow: GLOW_FIN, glow2: GLOW_FIN2 };
	const edge = ctx.t < 0.16 || ctx.t > 0.84 || ctx.s > 0.86;
	if (edge) return { c: mix(FIN_EDGE, [255, 246, 190], 0.35), glow: GLOW_FIN, glow2: GLOW_FIN2 };
	return { c: mix(FIN_HI, FIN, Math.abs(ctx.t - 0.5) * 2) };
}

const materials = {
	hide, leg, chest, fin, skull, snout, jaw, brow, horn, wingbone, claws, blade,
	teeth_up: teeth(true), teeth_low: teeth(false),
	membrane_in: membrane(true), membrane_out: membrane(false),
};

// ---- animations ----------------------------------------------------------------------------------------------
// Moves timed like a shared one reuse it (Glacius: wake, tail, hail = storm call, nova = discharge, glide = strafe,
// volley = orbs, soar = the skyrend's passes, death; Vorgrath: claw); the rest are his own, quicker than theirs.
// Server ticks / 20 = seconds.

function animations(m) {
	const G = glacius.animations(m);
	const V = vorgrath.animations(m);
	const A = {};
	for (const k of ['sleep', 'wake', 'tail', 'death']) A[k] = G[k];
	A.claw = V.claw; // swipe at 0.8 s (server: 16 ticks)
	A.call = G.hail; // roars at the sky (0.25 s) while the bolts come down (4.5 s)
	A.discharge = G.nova; // curls up, bursts at 2.9 s (server: BURST 58)
	A.strafe = G.glide; // takes off, beam pass 1.3 - 3.0 s, lands at 4.0 s (server: 96 ticks)
	A.orbs = G.volley; // spits at 1.6, 2.4, 3.2 s (server: 32, 48, 64), lands at 5.0 s
	A.soar = G.soar; // the skyrend's passes: glide with the beam aimed down (mouth 6.5 / 1.8)
	const a = (name, length, loop, keys, interp) => { A[name] = anim(m, length, loop, keys, interp); };

	// faster wing beats than the others
	a('fly', 0.8, true, [[0, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_UP)], [0.4, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_DOWN)], [0.8, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_UP)]]);

	// bites: quick snaps, lunging 0.3 - 0.55 s, jaws shut at 0.55 s (server: 6 + 5 ticks); the double bite again at 1.25 s
	const WIND = pose({ neck1: { r: [-16, 0, 0] }, neck2: { r: [-10, 0, 0] }, head: { r: [12, 0, 0] }, jaw: { r: [8, 0, 0] }, chest: { r: [-5, 0, 0] }, body: { p: [0, 0, 1.5] } }, WINGS_HALF);
	const OPEN = pose({ neck1: { r: [40, 0, 0] }, neck2: { r: [12, 0, 0] }, head: { r: [-30, 0, 0] }, jaw: { r: [52, 0, 0] }, chest: { r: [12, 0, 0] }, body: { p: [0, -1, -4] } },
		sym('arm', { r: [-14, 0, 0] }), sym('wing', { r: [4, -20, -20] }));
	const SNAP = pose({ neck1: { r: [48, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [-26, 0, 0] }, jaw: { r: [0, 0, 0] }, chest: { r: [14, 0, 0] }, body: { p: [0, -2, -7] } }, sym('arm', { r: [-16, 0, 0] }));
	const AFTER = pose({ neck1: { r: [14, 0, 0] }, neck2: { r: [4, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [12, 0, 0] }, chest: { r: [4, 0, 0] } });
	a('bite', 1.3, false, [[0, REST], [0.18, WIND], [0.35, OPEN, 'l'], [0.55, SNAP, 'l'], [0.85, AFTER], [1.3, REST]]);
	a('bite2', 2.0, false, [[0, REST], [0.18, WIND], [0.35, OPEN, 'l'], [0.55, SNAP, 'l'], [0.75, pose(WIND, { neck1: { r: [-10, 14, 0] } })], [0.95, WIND],
		[1.05, OPEN, 'l'], [1.25, SNAP, 'l'], [1.55, AFTER], [2.0, REST]]);

	// lightning breath: draws in crackling (0 - 0.6 s), the beam 0.6 - 2.2 s (server: 12 - 44 ticks), the head sweeping
	// with the body; same mouth pose as the others' breath (the server's beam starts at that mouth)
	const FIRE = { neck1: { r: [20, 0, 0] }, neck2: { r: [5, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [40, 0, 0] }, body: { p: [0, 0, -1] } };
	a('breath', 2.6, false, [[0, REST], [0.45, pose(INHALE, { neck1: { r: [-10, 0, 0] }, body: { p: [0, 0, 2] } }, WINGS_FLARE)],
		[0.6, pose(FIRE, WINGS_HALF), 'l'], [1.4, pose(FIRE, { jaw: { r: [4, 0, 0] } }, WINGS_HALF)], [2.2, pose(FIRE, WINGS_HALF)],
		[2.4, pose({ neck1: { r: [8, 0, 0] }, jaw: { r: [8, 0, 0] } })], [2.6, REST]]);

	// thunder step: coils low over the marked line (0 - 0.4 s), streaks across it (0.4 - 0.6 s: stretched flat, wings
	// swept back), skids to a stop (0.6 - 0.9 s). The chain plays it again for each dash.
	const COIL = pose({ base: { p: [0, -4, 0] }, body: { r: [6, 0, 0] }, neck1: { r: [30, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [14, 0, 0] } },
		sym('thigh', { r: [-26, 0, 0] }), sym('shin', { r: [40, 0, 0] }), sym('foot', { r: [-14, 0, 0] }), sym('arm', { r: [24, 0, 0] }), sym('forearm', { r: [-34, 0, 0] }),
		sym('wing', { ra: [-14, 40, 20] }), sym('hand', { ra: [0, 24, 0] }), tailCurl(0, 8));
	const STREAK = pose({ base: { p: [0, -2, 0] }, body: { r: [2, 0, 0] }, neck1: { r: [26, 0, 0] }, neck2: { r: [8, 0, 0] }, head: { r: [-18, 0, 0] }, jaw: { r: [24, 0, 0] } },
		sym('arm', { r: [-70, 0, 0] }), sym('forearm', { r: [30, 0, 0] }), sym('thigh', { r: [60, 0, 0] }), sym('shin', { r: [20, 0, 0] }), WINGS_BACK, TAIL_STREAM);
	const SKID = pose({ base: { p: [0, -3, 0] }, body: { r: [-14, 0, 0] }, neck1: { r: [4, 0, 0] }, head: { r: [-6, 0, 0] }, jaw: { r: [26, 0, 0] } },
		sym('arm', { r: [-44, 0, 0] }), sym('forearm', { r: [20, 0, 0] }), sym('thigh', { r: [-20, 0, 0] }), sym('shin', { r: [30, 0, 0] }), WINGS_FLARE, tailCurl(0, 14));
	a('dash', 1.6, false, [[0, REST], [0.15, pose(COIL, { neck1: { r: [10, 0, 0] } })], [0.32, COIL], [0.38, pose(COIL, { base: { p: [0, -4.5, 0] } })],
		[0.42, STREAK, 'l'], [0.58, STREAK, 'l'], [0.66, SKID, 'l'], [0.9, pose(SKID, { jaw: { r: [-10, 0, 0] } })], [1.2, pose(WINGS_HALF, { neck1: { r: [6, 0, 0] } })], [1.6, REST]]);

	// spokes: rears and roars (0.5 s), slams down with wings spread flat (1.3 s, server SPOKES_ON 26) and holds the
	// stance crackling while the four bolts turn round him (until 4.8 s), straightens (5.5 s)
	const RISE = pose(REAR, ROAR_UP, { head: { r: [-30, 0, 0] }, jaw: { r: [50, 0, 0] } }, WINGS_FLARE);
	const PLANT = pose(SLAM, { base: { p: [0, -2, 0] }, neck1: { r: [-10, 0, 0] }, neck2: { r: [-6, 0, 0] }, head: { r: [-16, 0, 0] }, jaw: { r: [36, 0, 0] } },
		sym('arm', { r: [-20, 0, -14] }), sym('wing', { ra: [-4, -14, 8] }), sym('hand', { ra: [0, -4, 2] }), tailCurl(0, -4));
	const hold = [];
	for (let t = 1.6, i = 0; t <= 4.6 + 1e-6; t += 0.3, i++) hold.push([Math.round(t * 100) / 100, pose(PLANT, { body: { r: [0, 0, i % 2 ? 1.5 : -1.5] }, jaw: { r: [i % 2 ? 6 : -4, 0, 0] } })]);
	a('spokes', 5.5, false, [[0, REST], [0.5, RISE, 'l'], [0.9, pose(RISE, { jaw: { r: [-6, 0, 0] } })], [1.1, pose(RISE, { body: { r: [-6, 0, 0] } })],
		[1.3, PLANT, 'l'], ...hold, [4.8, PLANT], [5.1, pose(WINGS_HALF, { jaw: { r: [10, 0, 0] } })], [5.5, REST]]);

	// sky dive (server: LAUNCH 8, TOP 30, LOCK 44, PLUNGE 52, IMPACT 60, 90 ticks): as Glacius' dive, stuck 1.5 s
	const LAUNCH = pose({ body: { r: [-12, 0, 0] } }, sym('thigh', { r: [30, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('arm', { r: [-40, 0, 0] }), WINGS_DOWN);
	const CLIMB = pose(LEGS_DANGLE, TAIL_STREAM, { body: { r: [-16, 0, 0] }, neck1: { r: [-6, 0, 0] } });
	const HOVER = pose(LEGS_DANGLE, { body: { r: [-10, 0, 0] }, neck1: { r: [6, 0, 0] }, head: { r: [-6, 0, 0] }, tail1: { r: [-6, 0, 0] } });
	const WATCH = pose(LEGS_DANGLE, { body: { r: [-4, 0, 0] }, neck1: { r: [26, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [4, 0, 0] }, jaw: { r: [10, 0, 0] }, tail1: { r: [-8, 0, 0] } });
	const DIVE = pose(WINGS_BACK, TAIL_STREAM, { base: { r: [42, 0, 0] }, neck1: { r: [6, 0, 0] }, head: { r: [-20, 0, 0] }, jaw: { r: [30, 0, 0] } },
		sym('arm', { r: [-62, 0, 0] }), sym('forearm', { r: [30, 0, 0] }), sym('thigh', { r: [-30, 0, 0] }));
	const STUCK = pose(CROUCH, { base: { p: [0, -6, 0] }, neck1: { r: [40, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [8, 0, 0] }, jaw: { r: [18, 0, 0] } },
		sym('wing', { r: [10, -20, -40] }), sym('hand', { r: [0, -10, 0] }));
	a('dive', 4.5, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)], [0.4, LAUNCH, 'l'],
		...flaps(CLIMB, 0.55, 1.35, 0.3),
		[1.5, pose(HOVER, ROAR_UP, { head: { r: [-30, 0, 0] }, jaw: { r: [52, 0, 0] } }, WINGS_FLARE)],
		...flaps(WATCH, 1.75, 2.45, 0.3),
		[2.6, pose(DIVE, { base: { r: [-30, 0, 0] } }), 'l'], [2.8, DIVE], [2.95, pose(DIVE, sym('arm', { r: [-20, 0, 0] }), sym('thigh', { r: [-20, 0, 0] }))],
		[3.0, pose(CROUCH, { base: { p: [0, -7, 0] }, neck1: { r: [30, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [28, 0, 0] } }, sym('wing', { r: [5, -35, -60] })), 'l'],
		[3.2, STUCK], [3.7, pose(STUCK, { neck1: { r: [-6, 12, 0] }, head: { r: [0, 10, 0] }, jaw: { r: [8, 0, 0] } })],
		[4.1, pose(WINGS_HALF, { neck1: { r: [8, 0, 0] } })], [4.5, REST],
	]);

	// blink: hangs in the air wings flared as the bolt takes him (0 - 0.05 s), back at 0.5 s roaring (server BLINK_BACK 10)
	const HANG = pose(HOVER, WINGS_FLARE, { jaw: { r: [20, 0, 0] } });
	a('blink', 0.8, false, [[0, HANG], [0.45, HANG], [0.5, pose(HOVER, ROAR_FWD, WINGS_FLARE, { jaw: { r: [50, 0, 0] } }), 'l'], [0.65, pose(HOVER, ROAR_FWD, WINGS_DOWN)],
		[0.8, pose(HOVER, WINGS_UP, { jaw: { r: [24, 0, 0] } })]]);

	// phase change, the eye of the storm (13 s; server: takeoff 4, RISE 30 roar, STRUCK 36 the bolt takes him; he is
	// seen only in the flashes (REVEALS) until DESCENT 200, when he comes down as a bolt; ROAR2 216): climbs (0.2 -
	// 1.4 s), roars at the sky (1.5 s), the bolt (1.8 s: thrown back, wings flung wide), hangs roaring in the storm
	// (every flash shows him there), crashes down at 10.0 s, roars (10.8 s)
	const SKY = pose(HOVER, ROAR_UP, { head: { r: [-36, 0, 0] }, jaw: { r: [52, 0, 0] } }, WINGS_FLARE);
	const STRUCK = pose(HOVER, { base: { p: [0, 1, 0] }, body: { r: [-30, 0, 0] }, chest: { s: [1.06, 1.08, 1.04] } }, ROAR_UP, { head: { r: [-40, 0, 0] }, jaw: { r: [58, 0, 0] } },
		sym('arm', { r: [-50, 0, 30] }), sym('forearm', { r: [10, 0, 0] }), sym('wing', { ra: [-6, -24, 48] }), sym('hand', { ra: [0, 4, -16] }), { tail1: { r: [18, 0, 0] }, tail2: { r: [8, 0, 0] } });
	const STORM = k => pose(HOVER, k ? ROAR_FWD : ROAR_HIGH, { jaw: { r: [k ? 50 : 40, 0, 0] } }, k ? WINGS_FLARE : WINGS_DOWN, sym('arm', { r: [-30, 0, k ? 14 : 4] }));
	const storm = [];
	for (let t = 2.2, i = 0; t <= 9.7 + 1e-6; t += 0.4, i++) storm.push([Math.round(t * 100) / 100, STORM(i % 2)]);
	const IMPACT = pose(CROUCH, { base: { p: [0, -6, 0] }, neck1: { r: [30, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [30, 0, 0] } }, sym('wing', { r: [5, -35, -60] }));
	a('phase', 13.0, false, [
		[0, REST], [0.15, pose(CROUCH, WINGS_UP)], [0.2, LAUNCH, 'l'],
		...flaps(CLIMB, 0.35, 1.35, 0.3),
		[1.5, SKY, 'l'], [1.7, pose(SKY, { jaw: { r: [-6, 0, 0] } })],
		[1.8, STRUCK, 'l'], [2.0, pose(STRUCK, { body: { r: [6, 0, 0] } })],
		...storm,
		[9.95, pose(DIVE, { base: { r: [-20, 0, 0] } })],
		[10.0, IMPACT, 'l'], [10.3, pose(IMPACT, { base: { p: [0, -1, 0] }, neck1: { r: [-10, 0, 0] } })],
		[10.8, pose({ body: { r: [-18, 0, 0] } }, sym('thigh', { r: [18, 0, 0] }), sym('arm', { r: [-28, 0, 0] }), sym('forearm', { r: [24, 0, 0] }), ROAR_UP, WINGS_FLARE, { tail1: { r: [14, 0, 0] } }), 'l'],
		[11.8, pose({ body: { r: [-14, 0, 0] } }, sym('thigh', { r: [14, 0, 0] }), ROAR_UP, { jaw: { r: [40, 0, 0] } }, WINGS_FLARE)],
		[12.4, pose({ jaw: { r: [16, 0, 0] } }, WINGS_HALF)], [13.0, REST],
	]);
	return A;
}

module.exports = { name: 'mythrax', geometry, materials, animations };
