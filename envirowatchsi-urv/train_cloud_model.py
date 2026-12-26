"""Train a reproducible pixel classifier on paired SWIMSEG photographs and masks."""

import argparse
import csv
import json
from pathlib import Path

import numpy as np
from PIL import Image

from cloud_classes import DEFAULT_MODEL_PATH, cloud_class
from cloud_model import IMAGE_SIZE, cloud_percentage, pixel_features

SEED = 46
PIXELS_PER_IMAGE = 512
EPOCHS = 24
BATCH_SIZE = 4096
LEARNING_RATE = 0.1


def read_split(manifest):
    split = {"train": [], "validation": [], "test": []}
    seen_ids, date_splits = set(), {}
    with manifest.open(newline="", encoding="utf-8-sig") as file:
        reader = csv.DictReader(file)
        if not {"id", "split", "date", "image", "mask"}.issubset(reader.fieldnames or []):
            raise ValueError("Expected the SCRUM-44 manifest with id, split, date, image and mask columns")
        for row in reader:
            name = row["split"]
            if name not in split or any(not row[key] for key in ("id", "date", "image", "mask")):
                raise ValueError(f"Invalid manifest row {reader.line_num}")
            if row["id"] in seen_ids:
                raise ValueError(f"Duplicate image ID: {row['id']}")
            if date_splits.setdefault(row["date"], name) != name:
                raise ValueError(f"Capture date occurs in multiple splits: {row['date']}")
            seen_ids.add(row["id"])
            split[name].append(row)
    if not all(split.values()):
        raise ValueError("Manifest must contain train, validation and test images")
    return split


def read_photo(dataset, row):
    with Image.open(dataset / row["image"]) as image:
        return image.convert("RGB")


def read_mask(dataset, row):
    with Image.open(dataset / row["mask"]) as image:
        mask = image.convert("L")
    if any(value not in (0, 1) for _, value in mask.getcolors(256)):
        raise ValueError(f"Expected a prepared 0/1 mask for {row['id']}")
    return mask


def train(dataset, train_rows, rng):
    samples, labels = [], []
    for row in train_rows:
        features = pixel_features(read_photo(dataset, row))
        mask = read_mask(dataset, row).resize(IMAGE_SIZE, Image.Resampling.NEAREST)
        indices = rng.choice(len(features), PIXELS_PER_IMAGE, replace=False)
        samples.append(features[indices])
        labels.append(np.asarray(mask).ravel()[indices] == 1)
    features = np.concatenate(samples)
    labels = np.concatenate(labels)
    mean = features.mean(axis=0)
    scale = np.maximum(features.std(axis=0), 1e-6)
    features = (features - mean) / scale
    weights = np.zeros(features.shape[1], dtype=np.float32)
    bias = 0.0
    for _ in range(EPOCHS):
        order = rng.permutation(len(labels))
        for start in range(0, len(labels), BATCH_SIZE):
            indices = order[start:start + BATCH_SIZE]
            batch = features[indices]
            logits = np.clip(batch @ weights + bias, -30, 30)
            residual = 1 / (1 + np.exp(-logits)) - labels[indices]
            weights -= LEARNING_RATE * (batch.T @ residual / len(batch) + 0.001 * weights)
            bias -= LEARNING_RATE * float(residual.mean())
    return mean, scale, weights, bias


def validate(dataset, rows, model):
    errors, correct = [], []
    for row in rows:
        predicted = cloud_percentage(read_photo(dataset, row), *model)
        expected = float(100 * np.mean(np.asarray(read_mask(dataset, row)) == 1))
        errors.append(abs(predicted - expected))
        correct.append(cloud_class(predicted) == cloud_class(expected))
    return {"cover_mae_pp": round(float(np.mean(errors)), 2),
            "class_accuracy_pct": round(float(100 * np.mean(correct)), 2)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path, help="Path to the prepared SCRUM-44 manifest.csv")
    parser.add_argument("--output", type=Path, default=DEFAULT_MODEL_PATH.parent)
    options = parser.parse_args()
    rng = np.random.default_rng(SEED)
    split = read_split(options.manifest)
    dataset = options.manifest.parent
    mean, scale, weights, bias = model = train(dataset, split["train"], rng)
    validation = validate(dataset, split["validation"], model)
    options.output.mkdir(parents=True, exist_ok=True)
    for name, data in (
        ("split.json", {name: [row["id"] for row in rows] for name, rows in split.items()}),
        ("cloud-model.json", {"mean": mean.tolist(), "scale": scale.tolist(),
                             "weights": weights.tolist(), "bias": bias}),
        ("validation.json", validation),
    ):
        (options.output / name).write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"split_sizes": {key: len(ids) for key, ids in split.items()},
                      "validation": validation}, indent=2))


if __name__ == "__main__":
    main()
