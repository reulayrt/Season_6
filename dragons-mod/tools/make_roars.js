// Builds the dragons' voices (dragons 1.8.0): roars, deep rumbles, Glacius' frost shriek, growls, hurt and death sounds,
// from public-domain animal recordings (credits in assets/dragons/CREDITS.txt). Nothing here is a Minecraft sound.
//
//   node dragons-mod/tools/make_roars.js [--preview <dir>]      (run from the repo root)
//
// Needs node 18+ and an ffmpeg with libvorbis + rubberband + afftdn: Phonon's (phonon/tools/ffmpeg.exe, downloaded by
// the server the first time a Phonon song is added) has them. The recordings are downloaded into the temp folder
// (never into git); the .ogg files go to assets/dragons/sounds/entity/<dragon>/.
//
// Each sound is a stack of layers cut from the recordings. A layer is slowed down by `rate` (pitch and length together:
// a bigger animal), optionally sped back up by `tempo` without changing pitch (rubberband), filtered and placed `at`
// seconds in; `sub` adds an octave-down copy of itself under it, `sheen` a shimmering high band (chorus) for the ice.
// The mix gets `grit` (soft-clip saturation: Vorgrath's rasp), a compressor, then the room (convolution with a generated
// impulse response, see audio.js) and two long echoes, so every roar rolls round the arena. Mono 48 kHz Vorbis.
const fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');
const audio = require('./audio');

const ROOT = path.resolve(__dirname, '..', '..');
const FF = process.env.FFMPEG || path.join(ROOT, 'phonon', 'tools', 'ffmpeg.exe');
const OUT = path.join(ROOT, 'dragons-mod', 'src', 'main', 'resources', 'assets', 'dragons', 'sounds', 'entity');
const CACHE = path.join(os.tmpdir(), 'dragons_roar_src');
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'dragons_roars_'));
const pi = process.argv.indexOf('--preview'), PREVIEW = pi > 0 ? process.argv[pi + 1] : null;
const ONLY = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : null;

const NPS = 'https://www.nps.gov/nps-audiovideo/legacy/mp3/imr/avElement/';
const SOURCES = {
	// two grizzlies roaring at each other over a bison carcass (NPS & MSU Acoustic Atlas / Jennifer Jerrett, 2016)
	grizzly: NPS + 'yell-YELLgrizzlyC20160626SM303143.mp3',
	// a grizzly in a culvert trap: growls, huffs, jaw pops (NPS / Dan Bergum, 2016)
	growls: NPS + 'yell-YELLGrizzlyBearVocalizations20160520Android1.mp3',
	// bull bison bellowing (NPS / Shan Burson, 2005)
	bison: NPS + 'yell-YELLMM8K2005918Bison.mp3',
	bison2: NPS + 'yell-YELLMM8K2005914Bison.mp3',
	// bull elk bugling (NPS / Neal Herbert, 2013)
	elk: NPS + 'yell-ElkBugle1.mp3',
	elk2: NPS + 'yell-ElkBugle2.mp3',
	// American alligator bellowing (U.S. Fish and Wildlife Service, Wikimedia Commons, PD-USGov-FWS)
	gator: 'https://upload.wikimedia.org/wikipedia/commons/1/1a/Alligatorbellow1.ogg',
	// a male lion roaring in captivity (Wikimedia Commons user த*உழவன், 2010, PD-self)
	lion: 'https://upload.wikimedia.org/wikipedia/commons/7/7d/Lion_raring-sound1TamilNadu178.ogg',
};
const NOISY = new Set(['lion', 'gator']); // background hiss / crowd: spectral denoise before use
const CLICKY = new Set(['grizzly', 'growls', 'gator']); // bones cracking, jaw pops: declick

