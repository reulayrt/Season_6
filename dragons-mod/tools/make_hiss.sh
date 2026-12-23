#!/bin/bash
# Glacius' frost-breath hiss (dragons 1.7.0): synthesized from noise, no recordings. Run from the repo root:
#   bash dragons-mod/tools/make_hiss.sh
# Uses Phonon's ffmpeg (phonon/tools/ffmpeg.exe, downloaded by the server the first time a Phonon song is added).
# Three noise layers: a bright hiss (white, high-passed, with a slow swell), a breathy middle (pink, band-passed) and a
# low rush (brown, low-passed), limited, mono 48 kHz Vorbis, 3.2 s. The swell (0.625 Hz) and tremolos (5 / 2.5 Hz) fit
# the length a whole number of times, so the sound loops without a seam (client.LoopSound plays it while she breathes).
set -e
FF=phonon/tools/ffmpeg.exe
OUT=dragons-mod/src/main/resources/assets/dragons/sounds/entity/glacius
mkdir -p "$OUT"
$FF -hide_banner -loglevel error -y \
	-f lavfi -i "anoisesrc=d=3.2:c=white:a=0.7:r=48000:seed=17" \
	-f lavfi -i "anoisesrc=d=3.2:c=pink:a=0.6:r=48000:seed=29" \
	-f lavfi -i "anoisesrc=d=3.2:c=brown:a=0.7:r=48000:seed=41" \
	-filter_complex "[0]highpass=f=2600,lowpass=f=12000,tremolo=f=5:d=0.22,volume='0.85+0.15*sin(2*PI*t*0.625)':eval=frame[h];[1]bandpass=f=1400:width_type=o:w=1.4,volume=0.55[m];[2]lowpass=f=420,volume=0.9,tremolo=f=2.5:d=0.3[r];[h][m][r]amix=inputs=3:normalize=0,alimiter=limit=0.8,volume=0.6" \
	-ac 1 -c:a libvorbis -q:a 5 "$OUT/breath_hiss.ogg"
$FF -hide_banner -i "$OUT/breath_hiss.ogg" -af volumedetect -f null - 2>&1 | grep -E "mean_volume|max_volume"
