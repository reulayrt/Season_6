// Builds the dragons' voices (dragons 1.8.0, howling chamber version 1.9.0, Mythrax 1.10.0, his new voice + calmer hurt sounds 1.11.0, the pets 1.12.0): roars, deep rumbles, Glacius' frost shriek, growls, hurt and death sounds, and the hatchlings' (Fire Drake, young Glacius / Vorgrath / Mythrax: short and dry, no chamber),
// from public-domain animal and thunder recordings (credits in assets/dragons/CREDITS.txt). Nothing here is a Minecraft sound.
// The reverb rooms' noise comes from audio.rng since 1.11.0 (the generator before it fell into short cycles: its noise
// was a comb of tones, ~9 dB over the rest, mostly high). Glacius' and Vorgrath's files, apart from Glacius' hurt*, were
// last built with the old one: rebuilding them now gives slightly cleaner tails, not the same files.
//
//   node dragons-mod/tools/make_roars.js [--preview <dir>] [--only <name>]      (run from the repo root)
//
// Needs node 18+ and an ffmpeg with libvorbis + rubberband + afftdn: Phonon's (phonon/tools/ffmpeg.exe, downloaded by
// the server the first time a Phonon song is added) has them. The recordings are downloaded into the temp folder
// (never into git); the .ogg files go to assets/dragons/sounds/entity/<dragon>/.
//
// Each sound is a stack of layers cut from the recordings (see L below): Glacius' lead is a slowed elk bugle (a rising,
// keening wail), Vorgrath's a slowed grizzly / lion roar; wolf packs howl under both. The mix gets `grit` (soft-clip
// saturation: Vorgrath's rasp), a compressor, then the chamber (convolution with a generated impulse response: walls,
// a long tail and narrow bands that ring on, see audio.js) and a run of echoes off the far walls, each later and darker,
// so every roar rolls round the arena. Mono 48 kHz Vorbis. `--only <name>` builds the sounds whose name contains it.
const fs = require('fs'), os = require('os'), path = require('path');
const audio = require('./audio');
const { CACHE, ff, fetchSources } = require('./sources');

const ROOT = path.resolve(__dirname, '..', '..');
const OUT = path.join(ROOT, 'dragons-mod', 'src', 'main', 'resources', 'assets', 'dragons', 'sounds', 'entity');
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'dragons_roars_'));
const pi = process.argv.indexOf('--preview'), PREVIEW = pi > 0 ? process.argv[pi + 1] : null;
const ONLY = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : null;

// the recordings: tools/sources.js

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
	// bugles: a whistle rising from ~1 kHz to 2.1-2.4 kHz and holding (stopped before the grunts that follow)
	wailA: ['elkrut', 72.10, 73.78], wailB: ['elkrut', 196.80, 198.58],
	squealA: ['elkrut', 72.15, 72.80], squealB: ['elkrut', 196.85, 197.50],
	// wolf pack howls (several voices, 300 Hz - 1.2 kHz), one wolf's howl (600 Hz falling to 370 Hz)
	chorus1: ['wolves', 22.00, 25.00], chorus2: ['wolves', 34.00, 37.00], chorus3: ['wolves', 46.50, 49.50],
	chorus4: ['wolves', 64.50, 67.50], chorus5: ['wolves', 76.00, 79.00], howl: ['wolf', 3.45, 6.60],
	// bald eagle screams: each a whistle rising ~3.0 to 3.9 kHz with harmonics, half a second (Mythrax: slowed into a hoarse screech)
	screech1: ['eagle', 4.36, 4.90], screech2: ['eagle', 5.10, 5.62], screech3: ['eagle', 25.40, 25.94], screech4: ['eagle', 26.08, 26.62],
	// thunder: booms (a sharp onset, then the roll) and long rolls; used under ~420 Hz only, where the rain they were recorded in is quiet
	boomA: ['thunder', 2.70, 6.20], boomB: ['thunder2', 6.50, 9.00], boomC: ['thunder2', 10.30, 12.00],
	rollA: ['thunder3', 11.30, 16.00], rollB: ['thunder3', 24.00, 27.00], rollC: ['thunder3', 18.00, 22.00],
};

/**
 * A layer: `cut` at `gain` (relative to the other layers: every cut is first brought to the same active level),
 * slowed by `rate` (pitch and length together), sped back up by `tempo` (rubberband, pitch kept), filtered, placed
 * `at` seconds in; `sub` an octave-down copy under it, `sheen` a shimmering chorus on its highs.
 */
const L = (cut, o = {}) => ({ cut, rate: 1, tempo: 1, gain: 1, at: 0, hp: 45, lp: 14000, ...o });