// cuts (seconds in the source)
const C = {
	roarA1: ['grizzly', 9.10, 12.15], roarA2: ['grizzly', 12.62, 14.20], roarA: ['grizzly', 9.10, 14.20],
	roarB1: ['grizzly', 25.55, 28.26], roarB2: ['grizzly', 29.40, 31.92], roarB: ['grizzly', 25.55, 31.92],
	roarC: ['grizzly', 47.70, 50.42],
	snarlB: ['grizzly', 25.70, 26.55], snarlC: ['grizzly', 49.84, 50.42], snarlA: ['grizzly', 10.48, 11.20],
	growl1: ['growls', 42.70, 44.62], growl2: ['growls', 44.55, 46.80], growl3: ['growls', 66.40, 68.95], growl4: ['growls', 69.35, 72.30],
	lion1: ['lion', 0.44, 2.20], lion2: ['lion', 4.88, 6.46], lionBark: ['lion', 4.88, 5.62], lionBark2: ['lion', 0.44, 1.20],
	gator1: ['gator', 1.60, 4.08], gator2: ['gator', 7.96, 10.92], gator3: ['gator', 14.16, 17.16],
	bellow1: ['bison', 6.18, 7.34], bellow2: ['bison', 9.66, 10.74], bellow3: ['bison', 26.18, 27.90],
	grunt1: ['bison2', 1.62, 2.86], grunt2: ['bison2', 5.54, 6.26],
	bugle: ['elk', 2.90, 5.62], bugle2: ['elk2', 12.86, 16.18],
};

const L = (cut, o = {}) => ({ cut, rate: 1, tempo: 1, gain: 1, at: 0, hp: 45, lp: 14000, ...o });

// --- Glacius: a cold, ringing roar with a shriek of wind in it; a vast ice hall -------------------------------------
const ICE = { room: 'ice', wet: 0.5, echo: [410, 820], echoGain: [0.3, 0.14] };
const ice = (o) => ({ ...ICE, ...o });
// --- Vorgrath: lower, slower, raspy, with a rumbling chest; a volcanic crater ----------------------------------------
const FIRE = { room: 'crater', wet: 0.45, echo: [470, 940], echoGain: [0.28, 0.12], grit: 2.2 };
const fire = (o) => ({ ...FIRE, ...o });

