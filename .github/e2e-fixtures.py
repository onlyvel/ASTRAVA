"""Temporary: builds the files the review catalog serves and the device imports."""
import io
import json
import os
import random
import struct
import sys
import zipfile
import zlib

OUT = sys.argv[1]
random.seed(7)


def manifest(name, uuid, module, version, dependencies=()):
    return json.dumps({
        "format_version": 2,
        "header": {"name": name, "description": name + " for review", "uuid": uuid, "version": version,
                   "min_engine_version": [1, 21, 0]},
        "modules": [{"type": module, "uuid": uuid[:-1] + "0", "version": version}],
        "dependencies": list(dependencies),
    })


def zipped(entries, stored=()):
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as archive:
        for name, content in entries.items():
            method = zipfile.ZIP_STORED if name in stored else zipfile.ZIP_DEFLATED
            archive.writestr(name, content, compress_type=method)
    return data.getvalue()


def level_dat(name):
    def string(value):
        return struct.pack("<H", len(value)) + value.encode()

    def tag(kind, key):
        return bytes([kind]) + string(key)

    body = tag(10, "")
    body += tag(8, "LevelName") + string(name)
    body += tag(3, "GameType") + struct.pack("<i", 1)
    body += tag(4, "LastPlayed") + struct.pack("<q", 1_790_000_000)
    body += b"\x00"
    return struct.pack("<ii", 10, len(body)) + body


def png(width, height, pixel):
    rows = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(width)) for y in range(height))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def icon(base):
    def pixel(x, y):
        inside = abs(x - 64) + abs(y - 64) < 40
        return tuple(min(255, c + 110) for c in base) if inside else base
    return png(128, 128, pixel)


def noise(size):
    return random.randbytes(size)


def write(name, data):
    with open(os.path.join(OUT, name), "wb") as handle:
        handle.write(data)


os.makedirs(OUT, exist_ok=True)
rp = "11111111-2222-4333-8444-555555555550"
write("midnight.mcpack", zipped({"manifest.json": manifest("Midnight Textures", rp, "resources", [1, 2, 0])}))
bp_uuid = "aaaaaaaa-1111-4111-8111-111111111111"
rs_uuid = "bbbbbbbb-2222-4222-8222-222222222222"
behaviour = manifest("Castle Behaviour", bp_uuid, "data", [2, 0, 0], [{"uuid": rs_uuid, "version": [2, 0, 0]}])
looks = manifest("Castle Resources", rs_uuid, "resources", [2, 0, 0])
write("castle.mcaddon", zipped({
    "castle_bp.mcpack": zipped({"manifest.json": behaviour}),
    "castle_rp.mcpack": zipped({"manifest.json": looks}),
}))
write("castle-resources.mcpack", zipped({"manifest.json": looks}))
write("sky.mcworld", zipped({
    "level.dat": level_dat("Sky Island"), "levelname.txt": "Sky Island", "db/000003.log": noise(9 * 1024 * 1024),
}, stored=("db/000003.log",)))
write("lantern.mcpack", zipped({
    "manifest.json": manifest("Lantern Lights", "cccccccc-3333-4333-8333-333333333333", "data", [0, 3, 0]),
    "textures/noise.bin": noise(6 * 1024 * 1024),
}, stored=("textures/noise.bin",)))
write("broken.mcpack", zipped({"manifest.json": manifest(
    "Broken Mirage", "dddddddd-4444-4444-8444-444444444444", "resources", [1, 0, 0])}))
write("river.mcpack", zipped({"manifest.json": manifest(
    "River Biomes", "eeeeeeee-5555-4555-8555-555555555555", "data", [1, 0, 0])}))
write("local-pebble.mcpack", zipped({"manifest.json": manifest(
    "Pebble Paths", "ffffffff-6666-4666-8666-666666666666", "resources", [1, 0, 0])}))

for name, base in (("midnight", (28, 43, 67)), ("castle", (70, 70, 84)), ("sky", (52, 84, 104)),
                   ("lantern", (96, 82, 60)), ("mirage", (60, 52, 80)), ("river", (40, 80, 80))):
    write(name + "-icon.png", icon(base))
write("shot.png", png(640, 360, lambda x, y: (20 + x // 8, 30 + y // 6, 60)))