// --- Glacius: high and keening: a rising, howling wail (elk bugles slowed down) over a roar, wolves howling with
// her, all in a vast ice chamber: a long bright tail, whistling bands that ring on, echoes off the far walls ------
const ICE = { room: 'ice', wet: 0.85, echo: [[270, 0.42, 7000], [560, 0.3, 5000], [830, 0.21, 3800], [1140, 0.14, 2800], [1490, 0.09, 2100]] };
const ice = (o) => ({ ...ICE, ...o });
// --- Vorgrath: low, slow, raspy, wolves howling far below his roar; a volcanic chamber: a long dark tail, low
// moaning bands, echoes off the rock -----------------------------------------------------------------------------
const FIRE = { room: 'crater', wet: 0.8, grit: 2.2, echo: [[330, 0.4, 3200], [690, 0.27, 2400], [1040, 0.18, 1800], [1420, 0.11, 1400]] };
const fire = (o) => ({ ...FIRE, ...o });
// --- Mythrax (1.11.0): fierce and fast: a grizzly / lion roar barely slowed, a raptor's scream in it (a bald eagle
// slowed into a hoarse screech), real thunder rolling under it and after it; open storm sky: a shorter tail, rolling
// echoes. (1.10.0 put an electric buzz on him: bit-crushed, chopped, frequency-shifted copies; it sounded robotic.)
const STORM = { room: 'storm', wet: 0.55, grit: 1.4, echo: [[380, 0.36, 2600], [820, 0.26, 1700], [1350, 0.18, 1200], [2000, 0.12, 900], [2700, 0.07, 700]] };
const storm = (o) => ({ ...STORM, ...o });
const tempest = (o) => ({ ...STORM, room: 'tempest', ...o }); // his roars (1.18.0)
const SCREECH = { hp: 500, lp: 7000, fadeOut: 0.12 }; // a slowed eagle scream: rain and rumble cut
const BOOM = { hp: 30, lp: 420, fadeIn: 0.04, fadeOut: 0.9 }; // thunder: the boom and roll, not the rain
const DRAKE_WAIL = { hp: 250, lp: 5000, fadeOut: 0.3 }; // Mythrax (1.18.0): a bugle slowed into a brassy, hoarse wail, no shimmer
// growls and hurt sounds come often: the same chamber, less of it, fewer echoes
const short = (preset, o) => ({ ...preset, echo: preset.echo.slice(0, 2), ...o });

