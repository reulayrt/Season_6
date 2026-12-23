// Small audio helpers for make_roars.js (reads 16-bit or 32-bit float WAV, writes 16-bit; no dependencies). Grown from hellhound-mod/tools/audio.js.
//   node audio.js ir <out.wav> <kind>              impulse response for ffmpeg afir: ice | crater
//   node audio.js norm <in.wav> <out.wav> [peak]    peak-normalise, trim trailing silence, print stats
const fs = require('fs');

/**
 * A seeded random generator (mulberry32), values in [0, 1). 1.9.0-1.10.0 used an LCG whose multiply overflowed doubles
 * (seed * 1103515245 is past 2^53), which fell into short cycles: its noise was a comb of tones (the impulse responses
 * carried peaks ~9 dB over the noise, and the 1.10.0 zaps buzzed with them).
 */
function rng(seed) {
	let s = seed >>> 0;
	return () => {
		let t = (s = (s + 0x6D2B79F5) >>> 0);
		t = Math.imul(t ^ (t >>> 15), t | 1);
		t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
		return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
	};
}

function read(file) {
	const b = fs.readFileSync(file);
	let o = 12, fmt, data;
	while (o < b.length) {
		const id = b.toString('ascii', o, o + 4), n = b.readUInt32LE(o + 4);
		if (id === 'fmt ') fmt = { code: b.readUInt16LE(o + 8), ch: b.readUInt16LE(o + 10), rate: b.readUInt32LE(o + 12), bits: b.readUInt16LE(o + 22) };
		if (id === 'data') data = b.subarray(o + 8, o + 8 + n);
		o += 8 + n + (n & 1);
	}
	const float = fmt.code === 3 || fmt.bits === 32, bytes = float ? 4 : 2; // ffmpeg writes pcm_f32le with WAVE_FORMAT_EXTENSIBLE
	const n = data.length / bytes / fmt.ch, s = new Float32Array(n);
	for (let i = 0; i < n; i++) {
		let v = 0;
		for (let c = 0; c < fmt.ch; c++) v += float ? data.readFloatLE((i * fmt.ch + c) * 4) : data.readInt16LE((i * fmt.ch + c) * 2) / 32768;
		s[i] = v / fmt.ch;
	}
	return { rate: fmt.rate, s };
}

function write(file, rate, s) {
	const b = Buffer.alloc(44 + s.length * 2);
	b.write('RIFF', 0); b.writeUInt32LE(36 + s.length * 2, 4); b.write('WAVEfmt ', 8);
	b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22);
	b.writeUInt32LE(rate, 24); b.writeUInt32LE(rate * 2, 28); b.writeUInt16LE(2, 32); b.writeUInt16LE(16, 34);
	b.write('data', 36); b.writeUInt32LE(s.length * 2, 40);
	for (let i = 0; i < s.length; i++) b.writeInt16LE(Math.max(-32768, Math.min(32767, Math.round(s[i] * 32767))), 44 + i * 2);
	fs.writeFileSync(file, b);
}

/**
 * Rooms: a few early reflections off the walls, then a dense noise tail that darkens as it decays, plus `ring`:
 * narrow bands that keep ringing after the rest has died (the chamber "singing" or moaning back at the roar).
 *   ice:    a vast ice chamber: wide, late reflections, a long bright tail and high whistling bands (Glacius)
 *   crater: a volcanic throat: hard rock walls, a long dark tail and low moaning bands (Vorgrath)
 * ring: [centre Hz, bandwidth Hz, its own rt60 s, share of the tail's energy]
 */