const SOUNDS = {
	// roar(): the main roar (one designed composite, no longer three stacked vanilla sounds)
	'glacius/roar1': ice({ tail: 2.8, layers: [L('roarA1', { rate: 0.78, sub: 0.38, sheen: 0.3 }), L('bugle', { rate: 0.6, hp: 650, lp: 3200, gain: 0.1, at: 0.35 })] }),
	'glacius/roar2': ice({ tail: 2.8, layers: [L('roarB1', { rate: 0.8, tempo: 1.12, sub: 0.38, sheen: 0.3 }), L('bugle2', { rate: 0.55, hp: 650, lp: 3200, gain: 0.09, at: 0.4 })] }),
	'glacius/roar3': ice({ tail: 2.8, layers: [L('roarC', { rate: 0.76, sub: 0.4, sheen: 0.3 }), L('bugle', { rate: 0.66, hp: 650, lp: 3200, gain: 0.08, at: 0.2 })] }),
	'glacius/roar4': ice({ tail: 2.8, layers: [L('lion1', { rate: 0.62, sub: 0.35, sheen: 0.32 }), L('roarA2', { rate: 0.72, gain: 0.45, at: 0.3, lp: 3000 })] }),
	// roar(): a deep chest rumble rolling under the roar (pitchless texture, so any roar1-4 pairs with it)
	'glacius/roar_deep1': ice({ wet: 0.42, tail: 2.5, layers: [L('gator2', { rate: 0.6, tempo: 1.3, lp: 520, sub: 0.3, fadeIn: 0.25 })] }),
	'glacius/roar_deep2': ice({ wet: 0.42, tail: 2.5, layers: [L('gator3', { rate: 0.58, tempo: 1.3, lp: 520, sub: 0.3, fadeIn: 0.25 })] }),
	// the gust's shriek: a piercing frost cry
	'glacius/roar_ice1': ice({ wet: 0.55, tail: 3.0, layers: [L('bugle2', { rate: 0.62, hp: 220, sheen: 0.35 }), L('lion1', { rate: 0.85, hp: 380, gain: 0.5 })] }),
	'glacius/roar_ice2': ice({ wet: 0.55, tail: 3.0, layers: [L('bugle', { rate: 0.58, hp: 220, sheen: 0.35 }), L('lion2', { rate: 0.85, hp: 380, gain: 0.45, at: 0.15 })] }),
	// ambient + move tells
	'glacius/growl1': ice({ wet: 0.3, tail: 1.3, layers: [L('growl1', { rate: 0.8, sub: 0.25, sheen: 0.18 })] }),
	'glacius/growl2': ice({ wet: 0.3, tail: 1.3, layers: [L('growl2', { rate: 0.78, sub: 0.25, sheen: 0.18 })] }),
	'glacius/growl3': ice({ wet: 0.3, tail: 1.3, layers: [L('growl4', { rate: 0.8, sub: 0.25, sheen: 0.18 })] }),
	'glacius/growl4': ice({ wet: 0.3, tail: 1.3, layers: [L('gator1', { rate: 0.8, lp: 1400, sub: 0.25 })] }),
	// hurt: short snarls (play up to twice a second)
	'glacius/hurt1': ice({ room: 'close', wet: 0.22, tail: 0.7, echo: null, layers: [L('snarlB', { rate: 0.8, sub: 0.3, sheen: 0.2 })] }),
	'glacius/hurt2': ice({ room: 'close', wet: 0.22, tail: 0.7, echo: null, layers: [L('snarlC', { rate: 0.8, sub: 0.3, sheen: 0.2 })] }),
	'glacius/hurt3': ice({ room: 'close', wet: 0.22, tail: 0.7, echo: null, layers: [L('grunt2', { rate: 0.85, sub: 0.2, sheen: 0.2 })] }),
	'glacius/hurt4': ice({ room: 'close', wet: 0.22, tail: 0.7, echo: null, layers: [L('lionBark', { rate: 0.75, sub: 0.3, sheen: 0.2 })] }),
	// death: the long roar, sinking into a rumble, a long ringing tail
	'glacius/death': ice({ wet: 0.6, tail: 3.5, fadeLast: 3.0, layers: [
		L('roarB', { rate: 0.8, tempo: 1.25, sub: 0.4, sheen: 0.3 }), L('gator3', { rate: 0.55, lp: 420, gain: 0.5, at: 2.6 }),
		L('bugle', { rate: 0.5, hp: 500, gain: 0.1, at: 0.6 })] }),

	'vorgrath/roar1': fire({ tail: 2.6, layers: [L('roarB1', { rate: 0.66, tempo: 1.25, sub: 0.5 }), L('gator2', { rate: 0.7, lp: 450, gain: 0.45 })] }),
	'vorgrath/roar2': fire({ tail: 2.6, layers: [L('roarA1', { rate: 0.66, tempo: 1.05, sub: 0.5 }), L('gator1', { rate: 0.7, lp: 450, gain: 0.45 })] }),
	'vorgrath/roar3': fire({ tail: 2.6, layers: [L('lion2', { rate: 0.55, sub: 0.45 }), L('roarA2', { rate: 0.62, gain: 0.45, at: 0.3, lp: 2500 })] }),
	'vorgrath/roar4': fire({ tail: 2.6, layers: [L('roarC', { rate: 0.64, sub: 0.5 }), L('bellow3', { rate: 0.6, gain: 0.5, lp: 1200 })] }),
	'vorgrath/roar_deep1': fire({ wet: 0.4, tail: 2.4, grit: 1.5, layers: [L('gator3', { rate: 0.5, tempo: 1.3, lp: 380, sub: 0.3, fadeIn: 0.25 }), L('bellow1', { rate: 0.5, lp: 600, gain: 0.6 })] }),
	'vorgrath/roar_deep2': fire({ wet: 0.4, tail: 2.4, grit: 1.5, layers: [L('gator2', { rate: 0.5, tempo: 1.3, lp: 380, sub: 0.3, fadeIn: 0.25 }), L('bellow2', { rate: 0.5, lp: 600, gain: 0.6, at: 0.4 })] }),
	'vorgrath/growl1': fire({ wet: 0.3, tail: 1.2, layers: [L('growl1', { rate: 0.66, sub: 0.3 })] }),
	'vorgrath/growl2': fire({ wet: 0.3, tail: 1.2, layers: [L('growl3', { rate: 0.66, sub: 0.3 })] }),
	'vorgrath/growl3': fire({ wet: 0.3, tail: 1.2, layers: [L('bellow2', { rate: 0.6, sub: 0.3 })] }),
	'vorgrath/growl4': fire({ wet: 0.3, tail: 1.2, layers: [L('bellow3', { rate: 0.62, sub: 0.3 })] }),
	'vorgrath/hurt1': fire({ room: 'close', wet: 0.2, tail: 0.7, echo: null, layers: [L('grunt1', { rate: 0.7, sub: 0.3 })] }),
	'vorgrath/hurt2': fire({ room: 'close', wet: 0.2, tail: 0.7, echo: null, layers: [L('grunt2', { rate: 0.68, sub: 0.3 })] }),
	'vorgrath/hurt3': fire({ room: 'close', wet: 0.2, tail: 0.7, echo: null, layers: [L('snarlC', { rate: 0.66, sub: 0.35 })] }),
	'vorgrath/hurt4': fire({ room: 'close', wet: 0.2, tail: 0.7, echo: null, layers: [L('lionBark2', { rate: 0.6, sub: 0.35 })] }),
	'vorgrath/death': fire({ wet: 0.6, tail: 3.5, fadeLast: 3.0, grit: 1.8, layers: [
		L('roarB', { rate: 0.64, tempo: 1.45, sub: 0.5 }), L('gator3', { rate: 0.5, lp: 380, gain: 0.55, at: 2.2 })] }),
};

