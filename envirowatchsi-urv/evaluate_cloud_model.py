"""Evaluate a frozen cloud model on held-out SWIMSEG and optional own photos."""

import argparse
import csv
import json
import math
import platform
import sys
import time
from hashlib import sha256
from pathlib import Path

from PIL import Image

from cloud_classes import cloud_class
from cloud_model import load_predictor
from train_cloud_model import read_split

CLASSES = ("clear", "slightly_cloudy", "partly_cloudy", "mostly_cloudy", "cloudy")


def model_digest(path):
    # Hash the model values independently of JSON whitespace and line endings.
    model = json.loads(path.read_text(encoding="utf-8"))
    canonical = json.dumps(model, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return sha256(canonical).hexdigest()


def read_swimseg(manifest, model):
    split = read_split(manifest)
    # The training script saves the IDs used to train the frozen model.
    recorded = json.loads((model.parent / "split.json").read_text(encoding="utf-8"))
    for name, rows in split.items():
        if sorted(recorded[name]) != sorted(row["id"] for row in rows):
            raise ValueError(f"Model and manifest have different {name} splits")
    cases = []
    for row in split["test"]:
        with Image.open(manifest.parent / row["mask"]) as mask:
            histogram = mask.convert("L").histogram()
        if sum(histogram[2:]) or not sum(histogram):
            raise ValueError(f"Expected a prepared 0/1 mask: {row['id']}")
        reference = 100 * histogram[1] / sum(histogram)
        cases.append((row["id"], manifest.parent / row["image"], reference))
    return cases


def read_own(manifest):
    cases, seen = [], set()
    with manifest.open(encoding="utf-8-sig", newline="") as file:
        reader = csv.DictReader(file)
        if not {"id", "image", "cloud_percentage"}.issubset(reader.fieldnames or []):
            raise ValueError("Own manifest requires id,image,cloud_percentage")
        for row in reader:
            reference = float(row["cloud_percentage"])
            if not row["id"] or row["id"] in seen or not math.isfinite(reference) or not 0 <= reference <= 100:
                raise ValueError(f"Invalid own manifest row {reader.line_num}")
            seen.add(row["id"])
            cases.append((row["id"], manifest.parent / row["image"], reference))
    if not cases:
        raise ValueError("Own manifest is empty")
    return cases


def evaluate(cases, predict):
    rows = []
    for identifier, path, reference in cases:
        started = time.perf_counter()
        with Image.open(path) as image:
            image.load()
            predicted = predict(image)
        elapsed = (time.perf_counter() - started) * 1000
        if not math.isfinite(predicted) or not 0 <= predicted <= 100:
            raise ValueError(f"Invalid prediction for {identifier}")
        rows.append({"id": identifier, "reference_pct": reference, "predicted_pct": predicted,
                     "reference_class": cloud_class(reference), "predicted_class": cloud_class(predicted),
                     "absolute_error_pp": abs(predicted - reference), "processing_ms": elapsed})
    if not rows:
        raise ValueError("No evaluation cases")
    count = len(rows)
    matrix = [[0] * len(CLASSES) for _ in CLASSES]
    for row in rows:
        matrix[CLASSES.index(row["reference_class"])][CLASSES.index(row["predicted_class"])] += 1
    metrics = {"count": count,
               "mae_pp": sum(r["absolute_error_pp"] for r in rows) / count,
               "accuracy_pct": 100 * sum(r["reference_class"] == r["predicted_class"] for r in rows) / count,
               "mean_processing_ms": sum(r["processing_ms"] for r in rows) / count,
               "confusion_matrix": matrix}
    return rows, metrics


def confusion_svg(matrix):
    width, height = 650, 430
    parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
             '<rect width="100%" height="100%" fill="white"/>',
             '<g font-family="Arial,sans-serif" font-size="13" fill="#173047">',
             '<text x="325" y="24" text-anchor="middle" font-size="18">Matrika zamenjav</text>',
             '<text x="390" y="50" text-anchor="middle">Napovedani razred</text>']
    labels = ("Jasno", "Malo", "Delno", "Pretežno", "Oblačno")
    maximum = max(1, max(max(row) for row in matrix))
    for i, label in enumerate(labels):
        parts.append(f'<text x="{205 + i * 86}" y="73" text-anchor="middle">{label}</text>')
        parts.append(f'<text x="150" y="{115 + i * 62}" text-anchor="end">{label}</text>')
        for j, value in enumerate(matrix[i]):
            shade = int(245 - 175 * value / maximum)
            x, y = 163 + j * 86, 82 + i * 62
            parts.append(f'<rect x="{x}" y="{y}" width="84" height="60" fill="rgb({shade},{min(255, shade+20)},245)"/>')
            parts.append(f'<text x="{x+42}" y="{y+35}" text-anchor="middle">{value}</text>')
    parts.extend(['<text x="18" y="250" transform="rotate(-90 18 250)" text-anchor="middle">Referenčni razred</text>',
                  '</g></svg>'])
    return "".join(parts)


