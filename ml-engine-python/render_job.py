"""Renderiza um plano de cenas em um MP4 vertical mudo.

O plano e escrito pelo backend, que ja validou os textos e resolveu os caminhos das imagens:
    {"cenas": [{"duracaoMs": 2000, "overlay": "texto" | null, "imagem": "/abs/a.jpg"} | {..., "cor": "#RRGGBB"}]}
"""
import argparse
import json
import subprocess
import sys
import unicodedata
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, ImageOps

WIDTH, HEIGHT, FPS = 720, 1280, 30
ZOOM = 1.15
MAX_IMAGE_BYTES = 20 * 1024 * 1024
MAX_IMAGE_PIXELS = 40_000_000
EXIT_INVALID_IMAGE = 3

FONT_SIZE = 64
TEXT_TOP = 180
TEXT_MARGIN = 56
FONTS = (
    "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
)


class InvalidImage(Exception):
    pass


def load_font() -> ImageFont.FreeTypeFont:
    for path in FONTS:
        if Path(path).is_file():
            return ImageFont.truetype(path, FONT_SIZE)
    raise RuntimeError(f"Nenhuma fonte encontrada: {', '.join(FONTS)}")


def load_background(path: Path) -> Image.Image:
    """Le a imagem e a recorta para cobrir o quadro, com a folga usada pelo zoom."""
    try:
        if path.stat().st_size > MAX_IMAGE_BYTES:
            raise InvalidImage(f"{path.name}: arquivo maior que 20 MB")
        with Image.open(path, formats=("JPEG", "PNG")) as source:
            # As dimensoes vem do cabecalho: a checagem acontece antes de alocar os pixels.
            if source.width * source.height > MAX_IMAGE_PIXELS:
                raise InvalidImage(f"{path.name}: mais de 40 megapixels")
            rgba = ImageOps.exif_transpose(source).convert("RGBA")
    except (OSError, ValueError, SyntaxError, Image.DecompressionBombError) as e:
        raise InvalidImage(f"{path.name}: nao foi possivel ler a imagem ({e})") from e
    flat = Image.new("RGB", rgba.size)
    flat.paste(rgba, mask=rgba.getchannel("A"))
    return ImageOps.fit(flat, (round(WIDTH * ZOOM), round(HEIGHT * ZOOM)), Image.Resampling.LANCZOS)


def zoom_box(progress: float, scene_index: int) -> tuple[float, float, float, float]:
    """Janela visivel do fundo. Cenas pares aproximam e impares afastam."""
    if scene_index % 2:
        progress = 1 - progress
    full_w, full_h = round(WIDTH * ZOOM), round(HEIGHT * ZOOM)
    scale = ZOOM - (ZOOM - 1) * progress
    w, h = min(WIDTH * scale, full_w), min(HEIGHT * scale, full_h)
    x, y = (full_w - w) / 2, (full_h - h) / 2
    return x, y, x + w, y + h


def wrap(text: str, font: ImageFont.FreeTypeFont, max_width: int) -> list[str]:
    lines, current = [], ""
    for word in text.split():
        candidate = f"{current} {word}".strip()
        if font.getlength(candidate) <= max_width:
            current = candidate
            continue
        if current:
            lines.append(current)
        current = ""
        for char in word:  # palavra maior que a linha: quebra por letra
            if current and font.getlength(current + char) > max_width:
                lines.append(current)
                current = ""
            current += char
    return [*lines, current] if current else lines


def overlay_layer(text: str, font: ImageFont.FreeTypeFont) -> Image.Image:
    layer = Image.new("RGBA", (WIDTH, HEIGHT))
    lines = wrap(unicodedata.normalize("NFC", text), font, WIDTH - 2 * TEXT_MARGIN)
    ImageDraw.Draw(layer).multiline_text(
        (WIDTH / 2, TEXT_TOP), "\n".join(lines), font=font, anchor="ma", align="center",
        fill="white", stroke_width=5, stroke_fill="black", spacing=10,
    )
    return layer


def scene_frames(scene: dict, index: int, count: int, font: ImageFont.FreeTypeFont):
    layer = overlay_layer(scene["overlay"], font) if scene.get("overlay") else None
    background = load_background(Path(scene["imagem"])) if "imagem" in scene else None
    still = None if background else Image.new("RGB", (WIDTH, HEIGHT), scene["cor"])
    for i in range(count):
        if background:
            frame = background.resize(
                (WIDTH, HEIGHT), Image.Resampling.BILINEAR, box=zoom_box(i / max(count - 1, 1), index))
        else:
            frame = still.copy()
        if layer:
            frame.paste(layer, mask=layer)
        yield frame.tobytes()


def render(scenes: list[dict], output: Path) -> None:
    font = load_font()
    # Os quadros vao direto para o ffmpeg: nada em disco e so um quadro por vez na memoria.
    ffmpeg = subprocess.Popen(
        ["ffmpeg", "-y", "-loglevel", "error",
         "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{WIDTH}x{HEIGHT}", "-r", str(FPS), "-i", "-",
         "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p",
         "-movflags", "+faststart", str(output)],
        stdin=subprocess.PIPE,
    )
    try:
        elapsed_ms = written = 0
        for index, scene in enumerate(scenes):
            # Arredonda sobre o tempo acumulado: o erro nao cresce a cada cena.
            elapsed_ms += scene["duracaoMs"]
            end = round(elapsed_ms * FPS / 1000)
            for frame in scene_frames(scene, index, end - written, font):
                ffmpeg.stdin.write(frame)
            written = end
        ffmpeg.stdin.close()
    except BrokenPipeError:
        pass  # o ffmpeg encerrou antes; o codigo de saida abaixo explica
    except BaseException:
        ffmpeg.kill()
        ffmpeg.wait()
        raise
    if ffmpeg.wait() != 0:
        raise RuntimeError(f"ffmpeg terminou com codigo {ffmpeg.returncode}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Renderiza um plano de cenas em MP4 vertical")
    parser.add_argument("--plan", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    try:
        render(json.loads(args.plan.read_text(encoding="utf-8"))["cenas"], args.output)
    except InvalidImage as e:
        print(f"Imagem invalida: {e}", file=sys.stderr)
        return EXIT_INVALID_IMAGE
    return 0


if __name__ == "__main__":
    sys.exit(main())
