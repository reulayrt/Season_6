// The Ender Dragon Ascendant's own sounds (dragons 1.22.0). Everything else it plays re-pitches vanilla sounds in sounds.json.
// Run from the repo root:
//   node dragons-mod/tools/make_void.js [--preview <dir>] [--only drone,portal_zoom]
// Writes mono 48 kHz Vorbis files into assets/dragons/sounds/entity/ender/ through Phonon's ffmpeg (phonon/tools/ffmpeg.exe,
// or FFMPEG=...). Synthesized only (tones, noise, filters): no recordings, nothing to credit.
//   drone:        its theme, a seamless 10 s loop (played round it through the fight, louder in phase 2): the low cluster of
//                 the end portal's chord as vanilla plays it at pitch 0.6 (46, 54.5, 62, 69, 79, 92... Hz, measured), each tone
//                 with a twin a fraction of a hertz off so they beat slowly, swelling and ebbing at their own pace, and the
//                 chord's eerie shimmer high above (411 / 487 Hz, a minor third), a breath of dark air under it
//   swell:        the theme rising out of nothing to a peak and cut (big moments: the barrage, the coil)
//   portal_open:  a portal tearing open: a whoosh rising and sucking in, a low tone rising with it, a thump as it opens
//   portal_zoom:  the dragon hurtling through a portal: ZOOMMM: a deep tone gliding down through a closing filter with a
//                 swirling comb on it (the MMM), a doppler whoosh falling from bright to dark, a sub boom, in the void room
//   portal_close: a portal snapping shut: a short suck and a dull thump
//   gust_warn:    the Leap's void gusts winding up (the warning): a hum rising, trembling faster, cut at its peak
//   gust:         a gust firing: a blast of air, a thump
//   sky_tear:     space itself tearing open: a long rip of cracks rising in pitch, a boom, the theme swelling out of it
// Seeded, so every run gives the same sound.
'use strict';
const fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');
const audio = require('./audio');
const { FF, ff } = require('./sources');

const ROOT = path.resolve(__dirname, '..', '..');
const OUT = path.join(ROOT, 'dragons-mod', 'src', 'main', 'resources', 'assets', 'dragons', 'sounds', 'entity', 'ender');
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'dragons_void_'));
const SR = 48000, TAU = Math.PI * 2;
const pi = process.argv.indexOf('--preview'), PREVIEW = pi > 0 ? process.argv[pi + 1] : null;
const oi = process.argv.indexOf('--only'), ONLY = oi > 0 ? process.argv[oi + 1].split(',') : null;
if (PREVIEW) fs.mkdirSync(PREVIEW, { recursive: true });
const want = (name) => !ONLY || ONLY.some((o) => o.startsWith(name) || name.startsWith(o));

let rnd = audio.rng(1);
const reseed = (s) => { rnd = audio.rng(s); };
const noise = () => rnd() * 2 - 1;
const buf = (seconds) => new Float32Array(Math.round(seconds * SR));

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

/** State-variable filter retuned every sample (state kept, no clicks): returns {lp, bp} for one input. */
function svf(q = 0.9) {
	let low = 0, band = 0;
	return (x, f) => {
		const k = 2 * Math.sin(Math.PI * Math.min(f, 9000) / SR);
		low += k * band;
		band += k * (x - low - band / q);
		return { lp: low, bp: band };
	};
}

function activeRms(s) {
	const W = 2400, r = [];
	for (let i = 0; i + W <= s.length; i += W) { let e = 0; for (let j = i; j < i + W; j++) e += s[j] * s[j]; r.push(e / W); }
	if (!r.length) return 1e-9;
	r.sort((a, b) => b - a);
	const k = Math.max(1, Math.ceil(r.length / 2));
	return Math.sqrt(r.slice(0, k).reduce((a, b) => a + b, 0) / k) || 1e-9;
}

