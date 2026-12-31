#!/usr/bin/env python3
"""Draws Joinery's icon: a stair piece and a small block sharing one block space, on a dark panel.

Usage: python3 tools/icon.py [out.png]
The picture is laid out on a 16 by 16 grid and written eight times larger, with nothing but the standard library.
"""
import struct
import sys
import zlib

GRID = 16
SCALE = 8
DEFAULT_OUT = "src/main/resources/assets/joinery/icon.png"

BORDER = (0x00, 0x00, 0x00)
PANEL = (0x29, 0x29, 0x29)
STAIR = (0xB0, 0x8A, 0x55)
STAIR_TOP = (0xDC, 0xBC, 0x82)
BLOCK = (0x6F, 0x4E, 0x2C)
BLOCK_TOP = (0x9A, 0x74, 0x45)


def fill(grid, colour, left, top, right, bottom):
    for y in range(top, bottom + 1):
        for x in range(left, right + 1):
            grid[y][x] = colour


def draw():
    grid = [[BORDER] * GRID for _ in range(GRID)]
    fill(grid, PANEL, 1, 1, 14, 14)

    # The stair: a full lower half and the left of the upper half, each tread lit along its top.
    fill(grid, STAIR, 3, 8, 12, 12)
    fill(grid, STAIR, 3, 3, 7, 7)
    fill(grid, STAIR_TOP, 3, 3, 7, 3)
    fill(grid, STAIR_TOP, 8, 8, 12, 8)

    # The small block in the stair's open corner, one cell clear of it on both sides.
    fill(grid, BLOCK, 9, 3, 12, 6)
    fill(grid, BLOCK_TOP, 9, 3, 12, 3)
    return grid


def png(grid):
    rows = bytearray()
    for row in grid:
        line = bytearray([0])
        for red, green, blue in row:
            line += bytes([red, green, blue, 255]) * SCALE
        rows += line * SCALE

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    size = GRID * SCALE
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_OUT
    with open(out, "wb") as handle:
        handle.write(png(draw()))
