// Small audio helpers for make_roars.js (reads 16-bit or 32-bit float WAV, writes 16-bit; no dependencies). Grown from hellhound-mod/tools/audio.js.
//   node audio.js ir <out.wav> <kind>              impulse response for ffmpeg afir: ice | crater | close
//   node audio.js norm <in.wav> <out.wav> [peak]    peak-normalise, trim trailing silence, print stats
const fs = require('fs');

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
 * Rooms: direct sound, a few early reflections, then a dense noise tail that darkens as it decays.
 *   ice:    a vast glacier hall: wide, late reflections and a long, bright tail (Glacius)
 *   crater: a volcanic throat: close, hard rock walls and a dark, rumbling tail (Vorgrath)
 *   close:  a short, tight room for hurt sounds
 */
const ROOMS = {
	ice: { seconds: 4.2, rt60: 3.6, bright: 0.85, darken: 0.45, floor: 0.2, gain: 0.3,
		early: [[31, 0.5], [53, -0.42], [79, 0.38], [113, -0.33], [149, 0.3], [197, -0.26], [263, 0.22], [331, -0.18], [419, 0.14]] },
	crater: { seconds: 3.8, rt60: 3.1, bright: 0.45, darken: 1.3, floor: 0.05, gain: 0.34,
		early: [[19, 0.6], [37, -0.5], [61, 0.42], [89, -0.36], [127, 0.3], [181, -0.24], [241, 0.2], [307, -0.15]] },
	close: { seconds: 1.6, rt60: 1.0, bright: 0.6, darken: 1.0, floor: 0.1, gain: 0.3,
		early: [[13, 0.5], [29, -0.4], [47, 0.3], [71, -0.22]] },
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
	let seed = 12345;
	const rnd = () => ((seed = (seed * 1103515245 + 12345) >>> 0) / 4294967296) * 2 - 1;
	for (const [ms, g] of r.early) s[Math.floor(ms * rate / 1000)] += g;
	const k = Math.log(1000) / r.rt60, start = r.early[0][0] / 1000;
	let lp = 0;
	for (let i = Math.floor(start * rate); i < n; i++) {
		const t = i / rate, a = Math.min(1, (t - start) / 0.08) * Math.exp(-k * t) * r.gain;
		lp += (r.bright * Math.exp(-t * r.darken) + r.floor) * (rnd() - lp);
		s[i] += lp * a * 2.2;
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

module.exports = { read, write, ir, norm };

if (require.main === module) {
	const [cmd, ...a] = process.argv.slice(2);
	if (cmd === 'ir') ir(a[0], a[1]);
	else if (cmd === 'norm') console.log(norm(a[0], a[1], +(a[2] || 0.89)));
	else { console.error('usage: node audio.js ir|norm ...'); process.exit(1); }
}