function put(out, src, at, gain, env) {
	const i0 = Math.round(at * SR);
	for (let i = 0; i < src.length; i++) {
		const k = i0 + i;
		if (k < 0) continue;
		if (k >= out.length) break;
		out[k] += src[i] * gain * (env ? env(k / SR, i / SR) : 1);
	}
}

/** Noise through a band-pass gliding along f(t): a whoosh. At -20 dB (active). */
function sweep(seconds, f, q = 1.2) {
	const n = Math.round(seconds * SR), x = new Float32Array(n), flt = svf(q);
	for (let i = 0; i < n; i++) x[i] = flt(noise(), f(i / SR)).bp;
	const g = 0.1 / activeRms(x);
	for (let i = 0; i < n; i++) x[i] *= g;
	return x;
}

/** A tone gliding along f(t) (a band-limited saw: harmonics 1..h at 1/k), at -20 dB. */
function glide(seconds, f, h = 10) {
	const n = Math.round(seconds * SR), x = new Float32Array(n);
	let ph = 0;
	for (let i = 0; i < n; i++) {
		const fi = f(i / SR);
		ph += TAU * fi / SR;
		let v = 0;
		for (let k = 1; k <= h && k * fi < 9000; k++) v += Math.sin(ph * k) / k;
		x[i] = v;
	}
	const g = 0.1 / activeRms(x);
	for (let i = 0; i < n; i++) x[i] *= g;
	return x;
}

/** A short click of noise (the snap of something tearing), high-passed. */
function snap(seconds, hp = 1800, decay = 60) {
	const n = Math.round(seconds * SR), x = new Float32Array(n), f = biquad('hp', hp, 0.7);
	for (let i = 0; i < n; i++) x[i] = f(noise()) * Math.exp(-i / SR * decay);
	return x;
}

/** Peak limiter: 2 ms look-ahead, 0.3 ms attack, 60 ms release. */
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

/** Soft-clips (drive), brings to `rms` dB with peaks limited at 0.89 (a loop as two copies), encodes. */
function finish(name, s, { loop = false, drive = 0, rms: target = null } = {}) {
	if (ONLY && !ONLY.some((o) => name.startsWith(o))) return;
	if (!loop) {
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
		const two = new Float32Array(2 * s.length);
		two.set(s); two.set(s, s.length);
		limit(two, 0.89);
		s = two.slice(s.length);
	}
	let peak = 0, sum = 0;
	for (const v of s) { peak = Math.max(peak, Math.abs(v)); sum += v * v; }
	const g = Math.min(1, 0.89 / peak);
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
	console.log(`${name.padEnd(13)} ${(end / SR).toFixed(2)} s, rms ${rms.toFixed(1)} dB, ${(fs.statSync(ogg).size / 1024).toFixed(0)} KB`);
}

let rooms = 0;
/** Into one of audio.js's rooms (`wet` of it), plus echoes ([ms, gain, low-pass Hz]), `tail` seconds longer. */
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

const VOID_ECHOES = [[420, 0.22, 2200], [910, 0.14, 1500], [1480, 0.08, 1000]];

// --- the theme ---------------------------------------------------------------------------------------------------

/** The low cluster of the end portal's chord at pitch 0.6 (Hz, gain), measured from vanilla's endportal.ogg. */
const CLUSTER = [[46.0, 0.9], [54.5, 0.85], [62.0, 0.55], [69.0, 0.75], [79.0, 0.5], [92.0, 0.5], [98.0, 0.3], [116.0, 0.3], [138.0, 0.22], [164.5, 0.14]];
/** Its shimmer, high above: 411 / 487 Hz (a minor third), and an octave of the first, faint. */
const SHIMMER = [[411.0, 1.0], [487.0, 0.8], [822.0, 0.25]];

/**
 * The theme, `seconds` long at loudness envelope env(t) (1 = full). With `period` (a loop), every tone and every slow
 * swell is a whole number of cycles in it, so the end runs straight on into the start.
 */
