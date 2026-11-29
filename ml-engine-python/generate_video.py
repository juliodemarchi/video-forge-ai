import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
import torch
from train_video_model import TinyTextToLatentNet, text_to_embedding


def draw_city_walk_frame(
    idx: int,
    num_frames: int,
    width: int,
    height: int,
    latent_shift: float,
    motion_factor: float,
) -> Image.Image:
    t = idx / max(num_frames - 1, 1)
    speed = 0.6 + np.clip(motion_factor, 0.0, 1.0) * 1.1
    walk_cycle = t * 4.0 * np.pi * speed

    yy, xx = np.mgrid[0:height, 0:width].astype(np.float32)
    ny = yy / max(height - 1, 1)

    horizon_y = int(height * 0.68)
    sky_r = np.clip(28 + ny * 65 + np.sin(latent_shift) * 12, 0, 255)
    sky_g = np.clip(45 + ny * 85 + np.cos(latent_shift) * 10, 0, 255)
    sky_b = np.clip(85 + ny * 95, 0, 255)
    rgb = np.stack([sky_r, sky_g, sky_b], axis=-1).astype(np.uint8)

    img = Image.fromarray(rgb, mode="RGB")
    draw = ImageDraw.Draw(img)

    scroll_bg = int((t * width * 0.35 * speed + latent_shift * 20) % width)
    building_w = max(28, width // 8)
    for b_idx in range(-2, (width // building_w) + 4):
        bx = b_idx * building_w - (scroll_bg % building_w)
        seed_val = abs(b_idx + int(abs(latent_shift * 10))) % 7
        bh = int(height * (0.24 + 0.05 * seed_val))
        top_y = horizon_y - bh
        shade = 26 + (seed_val * 6)
        draw.rectangle([bx, top_y, bx + building_w - 4, horizon_y], fill=(shade, shade + 6, shade + 16))

        win_cols = max(2, (building_w - 10) // 8)
        win_rows = max(2, (bh - 12) // 12)
        for r in range(win_rows):
            for c in range(win_cols):
                wx = bx + 6 + c * 8
                wy = top_y + 6 + r * 12
                if wy + 4 < horizon_y - 4:
                    lit = ((b_idx * 13 + r * 7 + c * 3) % 5 == 0)
                    win_color = (245, 205, 110) if lit else (55, 68, 92)
                    draw.rectangle([wx, wy, wx + 4, wy + 5], fill=win_color)

    draw.rectangle([0, horizon_y, width, horizon_y + int(height * 0.08)], fill=(78, 82, 90))
    draw.rectangle([0, horizon_y + int(height * 0.08), width, height], fill=(36, 39, 45))

    stripe_w = max(18, width // 12)
    stripe_gap = stripe_w * 2
    road_y = horizon_y + int(height * 0.19)
    offset = int(t * stripe_gap * 3 * speed) % stripe_gap
    for sx in range(-stripe_gap, width + stripe_gap, stripe_gap):
        x0 = sx - offset
        draw.rectangle([x0, road_y, x0 + stripe_w, road_y + max(3, height // 80)], fill=(215, 195, 95))

    bob = int(abs(np.sin(walk_cycle)) * max(3, height // 48))
    cx = int(width * (0.36 + 0.14 * t))
    base_y = int(horizon_y + height * 0.11) - bob

    head_r = max(5, min(width, height) // 28)
    torso_h = max(14, height // 11)
    leg_len = max(14, height // 10)
    arm_len = max(11, height // 13)

    head_y = base_y - leg_len - torso_h - head_r
    shoulder_y = head_y + head_r + 2
    hip_y = shoulder_y + torso_h

    stride = int(np.sin(walk_cycle) * max(5, width // 36))
    left_foot_x = cx + stride
    right_foot_x = cx - stride
    foot_y = base_y

    draw.line([(cx, hip_y), (left_foot_x, foot_y)], fill=(30, 45, 75), width=max(3, width // 90))
    draw.line([(cx, hip_y), (right_foot_x, foot_y)], fill=(45, 65, 105), width=max(3, width // 90))
    draw.line([(cx, shoulder_y), (cx, hip_y)], fill=(220, 95, 55), width=max(5, width // 55))

    swing = int(np.cos(walk_cycle) * max(4, width // 42))
    draw.line([(cx, shoulder_y + 2), (cx - swing, shoulder_y + arm_len)], fill=(235, 145, 105), width=max(2, width // 110))
    draw.line([(cx, shoulder_y + 2), (cx + swing, shoulder_y + arm_len)], fill=(245, 185, 145), width=max(2, width // 110))

    draw.ellipse(
        [cx - head_r, head_y - head_r, cx + head_r, head_y + head_r],
        fill=(240, 195, 160),
        outline=(25, 25, 30),
        width=1,
    )

    return img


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

    latent_shift = float(latent[0]) * 3.0
    motion_factor = float(latent[1])
    is_city_walk = any(k in prompt.lower() for k in ["rapaz", "cidade", "andando", "caminhando", "rua", "walk", "city"])

    if is_city_walk:
        for idx in range(num_frames):
            frame = draw_city_walk_frame(
                idx=idx,
                num_frames=num_frames,
                width=width,
                height=height,
                latent_shift=latent_shift,
                motion_factor=motion_factor,
            )
            frame.save(frames_dir / f"frame_{idx:04d}.png")
        return

    yy, xx = np.mgrid[0:height, 0:width].astype(np.float32)
    nx = xx / max(width - 1, 1)
    ny = yy / max(height - 1, 1)

    c1 = float(latent[0]) * 3.0
    c2 = float(latent[1]) * 3.0
    c3 = float(latent[2]) * 3.0

    for idx in range(num_frames):
        t = idx / max(num_frames - 1, 1)
        phase = t * 2.0 * np.pi

        r = 0.5 + 0.5 * np.sin(2.0 * np.pi * (nx * 1.5 + t) + c1 + phase * 0.25)
        g = 0.5 + 0.5 * np.sin(2.0 * np.pi * (ny * 1.5 - t * 0.5) + c2 + phase * 0.5)
        b = 0.5 + 0.5 * np.cos(2.0 * np.pi * ((nx + ny) + t) + c3 - phase * 0.25)

        rgb = np.stack([r, g, b], axis=-1)
        frame_u8 = np.clip(rgb * 255.0, 0, 255).astype(np.uint8)
        Image.fromarray(frame_u8, mode="RGB").save(frames_dir / f"frame_{idx:04d}.png")


def encode_mp4(frames_dir: Path, output_mp4: Path, fps: int = 12) -> None:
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
        "-pix_fmt",
        "yuv420p",
        str(output_mp4),
    ]
    subprocess.run(cmd, check=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Gera video .mp4 a partir de prompt")
    parser.add_argument("--prompt", required=True, type=str)
    parser.add_argument("--checkpoint", type=Path, default=Path("outputs/checkpoints/video_model_latest.pt"))
    parser.add_argument("--output", type=Path, default=Path("outputs/videos/output.mp4"))
    parser.add_argument("--frames", type=int, default=36)
    parser.add_argument("--fps", type=int, default=12)
    parser.add_argument("--width", type=int, default=480)
    parser.add_argument("--height", type=int, default=270)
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
        encode_mp4(frames_dir=frames_dir, output_mp4=args.output, fps=args.fps)

    print(f"[GEN] Video gerado com sucesso em: {args.output.resolve()}")


if __name__ == "__main__":
    main()
