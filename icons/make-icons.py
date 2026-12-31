#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Makes the plugin's icons: Eclipse's own symbols, with a circuit board for JOP.

    make-icons.py [<preview.png>]

The symbols are in the folder eclipse, under the licence its NOTICE names. The board is drawn on
a grid of 16 by 16, large, and made small: for name.png, and for name@2x.png on a screen
with twice the pixels, which Eclipse finds by itself. Needs Pillow.
"""
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
BIG = 32  # pixels of the drawing to one of the grid

GREEN, EDGE, GOLD, CHIP, PIN = "#2f9e5b", "#17633a", "#f2c14e", "#2b2f36", "#c9ced6"


class Drawing:
    def __init__(self, w=16, h=16):
        self.w, self.h = w, h
        self.image = Image.new("RGBA", (w * BIG, h * BIG), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.image)

    def s(self, *xy):
        return [v * BIG for v in xy]

    def box(self, x0, y0, x1, y1, fill, edge=None, r=0.0, w=1.0):
        self.d.rounded_rectangle([x0 * BIG, y0 * BIG, x1 * BIG - 1, y1 * BIG - 1], r * BIG, fill, edge, int(w * BIG) if edge else 0)

    def line(self, color, w, *xy):
        self.d.line(self.s(*xy), color, int(w * BIG), "curve")

    def dot(self, color, x, y, r):
        self.d.ellipse([(x - r) * BIG, (y - r) * BIG, (x + r) * BIG, (y + r) * BIG], color)

    def shape(self, fill, edge, w, *xy):
        self.d.polygon(self.s(*xy), fill)
        if edge:
            self.d.line(self.s(*xy, *xy[:4]), edge, int(w * BIG), "curve")

    def small(self, by):
        return self.image.resize((self.w * by, self.h * by), Image.Resampling.BOX)


def board(d, x=0, y=0, k=1.0):
    """The circuit board, 16 by 16 times k: a chip, its traces and the holes they end in."""
    at = lambda *v: [q * k + (x, y)[i % 2] for i, q in enumerate(v)]
    d.box(*at(1, 1, 15, 15), GREEN, EDGE, 1.5 * k, k)
    # In the middle of a pixel each, at 16 by 16.
    for a in (6.5, 9.5):
        for t in ((a, 5, a, 3), (11, a, 13, a), (a, 11, a, 13), (5, a, 3, a)):
            d.line(GOLD, k, *at(*t))
    for h in ((6.5, 3.5), (12.5, 6.5), (9.5, 12.5), (3.5, 9.5)):
        d.dot(GOLD, *at(*h), 0.95 * k)
    d.box(*at(5, 5, 11, 11), CHIP, None, 0.6 * k)
    d.dot(PIN, *at(6.6, 6.6), 0.7 * k)


def badge(d, x=9, y=9):
    """The same in 7 by 7, for a corner: what can be seen of it at that size, and a white rim."""
    d.box(x - 1, y - 1, x + 7, y + 7, "#ffffff", None, 1)
    d.box(x, y, x + 7, y + 7, GREEN, EDGE, 0.8, 1.0)
    for px, py in ((3, 1), (5, 3), (3, 5), (1, 3)):
        d.box(x + px, y + py, x + px + 1, y + py + 1, GOLD)
    d.box(x + 2, y + 2, x + 5, y + 5, CHIP)


def bits(d):
    """What is in an image file."""
    d.box(4, 5, 10, 13, "#ffffff")
    for i, row in enumerate(("1011", "0110", "1101", "1001")):
        for k, c in enumerate(row):
            if c == "1":
                d.box(4 + k * 1.5, 5 + i * 2, 5 + k * 1.5, 6 + i * 2, "#5b6b80")


class On:
    """Something on one of Eclipse's symbols."""

    def __init__(self, symbol, *parts):
        self.symbol, self.parts = symbol, parts
        self.w, self.h = Image.open(self.file(1)).size

    def file(self, by):
        return os.path.join(HERE, "eclipse", self.symbol + ("" if by == 1 else "@2x") + ".png")

    def small(self, by):
        d = Drawing(self.w, self.h)
        for p in self.parts:
            p(d)
        under = Image.open(self.file(by)).convert("RGBA")
        return Image.alpha_composite(under, d.small(by))


def drawn(w, h, *parts):
    d = Drawing(w, h)
    for p in parts:
        p(d)
    return d


ICONS = {
    "jop": drawn(16, 16, board),
    "jop-project": On("prj_obj", badge),
    "jop-program": On("run_exc", badge),
    "jop-microcode": On("debug_exc", badge),
    "into-microcode": On("stepinto_co", badge),
    "back-to-java": On("stepreturn_co", badge),
    "microcode-file": On("file_obj", badge),
    "jop-image": On("file_obj", bits, badge),
}
small = drawn(7, 7, lambda d: badge(d, 0, 0))
wide = On("newprj_wiz", lambda d: board(d, d.w - 34, d.h - 34, 2.0))

if __name__ == "__main__":
    for bundle, names in (("ui", ("jop", "jop-project", "jop-program", "jop-microcode", "jop-image", "into-microcode", "back-to-java")), ("microcode", ("microcode-file",))):
        to = os.path.join(HERE, f"../com.jopdesign.{bundle}/icons")
        os.makedirs(to, exist_ok=True)
        for n in names:
            ICONS[n].small(1).save(f"{to}/{n}.png")
            ICONS[n].small(2).save(f"{to}/{n}@2x.png")
        if bundle == "ui":
            for n, d in (("jop-nature", small), ("jop-banner", wide)):
                d.small(1).save(f"{to}/{n}.png")
                d.small(2).save(f"{to}/{n}@2x.png")
    if len(sys.argv) > 1:
        sheet = Image.new("RGB", (190 * len(ICONS) + 20, 420), "#ffffff")
        t = ImageDraw.Draw(sheet)
        t.rectangle([0, 210, sheet.width, 420], "#2b2b2b")
        for i, (n, d) in enumerate(ICONS.items()):
            for top, ink in ((0, "#000000"), (210, "#ffffff")):
                x = 20 + i * 190
                for size, px, py in ((0, 0, 30), (2, 134, 40), (1, 142, 90)):
                    # The small one, magnified: that is what has to be recognized.
                    p = d.small(size) if size else d.small(1).resize((d.w * 8, d.h * 8), Image.Resampling.NEAREST)
                    sheet.paste(p, (x + px, top + py), p)
                t.text((x, top + 172), n, ink)
        sheet.paste(wide.small(1), (sheet.width - 90, 340), wide.small(1))
        sheet.save(sys.argv[1])
