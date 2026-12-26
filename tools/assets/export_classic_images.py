# SPDX-License-Identifier: GPL-3.0-only
"""从原版游戏目录导出 classic_images.pck 需要的 1 倍 PNG。

数据来源 (两份原版格式的解析都在这里实现):
  - 动画帧: <目录>.saf  (SAF\x05: 帧参数 / 帧构造 / 单元像素 / 音效 / 未知 五个 chunk;
    单元像素是 RGB555 游程压缩, 纯黑透明; 每帧的宽高按 30x24 块计)
  - 城镇/战场底图: <目录>/<名>.fb2 (CEL 头, 30x24 瓦片, RGB555 同样游程) + <名>.mpl (瓦片索引)

需要哪些文件、叫什么名字、尺寸多少, 全部来自 common_assets.pck 里的 common/index.json
与各目录的 anim.json, 不靠猜:
  - index.json 列出原版全部 91,164 条资源路径
  - 其中 common_assets 里没有的 .png 就是 classic_images.pck 的内容 (被高清包替代的那批 1 倍图)

用法:
  python tools/assets/export_classic_images.py --original <原版游戏根> --out <输出目录> [--list <清单>]
  --common-assets 默认 pkgs/resource/common_assets.pck
清单每行 "源文件绝对路径<TAB>res://common/...", 直接喂给 tools/release/pack_pck.gd。
"""
import argparse
import json
import os
import struct
import sys

from PIL import Image

BLOCK_X, BLOCK_Y = 30, 24
BASE = 0x80  # pck 文件数据起点; 目录里的偏移相对它


def log(msg):
    print(msg, flush=True)


# ---------- pck 读取 ----------

def pck_entries(path):
    """GDPC 目录表 -> {包内路径: (绝对偏移, 字节数)}"""
    f = open(path, "rb")
    head = f.read(BASE)
    if head[:4] != b"GDPC":
        raise SystemExit("不是 GDPC 资源包: " + path)
    f.seek(int.from_bytes(head[0x20:0x28], "little"))
    d = f.read()
    n = struct.unpack("<I", d[:4])[0]
    pos, out = 4, {}
    for _ in range(n):
        ln = struct.unpack("<I", d[pos:pos + 4])[0]
        name = d[pos + 4:pos + 4 + ln].decode("utf-8", "replace").rstrip("\x00")
        pos += 4 + ln
        off, sz = struct.unpack("<QQ", d[pos:pos + 16])
        pos += 16 + 16 + 4
        out[name] = (off + BASE, sz)
    return f, out


# ---------- SAF (动画帧) ----------

def _le16(b, o):
    return struct.unpack_from("<h", b, o)[0]


def _leu16(b, o):
    return struct.unpack_from("<H", b, o)[0]


def _le32(b, o):
    return struct.unpack_from("<i", b, o)[0]


def unpack_unit(unit_data):
    """单元压缩数据 -> 720 个 RGB555 像素 (按 30x24 块扫描序)"""
    ret = bytearray(BLOCK_X * BLOCK_Y * 2)
    p = j = 0
    while j < len(unit_data):
        c = unit_data[j]
        n = (c & 0x1F) + 1
        if c & 0x80:
            if c & 0x40:                      # 重复同一个像素 n 次
                while n > 0:
                    ret[p:p + 2] = unit_data[j + 1:j + 3]
                    p += 2
                    n -= 1
                j += 2
            else:                              # 连续 n 个像素
                ret[p:p + n * 2] = unit_data[j + 1:j + 1 + n * 2]
                p += n * 2
                j += n * 2
        else:                                  # 跳过 n 个像素
            p += n * 2
        j += 1
    return bytes(ret)


