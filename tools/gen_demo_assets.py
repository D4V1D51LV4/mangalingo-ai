"""
Gera as imagens da página de teste embutida no app (app/src/main/assets/demo/).
Todo o conteúdo (arte e falas) é original e criado por este script, para testes sem
depender de material de terceiros.

Uso (Windows, fontes do sistema):  python tools/gen_demo_assets.py
Requer: Pillow.
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "demo")
FONTS = os.environ.get("WINDIR", "C:/Windows") + "/Fonts/"


def font(name, size, index=0):
    return ImageFont.truetype(FONTS + name, size, index=index)


def sky(draw, box, top, bottom):
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        t = (y - y0) / max(1, y1 - y0 - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        draw.line([(x0, y), (x1, y)], fill=c)


def panel(draw, box, width=6):
    draw.rectangle(box, outline=(15, 15, 15), width=width)


def character(draw, cx, cy, s, hair=(40, 40, 60), skin=(250, 220, 200)):
    # Personagem estilizado (círculos e linhas), só para dar "arte" ao quadro.
    draw.ellipse([cx - s, cy - s, cx + s, cy + s], fill=skin, outline=(20, 20, 20), width=4)
    draw.pieslice([cx - s - 6, cy - s - 10, cx + s + 6, cy + s * 0.5], 180, 360, fill=hair, outline=(20, 20, 20), width=4)
    draw.ellipse([cx - s * 0.45, cy - s * 0.05, cx - s * 0.2, cy + s * 0.25], fill=(20, 20, 20))
    draw.ellipse([cx + s * 0.2, cy - s * 0.05, cx + s * 0.45, cy + s * 0.25], fill=(20, 20, 20))
    draw.arc([cx - s * 0.3, cy + s * 0.3, cx + s * 0.3, cy + s * 0.6], 20, 160, fill=(20, 20, 20), width=4)
    draw.rectangle([cx - s * 1.1, cy + s, cx + s * 1.1, cy + s * 2.6], fill=(70, 90, 160), outline=(20, 20, 20), width=4)


def bubble(draw, box, tail=None):
    x0, y0, x1, y1 = box
    if tail:
        draw.polygon([tail[0], tail[1], tail[2]], fill="white", outline=(10, 10, 10))
    draw.ellipse(box, fill="white", outline=(10, 10, 10), width=5)
    if tail:  # apaga a borda interna da cauda
        draw.polygon([tail[0], tail[1], ((tail[0][0] + tail[1][0]) / 2, (tail[0][1] + tail[1][1]) / 2 + 2)], fill="white")


def centered_lines(draw, cx, cy, lines, fnt, fill=(10, 10, 10), spacing=1.15):
    h = fnt.size * spacing
    total = h * len(lines)
    y = cy - total / 2
    for ln in lines:
        w = draw.textlength(ln, font=fnt)
        draw.text((cx - w / 2, y), ln, font=fnt, fill=fill)
        y += h


def vertical_text(draw, x_right, y_top, columns, fnt, fill=(10, 10, 10)):
    # Colunas japonesas, da direita para a esquerda.
    step = fnt.size * 1.25
    x = x_right
    for col in columns:
        y = y_top
        for ch in col:
            w = draw.textlength(ch, font=fnt)
            draw.text((x - w / 2, y), ch, font=fnt, fill=fill)
            y += fnt.size * 1.08
        x -= step


def page_en():
    W, H = 800, 1180
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    f = font("comicbd.ttf", 26)
    small = font("comicbd.ttf", 18)
    # Quadro 1
    sky(d, (20, 20, 780, 400), (150, 200, 255), (235, 245, 255))
    character(d, 560, 230, 70)
    bubble(d, (60, 50, 380, 230), tail=[(300, 200), (350, 210), (470, 250)])
    centered_lines(d, 220, 140, ["WHERE DO YOU", "THINK YOU'RE", "GOING?"], f)
    panel(d, (20, 20, 780, 400))
    # Quadro 2 (esquerda) — balão pequeno com fala longa (teste de ajuste)
    sky(d, (20, 420, 390, 800), (255, 230, 200), (255, 250, 240))
    character(d, 200, 640, 55, hair=(150, 60, 40))
    bubble(d, (40, 440, 300, 560), tail=[(180, 545), (220, 545), (210, 600)])
    centered_lines(d, 170, 500, ["I TOLD YOU", "ALREADY!"], f)
    panel(d, (20, 420, 390, 800))
    # Quadro 3 (direita) — texto sobre fundo complexo (teste do modo cartão)
    rnd = random.Random(7)
    for _ in range(900):
        x = rnd.randint(410, 780); y = rnd.randint(420, 800)
        r = rnd.randint(3, 14)
        c = (rnd.randint(40, 200), rnd.randint(40, 120), rnd.randint(80, 220))
        d.ellipse([x - r, y - r, x + r, y + r], fill=c)
    d.text((440, 560), "THE CITY", font=font("comicbd.ttf", 34), fill="white", stroke_width=3, stroke_fill="black")
    d.text((440, 600), "NEVER SLEEPS", font=font("comicbd.ttf", 34), fill="white", stroke_width=3, stroke_fill="black")
    panel(d, (410, 420, 780, 800))
    # Quadro 4 — caixa de narração retangular + balão
    sky(d, (20, 820, 780, 1160), (60, 60, 80), (20, 20, 30))
    d.rectangle([40, 840, 420, 930], fill=(255, 250, 220), outline=(10, 10, 10), width=4)
    centered_lines(d, 230, 885, ["MEANWHILE, ON THE", "OTHER SIDE OF TOWN..."], small)
    character(d, 640, 1010, 60, hair=(20, 20, 20), skin=(230, 200, 180))
    bubble(d, (80, 960, 470, 1130), tail=[(450, 1060), (460, 1090), (570, 1040)])
    centered_lines(d, 275, 1045, ["WE HAVE TO FIND", "HER BEFORE", "SUNRISE."], f)
    panel(d, (20, 820, 780, 1160))
    img.save(os.path.join(OUT, "page_en.png"), optimize=True)


def page_ja():
    W, H = 800, 1100
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    fj = font("YuGothB.ttc", 30)
    # Quadro 1: horizontal
    sky(d, (20, 20, 780, 420), (200, 230, 210), (245, 255, 248))
    character(d, 200, 250, 70, hair=(30, 30, 30))
    bubble(d, (330, 50, 760, 230), tail=[(420, 215), (470, 220), (300, 260)])
    centered_lines(d, 545, 140, ["今日はとても", "いい天気ですね！"], fj)
    panel(d, (20, 20, 780, 420))
    # Quadro 2: horizontal, outro balão
    sky(d, (20, 440, 780, 700), (255, 235, 235), (255, 252, 252))
    character(d, 640, 560, 55, hair=(120, 50, 30))
    bubble(d, (50, 460, 480, 660), tail=[(470, 560), (470, 590), (570, 575)])
    centered_lines(d, 265, 560, ["一緒に学校へ", "行きましょう。"], fj)
    panel(d, (20, 440, 780, 700))
    # Quadro 3: texto vertical (tategaki)
    sky(d, (20, 720, 780, 1080), (230, 230, 250), (250, 250, 255))
    character(d, 230, 880, 60, hair=(60, 30, 90))
    d.ellipse([470, 740, 720, 1060], fill="white", outline=(10, 10, 10), width=5)
    vertical_text(d, 640, 790, ["本当に", "ありがとう"], fj)
    panel(d, (20, 720, 780, 1080))
    img.save(os.path.join(OUT, "page_ja.png"), optimize=True)


def webtoon_ko():
    W, H = 720, 3600
    img = Image.new("RGB", (W, H), "white")
    d = ImageDraw.Draw(img)
    fk = font("malgunbd.ttf", 30)
    sky(d, (0, 0, W, H), (215, 230, 255), (255, 235, 245))
    lines = [
        (300, ["안녕하세요!", "만나서 반가워요."]),
        (1100, ["오늘은 정말", "중요한 날이야."]),
        (1950, ["걱정하지 마.", "내가 도와줄게."]),
        (2850, ["우리 다시", "만날 수 있을까?"]),
    ]
    for i, (y, txt) in enumerate(lines):
        cx = 250 if i % 2 == 0 else 470
        character(d, 720 - cx, y + 330, 65, hair=(40 + i * 40, 30, 60))
        bubble(d, (cx - 200, y, cx + 200, y + 190), tail=[(cx - 20, y + 180), (cx + 20, y + 180), (720 - cx, y + 260)])
        centered_lines(d, cx, y + 95, txt, fk)
    img.save(os.path.join(OUT, "webtoon_ko.png"), optimize=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    page_en(); page_ja(); webtoon_ko()
    print("ok:", os.path.abspath(OUT))
