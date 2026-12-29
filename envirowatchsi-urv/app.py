import json
import math
import os
import re
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import URLError
from urllib.request import Request, urlopen

from flask import Flask, jsonify, request
from PIL import Image, ImageOps, UnidentifiedImageError
from werkzeug.exceptions import BadRequest, RequestEntityTooLarge

from cloud_classes import DEFAULT_MODEL_PATH, cloud_class

MAX_IMAGE_BYTES = 5 * 1024 * 1024
MAX_IMAGE_PIXELS = 20_000_000
TIMESTAMP = re.compile(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})")


def capture_metadata(form):
    timestamp = form.get("timestamp", "")
    if not TIMESTAMP.fullmatch(timestamp):
        raise ValueError("timestamp must be ISO 8601 with a time zone")
    try:
        captured_at = datetime.fromisoformat(timestamp).astimezone(timezone.utc)
    except (ValueError, OverflowError) as error:
        raise ValueError("timestamp must be a valid capture time") from error

    coordinates = {}
    for field, limit in (("latitude", 90), ("longitude", 180)):
        try:
            value = float(form.get(field, ""))
        except ValueError as error:
            raise ValueError(f"{field} must be a decimal coordinate") from error
        if not -limit <= value <= limit:
            raise ValueError(f"{field} must be between {-limit} and {limit}")
        coordinates[field] = value

    return {"timestamp": captured_at.isoformat().replace("+00:00", "Z"), **coordinates}


def save_analysis(result):
    """Send a successful analysis to the project backend and return its record ID."""
    backend_url = os.environ.get("ENVIROWATCHSI_API_URL", "http://127.0.0.1:3000").rstrip("/")
    request_to_backend = Request(
        f"{backend_url}/api/mobile/measurements/sky-analysis",
        data=json.dumps(result).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "application/json"},
        method="POST",
    )
    try:
        with urlopen(request_to_backend, timeout=5) as response:
            record = json.loads(response.read(16384))
        record_id = record["id"]
        if not isinstance(record_id, str) or not record_id:
            raise ValueError("Backend response has no record ID")
        return record_id
    except (URLError, OSError, ValueError, TypeError, KeyError) as error:
        raise RuntimeError("Could not save the sky analysis") from error


def create_app(predict_cloud_cover=None, store_analysis=None):
    """The predictor receives a decoded RGB image and returns cloud cover from 0 to 100."""
    app = Flask(__name__)
    if store_analysis is None:
        store_analysis = save_analysis
    app.config.update(
        MAX_CONTENT_LENGTH=MAX_IMAGE_BYTES + 64 * 1024,
        MAX_FORM_MEMORY_SIZE=128 * 1024,
        MAX_FORM_PARTS=8,
    )

    @app.get("/")
    def index():
        return app.send_static_file("index.html")

    @app.errorhandler(RequestEntityTooLarge)
    def too_large(_error):
        return jsonify(error="Upload is too large"), 413

    @app.errorhandler(BadRequest)
    def bad_request(_error):
        return jsonify(error="Invalid multipart request"), 400

    @app.post("/api/sky-analysis")
    def analyze():
        if request.mimetype != "multipart/form-data":
            return jsonify(error="Expected multipart/form-data"), 415

        upload = request.files.get("image")
        if not upload or not upload.filename:
            return jsonify(error="image is required"), 400
        try:
            metadata = capture_metadata(request.form)
        except ValueError as error:
            return jsonify(error=str(error)), 400

        upload.stream.seek(0, 2)
        if upload.stream.tell() > MAX_IMAGE_BYTES:
            return jsonify(error="Image exceeds 5 MiB"), 413
        upload.stream.seek(0)
        try:
            with Image.open(upload.stream, formats=["JPEG", "PNG"]) as source:
                if source.width * source.height > MAX_IMAGE_PIXELS:
                    return jsonify(error="Image exceeds 20 megapixels"), 413
                image = ImageOps.exif_transpose(source).convert("RGB")
        except Image.DecompressionBombError:
            return jsonify(error="Image exceeds the pixel limit"), 413
        except (UnidentifiedImageError, OSError, ValueError, SyntaxError):
            return jsonify(error="Expected a valid JPEG or PNG image"), 400

        result = {
            **metadata,
            "image": {"width": image.width, "height": image.height},
            "status": "model_pending",
            "cloud_percentage": None,
            "cloud_class": None,
        }
        if predict_cloud_cover is not None:
            try:
                percentage = float(predict_cloud_cover(image))
                if not math.isfinite(percentage) or not 0 <= percentage <= 100:
                    raise ValueError("Predictor returned an invalid cloud percentage")
            except Exception:
                app.logger.exception("Sky image analysis failed")
                return jsonify(error="Image analysis failed"), 500
            result.update(status="analyzed", cloud_percentage=percentage, cloud_class=cloud_class(percentage))
            try:
                result["measurement_id"] = store_analysis(result)
            except Exception:
                app.logger.exception("Could not save sky analysis")
                return jsonify(error="Could not save sky analysis to the backend"), 502
        return jsonify(result)

    return app


def create_configured_app():
    configured_path = os.environ.get("ENVIROWATCHSI_CLOUD_MODEL")
    weights = Path(configured_path) if configured_path is not None else DEFAULT_MODEL_PATH
    if configured_path is None and not weights.is_file():
        return create_app()

    from cloud_model import load_predictor

    return create_app(load_predictor(weights))


app = create_configured_app()
