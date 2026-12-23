// Glacius, Dragon of Frost: geometry, materials and animations.
// Look: a heavy, four-legged frost dragon in pale ice-white and steel blue with deep blue chevrons on its back,
// a ridge of ice crystals down the spine, a swept-back crown of pale horns, glowing pale cyan eyes, an icicle beard,
// frost-laced wings and a crystal blade at the tail tip. Phase 2: the crystals and frost veins glow.
'use strict';
const { Model, anim, pose, hash3, clamp, mix, smooth } = require('./model');

// ---- geometry ------------------------------------------------------------------------------------------

const SIDES = [['l', -1], ['r', 1]]; // design the left side at negative x, mirror for the right
const mx = (s, from, size) => s < 0 ? from : [-(from[0] + size[0]), from[1], from[2]];
const mp = (s, p) => s < 0 ? p : [-p[0], p[1], p[2]];
const mr = (s, r) => s < 0 ? r : [r[0], -r[1], -r[2]];

function geometry() {
	const m = new Model({ texWidth: 256, density: 2 });
	const box = (bone, from, size, mat, o) => m.box(bone, from, size, mat, o);
	const sbox = (s, bone, from, size, mat, o) => m.box(bone, mx(s, from, size), size, mat, o);

	m.bone('base', null, [0, 0, 0]);
	m.bone('body', 'base', [0, 22, 15]);
	box('body', [-9, 15, -12], [18, 16, 28], 'hide');
	box('body', [-8.5, 16, 14], [17, 14, 8], 'hide');
	for (const [z, y0, h] of [[-5, 31, 6], [1, 31, 5], [7, 31, 4], [13, 30, 3], [19, 30, 2]]) box('body', [-1.5, y0, z], [3, h, 3], 'crystal');
	for (const s of [-1, 1]) for (const [z, h] of [[-3, 2], [5, 2], [11, 1]]) sbox(s, 'body', [-6.5, 31, z], [2, h, 2], 'crystal');

	m.bone('chest', 'body', [0, 24, -8]);
	box('chest', [-10, 16, -18], [20, 17, 9], 'hide');
	for (const [z, y0, h] of [[-17, 33, 5], [-11, 33, 6]]) box('chest', [-1.5, y0, z], [3, h, 3], 'crystal');

	// neck and head
	m.bone('neck1', 'chest', [0, 27, -16], [-35, 0, 0]);
	box('neck1', [-5.5, 22, -27], [11, 10, 12], 'hide');
	box('neck1', [-1.5, 32, -24], [3, 4, 3], 'crystal');
	box('neck1', [-1.5, 32, -19], [3, 3, 3], 'crystal');
	m.bone('neck2', 'neck1', [0, 27, -26], [-12, 0, 0]);
	box('neck2', [-4.5, 22.5, -36], [9, 9, 11], 'hide');
	box('neck2', [-1, 31.5, -33], [2, 3, 3], 'crystal');
	m.bone('head', 'neck2', [0, 27, -35], [47, 0, 0]);
	box('head', [-6, 23, -45], [12, 10, 11], 'skull');
	box('head', [-4.5, 24, -57], [9, 6, 12], 'snout');
	box('head', [-6.5, 31, -46], [13, 3, 5], 'brow');
	box('head', [-2, 30, -55], [4, 1, 9], 'brow');
	box('head', [-4, 22, -56.5], [8, 2, 11], 'teeth_up');
	m.bone('jaw', 'head', [0, 24, -38]);
	box('jaw', [-4, 20, -56], [8, 4, 18], 'jaw');
	box('jaw', [-3.5, 24, -55], [7, 2, 10], 'teeth_low');
	box('jaw', [-3, 16, -51], [6, 4, 9], 'icicles');
	for (const [k, s] of SIDES) {
		m.bone('horn_' + k, 'head', mp(s, [-4.5, 32, -37]), mr(s, [14, -20, 0]));
		sbox(s, 'horn_' + k, [-6, 30.5, -37], [3, 3, 10], 'horn');
		m.bone('horn2_' + k, 'horn_' + k, mp(s, [-4.5, 32, -28]), mr(s, [12, -6, 0]));
		sbox(s, 'horn2_' + k, [-5.5, 31, -28.5], [2, 2, 8], 'horn');
		sbox(s, 'horn2_' + k, [-5, 31.5, -21], [1, 1, 4], 'horn');
		m.bone('cheek_' + k, 'head', mp(s, [-5.5, 26, -37]), mr(s, [8, -28, 0]));
		sbox(s, 'cheek_' + k, [-7, 25, -37.5], [2, 2, 7], 'horn');
		sbox(s, 'cheek_' + k, [-6.5, 25.5, -31], [1, 1, 3], 'horn');
	}

	// wings (designed spread along -x, membrane behind the arm; rest pose folds them)
	for (const [k, s] of SIDES) {
		m.bone('wing_' + k, 'chest', mp(s, [-8, 31, -8]), mr(s, [-25, 62, 58]));
		sbox(s, 'wing_' + k, [-32, 29.5, -9.5], [24, 3, 3], 'wingbone');
		sbox(s, 'wing_' + k, [-32, 31, -7], [24, 0, 26], 'membrane_in', { top: true });
		for (const x of [-15, -23, -30]) sbox(s, 'wing_' + k, [x, 32.5, -9], [2, 2, 2], 'crystal');
		m.bone('hand_' + k, 'wing_' + k, mp(s, [-32, 31, -8]), mr(s, [0, 28, 8]));
		sbox(s, 'hand_' + k, [-62, 30, -9], [30, 2, 2], 'wingbone');
		sbox(s, 'hand_' + k, [-62, 31, -7], [30, 0, 30], 'membrane_out', { top: true });
		sbox(s, 'hand_' + k, [-35, 31, -12], [2, 2, 3], 'claw_hook');
		for (const x of [-42, -52]) sbox(s, 'hand_' + k, [x, 32, -9], [2, 2, 2], 'crystal');
	}

	// legs
	for (const [k, s] of SIDES) {
		m.bone('arm_' + k, 'chest', mp(s, [-12, 26, -12.5]));
		sbox(s, 'arm_' + k, [-15, 14, -16], [6, 14, 7], 'hide');
		m.bone('forearm_' + k, 'arm_' + k, mp(s, [-12, 15, -12.5]));
		sbox(s, 'forearm_' + k, [-14.5, 4, -15], [5, 12, 5], 'leg');
		sbox(s, 'forearm_' + k, [-13, 10, -10], [2, 3, 2], 'crystal');
		m.bone('hand_f_' + k, 'forearm_' + k, mp(s, [-12, 4, -12.5]));
		sbox(s, 'hand_f_' + k, [-15, 0, -19], [6, 4, 8], 'leg');
		sbox(s, 'hand_f_' + k, [-15, 0, -21], [6, 2, 2], 'claws');

		m.bone('thigh_' + k, 'body', mp(s, [-12.5, 24, 15]));
		sbox(s, 'thigh_' + k, [-16, 13, 9], [7, 15, 12], 'hide');
		m.bone('shin_' + k, 'thigh_' + k, mp(s, [-12.5, 14, 17]));
		sbox(s, 'shin_' + k, [-15, 5, 14], [5, 10, 6], 'leg');
		m.bone('foot_' + k, 'shin_' + k, mp(s, [-12.5, 5, 15]));
		sbox(s, 'foot_' + k, [-15.5, 0, 9], [6, 5, 9], 'leg');
		sbox(s, 'foot_' + k, [-15.5, 0, 7], [6, 2, 2], 'claws');
	}

	// tail: straight in the design, curved down by its rest rotations
	const tail = [[21, 13, 10, 11, -8], [30, 11, 8, 11, -7], [40, 9, 7, 11, -6], [50, 7, 6, 11, -4], [60, 5, 4, 10, -2], [69, 3, 2, 8, 0]];
	let parent = 'body';
	tail.forEach(([z, w, h, d, rx], i) => {
		const name = 'tail' + (i + 1);
		m.bone(name, parent, [0, 25, z], [rx, 0, 0]);
		box(name, [-w / 2, 25 - h / 2, z - (i ? 1 : 0)], [w, h, d], 'hide');
		parent = name;
	});
	box('tail1', [-1.5, 30, 23], [3, 4, 3], 'crystal');
	box('tail2', [-1.5, 29, 33], [3, 3, 3], 'crystal');
	box('tail3', [-1, 28.5, 43], [2, 3, 2], 'crystal');
	box('tail4', [-1, 28, 53], [2, 2, 2], 'crystal');
	box('tail6', [-2, 22.5, 72], [4, 5, 8], 'crystal');
	box('tail6', [-6, 24, 73], [12, 2, 4], 'crystal');
	box('tail6', [-1, 20.5, 73], [2, 9, 4], 'crystal');
	return m;
}