function theme(seconds, { period = 0, env = () => 1, shimmer = 0.16, air = 0.05, seed = 7 } = {}) {
	reseed(seed);
	const n = Math.round(seconds * SR), x = new Float32Array(n);
	const P = period || seconds;
	const snapF = (f) => (period ? Math.round(f * P) / P : f);
	const voices = [];
	CLUSTER.forEach(([f, g], j) => {
		const base = snapF(f), twin = snapF(f + 0.1 * (1 + (j % 3)));
		voices.push({ f: base, g, k: 1 + (j % 3), ph: rnd() * TAU });
		voices.push({ f: twin, g: g * 0.6, k: 1 + ((j + 1) % 3), ph: rnd() * TAU });
	});
	const shim = SHIMMER.map(([f, g], j) => ({ f: snapF(f), g, k: 1 + j, ph: rnd() * TAU, vib: snapF(0.3 + 0.1 * j) }));
	const airF = biquad('bp', 300, 0.6), airF2 = biquad('lp', 900, 0.7);
	let airM = 0;
	const am = 1 - Math.exp(-TAU * 0.4 / SR);
	for (let i = 0; i < n; i++) {
		const t = i / SR;
		let v = 0;
		for (const o of voices) {
			const swell = 1 + 0.4 * Math.sin(TAU * o.k * t / P + o.ph);
			v += Math.sin(TAU * o.f * t + o.ph) * o.g * swell;
		}
		let h = 0;
		for (const o of shim) {
			const vib = (1.6 / o.vib) * Math.sin(TAU * o.vib * t + o.ph);
			const swell = 0.5 + 0.5 * Math.sin(TAU * o.k * t / P + o.ph * 1.7);
			h += Math.sin(TAU * o.f * t + vib + o.ph) * o.g * swell * swell;
		}
		airM += am * (noise() - airM);
		const a = airF2(airF(noise())) * (0.6 + 4 * Math.abs(airM));
		x[i] = (v * 0.12 + h * shimmer * 0.12 + a * air * 3) * env(t);
	}
	// a touch of saturation: the low tones grow overtones that small speakers can play
	for (let i = 0; i < n; i++) x[i] = Math.tanh(x[i] * 2.2) / 2.2;
	return x;
}

if (want('drone')) {
	// 10 s loop: built 12 s long and the last 2 s crossfaded over the first 2 (the air isn't periodic; the tones are, so
	// the blend is seamless for them)
	const L = 10, F = 2, full = theme(L + F, { period: L, shimmer: 0.6, air: 0.06 });
	const s = new Float32Array(L * SR);
	for (let i = 0; i < s.length; i++) {
		s[i] = full[i];
		if (i < F * SR) {
			const w = i / (F * SR);
			s[i] = full[i] * Math.sqrt(w) + full[i + L * SR] * Math.sqrt(1 - w);
		}
	}
	finish('drone', s, { loop: true, rms: -17 });
}

if (want('swell')) {
	const T = 4.2, peak = 3.3;
	const x = theme(T, { env: (t) => t < peak ? Math.pow(t / peak, 2.2) : Math.max(0, 1 - (t - peak) / 0.5), shimmer: 0.35, seed: 11 });
	const w = sweep(T, (t) => 200 + 1800 * Math.pow(Math.min(1, t / peak), 2), 0.8);
	put(x, w, 0, 0.5, (t) => (t < peak ? Math.pow(t / peak, 3) : Math.max(0, 1 - (t - peak) / 0.3)));
	finish('swell', room(x, 'void', 0.45, VOID_ECHOES.slice(0, 2), 2.5), { rms: -15 });
}

// --- portals --------------------------------------------------------------------------------------------------------

