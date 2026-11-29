import argparse
import json
from pathlib import Path
import torch
import torch.nn as nn


class TinyTextToLatentNet(nn.Module):
    def __init__(self, embed_dim: int = 64, hidden_dim: int = 128, latent_dim: int = 64):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(embed_dim, hidden_dim),
            nn.SiLU(),
            nn.Linear(hidden_dim, hidden_dim),
            nn.SiLU(),
            nn.Linear(hidden_dim, latent_dim),
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


def text_to_embedding(prompt: str, dim: int = 64) -> torch.Tensor:
    vec = torch.zeros(dim, dtype=torch.float32)
    tokens = prompt.lower().strip().split() or ["default"]
    for i, tok in enumerate(tokens):
        h = abs(hash(tok)) % dim
        vec[h] += 1.0 + (i % 3) * 0.1
    norm = torch.linalg.norm(vec)
    return vec / norm if norm > 0 else vec


def load_prompts(manifest_path: Path) -> list[str]:
    if not manifest_path.exists():
        return [
            "camera lenta sobre montanhas ao amanhecer",
            "onda do mar quebrando em camera lenta",
            "luz neon refletida no asfalto molhado a noite",
            "nuvens passando rapido sobre cidade",
        ]
    prompts: list[str] = []
    with manifest_path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            item = json.loads(line)
            if "prompt" in item and item["prompt"]:
                prompts.append(str(item["prompt"]))
    return prompts or ["cena abstrata em movimento suave"]


def main() -> None:
    parser = argparse.ArgumentParser(description="Treina modelo base de Text-to-Video")
    parser.add_argument("--manifest", type=Path, default=Path("data/dataset.jsonl"))
    parser.add_argument("--output-dir", type=Path, default=Path("outputs/checkpoints"))
    parser.add_argument("--epochs", type=int, default=5)
    parser.add_argument("--lr", type=float, default=1e-3)
    args = parser.parse_args()

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    args.output_dir.mkdir(parents=True, exist_ok=True)

    prompts = load_prompts(args.manifest)
    x_batch = torch.stack([text_to_embedding(p) for p in prompts]).to(device)
    # Alvo latente determinístico para validação de pipeline e convergência
    target_batch = torch.tanh(x_batch * 1.5)

    model = TinyTextToLatentNet().to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=args.lr)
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
        print(f"[TRAIN] epoch={epoch}/{args.epochs} loss={last_loss:.6f}")

    checkpoint_file = args.output_dir / "video_model_latest.pt"
    torch.save(
        {
            "model_state_dict": model.state_dict(),
            "loss": last_loss,
            "samples": len(prompts),
        },
        checkpoint_file,
    )
    print(f"[TRAIN] Checkpoint salvo em: {checkpoint_file.resolve()}")


if __name__ == "__main__":
    main()
