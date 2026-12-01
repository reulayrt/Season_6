#!/bin/bash
# Generates the railworks car body models: multipart blockstates (base + firebox door + painted
# body/trim parts in all 17 paints) under assets/railworks. Run from anywhere: bash tools/make_car_models.sh
set -e
cd "$(dirname "$0")/.."
M=src/main/resources/assets/railworks/models/block
B=src/main/resources/assets/railworks/blockstates
rm -f $M/locomotive_body*.json $M/boiler_body*.json $M/tender_body.json $M/cargo_body_*.json $M/passenger_body.json
rm -rf $M/locomotive $M/boiler $M/tender $M/cargo $M/passenger
PAINTS="white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black"

# box FROM TO TEX [emission] [sides]
box() {
	local l=""
	[ -n "$4" ] && l="\"light_emission\": $4, "
	if [ "$5" = "sides" ]; then
		echo "{ \"from\": [$1], \"to\": [$2], $l\"faces\": { \"west\": { \"texture\": \"#$3\" }, \"east\": { \"texture\": \"#$3\" } } }"
	else
		echo "{ \"from\": [$1], \"to\": [$2], $l\"faces\": { \"down\": { \"texture\": \"#$3\" }, \"up\": { \"texture\": \"#$3\" }, \"north\": { \"texture\": \"#$3\" }, \"south\": { \"texture\": \"#$3\" }, \"west\": { \"texture\": \"#$3\" }, \"east\": { \"texture\": \"#$3\" } } }"
	fi
}
# model FILE TEXTURES ELEMENT...
model() {
	local f=$1 t=$2
	shift 2
	mkdir -p "$(dirname "$f")"
	local els
	els=$(printf '%s,\n    ' "$@")
	els=${els%,*}
	printf '{ "textures": { %s },\n  "elements": [\n    %s\n  ]\n}\n' "$t" "$els" > "$f"
}
child() {
	mkdir -p "$(dirname "$1")"
	echo "{ \"parent\": \"$2\", \"textures\": { $3 } }" > "$1"
}
# painted CAR PART NONE_TEXTURES FN(color)
painted() {
	local car=$1 part=$2 none=$3 fn=$4
	child "$M/$car/${part}_none.json" "railworks:block/$car/${part}_template" "$none"
	for c in $PAINTS; do child "$M/$car/${part}_$c.json" "railworks:block/$car/${part}_template" "$($fn $c)"; done
}
paintparts() {
	local car=$1 out=""
	for p in none $PAINTS; do
		out="$out, { \"when\": { \"body\": \"$p\" }, \"apply\": { \"model\": \"railworks:block/$car/body_$p\" } }, { \"when\": { \"trim\": \"$p\" }, \"apply\": { \"model\": \"railworks:block/$car/trim_$p\" } }"
	done
	echo "$out"
}
lb() { echo "\"paint\": \"minecraft:block/$1_concrete\""; }
bt() { echo "\"band\": \"minecraft:block/$1_concrete\""; }
lt() { echo "\"band\": \"minecraft:block/$1_concrete\", \"roof\": \"minecraft:block/$1_concrete\""; }
pt() { echo "\"cushion\": \"minecraft:block/$1_wool\", \"roof\": \"minecraft:block/$1_concrete\""; }
doorparts() {
	echo ", { \"when\": { \"lit\": \"false\" }, \"apply\": { \"model\": \"railworks:block/$1/door\" } }, { \"when\": { \"lit\": \"true\" }, \"apply\": { \"model\": \"railworks:block/$1/door_lit\" } }"
}

# ---------------- locomotive
model $M/locomotive/base.json '"particle": "minecraft:block/red_terracotta", "frame": "minecraft:block/polished_blackstone", "boiler": "minecraft:block/black_concrete", "front": "minecraft:block/iron_block", "lamp": "minecraft:block/glowstone", "stack": "minecraft:block/blackstone", "cap": "minecraft:block/polished_blackstone_bricks", "dome": "minecraft:block/gold_block"' \
	"$(box '0, 0, -4' '16, 3, 20' frame)" "$(box '3, 3, -4' '13, 13, 12' boiler)" "$(box '3.5, 3.5, -5' '12.5, 12.5, -4' front)" \
	"$(box '6, 8, -5.5' '10, 12, -5' lamp 15)" "$(box '6, 13, -3' '10, 25, 1' stack)" "$(box '5, 25, -4' '11, 27, 2' cap)" "$(box '6, 13, 4' '10, 16, 8' dome)"
