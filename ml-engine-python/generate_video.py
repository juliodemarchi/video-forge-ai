import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import torch
from train_video_model import TinyTextToLatentNet, text_to_embedding


def select_city_palette(prompt_low: str, latent_shift: float) -> dict[str, tuple[int, int, int]]:
    if any(k in prompt_low for k in ["neon", "noite", "madrugada", "chuva", "molhado"]):
        return {
            "sky_top": (12, 16, 36),
            "sky_bot": (48, 28, 76),
            "sidewalk": (54, 56, 66),
            "road": (22, 24, 32),
            "win_on": (255, 190, 95),
            "win_off": (38, 46, 72),
            "accent": (90, 225, 255),
        }
    if any(k in prompt_low for k in ["entardecer", "pôr do sol", "por do sol", "tarde", "dourado", "avenida"]):
        return {
            "sky_top": (28, 34, 68),
            "sky_bot": (215, 115, 72),
            "sidewalk": (82, 76, 78),
            "road": (38, 38, 46),
            "win_on": (255, 218, 120),
            "win_off": (58, 62, 86),
            "accent": (255, 155, 85),
        }

    hue_shift = int((np.tanh(latent_shift * 0.4) + 1.0) * 18)
    return {
        "sky_top": (24 + hue_shift, 40 + hue_shift, 78),
        "sky_bot": (88 + hue_shift, 118 + hue_shift, 152),
        "sidewalk": (80, 84, 92),
        "road": (36, 39, 46),
        "win_on": (248, 210, 115),
        "win_off": (54, 66, 90),
        "accent": (220, 195, 95),
    }


