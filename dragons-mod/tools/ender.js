// The Ender Dragon Ascendant, Devourer of Stars (1.17.0): geometry, materials and animations.
// Look: the Ender Dragon reborn as a thing of the void: near-black obsidian scales with faint violet nebula drifting
// through them and specks of starlight, cracks of violet light (blazing in phase 2), a crown of black horns tipped
// with violet fire, obsidian shards down the spine and on the shoulders, and wings like windows into deep space:
// nebulae and stars on black. Glowing violet-white eyes and maw.
// Built on Mythrax's skeleton (the same bones and joints as all the dragons, so the shared moves reuse their
// animations and the mouth is where the server's breath leaves), drawn 1.15 times his size.
'use strict';
const { anim, pose, hash3, mix, smooth } = require('./model');
const glacius = require('./glacius');
const vorgrath = require('./vorgrath');
const mythrax = require('./mythrax');
const { sym, WINGS_UP, WINGS_DOWN, WINGS_FLARE, WINGS_WRAP, WINGS_HALF, LEGS_DANGLE, tailCurl, REST, ROAR_UP, ROAR_FWD, CROUCH, flaps, scales, faceUV } = glacius.poses;

// ---- geometry ------------------------------------------------------------------------------------------

const SIDES = [['l', -1], ['r', 1]];
const mx = (s, from, size) => s < 0 ? from : [-(from[0] + size[0]), from[1], from[2]];
const mp = (s, p) => s < 0 ? p : [-p[0], p[1], p[2]];
const mr = (s, r) => s < 0 ? r : [r[0], -r[1], -r[2]];

function geometry() {
	const m = mythrax.geometry();
	const box = (bone, from, size, mat, o) => m.box(bone, from, size, mat, o);
	const sbox = (s, bone, from, size, mat, o) => m.box(bone, mx(s, from, size), size, mat, o);
	// a crown: two pairs of horns rising back from the brow, a short spike between them
	for (const [k, s] of SIDES) {
		m.bone('crown_' + k, 'head', mp(s, [-2.5, 32, -44]), mr(s, [48, -8, 0]));
		sbox(s, 'crown_' + k, [-3.5, 31, -45], [2, 2, 9], 'horn');
		sbox(s, 'crown_' + k, [-3, 31.5, -36.5], [1, 1, 4], 'horn');
		m.bone('crown2_' + k, 'head', mp(s, [-5, 31, -42]), mr(s, [32, -34, 0]));
		sbox(s, 'crown2_' + k, [-6, 30.5, -43], [2, 2, 7], 'horn');
		// obsidian shards jutting from the shoulders, leaning out
		m.bone('spike_' + k, 'chest', mp(s, [-8.5, 31, -13]), mr(s, [-18, 0, -34]));
		sbox(s, 'spike_' + k, [-9.5, 30, -14], [2, 7, 2], 'spike');
		sbox(s, 'spike_' + k, [-9, 37, -13.5], [1, 3, 1], 'spike');
		m.bone('spike2_' + k, 'chest', mp(s, [-7, 31, -6]), mr(s, [-30, 0, -22]));
		sbox(s, 'spike2_' + k, [-8, 30, -7], [2, 5, 2], 'spike');
	}
	box('head', [-1, 32, -48], [2, 3, 3], 'horn');
	return m;
}

// ---- materials -------------------------------------------------------------------------------------------

const HIDE_TOP = [50, 40, 70], HIDE_MID = [30, 24, 46], HIDE_LOW = [18, 14, 28], HIDE_DARK = [10, 8, 16];
const NEB_A = [86, 36, 140], NEB_B = [34, 52, 132], NEB_C = [150, 56, 168];
const PLATE = [60, 52, 78], PLATE_DARK = [32, 27, 46];
const CRACK = [196, 132, 255], CRACK_HOT = [250, 236, 255], GLOW_CRACK = [52, 20, 84], GLOW_CRACK2 = [214, 150, 255];
const STAR = [255, 244, 255], GLOW_STAR = [190, 150, 255];
const OBS = [22, 16, 32], OBS_HI = [58, 44, 84], OBS_EDGE = [190, 130, 255], GLOW_OBS = [110, 60, 180], GLOW_OBS2 = [220, 170, 255];
const EYE = [236, 184, 255], EYE_CORE = [255, 250, 255], PUPIL = [40, 10, 60], GLOW_EYE = [224, 150, 255];
const MAW = [40, 22, 56], TONGUE = [70, 30, 80], GLOW_MAW = [110, 50, 170], GLOW_MAW2 = [220, 160, 255];
const BONE = [222, 214, 236], CLAW = [46, 38, 60];

