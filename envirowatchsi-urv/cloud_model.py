"""CPU baseline for cloud segmentation on images of visible sky."""

import json
from pathlib import Path

import numpy as np
from PIL import Image

IMAGE_SIZE = (256, 256)


def pixel_features(image):
    rgb = np.asarray(image.convert("RGB").resize(IMAGE_SIZE, Image.Resampling.BILINEAR),
                     dtype=np.float32) / 255
    red, green, blue = rgb.reshape(-1, 3).T
    brightness = (red + green + blue) / 3
    blue_red = (blue - red) / np.maximum(blue + red, 1 / 255)
    saturation = np.maximum.reduce([red, green, blue]) - np.minimum.reduce([red, green, blue])
    return np.column_stack((brightness, blue_red, saturation, brightness * blue_red,
                            brightness ** 2, blue_red ** 2, saturation ** 2))


def cloud_percentage(image, mean, scale, weights, bias):
    logits = ((pixel_features(image) - mean) / scale) @ weights + bias
    return float(100 * np.mean(logits >= 0))


def load_predictor(path):
    model = json.loads(Path(path).read_text(encoding="utf-8"))
    mean, scale, weights = (np.array(model[key], dtype=np.float32)
                            for key in ("mean", "scale", "weights"))
    bias = model["bias"]
    return lambda image: cloud_percentage(image, mean, scale, weights, bias)