if (want('portal_open')) {
	for (let v = 1; v <= 2; v++) {
		reseed(100 + v);
		const T = 1.9, OPEN = 1.25 + 0.08 * v;
		const x = buf(T);
		// sucking in: a whoosh rising, a low tone rising with it, both swelling to the opening
		const rise = (t) => Math.min(1, t / OPEN);
		put(x, sweep(T, (t) => 220 * Math.pow(14, rise(t)), 1.1), 0, 0.9, (t) => (t < OPEN ? Math.pow(rise(t), 2.4) : Math.exp(-(t - OPEN) * 14)));
		put(x, glide(T, (t) => 38 + 46 * rise(t), 6), 0, 0.8, (t) => (t < OPEN ? Math.pow(rise(t), 2) : Math.exp(-(t - OPEN) * 9)));
		// the thump of it opening, and a snap
		const thump = glide(0.5, (t) => 75 - 35 * Math.min(1, t / 0.25), 3);
		put(x, thump, OPEN, 1.6, (t, l) => Math.min(1, l / 0.004) * Math.exp(-l * 9));
		put(x, snap(0.1), OPEN, 0.35);
		finish(`portal_open${v}`, room(x, 'void', 0.4, VOID_ECHOES.slice(0, 2), 1.8), { drive: 1.3, rms: -14 });
	}
}

if (want('portal_zoom')) {
	const KINDS = [
		// start Hz, end Hz, fall rate, comb speed, seed
		[210, 52, 2.6, 5.0, 201],
		[260, 60, 3.2, 6.5, 202],
		[180, 46, 2.2, 4.0, 203],
	];
	KINDS.forEach(([f0, f1, k, comb, seed], j) => {
		reseed(seed);
		const T = 2.6, x = buf(T);
		const f = (t) => f1 + (f0 - f1) * Math.exp(-t * k);
		// the deep tone, gliding down through a filter that closes after it
		const tone = glide(T, f, 14), flt = svf(1.4), toned = new Float32Array(tone.length);
		for (let i = 0; i < tone.length; i++) {
			const t = i / SR;
			toned[i] = flt(tone[i], 400 + 5200 * Math.exp(-t * 2.6)).lp;
		}
		// the MMM: a swirling comb (the tone against itself, a few ms late, the delay wobbling)
		const combed = new Float32Array(toned.length);
		for (let i = 0; i < toned.length; i++) {
			const t = i / SR, d = (0.0035 + 0.0022 * Math.sin(TAU * comb * t)) * SR;
			const i0 = i - Math.floor(d), fr = d - Math.floor(d);
			const late = i0 > 0 ? toned[i0] * (1 - fr) + toned[i0 - 1] * fr : 0;
			combed[i] = toned[i] + 0.85 * late;
		}
		put(x, combed, 0, 1.0, (t) => Math.min(1, t / 0.05) * Math.exp(-t * 1.25));
		// the doppler whoosh, bright to dark
		put(x, sweep(T, (t) => 280 + 3600 * Math.exp(-t * 4.5), 1.0), 0, 0.85, (t) => Math.min(1, t / 0.02) * Math.exp(-t * 2.2));
		// a sub boom under the first moment
		put(x, glide(1.6, (t) => 56 - 22 * Math.min(1, t / 0.6), 2), 0.03, 1.3, (t, l) => Math.min(1, l / 0.01) * Math.exp(-l * 2.6));
		put(x, snap(0.12, 2200, 45), 0, 0.3);
		finish(`portal_zoom${j + 1}`, room(x, 'void', 0.42, VOID_ECHOES, 2.2), { drive: 1.6, rms: -13 });
	});
}

if (want('portal_close')) {
	reseed(301);
	const T = 0.9, SHUT = 0.42, x = buf(T);
	put(x, sweep(T, (t) => 2600 * Math.pow(0.12, Math.min(1, t / SHUT)), 1.0), 0, 0.8, (t) => (t < SHUT ? t / SHUT : Math.exp(-(t - SHUT) * 30)));
	put(x, glide(0.5, (t) => 62 - 26 * Math.min(1, t / 0.2), 3), SHUT, 1.4, (t, l) => Math.min(1, l / 0.004) * Math.exp(-l * 11));
	finish('portal_close', room(x, 'void', 0.3, VOID_ECHOES.slice(0, 1), 1.2), { drive: 1.2, rms: -15 });
}