const WAIL = { hp: 380, lp: 9000, sheen: 0.3 }; // a slowed bugle: rumble and lake hiss cut, shimmer on top
// the hatchlings: little room (a few close reflections), no echoes, a short tail
const PET = { room: 'near', wet: 0.22, tail: 0.35, fadeLast: 0.3, echo: [] };
const pet = (o) => ({ ...PET, ...o });
const SOUNDS = {
	// roar(): her roar, the wail leading
	'glacius/roar1': ice({ tail: 4.6, layers: [L('wailA', { ...WAIL, rate: 0.55 }), L('roarA1', { rate: 0.9, gain: 0.5, sub: 0.25, lp: 7000 }), L('chorus1', { fadeOut: 0.8, rate: 0.8, hp: 250, gain: 0.32, at: 0.35, fadeIn: 0.5 })] }),
	'glacius/roar2': ice({ tail: 4.6, layers: [L('wailB', { ...WAIL, rate: 0.52 }), L('roarB1', { rate: 0.92, tempo: 1.1, gain: 0.5, sub: 0.25, lp: 7000 }), L('chorus2', { fadeOut: 0.8, rate: 0.8, hp: 250, gain: 0.32, at: 0.3, fadeIn: 0.5 })] }),
	'glacius/roar3': ice({ tail: 4.6, layers: [L('bugle', { ...WAIL, rate: 0.62 }), L('lion1', { rate: 0.82, gain: 0.5, sub: 0.25, lp: 7000 }), L('chorus3', { fadeOut: 0.8, rate: 0.78, hp: 250, gain: 0.3, at: 0.4, fadeIn: 0.5 })] }),
	'glacius/roar4': ice({ tail: 4.6, layers: [L('bugle2', { ...WAIL, rate: 0.6, tempo: 1.15 }), L('roarC', { rate: 0.88, gain: 0.5, sub: 0.25, lp: 7000 }), L('howl', { fadeOut: 0.8, rate: 0.85, hp: 250, gain: 0.4, at: 0.3 })] }),
	// roar(): the chamber howling back under it: wolves slowed into a deep, keening moan, a faint rumble
	'glacius/roar_deep1': ice({ wet: 0.9, tail: 4.2, layers: [L('chorus4', { fadeOut: 0.8, rate: 0.62, tempo: 1.2, hp: 120, lp: 3500, fadeIn: 0.6 }), L('gator2', { rate: 0.6, tempo: 1.3, lp: 480, gain: 0.35, fadeIn: 0.3 })] }),
	'glacius/roar_deep2': ice({ wet: 0.9, tail: 4.2, layers: [L('chorus5', { fadeOut: 0.8, rate: 0.62, tempo: 1.2, hp: 120, lp: 3500, fadeIn: 0.6 }), L('gator3', { rate: 0.58, tempo: 1.3, lp: 480, gain: 0.35, fadeIn: 0.3 })] }),
	// the gust's shriek: higher still, piercing
	'glacius/roar_ice1': ice({ tail: 4.6, layers: [L('wailA', { ...WAIL, rate: 0.7, sheen: 0.45 }), L('lion1', { rate: 0.95, hp: 380, gain: 0.35 })] }),
	'glacius/roar_ice2': ice({ tail: 4.6, layers: [L('wailB', { ...WAIL, rate: 0.68, sheen: 0.45 }), L('lion2', { rate: 0.95, hp: 380, gain: 0.35, at: 0.1 })] }),
	// ambient + move tells: higher growls with a thin keen over them
	'glacius/growl1': short(ICE, { wet: 0.6, tail: 2.4, layers: [L('growl1', { rate: 1.0, hp: 140, sheen: 0.35, lp: 8000 }), L('squealA', { ...WAIL, rate: 0.6, gain: 0.45, at: 0.25 })] }),
	'glacius/growl2': short(ICE, { wet: 0.6, tail: 2.4, layers: [L('growl2', { rate: 1.0, hp: 140, sheen: 0.35, lp: 8000 }), L('squealB', { ...WAIL, rate: 0.6, gain: 0.45, at: 0.3 })] }),
	'glacius/growl3': short(ICE, { wet: 0.6, tail: 2.4, layers: [L('growl4', { rate: 1.0, hp: 140, sheen: 0.35, lp: 8000 }), L('squealA', { ...WAIL, rate: 0.55, gain: 0.4, at: 0.4 })] }),
	'glacius/growl4': short(ICE, { wet: 0.6, tail: 2.4, layers: [L('gator1', { rate: 1.0, hp: 140, lp: 2500, sheen: 0.25 }), L('squealB', { ...WAIL, rate: 0.55, gain: 0.45, at: 0.2 })] }),
	// hurt (1.11.0): a snarl with a little frost shimmer and only a faint keen, short, little room (1.9.0's were shrieks at
	// ~1.6 kHz with a long tail, and vanilla played one on every hit: up to twice a second; now at most one every 4-6 s)
	'glacius/hurt1': short(ICE, { wet: 0.32, tail: 1.0, fadeLast: 0.8, echo: ICE.echo.slice(0, 1), layers: [L('snarlB', { rate: 0.95, sheen: 0.2, lp: 7000 }), L('squealA', { ...WAIL, rate: 0.6, gain: 0.2, at: 0.05 })] }),
	'glacius/hurt2': short(ICE, { wet: 0.32, tail: 1.0, fadeLast: 0.8, echo: ICE.echo.slice(0, 1), layers: [L('snarlC', { rate: 0.95, sheen: 0.2, lp: 7000 }), L('squealB', { ...WAIL, rate: 0.6, gain: 0.2, at: 0.05 })] }),
	'glacius/hurt3': short(ICE, { wet: 0.32, tail: 1.0, fadeLast: 0.8, echo: ICE.echo.slice(0, 1), layers: [L('lionBark', { rate: 0.92, sheen: 0.2, lp: 7000 })] }),
	'glacius/hurt4': short(ICE, { wet: 0.32, tail: 1.0, fadeLast: 0.8, echo: ICE.echo.slice(0, 1), layers: [L('snarlA', { rate: 0.95, sheen: 0.2, lp: 7000 }), L('squealA', { ...WAIL, rate: 0.55, gain: 0.16, at: 0.1 })] }),
	// death: the long keening wail, the pack howling with her, sinking into a rumble, the chamber ringing on
	'glacius/death': ice({ wet: 0.95, tail: 5.5, fadeLast: 4.0, layers: [
		L('wailB', { ...WAIL, rate: 0.42 }), L('roarB', { rate: 0.88, tempo: 1.25, gain: 0.5, sub: 0.25, lp: 7000 }),
		L('chorus4', { fadeOut: 0.8, rate: 0.72, hp: 200, gain: 0.4, at: 1.0, fadeIn: 0.8 }), L('gator3', { rate: 0.55, tempo: 1.4, lp: 420, gain: 0.35, at: 3.0 })] }),

	// Vorgrath's roar: the roar leading, a demonic pack howl far below it
	'vorgrath/roar1': fire({ tail: 4.4, layers: [L('roarB1', { rate: 0.66, tempo: 1.25, sub: 0.5 }), L('gator2', { rate: 0.7, lp: 450, gain: 0.45 }), L('chorus1', { fadeOut: 0.8, rate: 0.5, tempo: 1.6, hp: 90, lp: 1800, gain: 0.4, at: 0.4, fadeIn: 0.6 })] }),
	'vorgrath/roar2': fire({ tail: 4.4, layers: [L('roarA1', { rate: 0.66, tempo: 1.05, sub: 0.5 }), L('gator1', { rate: 0.7, lp: 450, gain: 0.45 }), L('howl', { fadeOut: 0.8, rate: 0.5, tempo: 1.3, hp: 90, lp: 1800, gain: 0.45, at: 0.3 })] }),
	'vorgrath/roar3': fire({ tail: 4.4, layers: [L('lion2', { rate: 0.55, sub: 0.45 }), L('roarA2', { rate: 0.62, gain: 0.45, at: 0.3, lp: 2500 }), L('wailB', { rate: 0.32, tempo: 1.5, hp: 200, lp: 2400, gain: 0.3, at: 0.2 }), L('chorus2', { fadeOut: 0.8, rate: 0.5, tempo: 1.6, hp: 90, lp: 1800, gain: 0.35, at: 0.5, fadeIn: 0.6 })] }),
	'vorgrath/roar4': fire({ tail: 4.4, layers: [L('roarC', { rate: 0.64, sub: 0.5 }), L('bellow3', { rate: 0.6, gain: 0.5, lp: 1200 }), L('chorus3', { fadeOut: 0.8, rate: 0.48, tempo: 1.6, hp: 90, lp: 1800, gain: 0.4, at: 0.4, fadeIn: 0.6 })] }),
	'vorgrath/roar_deep1': fire({ wet: 0.85, tail: 4.0, grit: 1.5, layers: [L('gator3', { rate: 0.5, tempo: 1.3, lp: 380, sub: 0.3, fadeIn: 0.25 }), L('bellow1', { rate: 0.5, lp: 600, gain: 0.6 }), L('chorus4', { fadeOut: 0.8, rate: 0.42, tempo: 1.8, hp: 70, lp: 1200, gain: 0.45, fadeIn: 0.6 })] }),
	'vorgrath/roar_deep2': fire({ wet: 0.85, tail: 4.0, grit: 1.5, layers: [L('gator2', { rate: 0.5, tempo: 1.3, lp: 380, sub: 0.3, fadeIn: 0.25 }), L('bellow2', { rate: 0.5, lp: 600, gain: 0.6, at: 0.4 }), L('chorus5', { fadeOut: 0.8, rate: 0.42, tempo: 1.8, hp: 70, lp: 1200, gain: 0.45, fadeIn: 0.6 })] }),
	'vorgrath/growl1': short(FIRE, { wet: 0.55, tail: 2.2, layers: [L('growl1', { rate: 0.66, sub: 0.3 })] }),
	'vorgrath/growl2': short(FIRE, { wet: 0.55, tail: 2.2, layers: [L('growl3', { rate: 0.66, sub: 0.3 })] }),
	'vorgrath/growl3': short(FIRE, { wet: 0.55, tail: 2.2, layers: [L('bellow2', { rate: 0.6, sub: 0.3 })] }),
	'vorgrath/growl4': short(FIRE, { wet: 0.55, tail: 2.2, layers: [L('bellow3', { rate: 0.62, sub: 0.3 })] }),
	'vorgrath/hurt1': short(FIRE, { wet: 0.4, tail: 1.5, fadeLast: 1.2, layers: [L('grunt1', { rate: 0.7, sub: 0.3 })] }),
	'vorgrath/hurt2': short(FIRE, { wet: 0.4, tail: 1.5, fadeLast: 1.2, layers: [L('grunt2', { rate: 0.68, sub: 0.3 })] }),
	'vorgrath/hurt3': short(FIRE, { wet: 0.4, tail: 1.5, fadeLast: 1.2, layers: [L('snarlC', { rate: 0.66, sub: 0.35 })] }),
	'vorgrath/hurt4': short(FIRE, { wet: 0.4, tail: 1.5, fadeLast: 1.2, layers: [L('lionBark2', { rate: 0.6, sub: 0.35 })] }),
	// roar(): the roar leading, the screech riding on it, thunder answering
	// 1.18.0 (Logan: more authentic and dragon-like, a little higher, between Glacius and Vorgrath): the voice leads now, a
	// grizzly / lion roar slowed between hers (0.9) and his (0.66), a bugle slowed into a brassy wail (400-900 Hz) in it, an
	// alligator's grit under it; thunder only a low bed (1.11.0's roars were 66-91% thunder under 150 Hz, the eagle screech
	// on top read as a bird). Centre ~250-400 Hz: Glacius ~550-900, Vorgrath ~100-150.
	'mythrax/roar1': tempest({ tail: 3.4, grit: 1.7, layers: [L('roarA', { rate: 0.84, tempo: 1.2, hp: 160 }), L('wailA', { ...DRAKE_WAIL, rate: 0.42, gain: 0.5, at: 0.2 }), L('gator1', { rate: 0.85, hp: 160, lp: 900, gain: 0.25 }), L('boomA', { ...BOOM, rate: 0.9, gain: 0.15, at: 0.7 })] }),
	'mythrax/roar2': tempest({ tail: 3.4, grit: 1.7, layers: [L('roarB1', { rate: 0.8, sub: 0.12, hp: 140 }), L('lion2', { rate: 0.78, gain: 0.5, at: 0.15, hp: 140, lp: 8000 }), L('wailB', { ...DRAKE_WAIL, rate: 0.42, gain: 0.45, at: 0.25 }), L('boomB', { ...BOOM, rate: 0.9, gain: 0.22, at: 0.6 })] }),
	'mythrax/roar3': tempest({ tail: 3.4, grit: 1.7, layers: [L('lion1', { rate: 0.74, sub: 0.12, hp: 140 }), L('roarA2', { rate: 0.8, gain: 0.5, at: 0.3, hp: 140 }), L('bugle', { ...DRAKE_WAIL, rate: 0.46, gain: 0.45, at: 0.1 }), L('rollA', { ...BOOM, rate: 0.9, gain: 0.2, at: 0.7 })] }),
	'mythrax/roar4': tempest({ tail: 3.4, grit: 1.7, layers: [L('roarC', { rate: 0.84, hp: 160 }), L('lionBark', { rate: 0.76, gain: 0.5, at: 0.05, hp: 140 }), L('bugle2', { ...DRAKE_WAIL, rate: 0.45, tempo: 1.1, gain: 0.45, at: 0.2 }), L('gator2', { rate: 0.85, hp: 160, lp: 900, gain: 0.22, at: 0.1 }), L('boomC', { ...BOOM, rate: 0.9, gain: 0.15, at: 0.6 })] }),
	// roar(): under it, an alligator's bellow slowed into a rolling growl over a low bed of thunder
	'mythrax/roar_deep1': tempest({ wet: 0.7, tail: 3.0, grit: 1.2, layers: [L('gator3', { rate: 0.66, tempo: 1.2, hp: 60, lp: 700, sub: 0.2, fadeIn: 0.2 }), L('rollB', { ...BOOM, rate: 0.85, gain: 0.35, fadeIn: 0.3 })] }),
	'mythrax/roar_deep2': tempest({ wet: 0.7, tail: 3.0, grit: 1.2, layers: [L('gator2', { rate: 0.66, tempo: 1.2, hp: 60, lp: 700, sub: 0.2, fadeIn: 0.2 }), L('rollC', { ...BOOM, rate: 0.85, gain: 0.35, fadeIn: 0.3 })] }),
	'mythrax/growl1': short(STORM, { wet: 0.45, tail: 2.0, layers: [L('growl1', { rate: 0.88, sub: 0.2 })] }),
	'mythrax/growl2': short(STORM, { wet: 0.45, tail: 2.0, layers: [L('growl2', { rate: 0.88, sub: 0.2 })] }),
	'mythrax/growl3': short(STORM, { wet: 0.45, tail: 2.0, layers: [L('growl3', { rate: 0.86, sub: 0.2 })] }),
	'mythrax/growl4': short(STORM, { wet: 0.45, tail: 2.0, layers: [L('growl4', { rate: 0.86, sub: 0.2 })] }),
	// hurt: short snarls, little room (at most one every 4-6 s: DragonBoss.playHurtSound)
	'mythrax/hurt1': short(STORM, { wet: 0.3, tail: 0.9, fadeLast: 0.8, echo: STORM.echo.slice(0, 1), layers: [L('snarlA', { rate: 0.9, sub: 0.15 })] }),
	'mythrax/hurt2': short(STORM, { wet: 0.3, tail: 0.9, fadeLast: 0.8, echo: STORM.echo.slice(0, 1), layers: [L('snarlB', { rate: 0.9, sub: 0.15 })] }),
	'mythrax/hurt3': short(STORM, { wet: 0.3, tail: 0.9, fadeLast: 0.8, echo: STORM.echo.slice(0, 1), layers: [L('snarlC', { rate: 0.92, sub: 0.15 })] }),
	'mythrax/hurt4': short(STORM, { wet: 0.3, tail: 0.9, fadeLast: 0.8, echo: STORM.echo.slice(0, 1), layers: [L('lionBark2', { rate: 0.85, sub: 0.15 })] }),
	// death: a last roar breaking into a long, failing screech; thunder rolling away
	'mythrax/death': storm({ wet: 0.75, tail: 4.5, fadeLast: 3.5, layers: [
		L('roarB', { rate: 0.78, tempo: 1.3, sub: 0.35 }), L('screech1', { ...SCREECH, rate: 0.27, gain: 0.45, at: 0.5, fadeOut: 0.3 }),
		L('lion2', { rate: 0.7, gain: 0.5, at: 2.6 }), L('rollA', { ...BOOM, rate: 0.8, gain: 0.8, at: 2.2 })] }),
	'vorgrath/death': fire({ wet: 0.95, tail: 5.5, fadeLast: 4.0, grit: 1.8, layers: [
		L('roarB', { rate: 0.64, tempo: 1.45, sub: 0.5 }), L('gator3', { rate: 0.5, tempo: 1.3, lp: 380, gain: 0.55, at: 2.2 }),
		L('chorus5', { fadeOut: 0.8, rate: 0.45, tempo: 1.4, hp: 80, lp: 1600, gain: 0.45, at: 0.8, fadeIn: 0.8 })] }),

	// --- the hatchlings (dragons 1.12.0): the same animals sped up (a smaller creature, higher), short, nearly dry (a
	// pet follows you about: no arena chamber, no echoes). ambient 1-3, hurt 1-2, death, roar 1-2 (hatching, level up,
	// its big moves), bite 1-2.
	// fire drake: a young, scrappy fire dragon: snarls and barks with a little rasp
	'fire_drake/ambient1': pet({ grit: 1.3, layers: [L('growl1', { rate: 1.45, lp: 9000 })] }),
	'fire_drake/ambient2': pet({ grit: 1.3, layers: [L('growl3', { rate: 1.5, lp: 9000 })] }),
	'fire_drake/ambient3': pet({ grit: 1.3, layers: [L('lionBark2', { rate: 1.45, gain: 0.8 }), L('growl2', { rate: 1.55, gain: 0.5, at: 0.3 })] }),
	'fire_drake/hurt1': pet({ grit: 1.3, layers: [L('snarlC', { rate: 1.4 })] }),
	'fire_drake/hurt2': pet({ grit: 1.3, layers: [L('lionBark', { rate: 1.4 })] }),
	'fire_drake/death': pet({ grit: 1.3, tail: 0.8, fadeLast: 1.0, layers: [L('roarB1', { rate: 1.2, tempo: 1.15 }), L('growl4', { rate: 1.3, gain: 0.5, at: 1.6 })] }),
	'fire_drake/roar1': pet({ grit: 1.4, layers: [L('roarA1', { rate: 1.3, sub: 0.15 }), L('lionBark2', { rate: 1.35, gain: 0.45 })] }),
	'fire_drake/roar2': pet({ grit: 1.4, layers: [L('lion2', { rate: 1.3, sub: 0.15 }), L('roarC', { rate: 1.35, gain: 0.45, at: 0.1 })] }),
	'fire_drake/bite1': pet({ grit: 1.3, tail: 0.2, layers: [L('snarlA', { rate: 1.6 })] }),
	'fire_drake/bite2': pet({ grit: 1.3, tail: 0.2, layers: [L('snarlB', { rate: 1.55 })] }),
	// young Vorgrath: lower and rougher than a drake, a growl of the crater in it
	'young_vorgrath/ambient1': pet({ grit: 2.0, layers: [L('growl1', { rate: 1.2, sub: 0.15 })] }),
	'young_vorgrath/ambient2': pet({ grit: 2.0, layers: [L('growl3', { rate: 1.22, sub: 0.15 })] }),
	'young_vorgrath/ambient3': pet({ grit: 2.0, layers: [L('grunt1', { rate: 1.25, sub: 0.15 }), L('growl2', { rate: 1.3, gain: 0.45, at: 0.35 })] }),
	'young_vorgrath/hurt1': pet({ grit: 2.0, layers: [L('grunt2', { rate: 1.2, sub: 0.15 })] }),
	'young_vorgrath/hurt2': pet({ grit: 2.0, layers: [L('snarlC', { rate: 1.15, sub: 0.15 })] }),
	'young_vorgrath/death': pet({ grit: 2.0, tail: 0.8, fadeLast: 1.0, layers: [L('roarB1', { rate: 1.02, tempo: 1.2, sub: 0.2 }), L('gator1', { rate: 1.0, lp: 600, gain: 0.45, at: 1.4 })] }),
	'young_vorgrath/roar1': pet({ grit: 2.0, layers: [L('roarB1', { rate: 1.08, tempo: 1.1, sub: 0.25 }), L('gator2', { rate: 1.1, lp: 600, gain: 0.35 })] }),
	'young_vorgrath/roar2': pet({ grit: 2.0, layers: [L('lion2', { rate: 1.05, sub: 0.25 }), L('roarA2', { rate: 1.1, gain: 0.45, at: 0.2 })] }),
	'young_vorgrath/bite1': pet({ grit: 2.0, tail: 0.2, layers: [L('snarlA', { rate: 1.35, sub: 0.1 })] }),
	'young_vorgrath/bite2': pet({ grit: 2.0, tail: 0.2, layers: [L('snarlC', { rate: 1.3, sub: 0.1 })] }),
	// young Glacius: high and keening like her: elk squeals as chirps, a little wail in the roar, frost shimmer
	'young_glacius/ambient1': pet({ layers: [L('squealA', { ...WAIL, rate: 1.0, sheen: 0.2 })] }),
	'young_glacius/ambient2': pet({ layers: [L('squealB', { ...WAIL, rate: 1.06, sheen: 0.2 })] }),
	'young_glacius/ambient3': pet({ layers: [L('growl2', { rate: 1.5, hp: 160, sheen: 0.2, gain: 0.6 }), L('squealA', { ...WAIL, rate: 0.95, gain: 0.7, at: 0.2 })] }),
	'young_glacius/hurt1': pet({ layers: [L('snarlB', { rate: 1.35, sheen: 0.15 }), L('squealA', { ...WAIL, rate: 1.0, gain: 0.3 })] }),
	'young_glacius/hurt2': pet({ layers: [L('lionBark', { rate: 1.35, sheen: 0.15 }), L('squealB', { ...WAIL, rate: 1.0, gain: 0.25, at: 0.05 })] }),
	'young_glacius/death': pet({ tail: 0.9, fadeLast: 1.1, layers: [L('wailB', { ...WAIL, rate: 0.8, tempo: 1.2 }), L('roarB1', { rate: 1.25, tempo: 1.25, gain: 0.4 })] }),
	'young_glacius/roar1': pet({ layers: [L('wailA', { ...WAIL, rate: 0.85, tempo: 1.25 }), L('roarA1', { rate: 1.3, gain: 0.45, lp: 7000 })] }),
	'young_glacius/roar2': pet({ layers: [L('bugle', { ...WAIL, rate: 0.9, tempo: 1.3 }), L('lion1', { rate: 1.25, gain: 0.45, lp: 7000 })] }),
	'young_glacius/bite1': pet({ tail: 0.2, layers: [L('snarlA', { rate: 1.6, sheen: 0.15 })] }),
	'young_glacius/bite2': pet({ tail: 0.2, layers: [L('snarlB', { rate: 1.55, sheen: 0.15 })] }),
	// young Mythrax: quick and sharp: a snarl with a hoarse eagle squawk, a far rumble of thunder in the roar
	'young_mythrax/ambient1': pet({ grit: 1.2, layers: [L('screech1', { ...SCREECH, rate: 0.72, gain: 0.7 })] }),
	'young_mythrax/ambient2': pet({ grit: 1.2, layers: [L('growl2', { rate: 1.4 }), L('screech3', { ...SCREECH, rate: 0.75, gain: 0.35, at: 0.2 })] }),
	'young_mythrax/ambient3': pet({ grit: 1.2, layers: [L('screech4', { ...SCREECH, rate: 0.68, gain: 0.7 })] }),
	'young_mythrax/hurt1': pet({ grit: 1.2, layers: [L('snarlC', { rate: 1.4 }), L('screech2', { ...SCREECH, rate: 0.8, gain: 0.3 })] }),
	'young_mythrax/hurt2': pet({ grit: 1.2, layers: [L('lionBark2', { rate: 1.4 }), L('screech1', { ...SCREECH, rate: 0.8, gain: 0.25 })] }),
	'young_mythrax/death': pet({ grit: 1.2, tail: 0.8, fadeLast: 1.1, layers: [L('roarB1', { rate: 1.15, tempo: 1.2 }), L('screech1', { ...SCREECH, rate: 0.55, gain: 0.4, at: 0.6 }), L('boomC', { ...BOOM, rate: 1.0, gain: 0.3, at: 1.0 })] }),
	'young_mythrax/roar1': pet({ grit: 1.3, layers: [L('roarA1', { rate: 1.25, sub: 0.1 }), L('screech1', { ...SCREECH, rate: 0.6, gain: 0.4, at: 0.15 }), L('boomC', { ...BOOM, rate: 1.0, gain: 0.35, at: 0.5 })] }),
	'young_mythrax/roar2': pet({ grit: 1.3, layers: [L('roarC', { rate: 1.25, sub: 0.1 }), L('screech4', { ...SCREECH, rate: 0.62, gain: 0.4, at: 0.2 }), L('boomB', { ...BOOM, rate: 1.0, gain: 0.35, at: 0.45 })] }),
	'young_mythrax/bite1': pet({ grit: 1.2, tail: 0.2, layers: [L('snarlA', { rate: 1.65 })] }),
	'young_mythrax/bite2': pet({ grit: 1.2, tail: 0.2, layers: [L('snarlB', { rate: 1.6 })] }),
};

