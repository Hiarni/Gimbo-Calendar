#!/usr/bin/env python3
from pathlib import Path
import argparse
from PIL import Image, ImageDraw, ImageFont

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--regular-font', default='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf')
parser.add_argument('--bold-font', default='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf')
args = parser.parse_args()
output = root / 'docs/store'
res = root / 'app/src/main/res'
mark = Image.open(root / 'scripts/assets/gimbo-calendar-mark.png').convert('RGBA')
full = Image.open(root / 'scripts/assets/gimbo-calendar-icon.png').convert('RGBA')
monochrome = Image.open(root / 'scripts/assets/gimbo-calendar-monochrome.png').convert('RGBA')
corners = [(12, 10, 20), (16, 24, 54), (16, 112, 104), (20, 88, 124)]


def gradient(size, inset):
    steps = 64
    small = Image.new('RGB', (steps, steps))
    for y in range(steps):
        for x in range(steps):
            u = min(1, max(0, (x / (steps - 1) - inset) / (1 - 2 * inset)))
            v = min(1, max(0, (y / (steps - 1) - inset) / (1 - 2 * inset))) ** 1.6
            top = [a + (b - a) * u for a, b in zip(corners[0], corners[1])]
            bottom = [a + (b - a) * u for a, b in zip(corners[2], corners[3])]
            small.putpixel((x, y), tuple(round(a + (b - a) * v) for a, b in zip(top, bottom)))
    return small.resize((size, size), Image.Resampling.BICUBIC).convert('RGBA')


background = Image.open(root / 'scripts/assets/gimbo-calendar-background.png').convert('RGBA')
for name, image in [('foreground', mark), ('monochrome', monochrome), ('background', background)]:
    image.resize((512, 512), Image.Resampling.LANCZOS).save(res / f'drawable-nodpi/gimbo_calendar_{name}.png', optimize=True)
icon = background.resize((768, 768), Image.Resampling.LANCZOS).crop((128, 128, 640, 640))
icon.alpha_composite(full.resize((768, 768), Image.Resampling.LANCZOS).crop((128, 128, 640, 640)))
icon.convert('RGB').save(output / 'icon-512.png')
rounded = icon.copy()
corner = Image.new('L', (2048, 2048), 0)
ImageDraw.Draw(corner).rounded_rectangle((0, 0, 2047, 2047), radius=464, fill=255)
rounded.putalpha(corner.resize((512, 512), Image.Resampling.LANCZOS))
rounded.save(output / 'icon-rounded-512.png')
for density, size in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]:
    rounded.resize((size, size), Image.Resampling.LANCZOS).save(res / f'mipmap-{density}/ic_launcher.png')


def font(names, size):
    for name in names:
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.truetype(args.regular_font, size)


K = 2
W, H = 1280 * K, 625 * K
SANS = ['segoeui.ttf', args.regular_font]
BOLD = ['segoeuib.ttf', args.bold_font]
SEMI = ['seguisb.ttf', args.bold_font]
MONO = ['CascadiaMono.ttf', 'consola.ttf', 'DejaVuSansMono.ttf']


def backdrop(seed):
    import random
    from PIL import ImageFilter
    small = Image.new('RGB', (160, 80))
    for y in range(80):
        for x in range(160):
            t = (x / 160 + y / 80) / 2
            small.putpixel((x, y), (int(12 + 22 * t), int(15 + 8 * t), int(39 + 35 * t)))
    image = small.resize((W, H), Image.Resampling.BICUBIC).convert('RGBA')
    glow = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    draw = ImageDraw.Draw(glow)
    draw.ellipse([-260 * K, H - 320 * K, 560 * K, H + 380 * K], fill=(124, 77, 255, 110))
    draw.ellipse([W - 560 * K, -360 * K, W + 260 * K, 300 * K], fill=(20, 184, 166, 70))
    image = Image.alpha_composite(image, glow.filter(ImageFilter.GaussianBlur(130 * K)))
    stars = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    draw = ImageDraw.Draw(stars)
    rnd = random.Random(seed)
    for _ in range(70):
        x, y, r = rnd.uniform(0, W), rnd.uniform(0, H), rnd.choice([1, 1.2, 1.6, 2]) * K
        draw.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, rnd.randint(50, 150)))
    return Image.alpha_composite(image, stars)