def draw_city_walk_frame(
    idx: int,
    num_frames: int,
    width: int,
    height: int,
    latent: np.ndarray,
    prompt_low: str,
) -> Image.Image:
    t = idx / max(num_frames - 1, 1)
    latent_shift = float(latent[0]) * 3.0
    motion_factor = float(np.clip(latent[1], 0.0, 1.0))
    speed = 0.65 + motion_factor * 1.15
    walk_cycle = t * 4.0 * np.pi * speed

    palette = select_city_palette(prompt_low, latent_shift)
    horizon_y = int(height * 0.67)

    yy = np.arange(height, dtype=np.float32)[:, None, None]
    ny = np.clip(yy / max(horizon_y, 1), 0.0, 1.0)
    top_c = np.array(palette["sky_top"], dtype=np.float32)[None, None, :]
    bot_c = np.array(palette["sky_bot"], dtype=np.float32)[None, None, :]
    sky_col = (1.0 - ny) * top_c + ny * bot_c
    sky_col[:, :, 0] += float(np.sin(latent_shift + t * np.pi) * 6.0)
    sky_col[:, :, 2] += float(np.cos(latent_shift + t * np.pi) * 6.0)
    sky_rgb = np.repeat(np.clip(sky_col, 0, 255).astype(np.uint8), width, axis=1)

    img = Image.fromarray(sky_rgb, mode="RGB")
    draw = ImageDraw.Draw(img)

    far_scroll = int((t * width * 0.16 * speed + abs(latent_shift) * 14) % width)
    far_w = max(36, width // 6)
    for b_idx in range(-2, (width // far_w) + 4):
        bx = b_idx * far_w - (far_scroll % far_w)
        seed_val = abs(b_idx * 3 + int(abs(latent[2] * 10))) % 6
        bh = int(height * (0.26 + 0.055 * seed_val))
        top_y = horizon_y - bh
        base_tone = 34 + seed_val * 5
        draw.rectangle(
            [bx, top_y, bx + far_w - 6, horizon_y],
            fill=(base_tone, base_tone + 6, base_tone + 16),
        )

    near_scroll = int((t * width * 0.36 * speed + latent_shift * 22) % width)
    building_w = max(32, width // 8)
    for b_idx in range(-2, (width // building_w) + 4):
        bx = b_idx * building_w - (near_scroll % building_w)
        seed_val = abs(b_idx + int(abs(latent_shift * 10))) % 7
        bh = int(height * (0.22 + 0.05 * seed_val))
        top_y = horizon_y - bh
        shade = 22 + seed_val * 6
        draw.rectangle(
            [bx, top_y, bx + building_w - 4, horizon_y],
            fill=(shade, shade + 6, shade + 14),
            outline=(18, 20, 28),
        )

        win_cols = max(2, (building_w - 12) // 8)
        win_rows = max(2, (bh - 14) // 11)
        for r in range(win_rows):
            for c in range(win_cols):
                wx = bx + 6 + c * 8
                wy = top_y + 6 + r * 11
                if wy + 5 < horizon_y - 4:
                    lit = ((b_idx * 13 + r * 7 + c * 3 + (idx // 6)) % 5 == 0)
                    win_color = palette["win_on"] if lit else palette["win_off"]
                    draw.rectangle([wx, wy, wx + 4, wy + 5], fill=win_color)

    sidewalk_h = max(8, int(height * 0.08))
    draw.rectangle([0, horizon_y, width, horizon_y + sidewalk_h], fill=palette["sidewalk"])
    draw.line([(0, horizon_y), (width, horizon_y)], fill=(120, 125, 138), width=1)
    draw.rectangle([0, horizon_y + sidewalk_h, width, height], fill=palette["road"])

    stripe_w = max(18, width // 12)
    stripe_gap = stripe_w * 2
    road_y = horizon_y + sidewalk_h + max(8, int(height * 0.10))
    stripe_h = max(3, height // 75)
    offset = int(t * stripe_gap * 3.0 * speed) % stripe_gap
    for sx in range(-stripe_gap, width + stripe_gap, stripe_gap):
        x0 = sx - offset
        draw.rectangle([x0, road_y, x0 + stripe_w, road_y + stripe_h], fill=palette["accent"])

    bob = int(abs(np.sin(walk_cycle)) * max(3, height // 46))
    cx = int(width * (0.34 + 0.16 * t))
    base_y = int(horizon_y + sidewalk_h * 0.72) - bob

    head_r = max(5, min(width, height) // 26)
    torso_h = max(14, height // 11)
    leg_len = max(14, height // 10)
    arm_len = max(11, height // 13)

    head_y = base_y - leg_len - torso_h - head_r
    shoulder_y = head_y + head_r + 2
    hip_y = shoulder_y + torso_h

    shadow_rx = max(10, head_r * 2)
    shadow_ry = max(2, head_r // 3)
    shadow_y = int(horizon_y + sidewalk_h * 0.78)
    draw.ellipse(
        [cx - shadow_rx, shadow_y - shadow_ry, cx + shadow_rx, shadow_y + shadow_ry],
        fill=(20, 22, 28),
    )

    stride = int(np.sin(walk_cycle) * max(5, width // 34))
    left_foot_x = cx + stride
    right_foot_x = cx - stride

    draw.line([(cx, hip_y), (left_foot_x, base_y)], fill=(28, 42, 72), width=max(3, width // 88))
    draw.line([(cx, hip_y), (right_foot_x, base_y)], fill=(46, 68, 112), width=max(3, width // 88))
    draw.line([(cx, shoulder_y), (cx, hip_y)], fill=(224, 92, 52), width=max(5, width // 52))

    swing = int(np.cos(walk_cycle) * max(4, width // 40))
    draw.line([(cx, shoulder_y + 2), (cx - swing, shoulder_y + arm_len)], fill=(235, 145, 105), width=max(2, width // 105))
    draw.line([(cx, shoulder_y + 2), (cx + swing, shoulder_y + arm_len)], fill=(246, 186, 146), width=max(2, width // 105))

    draw.ellipse(
        [cx - head_r, head_y - head_r, cx + head_r, head_y + head_r],
        fill=(242, 198, 162),
        outline=(24, 24, 30),
        width=1,
    )

    glow = img.filter(ImageFilter.GaussianBlur(radius=0.8))
    return Image.blend(img, glow, alpha=0.14)


def draw_abstract_frame(
    idx: int,
    num_frames: int,
    width: int,
    height: int,
    latent: np.ndarray,
) -> Image.Image:
    t = idx / max(num_frames - 1, 1)
    phase = t * 2.0 * np.pi

    yy, xx = np.mgrid[0:height, 0:width].astype(np.float32)
    nx = xx / max(width - 1, 1)
    ny = yy / max(height - 1, 1)

    c1 = float(latent[0]) * 3.0
    c2 = float(latent[1]) * 3.0
    c3 = float(latent[2]) * 3.0
    freq_x = 1.2 + float(np.clip(abs(latent[3]), 0.0, 2.0))
    freq_y = 1.2 + float(np.clip(abs(latent[4]), 0.0, 2.0))

    wave_main = np.sin(2.0 * np.pi * (nx * freq_x + ny * 0.6 + t * 0.7) + c1)
    wave_cross = np.cos(2.0 * np.pi * (ny * freq_y - nx * 0.5 - t * 0.5) + c2 + phase * 0.2)
    ripple = np.sin(np.sqrt((nx - 0.5) ** 2 + (ny - 0.5) ** 2) * 14.0 - t * 6.0 + c3)

    r = 0.5 + 0.35 * wave_main + 0.15 * ripple
    g = 0.5 + 0.35 * wave_cross + 0.15 * np.sin(phase * 0.5 + c2)
    b = 0.5 + 0.35 * np.cos(2.0 * np.pi * ((nx + ny) * 0.8 + t * 0.4) + c3) + 0.15 * wave_main

    rgb = np.stack([r, g, b], axis=-1)
    frame_u8 = np.clip(rgb * 255.0, 0, 255).astype(np.uint8)
    return Image.fromarray(frame_u8, mode="RGB")


def synthesize_frames(
    prompt: str,
    checkpoint_path: Path,
    frames_dir: Path,
    num_frames: int = 36,
    width: int = 480,
    height: int = 270,
) -> None:
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    model = TinyTextToLatentNet().to(device)
    if checkpoint_path.exists():
        state = torch.load(checkpoint_path, map_location=device)
        if isinstance(state, dict) and "model_state_dict" in state:
            model.load_state_dict(state["model_state_dict"])
    model.eval()

    emb = text_to_embedding(prompt).unsqueeze(0).to(device)
    with torch.no_grad():
        latent = model(emb).squeeze(0).cpu().numpy()

    prompt_low = prompt.lower()
    is_city_walk = any(
        k in prompt_low for k in ["rapaz", "cidade", "andando", "caminhando", "rua", "avenida", "walk", "city"]
    )

    for idx in range(num_frames):
        if is_city_walk:
            frame = draw_city_walk_frame(
                idx=idx,
                num_frames=num_frames,
                width=width,
                height=height,
                latent=latent,
                prompt_low=prompt_low,
            )
        else:
            frame = draw_abstract_frame(
                idx=idx,
                num_frames=num_frames,
                width=width,
                height=height,
                latent=latent,
            )
        frame.save(frames_dir / f"frame_{idx:04d}.png")


def encode_mp4(frames_dir: Path, output_mp4: Path, fps: int = 12, crf: int = 20) -> None:
    if shutil.which("ffmpeg") is None:
        raise RuntimeError("ffmpeg nao encontrado no PATH.")

    output_mp4.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        "ffmpeg",
        "-y",
        "-framerate",
        str(fps),
        "-i",
        str(frames_dir / "frame_%04d.png"),
        "-c:v",
        "libx264",
        "-crf",
        str(crf),
        "-pix_fmt",
        "yuv420p",
        "-movflags",
        "+faststart",
        str(output_mp4),
    ]
    subprocess.run(cmd, check=True)


def _ensure_parent(p):
    Path(p).parent.mkdir(parents=True, exist_ok=True)

def main() -> None:
    parser = argparse.ArgumentParser(description="Gera video .mp4 a partir de prompt")
    parser.add_argument("--prompt", required=True, type=str)
    parser.add_argument("--checkpoint", type=Path, default=Path("outputs/checkpoints/video_model_latest.pt"))
    parser.add_argument("--output", type=Path, default=Path("outputs/videos/output.mp4"))
    parser.add_argument("--frames", type=int, default=36)
    parser.add_argument("--fps", type=int, default=12)
    parser.add_argument("--width", type=int, default=480)
    parser.add_argument("--height", type=int, default=270)
    parser.add_argument("--crf", type=int, default=20)
    args = parser.parse_args()

    with tempfile.TemporaryDirectory() as tmp:
        frames_dir = Path(tmp)
        synthesize_frames(
            prompt=args.prompt,
            checkpoint_path=args.checkpoint,
            frames_dir=frames_dir,
            num_frames=args.frames,
            width=args.width,
            height=args.height,
        )
        encode_mp4(frames_dir=frames_dir, output_mp4=args.output, fps=args.fps, crf=args.crf)

    print(f"[GEN] Video gerado com sucesso em: {args.output.resolve()}")


if __name__ == "__main__":
    main()