def draw_coord(offset, x_limit, y_limit):
    """像素流下标 -> 画布坐标: 30x24 的块横向排满一行, 再换下一行"""
    block_x = x_limit // BLOCK_X
    point = offset // 2
    line = point // BLOCK_X
    block = line // BLOCK_Y
    x = point % BLOCK_X + (block % block_x) * BLOCK_X
    y = (line % BLOCK_Y) + (block // block_x) * BLOCK_Y
    return x, y


def rgb555_to_rgba(stream, w, h):
    px = bytearray(w * h * 4)
    for off in range(0, len(stream), 2):
        c = stream[off] | (stream[off + 1] << 8)
        if c == 0:                             # 纯黑 = 透明
            continue
        x, y = draw_coord(off, w, h)
        i = (y * w + x) * 4
        r5, g5, b5 = (c >> 10) & 0x1F, (c >> 5) & 0x1F, c & 0x1F
        px[i] = (r5 << 3) | (r5 >> 2)           # 5 位按位复制到 8 位
        px[i + 1] = (g5 << 3) | (g5 >> 2)
        px[i + 2] = (b5 << 3) | (b5 >> 2)
        px[i + 3] = 255
    return bytes(px)


class Saf:
    def __init__(self, path):
        buf = open(path, "rb").read()
        if buf[:4] != b"SAF\x05":
            raise ValueError("不是 SAF v5: " + path)
        self.frame_param, self.construct, self.units, self.waves = [], [], [], []
        p = 12
        for i in range(1, 6):
            count = _le16(buf, p)
            if count <= 0:
                break
            start, length = _le32(buf, p + 2), _le32(buf, p + 6)
            last_end = start + length
            for j in range(1, count + 1):
                if i != 5:
                    sub_start = _le32(buf, start)
                    sub_end = _le32(buf, start + 4) if j < count else last_end
                    data = buf[sub_start:sub_end]
                else:
                    data = buf[p + 2:p + 2 + count * 2]
                if i == 1:
                    self.frame_param.append(data)
                elif i == 2:
                    self.construct.append(data)
                elif i == 3:
                    self.units.append(data)
                elif i == 4:
                    self.waves.append(data)
                start += 4
            p += 10

    def size(self, k):
        return _leu16(self.construct[k], 0) * BLOCK_X, _leu16(self.construct[k], 2) * BLOCK_Y

    def image(self, k):
        """第 k 个帧构造 -> (w, h, RGBA 字节); 多个单元按顺序拼成一条像素流"""
        w, h = self.size(k)
        d = self.construct[k][4:]
        stream = bytearray()
        p = 0
        while p + 2 <= len(d):
            ui = _le16(d, p)
            p += 2
            if 0 <= ui < len(self.units):
                stream += unpack_unit(self.units[ui])
        return w, h, rgb555_to_rgba(stream, w, h)


# ---------- FB2 + MPL (城镇/战场底图) ----------

def fb2_tiles(path):
    """CEL -> 瓦片偏移表 + 文件内容"""
    b = open(path, "rb").read()
    if b[:3] != b"CEL":
        raise ValueError("不是 FB2(CEL): " + path)
    _ver, _a, tw, th, count, _bp = struct.unpack_from("<6H", b, 3)
    offs = struct.unpack_from("<%dI" % count, b, 15)
    return tw, th, count, offs, b


def mpl_index(path):
    """MPL -> 宽高 (瓦片数) + 每格瓦片号"""
    b = open(path, "rb").read()
    if b[:3] != b"MPL":
        raise ValueError("不是 MPL: " + path)
    _ver, _a, w, h = struct.unpack_from("<4H", b, 3)
    return w, h, struct.unpack_from("<%dH" % (w * h), b, 11)


def compose_map(fb2_path, mpl_path):
    tw, th, count, offs, buf = fb2_tiles(fb2_path)
    w, h, idx = mpl_index(mpl_path)
    img = Image.new("RGBA", (w * tw, h * th), (0, 0, 0, 0))
    for cy in range(h):
        for cx in range(w):
            ti = idx[cy * w + cx]
            if ti >= count:
                continue
            s = offs[ti]
            e = offs[ti + 1] if ti + 1 < count else len(buf)
            stream = unpack_unit(buf[s:e])
            img.paste(Image.frombytes("RGBA", (tw, th), rgb555_to_rgba(stream, tw, th)), (cx * tw, cy * th))
    return img


# ---------- 主流程 ----------

def lower_map(root):
    out = {}
    for base, _dirs, files in os.walk(root):
        rel = os.path.relpath(base, root).replace("\\", "/")
        for fn in files:
            out[(rel + "/" + fn if rel != "." else fn).lower()] = os.path.join(base, fn)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--original", required=True, help="原版游戏根目录 (含 Sprite/Stage/Rpg 等)")
    ap.add_argument("--common-assets", default=os.path.join("pkgs", "resource", "common_assets.pck"))
    ap.add_argument("--out", required=True, help="导出目录 (按 <index 路径> 摆, 同时作 checklist)")
    ap.add_argument("--list", default="", help="给 pack_pck.gd 的清单文件路径")
    args = ap.parse_args()

    f, entries = pck_entries(args.common_assets)
    idx_off, idx_size = entries["common/index.json"]
    f.seek(idx_off)
    index = json.loads(f.read(idx_size).decode("utf-8"))
    f.close()

    # 需要导出的: index 里有、common_assets 里没有的 .png
    todo = [p for p in index if p.endswith(".png") and ("common/" + p) not in entries]
    log("index %d 条, common_assets %d 条, 需导出 PNG %d 张" % (len(index), len(entries), len(todo)))
    by_dir = {}
    for p in todo:
        by_dir.setdefault(p.rsplit("/", 1)[0], []).append(p)

    orig = lower_map(args.original)
    os.makedirs(args.out, exist_ok=True)
    lines = []
    written = errors = 0
    done_dirs = 0

    # anim.json 里每个目录的 textures 数与尺寸 (校验用)
    def read_anim(d):
        key = "common/" + d + "/anim.json"
        if key not in entries:
            return None
        off, sz = entries[key]
        ff = open(args.common_assets, "rb")
        ff.seek(off)
        data = json.loads(ff.read(sz).decode("utf-8"))
        ff.close()
        return data

    for d in sorted(by_dir):
        want = set(by_dir[d])
        suffix = d.lower() + ".saf"
        saf_path = orig.get(suffix)
        try:
            if saf_path:
                saf = Saf(saf_path)
                anim = read_anim(d)
                for k in range(len(saf.construct)):
                    name = "t%d.png" % k
                    rel = d + "/" + name
                    if rel not in want:
                        continue
                    w, h, px = saf.image(k)
                    if anim and k < len(anim["textures"]):
                        tw, th = anim["textures"][k]["w"], anim["textures"][k]["h"]
                        if (w, h) != (tw, th):
                            raise ValueError("%s 尺寸 %s 与 anim.json %s 不符" % (rel, (w, h), (tw, th)))
                    dst = os.path.join(args.out, rel)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    Image.frombytes("RGBA", (w, h), px).save(dst, compress_level=6)
                    lines.append("%s\tres://common/%s" % (os.path.abspath(dst), rel))
                    written += 1
            else:
                for rel in sorted(want):
                    stem = rel.rsplit("/", 1)[1][:-4]
                    fb = orig.get((d + "/" + stem + ".fb2").lower())
                    mp = orig.get((d + "/" + stem + ".mpl").lower())
                    if not fb or not mp:
                        raise ValueError("找不到 %s.fb2/.mpl" % stem)
                    img = compose_map(fb, mp)
                    dst = os.path.join(args.out, rel)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    img.save(dst, compress_level=6)
                    lines.append("%s\tres://common/%s" % (os.path.abspath(dst), rel))
                    written += 1
        except Exception as e:  # 单个目录失败不影响其它目录, 最后汇总
            errors += 1
            log("  失败 %s: %s" % (d, e))
            continue
        done_dirs += 1
        if done_dirs % 50 == 0:
            log("  %d/%d 个目录, 已写 %d 张" % (done_dirs, len(by_dir), written))

    log("完成: 目录 %d, 写出 %d 张, 失败 %d 个目录" % (done_dirs, written, errors))
    if args.list:
        os.makedirs(os.path.dirname(os.path.abspath(args.list)), exist_ok=True)
        with open(args.list, "w", encoding="utf-8", newline="\n") as lf:
            lf.write("\n".join(lines) + "\n")
        log("清单: %s (%d 行)" % (args.list, len(lines)))
    if written != len(todo) or errors:
        log("数量不符: 计划 %d, 实际 %d" % (len(todo), written))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
