#!/bin/bash
# Generates lumen's blockstates, block/item models, recipes and loot tables. Run: bash tools/make_assets.sh
set -e
cd "$(dirname "$0")/.."
A=src/main/resources/assets/lumen
D=src/main/resources/data/lumen
mkdir -p $A/blockstates $A/models/block $A/models/item $A/items $D/recipe $D/loot_table/blocks

# box FROM TO TEX  (all six faces)
box() { echo "{ \"from\": [$1], \"to\": [$2], \"faces\": { \"down\": { \"texture\": \"#$3\" }, \"up\": { \"texture\": \"#$3\" }, \"north\": { \"texture\": \"#$3\" }, \"south\": { \"texture\": \"#$3\" }, \"west\": { \"texture\": \"#$3\" }, \"east\": { \"texture\": \"#$3\" } } }"; }
# model FILE PARENT TEXTURES ELEMENT...
model() {
	local f=$1 parent=$2 t=$3
	shift 3
	local els
	els=$(printf '%s,\n    ' "$@")
	els=${els%,*}
	printf '{ "parent": "%s", "textures": { %s },\n  "elements": [\n    %s\n  ]\n}\n' "$parent" "$t" "$els" > "$f"
}
# facing variants like the end rod: model facing UP, x/y rotations for the others
facing() { # MODEL [extra-key-prefix]
	local m=$1 p=$2
	echo "\"${p}facing=up\": { \"model\": \"$m\" }, \"${p}facing=down\": { \"model\": \"$m\", \"x\": 180 }, \"${p}facing=north\": { \"model\": \"$m\", \"x\": 90 }, \"${p}facing=south\": { \"model\": \"$m\", \"x\": 90, \"y\": 180 }, \"${p}facing=west\": { \"model\": \"$m\", \"x\": 90, \"y\": 270 }, \"${p}facing=east\": { \"model\": \"$m\", \"x\": 90, \"y\": 90 }"
}
item() { echo "{ \"model\": { \"type\": \"minecraft:model\", \"model\": \"$2\" } }" > $A/items/$1.json; }

FRAME='"particle": "minecraft:block/gray_concrete", "frame": "minecraft:block/gray_concrete", "dark": "minecraft:block/black_concrete", "glow": "lumen:block/glow", "metal": "minecraft:block/iron_block", "lens": "minecraft:block/glass"'
B=minecraft:block/block

# --- LED panel
model $A/models/block/led_panel.json $B "$FRAME" "$(box '0, 0, 0' '16, 1, 16' frame)"
model $A/models/item/led_panel.json $B "$FRAME" "$(box '0, 0, 0' '16, 1, 16' frame)" "$(box '0.5, 1, 0.5' '15.5, 1.05, 15.5' glow)"
echo "{ \"variants\": { $(facing lumen:block/led_panel) } }" > $A/blockstates/led_panel.json
# --- LED strip (along Z; rotated = along X)
model $A/models/block/led_strip.json $B "$FRAME" "$(box '6.5, 0, 0' '9.5, 1, 16' dark)"
model $A/models/block/led_strip_rotated.json $B "$FRAME" "$(box '0, 0, 6.5' '16, 1, 9.5' dark)"
model $A/models/item/led_strip.json $B "$FRAME" "$(box '6.5, 0, 0' '9.5, 1, 16' dark)" "$(box '7, 1, 0' '9, 1.05, 16' glow)"
echo "{ \"variants\": { $(facing lumen:block/led_strip 'rotated=false,'), $(facing lumen:block/led_strip_rotated 'rotated=true,') } }" > $A/blockstates/led_strip.json
# --- tiles: only a small mount; the renderer draws the tile
for t in hex_tile triangle_tile square_tile; do
	model $A/models/block/$t.json $B "$FRAME" "$(box '6, 0, 6' '10, 0.5, 10' dark)"
	echo "{ \"variants\": { $(facing lumen:block/$t) } }" > $A/blockstates/$t.json
