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
for (const dragon of [require('./glacius'), require('./vorgrath')]) {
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

	// fire blast: a ragged tongue of flame, bright in the middle; tinted from white-yellow to deep orange in game
	particle('fire_blast', 4, 32, (u, v, k) => {
		const r = Math.hypot(u, v * 0.9);
		const n = fbm(u * 2.2 + k * 9, v * 2.2 - k * 4, 140 + k);
		const edge = 0.62 + 0.36 * n;
		const body = 1 - sm(edge * 0.4, edge, r);
		const core = 1 - sm(0.0, 0.5 + 0.2 * n, r);
		const a = Math.min(1, body * (0.55 + 0.55 * n)) * (1 - sm(0.8, 0.97, r));
		return [lerp3([255, 190, 120], [255, 255, 236], core), a];
	});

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
	// fire wall: low ground flames (rings, burning ground) drawn with the fire blast frames
	json(path.join(ASSETS, 'particles/fire_wall.json'), { textures: Array.from({ length: 4 }, (_, k) => 'dragons:fire_blast_' + k) });
	console.log('fire particles');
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
console.log('fog gate + egg textures');
