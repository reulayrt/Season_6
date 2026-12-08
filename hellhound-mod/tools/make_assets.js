// Generates the hellhound's textures, glow masks, spawn egg, item/lang assets and data tags.
// Textures are the vanilla black wolf (adult + baby: wild, tame, angry) recoloured: near-black fur with
// ember highlights, glowing eyes, a glowing snarl. Run from hellhound-mod/: node tools/make_assets.js
// Needs the 26.2 client jar in the Loom cache (any Loom build of a 26.2 mod puts it there) and `unzip`.
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFileSync } = require('child_process');
const png = require('./png');

const ROOT = path.resolve(__dirname, '..');
const RES = path.join(ROOT, 'src/main/resources');
const ASSETS = path.join(RES, 'assets/hellhound');
const DATA = path.join(RES, 'data/hellhound');
const PREVIEW = process.argv.includes('--preview') ? path.join(os.tmpdir(), 'hellhound_preview') : null;

// ---- vanilla source textures --------------------------------------------------------------------
const JAR = path.join(os.homedir(), '.gradle/caches/fabric-loom/26.2/minecraft-client.jar');
const SRC = fs.mkdtempSync(path.join(os.tmpdir(), 'hellhound_src_'));
const WOLF = 'assets/minecraft/textures/entity/wolf/';
const sources = ['wolf_black', 'wolf_black_tame', 'wolf_black_angry', 'wolf_black_baby', 'wolf_black_tame_baby', 'wolf_black_angry_baby']
	.map(n => WOLF + n + '.png').concat(['assets/minecraft/textures/item/wolf_spawn_egg.png']);
execFileSync('unzip', ['-q', '-o', '-j', JAR, ...sources, '-d', SRC]);
const src = name => png.read(path.join(SRC, name + '.png'));

// ---- helpers ------------------------------------------------------------------------------------
const lum = (d, o) => 0.299 * d[o] + 0.587 * d[o + 1] + 0.114 * d[o + 2];
const set = (d, o, [r, g, b], a = 255) => { d[o] = r; d[o + 1] = g; d[o + 2] = b; d[o + 3] = a; };
const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
const scaleRgb = (c, k) => c.map(v => Math.min(255, Math.round(v * k)));
// stable pseudo-random per pixel (same embers on every texture of a size)
const hash = (x, y, salt) => { let h = (x * 374761393 + y * 668265263 + salt * 2246822519) >>> 0; h = Math.imul(h ^ (h >>> 13), 1274126177) >>> 0; return ((h ^ (h >>> 16)) >>> 0) / 4294967296; };

const FUR_DARK = [12, 8, 8], FUR_LIGHT = [58, 30, 26];
const EMBER_DIM = [150, 42, 10], EMBER_HOT = [245, 125, 30];
const EYE = { wild: [[255, 120, 20], [255, 215, 90]], angry: [[215, 25, 10], [255, 90, 25]], tame: [[255, 185, 70], [255, 230, 140]] };
const MAW = [120, 18, 4];
const EMBER_SHARE = 0.35; // of the brightest fur pixels

/**
 * base: vanilla texture to recolour; eyes: pixel set {x,y,inner} that glow; mouth: near-black snarl pixels.
 * Returns {tex, glow}.
 */
function hound(base, eyes, mouth, eyeKind) {
	const { width, height } = base;
	const tex = png.create(width, height), glow = png.create(width, height);
	const d = base.data;
	// brightest fur level of this texture (the black wolf has a few grey levels)
	let top = 0;
	// grey pixels only (red eyes would count otherwise)
	for (let o = 0; o < d.length; o += 4)
		if (d[o + 3] > 0 && lum(d, o) < 120 && Math.max(d[o], d[o + 1], d[o + 2]) - Math.min(d[o], d[o + 1], d[o + 2]) < 25) top = Math.max(top, lum(d, o));
	for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
		const o = (y * width + x) * 4;
		if (d[o + 3] === 0) continue;
		const key = x + ',' + y, L = lum(d, o);
		const eye = eyes.get(key);
		if (eye !== undefined) {
			const c = EYE[eyeKind][eye ? 1 : 0];
			set(tex.data, o, c); set(glow.data, o, c);
		} else if (mouth.has(key)) {
			set(tex.data, o, MAW); set(glow.data, o, scaleRgb(MAW, 0.9));
		} else if (L >= top - 0.5 && hash(x, y, width) < EMBER_SHARE) {
			const c = mix(EMBER_DIM, EMBER_HOT, hash(x, y, 7));
			set(tex.data, o, c); set(glow.data, o, scaleRgb(c, 0.55));
		} else {
			set(tex.data, o, mix(FUR_DARK, FUR_LIGHT, Math.min(1, L / Math.max(1, top))));
		}
	}
	return { tex, glow };
}

/** Pixels that are red in the angry texture = the eyes (inner = the two closest to the middle). */
function eyePixels(angry) {
	const pts = [];
	for (let y = 0; y < angry.height; y++) for (let x = 0; x < angry.width; x++) {
		const o = (y * angry.width + x) * 4, d = angry.data;
		if (d[o + 3] > 0 && d[o] > d[o + 1] + 60) pts.push([x, y]);
	}
	const mid = pts.reduce((s, p) => s + p[0], 0) / pts.length;
	const near = Math.min(...pts.map(p => Math.abs(p[0] - mid)));
	return new Map(pts.map(([x, y]) => [x + ',' + y, Math.abs(x - mid) === near]));
}