const num = (v) => +v.toFixed(4);

async function fetchSources() {
	fs.mkdirSync(CACHE, { recursive: true });
	for (const [k, url] of Object.entries(SOURCES)) {
		const wav = path.join(CACHE, k + '.wav');
		if (fs.existsSync(wav)) continue;
		const raw = path.join(CACHE, k + path.extname(url));
		if (!fs.existsSync(raw)) {
			const res = await fetch(url, { headers: { 'User-Agent': 'Season6ModTools/1.0 (hobby game-mod asset script)' } });
			if (!res.ok) throw new Error(`${url}: ${res.status}`);
			fs.writeFileSync(raw, Buffer.from(await res.arrayBuffer()));
			await new Promise((r) => setTimeout(r, 1500));
		}
		const af = [NOISY.has(k) && 'afftdn=nf=-45:nr=14', CLICKY.has(k) && 'adeclick'].filter(Boolean), dn = af.length ? ['-af', af.join(',')] : [];
		ff(['-i', raw, ...dn, '-ac', '1', '-ar', '48000', '-c:a', 'pcm_s16le', wav]);
		console.log('source', k);
	}
}

function ff(args) {
	execFileSync(FF, ['-hide_banner', '-loglevel', 'error', '-y', ...args], { stdio: ['ignore', 'inherit', 'inherit'] });
}

