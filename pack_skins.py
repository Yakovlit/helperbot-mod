import json
import os
import shutil
import struct
import unicodedata
import zlib

SRC_DIR = "skins"
OUT_TEX_DIR = "src/main/resources/assets/helperbot/textures/entity/skins"
OUT_JSON = "src/main/resources/assets/helperbot/skins.json"

os.makedirs(OUT_TEX_DIR, exist_ok=True)
for fname in os.listdir(OUT_TEX_DIR):
    if fname.lower().endswith(".png"):
        os.remove(os.path.join(OUT_TEX_DIR, fname))


def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def parse_png_info(path):
    with open(path, "rb") as f:
        data = f.read()
    if len(data) < 33 or data[:8] != b"\x89PNG\r\n\x1a\n":
        return None

    pos = 8
    width = height = bit_depth = color_type = interlace = None
    idat = []
    while pos + 8 <= len(data):
        length, ctype = struct.unpack(">I4s", data[pos:pos + 8])
        chunk = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if ctype == b"IHDR":
            width, height, bit_depth, color_type, _, _, interlace = struct.unpack(">IIBBBBB", chunk)
        elif ctype == b"IDAT":
            idat.append(chunk)
        elif ctype == b"IEND":
            break

    if width is None or height is None:
        return None

    slim = False
    bpp_map = {0: 1, 2: 3, 4: 2, 6: 4}
    if width == 64 and height == 64 and bit_depth == 8 and interlace == 0 and color_type in bpp_map:
        try:
            raw = zlib.decompress(b"".join(idat))
            bpp = bpp_map[color_type]
            stride = width * bpp
            if len(raw) >= height * (1 + stride):
                rows = []
                prev = bytearray(stride)
                offset = 0
                for _ in range(height):
                    ftype = raw[offset]
                    offset += 1
                    scan = raw[offset:offset + stride]
                    offset += stride
                    cur = bytearray(stride)
                    if ftype == 0:
                        cur[:] = scan
                    elif ftype == 1:
                        for i in range(stride):
                            a = cur[i - bpp] if i >= bpp else 0
                            cur[i] = (scan[i] + a) & 0xFF
                    elif ftype == 2:
                        for i in range(stride):
                            cur[i] = (scan[i] + prev[i]) & 0xFF
                    elif ftype == 3:
                        for i in range(stride):
                            a = cur[i - bpp] if i >= bpp else 0
                            b = prev[i]
                            cur[i] = (scan[i] + ((a + b) >> 1)) & 0xFF
                    elif ftype == 4:
                        for i in range(stride):
                            a = cur[i - bpp] if i >= bpp else 0
                            b = prev[i]
                            c = prev[i - bpp] if i >= bpp else 0
                            cur[i] = (scan[i] + paeth(a, b, c)) & 0xFF
                    else:
                        raise ValueError(f"Unsupported PNG filter {ftype}")
                    rows.append(cur)
                    prev = cur

                def px(x, y):
                    idx = x * bpp
                    r = rows[y]
                    if color_type == 6:
                        return r[idx], r[idx + 1], r[idx + 2], r[idx + 3]
                    if color_type == 2:
                        return r[idx], r[idx + 1], r[idx + 2], 255
                    if color_type == 4:
                        v = r[idx]
                        return v, v, v, r[idx + 1]
                    v = r[idx]
                    return v, v, v, 255

                dead_zone = [(x, y) for x in (54, 55) for y in range(20, 32)] + [
                    (x, y) for x in range(50, 56) for y in range(16, 20)
                ]
                if color_type in (4, 6) and all(px(x, y)[3] == 0 for x, y in dead_zone):
                    slim = True
                elif px(0, 0)[:3] == (0, 0, 0) and all(px(x, y)[:3] == (0, 0, 0) for x, y in dead_zone):
                    slim = True
        except Exception as exc:
            print(f"::warning::Could not inspect pixels of {path}: {exc}")

    return {"width": width, "height": height, "slim": slim}


entries = []
if os.path.isdir(SRC_DIR):
    files = [f for f in os.listdir(SRC_DIR) if f.lower().endswith(".png")]
    files.sort(key=lambda s: unicodedata.normalize("NFC", s).lower())
    counter = 0
    for fname in files:
        src_path = os.path.join(SRC_DIR, fname)
        if not os.path.isfile(src_path):
            continue
        info = parse_png_info(src_path)
        if info is None:
            print(f"::warning::Skipping non-PNG file: {src_path}")
            continue
        if info["width"] != 64 or info["height"] not in (64, 32):
            print(f"::warning::Skin '{fname}' is {info['width']}x{info['height']} (expected 64x64).")

        stem = unicodedata.normalize("NFC", os.path.splitext(fname)[0]).strip()
        slim = info["slim"]
        lower_stem = stem.lower()
        if lower_stem.endswith(".slim"):
            slim = True
            stem = stem[:-5].strip()
        elif lower_stem.endswith(".wide"):
            slim = False
            stem = stem[:-5].strip()

        if not stem:
            stem = f"Персонаж {counter + 1}"

        counter += 1
        skin_id = f"skin_{counter:02d}"
        out_fname = f"{skin_id}.png"
        shutil.copy2(src_path, os.path.join(OUT_TEX_DIR, out_fname))
        entries.append({
            "id": skin_id,
            "name": stem,
            "texture": f"helperbot:textures/entity/skins/{out_fname}",
            "slim": slim
        })
        print(f"Packed skin: {stem} -> {out_fname} ({'slim' if slim else 'wide'})")
else:
    print("::warning::Directory 'skins/' not found. Add PNG files named after characters to skins/.")

with open(OUT_JSON, "w", encoding="utf-8") as f:
    json.dump(entries, f, ensure_ascii=False, indent=2)
print(f"Total packed skins: {len(entries)}")
