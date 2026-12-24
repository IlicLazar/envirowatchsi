"""Train a reproducible pixel classifier on paired SWIMSEG photographs and masks."""

import argparse
import csv
import json
from collections import defaultdict
from pathlib import Path

import numpy as np
from PIL import Image

from app import cloud_class
from cloud_model import IMAGE_SIZE, cloud_percentage, pixel_features

SEED = 46
PIXELS_PER_IMAGE = 512
EPOCHS = 24
BATCH_SIZE = 4096
LEARNING_RATE = 0.1


def split_dataset(dataset, rng):
    by_date = defaultdict(list)
    with (dataset / "metadata.csv").open(newline="", encoding="utf-8-sig") as metadata:
        for row in csv.DictReader(metadata):
            number = row["Number"].zfill(4)
            by_date[row["Date"]].append(number)
    dates = sorted(by_date)
    if len(dates) < 3:
        raise ValueError("Expected at least three capture dates")
    rng.shuffle(dates)
    counts = np.cumsum([len(by_date[date]) for date in dates])
    train_end = min(len(dates) - 2, int(np.searchsorted(counts, 0.8 * counts[-1])) + 1)
    validation_end = min(len(dates) - 1,
                         max(train_end + 1, int(np.searchsorted(counts, 0.9 * counts[-1])) + 1))
    date_groups = (dates[:train_end], dates[train_end:validation_end], dates[validation_end:])
    return {
        label: sorted(number for date in group for number in by_date[date])
        for label, group in zip(("train", "validation", "test"), date_groups, strict=True)
    }


def read_photo(dataset, number):
    with Image.open(dataset / "images" / f"{number}.png") as image:
        return image.convert("RGB")


def read_mask(dataset, number):
    with Image.open(dataset / "GTmaps" / f"{number}_GT.png") as image:
        return image.convert("L")


def train(dataset, train_ids, rng):
    samples, labels = [], []
    for number in train_ids:
        features = pixel_features(read_photo(dataset, number))
        mask = read_mask(dataset, number).resize(IMAGE_SIZE, Image.Resampling.NEAREST)
        indices = rng.choice(len(features), PIXELS_PER_IMAGE, replace=False)
        samples.append(features[indices])
        labels.append(np.asarray(mask).ravel()[indices] == 255)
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


def validate(dataset, numbers, model):
    errors, correct = [], []
    for number in numbers:
        predicted = cloud_percentage(read_photo(dataset, number), *model)
        expected = float(100 * np.mean(np.asarray(read_mask(dataset, number)) == 255))
        errors.append(abs(predicted - expected))
        correct.append(cloud_class(predicted) == cloud_class(expected))
    return {"cover_mae_pp": round(float(np.mean(errors)), 2),
            "class_accuracy_pct": round(float(100 * np.mean(correct)), 2)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("--output", type=Path, default=Path("artifacts"))
    options = parser.parse_args()
    rng = np.random.default_rng(SEED)
    split = split_dataset(options.dataset, rng)
    mean, scale, weights, bias = model = train(options.dataset, split["train"], rng)
    validation = validate(options.dataset, split["validation"], model)
    options.output.mkdir(parents=True, exist_ok=True)
    for name, data in (
        ("split.json", split),
        ("cloud-model.json", {"mean": mean.tolist(), "scale": scale.tolist(),
                             "weights": weights.tolist(), "bias": bias}),
        ("validation.json", validation),
    ):
        (options.output / name).write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"split_sizes": {key: len(ids) for key, ids in split.items()},
                      "validation": validation}, indent=2))


if __name__ == "__main__":
    main()
