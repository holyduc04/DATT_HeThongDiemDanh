"""Tao manifest co nhan tu CelebA-Spoof chinh thuc.

CelebA-Spoof root can co dang:
    <root>/CelebA_Spoof/Data/<split>/...
    <root>/CelebA_Spoof/metas/intra_test/items_<split>.json

Vi du:
    python testbench/prepare_celeba_spoof_manifest.py \
      --dataset-root D:/datasets/CelebA_Spoof \
      --split train --max-per-class 1000 \
      --output data/celeba_spoof_subset.csv
"""

from __future__ import annotations

import argparse
import csv
import json
import random
from pathlib import Path


def find_paths(root: Path) -> tuple[Path, Path]:
    candidates = [
        (root / "CelebA_Spoof" / "Data", root / "CelebA_Spoof" / "metas" / "intra_test"),
        (root / "Data", root / "metas" / "intra_test"),
        (root / "CelebA_Spoof" / "Data", root / "metas" / "intra_test"),
    ]
    for data_root, meta_root in candidates:
        if data_root.is_dir() and meta_root.is_dir():
            return data_root, meta_root
    raise FileNotFoundError("Khong tim thay Data/ va metas/intra_test/ trong CelebA-Spoof root")


def main() -> int:
    parser = argparse.ArgumentParser(description="Tao manifest CelebA-Spoof co nhan live/spoof")
    parser.add_argument("--dataset-root", required=True)
    parser.add_argument("--split", choices=["train", "test"], default="train")
    parser.add_argument("--max-per-class", type=int, default=1000)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--output", default="data/celeba_spoof_subset.csv")
    args = parser.parse_args()

    data_root, meta_root = find_paths(Path(args.dataset_root).resolve())
    metadata_path = meta_root / f"items_{args.split}.json"
    if not metadata_path.is_file():
        raise FileNotFoundError(f"Khong tim thay metadata: {metadata_path}")

    items = json.loads(metadata_path.read_text(encoding="utf-8"))
    if not isinstance(items, dict):
        raise ValueError("Metadata CelebA-Spoof phai la object index -> item")

    grouped = {0: [], 1: []}
    for item in items.values():
        labels = item.get("labels")
        relative_path = item.get("path")
        if not isinstance(labels, list) or len(labels) < 44 or not relative_path:
            continue
        spoof_type = int(labels[40])
        live_spoof = int(labels[43])
        if spoof_type == 0 and live_spoof != 0:
            continue
        if spoof_type > 0 and live_spoof != 1:
            continue
        label = live_spoof
        absolute_path = data_root / relative_path
        if absolute_path.is_file():
            grouped[label].append({
                "path": str(absolute_path),
                "label": label,
                "spoof_type": spoof_type,
                "split": args.split,
            })

    rng = random.Random(args.seed)
    for label in grouped:
        rng.shuffle(grouped[label])
        grouped[label] = grouped[label][: args.max_per_class]

    rows = grouped[0] + grouped[1]
    if not grouped[0] or not grouped[1]:
        raise ValueError(f"Khong tao duoc ca 2 class: live={len(grouped[0])}, spoof={len(grouped[1])}")

    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=["path", "label", "spoof_type", "split"])
        writer.writeheader()
        writer.writerows(rows)
    print(f"Wrote {len(rows)} rows: live={len(grouped[0])}, spoof={len(grouped[1])} -> {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
