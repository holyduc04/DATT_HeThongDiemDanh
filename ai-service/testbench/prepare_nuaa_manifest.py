"""Tao manifest nhan live/spoof tu NUAA Imposter Database.

NUAA face-crop sau khi giai nen thuong co hai nhanh Client va Imposter.
Script suy ra nhan tu ten thu muc; neu khong suy ra duoc se bao loi.
"""

from __future__ import annotations

import argparse
import csv
from pathlib import Path


LIVE_MARKERS = {"client", "clients", "real", "genuine", "live"}
SPOOF_MARKERS = {"imposter", "impostor", "fake", "spoof", "attack"}
IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".pgm"}


def infer_label(path: Path) -> int:
    parts = {part.lower() for part in path.parts}
    has_live = bool(parts & LIVE_MARKERS)
    has_spoof = bool(parts & SPOOF_MARKERS)
    if has_live and not has_spoof:
        return 1
    if has_spoof and not has_live:
        return 0
    raise ValueError(f"Khong suy ra nhan tu path: {path}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Tao manifest NUAA: 0=spoof, 1=live")
    parser.add_argument("--dataset-root", required=True)
    parser.add_argument("--output", default="data/nuaa_manifest.csv")
    parser.add_argument("--max-per-class", type=int, default=0)
    args = parser.parse_args()

    root = Path(args.dataset_root).resolve()
    if not root.is_dir():
        print(f"ERROR: khong tim thay thu muc: {root}")
        return 2

    grouped = {0: [], 1: []}
    for path in sorted(root.rglob("*")):
        if not path.is_file() or path.suffix.lower() not in IMAGE_EXTENSIONS:
            continue
        try:
            label = infer_label(path.relative_to(root))
        except ValueError:
            continue
        grouped[label].append({"path": str(path), "label": label, "source": "NUAA"})

    if args.max_per_class > 0:
        for label in grouped:
            grouped[label] = grouped[label][: args.max_per_class]
    if not grouped[0] or not grouped[1]:
        print(f"ERROR: can ca 2 class; spoof={len(grouped[0])}, live={len(grouped[1])}")
        print("Kiem tra ten thu muc Client/Imposter sau khi giai nen NUAA.")
        return 2

    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=["path", "label", "source"])
        writer.writeheader()
        writer.writerows(grouped[0] + grouped[1])
    print(f"Wrote {len(grouped[0]) + len(grouped[1])} rows: spoof={len(grouped[0])}, live={len(grouped[1])}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
