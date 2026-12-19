import os
from PIL import Image, ImageDraw, ImageFont

BASE = os.path.join(os.path.dirname(__file__), '..', 'res')
SIZES = {'mipmap-hdpi': 72, 'mipmap-xhdpi': 96, 'mipmap-xxhdpi': 144, 'mipmap-xxxhdpi': 192}
FONT_CANDIDATES = [r'C:/Windows/Fonts/seguisym.ttf', r'C:/Windows/Fonts/DejaVuSans.ttf', r'C:/Windows/Fonts/arial.ttf']

for folder, size in SIZES.items():
    scale = 4
    S = size * scale
    im = Image.new('RGBA', (S, S), (14, 17, 22, 255))
    d = ImageDraw.Draw(im)
    # subtle rounded-square inner panel + green circle
    r = int(S * 0.20)
    d.rounded_rectangle([int(S*0.06), int(S*0.06), int(S*0.94), int(S*0.94)], radius=r, fill=(21, 26, 33, 255), outline=(34, 197, 94, 140), width=max(2, int(S*0.015)))
    cx, cy, cr = S // 2, S // 2, int(S * 0.355)
    d.ellipse([cx - cr, cy - cr, cx + cr, cy + cr], fill=(34, 197, 94, 255))
    font = None
    for fp in FONT_CANDIDATES:
        if os.path.exists(fp):
            try:
                font = ImageFont.truetype(fp, int(S * 0.52))
                break
            except Exception:
                pass
    glyph = '♞'
    if font is not None:
        bbox = d.textbbox((0, 0), glyph, font=font)
        w, h = bbox[2] - bbox[0], bbox[3] - bbox[1]
        d.text((cx - w / 2 - bbox[0], cy - h / 2 - bbox[1] - S * 0.01), glyph, font=font, fill=(6, 40, 20, 255))
    else:
        d.text((cx, cy), 'N', fill=(6, 40, 20, 255), anchor='mm')
    out = im.resize((size, size), Image.LANCZOS)
    os.makedirs(os.path.join(BASE, folder), exist_ok=True)
    out.save(os.path.join(BASE, folder, 'ic_launcher.png'))
    print(folder, size)