// ---- materials -------------------------------------------------------------------------------------------

const HIDE_TOP = [214, 232, 243], HIDE_MID = [156, 186, 210], HIDE_LOW = [104, 132, 166], HIDE_DARK = [62, 84, 118];
const CHEVRON = [58, 96, 150], BELLY = [226, 234, 238], BELLY_GROOVE = [158, 178, 196];
const CRYSTAL_DEEP = [84, 170, 226], CRYSTAL = [160, 226, 252], CRYSTAL_HI = [236, 252, 255];
const HORN = [222, 232, 238], HORN_TIP = [250, 253, 255], HORN_RING = [170, 190, 206];
const MEMBRANE = [118, 160, 198], VEIN = [72, 106, 148], LACE = [226, 242, 252];
const BONE_WHITE = [236, 240, 236], MOUTH = [38, 32, 66], TONGUE = [92, 64, 110];
const EYE = [176, 242, 255], EYE_CORE = [255, 255, 255], PUPIL = [20, 40, 90];
const GLOW_CRYSTAL = [26, 96, 140], GLOW_CRYSTAL2 = [90, 200, 255], GLOW_EYE = [150, 235, 255], GLOW_VEIN2 = [70, 170, 235];

/** Two coordinates across a face (design units), u along the face, v "down the slope". */
function faceUV(ctx) {
	const [x, y, z] = ctx.p;
	switch (ctx.dir) {
		case 'up': case 'down': return [x, z];
		case 'west': case 'east': return [z, -y];
		default: return [x, -y];
	}
}

/** Overlapping scales: cells of 2 units, offset every other row, lit at the top and dark at the lower rim. */
function scales(ctx, base, salt) {
	// rows of round scales hanging down; each row overlaps the top of the row below it
	const [u, v] = faceUV(ctx);
	const W = 3, H = 2, R = 1.75;
	const row0 = Math.floor(v / H);
	for (let j = row0 - 1; j <= row0; j++) {
		const shift = ((j % 2) + 2) % 2 ? W / 2 : 0;
		const i = Math.round((u - shift) / W);
		const cu = i * W + shift, cv = j * H;
		const du = u - cu, dv = v - cv;
		if (dv < 0 || Math.hypot(du, dv) > R) continue;
		const r = Math.hypot(du, dv) / R;
		let k = 1.0 + (hash3(i, j, salt, 21) - 0.5) * 0.1;
		if (r > 0.8) k *= 0.84; // rim
		else if (dv < 0.5) k *= 0.93; // in the shadow of the row above
		else if (r < 0.45) k *= 1.05;
		return base.map(c => c * k);
	}
	return base.map(c => c * 0.8);
}

function frost(ctx, c, amount) {
	const h = hash3(ctx.px, ctx.py, 7, 3);
	return h < amount ? mix(c, [245, 250, 255], 0.65) : c;
}

/** Glowing frost veins (phase 2): edges of a jittered 4-unit cell grid, in some cells only. */
function veins(ctx) {
	const [u, v] = faceUV(ctx);
	const cu = Math.floor(u / 4), cv = Math.floor(v / 4);
	if (hash3(cu, cv, Math.round(ctx.p[1]), 11) > 0.45) return false;
	const fu = u / 4 - cu, fv = v / 4 - cv;
	const wob = Math.sin(v * 2.1 + cu * 1.7) * 0.06;
	return Math.abs(fu - 0.5 + wob) < 0.06 || (fv > 0.46 && fv < 0.54 && fu > 0.2 && fu < 0.8);
}

function hide(ctx) {
	const [x, y, z] = ctx.p;
	if (ctx.dir === 'down') {
		const groove = ((z % 3) + 3) % 3 < 0.5;
		return { c: groove ? BELLY_GROOVE : frost(ctx, BELLY, 0.04) };
	}
	let base = mix(HIDE_LOW, HIDE_TOP, smooth(12, 34, y));
	if (ctx.dir === 'up') base = HIDE_TOP;
	// deep blue chevrons across the back and tail
	if ((ctx.dir === 'up' || y > 27) && Math.abs(x) < 9) {
		const ch = ((z + Math.abs(x) * 0.8) % 8 + 8) % 8;
		if (ch < 1.5 && Math.abs(x) > 1.6) base = mix(base, CHEVRON, 0.85);
	}
	let c = scales(ctx, base, 1);
	c = frost(ctx, c, ctx.dir === 'up' ? 0.07 : 0.025);
	if (y < 18 && ctx.dir !== 'up') c = mix(c, BELLY, 0.35);
	return { c, glow2: veins(ctx) ? GLOW_VEIN2 : null, ...(veins(ctx) ? { c: mix(c, [200, 240, 255], 0.5) } : {}) };
}

function leg(ctx) {
	const y = ctx.p[1];
	let c = scales(ctx, mix(HIDE_DARK, HIDE_MID, smooth(0, 16, y)), 2);
	if (ctx.dir === 'down') c = HIDE_DARK;
	return { c: frost(ctx, c, 0.03) };
}

function skull(ctx) {
	const [x, y, z] = ctx.p;
	if ((ctx.dir === 'west' || ctx.dir === 'east') && y >= 28 && y < 31 && z >= -45 && z < -41) {
		// almond eye with a slit pupil
		const ex = (z + 43) / 2, ey = (y - 29.5) / 1.5;
		const r = ex * ex + ey * ey * 1.4;
		if (r < 1.0) {
			if (Math.abs(ex) < 0.18 && Math.abs(ey) < 0.8) return { c: PUPIL, glow: [10, 30, 60] };
			const c = r < 0.3 ? EYE_CORE : EYE;
			return { c, glow: GLOW_EYE };
		}
	}
	return hide(ctx);
}

