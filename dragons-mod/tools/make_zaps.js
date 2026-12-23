// Mythrax's lightning sounds (dragons 1.11.0; 1.10.0 synthesized them from buzzing tones, which sounded like a robotic laser),
// and since 1.21.0 his thunder (short bursts) and his voice (roar, roar_deep, growl, hurt, death: built round the cry of
// his charge, a snarl played backwards; make_roars.js built his voice up to 1.20.0 and still builds his hatchling's).
// Run from the repo root:
//   node dragons-mod/tools/make_zaps.js [--preview <dir>]
// Writes mono 48 kHz Vorbis files into assets/dragons/sounds/entity/mythrax/ through Phonon's ffmpeg (phonon/tools/ffmpeg.exe,
// or FFMPEG=...). No tones anywhere: every sound is built from a few natural parts:
//   crack:   a close lightning crack as it physically is, a burst of shock waves (N-waves: a jump up, a ramp down, a jump back)
//            arriving thick and fast, then thinning out, with the tearing noise of their arrivals: the rip of a bolt
//   sizzle:  a forest fire crackling, sped up and with its lows cut: sparks snapping and fizzing (NPS recording)
//   blaze:   the same fire torching, slowed down: a roaring, crackling rush
//   boom:    real thunder, used below ~420 Hz only (it was recorded in the rain): the body under a strike
//   jet:     low-passed noise with a slowly wandering loudness: the roar of air torn open by the beam
//   voice:   for the blast, a grizzly's snarl slowed down like Mythrax's voice (make_roars.js), and reversed for the in-breath
// Recordings come from sources.js (downloaded into the temp folder, never into git; credits in assets/dragons/CREDITS.txt).
// Seeded, so every run gives the same sound. crackle.ogg loops (its end is crossfaded into what came just before its start).
'use strict';
const fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');
const audio = require('./audio');
const { FF, ff, fetchSources, wav } = require('./sources');

const ROOT = path.resolve(__dirname, '..', '..');
const OUT = path.join(ROOT, 'dragons-mod', 'src', 'main', 'resources', 'assets', 'dragons', 'sounds', 'entity', 'mythrax');
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'dragons_zaps_'));
const SR = 48000, TAU = Math.PI * 2;
const pi = process.argv.indexOf('--preview'), PREVIEW = pi > 0 ? process.argv[pi + 1] : null; // also keep the WAVs there
const oi = process.argv.indexOf('--only'), ONLY = oi > 0 ? process.argv[oi + 1].split(',') : null; // build only these (names starting with one of them)
if (PREVIEW) fs.mkdirSync(PREVIEW, { recursive: true });
/** Whether a group of sounds named `name`... is wanted under --only (expensive groups are skipped, not just their writes). */
const want = (name) => !ONLY || ONLY.some((o) => o.startsWith(name) || name.startsWith(o));

let rnd = audio.rng(1);
const reseed = (s) => { rnd = audio.rng(s); };
const noise = () => rnd() * 2 - 1;