const ROOMS = {
	ice: { seconds: 7.0, rt60: 5.6, bright: 0.9, darken: 0.28, floor: 0.25, gain: 0.3,
		early: [[37, 0.45], [71, -0.42], [109, 0.4], [151, -0.36], [199, 0.34], [257, -0.3], [331, 0.27], [409, -0.24], [497, 0.2], [601, -0.16]],
		ring: [[880, 40, 6.5, 0.05], [1320, 55, 6.0, 0.04], [1980, 75, 5.0, 0.03]] },
	crater: { seconds: 6.5, rt60: 5.0, bright: 0.45, darken: 1.0, floor: 0.06, gain: 0.34,
		early: [[23, 0.55], [47, -0.48], [79, 0.42], [113, -0.38], [157, 0.33], [211, -0.28], [277, 0.24], [353, -0.2], [439, 0.16]],
		ring: [[110, 18, 6.0, 0.05], [165, 24, 5.5, 0.04], [247, 32, 5.0, 0.03]] },
	// storm: open sky over the sea (Mythrax, 1.10.0): few, far reflections, a shorter tail, and very low bands that
	// rumble on under it like thunder rolling away
	storm: { seconds: 6.0, rt60: 3.6, bright: 0.55, darken: 0.7, floor: 0.08, gain: 0.3,
		early: [[61, 0.3], [133, -0.26], [227, 0.2], [349, -0.15]],
		ring: [[62, 16, 5.0, 0.06], [93, 20, 4.5, 0.04]] },
	// tempest: the same open sky for Mythrax's roars (1.18.0): a little longer and brighter, its ringing bands at 330 /
	// 495 Hz (between the ice chamber's whistle and the crater's moan; storm's 62 / 93 Hz bands outweighed his voice)
	tempest: { seconds: 6.0, rt60: 4.0, bright: 0.65, darken: 0.55, floor: 0.08, gain: 0.3,
		early: [[61, 0.3], [133, -0.26], [227, 0.2], [349, -0.15]],
		ring: [[330, 30, 4.0, 0.035], [495, 40, 3.5, 0.025]] },
	// void: the Ascendant's emptiness (1.22.0): almost no early reflections, a long dark tail, ringing at 411 / 487 Hz (the
	// shimmer of the end portal's chord, pitched down: its theme)
	void: { seconds: 7.5, rt60: 6.0, bright: 0.5, darken: 0.6, floor: 0.06, gain: 0.3,
		early: [[83, 0.22], [191, -0.18], [317, 0.14]],
		ring: [[411, 22, 6.0, 0.05], [487, 26, 5.5, 0.04], [92, 14, 6.5, 0.04]] },
	// near: a little space round a pet (dragons 1.12.0): a few close reflections and a short, soft tail, no ringing
	near: { seconds: 1.0, rt60: 0.45, bright: 0.6, darken: 1.5, floor: 0.1, gain: 0.3,
		early: [[9, 0.3], [17, -0.24], [29, 0.18], [43, -0.12]] },
};

/** 32-bit float WAV (the impulse responses: their late tails are far below 16-bit steps). */
function writeFloat(file, rate, s) {
	const b = Buffer.alloc(44 + s.length * 4);
	b.write('RIFF', 0); b.writeUInt32LE(36 + s.length * 4, 4); b.write('WAVEfmt ', 8);
	b.writeUInt32LE(16, 16); b.writeUInt16LE(3, 20); b.writeUInt16LE(1, 22);
	b.writeUInt32LE(rate, 24); b.writeUInt32LE(rate * 4, 28); b.writeUInt16LE(4, 32); b.writeUInt16LE(32, 34);
	b.write('data', 36); b.writeUInt32LE(s.length * 4, 40);
	for (let i = 0; i < s.length; i++) b.writeFloatLE(s[i], 44 + i * 4);
	fs.writeFileSync(file, b);
}

/**
 * The room alone (no direct sound: the dry signal is mixed in separately), scaled to unit energy, so a wet weight of
 * w gives a reverb about w times the dry level (use with afir gtype=none: its default peak gain made the tail ~40 dB
 * quieter than the roar).
 */