/** White pixels (tame eyes) in the head's face. */
function whitePixels(img) {
	const m = new Map();
	for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
		const o = (y * img.width + x) * 4;
		if (img.data[o + 3] > 0 && lum(img.data, o) > 200) m.set(x + ',' + y, true);
	}
	return m;
}

/** Near-black pixels the angry texture adds (the snarl). */
function snarl(plain, angry, eyes) {
	const s = new Set();
	for (let i = 0; i < angry.data.length; i += 4) {
		const x = (i / 4) % angry.width, y = Math.floor(i / 4 / angry.width), key = x + ',' + y;
		const changed = angry.data[i] !== plain.data[i] || angry.data[i + 1] !== plain.data[i + 1] || angry.data[i + 2] !== plain.data[i + 2];
		if (changed && !eyes.has(key) && lum(angry.data, i) < 12) s.add(key);
	}
	return s;
}

// ---- entity textures ----------------------------------------------------------------------------
const out = (rel, img) => {
	const file = path.join(ASSETS, 'textures', rel);
	fs.mkdirSync(path.dirname(file), { recursive: true });
	png.write(file, img);
	if (PREVIEW) {
		fs.mkdirSync(PREVIEW, { recursive: true });
		const p = png.scale(img, img.width <= 16 ? 16 : 10);
		for (let i = 0; i < p.data.length; i += 4) if (p.data[i + 3] === 0) set(p.data, i, [90, 0, 90]);
		png.write(path.join(PREVIEW, rel.replace(/\//g, '_')), p);
	}
};

for (const age of ['', '_baby']) {
	const plain = src('wolf_black' + age), tame = src('wolf_black_tame' + age), angry = src('wolf_black_angry' + age);
	const eyes = eyePixels(angry);
	const maw = snarl(plain, angry, eyes);
	// wild hellhounds are neutral like wolves: calm face with glowing orange eyes; provoked = angry face (brows + snarl)
	const variants = {
		hellhound: hound(plain, eyes, new Set(), 'wild'),
		hellhound_angry: hound(angry, eyes, maw, 'angry'),
		hellhound_tame: hound(tame, age ? eyes : whitePixels(tame), new Set(), 'tame'),
	};
	for (const [name, { tex, glow }] of Object.entries(variants)) {
		out(`entity/hellhound/${name}${age}.png`, tex);
		out(`entity/hellhound/${name}${age}_glow.png`, glow);
	}
}

// ---- spawn egg: the wolf face egg in charcoal and embers, with glowing eyes ------------------------
{
	const egg = src('wolf_spawn_egg'), img = png.create(16, 16), d = egg.data;
	for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
		const o = (y * 16 + x) * 4;
		if (d[o + 3] === 0) continue;
		const L = lum(d, o), warm = d[o] - d[o + 2] > 25;
		let c;
		if (warm) c = mix([120, 30, 8], [235, 110, 30], (L - 130) / 90); // muzzle: embers
		else if (L <= 60) c = [20, 10, 9]; // outline, nose, mouth
		else if (L <= 100) c = [34, 18, 16];
		else c = mix([40, 22, 20], [88, 46, 40], (L - 120) / 108);
		set(img.data, o, c);
	}
	for (const [x, y] of [[5, 7], [10, 7]]) set(img.data, (y * 16 + x) * 4, [255, 170, 40]);
	out('item/hellhound_spawn_egg.png', img);
}

// ---- json ---------------------------------------------------------------------------------------
const json = (file, obj) => {
	fs.mkdirSync(path.dirname(file), { recursive: true });
	fs.writeFileSync(file, JSON.stringify(obj, null, 2) + '\n');
};
json(path.join(ASSETS, 'items/hellhound_spawn_egg.json'), { model: { type: 'minecraft:model', model: 'hellhound:item/hellhound_spawn_egg' } });
json(path.join(ASSETS, 'models/item/hellhound_spawn_egg.json'), { parent: 'minecraft:item/generated', textures: { layer0: 'hellhound:item/hellhound_spawn_egg' } });
json(path.join(ASSETS, 'lang/en_us.json'), {
	'entity.hellhound.hellhound': 'Hellhound',
	'item.hellhound.hellhound_spawn_egg': 'Hellhound Spawn Egg',
	'subtitles.hellhound.howl': 'Hellhound howls',
});
// howl1-3.ogg come from tools/make_howls.sh; heard up to 64 blocks away (= Hellhounds.HOWL_RANGE)
json(path.join(ASSETS, 'sounds.json'), {
	'entity.hellhound.howl': {
		subtitle: 'subtitles.hellhound.howl',
		sounds: [1, 2, 3].map(i => ({ name: `hellhound:entity/hellhound/howl${i}`, attenuation_distance: 64 })),
	},
});
json(path.join(DATA, 'tags/item/taming_items.json'), { values: ['minecraft:blaze_rod'] });
json(path.join(DATA, 'tags/item/food.json'), { values: ['minecraft:porkchop'] });
json(path.join(DATA, 'tags/entity_type/prey.json'), { values: ['minecraft:hoglin'] });
json(path.join(DATA, 'tags/entity_type/baby_prey.json'), { values: ['minecraft:piglin'] });
// every Nether biome except soul sand valleys and basalt deltas
json(path.join(DATA, 'tags/worldgen/biome/spawns_in.json'), { values: ['minecraft:nether_wastes', 'minecraft:crimson_forest', 'minecraft:warped_forest'] });

fs.rmSync(SRC, { recursive: true, force: true });
console.log('hellhound assets written' + (PREVIEW ? '; previews in ' + PREVIEW : ''));