/** RBJ biquad: 'lp', 'hp', 'bp' (constant peak gain). */
function biquad(type, f, q) {
	const w = TAU * f / SR, c = Math.cos(w), al = Math.sin(w) / (2 * q);
	let b0, b1, b2;
	if (type === 'lp') { b0 = (1 - c) / 2; b1 = 1 - c; b2 = (1 - c) / 2; }
	else if (type === 'hp') { b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2; }
	else { b0 = al; b1 = 0; b2 = -al; }
	const a0 = 1 + al, a1 = -2 * c, a2 = 1 - al;
	let x1 = 0, x2 = 0, y1 = 0, y2 = 0;
	return x => {
		const y = (b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
		x2 = x1; x1 = x; y2 = y1; y1 = y;
		return y;
	};
}

/** Loudness over its louder half (50 ms windows), so a clip with a quiet tail isn't boosted for it. */
function activeRms(s) {
	const W = 2400, r = [];
	for (let i = 0; i + W <= s.length; i += W) { let e = 0; for (let j = i; j < i + W; j++) e += s[j] * s[j]; r.push(e / W); }
	if (!r.length) return 1e-9;
	r.sort((a, b) => b - a);
	const k = Math.max(1, Math.ceil(r.length / 2));
	return Math.sqrt(r.slice(0, k).reduce((a, b) => a + b, 0) / k) || 1e-9;
}

let clips = 0;
/** A cut of a recording [from, to] s, filtered, resampled by rate (pitch and length together), maybe reversed; at -20 dB. */
function clip(src, from, to, { hp = 20, lp = 20000, steep = false, rate = 1, reverse = false } = {}) {
	const out = path.join(TMP, `clip${clips++}.wav`);
	const lps = steep ? `lowpass=f=${lp},lowpass=f=${lp}` : `lowpass=f=${lp}`;
	let af = `atrim=${from}:${to},asetpts=PTS-STARTPTS,highpass=f=${hp},${lps}`;
	if (rate !== 1) af += `,asetrate=${Math.round(48000 * rate)},aresample=48000`;
	if (reverse) af += ',areverse';
	ff(['-i', wav(src), '-af', af, '-ac', '1', '-c:a', 'pcm_f32le', out]);
	const { s } = audio.read(out);
	const g = 0.1 / activeRms(s);
	for (let i = 0; i < s.length; i++) s[i] *= g;
	return s;
}

/** Adds src into out from `at` seconds, times gain and env(t in out, t in src). */
function put(out, src, at, gain, env) {
	const i0 = Math.round(at * SR);
	for (let i = 0; i < src.length; i++) {
		const k = i0 + i;
		if (k < 0) continue;
		if (k >= out.length) break;
		out[k] += src[i] * gain * (env ? env(k / SR, i / SR) : 1);
	}
}

/**
 * A lightning crack: a big first shock wave, then a hail of smaller ones (each 0.2-1.6 ms: the longer the lower) arriving
 * rate0 a second and thinning out over tau, a trickle after that, all fading by `decay`; plus the tearing noise of their
 * arrivals. Peak 1.
 */
function crack(seconds, { first = 1, firstW = 0.0025, rate0 = 2500, tau = 0.08, trickle = 20, decay = 8, w = [0.0002, 0.0016],
	tear = 0.6, bright = 9000, low = 70, start = 0 } = {}) {
	const n = Math.round(seconds * SR), x = new Float32Array(n);
	const nwave = (at, a, d) => {
		const i0 = Math.round(at * SR), len = Math.max(2, Math.round(d * SR));
		for (let j = 0; j < len && i0 + j < n; j++) x[i0 + j] += a * (1 - 2 * j / len);
	};
	if (first > 0) nwave(start, first, firstW);
	for (let t = start; ;) {
		const k = t - start, lam = rate0 * Math.exp(-k / tau) + trickle * Math.exp(-k * 3) + 1e-3;
		t += -Math.log(1 - rnd()) / lam;
		if (t >= seconds) break;
		const u = rnd();
		nwave(t, (0.15 + 0.85 * u * u) * Math.exp(-(t - start) * decay) * 0.6, w[0] * Math.pow(w[1] / w[0], rnd()));
	}
	const lpN = biquad('lp', 5000, 0.7), hpN = biquad('hp', 400, 0.7), ae = 1 - Math.exp(-1 / (0.005 * SR));
	const hp = biquad('hp', low, 0.7), lp = biquad('lp', bright, 0.7);
	let e = 0, peak = 0;
	for (let i = 0; i < n; i++) {
		e += ae * (Math.abs(x[i]) - e);
		x[i] = lp(hp(x[i] + hpN(lpN(noise())) * e * tear * 3));
		peak = Math.max(peak, Math.abs(x[i]));
	}
	for (let i = 0; i < n; i++) x[i] /= peak || 1;
	return x;
}

/** Noise low-passed at f with its loudness wandering (smoothed noise, `speed` Hz), `depth` 0..1: a roaring rush. */
function jet(seconds, f, depth = 0.5, speed = 6) {
	const n = Math.round(seconds * SR), x = new Float32Array(n), lp = biquad('lp', f, 0.7), lp2 = biquad('lp', f, 0.7), hp = biquad('hp', 60, 0.7);
	const a = 1 - Math.exp(-TAU * speed / SR);
	let m = 0, m2 = 0;
	for (let i = 0; i < n; i++) {
		m += a * (noise() - m); m2 += a * (m - m2);
		x[i] = hp(lp2(lp(noise()))) * (1 - depth + depth * Math.min(2, Math.abs(m2) * 18));
	}
	const g = 0.1 / activeRms(x);
	for (let i = 0; i < n; i++) x[i] *= g;
	return x;
}

/** Smoothed noise (twice, at `speed` Hz), scaled to 0..1: an uneven flutter. */
function wander(seconds, speed) {
	const n = Math.round(seconds * SR), x = new Float32Array(n), a = 1 - Math.exp(-TAU * speed / SR);
	let m = 0, m2 = 0, lo = Infinity, hi = -Infinity;
	for (let i = 0; i < n; i++) { m += a * (noise() - m); m2 += a * (m - m2); x[i] = m2; lo = Math.min(lo, m2); hi = Math.max(hi, m2); }
	for (let i = 0; i < n; i++) x[i] = (x[i] - lo) / (hi - lo || 1);
	return x;
}

/**
 * Noise through a band-pass whose centre glides along f(t): a whoosh. A state-variable filter, retuned every sample with its
 * state kept (1.10.0 rebuilt a biquad every 64 samples, and the resets clicked 750 times a second: a buzz).
 */
function sweep(seconds, f, q = 1.2) {
	const n = Math.round(seconds * SR), x = new Float32Array(n);
	let low = 0, band = 0;
	for (let i = 0; i < n; i++) {
		const k = 2 * Math.sin(Math.PI * Math.min(f(i / SR), 7000) / SR);
		low += k * band;
		band += k * (noise() - low - band / q);
		x[i] = band;
	}
	const g = 0.1 / activeRms(x);
	for (let i = 0; i < n; i++) x[i] *= g;
	return x;
}

/** Sparse small cracks at `rate(t)` a second over the whole buffer (the arcs snapping through a beam or a build-up). */
function snaps(seconds, rate, gain = 1) {
	const n = Math.round(seconds * SR), x = new Float32Array(n);
	for (let t = 0; ;) {
		t += -Math.log(1 - rnd()) / Math.max(1e-3, rate(t));
		if (t >= seconds - 0.1) break;
		const c = crack(0.12, { first: 0.6 + 0.4 * rnd(), firstW: 0.0006 + 0.0012 * rnd(), rate0: 900, tau: 0.02, trickle: 0, decay: 30, tear: 0.4 });
		put(x, c, t, gain * (0.3 + 0.7 * rnd()));
	}
	return x;
}

/** Peak limiter: 2 ms look-ahead (the gain is down before a crack arrives), 0.3 ms attack, 60 ms release. */
function limit(s, ceiling) {
	const n = s.length, la = Math.round(0.002 * SR), need = new Float32Array(n);
	for (let i = 0; i < n; i++) need[i] = Math.min(1, ceiling / (Math.abs(s[i]) || 1e-12));
	const att = 1 - Math.exp(-1 / (0.0003 * SR)), rel = 1 - Math.exp(-1 / (0.06 * SR));
	let g = 1;
	for (let i = 0; i < n; i++) {
		let m = 1;
		for (let j = i; j < Math.min(n, i + la); j++) if (need[j] < m) m = need[j];
		g += (m < g ? att : rel) * (m - g);
		s[i] *= Math.min(g, need[i]);
	}
}

/**
 * Soft-clips the buffer (drive: tanh, so a short crack doesn't leave the body of the sound quiet), brings it to `rms` dB
 * (limiting its peaks to 0.89, a few rounds; without rms: peak-normalises it) and encodes it.
 * loop: x holds n + fade + warm samples; the body is x[warm+fade ..), its last `fade` samples blend into x[warm .. warm+fade),
 * the samples right before its start, so the end runs on into the start.
 */
function finish(name, x, { loop = false, n = x.length, fade = 0, warm = 0, drive = 0, rms: target = null } = {}) {
	if (ONLY && !ONLY.some((o) => name.startsWith(o))) return;
	let s;
	if (loop) {
		s = new Float32Array(n);
		for (let i = 0; i < n; i++) {
			const v = x[warm + fade + i];
			if (i < n - fade) { s[i] = v; continue; }
			const w = (i - (n - fade)) / fade;
			s[i] = v * Math.sqrt(1 - w) + x[warm + i - (n - fade)] * Math.sqrt(w);
		}
	} else {
		s = x;
		const f = Math.round(0.004 * SR);
		for (let i = 0; i < f; i++) s[s.length - 1 - i] *= i / f;
	}
	if (drive > 0) {
		let p0 = 0;
		for (const v of s) p0 = Math.max(p0, Math.abs(v));
		for (let i = 0; i < s.length; i++) s[i] = Math.tanh(drive * s[i] / p0) / Math.tanh(drive);
	}
	if (target !== null) for (let round = 0; round < 4; round++) {
		let e = 0;
		for (const v of s) e += v * v;
		const k = Math.pow(10, target / 20) / Math.sqrt(e / s.length);
		for (let i = 0; i < s.length; i++) s[i] *= k;
		if (!loop) { limit(s, 0.89); continue; }
		// a loop is limited as two copies back to back, keeping the second, so its start carries on from its end
		const two = new Float32Array(2 * s.length);
		two.set(s); two.set(s, s.length);
		limit(two, 0.89);
		s = two.slice(s.length);
	}
	let peak = 0, sum = 0;
	for (const v of s) { peak = Math.max(peak, Math.abs(v)); sum += v * v; }
	const g = 0.89 / peak;
	let end = s.length;
	for (let i = 0; i < s.length; i++) s[i] *= g;
	if (!loop) while (end > 0 && Math.abs(s[end - 1]) < 0.002) end--;
	const w = path.join(TMP, name + '.wav');
	audio.write(w, SR, s.subarray(0, end));
	const ogg = path.join(OUT, name + '.ogg');
	fs.mkdirSync(OUT, { recursive: true });
	execFileSync(FF, ['-hide_banner', '-loglevel', 'error', '-y', '-i', w, '-ac', '1', '-c:a', 'libvorbis', '-q:a', '5', ogg]);
	if (PREVIEW) fs.copyFileSync(w, path.join(PREVIEW, name + '.wav'));
	const rms = 20 * Math.log10(Math.sqrt(sum / s.length) * g);
	console.log(`${name.padEnd(10)} ${(end / SR).toFixed(2)} s, rms ${rms.toFixed(1)} dB, ${(fs.statSync(ogg).size / 1024).toFixed(0)} KB`);
}

let rooms = 0;
/**
 * Puts a dry sound into one of audio.js's rooms (convolution with its impulse response, `wet` of it), plus echoes
 * ([ms, gain, low-pass Hz]), `tail` seconds longer. The same chain make_roars.js uses after its mix.
 */
function room(x, kind, wet, echoes = [], tail = 2.5) {
	let peak = 0;
	for (const v of x) peak = Math.max(peak, Math.abs(v));
	const k = 0.5 / (peak || 1), dry = new Float32Array(x.length);
	for (let i = 0; i < x.length; i++) dry[i] = x[i] * k;
	const inp = path.join(TMP, `room${rooms++}.wav`), out = inp.replace('.wav', '_out.wav'), irf = path.join(TMP, `ir_${kind}.wav`);
	audio.write(inp, SR, dry);
	if (!fs.existsSync(irf)) audio.ir(irf, kind);
	const total = (x.length / SR + tail).toFixed(3), chains = [];
	chains.push(`[0:a]apad=pad_dur=${tail + 1},asplit=2[d][w]`, `[1:a]aresample=48000[ir]`, `[w][ir]afir=gtype=none[wt]`);
	const mix = `[d][wt]amix=inputs=2:weights='1 ${wet}':normalize=0`, end = `asetpts=N/SR/TB,atrim=0:${total},aformat=channel_layouts=mono[o]`;
	if (echoes.length) {
		chains.push(`${mix},asplit=${echoes.length + 1}[e0]${echoes.map((_, j) => `[e${j + 1}]`).join('')}`);
		echoes.forEach(([ms, g, lp], j) => chains.push(`[e${j + 1}]adelay=${ms},lowpass=f=${lp},volume=${g}[x${j + 1}]`));
		chains.push(`[e0]${echoes.map((_, j) => `[x${j + 1}]`).join('')}amix=inputs=${echoes.length + 1}:normalize=0:duration=first,${end}`);
	} else chains.push(`${mix},${end}`);
	ff(['-i', inp, '-i', irf, '-filter_complex', chains.join(';'), '-map', '[o]', '-c:a', 'pcm_f32le', '-ar', '48000', out]);
	return audio.read(out).s;
}

const buf = (seconds) => new Float32Array(Math.round(seconds * SR));
const decayEnv = (rate, attack = 0.003) => (t, l) => Math.min(1, l / attack) * Math.exp(-l * rate);

// the parts, cut from the recordings
const SIZZLE = (from, to, rate = 1.5, hp = 1300) => clip('fire', from, to, { hp, lp: 14000, rate }); // sparks fizzing
const BLAZE = (from, to, rate = 0.55, lp = 3000) => clip('fire', from, to, { hp: 150, lp, rate }); // the fire torching, slowed: a roaring rush
const BOOM = (src, from, to, rate = 0.9, lp = 420) => clip(src, from, to, { hp: 28, lp, steep: true, rate }); // thunder, no rain
const BOOMS = [['thunder', 2.70, 6.20], ['thunder2', 6.50, 9.00], ['thunder2', 10.30, 12.00]];
const ROLLS = [['thunder3', 11.30, 16.00], ['thunder3', 24.00, 27.00], ['thunder3', 18.00, 22.00]];

(async () => {
	await fetchSources();

	// crackle: the beam's loop (2 s), heard at his mouth while it lasts: a sustained bolt pouring out of him. Sparks fizzing,
	// the blaze roaring, the air torn open, arcs snapping through it, thunder grumbling under it
	{
		reseed(11);
		const n = 2.0 * SR, fade = Math.round(0.15 * SR), warm = Math.round(0.05 * SR), total = n + fade + warm, T = total / SR;
		const x = new Float32Array(total);
		put(x, SIZZLE(2.0, 8.5), 0, 0.55);
		put(x, BLAZE(14.0, 19.0), 0, 0.7);
		put(x, jet(T, 900, 0.6, 5), 0, 0.6);
		put(x, BOOM(...ROLLS[0], 0.9, 300), 0, 0.6);
		put(x, snaps(T, () => 7, 1), 0, 0.12);
		finish('crackle', x, { loop: true, n, fade, warm, rms: -15 });
	}

	// blast: the beam bursting out of his jaws (the breath's first tick): a snarl, the rip of the bolt leaving him, a thunderclap
	// right on it, and the blaze roaring out, sparks fizzing as it settles into the crackle
	{
		reseed(13);
		const x = buf(2.3);
		put(x, clip('grizzly', 25.70, 26.55, { hp: 70, lp: 7000, rate: 0.78 }), 0, 0.55, (t, l) => Math.min(1, l / 0.02));
		put(x, clip('lion', 4.88, 5.62, { hp: 90, lp: 7000, rate: 0.8 }), 0.02, 0.3);
		put(x, crack(1.3, { rate0: 3500, tau: 0.14, decay: 3.5, trickle: 40, tear: 0.8 }), 0.03, 0.75);
		put(x, BOOM(...BOOMS[1], 0.9), 0.04, 1.0, (t, l) => Math.min(1, l / 0.01) * Math.exp(-l * 1.4));
		put(x, BLAZE(14.5, 18.5, 0.5), 0.03, 0.6, decayEnv(1.2, 0.04));
		put(x, jet(2.2, 1200, 0.5, 7), 0.03, 0.4, decayEnv(1.6, 0.02));
		put(x, SIZZLE(4.0, 9.0), 0.05, 0.55, decayEnv(1.0, 0.05));
		finish('blast', x, { drive: 1.5, rms: -14 });
	}

	// charge: drawing breath for the beam (0.6 s to the blast) and winding up other attacks: a monstrous in-breath (a snarl
	// reversed), the air rushing in, sparks gathering thicker and thicker, thunder rising under it; cut off sharp
	{
		reseed(31);
		const L = 0.68, peak = 0.6, x = buf(L);
		const rise = (p) => (t) => Math.pow(Math.min(1, t / peak), p) * (t > peak ? Math.max(0, (L - t) / (L - peak)) : 1);
		const inhale = clip('grizzly', 10.48, 11.20, { hp: 150, lp: 6000, rate: 0.85, reverse: true });
		put(x, inhale, peak - inhale.length / SR, 0.6, (t) => (t > peak ? Math.max(0, (L - t) / (L - peak)) : 1));
		put(x, sweep(L, (t) => 350 + 2600 * Math.pow(Math.min(1, t / peak), 2), 1.4), 0, 0.35, rise(2));
		put(x, SIZZLE(2.0, 4.0, 1.5, 1500), 0, 0.7, rise(2));
		put(x, BOOM(...ROLLS[1], 0.9, 280), 0, 0.6, rise(1.5));
		put(x, snaps(L, (t) => 4 + 40 * Math.pow(t / L, 2), 1), 0, 0.15, rise(1));
		finish('charge', x, { drive: 1.5, rms: -14 });
	}

	// zaps: lightning landing on someone (hits, arcs, the strafe beam's sparks): a crack, sparks fizzing away, a thump
	for (const [k, sd, sz, bm, rate0, decay] of [[1, 21, 3.0, 2, 1600, 14], [2, 22, 5.5, 1, 2000, 16], [3, 23, 8.0, 2, 1300, 12]]) {
		reseed(sd);
		const x = buf(0.6);
		put(x, crack(0.4, { rate0, tau: 0.035, decay, trickle: 15, tear: 0.7 }), 0, 1.0);
		put(x, SIZZLE(sz, sz + 1.5, 1.6, 1500), 0.01, 0.55, decayEnv(6, 0.005));
		put(x, BOOM(...BOOMS[bm], 1.0, 300), 0, 0.5, decayEnv(8, 0.004));
		finish('zap' + k, x, { drive: 3, rms: -15 });
	}

	// strikes: a bolt hitting the ground close by: the splitting crack (and a second branch a moment later), a real thunderclap
	// on top of you, sparks sizzling where it hit (three)
	for (const [k, sd, second, bm, sz] of [[1, 91, 0.045, 0, 2.5], [2, 92, 0.07, 1, 6.0], [3, 93, 0.03, 2, 9.0]]) {
		reseed(sd);
		const x = buf(2.6);
		put(x, crack(1.4, { rate0: 4000, tau: 0.15, decay: 3, trickle: 50, tear: 0.9, bright: 10000 }), 0, 0.9);
		put(x, crack(0.6, { first: 0.8, firstW: 0.0018, rate0: 2500, tau: 0.06, decay: 7, tear: 0.7 }), second, 0.6);
		put(x, BOOM(...BOOMS[bm], 0.85), 0.02, 1.1, (t, l) => Math.min(1, l / 0.008) * (l > 1.8 ? Math.max(0, (2.5 - l) / 0.7) : 1));
		put(x, SIZZLE(sz, sz + 2.5, 1.5, 1200), 0.04, 0.45, decayEnv(2.5, 0.01));
		finish('strike' + k, x, { drive: 2, rms: -13 });
	}

	// dash: the thunder step: a crack as he goes, the air rushing past, sparks trailing, a thump
	{
		reseed(51);
		const x = buf(0.9);
		put(x, crack(0.45, { rate0: 2200, tau: 0.06, decay: 9, tear: 0.8 }), 0, 0.9);
		put(x, sweep(0.9, (t) => 450 + 2600 * Math.exp(-t * 4), 1.0), 0, 0.8, (t) => Math.sin(Math.PI * Math.min(1, t / 0.65)));
		put(x, SIZZLE(6.5, 8.0, 1.6, 1400), 0.02, 0.5, decayEnv(4, 0.01));
		put(x, BOOM(...BOOMS[2], 1.0, 260), 0, 0.45, decayEnv(6, 0.004));
		finish('dash', x, { drive: 2, rms: -15 });
	}

	// blink: gone in a flash: sparks rushing in (reversed), a hard crack, a low thump, sparks fizzling out
	{
		reseed(61);
		const at = 0.18, x = buf(1.0);
		put(x, SIZZLE(3.5, 4.4, 1.6, 1500).reverse(), 0, 0.6, (t) => (t < at ? Math.pow(t / at, 2) : 0));
		put(x, crack(0.5, { rate0: 2600, tau: 0.04, decay: 10, tear: 0.8 }), at, 1.0);
		put(x, BOOM(...BOOMS[0], 0.8, 220), at, 0.6, decayEnv(5, 0.004));
		put(x, SIZZLE(7.0, 8.5, 1.6, 1500), at + 0.02, 0.45, decayEnv(5, 0.01));
		finish('blink', x, { drive: 3, rms: -15 });
	}

	// hum: power gathering (the discharge, the spokes, the hush before he comes down): thunder grumbling up, the air starting
	// to roar, sparks crawling and snapping thicker as it builds
	{
		reseed(41);
		const L = 3.2, x = buf(L);
		const swell = (p) => (t) => Math.pow(Math.min(1, t / 2.6), p) * (t > 2.9 ? Math.max(0, (L - t) / 0.3) : 1);
		put(x, BOOM(...ROLLS[2], 0.8, 300), 0, 1.0, swell(1));
		put(x, jet(L, 700, 0.6, 4), 0, 0.35, swell(1.5));
		put(x, SIZZLE(2.0, 7.0, 1.3, 1200), 0, 0.6, swell(2));
		put(x, snaps(L, (t) => 1 + 9 * Math.pow(t / L, 2), 1), 0, 0.18, swell(0.7));
		finish('hum', x, { drive: 1.5, rms: -14 });
	}

	// orbs: a ball of lightning spat out: a spit crack, then a fizzing, roaring, fluttering ball (two)
	for (const [k, sd, from] of [[1, 71, 14.0], [2, 72, 19.0]]) {
		reseed(sd);
		const L = 1.25, x = buf(L), fl = wander(L, 9); // an uneven flutter for the ball's loudness
		const shape = (t) => Math.min(1, t / 0.05) * (t > 0.8 ? Math.max(0, (L - t) / 0.45) : 1);
		const flutter = (t) => 0.45 + 0.55 * fl[Math.min(fl.length - 1, Math.round(t * SR))];
		put(x, crack(0.25, { first: 0.8, rate0: 900, tau: 0.03, decay: 14, tear: 0.6 }), 0, 0.5);
		put(x, clip('fire', from, from + 2, { hp: 900, lp: 14000, rate: 1.4 }), 0, 0.7, (t) => shape(t) * flutter(t));
		put(x, BLAZE(from + 1, from + 3, 0.5, 2000), 0, 0.5, (t) => shape(t) * flutter(t));
		finish('orb' + k, x, { rms: -14 });
	}

	// melt: a lightning rod giving way: a crack, a fierce sizzle fading, the metal sagging with a dull thump
	{
		reseed(81);
		const x = buf(1.5);
		put(x, crack(0.3, { first: 0.7, rate0: 1200, tau: 0.04, decay: 12, tear: 0.6 }), 0, 0.5);
		put(x, clip('fire', 14.0, 16.5, { hp: 2500, lp: 14000, rate: 1.2 }), 0, 0.9, decayEnv(2.2, 0.01));
		put(x, BOOM(...BOOMS[2], 0.7, 200), 0.05, 0.4, decayEnv(3, 0.02));
		finish('melt', x, { drive: 2, rms: -17 });
	}

	// --- the phase change's riff (1.18.0; Logan: a crazy transition, lightning hard-hitting, rock and roll style) ---------
	// A falling sine (a kick drum's thump, the only tone here: 20 ms of it, then a 40 Hz tail), heavy overdrive on everything
	const thump = (seconds, f0, f1, fall, decay) => {
		const n = Math.round(seconds * SR), x = new Float32Array(n);
		let ph = 0;
		for (let i = 0; i < n; i++) {
			const t = i / SR, f = f1 + (f0 - f1) * Math.exp(-t * fall);
			ph += TAU * f / SR;
			x[i] = Math.sin(ph) * Math.exp(-t * decay) * Math.min(1, t / 0.0015);
		}
		return x;
	};
	// riff_kick: the downbeats: a kick drum's punch, a thunderclap right on it, the bolt's crack on top, all overdriven
	{
		reseed(101);
		const x = buf(1.5);
		put(x, thump(0.6, 160, 46, 28, 7), 0, 1.0);
		put(x, BOOM(...BOOMS[0], 0.8, 360), 0, 1.2, (t, l) => Math.min(1, l / 0.004) * Math.exp(-l * 2.6));
		put(x, crack(0.5, { rate0: 3500, tau: 0.05, decay: 9, trickle: 20, tear: 0.8, bright: 9000 }), 0.004, 0.55);
		put(x, BLAZE(15.0, 17.0, 0.5, 2200), 0, 0.3, decayEnv(4, 0.003));
		finish('riff_kick', x, { drive: 4, rms: -12 });
	}
	// riff_snare: the backbeats: a hard crack (the snare's crack), a burst of bright noise (its wires), a short thump, sparks
	{
		reseed(102);
		const x = buf(1.1);
		put(x, crack(0.6, { first: 1, firstW: 0.0012, rate0: 6000, tau: 0.03, decay: 10, trickle: 30, tear: 1.0, bright: 12000, low: 140 }), 0, 1.0);
		put(x, sweep(0.5, (t) => 3800 - 1600 * t, 0.9), 0, 0.9, decayEnv(13, 0.001));
		put(x, thump(0.25, 260, 170, 40, 18), 0, 0.5);
		put(x, BOOM(...BOOMS[2], 1.0, 420), 0.01, 0.6, decayEnv(5, 0.004));
		put(x, SIZZLE(5.0, 6.5, 1.6, 1500), 0.02, 0.4, decayEnv(5, 0.01));
		finish('riff_snare', x, { drive: 3.5, rms: -12 });
	}
	// riff_crash: the big hits (struck, the fill's last hit, the descent): kick, crack upon crack, a long thunder roll, and a
	// crash cymbal's wash of bright noise ringing out, overdriven
	{
		reseed(103);
		const x = buf(4.0);
		put(x, thump(0.8, 150, 40, 22, 4.5), 0, 1.0);
		put(x, crack(1.6, { rate0: 5000, tau: 0.2, decay: 2.2, trickle: 80, tear: 1.0, bright: 12000 }), 0.003, 0.8);
		put(x, crack(0.7, { first: 0.9, rate0: 3000, tau: 0.07, decay: 6, tear: 0.8 }), 0.06, 0.5);
		put(x, BOOM(...BOOMS[1], 0.8, 420), 0.01, 1.1, (t, l) => Math.min(1, l / 0.006) * (l > 2.6 ? Math.max(0, (3.6 - l) / 1.0) : 1));
		put(x, BOOM(...ROLLS[0], 0.85, 380), 0.3, 0.7, (t, l) => Math.min(1, l / 0.2) * Math.max(0, 1 - l / 3.6));
		put(x, sweep(4.0, (t) => 6500 - 1500 * t / 4, 0.7), 0, 0.45, decayEnv(1.1, 0.002));
		put(x, SIZZLE(2.0, 6.0, 1.5, 1300), 0.03, 0.4, decayEnv(1.2, 0.02));
		finish('riff_crash', x, { drive: 3, rms: -12 });
	}

	// --- thunder (1.21.0; Logan: the thunder should sound like bursts, not a long resonating roll, so the dragon comes
	// through): `entity.mythrax.thunder`, the storm at sea and his strikes. Up to 1.20.0 it was vanilla's thunder, 5-8 s
	// rolls pitched down, one every few seconds, so they ran together into a constant rumble. Now a crack and a punchy
	// thunderclap that dies away in about two seconds (four: close, close with a second branch, nearer the horizon, a far
	// double burst)
	for (const [k, sd, bm, crackG, bright, decay, lp, second] of [
		[1, 111, 0, 0.6, 9000, 2.0, 420, 0], [2, 112, 1, 0.55, 9000, 2.2, 420, 0.18],
		[3, 113, 2, 0.35, 5000, 1.8, 360, 0], [4, 114, 0, 0.22, 2600, 1.6, 300, 0.4]]) {
		if (!want('thunder')) break;
		reseed(sd);
		const L = 2.4, x = buf(L);
		const burst = (l, until = 1.7) => Math.min(1, l / 0.006) * Math.exp(-l * decay) * (l > until ? Math.max(0, (until + 0.5 - l) / 0.5) : 1);
		put(x, crack(1.2, { rate0: 4000, tau: 0.12, decay: 3.5, trickle: 40, tear: 0.9, bright }), 0, crackG);
		put(x, BOOM(...BOOMS[bm], 0.9, lp), 0.008, 1.1, (t, l) => burst(l));
		if (second) {
			put(x, crack(0.6, { first: 0.8, rate0: 2500, tau: 0.06, decay: 7, tear: 0.7, bright }), second, crackG * 0.7);
			put(x, BOOM(...BOOMS[(bm + 2) % 3], 0.95, lp), second, 0.8, (t, l) => burst(l, 1.2));
		}
		finish('thunder' + k, x, { drive: 2.5, rms: -13 });
	}

	// --- his voice (1.21.0; Logan: the pitched cry he makes on his strafing runs (`charge` at pitch 1.2: a snarl played
	// backwards, an in-breath that swells up and cuts off, a whoosh rising with it, sparks gathering) fits him best: the
	// whole dragon should sound like that, and the deep sound under his roars should follow it). Up to 1.20.0 his voice was
	// a slowed roar with a bellow and thunder under it, ~90% of its energy under 1.5 kHz; the cry has ~60% above it.
	// Every roar: a backwards snarl swelling to the break (BREAK s in), then the forward scream, a slowed eagle screech
	// riding it, a little crack on the break. roar_deep (played with every roar) is his storm answering on the same
	// timing: the charge's rising whoosh and sparks up to the break, then a crackling discharge and a short thunderclap.
	const BREAK = 0.8;
	const GRIZZLY = { roarA: [9.10, 14.20], roarA1: [9.10, 12.15], roarB: [25.55, 31.92], roarB1: [25.55, 28.26], roarC: [47.70, 50.42],
		snarlA: [10.48, 11.20], snarlB: [25.70, 26.55], snarlC: [49.84, 50.42] };
	const LION = { lion1: [0.44, 2.20], lion2: [4.88, 6.46], lionBark: [4.88, 5.62], lionBark2: [0.44, 1.20] };
	const GROWLS = { growl1: [42.70, 44.62], growl2: [44.55, 46.80], growl3: [66.40, 68.95], growl4: [69.35, 72.30] };
	const SCREECHES = { screech1: [4.36, 4.90], screech2: [5.10, 5.62], screech3: [25.40, 25.94], screech4: [26.08, 26.62] };
	const cut = (name, o) => {
		const [src, r] = name in GRIZZLY ? ['grizzly', GRIZZLY] : name in LION ? ['lion', LION] : name in GROWLS ? ['growls', GROWLS] : ['eagle', SCREECHES];
		return clip(src, r[name][0], r[name][1], o);
	};
	const VOICE = { hp: 160, lp: 7500 };
	const SCREECH = { hp: 500, lp: 7000 };
	const ECHOES = [[380, 0.28, 2600], [820, 0.18, 1700], [1350, 0.1, 1200]];
	/** A backwards cut ending exactly at `at` s (cut off sharp there, like the charge), faded in over its first `fade` s. */
	const swell = (x, s, at, gain, fade = 0.25) => {
		const start = at - s.length / SR;
		put(x, s, start, gain, (t) => Math.min(1, Math.max(0, t - Math.max(0, start)) / fade) * (t > at ? Math.max(0, (at + 0.03 - t) / 0.03) : 1));
	};
	/** A forward cut from `at`, held `hold` s, then faded out over `rel` s. */
	const voice = (x, s, at, gain, hold, rel) => put(x, s, at, gain, (t, l) => Math.min(1, l / 0.01) * (l > hold ? Math.max(0, (hold + rel - l) / rel) : 1));

	// roar1-4: [the backwards cry, the scream, its rate, the screech]
	for (const [k, sd, cry, scream, rate, screech] of [
		[1, 121, 'snarlA', 'roarA1', 1.02, 'screech1'], [2, 122, 'snarlB', 'roarB1', 1.0, 'screech3'],
		[3, 123, 'lionBark', 'lion1', 0.98, 'screech4'], [4, 124, 'snarlC', 'roarC', 1.04, 'screech2']]) {
		if (!want('roar')) break;
		reseed(sd);
		const x = buf(BREAK + 2.1);
		swell(x, cut(cry, { ...VOICE, rate: 1.0, reverse: true }), BREAK, 0.75, 0.2);
		swell(x, cut(scream, { ...VOICE, rate: 1.05, reverse: true }), BREAK, 0.35, 0.5); // the scream's own swell, under the cry
		voice(x, cut(scream, { ...VOICE, hp: 200, rate }), BREAK - 0.02, 0.85, 1.4, 0.55);
		voice(x, cut(screech, { ...SCREECH, rate: 0.62 }), BREAK + 0.05, 0.4, 0.7, 0.2);
		put(x, crack(0.35, { first: 0.8, rate0: 1500, tau: 0.04, decay: 12, tear: 0.6 }), BREAK, 0.22);
		finish('roar' + k, room(x, 'tempest', 0.45, ECHOES, 2.2), { drive: 1.3, rms: -14 });
	}
	// roar_deep1-2: his storm answering the roar
	for (const [k, sd, bm, sz] of [[1, 131, 0, 2.0], [2, 132, 1, 5.0]]) {
		if (!want('roar_deep')) break;
		reseed(sd);
		const L = BREAK + 2.2, x = buf(L);
		const up = (p) => (t) => (t < BREAK ? Math.pow(t / BREAK, p) : Math.exp(-(t - BREAK) * 2.4));
		put(x, sweep(L, (t) => (t < BREAK ? 350 + 2700 * Math.pow(t / BREAK, 2) : 1100 + 1950 * Math.exp(-(t - BREAK) * 2.5)), 1.4), 0, 0.4, up(2));
		put(x, SIZZLE(sz, sz + 3.2, 1.5, 1400), 0, 0.6, (t) => (t < BREAK ? Math.pow(t / BREAK, 2) : Math.exp(-(t - BREAK) * 1.6)));
		put(x, snaps(L, (t) => (t < BREAK ? 4 + 40 * Math.pow(t / BREAK, 2) : 6 + 30 * Math.exp(-(t - BREAK) * 2)), 1), 0, 0.15);
		put(x, crack(1.0, { rate0: 3500, tau: 0.1, decay: 4, trickle: 30, tear: 0.8 }), BREAK, 0.5);
		put(x, BOOM(...BOOMS[bm], 0.95, 400), BREAK, 0.55, decayEnv(2.6, 0.005));
		put(x, jet(L - BREAK, 1100, 0.6, 6), BREAK, 0.25, decayEnv(1.8, 0.01));
		finish('roar_deep' + k, room(x, 'tempest', 0.35, ECHOES.slice(0, 2), 1.8), { drive: 1.6, rms: -15 });
	}
	// growl1-4 (his idle voice and the tells before a bite, a claw, a tail swing): a short backwards snarl into a growl
	for (const [k, sd, cry, growl, sz] of [[1, 141, 'snarlA', 'growl1', 3.0], [2, 142, 'snarlB', 'growl2', 6.0], [3, 143, 'snarlC', 'growl3', 9.0], [4, 144, 'lionBark2', 'growl4', 4.5]]) {
		if (!want('growl')) break;
		reseed(sd);
		const at = 0.45, x = buf(1.6);
		swell(x, cut(cry, { ...VOICE, rate: 1.05, reverse: true }), at, 0.7, 0.15);
		voice(x, cut(growl, { ...VOICE, hp: 180, rate: 1.05 }), at - 0.03, 0.6, 0.75, 0.3);
		put(x, SIZZLE(sz, sz + 1.6, 1.6, 1500), 0, 0.22, (t) => (t < at ? Math.pow(t / at, 2) : Math.exp(-(t - at) * 3)));
		finish('growl' + k, room(x, 'tempest', 0.35, ECHOES.slice(0, 1), 1.2), { drive: 1.4, rms: -15 });
	}
	// hurt1-4: a yelp: a flick of the backwards snarl, then a sharp snarl, a spark (short, little room: at most one every 4-6 s)
	for (const [k, sd, a, b] of [[1, 151, 'snarlA', 'snarlB'], [2, 152, 'snarlB', 'snarlC'], [3, 153, 'snarlC', 'snarlA'], [4, 154, 'lionBark2', 'lionBark']]) {
		if (!want('hurt')) break;
		reseed(sd);
		const at = 0.22, x = buf(1.0);
		swell(x, cut(a, { ...VOICE, rate: 1.12, reverse: true }), at, 0.6, 0.12);
		voice(x, cut(b, { ...VOICE, hp: 200, rate: 1.08 }), at - 0.02, 0.85, 0.42, 0.2);
		put(x, crack(0.25, { first: 0.7, rate0: 1200, tau: 0.03, decay: 16, tear: 0.6 }), at, 0.15);
		finish('hurt' + k, room(x, 'tempest', 0.25, ECHOES.slice(0, 1), 0.7), { drive: 1.5, rms: -14 });
	}
	// death: the longest cry, swelling for 2.6 s, breaking into a last scream that fails into a falling screech, the storm
	// discharging out of him and fizzling away
	if (want('death')) {
		reseed(161);
		const B = 2.6, L = B + 4.6, x = buf(L);
		swell(x, cut('roarB', { ...VOICE, rate: 0.95, reverse: true }), B, 0.75, 0.8);
		put(x, sweep(B, (t) => 350 + 2700 * Math.pow(t / B, 2), 1.4), 0, 0.25, (t) => Math.pow(t / B, 2));
		voice(x, cut('roarA', { ...VOICE, hp: 200, rate: 0.95 }), B - 0.02, 0.8, 2.6, 1.6);
		voice(x, cut('screech1', { ...SCREECH, rate: 0.48 }), B + 0.4, 0.4, 0.8, 0.4);
		voice(x, cut('screech3', { ...SCREECH, rate: 0.4 }), B + 1.4, 0.3, 0.9, 0.6);
		put(x, crack(1.2, { rate0: 3500, tau: 0.14, decay: 3.5, trickle: 40, tear: 0.8 }), B, 0.45);
		put(x, BOOM(...BOOMS[1], 0.9, 400), B, 0.6, decayEnv(1.6, 0.005));
		put(x, sweep(L - B, (t) => 3000 * Math.exp(-t * 0.9) + 250, 1.2), B, 0.3, decayEnv(0.7, 0.02));
		put(x, SIZZLE(2.0, 7.0, 1.4, 1300), B, 0.4, decayEnv(0.6, 0.02));
		finish('death', room(x, 'tempest', 0.6, ECHOES, 3.2), { drive: 1.3, rms: -14 });
	}

	fs.rmSync(TMP, { recursive: true, force: true });
})().catch((e) => { console.error(e); process.exit(1); });
