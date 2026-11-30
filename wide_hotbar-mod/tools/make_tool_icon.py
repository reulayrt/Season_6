"""Writes the 16x16 empty-tool-slot icon (crossed pickaxe and sword, black) from GRID below.

Usage: python make_tool_icon.py <out.png> [preview.png]   (preview: 16x scale on a slot-grey background)
"""
import struct, sys, zlib

GRID = [
    "................",
    ".........##...#.",
    ".......##....#..",
    ".....##.....##..",
    "....##.....##...",
    "...###....##....",
    "...#..#..##.....",
    "..#....###......",
    "..#..#.##.......",
    ".#....#..#......",
    ".#...#.#..#.....",
    "....#...#..#....",
    "...#........#...",
    ".##..........#..",
    ".##...........#.",
    "................",
]

def png(path, w, h, pixel):
    raw = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(w)) for y in range(h))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))

def icon(x, y):
    return (0, 0, 0, 255) if GRID[y][x] == "#" else (0, 0, 0, 0)

out = sys.argv[1]
png(out, 16, 16, icon)
# preview: icon on a vanilla slot background (#8B8B8B), 16x
def preview(x, y):
    gx, gy = x // 16, y // 16
    return (0, 0, 0, 255) if GRID[gy][gx] == "#" else (0x8B, 0x8B, 0x8B, 255)
if len(sys.argv) > 2:
    png(sys.argv[2], 256, 256, preview)
