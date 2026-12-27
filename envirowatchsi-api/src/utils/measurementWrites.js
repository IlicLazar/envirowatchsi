const { broadcastEvent } = require("../websocket/websocketServer");
const { clearCache } = require("./cache");

const has = (object, key) => Object.prototype.hasOwnProperty.call(object, key);

function numeric(value) {
  if (typeof value !== "number" && (typeof value !== "string" || !value.trim())) return NaN;
  return Number(value);
}

// Only accept measurement fields. Coordinates and their GeoJSON representation stay in sync.
function prepareMeasurement(body, config, creating) {
  if (!body || typeof body !== "object" || Array.isArray(body)) throw new Error("A JSON object is required");
  if (config.cache === "air-quality" && has(body, "aqi")) {
    const { aqi, ...rest } = body;
    body = { ...rest, airQualityIndex: rest.airQualityIndex ?? aqi };
  }
  const data = {};
  const allowed = new Set(["stationName", "measuredAt", "latitude", "longitude", ...config.fields]);
  for (const key of Object.keys(body)) {
    if (!allowed.has(key)) throw new Error(`Unknown field: ${key}`);
  }

  for (const key of ["stationName", ...config.textFields]) {
    if (!has(body, key) && !(creating && config.required.includes(key))) continue;
    if (body[key] === null && !config.required.includes(key)) { data[key] = null; continue; }
    if (typeof body[key] !== "string" || !body[key].trim()) throw new Error(`${key} must be a nonempty string`);
    data[key] = body[key].trim();
  }
  if (data.stationName) data.stationId = data.stationName.toLowerCase().replace(/\s+/g, "_");

  for (const key of config.numberFields) {
    if (!has(body, key) && !(creating && config.required.includes(key))) continue;
    if (body[key] === null && !config.required.includes(key)) { data[key] = null; continue; }
    const value = numeric(body[key]);
    if (!Number.isFinite(value)) throw new Error(`${key} must be a finite number`);
    data[key] = value;
  }
  for (const key of config.required) {
    if (creating && !has(data, key)) throw new Error(`${key} is required`);
  }

  if (has(body, "measuredAt")) {
    const value = body.measuredAt;
    if (typeof value !== "string" || !/^\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d(?:\.\d+)?)?(?:Z|[+-]\d\d:\d\d)$/.test(value)
      || !Number.isFinite(Date.parse(value))) throw new Error("measuredAt must be an ISO 8601 timestamp with a time zone");
    data.measuredAt = new Date(value);
  }

  if (has(body, "latitude") || has(body, "longitude")) {
    if (!has(body, "latitude") || !has(body, "longitude")) throw new Error("latitude and longitude must be supplied together");
    if (body.latitude === null && body.longitude === null) {
      data.latitude = null;
      data.longitude = null;
      data.location = null;
    } else {
      const latitude = numeric(body.latitude), longitude = numeric(body.longitude);
      if (!Number.isFinite(latitude) || Math.abs(latitude) > 90) throw new Error("latitude must be between -90 and 90");
      if (!Number.isFinite(longitude) || Math.abs(longitude) > 180) throw new Error("longitude must be between -180 and 180");
      data.latitude = latitude;
      data.longitude = longitude;
      data.location = { type: "Point", coordinates: [longitude, latitude] };
    }
  }
  if (!creating && Object.keys(data).length === 0) throw new Error("At least one measurement field is required");
  return data;
}

function measurementWrites(Model, config) {
  async function write(req, res, creating) {
    let data;
    try {
      data = prepareMeasurement(req.body, config, creating);
    } catch (error) {
      return res.status(400).json({ message: error.message });
    }
    if (!creating && !Model.base.isValidObjectId(req.params.id)) {
      return res.status(400).json({ message: "Invalid measurement id" });
    }
    try {
      const record = creating ? await Model.create(data) : await Model.findByIdAndUpdate(
        req.params.id, { $set: data }, { new: true, runValidators: true }
      );
      if (!record) return res.status(404).json({ message: "Measurement not found" });
      clearCache(`${config.cache}:`);
      broadcastEvent({ type: creating ? config.createdEvent : config.updatedEvent, data: record });
      return res.status(creating ? 201 : 200).json(record);
    } catch (error) {
      if (error.name === "ValidationError" || error.name === "CastError") {
        return res.status(400).json({ message: error.message });
      }
      return res.status(500).json({ message: "Failed to save measurement" });
    }
  }
  return {
    create: (req, res) => write(req, res, true),
    update: (req, res) => write(req, res, false),
  };
}

module.exports = { measurementWrites };
