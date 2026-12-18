// Mythrax's electric sounds (dragons 1.10.0), synthesized: no recordings. Run from the repo root:
//   node dragons-mod/tools/make_zaps.js
// Writes mono 48 kHz Vorbis files into assets/dragons/sounds/entity/mythrax/ through Phonon's ffmpeg
// (phonon/tools/ffmpeg.exe, or FFMPEG=...). Every sound is built from the same few parts:
//   buzz:    a square-ish tone (tanh of a sine) chopped by a fast tremolo: the hum of an arc
//   crackle: sparse random spikes rung through resonant band-passes: sparks snapping
//   crack:   a burst of white noise a few milliseconds long: the snap of a strike
//   rumble:  low-passed brown noise: the thunder under a strike
// Seeded, so every run gives the same files. crackle.ogg loops (its tones repeat a whole number of times in 2 s, and the
// end is crossfaded into the start). --preview <dir> also keeps the WAVs there.
'use strict';
const fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');
const audio = require('./audio');

const ROOT = path.resolve(__dirname, '..', '..');
const FF = process.env.FFMPEG || path.join(ROOT, 'phonon', 'tools', 'ffmpeg.exe');
const OUT = path.join(ROOT, 'dragons-mod', 'src', 'main', 'resources', 'assets', 'dragons', 'sounds', 'entity', 'mythrax');
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'dragons_zaps_'));
const SR = 48000, TAU = Math.PI * 2;
const pi = process.argv.indexOf('--preview'), PREVIEW = pi > 0 ? process.argv[pi + 1] : null; // also keep the WAVs there
if (PREVIEW) fs.mkdirSync(PREVIEW, { recursive: true });

let seed = 1;
const rnd = () => ((seed = (seed * 1103515245 + 12345) >>> 0) / 4294967296);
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

/** Sparks: spikes with probability p(t) per sample, rung through two band-passes. */
function crackler(p, f1 = 3600, f2 = 1100) {
	const a = biquad('bp', f1, 2.2), b = biquad('bp', f2, 1.4), h = biquad('hp', 300, 0.7);
	return t => {
		const x = rnd() < p(t) ? noise() * (0.4 + 0.6 * rnd()) * 6 : 0;
		return h(a(x) * 0.8 + b(x) * 0.5);
	};
}

/** A buzzing tone at frequency f(t) (phase accumulated), square-ish, chopped at am(t) Hz. */
function buzzer(drive = 3) {
	let ph = 0, aph = 0;
	return (f, am, depth = 0.8) => {
		ph += TAU * f / SR;
		aph += TAU * am / SR;
		const chop = 1 - depth * (0.5 + 0.5 * Math.sin(aph));
		return Math.tanh(drive * Math.sin(ph)) / Math.tanh(drive) * chop;
	};
}

/** Renders fn's samples, peak-normalises them in place (they may go past 1 before that) and encodes the .ogg.
 *  loop: the body is crossfaded into what came just before it, so the last sample runs on into the first. */
// drive: soft-clips the sound (tanh) after normalising, so a short crack doesn't leave the body of the sound quiet
function render(name, seconds, fn, seedValue, loop = false, drive = 0) {
	seed = seedValue;
	const n = Math.round(seconds * SR), fade = Math.round(0.15 * SR), warm = loop ? Math.round(0.05 * SR) : 0;
	const total = loop ? n + fade + warm : n, x = new Float32Array(total);
	const step = fn();
	for (let i = 0; i < total; i++) x[i] = step(i / SR, i);
	let s;
	if (loop) {
		// body = x[warm+fade .. +n); its last `fade` samples blend into x[warm .. warm+fade), the samples right before its start,
		// which lie a whole number of every tone's periods earlier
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
		for (let i = 0; i < f; i++) s[n - 1 - i] *= i / f;
	}
	if (drive > 0) {
		let p0 = 0;
		for (const v of s) p0 = Math.max(p0, Math.abs(v));
		for (let i = 0; i < s.length; i++) s[i] = Math.tanh(drive * s[i] / p0) / Math.tanh(drive);
	}
	let peak = 0, sum = 0;
	for (const v of s) { peak = Math.max(peak, Math.abs(v)); sum += v * v; }
	const g = 0.89 / peak;
	let end = s.length;
	for (let i = 0; i < s.length; i++) s[i] *= g;
	if (!loop) while (end > 0 && Math.abs(s[end - 1]) < 0.002) end--;
	const wav = path.join(TMP, name + '.wav');
	audio.write(wav, SR, s.subarray(0, end));
	const ogg = path.join(OUT, name + '.ogg');
	fs.mkdirSync(OUT, { recursive: true });
	execFileSync(FF, ['-hide_banner', '-loglevel', 'error', '-y', '-i', wav, '-ac', '1', '-c:a', 'libvorbis', '-q:a', '5', ogg]);
	if (PREVIEW) fs.copyFileSync(wav, path.join(PREVIEW, name + '.wav'));
	const rms = 20 * Math.log10(Math.sqrt(sum / s.length) * g);
	console.log(`${name.padEnd(10)} ${(end / SR).toFixed(2)} s, rms ${rms.toFixed(1)} dB, ${(fs.statSync(ogg).size / 1024).toFixed(0)} KB`);
}