/** Smooth value noise. */
function vnoise(x, y, seed) {
	const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
	const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
	const v = (a, b) => hash3(a, b, seed, 91);
	const top = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, bot = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
	return top + (bot - top) * sy;
}
const fbm = (x, y, seed) => vnoise(x, y, seed) * 0.55 + vnoise(x * 2.1, y * 2.1, seed + 1) * 0.3 + vnoise(x * 4.3, y * 4.3, seed + 2) * 0.15;

/** Nebula colour for a point: drifting patches of violet, blue and magenta; 0 - 1 strength. */
function nebula(u, v, seed) {
	const n = fbm(u * 0.18, v * 0.18, seed), m = fbm(u * 0.11 + 7, v * 0.11 - 3, seed + 9);
	const k = smooth(0.45, 0.8, n);
	return { c: mix(mix(NEB_B, NEB_A, smooth(0.3, 0.7, m)), NEB_C, smooth(0.62, 0.9, n * m * 1.6)), k };
}

/** Cracks of violet light: a few wandering lines per face. 0 = none, 1 = the hot centre. */
function crack(ctx, density = 1) {
	const [u, v] = faceUV(ctx);
	const salt = ctx.dir.length * 11 + Math.round(ctx.cube.from[1] * 3 + ctx.cube.from[2]);
	const L = 8;
	const lane = Math.floor(v / L);
	if (hash3(lane, 5, salt, 61) > 0.3 * density) return 0;
	const run = Math.floor((u + lane * 7) / 16);
	if (hash3(run, lane, salt, 62) > 0.6) return 0;
	const mid = lane * L + L / 2 + (vnoise(u * 0.35, lane * 3, salt) - 0.5) * L * 0.7;
	const d = Math.abs(v - mid);
	const w = 0.22 + 0.12 * vnoise(u * 0.6, lane, salt + 4);
	return d < w ? 1 - d / w : 0;
}

/** Hide: obsidian scales, nebula drifting through them, a few stars; cracks of light (faint in phase 1, blazing in phase 2). */
function voidSkin(ctx, base, crackDensity = 1, starRate = 0.012) {
	const [u, v] = faceUV(ctx);
	const neb = nebula(u + ctx.dir.length * 13, v, 31);
	let c = mix(base, mix(base, neb.c, 0.55), neb.k * 0.7);
	if (hash3(ctx.px, ctx.py, 23, 7) < starRate * (0.5 + neb.k)) return { c: STAR, glow: GLOW_STAR.map(x => x * 0.7), glow2: GLOW_STAR };
	const k = crack(ctx, crackDensity);
	if (k > 0) return { c: mix(CRACK, CRACK_HOT, k * 0.6), glow: GLOW_CRACK.map(x => x * (0.5 + 0.5 * k)), glow2: mix(GLOW_CRACK2, [255, 240, 255], k * 0.5) };
	return { c };
}

function hide(ctx) {
	const [, y] = ctx.p;
	if (ctx.dir === 'down') return voidSkin(ctx, HIDE_DARK, 0.6, 0.006);
	let base = mix(HIDE_LOW, HIDE_TOP, smooth(12, 34, y));
	if (ctx.dir === 'up') base = HIDE_TOP;
	base = scales(ctx, base, 3);
	if (hash3(ctx.px >> 1, ctx.py >> 1, 17, 5) < 0.06) base = mix(base, [96, 80, 130], 0.35); // a violet sheen on some scales
	return voidSkin(ctx, base);
}