function snout(ctx) {
	const [x, y, z] = ctx.p;
	if (ctx.dir === 'down') return { c: MOUTH, glow: [8, 20, 40], glow2: [20, 60, 110] };
	if (ctx.dir === 'north' && y >= 28 && y < 29.5 && Math.abs(Math.abs(x) - 2.5) < 0.8) return { c: [30, 40, 70] };
	return hide(ctx);
}

function jaw(ctx) {
	if (ctx.dir === 'up') {
		const mid = Math.abs(ctx.p[0]) < 2.2;
		return { c: mid ? TONGUE : MOUTH, glow: [8, 20, 40], glow2: [20, 60, 110] };
	}
	return hide(ctx);
}

function brow(ctx) {
	let c = scales(ctx, ctx.dir === 'up' ? HIDE_TOP : HIDE_MID, 4);
	return { c: frost(ctx, mix(c, HIDE_DARK, 0.25), 0.1) };
}

/** Teeth: alpha-cut fangs along the edges. dir 'up' (upper teeth hang down) or 'down'. */
function teeth(hang) {
	return ctx => {
		if (ctx.dir === 'up' || ctx.dir === 'down') return { c: BONE_WHITE, a: 0 };
		const [u] = faceUV(ctx);
		const along = ((u % 2) + 2) % 2 / 2; // 0..1 within a tooth
		const tip = hang ? ctx.t : 1 - ctx.t; // 0 at the root, 1 at the tip
		const half = 0.5 * (1 - tip * 0.85);
		if (Math.abs(along - 0.5) > half) return { c: BONE_WHITE, a: 0 };
		return { c: mix(BONE_WHITE, [255, 255, 255], tip), a: 255 };
	};
}

function icicles(ctx) {
	if (ctx.dir === 'down') return { c: CRYSTAL, a: 0 };
	if (ctx.dir === 'up') return { c: CRYSTAL };
	const [u] = faceUV(ctx);
	const col = Math.floor(u * 2);
	const len = 0.35 + hash3(col, 5, 9, 4) * 0.65;
	if (ctx.t > len) return { c: CRYSTAL, a: 0 };
	const k = ctx.t / len;
	const half = 0.5 * (1 - k * 0.8);
	const f = ((u * 2) % 1 + 1) % 1;
	if (Math.abs(f - 0.5) > half) return { c: CRYSTAL, a: 0 };
	return { c: mix(CRYSTAL, CRYSTAL_HI, k), glow: GLOW_CRYSTAL, glow2: GLOW_CRYSTAL2 };
}

function crystal(ctx) {
	const [u, v] = faceUV(ctx);
	const facet = hash3(Math.floor(u * 1.5), Math.floor(v * 1.5), ctx.dir.length, 6);
	let c = mix(CRYSTAL_DEEP, CRYSTAL, 0.4 + facet * 0.6);
	if (ctx.dir === 'up' || (ctx.t < 0.2 && ctx.dir !== 'down')) c = mix(c, CRYSTAL_HI, 0.7);
	if (Math.abs(((u + v) % 3 + 3) % 3 - 1.5) < 0.25) c = mix(c, CRYSTAL_HI, 0.6); // glints
	return { c, glow: GLOW_CRYSTAL, glow2: GLOW_CRYSTAL2 };
}

function horn(ctx) {
	const [u, v] = faceUV(ctx);
	const along = ctx.dir === 'west' || ctx.dir === 'east' ? ctx.s : 0.5;
	let c = mix(HORN, HORN_TIP, along);
	const ringPos = ctx.dir === 'west' || ctx.dir === 'east' ? u : v;
	if (((ringPos % 2.5) + 2.5) % 2.5 < 0.5) c = mix(c, HORN_RING, 0.6);
	if (ctx.dir === 'down') c = mix(c, HORN_RING, 0.3);
	return { c };
}

function wingbone(ctx) {
	let c = scales(ctx, ctx.dir === 'up' ? HIDE_MID : HIDE_LOW, 5);
	return { c: frost(ctx, c, 0.08) };
}

/** Wing membranes: shape cut by alpha, veins from the joint, a frost lace along the trailing edge. */
function membrane(inner) {
	return ctx => {
		const [x, , z] = ctx.p;
		const ax = Math.abs(x);
		let edge;
		if (inner) {
			const f = (ax - 8) / 24; // 0 at the body, 1 at the elbow
			edge = 4 + 15 * smooth(0, 0.7, f) - 3.5 * Math.abs(Math.sin(f * Math.PI * 1.5)) * smooth(0.1, 0.3, f);
		} else {
			const f = (ax - 32) / 30; // 0 at the wrist, 1 at the tip
			edge = 19 - f * 25 - 3.2 * Math.abs(Math.sin(f * Math.PI * 2.0));
			if (f > 0.93) edge = Math.min(edge, -7 + (1 - f) * 40);
		}
		if (z > edge) return { c: MEMBRANE, a: 0 };
		const fromEdge = edge - z;
		// small frayed notches along the edge
		if (fromEdge < 0.8 && hash3(Math.floor(ax * 2), Math.floor(z * 2), 3, 8) < 0.3) return { c: MEMBRANE, a: 0 };
		let c = mix(MEMBRANE, [160, 196, 224], smooth(0, 16, fromEdge) * 0.0 + hash3(ctx.px >> 1, ctx.py >> 1, 2, 9) * 0.12);
		let vein = false;
		const jx = inner ? 8 : 32, jz = -7;
		const dx = ax - jx, dz = z - jz;
		const ang = Math.atan2(dz, dx);
		const rays = inner ? [0.9, 1.35] : [0.35, 0.75, 1.15];
		for (const r of rays) if (Math.abs(ang - r) * Math.hypot(dx, dz) < 0.45) vein = true;
		if (vein) c = VEIN;
		if (fromEdge < 2.2) c = mix(c, LACE, 0.75 * (1 - fromEdge / 2.2));
		return { c, glow2: vein ? GLOW_VEIN2 : null };
	};
}

function claws(ctx) {
	const [x] = ctx.p;
	const f = ((Math.abs(x) - 0.5) % 2 + 2) % 2;
	if (f > 1.0) return { c: BONE_WHITE, a: 0 };
	return { c: mix([200, 210, 214], [255, 255, 255], ctx.dir === 'north' ? 0.6 : 0.3) };
}

const materials = {
	hide, leg, skull, snout, jaw, brow, crystal, horn, wingbone, icicles, claws,
	teeth_up: teeth(true), teeth_low: teeth(false),
	membrane_in: membrane(true), membrane_out: membrane(false),
	claw_hook: ctx => ({ c: BONE_WHITE }),
};

// ---- animations ----------------------------------------------------------------------------------------------
// Rotations in degrees added to the rest pose (ra = absolute); p = design-unit offsets (y up).

const sym = (name, e) => ({ [name + '_l']: e, [name + '_r']: { ...e, ...(e.r ? { r: [e.r[0], -e.r[1], -e.r[2]] } : {}), ...(e.ra ? { ra: [e.ra[0], -e.ra[1], -e.ra[2]] } : {}), ...(e.p ? { p: [-e.p[0], e.p[1], e.p[2]] } : {}) } });

