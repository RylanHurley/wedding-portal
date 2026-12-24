"""Makes a photo ready for the public website: small enough to load fast, turned the right way up, and saved fresh so
the place it was taken and everything else hidden in the original is gone."""

import warnings
from io import BytesIO
from typing import BinaryIO

from PIL import Image, ImageCms, ImageOps

LONGEST_SIDE = 1600
# A JPEG can be shrunk while it is being read. Other kinds have to be unpacked whole, which takes far more memory.
MOST_PIXELS = 120_000_000
MOST_PIXELS_UNPACKED = 40_000_000


def for_the_web(original: BinaryIO) -> bytes | None:
    """None if it isn't a photo this can read."""
    try:
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", Image.DecompressionBombWarning)
            with Image.open(original, formats=["JPEG", "PNG", "GIF", "WEBP"]) as image:
                shrinks = image.format == "JPEG" and not image.info.get("progressive")
                if image.width * image.height > (MOST_PIXELS if shrinks else MOST_PIXELS_UNPACKED):
                    return None
                image.draft("RGB", (LONGEST_SIDE, LONGEST_SIDE))
                colors = image.info.get("icc_profile")
                see_through = image.mode in ("LA", "PA", "RGBA") or "transparency" in image.info
                ready = image.convert("RGBA" if see_through else "RGB")
                ready.thumbnail((LONGEST_SIDE, LONGEST_SIDE), Image.Resampling.LANCZOS)
                ImageOps.exif_transpose(ready, in_place=True)
    except OSError, SyntaxError, ValueError, Image.DecompressionBombError:
        return None
    # A new picture, so nothing hidden comes along. See-through parts become white.
    clean = Image.new("RGB", ready.size, "white")
    clean.paste(ready, mask=ready.getchannel("A") if see_through else None)
    if colors:
        clean = _normal_colors(clean, colors)
    saved = BytesIO()
    clean.save(saved, "JPEG", quality=84, optimize=True)
    return saved.getvalue()


def _normal_colors(image: Image.Image, profile: bytes) -> Image.Image:
    """Phones save extra bright colors with a note on how to read them. The note goes, so change the colors to match."""
    try:
        changed = ImageCms.profileToProfile(
            image, ImageCms.ImageCmsProfile(BytesIO(profile)), ImageCms.createProfile("sRGB"), outputMode="RGB"
        )
    except ImageCms.PyCMSError, OSError, ValueError:
        return image
    if changed is None:
        return image
    changed.info.clear()
    return changed
