import argparse
import json
from pathlib import Path
import torch
import torch.nn as nn


EMBED_DIM = 64
LATENT_DIM = 64


class TinyTextToLatentNet(nn.Module):
    def __init__(self, embed_dim: int = EMBED_DIM, hidden_dim: int = 128, latent_dim: int = LATENT_DIM):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(embed_dim, hidden_dim),
            nn.LayerNorm(hidden_dim),
            nn.SiLU(),
            nn.Linear(hidden_dim, hidden_dim),
            nn.SiLU(),
            nn.Linear(hidden_dim, latent_dim),
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


def text_to_embedding(prompt: str, dim: int = EMBED_DIM) -> torch.Tensor:
    vec = torch.zeros(dim, dtype=torch.float32)
    cleaned = " ".join(prompt.lower().strip().split()) or "default"

    words = cleaned.split()
    for i, tok in enumerate(words):
        idx = abs(hash(f"w:{tok}")) % dim
        vec[idx] += 1.0 + (i % 3) * 0.1

    compact = cleaned.replace(" ", "_")
    if len(compact) >= 3:
        for i in range(len(compact) - 2):
            gram = compact[i : i + 3]
            g_idx = abs(hash(f"g:{gram}")) % dim
            vec[g_idx] += 0.35

    norm = torch.linalg.norm(vec)
    return vec / norm if norm > 0 else vec


def build_target_latent(item: dict, emb: torch.Tensor) -> torch.Tensor:
    motion = float(item.get("motion", 0.5))
    scene = str(item.get("scene", ""))

    target = torch.tanh(emb * 1.4)
    target[0] = torch.clamp(torch.tensor((motion - 0.5) * 2.0), -1.0, 1.0)
    target[1] = torch.clamp(torch.tensor(motion), 0.0, 1.0)

    if scene == "city_walk":
        target[2] = 0.65
    elif scene == "abstract_wave":
        target[2] = -0.65

    return target


def load_samples(manifest_path: Path) -> list[dict]:
    if not manifest_path.exists():
        default_prompts = [
            "um rapaz andando pela cidade",
            "câmera lenta sobre montanhas ao amanhecer",
            "onda do mar quebrando em câmera lenta",
            "luz neon refletida no asfalto molhado à noite",
        ]
        return [{"prompt": p, "motion": 0.5, "scene": "default"} for p in default_prompts]

    samples: list[dict] = []
    with manifest_path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            item = json.loads(line)
            if item.get("prompt"):
                samples.append(item)

    return samples or [{"prompt": "cena abstrata em movimento suave", "motion": 0.5, "scene": "default"}]


def main() -> None:
    parser = argparse.ArgumentParser(description="Treina modelo base de Text-to-Video")
    parser.add_argument("--manifest", type=Path, default=Path("data/dataset.jsonl"))
    parser.add_argument("--output-dir", type=Path, default=Path("outputs/checkpoints"))
    parser.add_argument("--epochs", type=int, default=20)
    parser.add_argument("--lr", type=float, default=1e-3)
    args = parser.parse_args()

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    args.output_dir.mkdir(parents=True, exist_ok=True)

    samples = load_samples(args.manifest)
    x_batch = torch.stack([text_to_embedding(str(s["prompt"])) for s in samples]).to(device)
    target_batch = torch.stack([build_target_latent(s, x_batch[i].cpu()) for i, s in enumerate(samples)]).to(device)

    model = TinyTextToLatentNet().to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=1e-4)
    criterion = nn.MSELoss()

    model.train()
    last_loss = 0.0
    for epoch in range(1, args.epochs + 1):
        optimizer.zero_grad()
        pred = model(x_batch)
        loss = criterion(pred, target_batch)
        loss.backward()
        optimizer.step()
        last_loss = float(loss.item())
        if epoch == 1 or epoch == args.epochs or epoch % 5 == 0:
            print(f"[TRAIN] epoch={epoch}/{args.epochs} loss={last_loss:.6f}")

    checkpoint_file = args.output_dir / "video_model_latest.pt"
    torch.save(
        {
            "model_state_dict": model.state_dict(),
            "loss": last_loss,
            "epochs": args.epochs,
            "samples": len(samples),
        },
        checkpoint_file,
    )
    print(f"[TRAIN] Checkpoint salvo em: {checkpoint_file.resolve()} (samples={len(samples)}, loss={last_loss:.6f})")


if __name__ == "__main__":
    main()