model $M/locomotive/door.json '"particle": "minecraft:block/blast_furnace_front", "fire": "minecraft:block/blast_furnace_front"' "$(box '0.9, 4, 14' '15.1, 10, 18' fire '' sides)"
model $M/locomotive/door_lit.json '"particle": "minecraft:block/blast_furnace_front_on", "fire": "minecraft:block/blast_furnace_front_on"' "$(box '0.9, 4, 14' '15.1, 10, 18' fire 15 sides)"
model $M/locomotive/body_template.json '"particle": "#paint"' "$(box '1, 3, 12' '15, 21, 20' paint)"
model $M/locomotive/trim_template.json '"particle": "#band"' "$(box '2.8, 2.8, -1' '13.2, 13.2, 0.5' band)" "$(box '2.8, 2.8, 5' '13.2, 13.2, 6.5' band)" "$(box '0, 21, 11' '16, 22.5, 21' roof)"
painted locomotive body '"paint": "minecraft:block/red_terracotta"' lb
painted locomotive trim '"band": "minecraft:block/red_terracotta", "roof": "minecraft:block/dark_oak_planks"' lt
echo "{ \"multipart\": [ { \"apply\": { \"model\": \"railworks:block/locomotive/base\" } }$(doorparts locomotive)$(paintparts locomotive) ] }" > $B/locomotive_body.json

# ---------------- boiler car
model $M/boiler/base.json '"particle": "minecraft:block/copper_block", "frame": "minecraft:block/polished_blackstone", "end": "minecraft:block/iron_block", "stack": "minecraft:block/blackstone"' \
	"$(box '0, 0, -3' '16, 3, 19' frame)" "$(box '2.5, 3.5, -3' '13.5, 15.5, -2' end)" "$(box '2.5, 3.5, 18' '13.5, 15.5, 19' end)" "$(box '6.5, 16, 6.5' '9.5, 23, 9.5' stack)"
model $M/boiler/door.json '"particle": "minecraft:block/furnace_front", "fire": "minecraft:block/furnace_front"' "$(box '1.9, 5, 6' '14.1, 11, 10' fire '' sides)"
model $M/boiler/door_lit.json '"particle": "minecraft:block/furnace_front_on", "fire": "minecraft:block/furnace_front_on"' "$(box '1.9, 5, 6' '14.1, 11, 10' fire 15 sides)"
model $M/boiler/body_template.json '"particle": "#paint"' "$(box '2, 3, -2' '14, 16, 18' paint)"
model $M/boiler/trim_template.json '"particle": "#band"' "$(box '1.8, 2.8, 3' '14.2, 16.2, 4.5' band)" "$(box '1.8, 2.8, 11.5' '14.2, 16.2, 13' band)"
painted boiler body '"paint": "minecraft:block/copper_block"' lb
painted boiler trim '"band": "minecraft:block/cut_copper"' bt
echo "{ \"multipart\": [ { \"apply\": { \"model\": \"railworks:block/boiler/base\" } }$(doorparts boiler)$(paintparts boiler) ] }" > $B/boiler_body.json

# ---------------- tender
model $M/tender/base.json '"particle": "minecraft:block/dark_oak_planks", "frame": "minecraft:block/polished_blackstone", "coal": "minecraft:block/coal_block"' \
	"$(box '0, 0, -3' '16, 3, 19' frame)" "$(box '2, 14, 0' '14, 17, 16' coal)" "$(box '4, 17, 3' '12, 19, 13' coal)"
model $M/tender/body_template.json '"particle": "#paint"' "$(box '1, 3, -2' '15, 14, 18' paint)"
model $M/tender/trim_template.json '"particle": "#band"' "$(box '0.5, 13, -2.5' '15.5, 14.5, -1' band)" "$(box '0.5, 13, 17' '15.5, 14.5, 18.5' band)"
painted tender body '"paint": "minecraft:block/dark_oak_planks"' lb
painted tender trim '"band": "minecraft:block/dark_oak_log"' bt
echo "{ \"multipart\": [ { \"apply\": { \"model\": \"railworks:block/tender/base\" } }$(paintparts tender) ] }" > $B/tender_body.json

# ---------------- passenger car
model $M/passenger/base.json '"particle": "minecraft:block/green_terracotta", "frame": "minecraft:block/polished_blackstone", "wood": "minecraft:block/spruce_planks"' \
	"$(box '0, 0, -3' '16, 3, 19' frame)" "$(box '1, 6, -1' '15, 14, 0.5' wood)" "$(box '1, 6, 15.5' '15, 14, 17' wood)" \
	"$(box '0, 3, -3' '1.5, 30.5, -1.5' wood)" "$(box '14.5, 3, -3' '16, 30.5, -1.5' wood)" "$(box '0, 3, 17.5' '1.5, 30.5, 19' wood)" "$(box '14.5, 3, 17.5' '16, 30.5, 19' wood)"
