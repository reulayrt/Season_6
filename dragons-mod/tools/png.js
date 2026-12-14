// Minimal PNG read/write (no dependencies): decode any 8-bit-or-less PNG to RGBA, encode RGBA.
const zlib = require('zlib');
const fs = require('fs');

const CRC_TABLE = (() => {
	const t = new Uint32Array(256);
	for (let n = 0; n < 256; n++) {
		let c = n;
		for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
		t[n] = c >>> 0;
	}
	return t;
})();
function crc32(buf) {
	let c = 0xffffffff;
	for (const b of buf) c = CRC_TABLE[(c ^ b) & 0xff] ^ (c >>> 8);
	return (c ^ 0xffffffff) >>> 0;
}

/** Returns {width, height, data: Uint8Array RGBA}. */
function read(file) {
	const buf = fs.readFileSync(file);
	let pos = 8, width, height, depth, type, palette = null, trns = null;
	const idat = [];
	while (pos < buf.length) {
		const len = buf.readUInt32BE(pos);
		const name = buf.toString('ascii', pos + 4, pos + 8);
		const body = buf.subarray(pos + 8, pos + 8 + len);
		if (name === 'IHDR') {
			width = body.readUInt32BE(0); height = body.readUInt32BE(4); depth = body[8]; type = body[9];
			if (body[12] !== 0) throw new Error(file + ': interlaced PNG not supported');
		} else if (name === 'PLTE') palette = body;
		else if (name === 'tRNS') trns = body;
		else if (name === 'IDAT') idat.push(body);
		pos += 12 + len;
	}
	const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[type];
	const bpp = Math.max(1, (channels * depth) >> 3);
	const stride = Math.ceil(width * channels * depth / 8);
	const raw = zlib.inflateSync(Buffer.concat(idat));
	const rows = [];
	let prev = Buffer.alloc(stride);
	for (let y = 0; y < height; y++) {
		const f = raw[y * (stride + 1)];
		const line = Buffer.from(raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1)));
		for (let i = 0; i < stride; i++) {
			const a = i >= bpp ? line[i - bpp] : 0, b = prev[i], c = i >= bpp ? prev[i - bpp] : 0;
			let v = line[i];
			if (f === 1) v += a;
			else if (f === 2) v += b;
			else if (f === 3) v += (a + b) >> 1;
			else if (f === 4) {
				const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
				v += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
			}
			line[i] = v & 0xff;
		}
		rows.push(line);
		prev = line;
	}
	const data = new Uint8Array(width * height * 4);
	const sample = (line, idx) => {
		if (depth === 8) return line[idx];
		const per = 8 / depth, byte = line[Math.floor(idx / per)], shift = 8 - depth * (idx % per + 1);
		return (byte >> shift) & ((1 << depth) - 1);
	};
	for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
		const o = (y * width + x) * 4, line = rows[y];
		if (type === 3) {
			const i = sample(line, x);
			data[o] = palette[i * 3]; data[o + 1] = palette[i * 3 + 1]; data[o + 2] = palette[i * 3 + 2];
			data[o + 3] = trns && i < trns.length ? trns[i] : 255;
		} else if (depth !== 8) throw new Error(file + ': only 8-bit truecolor/grey supported');
		else if (type === 6) for (let k = 0; k < 4; k++) data[o + k] = line[x * 4 + k];
		else if (type === 2) { data[o] = line[x * 3]; data[o + 1] = line[x * 3 + 1]; data[o + 2] = line[x * 3 + 2]; data[o + 3] = 255; }
		else if (type === 4) { data[o] = data[o + 1] = data[o + 2] = line[x * 2]; data[o + 3] = line[x * 2 + 1]; }
		else { data[o] = data[o + 1] = data[o + 2] = line[x]; data[o + 3] = 255; }
	}
	return { width, height, data };
}

function chunk(name, body) {
	const len = Buffer.alloc(4); len.writeUInt32BE(body.length);
	const nb = Buffer.concat([Buffer.from(name, 'ascii'), body]);
	const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(nb));
	return Buffer.concat([len, nb, crc]);
}

/** Writes RGBA (8-bit, colour type 6). */
function write(file, img) {
	const { width, height, data } = img;
	const ihdr = Buffer.alloc(13);
	ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4); ihdr[8] = 8; ihdr[9] = 6;
	const raw = Buffer.alloc(height * (width * 4 + 1));
	for (let y = 0; y < height; y++) {
		raw[y * (width * 4 + 1)] = 0;
		Buffer.from(data.buffer, data.byteOffset + y * width * 4, width * 4).copy(raw, y * (width * 4 + 1) + 1);
	}
	fs.writeFileSync(file, Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr),
		chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

function create(width, height) { return { width, height, data: new Uint8Array(width * height * 4) }; }

/** Nearest-neighbour upscale (previews). */
function scale(img, s) {
	const out = create(img.width * s, img.height * s);
	for (let y = 0; y < out.height; y++) for (let x = 0; x < out.width; x++) {
		const i = ((y / s | 0) * img.width + (x / s | 0)) * 4, o = (y * out.width + x) * 4;
		for (let k = 0; k < 4; k++) out.data[o + k] = img.data[i + k];
	}
	return out;
}

module.exports = { read, write, create, scale };