/** Every cut is brought to this active level before its layer's gain, so gains mean the same for every source. */
const LEVEL = -20;
const levels = {};
function cutGain(cut, hp) {
	if (!(cut in levels)) {
		const [src, from, to] = C[cut];
		levels[cut] = audio.level(path.join(CACHE, src + '.wav'), from, to, Math.max(hp, 120));
	}
	return Math.pow(10, (LEVEL - levels[cut]) / 20);
}

const num = (v) => +v.toFixed(4);

function build(name, s) {
	const inputs = [], chains = [], mix = [];
	let len = 0;
	s.layers.forEach((l, i) => {
		const [src, from, to] = C[l.cut];
		inputs.push('-i', path.join(CACHE, src + '.wav'));
		const dur = (to - from) / l.rate / l.tempo;
		len = Math.max(len, l.at + dur);
		const fin = l.fadeIn ?? 0.03, fout = Math.min(l.fadeOut ?? Math.min(0.3, (to - from) / 4), to - from);
		let c = `[${i}:a]atrim=${from}:${to},asetpts=PTS-STARTPTS,highpass=f=${l.hp},lowpass=f=${l.lp},`
			+ `afade=t=in:d=${fin},afade=t=out:st=${num(to - from - fout)}:d=${num(fout)},`
			+ `asetrate=${Math.round(48000 * l.rate)},aresample=48000`;
		if (l.tempo !== 1) c += `,rubberband=tempo=${l.tempo},asetpts=N/SR/TB`; // rubberband's timestamps are off: renumber
		c += `,volume=${num(l.gain * cutGain(l.cut, l.hp))}`;
		const parts = [`m${i}`];
		if (l.sub) parts.push(`s${i}`);
		if (l.sheen) parts.push(`h${i}`);
		if (parts.length > 1) {
			c += `,asplit=${parts.length}${parts.map((p) => `[${p}]`).join('')}`;
			chains.push(c);
			if (l.sub) chains.push(`[s${i}]rubberband=pitch=0.5,asetpts=N/SR/TB,lowpass=f=260,volume=${l.sub}[sub${i}]`);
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
	g += `,acompressor=threshold=0.18:ratio=3:attack=6:release=220:makeup=1.6,apad=pad_dur=${s.tail + 2},asplit=2[dry][wi]`;
	chains.push(g);
	chains.push(`[${n}:a]aresample=48000[ir]`);
	chains.push(`[wi][ir]afir=gtype=none[wet]`);
	let o = `[dry][wet]amix=inputs=2:weights='1 ${s.wet}':normalize=0`;
	const fadeLast = s.fadeLast ?? Math.min(1.2, s.tail);
	const end = `asetpts=N/SR/TB,atrim=0:${total},afade=t=out:st=${num(total - fadeLast)}:d=${fadeLast},aformat=channel_layouts=mono[o]`;
	if (s.echo && s.echo.length) {
		const k = s.echo.length;
		chains.push(`${o},asplit=${k + 1}[e0]${s.echo.map((_, j) => `[e${j + 1}]`).join('')}`);
		s.echo.forEach(([ms, g, lp], j) => chains.push(`[e${j + 1}]adelay=${ms},lowpass=f=${lp},volume=${g}[d${j + 1}]`));
		chains.push(`[e0]${s.echo.map((_, j) => `[d${j + 1}]`).join('')}amix=inputs=${k + 1}:normalize=0:duration=first,${end}`);
	} else chains.push(`${o},${end}`);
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