const env = (t, attack, decay) => Math.min(1, t / attack) * Math.exp(-t * decay);

// crackle: the beam's loop (2 s): an arc's buzz at 100 Hz, pulsing 5 times a second, with sparks snapping through it
render('crackle', 2.0, () => {
	const bz = buzzer(2.5), lp = biquad('lp', 2600, 0.7);
	const sp = crackler(t => 0.0016 + 0.0024 * Math.pow(0.5 + 0.5 * Math.sin(TAU * 3 * t + 1), 3));
	const hiss = biquad('hp', 5000, 0.7);
	return t => {
		const pulse = 0.6 + 0.4 * Math.abs(Math.sin(TAU * 2.5 * t));
		return lp(bz(100, 50, 0.5)) * 0.32 * pulse + sp(t) + hiss(noise()) * 0.05 * pulse;
	};
}, 11, true);

// zaps: a hit landing: a snap, a buzzing tone falling fast, sparks dying away
for (const [k, f0, f1, decay, sd] of [[1, 2600, 260, 8, 21], [2, 3200, 340, 9.5, 22], [3, 2200, 200, 7, 23]]) {
	render('zap' + k, 0.5, () => {
		const bz = buzzer(4), sp = crackler(t => 0.02 * Math.exp(-t * 9)), hp = biquad('hp', 700, 0.7);
		return t => {
			const f = f1 + (f0 - f1) * Math.exp(-t * 11);
			const crack = t < 0.02 ? hp(noise()) * Math.exp(-t * 220) * 1.6 : hp(0);
			return bz(f, 55 + 30 * t, 0.7) * env(t, 0.003, decay) * 0.55 + sp(t) * 0.7 + crack;
		};
	}, sd, false, 3);
}

// charge: the breath drawing in: a whine rising to a scream, chopped faster and faster, sparks thickening; cut off sharp
render('charge', 1.15, () => {
	const bz = buzzer(3), sp = crackler(t => 0.0008 + 0.012 * Math.pow(t / 1.15, 2)), lp = biquad('lp', 6000, 0.7);
	return t => {
		const k = t / 1.15;
		const f = 120 + 1600 * k * k;
		const a = Math.min(1, k * 1.4) * (k > 0.96 ? Math.max(0, (1 - k) / 0.04) : 1);
		return lp(bz(f, 20 + 60 * k, 0.6)) * a * 0.5 + sp(t) * (0.3 + 0.7 * k);
	};
}, 31);

// hum: power gathering (discharge, spokes, the hush before he comes down): a deep throbbing transformer hum swelling up
render('hum', 3.2, () => {
	const lp = biquad('lp', 1600, 0.7), sp = crackler(t => 0.0004 + 0.002 * t / 3.2, 2400, 700);
	return t => {
		let x = 0;
		for (const [h, g] of [[1, 1], [2, 0.7], [3, 0.45], [4, 0.3], [6, 0.18]]) x += g * Math.sin(TAU * 50 * h * t) + g * 0.6 * Math.sin(TAU * 50.8 * h * t);
		const swell = Math.min(1, t / 2.4) * (t > 2.9 ? Math.max(0, (3.2 - t) / 0.3) : 1);
		return lp(Math.tanh(x * 0.9)) * 0.55 * swell + sp(t) * 0.5 * swell;
	};
}, 41);

