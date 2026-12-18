// Generates the dragons' entity models, textures and animations (and other textures) into src/main/resources.
// Usage: node tools/make_assets.js [--preview]   (--preview also renders PNG previews into %TEMP%/dragons_preview)
'use strict';
const fs = require('fs');
const os = require('os');
const path = require('path');
const png = require('./png');
const { render, sheet, sample } = require('./model');

const ROOT = path.resolve(__dirname, '..');
const ASSETS = path.join(ROOT, 'src/main/resources/assets/dragons');
const PREVIEW = process.argv.includes('--preview') ? path.join(os.tmpdir(), 'dragons_preview') : null;
const ONLY = (process.argv.find(a => a.startsWith('--anim=')) || '').slice(7);

const write = (file, data) => { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, data); };
const json = (file, obj) => write(file, JSON.stringify(obj) + '\n');
const image = (file, img) => { fs.mkdirSync(path.dirname(file), { recursive: true }); png.write(file, img); };

const ONLY_DRAGON = (process.argv.find(a => a.startsWith('--dragon=')) || '').slice(9);
for (const dragon of [require('./glacius'), require('./vorgrath'), require('./mythrax')]) {
	if (ONLY_DRAGON && PREVIEW && dragon.name !== ONLY_DRAGON) continue;
	const m = dragon.geometry();
	const tex = m.pack();
	const { tex: t, glow, glow2 } = m.paint(dragon.materials);
	const anims = dragon.animations(m);
	image(path.join(ASSETS, `textures/entity/${dragon.name}/${dragon.name}.png`), t);
	image(path.join(ASSETS, `textures/entity/${dragon.name}/${dragon.name}_glow.png`), glow);
	image(path.join(ASSETS, `textures/entity/${dragon.name}/${dragon.name}_glow2.png`), glow2);
	json(path.join(ASSETS, `geo/${dragon.name}.json`), m.toJson());
	json(path.join(ASSETS, `anim/${dragon.name}.json`), anims);
	console.log(`${dragon.name}: ${m.bones.length} bones, ${m.bones.reduce((n, b) => n + b.cubes.length, 0)} cubes, texture ${tex.width}x${tex.height} (used ${tex.used}), ${Object.keys(anims).length} animations`);

	if (!PREVIEW) continue;
	fs.mkdirSync(PREVIEW, { recursive: true });
	const views = [
		{ yaw: 90, pitch: 0 }, { yaw: 0, pitch: 0 }, { yaw: 35, pitch: 20 }, { yaw: 180 + 35, pitch: 20 }, { yaw: 90, pitch: 89 }, { yaw: -145, pitch: -15 },
	].map(v => ({ ...v, size: 400, zoom: 2.2, center: [0, 22, 6] }));
	png.write(path.join(PREVIEW, `${dragon.name}_rest.png`), sheet(views.map(v => render(m, v)), 3));
	png.write(path.join(PREVIEW, `${dragon.name}_texture.png`), png.scale(t, 2));
	for (const [name, a] of Object.entries(anims)) {
		if (ONLY && !ONLY.split(',').includes(name)) continue;
		const n = a.loop ? 4 : 8, frames = [];
		for (let i = 0; i < n; i++) {
			const time = a.length * i / (a.loop ? n : n - 1);
			frames.push(render(m, { yaw: 70, pitch: 12, size: 400, zoom: 2.4, center: [0, 22, 2] }, sample(a, time)));
		}
		png.write(path.join(PREVIEW, `${dragon.name}_anim_${name}.png`), sheet(frames, 4));
	}
}

// ---- fog gate: golden mist, vertical wisps drifting up, low contrast so the per-block tile doesn't show; 16 frames looping
{
	const S = 32, F = 16, img = png.create(S, S * F);
	const hash3 = require('./model').hash3;
	const lattice = (px, py, seed) => { const g = []; for (let y = 0; y < py; y++) { g.push([]); for (let x = 0; x < px; x++) g[y].push(hash3(x, y, seed, 77)); } return g; };
	const noise = (g, x, y) => { // periodic value noise (period = lattice size in cells)
		const py = g.length, px = g[0].length;
		const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
		const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		const v = (a, b) => g[((b % py) + py) % py][((a % px) + px) % px];
		const top = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, bot = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
		return top + (bot - top) * sy;
	};
	const cols = lattice(16, 2, 11), fine = lattice(32, 4, 12), glint = lattice(32, 8, 14);
	const smooth = (a, b, v) => { const t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); };
	for (let f = 0; f < F; f++) for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
		const up = y + f * 2; // everything drifts up 2 px a frame: one loop = 32 px
		const w = noise(cols, x / 2, up / 16) * 0.55 + noise(fine, x, up / 8) * 0.45;
		const b = 0.3 + 0.45 * smooth(0.25, 0.8, w) + 0.25 * smooth(0.86, 0.97, noise(glint, x, up / 4));
		const o = ((f * S + y) * S + x) * 4;
		img.data[o] = 255;
		img.data[o + 1] = Math.round(188 + 52 * b);
		img.data[o + 2] = Math.round(62 + 150 * b * b * b);
		img.data[o + 3] = Math.round(96 + 104 * b);
	}
	image(path.join(ASSETS, 'textures/block/fog_gate.png'), img);
	write(path.join(ASSETS, 'textures/block/fog_gate.png.mcmeta'), JSON.stringify({ animation: { frametime: 2, interpolate: true } }) + '\n');
}