// --- the Leap's gusts -------------------------------------------------------------------------------------------------

if (want('gust_warn')) {
	reseed(401);
	const T = 1.0, x = buf(T);
	// two tones a fifth apart rising a third, trembling faster and faster, cut at the top
	let ph1 = 0, ph2 = 0, trem = 0;
	for (let i = 0; i < x.length; i++) {
		const t = i / SR, k = t / T, f = 110 * (1 + 0.26 * k * k);
		ph1 += TAU * f / SR; ph2 += TAU * f * 1.5 / SR; trem += TAU * (4 + 14 * k) / SR;
		const v = (Math.sin(ph1) + 0.6 * Math.sin(ph2) + 0.3 * Math.sin(ph1 * 2)) * (0.65 + 0.35 * Math.sin(trem));
		x[i] = v * 0.12 * (0.25 + 0.75 * k * k);
	}
	put(x, sweep(T, (t) => 300 + 2500 * (t / T) * (t / T), 1.3), 0, 0.45, (t) => (t / T) * (t / T));
	finish('gust_warn', x, { drive: 1.4, rms: -15 });
}

if (want('gust')) {
	reseed(402);
	const T = 0.9, x = buf(T);
	put(x, sweep(T, (t) => 1600 * Math.exp(-t * 3) + 180, 0.8), 0, 1.0, (t) => Math.min(1, t / 0.008) * Math.exp(-t * 5));
	put(x, glide(0.5, (t) => 70 - 30 * Math.min(1, t / 0.2), 3), 0, 1.4, (t, l) => Math.min(1, l / 0.004) * Math.exp(-l * 10));
	put(x, snap(0.08, 1500, 70), 0, 0.4);
	finish('gust', room(x, 'void', 0.25, VOID_ECHOES.slice(0, 1), 1.0), { drive: 1.5, rms: -13 });
}

// --- space tearing open -----------------------------------------------------------------------------------------------

if (want('sky_tear')) {
	reseed(501);
	const T = 7.5, RIP = 2.4, x = buf(T);
	// the rip: snaps coming thicker and brighter, the tearing whoosh rising
	for (let t = 0.05; t < RIP; ) {
		const k = t / RIP;
		put(x, snap(0.09, 900 + 3500 * k, 50 + 40 * rnd()), t, 0.25 + 0.55 * k * (0.5 + 0.5 * rnd()));
		t += 0.07 * (1 - 0.8 * k) * (0.4 + rnd());
	}
	put(x, sweep(T, (t) => 250 * Math.pow(12, Math.min(1, t / RIP)), 1.4), 0, 0.8, (t) => (t < RIP ? Math.pow(t / RIP, 1.5) : Math.exp(-(t - RIP) * 3)));
	// it gives: a boom, and the theme pours out of the hole
	put(x, glide(2.5, (t) => 58 - 26 * Math.min(1, t / 1.0), 3), RIP, 1.6, (t, l) => Math.min(1, l / 0.01) * Math.exp(-l * 1.4));
	put(x, snap(0.2, 600, 18), RIP, 0.5);
	const th = theme(T - RIP + 0.4, { env: (t) => Math.min(1, t / 0.6) * Math.max(0, Math.min(1, (T - RIP + 0.4 - t) / 2.2)), shimmer: 0.4, seed: 13 });
	put(x, th, RIP - 0.4, 1.4);
	finish('sky_tear', room(x, 'void', 0.5, VOID_ECHOES, 3.0), { drive: 1.2, rms: -14 });
}

fs.rmSync(TMP, { recursive: true, force: true });