done
model $A/models/item/hex_tile.json $B "$FRAME" "$(box '3, 0, 1' '13, 1.5, 15' dark)" "$(box '1, 0, 4' '15, 1.5, 12' dark)" "$(box '3.5, 1.5, 2' '12.5, 1.55, 14' glow)" "$(box '2, 1.5, 4.5' '14, 1.55, 11.5' glow)"
model $A/models/item/triangle_tile.json $B "$FRAME" "$(box '1, 0, 1' '15, 1.5, 5' dark)" "$(box '3.5, 0, 5' '12.5, 1.5, 10' dark)" "$(box '6, 0, 10' '10, 1.5, 15' dark)" "$(box '2, 1.5, 2' '14, 1.55, 4.5' glow)" "$(box '4.5, 1.5, 4.5' '11.5, 1.55, 9.5' glow)" "$(box '6.8, 1.5, 9.5' '9.2, 1.55, 13.5' glow)"
model $A/models/item/square_tile.json $B "$FRAME" "$(box '1, 0, 1' '15, 1.5, 15' dark)" "$(box '1.8, 1.5, 1.8' '14.2, 1.55, 14.2' glow)"
# --- bulb (standing; hanging = facing down)
model $A/models/block/light_bulb.json $B "$FRAME" "$(box '5, 0, 5' '11, 1, 11' metal)" "$(box '6, 1, 6' '10, 3, 10' metal)"
model $A/models/item/light_bulb.json $B "$FRAME" "$(box '5, 0, 5' '11, 1, 11' metal)" "$(box '6, 1, 6' '10, 3, 10' metal)" "$(box '5.5, 3, 5.5' '10.5, 9, 10.5' glow)"
echo "{ \"variants\": { $(facing lumen:block/light_bulb) } }" > $A/blockstates/light_bulb.json
# --- light hook
model $A/models/block/light_hook.json $B "$FRAME" "$(box '6, 0, 6' '10, 1, 10' metal)" "$(box '7.25, 1, 7.25' '8.75, 3, 8.75' metal)"
echo "{ \"variants\": { $(facing lumen:block/light_hook) } }" > $A/blockstates/light_hook.json
item light_hook lumen:block/light_hook
# --- moving head: base (placed block), yoke + head (drawn by the renderer)
model $A/models/block/moving_head.json $B "$FRAME" "$(box '2, 0, 2' '14, 4, 14' dark)" "$(box '3, 4, 3' '13, 5, 13' frame)"
model $A/models/block/moving_head_yoke.json $B "$FRAME" "$(box '3, 0, 6.5' '13, 1.5, 9.5' dark)" "$(box '3, 0, 6.5' '4.5, 8, 9.5' dark)" "$(box '11.5, 0, 6.5' '13, 8, 9.5' dark)"
model $A/models/block/moving_head_head.json $B "$FRAME" "$(box '4.5, 1, 5' '11.5, 11, 11' dark)" "$(box '4.4, 9, 4.9' '11.6, 10, 11.1' frame)"
model $A/models/item/moving_head.json $B "$FRAME" "$(box '2, 0, 2' '14, 4, 14' dark)" "$(box '3, 5, 6.5' '13, 6.5, 9.5' dark)" "$(box '3, 5, 6.5' '4.5, 13, 9.5' dark)" "$(box '11.5, 5, 6.5' '13, 13, 9.5' dark)" "$(box '4.5, 7, 5' '11.5, 16, 11' dark)" "$(box '5.5, 16, 6' '10.5, 16.05, 10' glow)"
echo "{ \"variants\": { $(facing lumen:block/moving_head) } }" > $A/blockstates/moving_head.json
echo '{ "variants": { "": { "model": "lumen:block/moving_head_yoke" } } }' > $A/blockstates/moving_head_yoke.json
echo '{ "variants": { "": { "model": "lumen:block/moving_head_head" } } }' > $A/blockstates/moving_head_head.json
# --- laser
model $A/models/block/laser.json $B "$FRAME" "$(box '3, 0, 3' '13, 6, 13' dark)" "$(box '6, 6, 6' '10, 6.2, 10' frame)"
model $A/models/item/laser.json $B "$FRAME" "$(box '3, 0, 3' '13, 6, 13' dark)" "$(box '6, 6, 6' '10, 6.2, 10' frame)" "$(box '6.5, 6.2, 6.5' '9.5, 6.25, 9.5' glow)"
echo "{ \"variants\": { $(facing lumen:block/laser) } }" > $A/blockstates/laser.json
# --- strobe
model $A/models/block/strobe.json $B "$FRAME" "$(box '2, 0, 2' '14, 3, 14' dark)"
model $A/models/item/strobe.json $B "$FRAME" "$(box '2, 0, 2' '14, 3, 14' dark)" "$(box '2.5, 3, 2.5' '13.5, 3.05, 13.5' glow)"
echo "{ \"variants\": { $(facing lumen:block/strobe) } }" > $A/blockstates/strobe.json
# --- fog machine (horizontal; nozzle on the north side)
model $A/models/block/fog_machine.json $B "$FRAME" "$(box '1, 0, 1' '15, 10, 15' dark)" "$(box '6, 3, 0' '10, 7, 1' metal)" "$(box '2, 10, 4' '14, 11, 12' frame)"
FOG=""
for f in "north 0" "east 90" "south 180" "west 270" "up 0" "down 0"; do set -- $f; FOG="$FOG\"facing=$1,powered=false\": { \"model\": \"lumen:block/fog_machine\", \"y\": $2 }, \"facing=$1,powered=true\": { \"model\": \"lumen:block/fog_machine\", \"y\": $2 }, "; done
echo "{ \"variants\": { ${FOG%, } } }" > $A/blockstates/fog_machine.json
item fog_machine lumen:block/fog_machine

