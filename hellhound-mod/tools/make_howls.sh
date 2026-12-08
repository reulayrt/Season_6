#!/bin/bash
# Builds assets/hellhound/sounds/entity/hellhound/howl1-3.ogg from a public-domain wolf chorus
# ("Wolf howls.ogg", U.S. Fish and Wildlife Service, Wikimedia Commons, PD-USGov-FWS).
# Each howl: a 4-5 s excerpt, pitched down x0.75 (slower, bigger animal), an octave-down layer,
# a cavern reverb (convolution with tools/audio.js ir) and two slap echoes, mono Vorbis.
# Needs node, curl and an ffmpeg with libvorbis + rubberband (Phonon's server download in
# ../phonon/tools works). Run from hellhound-mod/: bash tools/make_howls.sh
set -e
cd "$(dirname "$0")/.."
FF=${FFMPEG:-../phonon/tools/ffmpeg.exe}; [ -x "$FF" ] || FF=ffmpeg
OUT=src/main/resources/assets/hellhound/sounds/entity/hellhound
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
curl -sfL -A "Season6ModTools/1.0" -o "$TMP/src.ogg" "https://upload.wikimedia.org/wikipedia/commons/8/87/Wolf_howls.ogg"
"$FF" -hide_banner -loglevel error -y -i "$TMP/src.ogg" -ac 1 -ar 48000 -c:a pcm_s16le "$TMP/src.wav"
node tools/audio.js ir "$TMP/cavern.wav" 3.2 2.6
mkdir -p "$OUT"
calc() { node -e "console.log(+($1).toFixed(3))"; }
howl() { # name start end (seconds in the source)
	local len=$(calc "$3-$2")
	"$FF" -hide_banner -loglevel error -y -i "$TMP/src.wav" -i "$TMP/cavern.wav" -filter_complex "\
[0:a]atrim=$2:$3,asetpts=PTS-STARTPTS,highpass=f=140,lowpass=f=6500,afade=t=in:d=0.15,afade=t=out:st=$(calc "$len-0.7"):d=0.7,asetrate=36000,aresample=48000,asplit=2[m][s];\
[s]rubberband=pitch=0.5,lowpass=f=1000,volume=0.45[sub];\
[m][sub]amix=inputs=2:normalize=0,apad=pad_dur=4,asplit=2[dry][wi];\
[1:a]aresample=48000[ir];[wi][ir]afir[wet];\
[dry][wet]amix=inputs=2:weights='1 0.6':normalize=0,aecho=0.85:0.9:420|840:0.26|0.12,atrim=0:$(calc "$len/0.75+3"),afade=t=out:st=$(calc "$len/0.75+2.2"):d=0.8,aformat=channel_layouts=mono[o]" \
		-map "[o]" -c:a pcm_s16le -ar 48000 "$TMP/$1.raw.wav"
	node tools/audio.js norm "$TMP/$1.raw.wav" "$TMP/$1.wav" 0.89
	"$FF" -hide_banner -loglevel error -y -i "$TMP/$1.wav" -ac 1 -c:a libvorbis -q:a 5 "$OUT/$1.ogg"
	[ -n "$PREVIEW" ] && cp "$TMP/$1.wav" "$PREVIEW/" || true
}
howl howl1 3.4 7.4    # steady ~500 Hz howl over the pack
howl howl2 13.3 17.4
howl howl3 21.4 26.1  # long falling howl
ls -l "$OUT"