// ---- frost particles (tinted per particle in game, so the textures are near white) ------------------------
{
	const { hash3 } = require('./model');
	const sm = (a, b, v) => { const t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); };
	// value noise (not periodic) + fbm
	const vnoise = (x, y, seed) => {
		const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
		const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		const v = (a, b) => hash3(a, b, seed, 31);
		const top = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, bot = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
		return top + (bot - top) * sy;
	};
	const fbm = (x, y, seed) => vnoise(x, y, seed) * 0.55 + vnoise(x * 2.1, y * 2.1, seed + 1) * 0.3 + vnoise(x * 4.3, y * 4.3, seed + 2) * 0.15;
	const put = (img, x, y, c, a) => {
		const o = (y * img.width + x) * 4;
		img.data[o] = Math.round(c[0]); img.data[o + 1] = Math.round(c[1]); img.data[o + 2] = Math.round(c[2]);
		img.data[o + 3] = Math.max(0, Math.min(255, Math.round(a * 255)));
	};
	const lerp3 = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
	const particle = (name, n, size, paint) => {
		for (let k = 0; k < n; k++) {
			const img = png.create(size, size);
			for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
				const u = (x + 0.5) / size * 2 - 1, v = (y + 0.5) / size * 2 - 1;
				const [c, a] = paint(u, v, k);
				put(img, x, y, c, a);
			}
			image(path.join(ASSETS, `textures/particle/${name}_${k}.png`), img);
		}
		json(path.join(ASSETS, `particles/${name}.json`), { textures: Array.from({ length: n }, (_, k) => `dragons:${name}_${k}`) });
	};

	// frost blast: a dense, bright puff of frost with a six-armed ice crystal frozen into it
	particle('frost_blast', 4, 32, (u, v, k) => {
		const r = Math.hypot(u, v);
		const n = fbm(u * 2.4 + k * 7, v * 2.4, 40 + k);
		const edge = 0.72 + 0.28 * n;
		const body = (1 - sm(edge * 0.35, edge, r)) * (0.4 + 0.6 * n) * 0.85;
		// crystal arms + side branches
		const rot = hash3(k, 1, 2, 3) * Math.PI / 3;
		let arm = 0;
		for (let i = 0; i < 6; i++) {
			const t = rot + i * Math.PI / 3;
			const along = u * Math.cos(t) + v * Math.sin(t), across = -u * Math.sin(t) + v * Math.cos(t);
			if (along > 0 && along < 0.78) {
				arm = Math.max(arm, (1 - sm(0.035, 0.09 + 0.03 * (1 - along), Math.abs(across))) * (1 - 0.6 * along / 0.8));
				// branches at 60 degrees from the arm
				for (const b of [0.3, 0.52]) {
					const d = along - b;
					if (d > 0 && d < 0.2) {
						const off = Math.abs(Math.abs(across) - d * 1.7);
						arm = Math.max(arm, (1 - sm(0.015, 0.05, off)) * (1 - d / 0.2) * 0.8);
					}
				}
			}
		}
		// frost grains: bright specks scattered through the puff
		const speck = r < 0.75 && hash3(Math.floor((u + 1) * 16), Math.floor((v + 1) * 16), k, 15) < 0.07 ? 1 : 0;
		const bright = Math.max(arm, speck, 1 - sm(0, 0.35, r));
		const a = Math.max(body, arm, speck * 0.9) * (1 - sm(0.8, 0.97, r));
		const c = lerp3([140, 196, 242], [255, 255, 255], bright);
		return [c, a];
	});

	// ice shard: a sharp splinter with a bright facet and a darker blue rim
	particle('ice_shard', 4, 16, (u, v, k) => {
		const t = hash3(k, 4, 5, 6) * Math.PI;
		const along = u * Math.cos(t) + v * Math.sin(t), across = -u * Math.sin(t) + v * Math.cos(t);
		const len = 0.8 + 0.18 * hash3(k, 7, 8, 9), wid = 0.34 + 0.14 * hash3(k, 9, 8, 7);
		const skew = (hash3(k, 2, 2, 2) - 0.5) * 0.4;
		const s = along / len; // -1..1
		if (Math.abs(s) > 1) return [[255, 255, 255], 0];
		const half = wid * (1 - Math.abs(s)) * (1 + skew * s);
		if (Math.abs(across) > half) return [[255, 255, 255], 0];
		const rim = Math.abs(across) > half - 0.13 || Math.abs(s) > 0.86;
		const facet = across > 0 ? 1.0 : 0.82;
		const c = rim ? [118, 176, 226] : lerp3([196, 232, 255], [255, 255, 255], facet * (0.6 + 0.4 * (1 - Math.abs(s))));
		return [c, rim ? 0.95 : 1];
	});

	// frost glint: a four-pointed sparkle
	particle('frost_glint', 2, 16, (u, v, k) => {
		const r = Math.hypot(u, v);
		const rot = k ? Math.PI / 4 : 0;
		const a1 = Math.abs(u * Math.cos(rot) + v * Math.sin(rot)), a2 = Math.abs(-u * Math.sin(rot) + v * Math.cos(rot));
		const ray = Math.max(Math.exp(-a1 * 18) * (1 - a2), Math.exp(-a2 * 18) * (1 - a1));
		const a = Math.min(1, Math.max(ray, Math.exp(-r * r * 22)) * 1.1);
		return [[255, 255, 255], a];
	});

	// frost mist: a soft, cold cloud
	particle('frost_mist', 4, 32, (u, v, k) => {
		const r = Math.hypot(u, v);
		const n = fbm(u * 1.8 + k * 5, v * 1.8 - k * 3, 70 + k);
		const a = (1 - sm(0.35, 1.0, r + (0.5 - n) * 0.45)) * (0.5 + 0.5 * n);
		return [[255, 255, 255], a * 0.9 * (1 - sm(0.8, 0.97, r))];
	});

	// frost mark: a small glowing six-armed snowflake, for telegraphs on the ground
	particle('frost_mark', 1, 16, (u, v) => {
		const r = Math.hypot(u, v);
		let arm = 0;
		for (let i = 0; i < 6; i++) {
			const t = i * Math.PI / 3 + Math.PI / 6;
			const along = u * Math.cos(t) + v * Math.sin(t), across = -u * Math.sin(t) + v * Math.cos(t);
			if (along > 0 && along < 0.9) arm = Math.max(arm, (1 - sm(0.04, 0.11, Math.abs(across))) * (1 - 0.45 * along));
			// a small V near each tip
			const d = along - 0.5;
			if (d > 0 && d < 0.25) arm = Math.max(arm, (1 - sm(0.03, 0.09, Math.abs(Math.abs(across) - d * 1.6))) * 0.8);
		}
		const core = 1 - sm(0.1, 0.28, r);
		return [[255, 255, 255], Math.min(1, Math.max(arm, core))];
	});
	json(path.join(ASSETS, 'particles/frost_mark_locked.json'), { textures: ['dragons:frost_mark_0'] });
	console.log('frost particles');

	// ---- fire particles (Vorgrath) ----

	// fire blast: a dense ball of flame with curling licks and a crisp edge, bright in the middle; tinted from white-yellow
	// to deep orange in game
	particle('fire_blast', 4, 32, (u, v, k) => {
		const ang = Math.atan2(v, u), r = Math.hypot(u, v * 0.92);
		const n = fbm(u * 2.4 + k * 9, v * 2.4 - k * 4, 140 + k);
		// flame licks around the rim: the edge reaches out in tongues
		const lick = vnoise(Math.cos(ang) * 2.2 + k * 5, Math.sin(ang) * 2.2 - k * 3, 150 + k);
		const edge = 0.5 + 0.3 * n + 0.22 * lick;
		const body = 1 - sm(edge - 0.07, edge, r);
		// curls: brighter swirls inside the ball
		const curl = Math.abs(vnoise(u * 3.4 + k * 2, v * 3.4, 160 + k) - 0.5) < 0.09 ? 1 : 0;
		const core = Math.max(1 - sm(0.0, 0.42 + 0.2 * n, r), curl * 0.7 * (1 - sm(0.3, edge, r)));
		const a = Math.min(1, body * (0.82 + 0.3 * n)) * (1 - sm(0.86, 0.99, r));
		return [lerp3([255, 186, 110], [255, 255, 240], core), a];
	});

	// ---- defined fire: colours baked in (white-hot core, yellow, orange, red rim) ----
	const heatColour = h => { // h 1 = white-hot, 0 = dark red rim
		const stops = [[0, [150, 28, 8]], [0.18, [225, 70, 12]], [0.4, [255, 140, 26]], [0.62, [255, 204, 72]], [0.82, [255, 244, 176]], [1, [255, 255, 236]]];
		h = Math.max(0, Math.min(1, h));
		for (let i = 1; i < stops.length; i++) if (h <= stops[i][0]) {
			const [a, ca] = stops[i - 1], [b, cb] = stops[i];
			return lerp3(ca, cb, (h - a) / (b - a));
		}
		return stops[stops.length - 1][1];
	};
	// flame: an upright tongue of fire, base at the bottom, flickering tip; 8 frames played in a loop in game
	particle('flame', 8, 32, (u, v, k) => {
		const p = k / 8 * Math.PI * 2;
		const h = (0.8 - v) / 1.72; // 0 base .. 1 tip
		if (h < -0.1 || h > 1.08) return [[0, 0, 0], 0];
		const sway = 0.13 * Math.pow(Math.max(0, h), 1.5) * Math.sin(p + h * 4.4) + 0.05 * h * Math.sin(2 * p + h * 9);
		const bump = h < 0.24 ? Math.sqrt(Math.max(0, 1 - Math.pow((0.24 - h) / 0.32, 2))) : Math.pow(Math.max(0, (1.02 - h) / 0.78), 1.25);
		const rag = 0.82 + 0.36 * vnoise(h * 7 - k * 1.7, u * 2 + k, 210);
		let w = 0.56 * bump * rag;
		let dist = w > 0.01 ? Math.abs(u - sway) / w : 9;
		// a second, thinner tongue licking up beside the first, and a loose lick of flame above the tip
		const side = Math.sin(p * 1 + 1.3) > 0 ? 1 : -1;
		const h2 = h * 1.25 - 0.05, w2 = 0.24 * Math.sqrt(Math.max(0, 1 - Math.pow((h2 - 0.45) / 0.55, 2)));
		if (w2 > 0.01) dist = Math.min(dist, Math.abs(u - sway - side * (0.28 + 0.1 * h)) / w2 * 1.05);
		const lh = 0.86 + 0.14 * ((k * 3) % 8) / 8, lu = sway + 0.06 * Math.sin(p * 2);
		const lick = Math.hypot((u - lu) / 0.09, (h - lh) / 0.07);
		if (lick < 1) dist = Math.min(dist, lick + 0.2);
		if (dist >= 1) return [[0, 0, 0], 0];
		const heat = 1 - dist * 0.62 - Math.max(0, h) * 0.58 + 0.12 * (1 - Math.min(1, Math.abs(h - 0.15) * 3));
		const a = (dist < 0.86 ? 1 : 0.6) * (1 - sm(0.9, 1.06, h));
		return [heatColour(heat), a];
	});
	json(path.join(ASSETS, 'particles/big_flame.json'), { textures: Array.from({ length: 8 }, (_, k) => 'dragons:flame_' + k) });

	// fireball: a glowing ball with a ragged corona of flame; 4 frames
	particle('fireball', 4, 32, (u, v, k) => {
		const ang = Math.atan2(v, u), r = Math.hypot(u, v);
		const n = vnoise(Math.cos(ang) * 2.6 + k * 4, Math.sin(ang) * 2.6 + k * 2, 230 + k);
		const edge = 0.55 + 0.36 * n;
		if (r > edge) return [[0, 0, 0], 0];
		const swirl = fbm(u * 3 + k, v * 3 - k, 240 + k);
		const heat = 1.08 - (r / edge) * 0.9 + (swirl - 0.5) * 0.35;
		return [heatColour(heat), r > edge - 0.08 ? 0.6 : 1];
	});
	console.log('defined fire particles');

	// ember: a small glowing spark with a soft halo
	particle('ember', 2, 16, (u, v, k) => {
		const r = Math.hypot(u, v);
		const a = Math.min(1, Math.exp(-r * r * (k ? 9 : 14)) * 1.25);
		return [lerp3([255, 220, 150], [255, 255, 255], 1 - sm(0, 0.35, r)), a * (1 - sm(0.85, 0.98, r))];
	});

	// cinder smoke: a soft, rolling smoke puff (tinted dark grey in game)
	particle('cinder', 4, 32, (u, v, k) => {
		const r = Math.hypot(u, v);
		const n = fbm(u * 1.6 + k * 6, v * 1.6 + k * 2, 170 + k);
		const a = (1 - sm(0.3, 1.0, r + (0.5 - n) * 0.5)) * (0.55 + 0.45 * n);
		return [lerp3([200, 200, 200], [255, 255, 255], n), a * 0.95 * (1 - sm(0.8, 0.97, r))];
	});

	// magma chunk: a jagged lump of rock with glowing cracks (tinted in game as it cools)
	particle('magma_chunk', 4, 16, (u, v, k) => {
		const ang = Math.atan2(v, u), r = Math.hypot(u, v);
		const lim = 0.62 + 0.28 * vnoise(Math.cos(ang) * 1.6 + k * 3, Math.sin(ang) * 1.6, 190 + k);
		if (r > lim) return [[255, 255, 255], 0];
		const cr = Math.abs(vnoise(u * 3 + k, v * 3, 200 + k) - 0.5) < 0.06;
		const shade = 0.55 + 0.45 * (1 - (u + v + 1.4) / 2.8);
		return [cr ? [255, 236, 170] : [shade * 150, shade * 120, shade * 110], 1];
	});

	// fire mark: a glowing rune-like ring segment with a spark in the middle, for telegraphs on the ground
	particle('fire_mark', 1, 16, (u, v) => {
		const r = Math.hypot(u, v);
		let a = 0;
		for (let i = 0; i < 4; i++) {
			const t = i * Math.PI / 2 + Math.PI / 4;
			const along = u * Math.cos(t) + v * Math.sin(t), across = -u * Math.sin(t) + v * Math.cos(t);
			if (along > 0 && along < 0.95) a = Math.max(a, (1 - sm(0.05, 0.13, Math.abs(across))) * (1 - 0.5 * along));
		}
		a = Math.max(a, 1 - sm(0.12, 0.3, r));
		a = Math.max(a, (1 - sm(0.04, 0.1, Math.abs(r - 0.62))) * 0.85);
		return [[255, 255, 255], Math.min(1, a)];
	});
	json(path.join(ASSETS, 'particles/fire_mark_locked.json'), { textures: ['dragons:fire_mark_0'] });
	// fire wall: low ground flames (rings, burning ground) drawn with the flame frames
	json(path.join(ASSETS, 'particles/fire_wall.json'), { textures: Array.from({ length: 8 }, (_, k) => 'dragons:flame_' + k) });
	console.log('fire particles');

	// flame jet (Vorgrath's breath, drawn as a ribbon scrolling along the stream): u along the jet (tiles every 64 px),
	// v across it; a white-hot core, ragged tongues of flame at the edges, streaks racing along
	{
		const W = 64, H = 32, img = png.create(W, H);
		const per = (x, y, px, seed) => { // value noise periodic in x with period px cells
			const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
			const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
			const val = (a, b) => hash3(((a % px) + px) % px, b, seed, 41);
			const top = val(xi, yi) + (val(xi + 1, yi) - val(xi, yi)) * sx, bot = val(xi, yi + 1) + (val(xi + 1, yi + 1) - val(xi, yi + 1)) * sx;
			return top + (bot - top) * sy;
		};
		for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
			const s = (y + 0.5) / H * 2 - 1, side = s < 0 ? 0 : 1, t = Math.abs(s);
			const xs = x / W; // 0..1 along one tile
			// edge of the flame: tongues reaching out, different on each side
			const edge = 0.5 + 0.32 * per(xs * 6, side * 7, 6, 250) + 0.16 * per(xs * 13, side * 7 + 3, 13, 251);
			if (t > edge) { const o = (y * W + x) * 4; img.data[o + 3] = 0; continue; }
			const streak = per(xs * 4, s * 5 + 20, 4, 252) * 0.6 + per(xs * 9, s * 9 + 40, 9, 253) * 0.4;
			const heat = 1.05 - (t / edge) * 0.95 + (streak - 0.5) * 0.45;
			const c = heatColour(heat);
			const a = t > edge - 0.08 ? 0.55 : Math.min(1, 0.75 + heat * 0.4);
			const o = (y * W + x) * 4;
			img.data[o] = Math.round(c[0]); img.data[o + 1] = Math.round(c[1]); img.data[o + 2] = Math.round(c[2]);
			img.data[o + 3] = Math.round(a * 255);
		}
		image(path.join(ASSETS, 'textures/entity/vorgrath/flame_jet.png'), img);
	}
	console.log('flame jet');

	// fire core (Vorgrath's phase change: the orb of fire she gathers at her chest): a white-hot heart, a yellow-orange
	// ball, ragged tongues of flame reaching out round the rim; drawn as two counter-turning billboards
	{
		const S = 64, img = png.create(S, S);
		const ang = (a, n, seed) => { // value noise around the circle, period n cells
			const x = (a / (Math.PI * 2) + 1) % 1 * n, xi = Math.floor(x), f = x - xi, s = f * f * (3 - 2 * f);
			const v = k => hash3(((k % n) + n) % n, 0, seed, 43);
			return v(xi) + (v(xi + 1) - v(xi)) * s;
		};
		for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
			const dx = (x + 0.5) / S * 2 - 1, dy = (y + 0.5) / S * 2 - 1, r = Math.sqrt(dx * dx + dy * dy), a = Math.atan2(dy, dx);
			const rim = 0.62 + 0.22 * ang(a, 9, 300) + 0.12 * ang(a, 17, 301); // tongues of flame round the edge
			const o = (y * S + x) * 4;
			if (r > rim) { img.data[o + 3] = 0; continue; }
			const t = r / rim;
			const heat = 1.08 - t * 0.95 + (ang(a + t * 2.2, 13, 302) - 0.5) * 0.25 * t;
			const c = heatColour(heat);
			const alpha = t < 0.55 ? 1 : 1 - (t - 0.55) / 0.45 * 0.75;
			img.data[o] = Math.round(c[0]); img.data[o + 1] = Math.round(c[1]); img.data[o + 2] = Math.round(c[2]);
			img.data[o + 3] = Math.round(alpha * 255);
		}
		image(path.join(ASSETS, 'textures/entity/vorgrath/fire_core.png'), img);
	}
	console.log('fire core');

	// ---- Glacius 1.7.0: frost breath jet, the cocoon of the long winter, the aurora, the storm ----
	const per = (x, y, px, seed) => { // value noise periodic in x with period px cells
		const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
		const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		const val = (a, b) => hash3(((a % px) + px) % px, b, seed, 41);
		const top = val(xi, yi) + (val(xi + 1, yi) - val(xi, yi)) * sx, bot = val(xi, yi + 1) + (val(xi + 1, yi + 1) - val(xi, yi + 1)) * sx;
		return top + (bot - top) * sy;
	};
	const pix = (img, x, y, c, a) => {
		const o = (y * img.width + x) * 4;
		img.data[o] = Math.round(c[0]); img.data[o + 1] = Math.round(c[1]); img.data[o + 2] = Math.round(c[2]);
		img.data[o + 3] = Math.max(0, Math.min(255, Math.round(a * 255)));
	};

	// frost jet (Glacius' breath, a ribbon scrolling along the stream like Vorgrath's): u along (tiles every 64 px), v across;
	// a dense white core of freezing breath, billowing frost at the edges, icy streaks and a few sparkles racing along
	{
		const W = 64, H = 32, img = png.create(W, H);
		for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
			const s = (y + 0.5) / H * 2 - 1, side = s < 0 ? 0 : 1, t = Math.abs(s), xs = x / W;
			const edge = 0.62 + 0.22 * per(xs * 5, side * 7, 5, 260) + 0.12 * per(xs * 11, side * 7 + 3, 11, 261);
			if (t > edge) { pix(img, x, y, [255, 255, 255], 0); continue; }
			const streak = per(xs * 4, s * 6 + 20, 4, 262) * 0.55 + per(xs * 10, s * 10 + 40, 10, 263) * 0.45;
			const k = t / edge;
			const cold = Math.min(1, Math.max(0, k * 0.9 + (0.5 - streak) * 0.5));
			const c = lerp3([250, 254, 255], [130, 200, 255], cold);
			let a = (1 - k * k) * (0.62 + streak * 0.42);
			if (hash3(x, y, 264, 7) > 0.985 && k < 0.8) { a = 1; c[0] = c[1] = c[2] = 255; } // sparkles of ice
			pix(img, x, y, c, Math.min(1, a));
		}
		image(path.join(ASSETS, 'textures/entity/glacius/frost_jet.png'), img);
	}
	// frost core: the soft, cold glow at the heart of the cocoon
	{
		const S = 64, img = png.create(S, S);
		for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
			const dx = (x + 0.5) / S * 2 - 1, dy = (y + 0.5) / S * 2 - 1, r = Math.hypot(dx, dy), a = Math.atan2(dy, dx);
			const hex = Math.pow(Math.abs(Math.cos(a * 3)), 24) * Math.max(0, 1 - r) * 0.5; // a faint six-armed glint
			const alpha = Math.max(0, 1 - sm(0.0, 1.0, r)) ** 1.6 + hex;
			pix(img, x, y, lerp3([255, 255, 255], [150, 215, 255], Math.min(1, r * 1.3)), Math.min(1, alpha));
		}
		image(path.join(ASSETS, 'textures/entity/glacius/frost_core.png'), img);
	}
	// ice crystal: one long faceted prism (u along it from the base to the tip, v across): a bright ridge down the middle,
	// two facets, a darker glacier-blue rim, glowing at the base
	{
		const W = 64, H = 16, img = png.create(W, H);
		for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
			const u = (x + 0.5) / W, s = (y + 0.5) / H * 2 - 1, t = Math.abs(s);
			const rim = t > 0.82, ridge = Math.exp(-t * t * 60);
			const facet = s < 0 ? 0.85 : 1.0;
			const crack = per(u * 6, s * 3 + 9, 6, 270) > 0.78 ? 0.25 : 0;
			let c = rim ? [96, 158, 220] : lerp3([175, 222, 255], [255, 255, 255], Math.min(1, ridge + (1 - u) * 0.35 + crack) * facet);
			const a = rim ? 0.95 : 0.62 + ridge * 0.38 + (1 - u) * 0.2;
			pix(img, x, y, c, Math.min(1, a));
		}
		image(path.join(ASSETS, 'textures/entity/glacius/ice_crystal.png'), img);
	}
	// aurora: a curtain (u across it, tiling; v from the top down): rays of light, green at the hem, teal and violet above,
	// fading into the sky
	{
		const W = 64, H = 64, img = png.create(W, H);
		for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
			const u = x / W, v = (y + 0.5) / H; // v 0 = top, 1 = hem
			const rays = 0.45 + 0.4 * per(u * 9, 1, 9, 280) + 0.25 * per(u * 23, 2, 23, 281);
			const hem = sm(0.97, 0.86, v); // bright, slightly sharp lower edge
			const body = Math.pow(v, 1.6) * hem;
			const c = v > 0.7 ? lerp3([90, 255, 170], [120, 255, 200], (v - 0.7) / 0.3) : v > 0.35 ? lerp3([110, 150, 255], [90, 255, 170], (v - 0.35) / 0.35) : lerp3([170, 90, 255], [110, 150, 255], v / 0.35);
			pix(img, x, y, c, Math.min(1, body * rays * 1.6));
		}
		image(path.join(ASSETS, 'textures/entity/glacius/aurora.png'), img);
	}
	// storm flake: the long winter's driven snow
	particle('storm_flake', 2, 8, (u, v, k) => {
		const r = Math.hypot(u, v);
		const a = Math.exp(-r * r * (k ? 5 : 8));
		return [[255, 255, 255], Math.min(1, a * 1.2)];
	});
	console.log('frost jet, cocoon, aurora, storm flake');

	// ---- Mythrax (1.10.0): yellow lightning. The bolts are drawn with white vertex colours, so the colour is in here ----

	// bolt: a ribbon across (v), the same all along (u: the renderer doesn't tile it); a white-hot core, bright yellow
	// round it, a golden glow fading out to the edges (the ribbon is ~2.6 times as wide as the bolt itself)
	{
		const W = 4, H = 32, img = png.create(W, H);
		for (let y = 0; y < H; y++) {
			const d = Math.abs((y + 0.5) / H - 0.5) * 2; // 0 middle, 1 edge
			let c, a;
			if (d < 0.12) { c = [255, 255, 240]; a = 1; }
			else if (d < 0.36) { const k = (d - 0.12) / 0.24; c = lerp3([255, 252, 214], [255, 226, 84], k); a = 1 - 0.25 * k; }
			else { const k = sm(0.36, 1.0, d); c = lerp3([255, 214, 70], [255, 170, 30], k); a = 0.6 * Math.pow(1 - k, 1.6); }
			for (let x = 0; x < W; x++) pix(img, x, y, c, a);
		}
		image(path.join(ASSETS, 'textures/entity/mythrax/bolt.png'), img);
	}
	// orb: a ball of lightning: white-hot heart, yellow ball, golden halo, a few short arcs crackling inside it
	{
		const S = 64, img = png.create(S, S);
		const arcs = [];
		for (let i = 0; i < 6; i++) { // jagged arcs from near the heart outward
			let a = hash3(i, 1, 400, 3) * Math.PI * 2, r = 0.12;
			const pts = [[Math.cos(a) * r, Math.sin(a) * r]];
			for (let j = 0; j < 6; j++) { r += 0.09; a += (hash3(i, j, 401, 5) - 0.5) * 0.9; pts.push([Math.cos(a) * r, Math.sin(a) * r]); }
			arcs.push(pts);
		}
		const segDist = (px, py, [ax, ay], [bx, by]) => {
			const dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy;
			const t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l));
			return Math.hypot(px - ax - dx * t, py - ay - dy * t);
		};
		for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
			const u = (x + 0.5) / S * 2 - 1, v = (y + 0.5) / S * 2 - 1, r = Math.hypot(u, v);
			let arc = 0;
			for (const pts of arcs) for (let j = 0; j + 1 < pts.length; j++) {
				const d = segDist(u, v, pts[j], pts[j + 1]);
				if (d < 0.035) arc = Math.max(arc, (1 - d / 0.035) * (1 - j / 7));
			}
			const heart = 1 - sm(0.0, 0.3, r), ball = 1 - sm(0.25, 0.55, r), halo = Math.pow(1 - sm(0.3, 1.0, r), 2);
			const a = Math.min(1, Math.max(heart, ball * 0.85, halo * 0.5, arc));
			const c = lerp3(lerp3([255, 186, 40], [255, 228, 92], ball), [255, 255, 236], Math.max(heart, arc));
			pix(img, x, y, c, a);
		}
		image(path.join(ASSETS, 'textures/entity/mythrax/orb.png'), img);
	}
	// spark: a tiny hot point with a short cross of light (tinted yellow-white in game)
	particle('spark', 2, 8, (u, v, k) => {
		const r = Math.hypot(u, v);
		const cross = k ? Math.max(Math.exp(-Math.abs(u) * 9) * (1 - Math.abs(v)), Math.exp(-Math.abs(v) * 9) * (1 - Math.abs(u))) : 0;
		return [[255, 255, 255], Math.min(1, Math.max(Math.exp(-r * r * 7) * 1.3, cross * 0.9))];
	});
	// arc glow: a soft glow with jagged little arcs crackling out of it, a different shape in each frame
	particle('arc_glow', 4, 32, (u, v, k) => {
		const r = Math.hypot(u, v), ang = Math.atan2(v, u);
		let arc = 0;
		const n = 3 + (k % 2);
		for (let i = 0; i < n; i++) {
			const base = hash3(k, i, 410, 7) * Math.PI * 2;
			// the arc wanders as it goes out: its angle at radius r
			const wob = (vnoise(r * 6 + i * 3, k * 2 + i, 411) - 0.5) * 0.9;
			let da = Math.abs(((ang - base - wob) % (Math.PI * 2) + Math.PI * 3) % (Math.PI * 2) - Math.PI);
			const reach = 0.55 + 0.35 * hash3(k, i, 412, 9);
			if (r < reach) arc = Math.max(arc, (1 - sm(0.0, 0.07 / Math.max(0.15, r), da)) * (1 - r / reach * 0.5));
		}
		const glow = Math.pow(1 - sm(0.0, 0.6, r), 2);
		return [lerp3([255, 255, 255], [255, 250, 220], r), Math.min(1, Math.max(glow * 0.9, arc)) * (1 - sm(0.85, 0.98, r))];
	});
	// storm mark: a small lightning glyph in a ring, for telegraphs on the ground
	particle('storm_mark', 1, 16, (u, v) => {
		const r = Math.hypot(u, v);
		const pts = [[0.18, -0.7], [-0.22, 0.02], [0.12, 0.0], [-0.18, 0.72]];
		let a = 0;
		for (let j = 0; j + 1 < pts.length; j++) {
			const [ax, ay] = pts[j], [bx, by] = pts[j + 1], dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy;
			const t = Math.max(0, Math.min(1, ((u - ax) * dx + (v - ay) * dy) / l));
			a = Math.max(a, 1 - sm(0.07, 0.16, Math.hypot(u - ax - dx * t, v - ay - dy * t)));
		}
		a = Math.max(a, (1 - sm(0.04, 0.1, Math.abs(r - 0.84))) * 0.85);
		return [[255, 255, 255], Math.min(1, a)];
	});
	json(path.join(ASSETS, 'particles/storm_mark_locked.json'), { textures: ['dragons:storm_mark_0'] });
	console.log('lightning: bolt, orb, spark, arc glow, storm mark');
}