model $M/passenger/body_template.json '"particle": "#paint"' "$(box '0, 3, -3' '16, 9, -1' paint)" "$(box '0, 3, 17' '16, 9, 19' paint)"
model $M/passenger/trim_template.json '"particle": "#cushion"' "$(box '1, 3, 0' '15, 6, 5' cushion)" "$(box '1, 3, 11' '15, 6, 16' cushion)" "$(box '-0.5, 30.5, -3.5' '16.5, 32, 19.5' roof)"
painted passenger body '"paint": "minecraft:block/green_terracotta"' lb
painted passenger trim '"cushion": "minecraft:block/green_wool", "roof": "minecraft:block/dark_oak_planks"' pt
echo "{ \"multipart\": [ { \"apply\": { \"model\": \"railworks:block/passenger/base\" } }$(paintparts passenger) ] }" > $B/passenger_body.json

# ---------------- cargo car (tiers 0-3)
model $M/cargo/base.json '"particle": "minecraft:block/barrel_side", "frame": "minecraft:block/polished_blackstone"' "$(box '0, 0, -3' '16, 3, 19' frame)"
model $M/cargo/body_t0_template.json '"particle": "#paint"' "$(box '1, 3, -2' '15, 15, 18' paint)"
model $M/cargo/body_t1_template.json '"particle": "#paint", "lid": "minecraft:block/barrel_top"' "$(box '1, 3, -2' '15, 17, 18' paint)" "$(box '2, 17, 0' '14, 20, 16' lid)"
model $M/cargo/body_t2_template.json '"particle": "#paint"' "$(box '1, 3, -2' '15, 18, 18' paint)" "$(box '2, 18, -1' '14, 24, 17' paint)"
model $M/cargo/body_t3_template.json '"particle": "#paint"' "$(box '1, 3, -2' '15, 18, 18' paint)" "$(box '1.5, 18, -1.5' '14.5, 28, 17.5' paint)"
model $M/cargo/trim_t0_template.json '"particle": "#band"' "$(box '0.8, 8, -2.2' '15.2, 9, 18.2' band)"
model $M/cargo/trim_t1_template.json '"particle": "#band"' "$(box '0.8, 9, -2.2' '15.2, 10, 18.2' band)"
model $M/cargo/trim_t2_template.json '"particle": "#band"' "$(box '0.8, 10, -2.2' '15.2, 11, 18.2' band)" "$(box '1.8, 20.5, -1.2' '14.2, 21.5, 17.2' band)"
model $M/cargo/trim_t3_template.json '"particle": "#band"' "$(box '0.8, 10, -2.2' '15.2, 11, 18.2' band)" "$(box '1.3, 23, -1.7' '14.7, 24, 17.7' band)"
cargo_parts=""
for t in 0 1 2 3; do
	painted cargo body_t$t '"paint": "minecraft:block/barrel_side"' lb
	painted cargo trim_t$t '"band": "minecraft:block/iron_block"' bt
	for p in none $PAINTS; do
		cargo_parts="$cargo_parts, { \"when\": { \"tier\": \"$t\", \"body\": \"$p\" }, \"apply\": { \"model\": \"railworks:block/cargo/body_t${t}_$p\" } }, { \"when\": { \"tier\": \"$t\", \"trim\": \"$p\" }, \"apply\": { \"model\": \"railworks:block/cargo/trim_t${t}_$p\" } }"
	done
done
echo "{ \"multipart\": [ { \"apply\": { \"model\": \"railworks:block/cargo/base\" } }$cargo_parts ] }" > $B/cargo_body.json

# ---------------- checks
bad=0
for f in $(find src/main/resources/assets/railworks -name "*.json"); do
	node -e "JSON.parse(require('fs').readFileSync(process.argv[1],'utf8'))" "$f" || { echo "BAD $f"; bad=1; }
done
echo "json bad=$bad, models: $(find $M -name '*.json' | wc -l)"
for f in $B/*_body.json; do
	for m in $(grep -o 'railworks:block/[a-z0-9_/]*' "$f" | sort -u); do
		[ -f "$M/${m#railworks:block/}.json" ] || echo "MISSING $m in $f"
	done
done
for f in $(find $M -name "*.json"); do
	for p in $(grep -o '"parent": "railworks:block/[a-z0-9_/]*' "$f" | sed 's/"parent": "railworks:block\///'); do
		[ -f "$M/$p.json" ] || echo "MISSING parent $p in $f"
	done
done
echo refs-checked
