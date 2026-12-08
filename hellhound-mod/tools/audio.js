// Small audio helpers for make_howls.sh (16-bit PCM WAV only, no dependencies).
//   node audio.js ir <out.wav> [seconds] [rt60]     cavern impulse response for ffmpeg afir
//   node audio.js norm <in.wav> <out.wav> [peak]    peak-normalise, trim trailing silence, print stats
const fs = require('fs');

function read(file) {
	const b = fs.readFileSync(file);
	let o = 12, fmt, data;
	while (o < b.length) {
		const id = b.toString('ascii', o, o + 4), n = b.readUInt32LE(o + 4);
		if (id === 'fmt ') fmt = { ch: b.readUInt16LE(o + 10), rate: b.readUInt32LE(o + 12) };
		if (id === 'data') data = b.subarray(o + 8, o + 8 + n);
		o += 8 + n + (n & 1);
	}
	const n = data.length / 2 / fmt.ch, s = new Float32Array(n);
	for (let i = 0; i < n; i++) {
		let v = 0;
		for (let c = 0; c < fmt.ch; c++) v += data.readInt16LE((i * fmt.ch + c) * 2);
		s[i] = v / fmt.ch / 32768;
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

/** Direct sound + early reflections (a rocky hall) + a dense noise tail that darkens as it decays. */
function ir(out, seconds = 3.2, rt60 = 2.6) {
	const rate = 48000, n = Math.floor(rate * seconds), s = new Float32Array(n);
	let seed = 12345;
	const rnd = () => ((seed = (seed * 1103515245 + 12345) >>> 0) / 4294967296) * 2 - 1;
	s[0] = 1.0;
	for (const [ms, g] of [[23, 0.55], [41, -0.45], [67, 0.4], [97, -0.33], [131, 0.3], [173, -0.24], [229, 0.2], [293, -0.15]])
		s[Math.floor(ms * rate / 1000)] += g;
	const k = Math.log(1000) / rt60;
	let lp = 0;
	for (let i = Math.floor(0.02 * rate); i < n; i++) {
		const t = i / rate, a = Math.min(1, (t - 0.02) / 0.08) * Math.exp(-k * t) * 0.32;
		lp += (0.55 * Math.exp(-t * 0.9) + 0.06) * (rnd() - lp);
		s[i] += lp * a * 2.2;
	}
	write(out, rate, s);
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
	console.log(`${out.split(/[\/]/).pop()}: ${(end / rate).toFixed(2)} s, gain ${g.toFixed(2)}, rms ${(20 * Math.log10(Math.sqrt(sum / s.length) * g)).toFixed(1)} dB`);
}

const [cmd, ...a] = process.argv.slice(2);
if (cmd === 'ir') ir(a[0], +(a[1] || 3.2), +(a[2] || 2.6));
else if (cmd === 'norm') norm(a[0], a[1], +(a[2] || 0.89));
else { console.error('usage: node audio.js ir|norm ...'); process.exit(1); }