// dash: the thunder step: a crack, the rush of air as he streaks past, a falling buzz
render('dash', 0.85, () => {
	const hp = biquad('hp', 600, 0.7), bz = buzzer(4), sp = crackler(t => 0.012 * Math.exp(-t * 5));
	const sweep = [biquad('bp', 3000, 1.2)];
	let bp = sweep[0], lastF = 3000;
	return (t, i) => {
		const f = 450 + 2600 * Math.exp(-t * 4);
		if (i % 64 === 0 && Math.abs(f - lastF) > 1) { bp = biquad('bp', f, 1.2); lastF = f; }
		const whoosh = bp(noise()) * Math.sin(Math.PI * Math.min(1, t / 0.6)) * 0.9;
		const crack = t < 0.03 ? hp(noise()) * Math.exp(-t * 150) * 1.8 : hp(0);
		return crack + whoosh + bz(1800 * Math.exp(-t * 6) + 160, 60, 0.7) * env(t, 0.01, 6) * 0.4 + sp(t) * 0.6;
	};
}, 51, false, 3);

// blink: gone in a flash: a chirp shooting up, a hard crack, a low thump, sparks fizzling out
render('blink', 0.95, () => {
	const bz = buzzer(3), hp = biquad('hp', 500, 0.7), sp = crackler(t => t > 0.18 ? 0.015 * Math.exp(-(t - 0.18) * 5) : 0);
	let ph = 0;
	return t => {
		let x = 0;
		if (t < 0.18) { const k = t / 0.18; x += bz(250 + 4800 * k * k, 40, 0.5) * k * 0.5; }
		const c = t - 0.18;
		if (c >= 0 && c < 0.03) x += hp(noise()) * Math.exp(-c * 170) * 1.8; else hp(0);
		if (c >= 0) { ph += TAU * (70 - 30 * Math.min(1, c * 3)) / SR; x += Math.sin(ph) * Math.exp(-c * 9) * 0.7; }
		return x + sp(t) * 0.7;
	};
}, 61, false, 3);

// orbs: a ball of lightning spat out: a warbling buzz, crackling (two)
for (const [k, base, sd] of [[1, 180, 71], [2, 230, 72]]) {
	render('orb' + k, 1.2, () => {
		const bz = buzzer(3), sp = crackler(t => 0.006), lp = biquad('lp', 3200, 0.7);
		return t => {
			const f = base + 35 * Math.sin(TAU * 7 * t) + 60 * Math.exp(-t * 4);
			const a = Math.min(1, t / 0.06) * (t > 0.8 ? Math.max(0, (1.2 - t) / 0.4) : 1);
			return (lp(bz(f, 33, 0.75)) * 0.5 + sp(t) * 0.6) * a;
		};
	}, sd);
}

// melt: a lightning rod giving way: a fierce sizzle fading, a tone sagging, last sparks
render('melt', 1.4, () => {
	const hp = biquad('hp', 3000, 0.7), sp = crackler(t => 0.01 * Math.exp(-t * 2.5)), lp = biquad('lp', 1200, 0.7);
	let ph = 0, flutter = 0.5;
	return (t, i) => {
		if (i % 480 === 0) flutter = 0.4 + 0.6 * rnd();
		ph += TAU * (900 * Math.exp(-t * 1.6) + 140) / SR;
		return hp(noise()) * flutter * Math.exp(-t * 2.2) * 0.8 + lp(Math.tanh(2 * Math.sin(ph))) * env(t, 0.02, 2.5) * 0.3 + sp(t) * 0.6;
	};
}, 81);

// strikes: a bolt hitting the ground close by: one or two splitting cracks, sizzling sparks, a short rumble (three)
for (const [k, second, rumbleF, sd] of [[1, 0.045, 160, 91], [2, 0.07, 200, 92], [3, 0.03, 130, 93]]) {
	render('strike' + k, 2.2, () => {
		const hp = biquad('hp', 900, 0.7), hp2 = biquad('hp', 400, 0.7), lp = biquad('lp', rumbleF, 0.7), lp2 = biquad('lp', rumbleF * 0.6, 0.7);
		const sp = crackler(t => 0.02 * Math.exp(-t * 7));
		let brown = 0;
		return t => {
			let x = 0;
			x += t < 0.04 ? hp(noise()) * Math.exp(-t * 120) * 2.2 : hp(0);
			const c = t - second;
			x += c >= 0 && c < 0.05 ? hp2(noise()) * Math.exp(-c * 90) * 1.5 : hp2(0);
			brown = brown * 0.995 + noise() * 0.05;
			const roll = 1 + 0.4 * Math.sin(TAU * 3.3 * t) * Math.exp(-t);
			x += lp2(lp(brown)) * 4.5 * env(t, 0.03, 1.8) * roll;
			return x + sp(t) * 0.8;
		};
	}, sd, false, 2.5);
}

fs.rmSync(TMP, { recursive: true, force: true });
