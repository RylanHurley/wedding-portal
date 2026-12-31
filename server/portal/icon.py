"""The little picture in a browser tab: the wax seal from the website with the first letter of the business name."""

from functools import lru_cache
from io import BytesIO
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

SIZE = 180


@lru_cache(maxsize=4)
def draw(web: Path, letter: str) -> bytes:
    with Image.open(web / "img" / "seal.webp") as seal:
        wax = seal.convert("RGBA")
    wax = wax.crop(wax.getbbox())
    icon = Image.new("RGBA", (max(wax.size), max(wax.size)))
    icon.paste(wax, ((icon.width - wax.width) // 2, (icon.height - wax.height) // 2))
    icon = icon.resize((SIZE, SIZE), Image.Resampling.LANCZOS)
    # Bigger and darker than on the website, because a tab shows it about as big as one letter.
    font = ImageFont.truetype(web / "fonts" / "libre-caslon-text.woff2", 104)
    middle = (SIZE / 2, SIZE / 2 + 1)
    pen = ImageDraw.Draw(icon)
    left, top, right, bottom = pen.textbbox(middle, letter, font, anchor="mm")
    place = (middle[0] * 2 - (left + right) / 2, middle[1] * 2 - (top + bottom) / 2)
    pen.text((place[0], place[1] + 2), letter, "#f3dc9c", font, anchor="mm")
    pen.text(place, letter, "#4d3408", font, anchor="mm")
    saved = BytesIO()
    icon.save(saved, "PNG", optimize=True)
    return saved.getvalue()