function build(name, s) {
	const inputs = [], chains = [], mix = [];
	let len = 0;
	s.layers.forEach((l, i) => {
		const [src, from, to] = C[l.cut];
		inputs.push('-i', path.join(CACHE, src + '.wav'));
		const dur = (to - from) / l.rate / l.tempo;
		len = Math.max(len, l.at + dur);
		const fin = l.fadeIn ?? 0.03, fout = Math.min(0.3, (to - from) / 4);
		let c = `[${i}:a]atrim=${from}:${to},asetpts=PTS-STARTPTS,highpass=f=${l.hp},lowpass=f=${l.lp},`
			+ `afade=t=in:d=${fin},afade=t=out:st=${num(to - from - fout)}:d=${num(fout)},`
			+ `asetrate=${Math.round(48000 * l.rate)},aresample=48000`;
		if (l.tempo !== 1) c += `,rubberband=tempo=${l.tempo}`;
		c += `,volume=${l.gain}`;
		const parts = [`m${i}`];
		if (l.sub) parts.push(`s${i}`);
		if (l.sheen) parts.push(`h${i}`);
		if (parts.length > 1) {
			c += `,asplit=${parts.length}${parts.map((p) => `[${p}]`).join('')}`;
			chains.push(c);
			if (l.sub) chains.push(`[s${i}]rubberband=pitch=0.5,lowpass=f=260,volume=${l.sub}[sub${i}]`);
			if (l.sheen) chains.push(`[h${i}]highpass=f=2200,chorus=0.6:0.9:50|61|73:0.4|0.32|0.28:0.25|0.4|0.3:2|1.3|0.7,volume=${l.sheen * 2.2}[sh${i}]`);
			const outs = [`[m${i}]`, l.sub ? `[sub${i}]` : '', l.sheen ? `[sh${i}]` : ''].join('');
			chains.push(`${outs}amix=inputs=${parts.length}:normalize=0:duration=longest,adelay=${Math.round(l.at * 1000)}[L${i}]`);
		} else {
			chains.push(`${c},adelay=${Math.round(l.at * 1000)}[L${i}]`);
		}
		mix.push(`[L${i}]`);
	});
	const irFile = path.join(TMP, s.room + '.wav');
	if (!fs.existsSync(irFile)) audio.ir(irFile, s.room);
	const n = s.layers.length;
	inputs.push('-i', irFile);
	const total = num(len + s.tail);
	let g = `${mix.join('')}amix=inputs=${n}:normalize=0:duration=longest`;
	if (s.grit) g += `,volume=${s.grit},asoftclip=type=atan,volume=${num(0.9 / Math.atan(s.grit))}`;
	g += `,acompressor=threshold=0.18:ratio=3:attack=6:release=220:makeup=1.6,apad=pad_dur=${s.tail + 0.5},asplit=2[dry][wi]`;
	chains.push(g);
	chains.push(`[${n}:a]aresample=48000[ir]`);
	chains.push(`[wi][ir]afir=gtype=none[wet]`);
	let o = `[dry][wet]amix=inputs=2:weights='1 ${s.wet}':normalize=0`;
	if (s.echo) o += `,aecho=0.9:0.9:${s.echo.join('|')}:${s.echoGain.join('|')}`;
	const fadeLast = s.fadeLast ?? Math.min(1.2, s.tail);
	o += `,atrim=0:${total},afade=t=out:st=${num(total - fadeLast)}:d=${fadeLast},aformat=channel_layouts=mono[o]`;
	chains.push(o);
	const raw = path.join(TMP, name.replace('/', '_') + '.raw.wav'), wav = raw.replace('.raw', '');
	ff([...inputs, '-filter_complex', chains.join(';'), '-map', '[o]', '-c:a', 'pcm_f32le', '-ar', '48000', raw]);
	const stats = audio.norm(raw, wav, 0.89);
	const ogg = path.join(OUT, name + '.ogg');
	fs.mkdirSync(path.dirname(ogg), { recursive: true });
	ff(['-i', wav, '-ac', '1', '-c:a', 'libvorbis', '-q:a', '5', ogg]);
	console.log(`${name.padEnd(22)} ${stats}, ${(fs.statSync(ogg).size / 1024).toFixed(0)} KB`);
	if (PREVIEW) {
		fs.mkdirSync(PREVIEW, { recursive: true });
		fs.copyFileSync(wav, path.join(PREVIEW, path.basename(wav)));
		ff(['-i', wav, '-filter_complex', 'aresample=12000,showspectrumpic=s=700x220:legend=1:fscale=lin:color=intensity:scale=log', path.join(PREVIEW, path.basename(wav, '.wav') + '.png')]);
	}
}

(async () => {
	await fetchSources();
	for (const [name, s] of Object.entries(SOUNDS)) if (!ONLY || name.includes(ONLY)) build(name, s);
	fs.rmSync(TMP, { recursive: true, force: true });
})().catch((e) => { console.error(e); process.exit(1); });