// wings, absolute (spread = 0)
const WINGS_UP = pose(sym('wing', { ra: [0, -8, 48] }), sym('hand', { ra: [0, 0, -22] }));
const WINGS_DOWN = pose(sym('wing', { ra: [0, 10, -28] }), sym('hand', { ra: [0, 0, 18] }));
const WINGS_SPREAD = pose(sym('wing', { ra: [0, 0, 6] }), sym('hand', { ra: [0, 0, 4] }));
const WINGS_FLARE = pose(sym('wing', { ra: [-8, -12, 32] }), sym('hand', { ra: [0, 6, -8] }));
const WINGS_BACK = pose(sym('wing', { ra: [-10, 58, 14] }), sym('hand', { ra: [0, 30, 0] }));
const WINGS_WRAP = pose(sym('wing', { ra: [-20, -70, -10] }), sym('hand', { ra: [0, -60, 0] }));
const WINGS_HALF = pose(sym('wing', { r: [10, -25, -25] }), sym('hand', { r: [0, -15, 0] }));

const LEGS_TUCKED = pose(sym('arm', { r: [45, 0, 0] }), sym('forearm', { r: [-50, 0, 0] }), sym('thigh', { r: [45, 0, 0] }), sym('shin', { r: [30, 0, 0] }), sym('foot', { r: [20, 0, 0] }));
const LEGS_DANGLE = pose(sym('arm', { r: [20, 0, 0] }), sym('forearm', { r: [-15, 0, 0] }), sym('thigh', { r: [25, 0, 0] }), sym('shin', { r: [10, 0, 0] }));
const TAIL_STREAM = { tail1: { r: [8, 0, 0] }, tail2: { r: [7, 0, 0] }, tail3: { r: [6, 0, 0] }, tail4: { r: [4, 0, 0] }, tail5: { r: [2, 0, 0] } };
const tailCurl = (deg, lift = 0) => ({ tail1: { r: [lift, deg * 0.6, 0] }, tail2: { r: [lift * 0.5, deg, 0] }, tail3: { r: [0, deg, 0] }, tail4: { r: [0, deg, 0] }, tail5: { r: [0, deg, 0] }, tail6: { r: [0, deg * 0.8, 0] } });

const REST = {};
const SLEEP = pose(
	{ base: { p: [0, -11, 0] } },
	sym('arm', { r: [-62, 12, 0] }), sym('forearm', { r: [62, 0, 0] }), sym('hand_f', { r: [0, 0, 0] }),
	sym('thigh', { r: [-58, 0, 0] }), sym('shin', { r: [100, 0, 0] }), sym('foot', { r: [-40, 0, 0] }),
	{ neck1: { r: [44, 26, 0] }, neck2: { r: [18, 22, 0] }, head: { r: [-38, 10, 0] } },
	tailCurl(-14, 18),
	sym('wing', { r: [8, 4, -8] }),
);