def write_results(output, name, rows, metrics):
    with (output / f"{name}-cases.csv").open("w", encoding="utf-8", newline="") as file:
        writer = csv.DictWriter(file, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)
    (output / f"{name}-confusion.svg").write_text(confusion_svg(metrics["confusion_matrix"]), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--model", required=True, type=Path, help="Frozen cloud-model.json with sibling split.json")
    parser.add_argument("--own-manifest", type=Path, help="Separate manually labeled photos CSV")
    parser.add_argument("--output", required=True, type=Path, help="New output directory")
    args = parser.parse_args()
    if args.output.exists():
        parser.error("Output directory already exists; choose a new directory")
    try:
        datasets = {"swimseg-test": read_swimseg(args.manifest, args.model)}
        if args.own_manifest:
            datasets["own-test"] = read_own(args.own_manifest)
        predict = load_predictor(args.model)
        results, cases = {}, {}
        for name, dataset in datasets.items():
            cases[name], results[name] = evaluate(dataset, predict)
        report = {"model_sha256": model_digest(args.model),
                  "platform": platform.platform(), "processor": platform.processor(),
                  "python": sys.version.split()[0], "datasets": results}
        args.output.mkdir(parents=True)
        for name in cases:
            write_results(args.output, name, cases[name], results[name])
        (args.output / "metrics.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        lines = ["# SCRUM-48 – vrednotenje", "", "| Množica | N | MAE (o. t.) | Točnost (%) | Čas (ms) |",
                 "|---|---:|---:|---:|---:|"]
        for name, metric in results.items():
            lines.append(f"| {name} | {metric['count']} | {metric['mae_pp']:.2f} | {metric['accuracy_pct']:.2f} | {metric['mean_processing_ms']:.2f} |")
        lines += ["", "Čas vključuje branje in dekodiranje slike ter izračun napovedi. Ne vključuje omrežja.",
                  f"Model SHA-256 (kanonični JSON): `{report['model_sha256']}`.",
                  f"Sistem: {report['platform']}; procesor: {report['processor']}; Python {report['python']}.",
                  "", "Lastni posnetki niso vključeni." if not args.own_manifest else "Lastni posnetki so ovrednoteni ločeno."]
        for name, rows in cases.items():
            lines += ["", f"## {name}", "", f"![Matrika zamenjav]({name}-confusion.svg)", "",
                      "Največje absolutne napake", "", "| ID | Referenca (%) | Napoved (%) | Napaka (o. t.) |",
                      "|---|---:|---:|---:|"]
            for row in sorted(rows, key=lambda r: r["absolute_error_pp"], reverse=True)[:5]:
                lines.append(f"| {row['id']} | {row['reference_pct']:.2f} | {row['predicted_pct']:.2f} | {row['absolute_error_pp']:.2f} |")
        (args.output / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
        print(json.dumps(report, indent=2))
    except (OSError, ValueError, KeyError) as error:
        parser.exit(1, f"Evaluation failed: {error}\n")


if __name__ == "__main__":
    main()
