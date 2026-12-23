// The public-domain recordings the dragons' sounds are built from (make_roars.js, make_zaps.js); credits in
// assets/dragons/CREDITS.txt. They are downloaded into the temp folder when a script runs (never into git) and turned
// into mono 48 kHz WAVs there (denoised / declicked where the recording needs it).
'use strict';
const fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');

const ROOT = path.resolve(__dirname, '..', '..');
const FF = process.env.FFMPEG || path.join(ROOT, 'phonon', 'tools', 'ffmpeg.exe');
const CACHE = path.join(os.tmpdir(), 'dragons_roar_src');

const NPS = 'https://www.nps.gov/nps-audiovideo/legacy/mp3/imr/avElement/';
const COMMONS = 'https://upload.wikimedia.org/wikipedia/commons/';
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
	// bull elk bugling on the shore of Yellowstone Lake in the rut (NPS & MSU Acoustic Atlas / Jennifer Jerrett, 2016)
	elkrut: NPS + 'yell-YELLLakeElkRut20160913T004ms1.mp3',
	// a wolf pack howling near an elk kill at Soda Butte (NPS & MSU Acoustic Atlas / Jennifer Jerrett, 2016)
	wolves: NPS + 'yell-YELLWolves20160111T20ms2.mp3',
	// a single wolf howling (NPS & MSU Acoustic Atlas / Jennifer Jerrett, 2016)
	wolf: NPS + 'yell-YELLWolfvCar20160111T22ms2.mp3',
	// American alligator bellowing (U.S. Fish and Wildlife Service, Wikimedia Commons, PD-USGov-FWS)
	gator: COMMONS + '1/1a/Alligatorbellow1.ogg',
	// a male lion roaring in captivity (Wikimedia Commons user த*உழவன், 2010, PD-self)
	lion: COMMONS + '7/7d/Lion_raring-sound1TamilNadu178.ogg',
	// --- Mythrax (1.11.0) ---
	// a bald eagle calling from a tree on a rainy day, Peale Island, Yellowstone Lake (NPS & MSU Acoustic Atlas / Jennifer Jerrett, 2016)
	eagle: NPS + 'yell-YELLBAEA20160912T07ms.mp3',
	// rain and thunder (Wikimedia Commons user Caesar, "Rain and thunder.ogg", public domain)
	thunder: COMMONS + '4/42/Rain_and_thunder.ogg',
	// thunder and rain (Wikimedia Commons user ezwa, "Thunder and rain on a v.ogg", public domain)
	thunder2: COMMONS + 'e/e7/Thunder_and_rain_on_a_v.ogg',
	// a summer thunderstorm over the Absaroka Mountains (NPS / Jennifer Jerrett, 2014)
	thunder3: NPS + 'yell-Thunderandbirds140704.mp3',
	// the Maple Fire at 10 am, 15 feet from burning lodgepole pines: crackling, then a clump of trees torching (NPS / Jennifer Jerrett, 2016)
	fire: NPS + 'yell-YELLMapleFire20160814T04ms3.mp3',
};
const NOISY = new Set(['lion', 'gator', 'elkrut', 'eagle']); // background hiss / crowd / lake / rain: spectral denoise before use
const CLICKY = new Set(['grizzly', 'growls', 'gator']); // bones cracking, jaw pops: declick

function ff(args) {
	execFileSync(FF, ['-hide_banner', '-loglevel', 'error', '-y', ...args], { stdio: ['ignore', 'inherit', 'inherit'] });
}

/** Downloads every recording not yet in the cache and converts it; returns the cache folder (wav = CACHE/<key>.wav). */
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
	return CACHE;
}

module.exports = { FF, CACHE, SOURCES, ff, fetchSources, wav: (k) => path.join(CACHE, k + '.wav') };