// common head/neck poses
const ROAR_UP = { neck1: { r: [-22, 0, 0] }, neck2: { r: [-10, 0, 0] }, head: { r: [-28, 0, 0] }, jaw: { r: [48, 0, 0] } };
const ROAR_HIGH = { neck1: { r: [-4, 0, 0] }, neck2: { r: [-4, 0, 0] }, head: { r: [-8, 0, 0] }, jaw: { r: [48, 0, 0] } };
const ROAR_FWD = { neck1: { r: [12, 0, 0] }, neck2: { r: [5, 0, 0] }, head: { r: [-12, 0, 0] }, jaw: { r: [48, 0, 0] } };
const INHALE = { neck1: { r: [-15, 0, 0] }, neck2: { r: [-6, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [8, 0, 0] }, chest: { s: [1.05, 1.07, 1.03] } };
const REAR = pose({ body: { r: [-28, 0, 0] }, chest: { r: [-6, 0, 0] }, neck1: { r: [18, 0, 0] }, head: { r: [8, 0, 0] } }, sym('thigh', { r: [28, 0, 0] }), sym('arm', { r: [-50, 0, 0] }), sym('forearm', { r: [45, 0, 0] }), { tail1: { r: [22, 0, 0] } });
const SLAM = pose({ body: { r: [4, 0, 0] }, chest: { r: [6, 0, 0] } }, sym('thigh', { r: [-4, 0, 0] }), sym('arm', { r: [-14, 0, 0] }), sym('forearm', { r: [8, 0, 0] }),
	{ neck1: { r: [22, 0, 0] }, neck2: { r: [4, 0, 0] }, head: { r: [-12, 0, 0] }, jaw: { r: [14, 0, 0] } });
const CROUCH = pose({ base: { p: [0, -4, 0] }, body: { r: [4, 0, 0] } }, sym('thigh', { r: [-22, 0, 0] }), sym('shin', { r: [38, 0, 0] }), sym('foot', { r: [-16, 0, 0] }),
	sym('arm', { r: [18, 0, 0] }), sym('forearm', { r: [-30, 0, 0] }), sym('hand_f', { r: [12, 0, 0] }), { neck1: { r: [14, 0, 0] }, head: { r: [-10, 0, 0] } });

/** Wing beats between t0 and t1 on top of a held pose; starts with an upstroke. */
function flaps(base, t0, t1, period) {
	const out = [];
	let up = true;
	for (let t = t0; t <= t1 + 1e-6; t += period / 2) {
		out.push([Math.round(t * 1000) / 1000, pose(base, up ? WINGS_UP : WINGS_DOWN)]);
		up = !up;
	}
	return out;
}

function animations(m) {
	const A = {};
	const a = (name, length, loop, keys, interp) => { A[name] = anim(m, length, loop, keys, interp); };

	a('sleep', 6, true, [[0, SLEEP], [6, SLEEP]]);
	a('fly', 1.2, true, [[0, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_UP)], [0.6, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_DOWN)], [1.2, pose(LEGS_TUCKED, TAIL_STREAM, WINGS_UP)]]);

	// opening roar: wakes up (server roars at 0.9 s)
	a('wake', 3.0, false, [
		[0, SLEEP],
		[0.55, pose({ base: { p: [0, -4, 0] } }, sym('arm', { r: [-20, 0, 0] }), sym('forearm', { r: [20, 0, 0] }), sym('thigh', { r: [-20, 0, 0] }), sym('shin', { r: [35, 0, 0] }), sym('foot', { r: [-15, 0, 0] }), { neck1: { r: [10, 10, 0] }, head: { r: [-5, 0, 0] } })],
		[0.85, pose({ body: { r: [-18, 0, 0] } }, sym('thigh', { r: [18, 0, 0] }), sym('arm', { r: [-30, 0, 0] }), sym('forearm', { r: [25, 0, 0] }), ROAR_HIGH, WINGS_FLARE, { tail1: { r: [14, 0, 0] } })],
		[1.6, pose({ body: { r: [-16, 0, 0] } }, sym('thigh', { r: [16, 0, 0] }), sym('arm', { r: [-28, 0, 0] }), sym('forearm', { r: [22, 0, 0] }), ROAR_HIGH, { head: { r: [-6, 8, 0] }, jaw: { r: [44, 0, 0] } }, WINGS_FLARE, { tail1: { r: [12, 0, 0] } })],
		[2.2, pose({ neck1: { r: [8, 0, 0] }, head: { r: [-6, 0, 0] }, jaw: { r: [12, 0, 0] } }, WINGS_HALF)],
		[3.0, REST],
	]);

	const WIND = pose({ neck1: { r: [-16, 0, 0] }, neck2: { r: [-10, 0, 0] }, head: { r: [12, 0, 0] }, jaw: { r: [6, 0, 0] }, chest: { r: [-5, 0, 0] }, body: { p: [0, 0, 1.5] } });
	const OPEN = pose({ neck1: { r: [40, 0, 0] }, neck2: { r: [12, 0, 0] }, head: { r: [-30, 0, 0] }, jaw: { r: [50, 0, 0] }, chest: { r: [12, 0, 0] }, body: { p: [0, -1, -4] } }, sym('arm', { r: [-10, 0, 0] }));
	const SNAP = pose({ neck1: { r: [46, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [-26, 0, 0] }, jaw: { r: [0, 0, 0] }, chest: { r: [14, 0, 0] }, body: { p: [0, -2, -6] } }, sym('arm', { r: [-12, 0, 0] }));
	const AFTER = pose({ neck1: { r: [14, 0, 0] }, neck2: { r: [4, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [10, 0, 0] }, chest: { r: [4, 0, 0] } });
	// bite lands at 0.75 s; the double bite at 0.75 s and 1.75 s
	a('bite', 1.7, false, [[0, REST], [0.35, WIND], [0.55, OPEN, 'l'], [0.75, SNAP, 'l'], [1.1, AFTER], [1.7, REST]]);
	a('bite2', 2.7, false, [[0, REST], [0.35, WIND], [0.55, OPEN, 'l'], [0.75, SNAP, 'l'], [1.0, pose(WIND, { neck1: { r: [-10, 14, 0] } })], [1.3, WIND],
		[1.55, OPEN, 'l'], [1.75, SNAP, 'l'], [2.1, AFTER], [2.7, REST]]);

	// tail sweep: coils, then the body spins 300 degrees (0.8 - 1.3 s) with the tail held out
	const COIL = pose({ base: { p: [0, -2, 0] }, body: { r: [0, -22, 0] }, neck1: { r: [0, 28, 0] }, head: { r: [0, 12, 0] }, jaw: { r: [12, 0, 0] } }, tailCurl(-16, 6), WINGS_HALF);
	const WHIP = pose({ base: { p: [0, -2, 0] }, body: { r: [0, 12, 0] }, neck1: { r: [6, -14, 0] }, jaw: { r: [20, 0, 0] } }, tailCurl(9, 14), sym('wing', { r: [6, -40, -45] }));
	a('tail', 2.3, false, [[0, REST], [0.6, COIL], [0.8, WHIP, 'l'], [1.3, WHIP], [1.6, pose(tailCurl(-8, 4), { jaw: { r: [8, 0, 0] } })], [2.3, REST]]);

	// rearing stomp: slam at 1.1 s
	a('stomp', 2.1, false, [[0, REST], [0.5, pose(REAR, { neck1: { r: [-8, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [26, 0, 0] } })],
		[0.9, pose(REAR, { body: { r: [-8, 0, 0] } }, sym('thigh', { r: [8, 0, 0] }), { neck1: { r: [-12, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [36, 0, 0] } }, WINGS_FLARE)],
		[1.1, pose(SLAM, sym('wing', { r: [-5, -30, -60] })), 'l'], [1.45, pose(SLAM, { jaw: { r: [24, 0, 0] } })], [2.1, REST]]);

	// frost breath: charge until 1.1 s, breathes until 2.9 s
	const FIRE = { neck1: { r: [20, 0, 0] }, neck2: { r: [5, 0, 0] }, head: { r: [-14, 0, 0] }, jaw: { r: [40, 0, 0] }, body: { p: [0, 0, -1] } };
	a('breath', 3.6, false, [[0, REST], [0.9, pose(INHALE, { neck1: { r: [-8, 0, 0] }, body: { p: [0, 0, 2] } }, WINGS_HALF)],
		[1.1, pose(FIRE), 'l'], [2.0, pose(FIRE, { jaw: { r: [3, 0, 0] } })], [2.9, pose(FIRE)], [3.2, pose({ neck1: { r: [8, 0, 0] }, jaw: { r: [6, 0, 0] } })], [3.6, REST]]);

	// ice spikes: claws slammed down at 0.8 s, glares while the spikes run (until 2.1 s)
	a('spikes', 2.6, false, [[0, REST], [0.55, pose(REAR, { body: { r: [8, 0, 0] } }, sym('thigh', { r: [-8, 0, 0] }), { head: { r: [-8, 0, 0] }, jaw: { r: [30, 0, 0] } })],
		[0.8, pose(SLAM, sym('arm', { r: [-12, 0, 0] }), sym('forearm', { r: [12, 0, 0] }), { neck1: { r: [6, 0, 0] } }), 'l'],
		[1.6, pose(SLAM, { jaw: { r: [8, 0, 0] } }, sym('arm', { r: [-12, 0, 0] }), sym('forearm', { r: [12, 0, 0] }))], [2.1, pose(SLAM, { jaw: { r: [4, 0, 0] } })], [2.6, REST]]);

	// leap: crouch, launch at 0.7 s, two wing beats, lands at 1.75 s
	const AIR = pose(LEGS_TUCKED, TAIL_STREAM, { body: { r: [-6, 0, 0] } });
	a('leap', 3.1, false, [[0, REST], [0.6, pose(CROUCH, WINGS_UP)], [0.75, pose({ body: { r: [-12, 0, 0] } }, sym('thigh', { r: [30, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('arm', { r: [-40, 0, 0] }), WINGS_DOWN), 'l'],
		[1.05, pose(AIR, WINGS_UP)], [1.35, pose(AIR, WINGS_DOWN)], [1.6, pose({ body: { r: [-14, 0, 0] } }, sym('arm', { r: [-30, 0, 0] }), sym('thigh', { r: [-8, 0, 0] }), WINGS_UP)],
		[1.75, pose(CROUCH, { jaw: { r: [22, 0, 0] } }, sym('wing', { r: [5, -30, -55] })), 'l'], [2.2, pose({ base: { p: [0, -1, 0] }, jaw: { r: [30, 0, 0] } }, WINGS_HALF)], [3.1, REST]]);

	// frost roar: shoves everyone close away at 0.6 s
	a('roar', 2.0, false, [[0, REST], [0.45, pose(INHALE, { body: { p: [0, 0, 1] } })], [0.6, pose(ROAR_FWD, WINGS_FLARE, { body: { p: [0, 0, -1.5] } }), 'l'],
		[1.3, pose(ROAR_FWD, { head: { r: [-10, 7, 0] }, jaw: { r: [44, 0, 0] } }, WINGS_FLARE)], [1.6, pose({ jaw: { r: [26, 0, 0] } }, WINGS_HALF)], [2.0, REST]]);

	// phase change, the long winter (1.7.0, 13.5 s; server timings in Glacius: RISE 30, SHRIEK 32, WRAP 46, SEALED 96,
	// STILL 186, SHATTER 200, DIVE_AT 236, CRASH 246, ticks): rises (0 - 1.5 s), shrieks at the sky (1.6 s), folds
	// herself into her wings (2.3 s) and hangs curled up in the growing cocoon, breathing slowly, perfectly still in the
	// silence (9.3 s); bursts out wings flung wide (10.0 s), roars (10.4 s), dives (11.8 s), crashes (12.3 s), roars (12.8 s)
	const HOVER = pose(LEGS_DANGLE, { body: { r: [-10, 0, 0] }, neck1: { r: [6, 0, 0] }, head: { r: [-6, 0, 0] }, tail1: { r: [-6, 0, 0] } });
	const SKY = pose(HOVER, ROAR_UP, { head: { r: [-36, 0, 0] }, jaw: { r: [52, 0, 0] } });
	const COCOON = pose(LEGS_TUCKED, { body: { r: [12, 0, 0] }, neck1: { r: [40, 0, 0] }, neck2: { r: [16, 0, 0] }, head: { r: [18, 0, 0] }, jaw: { r: [0, 0, 0] } },
		WINGS_WRAP, tailCurl(18, -12), sym('arm', { r: [30, 0, 0] }), sym('forearm', { r: [-40, 0, 0] }));
	const BURST = pose(LEGS_DANGLE, { body: { r: [-22, 0, 0] }, tail1: { r: [-10, 0, 0] } }, ROAR_UP, { head: { r: [-34, 0, 0] }, jaw: { r: [54, 0, 0] } },
		sym('wing', { ra: [-14, -16, 40] }), sym('hand', { ra: [0, 10, -6] }), sym('arm', { r: [-40, 0, 0] }), sym('forearm', { r: [30, 0, 0] }));
	a('phase', 13.5, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)],
		...flaps(HOVER, 0.55, 1.15, 0.6),
		[1.45, pose(SKY, WINGS_FLARE, { jaw: { r: [-30, 0, 0] } })], [1.6, pose(SKY, WINGS_FLARE), 'l'], [2.1, pose(SKY, WINGS_FLARE, { jaw: { r: [-6, 0, 0] } })],
		[2.3, pose(HOVER, WINGS_UP, { neck1: { r: [20, 0, 0] } })], [2.9, COCOON],
		[4.8, pose(COCOON, { chest: { s: [1.03, 1.04, 1.02] } })], [6.4, COCOON], [8.0, pose(COCOON, { chest: { s: [1.03, 1.04, 1.02] } })],
		[9.3, pose(COCOON, sym('wing', { r: [-2, -4, 0] }))], [9.9, pose(COCOON, sym('wing', { r: [-4, -8, 0] }), { body: { r: [16, 0, 0] } })],
		[10.05, BURST, 'l'], [10.4, pose(BURST, { jaw: { r: [50, 0, 0] } }), 'l'], [10.9, pose(SKY, WINGS_FLARE, { jaw: { r: [-10, 0, 0] } })],
		...flaps(pose(HOVER, { jaw: { r: [16, 0, 0] } }), 11.1, 11.6, 0.5),
		[11.8, pose(WINGS_BACK, sym('arm', { r: [-50, 0, 0] }), sym('thigh', { r: [-20, 0, 0] }), { body: { r: [26, 0, 0] }, neck1: { r: [18, 0, 0] }, head: { r: [-24, 0, 0] }, jaw: { r: [30, 0, 0] } }, TAIL_STREAM)],
		[12.2, pose(WINGS_BACK, sym('arm', { r: [-55, 0, 0] }), sym('thigh', { r: [-25, 0, 0] }), { body: { r: [28, 0, 0] }, neck1: { r: [20, 0, 0] }, head: { r: [-24, 0, 0] }, jaw: { r: [36, 0, 0] } }, TAIL_STREAM)],
		[12.3, pose(CROUCH, { base: { p: [0, -6, 0] }, jaw: { r: [20, 0, 0] } }, sym('wing', { r: [5, -35, -60] })), 'l'],
		[12.8, pose({ body: { r: [-18, 0, 0] } }, sym('thigh', { r: [18, 0, 0] }), sym('arm', { r: [-28, 0, 0] }), sym('forearm', { r: [24, 0, 0] }), ROAR_UP, WINGS_FLARE, { tail1: { r: [14, 0, 0] } }), 'l'],
		[13.2, pose({ body: { r: [-14, 0, 0] } }, sym('thigh', { r: [14, 0, 0] }), ROAR_UP, { jaw: { r: [40, 0, 0] } }, WINGS_FLARE)],
		[13.5, REST],
	]);

	// gliding breath pass: takes off (0.3 - 1.0 s), glides breathing (1.3 - 3.0 s), lands at 4.0 s
	const GLIDE = pose(LEGS_TUCKED, TAIL_STREAM, WINGS_SPREAD, { body: { r: [8, 0, 0] }, neck1: { r: [20, 0, 0] }, neck2: { r: [5, 0, 0] }, head: { r: [-10, 0, 0] } });
	a('glide', 4.8, false, [
		[0, REST], [0.25, pose(CROUCH, WINGS_UP)], ...flaps(pose(LEGS_TUCKED, TAIL_STREAM), 0.45, 0.95, 0.5),
		[1.15, pose(GLIDE, { jaw: { r: [10, 0, 0] } })], [1.35, pose(GLIDE, { jaw: { r: [40, 0, 0] } })], [2.2, pose(GLIDE, { jaw: { r: [42, 0, 0] } }, sym('wing', { r: [0, 0, 5] }))],
		[3.0, pose(GLIDE, { jaw: { r: [38, 0, 0] } })], [3.2, pose(LEGS_DANGLE, WINGS_UP)], [3.45, pose(LEGS_DANGLE, WINGS_DOWN)], [3.7, pose(LEGS_DANGLE, WINGS_UP)],
		[3.9, pose(sym('arm', { r: [-25, 0, 0] }), sym('thigh', { r: [-10, 0, 0] }), WINGS_FLARE)], [4.0, pose(CROUCH, WINGS_HALF), 'l'], [4.8, REST]]);

	// frost nova: curls up in its wings (until 2.8 s), bursts at 2.9 s
	const CURL = pose({ base: { p: [0, -3, 0] }, body: { r: [5, 0, 0] }, neck1: { r: [32, 0, 0] }, neck2: { r: [12, 0, 0] }, head: { r: [10, 0, 0] } }, WINGS_WRAP, tailCurl(12, 0),
		sym('arm', { r: [10, 0, 0] }), sym('forearm', { r: [-16, 0, 0] }));
	a('nova', 5.0, false, [[0, REST], [1.0, CURL], [2.0, pose(CURL, sym('wing', { r: [-4, -6, 0] }))], [2.6, pose(CURL, sym('wing', { r: [-6, -10, 0] }), { base: { p: [0, -1, 0] } })],
		[2.85, pose({ base: { p: [0, 1, 0] }, body: { r: [-20, 0, 0] } }, sym('thigh', { r: [20, 0, 0] }), sym('arm', { r: [-30, 0, 0] }), ROAR_UP, { head: { r: [-32, 0, 0] }, jaw: { r: [52, 0, 0] } },
			sym('wing', { ra: [0, -20, 38] }), sym('hand', { ra: [0, 0, -10] })), 'l'],
		[3.6, pose({ body: { r: [-16, 0, 0] } }, sym('thigh', { r: [16, 0, 0] }), sym('arm', { r: [-24, 0, 0] }), ROAR_UP, { jaw: { r: [42, 0, 0] } }, WINGS_FLARE)],
		[4.2, pose({ jaw: { r: [22, 0, 0] } }, WINGS_HALF)], [5.0, REST]]);

	// hail: rears and roars at the sky (0.3 s), sways its head while the icicles fall
	const HAIL = pose({ body: { r: [-14, 0, 0] } }, sym('thigh', { r: [14, 0, 0] }), sym('arm', { r: [-20, 0, 0] }), sym('forearm', { r: [18, 0, 0] }), ROAR_UP,
		{ head: { r: [-32, 0, 0] }, jaw: { r: [50, 0, 0] }, tail1: { r: [12, 0, 0] } }, sym('wing', { ra: [0, -14, 44] }), sym('hand', { ra: [0, 0, -14] }));
	a('hail', 4.5, false, [[0, REST], [0.25, HAIL, 'l'], [1.0, HAIL], [1.8, pose(HAIL, { neck1: { r: [0, 16, 0] }, jaw: { r: [-8, 0, 0] } })],
		[2.6, pose(HAIL, { neck1: { r: [0, -16, 0] }, jaw: { r: [-4, 0, 0] } })], [3.4, pose(HAIL, { neck1: { r: [0, 8, 0] }, jaw: { r: [-14, 0, 0] } })], [3.8, pose(HAIL, { jaw: { r: [-24, 0, 0] } })], [4.5, REST]]);

	// ---- air attacks (1.1.0) ----
	const LAUNCH = pose({ body: { r: [-12, 0, 0] } }, sym('thigh', { r: [30, 0, 0] }), sym('shin', { r: [-10, 0, 0] }), sym('arm', { r: [-40, 0, 0] }), WINGS_DOWN);
	const CLIMB = pose(LEGS_DANGLE, TAIL_STREAM, { body: { r: [-16, 0, 0] }, neck1: { r: [-6, 0, 0] } });
	const LAND = pose(CROUCH, { jaw: { r: [16, 0, 0] } }, sym('wing', { r: [5, -30, -55] }));

	// sky dive: launch at 0.4 s, climbs, roars (1.5 s), watches its mark (1.6 - 2.6 s), dives (2.6 s),
	// smashes down at 3.0 s, stuck in the ice until 4.8 s
	const WATCH = pose(LEGS_DANGLE, { body: { r: [-4, 0, 0] }, neck1: { r: [26, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [4, 0, 0] }, jaw: { r: [10, 0, 0] }, tail1: { r: [-8, 0, 0] } });
	const DIVE = pose(WINGS_BACK, TAIL_STREAM, { base: { r: [42, 0, 0] }, neck1: { r: [6, 0, 0] }, head: { r: [-20, 0, 0] }, jaw: { r: [30, 0, 0] } },
		sym('arm', { r: [-62, 0, 0] }), sym('forearm', { r: [30, 0, 0] }), sym('thigh', { r: [-30, 0, 0] }));
	const STUCK = pose(CROUCH, { base: { p: [0, -6, 0] }, neck1: { r: [40, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [8, 0, 0] }, jaw: { r: [18, 0, 0] } },
		sym('wing', { r: [10, -20, -40] }), sym('hand', { r: [0, -10, 0] }));
	a('dive', 5.5, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)], [0.4, LAUNCH, 'l'],
		...flaps(CLIMB, 0.55, 1.35, 0.4),
		[1.5, pose(HOVER, ROAR_UP, { head: { r: [-30, 0, 0] }, jaw: { r: [52, 0, 0] } }, WINGS_FLARE)],
		...flaps(WATCH, 1.75, 2.45, 0.35),
		[2.6, pose(DIVE, { base: { r: [-30, 0, 0] } }), 'l'], [2.8, DIVE], [2.95, pose(DIVE, sym('arm', { r: [-20, 0, 0] }), sym('thigh', { r: [-20, 0, 0] }))],
		[3.0, pose(CROUCH, { base: { p: [0, -7, 0] }, neck1: { r: [30, 0, 0] }, head: { r: [-10, 0, 0] }, jaw: { r: [28, 0, 0] } }, sym('wing', { r: [5, -35, -60] })), 'l'],
		[3.25, STUCK], [4.0, pose(STUCK, { neck1: { r: [-4, 0, 0] }, jaw: { r: [12, 0, 0] } })],
		[4.5, pose(STUCK, { neck1: { r: [-10, 14, 0] }, head: { r: [0, 12, 0] } })], [4.8, pose(STUCK, { neck1: { r: [-14, -12, 0] }, head: { r: [0, -10, 0] } })],
		[5.15, pose(WINGS_HALF, { neck1: { r: [8, 0, 0] } })], [5.5, REST],
	]);

	// frost volley: launch at 0.4 s, hovers, spits frost bolts at 1.6, 2.4, 3.2 s, sinks (4.2 s), lands at 5.0 s
	const HOVER2 = pose(LEGS_DANGLE, { body: { r: [-12, 0, 0] }, tail1: { r: [-6, 0, 0] } });
	const spit = s => [
		[s - 0.35, pose(HOVER2, WINGS_UP, { neck1: { r: [-22, 0, 0] }, neck2: { r: [-10, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [14, 0, 0] }, chest: { s: [1.04, 1.06, 1.02] } })],
		[s, pose(HOVER2, WINGS_DOWN, { neck1: { r: [22, 0, 0] }, neck2: { r: [8, 0, 0] }, head: { r: [-12, 0, 0] }, jaw: { r: [48, 0, 0] } }), 'l'],
		[s + 0.2, pose(HOVER2, { neck1: { r: [10, 0, 0] }, jaw: { r: [26, 0, 0] } }, sym('wing', { ra: [0, 0, 10] }), sym('hand', { ra: [0, 0, 0] }))],
	];
	a('volley', 5.4, false, [
		[0, REST], [0.3, pose(CROUCH, WINGS_UP)], [0.4, LAUNCH, 'l'],
		...flaps(CLIMB, 0.55, 1.15, 0.4),
		...spit(1.6), ...spit(2.4), ...spit(3.2),
		...flaps(HOVER2, 3.6, 4.2, 0.6),
		[4.4, pose(LEGS_DANGLE, WINGS_DOWN, sym('arm', { r: [-20, 0, 0] }))], [4.7, pose(LEGS_DANGLE, WINGS_UP)], [4.9, pose(sym('arm', { r: [-25, 0, 0] }), sym('thigh', { r: [-10, 0, 0] }), WINGS_FLARE)],
		[5.0, pose(CROUCH, WINGS_HALF), 'l'], [5.4, REST],
	]);

	// blizzard wings: rises a few blocks (0.3 s), three forward wing beats (gusts at 1.3, 2.0, 2.7 s), lands at 3.7 s
	const GUST = pose(LEGS_DANGLE, { body: { r: [-24, 0, 0] }, neck1: { r: [-4, 0, 0] }, head: { r: [6, 0, 0] }, jaw: { r: [22, 0, 0] }, tail1: { r: [-10, 0, 0] } });
	const GUST_UP = pose(sym('wing', { ra: [-6, -22, 62] }), sym('hand', { ra: [0, -6, -30] }));
	const GUST_DOWN = pose(sym('wing', { ra: [16, -36, -34] }), sym('hand', { ra: [0, -16, 22] }));
	const beat = s => [[s - 0.32, pose(GUST, GUST_UP)], [s, pose(GUST, GUST_DOWN, { body: { r: [8, 0, 0] }, jaw: { r: [16, 0, 0] } }), 'l'], [s + 0.18, pose(GUST, GUST_DOWN)]];
	a('gust', 4.2, false, [
		[0, REST], [0.25, pose(CROUCH, WINGS_UP)], [0.3, LAUNCH, 'l'],
		...flaps(CLIMB, 0.45, 0.85, 0.4),
		...beat(1.3), ...beat(2.0), ...beat(2.7),
		[3.1, pose(LEGS_DANGLE, WINGS_UP)], [3.4, pose(LEGS_DANGLE, WINGS_DOWN)], [3.6, pose(sym('arm', { r: [-25, 0, 0] }), sym('thigh', { r: [-10, 0, 0] }), WINGS_FLARE)],
		[3.7, LAND, 'l'], [4.2, REST],
	]);

	// ---- the frost tempest (1.7.0) ----
	// sweep: glides on spread wings breathing frost down ahead of her (the breath pose of the glide; mouth 6.5 / 1.8)
	a('soar', 2.4, true, [[0, pose(GLIDE, { jaw: { r: [38, 0, 0] } })], [1.2, pose(GLIDE, { jaw: { r: [42, 0, 0] }, body: { r: [2, 0, 4] } }, sym('wing', { r: [0, 0, 6] }))],
		[2.4, pose(GLIDE, { jaw: { r: [38, 0, 0] } })]]);
	// perch on a pillar top (7.5 s; server: LAND 26, ROAR_AT 32, INHALE 44, breath 54 - 112, bolts 118 / 126 / 134, LEAVE 142):
	// flies in, lands crouched with wings mantled (1.3 s), roars down (1.6 s), draws breath (2.2 s), breathes frost down
	// over the floor (2.7 - 5.6 s), watches and spits (5.9 / 6.3 / 6.7 s), pushes off (7.1 s)
	const PERCHED = pose(CROUCH, { neck1: { r: [26, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [-8, 0, 0] }, tail1: { r: [16, 0, 0] }, tail2: { r: [12, 0, 0] }, tail3: { r: [8, 0, 0] } },
		sym('wing', { ra: [-6, -14, 24] }), sym('hand', { ra: [0, 4, -4] }));
	const DOWN_BREATH = { neck1: { r: [0, 0, 0] }, neck2: { r: [0, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [42, 0, 0] } };
	const perchSpit = s => [[s - 0.15, pose(PERCHED, { neck1: { r: [-12, 0, 0] }, jaw: { r: [10, 0, 0] } })], [s, pose(PERCHED, { neck1: { r: [6, 0, 0] }, jaw: { r: [46, 0, 0] } }), 'l'],
		[s + 0.18, pose(PERCHED, { jaw: { r: [16, 0, 0] } })]];
	a('perch', 7.5, false, [
		[0, pose(LEGS_DANGLE, WINGS_UP)], ...flaps(pose(LEGS_DANGLE, { body: { r: [-10, 0, 0] } }), 0.2, 1.0, 0.4),
		[1.2, pose(sym('arm', { r: [-25, 0, 0] }), sym('thigh', { r: [-10, 0, 0] }), WINGS_FLARE)], [1.3, PERCHED, 'l'],
		[1.6, pose(PERCHED, ROAR_FWD, { neck1: { r: [-22, 0, 0] }, head: { r: [-8, 0, 0] } }), 'l'], [2.0, pose(PERCHED, { jaw: { r: [20, 0, 0] } })],
		[2.2, pose(PERCHED, INHALE)], [2.6, pose(PERCHED, INHALE, { neck1: { r: [-10, 0, 0] } })],
		[2.75, pose(PERCHED, DOWN_BREATH), 'l'], [4.2, pose(PERCHED, DOWN_BREATH, { jaw: { r: [38, 0, 0] } })], [5.6, pose(PERCHED, DOWN_BREATH)],
		[5.75, PERCHED], ...perchSpit(5.9), ...perchSpit(6.3), ...perchSpit(6.7),
		[7.0, pose(CROUCH, WINGS_UP)], [7.1, LAUNCH, 'l'], [7.3, pose(CLIMB, WINGS_DOWN)], [7.5, pose(CLIMB, WINGS_UP)],
	]);

	// death: a last roar, staggers, rolls onto its side
	a('death', 5.5, false, [
		[0, REST], [0.4, pose({ body: { r: [0, 0, 8] } }, ROAR_UP, { jaw: { r: [50, 0, 0] } }, WINGS_FLARE)],
		[1.2, pose({ body: { r: [0, 0, 10] } }, ROAR_UP, { jaw: { r: [40, 0, 0] } }, sym('wing', { ra: [0, 12, -12] }))],
		[2.0, pose({ base: { p: [0, -4, 0] }, body: { r: [0, 0, 14] } }, sym('thigh', { r: [-22, 0, 0] }), sym('shin', { r: [40, 0, 0] }), { arm_l: { r: [-20, 0, 0] }, neck1: { r: [22, 0, 0] }, jaw: { r: [20, 0, 0] } }, WINGS_HALF)],
		[3.2, pose({ base: { r: [0, 0, -72], p: [0, 2, 0] } }, sym('thigh', { r: [-15, 0, 0] }), sym('shin', { r: [30, 0, 0] }), { neck1: { r: [30, 0, 0] }, neck2: { r: [10, 0, 0] }, head: { r: [10, 0, 0] }, jaw: { r: [25, 0, 0] } }, WINGS_HALF, tailCurl(6, -10)), 'l'],
		[3.5, pose({ base: { r: [0, 0, -66], p: [0, 2, 0] } }, sym('thigh', { r: [-15, 0, 0] }), sym('shin', { r: [30, 0, 0] }), { neck1: { r: [34, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [14, 0, 0] }, jaw: { r: [28, 0, 0] } }, WINGS_HALF, tailCurl(6, -10))],
		[5.5, pose({ base: { r: [0, 0, -68], p: [0, 2, 0] } }, sym('thigh', { r: [-15, 0, 0] }), sym('shin', { r: [30, 0, 0] }), { neck1: { r: [36, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [16, 0, 0] }, jaw: { r: [30, 0, 0] } }, WINGS_HALF, tailCurl(6, -10))],
	]);
	return A;
}

// shared with the other dragons (same skeleton: base, body, chest, neck1/2, head, jaw, wing/hand, arm/forearm/hand_f, thigh/shin/foot, tail1-6)
const poses = { sym, WINGS_UP, WINGS_DOWN, WINGS_SPREAD, WINGS_FLARE, WINGS_BACK, WINGS_WRAP, WINGS_HALF, LEGS_TUCKED, LEGS_DANGLE, TAIL_STREAM, tailCurl,
	REST, SLEEP, ROAR_UP, ROAR_HIGH, ROAR_FWD, INHALE, REAR, SLAM, CROUCH, flaps, scales, faceUV, membrane };

module.exports = { name: 'glacius', geometry, materials, animations, SLEEP, poses };