function ir(out, kind) {
	const r = ROOMS[kind];
	if (!r) throw new Error('unknown room ' + kind);
	const rate = 48000, n = Math.floor(rate * r.seconds), s = new Float32Array(n);
	const r01 = rng(12345), rnd = () => r01() * 2 - 1;
	for (const [ms, g] of r.early) s[Math.floor(ms * rate / 1000)] += g;
	const k = Math.log(1000) / r.rt60, start = r.early[0][0] / 1000;
	let lp = 0;
	for (let i = Math.floor(start * rate); i < n; i++) {
		const t = i / rate, a = Math.min(1, (t - start) / 0.08) * Math.exp(-k * t) * r.gain;
		lp += (r.bright * Math.exp(-t * r.darken) + r.floor) * (rnd() - lp);
		s[i] += lp * a * 2.2;
	}
	let tail = 0;
	for (const v of s) tail += v * v;
	for (const [f, bw, rt, share] of r.ring || []) {
		// 2-pole resonator on white noise: a whistling (or moaning) band, slowly swelling in, decaying over rt
		const R = Math.exp(-Math.PI * bw / rate), c = 2 * R * Math.cos(2 * Math.PI * f / rate), band = new Float32Array(n);
		let y1 = 0, y2 = 0, e = 0;
		const kb = Math.log(1000) / rt;
		for (let i = Math.floor(start * rate); i < n; i++) {
			const t = i / rate, y = rnd() + c * y1 - R * R * y2;
			y2 = y1; y1 = y;
			band[i] = y * Math.min(1, (t - start) / 0.25) * Math.exp(-kb * t);
			e += band[i] * band[i];
		}
		const g = Math.sqrt(share * tail / e);
		for (let i = 0; i < n; i++) s[i] += band[i] * g;
	}
	let e = 0;
	for (const v of s) e += v * v;
	for (let i = 0; i < n; i++) s[i] /= Math.sqrt(e);
	writeFloat(out, rate, s);
}

function norm(inp, out, target = 0.89) {
	const { rate, s } = read(inp);
	let peak = 0, sum = 0;
	for (const v of s) { peak = Math.max(peak, Math.abs(v)); sum += v * v; }
	const g = target / peak;
	for (let i = 0; i < s.length; i++) s[i] *= g;
	let end = s.length;
	while (end > 0 && Math.abs(s[end - 1]) < 0.002) end--;
	write(out, rate, s.subarray(0, end));
	return `${(end / rate).toFixed(2)} s, gain ${g.toFixed(2)}, rms ${(20 * Math.log10(Math.sqrt(sum / s.length) * g)).toFixed(1)} dB`;
}

/** Active level (dB) of from..to seconds: mean power of the loudest half of its 50 ms frames, above `hp` Hz. */
function level(file, from, to, hp = 45) {
	const { rate, s } = read(file);
	const a = Math.floor(from * rate), b = Math.min(s.length, Math.floor(to * rate)), hop = Math.floor(rate * 0.05);
	const k = Math.exp(-2 * Math.PI * hp / rate), p = [];
	let lp = 0, acc = 0, m = 0;
	for (let i = a; i < b; i++) {
		lp = k * lp + (1 - k) * s[i];
		const v = s[i] - lp;
		acc += v * v;
		if (++m === hop) { p.push(acc / hop); acc = 0; m = 0; }
	}
	p.sort((x, y) => y - x);
	const top = p.slice(0, Math.max(1, p.length >> 1));
	return 10 * Math.log10(top.reduce((x, y) => x + y, 0) / top.length + 1e-12);
}

module.exports = { rng, read, write, ir, norm, level };

if (require.main === module) {
	const [cmd, ...a] = process.argv.slice(2);
	if (cmd === 'ir') ir(a[0], a[1]);
	else if (cmd === 'norm') console.log(norm(a[0], a[1], +(a[2] || 0.89)));
	else { console.error('usage: node audio.js ir|norm ...'); process.exit(1); }
}