function leg(ctx) {
	const y = ctx.p[1];
	let c = scales(ctx, mix(HIDE_DARK, HIDE_MID, smooth(0, 16, y)), 6);
	if (ctx.dir === 'down') c = HIDE_DARK;
	return voidSkin(ctx, c, 1.1);
}

/** Chest: dark plates down the front and underside, a seam of light between some; hide elsewhere. */
function chest(ctx) {
	if (ctx.dir !== 'down' && ctx.dir !== 'north') return hide(ctx);
	const [u, v] = faceUV(ctx);
	const band = ((v % 3) + 3) % 3;
	let c = mix(PLATE_DARK, PLATE, smooth(0.2, 1.6, band));
	if (band < 0.3) {
		if (hash3(Math.floor(v / 3), 1, 4, 9) < 0.4) return { c: CRACK, glow: GLOW_CRACK, glow2: GLOW_CRACK2 };
		c = mix(c, HIDE_DARK, 0.6);
	}
	if (Math.abs(((u % 5) + 5) % 5 - 2.5) < 0.15) c = mix(c, PLATE_DARK, 0.6);
	return { c };
}

/** Obsidian shards (spine fins, shoulder spikes, the tail's fork): black glass, lighter facets, a glowing violet edge. */
function shard(edgeAt) {
	return ctx => {
		if (ctx.dir === 'up') return { c: OBS_EDGE, glow: GLOW_OBS, glow2: GLOW_OBS2 };
		if (ctx.dir === 'down') return { c: OBS };
		const edge = edgeAt(ctx);
		if (edge) return { c: mix(OBS_EDGE, [250, 236, 255], 0.3), glow: GLOW_OBS, glow2: GLOW_OBS2 };
		const facet = ctx.dir === 'west' || ctx.dir === 'north' ? 1.0 : 0.7;
		const c = mix(OBS_HI, OBS, smooth(0.1, 1.0, ctx.t)).map(x => x * facet);
		if (hash3(ctx.px, ctx.py, 41, 3) < 0.03) return { c: STAR, glow: GLOW_STAR.map(x => x * 0.5), glow2: GLOW_STAR };
		return { c };
	};
}
const fin = shard(ctx => ctx.dir === 'west' || ctx.dir === 'east' ? ctx.t < 0.2 : ctx.t < 0.25);
const spike = shard(ctx => ctx.t < 0.18 || ctx.s < 0.12 || ctx.s > 0.88);
const blade = shard(ctx => ctx.t < 0.16 || ctx.t > 0.84 || ctx.s > 0.86);

function skull(ctx) {
	const [, y, z] = ctx.p;
	if ((ctx.dir === 'west' || ctx.dir === 'east') && y >= 27.5 && y < 30.5 && z >= -45 && z < -40.5) {
		// narrow eyes of violet-white fire, swept back
		const ex = (z + 42.8) / 2.2, ey = (y - 29 + (z + 42.8) * 0.18) / 1.0;
		const r = ex * ex + ey * ey * 1.6;
		if (r < 1.0) {
			if (Math.abs(ex) < 0.12 && Math.abs(ey) < 0.7) return { c: PUPIL, glow: [60, 20, 90] };
			return { c: r < 0.35 ? EYE_CORE : EYE, glow: GLOW_EYE };
		}
	}
	return hide(ctx);
}