# --- light console (horizontal; model faces north: deck in front, raised screen at the back/south)
lbox() { echo "{ \"from\": [$1], \"to\": [$2], \"light_emission\": 15, \"faces\": { \"down\": { \"texture\": \"#$3\" }, \"up\": { \"texture\": \"#$3\" }, \"north\": { \"texture\": \"#$3\" }, \"south\": { \"texture\": \"#$3\" }, \"west\": { \"texture\": \"#$3\" }, \"east\": { \"texture\": \"#$3\" } } }"; }
DESK='"particle": "minecraft:block/black_concrete", "dark": "minecraft:block/black_concrete", "frame": "minecraft:block/gray_concrete", "metal": "minecraft:block/iron_block", "screen": "minecraft:block/cyan_concrete", "r": "minecraft:block/red_concrete", "g": "minecraft:block/lime_concrete", "b": "minecraft:block/light_blue_concrete", "y": "minecraft:block/yellow_concrete", "m": "minecraft:block/magenta_concrete", "o": "minecraft:block/orange_concrete"'
DEL=("$(box '0, 0, 0' '16, 7, 16' dark)" "$(box '0, 7, 10' '16, 11, 16' dark)" "$(box '0.5, 7, 0.5' '15.5, 7.1, 9.5' frame)" \
	"$(lbox '1.5, 7.6, 9.9' '14.5, 10.4, 10' screen)" "$(lbox '2.5, 8, 9.8' '3.5, 9.6, 9.9' g)" "$(lbox '4, 8, 9.8' '5, 10, 9.9' y)" "$(lbox '5.5, 8, 9.8' '6.5, 9, 9.9' r)" "$(lbox '7, 8, 9.8' '8, 9.8, 9.9' m)")
KNOB=(3 5.5 2 6.5 4 7)
for i in 0 1 2 3 4 5; do
	x=$(awk "BEGIN { print 1.4 + $i * 1.35 }"); x2=$(awk "BEGIN { print $x + 0.4 }"); k=${KNOB[$i]}; k2=$(awk "BEGIN { print $k + 1 }")
	kx=$(awk "BEGIN { print $x - 0.3 }"); kx2=$(awk "BEGIN { print $x + 0.7 }")
	DEL+=("$(box "$x, 7.1, 1.5" "$x2, 7.2, 8.5" dark)" "$(box "$kx, 7.1, $k" "$kx2, 8, $k2" metal)")