def corners(image, radius):
    mask = Image.new('L', image.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, image.width - 1, image.height - 1], radius, fill=255)
    out = Image.new('RGBA', image.size, (0, 0, 0, 0))
    out.paste(image, (0, 0), mask)
    return out


def phone(base, locale, name, x, y, height):
    from PIL import ImageFilter
    shot = Image.open(root / 'docs/screenshots' / locale / name).convert('RGB')
    x, y, height = x * K, y * K, height * K
    width = round(shot.width * height / shot.height)
    shade = Image.new('RGBA', base.size, (0, 0, 0, 0))
    ImageDraw.Draw(shade).rounded_rectangle([x, y + 16 * K, x + width, y + height + 16 * K], 44 * K, fill=(0, 0, 0, 160))
    base = Image.alpha_composite(base, shade.filter(ImageFilter.GaussianBlur(26 * K)))
    base.alpha_composite(corners(Image.new('RGB', (width + 20 * K, height + 20 * K), (16, 18, 40)), 52 * K), (x - 10 * K, y - 10 * K))
    base.alpha_composite(corners(shot.resize((width, height), Image.Resampling.LANCZOS), 42 * K), (x, y))
    edge = Image.new('RGBA', base.size, (0, 0, 0, 0))
    ImageDraw.Draw(edge).rounded_rectangle([x - 10 * K, y - 10 * K, x + width + 9 * K, y + height + 9 * K], 52 * K, outline=(255, 255, 255, 46), width=2 * K)
    return Image.alpha_composite(base, edge)


def pill(base, x, text, colour):
    y = 400 * K
    face = font(SEMI, 19 * K)
    layer = Image.new('RGBA', base.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    width = draw.textlength(text, font=face) + 30 * K
    draw.rounded_rectangle([x, y, x + width, y + 38 * K], 19 * K, fill=colour + (40,), outline=colour + (150,), width=2 * K)
    base.alpha_composite(layer)
    ImageDraw.Draw(base).text((x + width / 2, y + 19 * K), text, font=face, fill=colour, anchor='mm')
    return x + width + 12 * K


for locale, title, headline, detail, pills in [
        ('de', 'Gimbo Kalender', 'Deine Woche. Im Blick.', 'Termine · Aufgaben · Notizen · Schichtplan', ('Kostenlos', 'Werbefrei', 'Ohne Konto')),
        ('en', 'Gimbo Calendar', 'Your week. At a glance.', 'Events · Tasks · Notes · Shift plan', ('Free', 'Ad-free', 'No account'))]:
    image = backdrop(sum(map(ord, 'Gimbo-Calendar')))
    image = phone(image, locale, '01-month.png', 820, 62, 640)
    image = phone(image, locale, '06-tasks.png', 1080, 122, 640)
    fade = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    draw = ImageDraw.Draw(fade)
    for x in range(0, 760 * K):
        alpha = int(235 * min(1, max(0, (760 * K - x) / (160 * K)))) if x > 600 * K else 235
        draw.line([(x, 0), (x, H)], fill=(12, 15, 39, alpha))
    image = Image.alpha_composite(image, fade)
    image.alpha_composite(rounded.resize((112 * K, 112 * K), Image.Resampling.LANCZOS), (84 * K, 60 * K))
    draw = ImageDraw.Draw(image)
    draw.text((80 * K, 262 * K), title, font=font(BOLD, 68 * K), fill='white', anchor='ls')
    draw.text((84 * K, 318 * K), headline, font=font(SANS, 32 * K), fill=(226, 232, 240), anchor='ls')
    draw.text((84 * K, 360 * K), detail, font=font(SANS, 26 * K), fill=(148, 163, 184), anchor='ls')
    x = pill(image, 84 * K, 'Android', (74, 222, 128))
    for text in pills:
        x = pill(image, x, text, (203, 213, 225))
    draw = ImageDraw.Draw(image)
    mono = font(MONO, 21 * K)
    draw.text((84 * K, 548 * K), 'github.com/', font=mono, fill=(86, 93, 130), anchor='ls')
    draw.text((84 * K + draw.textlength('github.com/', font=mono), 548 * K), 'Hiarni/Gimbo-Calendar', font=mono, fill=(124, 132, 168), anchor='ls')
    draw.text((84 * K, 578 * K), 'Deutsch · English', font=mono, fill=(94, 234, 212), anchor='ls')
    image.convert('RGB').resize((1024, 500), Image.Resampling.LANCZOS).save(output / f'feature-{locale}-1024x500.png', optimize=True)
