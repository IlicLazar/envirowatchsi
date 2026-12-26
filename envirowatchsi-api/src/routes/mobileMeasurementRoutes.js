const { createHash } = require("node:crypto");
const express = require("express");
const multer = require("multer");
const MobileMeasurement = require("../models/MobileMeasurement");

const router = express.Router();
const EXTREME_CLOUD_COVER_THRESHOLD = 90;
const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 5 * 1024 * 1024, files: 1, fields: 6, fieldSize: 256 },
}).single("image");

function numberInRange(field, min, max) {
  if (typeof field !== "string" || !field.trim()) return undefined;
  const number = Number(field);
  return number >= min && number <= max ? number : undefined;
}

router.post("/", (req, res, next) => {
  if (!req.is("multipart/form-data")) {
    return res.status(415).json({ error: "Expected multipart/form-data" });
  }
  upload(req, res, (error) => {
    if (!error) return next();
    const status = error.code === "LIMIT_FILE_SIZE" ? 413 : 400;
    res.status(status).json({ error: status === 413 ? "Image exceeds 5 MiB" : "Invalid multipart upload" });
  });
}, async (req, res) => {
  const { topic, timestamp, latitude, longitude, simulated, value } = req.body;
  const lat = numberInRange(latitude, -90, 90);
  const lon = numberInRange(longitude, -180, 180);
  const measuredAt = new Date(typeof timestamp === "string" ? timestamp : NaN);
  if (typeof topic !== "string" || !/^[a-z0-9_-]+(?:\/[a-z0-9_-]+)+$/i.test(topic)
      || typeof timestamp !== "string"
      || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/.test(timestamp)
      || !Number.isFinite(measuredAt.getTime()) || lat === undefined || lon === undefined) {
    return res.status(400).json({ error: "Invalid topic, timestamp or coordinates" });
  }

  const measurement = { topic, measuredAt, latitude: lat, longitude: lon };
  if (simulated === "true" && !req.file) {
    const isCloudCover = topic === "weather/clouds";
    measurement.value = numberInRange(value, isCloudCover ? 0 : -Number.MAX_VALUE,
      isCloudCover ? 100 : Number.MAX_VALUE);
    if (measurement.value === undefined) {
      return res.status(400).json({ error: "Invalid simulated value" });
    }
    measurement.simulated = true;
  } else if (simulated === "false" && req.file && value === undefined) {
    const { buffer, mimetype } = req.file;
    if (mimetype !== "image/jpeg" || buffer.length < 5
        || !buffer.subarray(0, 3).equals(Buffer.from([0xff, 0xd8, 0xff]))
        || !buffer.subarray(-2).equals(Buffer.from([0xff, 0xd9]))) {
      return res.status(400).json({ error: "Expected a JPEG image" });
    }
    measurement.simulated = false;
  } else {
    return res.status(400).json({ error: "Expected either a simulated value or a camera image" });
  }

  const digest = createHash("sha256").update(JSON.stringify(measurement));
  if (req.file) digest.update(req.file.buffer);
  const id = digest.digest("hex");
  const extremeEvent = topic === "weather/clouds" && measurement.value >= EXTREME_CLOUD_COVER_THRESHOLD
    ? { topic: "weather/event/extreme-cloud-cover", threshold: EXTREME_CLOUD_COVER_THRESHOLD }
    : undefined;
  try {
    const result = await MobileMeasurement.updateOne({ _id: id }, {
      $setOnInsert: {
        ...measurement,
        ...(req.file && { image: req.file.buffer }),
        ...(extremeEvent && { extremeEvent }),
      },
    }, { upsert: true });
    res.status(result.upsertedCount ? 201 : 200).json({ id });
  } catch (error) {
    if (error.code === 11000 && error.keyPattern?._id) {
      return res.status(200).json({ id });
    }
    console.error("Could not save mobile measurement", error.message);
    res.status(500).json({ error: "Could not save mobile measurement" });
  }
});

router.get("/events", async (req, res) => {
  try {
    const rows = await MobileMeasurement.find({ "extremeEvent.topic": { $exists: true } })
      .sort({ createdAt: -1, _id: -1 }).limit(200).lean();
    res.json(rows.map((row) => ({
      measurementId: row._id,
      topic: row.extremeEvent.topic,
      measurementTopic: row.topic,
      timestamp: row.measuredAt,
      latitude: row.latitude,
      longitude: row.longitude,
      simulated: row.simulated,
      cloudPercentage: row.value,
      threshold: row.extremeEvent.threshold,
    })));
  } catch (error) {
    console.error("Could not load extreme events", error.message);
    res.status(500).json({ error: "Could not load extreme events" });
  }
});

router.get("/", async (req, res) => {
  try {
    const rows = await MobileMeasurement.find()
      .sort({ createdAt: -1, _id: -1 }).limit(200).lean();
    res.json(rows.map((row) => ({
      stationId: row._id,
      stationName: `${row.simulated ? "Android (simulacija)" : "Android"} · ${row.topic}`,
      latitude: row.latitude,
      longitude: row.longitude,
      measuredAt: row.measuredAt,
      topic: row.topic,
      simulated: row.simulated,
      value: row.value,
    })));
  } catch (error) {
    console.error("Could not load mobile measurements", error.message);
    res.status(500).json({ error: "Could not load mobile measurements" });
  }
});

module.exports = router;