done
COLS=(r g b y m o)
for i in 0 1 2 3 4 5; do
	c=$((i % 3)); r=$((i / 3))
	x=$(awk "BEGIN { print 9.9 + $c * 1.9 }"); x2=$(awk "BEGIN { print $x + 1.4 }"); z=$(awk "BEGIN { print 2.3 + $r * 2.6 }"); z2=$(awk "BEGIN { print $z + 1.4 }")
	DEL+=("$(lbox "$x, 7.1, $z" "$x2, 7.7, $z2" ${COLS[$i]})")
done
DEL+=("$(box '10, 7.1, 7.6' '15, 7.3, 8.8' metal)")
model $A/models/block/light_console.json $B "$DESK" "${DEL[@]}"
CON=""
for f in "north 0" "east 90" "south 180" "west 270"; do set -- $f; CON="$CON\"facing=$1,powered=false\": { \"model\": \"lumen:block/light_console\", \"y\": $2 }, \"facing=$1,powered=true\": { \"model\": \"lumen:block/light_console\", \"y\": $2 }, "; done
echo "{ \"variants\": { ${CON%, } } }" > $A/blockstates/light_console.json
item light_console lumen:block/light_console

# --- beat machine (horizontal; model faces north): 4x4 glowing pads, knobs, jog wheel, screen
BM=("$(box '0, 0, 0' '16, 7, 16' dark)" "$(box '0.5, 7, 0.5' '15.5, 7.1, 15.5' frame)" "$(lbox '1, 7.1, 11' '9, 7.2, 14.5' screen)" \
	"$(box '10.5, 7.1, 2' '12, 8, 3.5' metal)" "$(box '13, 7.1, 2' '14.5, 8, 3.5' metal)" "$(box '10, 7.1, 6' '15, 7.6, 11' metal)" "$(box '11.8, 7.6, 7.8' '13.2, 7.7, 9.2' dark)")
PADC=(r o y g b m g r m b y o o y r g)
for i in $(seq 0 15); do
	px=$(awk "BEGIN { print 1.5 + ($i % 4) * 1.9 }"); px2=$(awk "BEGIN { print $px + 1.5 }")
	pz=$(awk "BEGIN { print 1.5 + int($i / 4) * 1.9 }"); pz2=$(awk "BEGIN { print $pz + 1.5 }")
	BM+=("$(lbox "$px, 7.1, $pz" "$px2, 7.5, $pz2" ${PADC[$i]})")
done
model $A/models/block/beat_machine.json $B "$DESK" "${BM[@]}"
BMS=""
for f in "north 0" "east 90" "south 180" "west 270"; do set -- $f; BMS="$BMS\"facing=$1,powered=false\": { \"model\": \"lumen:block/beat_machine\", \"y\": $2 }, \"facing=$1,powered=true\": { \"model\": \"lumen:block/beat_machine\", \"y\": $2 }, "; done
echo "{ \"variants\": { ${BMS%, } } }" > $A/blockstates/beat_machine.json
item beat_machine lumen:block/beat_machine

for id in led_panel led_strip hex_tile triangle_tile square_tile light_bulb moving_head laser strobe; do item $id lumen:item/$id; done
for id in light_remote string_lights; do
	echo "{ \"parent\": \"minecraft:item/generated\", \"textures\": { \"layer0\": \"lumen:item/$id\" } }" > $A/models/item/$id.json
	item $id lumen:item/$id
done

# --- loot: each light drops itself
for id in led_panel led_strip hex_tile triangle_tile square_tile light_bulb light_hook moving_head laser strobe fog_machine light_console beat_machine; do
	echo "{ \"type\": \"minecraft:block\", \"pools\": [ { \"rolls\": 1, \"bonus_rolls\": 0, \"entries\": [ { \"type\": \"minecraft:item\", \"name\": \"lumen:$id\" } ], \"conditions\": [ { \"condition\": \"minecraft:survives_explosion\" } ] } ] }" > $D/loot_table/blocks/$id.json
