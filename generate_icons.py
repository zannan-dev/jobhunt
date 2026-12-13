#!/usr/bin/env python3
"""Render the JobHunt brand mark (from www/index.html) to Android icon PNGs."""
import os
from PIL import Image, ImageDraw

CREAM = (250, 248, 245, 255)
DARK = (28, 25, 23, 255)
TERRACOTTA = (194, 65, 12, 255)
SS = 4  # supersampling factor
BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "res")


def draw_figure(d, scale, ox, oy):
    """Draw the running-person-with-briefcase mark in 64x64 design space."""
    def p(x, y):
        return (ox + x * scale, oy + y * scale)

    def line(points, width, color):
        pts = [p(x, y) for x, y in points]
        d.line(pts, fill=color, width=max(1, round(width * scale)), joint="curve")
        r = width * scale / 2
        for x, y in pts:
            d.ellipse([x - r, y - r, x + r, y + r], fill=color)

    # Head
    cx, cy = p(39, 13.5)
    r = 5.2 * scale
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=CREAM)
    # Torso (suit jacket)
    d.polygon([p(28.5, 21.5), p(40.5, 21.5), p(36.5, 37), p(24.5, 35)], fill=CREAM)
    # Tie
    d.polygon([p(34.2, 21.5), p(36.4, 21.5), p(33.2, 32.5), p(31.2, 32.5)], fill=DARK)
    # Arms
    line([(28, 24), (19.5, 29.5), (16, 25)], 3.8, CREAM)
    line([(38.5, 24), (45.5, 30.5), (49, 34)], 3.8, CREAM)
    # Legs
    line([(34.5, 36), (43.5, 44), (48, 54.5)], 4.2, CREAM)
    line([(26.5, 35), (20.5, 45.5), (13.5, 48.5)], 4.2, CREAM)
    # Briefcase handle
    line([(48.2, 34), (48.2, 31.8), (49.2, 30.4), (52.8, 30.4),
          (53.8, 31.8), (53.8, 34)], 1.6, CREAM)
    # Briefcase body
    x0, y0 = p(44, 34)
    x1, y1 = p(58, 44.5)
    d.rounded_rectangle([x0, y0, x1, y1], radius=2.2 * scale,
                        fill=DARK, outline=CREAM, width=max(1, round(1.6 * scale)))


def full_icon(size):
    """Terracotta rounded square + figure, like the home-screen brand mark."""
    img = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, size * SS - 1, size * SS - 1],
                        radius=size * SS * 16 / 64, fill=TERRACOTTA)
    draw_figure(d, size * SS / 64, 0, 0)
    return img.resize((size, size), Image.LANCZOS)


def foreground(size):
    """Transparent adaptive-icon foreground; figure inside the safe zone."""
    img = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    inner = size * SS * 0.66
    offset = (size * SS - inner) / 2
    draw_figure(d, inner / 64, offset, offset)
    return img.resize((size, size), Image.LANCZOS)


for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                     ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                     ("mipmap-xxxhdpi", 192)]:
    os.makedirs(os.path.join(BASE, folder), exist_ok=True)
    full_icon(size).save(os.path.join(BASE, folder, "ic_launcher.png"))

os.makedirs(os.path.join(BASE, "drawable-nodpi"), exist_ok=True)
foreground(432).save(os.path.join(BASE, "drawable-nodpi", "ic_launcher_foreground.png"))
full_icon(512).save(os.path.join(BASE, "drawable-nodpi", "splash_icon.png"))
print("icons written")
