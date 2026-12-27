import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from PIL import Image

import render_job


class RenderJobTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = Path(tmp.name)

    def run_job(self, scenes):
        plan, output = self.dir / "plan.json", self.dir / "out.mp4"
        plan.write_text(json.dumps({"cenas": scenes}), encoding="utf-8")
        result = subprocess.run(
            [sys.executable, render_job.__file__, "--plan", plan, "--output", output],
            capture_output=True, text=True, timeout=60)
        return result, output

    def pixel(self, video, second):
        raw = subprocess.run(
            ["ffmpeg", "-loglevel", "error", "-ss", str(second), "-i", video, "-frames:v", "1",
             "-vf", "crop=2:2:360:1100", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
            check=True, capture_output=True).stdout
        return raw[:3]

    def test_renders_all_scenes_in_order(self):
        Image.new("RGB", (900, 500), (200, 30, 30)).save(self.dir / "a.jpg")
        Image.new("RGBA", (300, 900), (30, 30, 200, 255)).save(self.dir / "b.png")
        result, output = self.run_job([
            {"duracaoMs": 510, "overlay": "Ação: 100% 'ok' \\ [x]; {b}", "imagem": str(self.dir / "a.jpg")},
            {"duracaoMs": 510, "overlay": None, "cor": "#1EC83C"},
            {"duracaoMs": 510, "overlay": "x" * 80, "imagem": str(self.dir / "b.png")},
        ])
        self.assertEqual(0, result.returncode, result.stderr)

        info = json.loads(subprocess.run(
            ["ffprobe", "-v", "error", "-count_frames", "-show_streams", "-of", "json", output],
            check=True, capture_output=True).stdout)["streams"]
        self.assertEqual(1, len(info))
        self.assertEqual((720, 1280, "h264", "yuv420p", "46"), tuple(
            info[0][k] for k in ("width", "height", "codec_name", "pix_fmt", "nb_read_frames")))
        for second, channel in ((0.2, 0), (0.75, 1), (1.3, 2)):
            pixel = self.pixel(output, second)
            self.assertEqual(channel, pixel.index(max(pixel)), f"{second}s: {tuple(pixel)}")

    def test_rejects_unreadable_and_huge_images(self):
        (self.dir / "falsa.jpg").write_text("nao sou imagem")
        Image.new("1", (8000, 5001)).save(self.dir / "enorme.png")
        Image.new("RGB", (10, 10)).save(self.dir / "gif.png", format="GIF")
        for name in ("falsa.jpg", "enorme.png", "gif.png", "ausente.png"):
            with self.subTest(name):
                result, _ = self.run_job(
                    [{"duracaoMs": 500, "overlay": None, "imagem": str(self.dir / name)}])
                self.assertEqual(render_job.EXIT_INVALID_IMAGE, result.returncode, result.stderr)

    def test_wrapped_text_fits_the_frame(self):
        font = render_job.load_font()
        limit = render_job.WIDTH - 2 * render_job.TEXT_MARGIN
        for text in ("W" * 80, "Raiz forte + copa produtiva", "a " * 40):
            lines = render_job.wrap(text, font, limit)
            self.assertEqual(text.replace(" ", ""), "".join(lines).replace(" ", ""))
            self.assertTrue(all(font.getlength(line) <= limit for line in lines))


if __name__ == "__main__":
    unittest.main()