done

# --- recipes: rec NAME COUNT PATTERN KEYS
rec() { echo "{ \"type\": \"minecraft:crafting_shaped\", \"category\": \"misc\", \"key\": { $4 }, \"pattern\": [ $3 ], \"result\": { \"id\": \"lumen:$1\", \"count\": $2 } }" > $D/recipe/$1.json; }
G='"G": "minecraft:glass_pane"'; L='"L": "minecraft:glowstone_dust"'; R='"R": "minecraft:redstone"'; I='"I": "minecraft:iron_ingot"'; N='"N": "minecraft:iron_nugget"'
# every item costs at least one diamond (Logan 2026-12-02): mostly a diamond in place of an iron ingot,
# else in place of the redstone / quartz centre
DIA='"D": "minecraft:diamond"'
rec led_panel 4 '"GGG", "LDL"' "$G, $L, $DIA"
rec led_strip 8 '"GGG", "RDR"' "$G, $DIA, $R"
rec hex_tile 4 '"G G", "LDL", "G G"' "$G, $L, $DIA"
rec triangle_tile 4 '" G ", "LDL", "G G"' "$G, $L, $DIA"
rec square_tile 4 '"GGG", "LDL", "GGG"' "$G, $L, $DIA"
rec light_bulb 4 '" N ", "GLG", " D "' "$N, $G, $L, $DIA"
rec light_hook 4 '"N", "D"' "$N, $DIA"
rec moving_head 1 '"DGD", "IBI", "IXI"' "$I, $DIA, \"G\": \"minecraft:glass\", \"B\": \"minecraft:glowstone\", \"X\": \"minecraft:redstone_block\""
rec laser 1 '"DAD", "IBI", "IXI"' "$I, $DIA, \"A\": \"minecraft:amethyst_shard\", \"B\": \"minecraft:glowstone\", \"X\": \"minecraft:redstone_block\""
rec strobe 2 '"IGI", "LDL", "IRI"' "$I, $G, $L, $DIA, $R"
rec fog_machine 1 '"IDI", "CWC", "IRI"' "$I, $DIA, \"C\": \"minecraft:campfire\", \"W\": \"minecraft:water_bucket\", $R"
rec light_remote 1 '" L ", "IRI", "IDI"' "$L, $I, $R, $DIA"
rec string_lights 2 '"SLS", " D "' "\"S\": \"minecraft:string\", $L, $DIA"
rec light_console 1 '"GGG", "RCR", "IDI"' "$G, $R, $I, $DIA, \"C\": \"minecraft:comparator\""
rec beat_machine 1 '"BBB", "NJN", "IDI"' "\"B\": \"minecraft:stone_button\", \"N\": \"minecraft:note_block\", \"J\": \"minecraft:jukebox\", $I, $DIA"
# Phonon's speaker, overridden by lumen's built-in pack (registered always on, it loads after the mods' own data; a plain data/phonon file loses to Phonon's): its two iron ingots → diamonds. The boombox is made from a speaker.
mkdir -p src/main/resources/resourcepacks/phonon_recipes/data/phonon/recipe
echo "{ \"type\": \"minecraft:crafting_shaped\", \"category\": \"redstone\", \"key\": { $DIA, \"P\": \"minecraft:paper\", \"C\": \"minecraft:copper_ingot\", \"J\": \"minecraft:jukebox\", $R }, \"pattern\": [ \"DPD\", \"CJC\", \"RRR\" ], \"result\": { \"id\": \"phonon:speaker\", \"count\": 1 } }" > src/main/resources/resourcepacks/phonon_recipes/data/phonon/recipe/speaker.json

# --- check
bad=0
for f in $(find src/main/resources -name "*.json"); do node -e "JSON.parse(require('fs').readFileSync(process.argv[1],'utf8'))" "$f" || { echo "BAD $f"; bad=1; }; done
echo "json bad=$bad"
