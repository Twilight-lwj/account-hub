#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成启动图标 PNG（纯标准库）：黑底 + 白色账号（人像）图案。

- mipmap-*/ic_launcher.png：圆角方形黑底（r=14/64）+ 白色账号人像
- mipmap-*/ic_launcher_round.png：圆形黑底 + 白色账号人像
- 自适应图标（API 26+）前景走矢量：res/drawable/ic_launcher_foreground.xml，
  背景为纯黑 @color/ic_launcher_background（#000000）。

用法：python tools/make_icons.py [资源根目录，默认 app/src/main/res]
"""
import os
import struct
import sys
import zlib

SIZES = {
    'mipmap-mdpi': 48,
    'mipmap-hdpi': 72,
    'mipmap-xhdpi': 96,
    'mipmap-xxhdpi': 144,
    'mipmap-xxxhdpi': 192,
}
RADIUS = 14.0 / 64.0


def inside_round_rect(x, y, r):
    if x < 0 or y < 0 or x > 1 or y > 1:
        return False
    cx = min(max(x, r), 1 - r)
    cy = min(max(y, r), 1 - r)
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r


def inside_circle(x, y):
    return (x - 0.5) ** 2 + (y - 0.5) ** 2 <= 0.5 * 0.5


def inside_glyph(px, py):
    """64 网格内的账号人像：头部圆形 + 肩部穹顶（纯白）。"""
    # 头部：圆心 (32, 22)，半径 9.5
    if (px - 32.0) ** 2 + (py - 22.0) ** 2 <= 9.5 ** 2:
        return True
    # 肩部：半椭圆穹顶，中心 (32, 52)，rx=20.5 / ry=18，只取 y<=52 的上半部
    if py <= 52.0:
        dx = (px - 32.0) / 20.5
        dy = (py - 52.0) / 18.0
        if dx * dx + dy * dy <= 1.0:
            return True
    return False


def render(size, round_icon=False, ss=4):
    rows = []
    step = 1.0 / (size * ss)
    for py in range(size):
        row = bytearray()
        for px in range(size):
            cov_bg = 0
            cov_fg = 0
            for sy in range(ss):
                y = (py * ss + sy + 0.5) * step
                for sx in range(ss):
                    x = (px * ss + sx + 0.5) * step
                    inside = inside_circle(x, y) if round_icon else inside_round_rect(x, y, RADIUS)
                    if not inside:
                        continue
                    cov_bg += 1
                    if inside_glyph(x * 64.0, y * 64.0):
                        cov_fg += 1
            total = ss * ss
            cov = cov_bg / total
            if cov <= 0:
                row += bytes((0, 0, 0, 0))
                continue
            # 黑底 + 白色图案：按覆盖度混合
            wf = cov_fg / max(1, cov_bg)
            v = int(round(255 * wf))
            row += bytes((v, v, v, int(round(255 * cov))))
        rows.append(bytes(row))
    return rows


def write_png(path, size, rows):
    raw = b''.join(b'\x00' + r for r in rows)

    def chunk(tag, data):
        c = struct.pack('>I', len(data)) + tag + data
        return c + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)

    png = b'\x89PNG\r\n\x1a\n'
    png += chunk(b'IHDR', struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0))
    png += chunk(b'IDAT', zlib.compress(raw, 9))
    png += chunk(b'IEND', b'')
    with open(path, 'wb') as f:
        f.write(png)


def main():
    res_root = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'app', 'src', 'main', 'res'
    )
    for folder, size in SIZES.items():
        out_dir = os.path.join(res_root, folder)
        os.makedirs(out_dir, exist_ok=True)
        write_png(os.path.join(out_dir, 'ic_launcher.png'), size, render(size))
        write_png(os.path.join(out_dir, 'ic_launcher_round.png'), size, render(size, round_icon=True))
        # 旧版自适应前景 PNG 已由矢量 drawable/ic_launcher_foreground.xml 取代，清理残留
        old_fg = os.path.join(out_dir, 'ic_launcher_foreground.png')
        if os.path.exists(old_fg):
            os.remove(old_fg)
        print('生成', folder, size)
    print('完成：黑底账号图标已写入', res_root)


if __name__ == '__main__':
    main()