// ---- egg icons -----------------------------------------------------------------------------------------
function eggIcon(file, paint) {
	const img = png.create(16, 16);
	const cx = 7.5, cy = 8.5, ry = 6.6;
	const inside = (x, y) => {
		const t = (y - cy) / ry;
		if (Math.abs(t) > 1) return false;
		const rx = 5.4 * Math.sqrt(1 - t * t) * (y < cy ? 0.86 + 0.14 * (1 + t) : 1);
		return Math.abs(x - cx) <= rx;
	};
	for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
		if (!inside(x + 0.5, y + 0.5)) continue;
		const edge = !inside(x - 0.5, y + 0.5) || !inside(x + 1.5, y + 0.5) || !inside(x + 0.5, y - 0.5) || !inside(x + 0.5, y + 1.5);
		const light = ((cx - x) * 0.5 + (cy - y) * 0.6) / 8; // lit from the top left
		const c = paint(x, y, edge, light);
		const o = (y * 16 + x) * 4;
		img.data[o] = c[0]; img.data[o + 1] = c[1]; img.data[o + 2] = c[2]; img.data[o + 3] = 255;
	}
	image(path.join(ASSETS, 'textures/item', file), img);
}
const { hash3: h3, mix: mx } = require('./model');
const clampC = c => c.map(v => Math.max(0, Math.min(255, Math.round(v))));
// Glacius egg: pale ice with deep blue scale plates, frost speckles and a glowing crack
eggIcon('glacius_egg.png', (x, y, edge, light) => {
	if (edge) return [40, 66, 104];
	let c = mx([150, 190, 222], [236, 246, 252], Math.max(0, Math.min(1, 0.45 + light)));
	if ((x + y * 2) % 5 === 0 && y > 4) c = mx(c, [72, 112, 168], 0.6);
	if (h3(x, y, 1, 5) < 0.12) c = [255, 255, 255];
	if ((x === 9 && y >= 6 && y <= 8) || (x === 10 && y >= 8 && y <= 10) || (x === 9 && y === 11)) c = [120, 230, 255];
	return clampC(c);
});
eggIcon('glacius_spawn_egg.png', (x, y, edge, light) => {
	if (edge) return [36, 60, 96];
	let c = mx([170, 205, 228], [226, 240, 250], Math.max(0, Math.min(1, 0.45 + light)));
	if (h3(x >> 1, y >> 1, 3, 9) < 0.28) c = mx([60, 100, 160], [90, 150, 210], Math.max(0, light + 0.5));
	return clampC(c);
});
// Vorgrath egg: charcoal shell with ash flecks and glowing ember cracks
eggIcon('vorgrath_egg.png', (x, y, edge, light) => {
	if (edge) return [24, 16, 14];
	let c = mx([46, 38, 36], [112, 102, 96], Math.max(0, Math.min(1, 0.4 + light)));
	if (h3(x, y, 2, 5) < 0.1) c = [168, 160, 150];
	if ((x === 6 && y >= 5 && y <= 7) || (x === 7 && y >= 7 && y <= 9) || (x === 8 && y >= 9 && y <= 11) || (x === 10 && y >= 4 && y <= 6) || (x === 9 && y === 7)) c = [255, 150, 40];
	if ((x === 7 && y === 8) || (x === 8 && y === 10)) c = [255, 222, 120];
	return clampC(c);
});
eggIcon('vorgrath_spawn_egg.png', (x, y, edge, light) => {
	if (edge) return [30, 18, 14];
	let c = mx([58, 48, 46], [118, 106, 98], Math.max(0, Math.min(1, 0.45 + light)));
	if (h3(x >> 1, y >> 1, 4, 9) < 0.3) c = mx([180, 60, 14], [255, 140, 40], Math.max(0, light + 0.5));
	return clampC(c);
});
// Mythrax egg: storm-slate shell with a forked gold lightning crack
eggIcon('mythrax_egg.png', (x, y, edge, light) => {
	if (edge) return [18, 20, 32];
	let c = mx([40, 46, 68], [104, 114, 148], Math.max(0, Math.min(1, 0.4 + light)));
	if (h3(x, y, 6, 5) < 0.08) c = [150, 160, 196];
	const bolt = [[8, 3], [8, 4], [7, 5], [7, 6], [8, 7], [9, 8], [8, 9], [7, 10], [7, 11], [6, 12], [10, 9], [11, 10]];
	if (bolt.some(([bx, by]) => bx === x && by === y)) c = [255, 222, 80];
	if ((x === 8 && y === 7) || (x === 8 && y === 9)) c = [255, 252, 210];
	return clampC(c);
});
eggIcon('mythrax_spawn_egg.png', (x, y, edge, light) => {
	if (edge) return [20, 22, 36];
	let c = mx([46, 52, 76], [100, 110, 144], Math.max(0, Math.min(1, 0.45 + light)));
	if (h3(x >> 1, y >> 1, 7, 9) < 0.28) c = mx([200, 160, 40], [255, 226, 90], Math.max(0, light + 0.5));
	return clampC(c);
});
console.log('fog gate + egg textures');