function snout(ctx) {
	const [x, y] = ctx.p;
	if (ctx.dir === 'down') return { c: MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	if (ctx.dir === 'north' && y >= 27 && y < 28.5 && Math.abs(Math.abs(x) - 2.2) < 0.8) return { c: CRACK, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	return hide(ctx);
}

function jaw(ctx) {
	if (ctx.dir === 'up') return { c: Math.abs(ctx.p[0]) < 1.6 ? TONGUE : MAW, glow: GLOW_MAW, glow2: GLOW_MAW2 };
	return hide(ctx);
}

function brow(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_TOP : HIDE_MID, 4);
	return voidSkin(ctx, mix(c, HIDE_DARK, 0.25), 1.3);
}

function teeth(hang) {
	return ctx => {
		if (ctx.dir === 'up' || ctx.dir === 'down') return { c: BONE, a: 0 };
		const [u] = faceUV(ctx);
		const along = ((u % 1.6) + 1.6) % 1.6 / 1.6;
		const tip = hang ? ctx.t : 1 - ctx.t;
		if (Math.abs(along - 0.5) > 0.5 * (1 - tip * 0.9)) return { c: BONE, a: 0 };
		return { c: mix(BONE, [255, 250, 255], tip) };
	};
}

/** Horns: black obsidian, ringed, burning violet toward the tip. */
function horn(ctx) {
	const [u, v] = faceUV(ctx);
	const along = ctx.dir === 'west' || ctx.dir === 'east' || ctx.dir === 'up' || ctx.dir === 'down' ? ctx.s : 0.5;
	const L = ctx.cube.size[2];
	const k = L >= 8 ? along * 0.55 : L >= 5 ? 0.55 + along * 0.3 : 0.85 + along * 0.15;
	let c = mix(OBS, [120, 70, 200], smooth(0.45, 1.0, k));
	const ringPos = ctx.dir === 'west' || ctx.dir === 'east' ? u : v;
	if (k < 0.7 && ((ringPos % 1.8) + 1.8) % 1.8 < 0.3) c = mix(c, OBS_HI, 0.6);
	if (ctx.dir === 'down') c = c.map(x => x * 0.8);
	return k > 0.78 ? { c: mix(c, [236, 200, 255], (k - 0.78) * 3), glow: GLOW_OBS2.map(x => x * (k - 0.6) * 2.2), glow2: [240, 200, 255] } : { c };
}

function wingbone(ctx) {
	const c = scales(ctx, ctx.dir === 'up' ? HIDE_MID : HIDE_LOW, 5);
	return voidSkin(ctx, c, 1.2);
}

/**
 * Wings like windows into deep space: black membranes with nebulae drifting across them and many stars (some bright
 * ones glowing), a dark ragged trailing edge, a violet rim of light along the bones.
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
		if (z > edge) return { c: OBS, a: 0 };
		const fromEdge = edge - z;
		if (fromEdge < 0.8 && hash3(Math.floor(ax * 2), Math.floor(z * 2), 4, 8) < 0.3) return { c: OBS, a: 0 };
		const neb = nebula(ax * 1.4, z * 1.4, inner ? 51 : 52);
		let c = mix([12, 8, 22], neb.c, neb.k * 0.85);
		// stars: many faint, some bright with a glow
		const h = hash3(ctx.px, ctx.py, inner ? 61 : 62, 5);
		if (h < 0.006) return { c: STAR, glow: GLOW_STAR, glow2: [240, 220, 255] };
		if (h < 0.03) c = mix(c, [200, 190, 240], 0.55);
		// a rim of violet light along the leading bone
		if (z < -6.2) return { c: mix(c, CRACK, 0.5), glow: GLOW_CRACK.map(x => x * 0.6), glow2: GLOW_CRACK2.map(x => x * 0.7) };
		if (fromEdge < 1.0) c = mix(c, [6, 4, 10], 0.6);
		// the nebula glows a little in phase 2
		return neb.k > 0.5 ? { c, glow2: neb.c.map(v2 => v2 * (neb.k - 0.5) * 1.2) } : { c };
	};
}

function claws(ctx) {
	const [x] = ctx.p;
	const f = ((Math.abs(x) - 0.5) % 2 + 2) % 2;
	if (f > 1.0) return { c: CLAW, a: 0 };
	return { c: mix(CLAW, [190, 150, 240], ctx.dir === 'north' ? 0.6 : 0.15), glow: ctx.dir === 'north' ? [60, 30, 90] : undefined };
}

const materials = {
	hide, leg, chest, fin, spike, blade, skull, snout, jaw, brow, horn, wingbone, claws,
	teeth_up: teeth(true), teeth_low: teeth(false),
	membrane_in: membrane(true), membrane_out: membrane(false),
};

// ---- animations ----------------------------------------------------------------------------------------------
// Most moves are timed like Mythrax's and reuse his (wake, bites, claw, tail, breath, strafe, dive, fly, soar, death,
// call); comets = his orbs, the tear slam = Glacius' stomp, the collapse = Vorgrath's channel-and-burst phase change
// (same timings on the server). Its own: the rift step and the eclipse hover. Server ticks / 20 = seconds.

function animations(m) {
	const M = mythrax.animations(m);
	const G = glacius.animations(m);
	const V = vorgrath.animations(m);
	const A = {};
	for (const k of ['sleep', 'wake', 'bite', 'bite2', 'claw', 'tail', 'breath', 'strafe', 'dive', 'fly', 'soar', 'death', 'call']) A[k] = M[k];
	A.comets = M.orbs; // spits at 1.6, 2.4, 3.2 s (server: 32, 48, 64), lands at 5.0 s
	A.stomp = G.stomp; // slams at 1.1 s (server: SLAM 22)
	A.phase = V.phase; // 12.5 s: rises, channels (2 - 7.5 s), the hush, bursts at 8.2 s, dives 10 s, crashes 10.8 s
	const a = (name, length, loop, keys, interp) => { A[name] = anim(m, length, loop, keys, interp); };

	// rift step (server: RIFT_TICKS 54): sinks into the tear wrapped in its wings (0 - 0.6 s, SINK 12), gone, then bursts
	// out of the second tear at 1.5 s (OUT 30) flared and roaring, lunges and snaps at 1.7 s (SNAP 34)
	const SINKING = pose(CROUCH, { base: { p: [0, -7, 0] }, neck1: { r: [36, 0, 0] }, neck2: { r: [12, 0, 0] }, head: { r: [-4, 0, 0] }, jaw: { r: [10, 0, 0] } }, WINGS_WRAP, tailCurl(-20, 6));
	const BURST = pose({ base: { p: [0, 2, 0] }, body: { r: [-14, 0, 0] } }, ROAR_FWD, { jaw: { r: [54, 0, 0] } }, WINGS_FLARE,
		sym('arm', { r: [-52, 0, 10] }), sym('forearm', { r: [20, 0, 0] }), sym('thigh', { r: [16, 0, 0] }));
	const LUNGE = pose({ body: { p: [0, -1, -4] }, chest: { r: [12, 0, 0] }, neck1: { r: [44, 0, 0] }, neck2: { r: [14, 0, 0] }, head: { r: [-28, 0, 0] }, jaw: { r: [50, 0, 0] } },
		sym('arm', { r: [-18, 0, 0] }), WINGS_HALF);
	const SNAP = pose(LUNGE, { jaw: { r: [0, 0, 0] }, neck1: { r: [50, 0, 0] } });
	a('rift', 2.7, false, [[0, REST], [0.2, pose(CROUCH, WINGS_HALF)], [0.55, SINKING], [0.6, SINKING], [1.45, BURST], [1.5, BURST, 'l'],
		[1.6, LUNGE, 'l'], [1.7, SNAP, 'l'], [2.0, pose({ neck1: { r: [14, 0, 0] }, jaw: { r: [12, 0, 0] } }, WINGS_HALF)], [2.7, REST]]);

	// eclipse (server: hold 100 ticks): hangs over the middle of the arena with slow, heavy beats, arms spread, roaring
	// down at the start, then watching the floor while the stars fall and the singularity drags at everyone
	const HANG = pose(LEGS_DANGLE, { body: { r: [-8, 0, 0] }, neck1: { r: [22, 0, 0] }, neck2: { r: [8, 0, 0] }, head: { r: [6, 0, 0] }, jaw: { r: [16, 0, 0] } },
		sym('arm', { r: [-34, 0, 22] }), { tail1: { r: [-10, 0, 0] }, tail2: { r: [-4, 0, 0] } });
	const ROARING = pose(HANG, ROAR_UP, { jaw: { r: [54, 0, 0] } });
	a('eclipse', 5.0, false, [[0, pose(ROARING, WINGS_FLARE)], [0.3, pose(ROARING, WINGS_DOWN)], [0.7, pose(ROARING, WINGS_UP)], ...flaps(HANG, 1.1, 5.0, 0.95)]);
	return A;
}

module.exports = { name: 'ender', geometry, materials, animations };
