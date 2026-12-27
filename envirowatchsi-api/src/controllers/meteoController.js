const Meteo = require("../models/Meteo");
const { broadcastEvent } = require("../websocket/websocketServer");
const { getCache, setCache, clearCache, createCacheKey } = require("../utils/cache");

const { buildFilterQuery } = require("../utils/filterUtils");

exports.getAllMeteo = async (req, res) => {
  try {
    const cacheKey = createCacheKey("meteo:all", req.query);
    const cached = getCache(cacheKey);

    if (cached) {
      return res.json(cached);
    }

    const query = buildFilterQuery(req.query);
    if (!req.query.startDate && !req.query.endDate) {
      const sevenDaysAgo = new Date();
      sevenDaysAgo.setDate(sevenDaysAgo.getDate() - 7);

      query.measuredAt = { $gte: sevenDaysAgo };
    }

    const records = await Meteo.find(query).sort({ measuredAt: -1 });

    setCache(cacheKey, records);
    res.json(records);
  } catch (err) {
    res.status(500).json({ message: "Failed to get meteo records", error: err.message });
  }
};

const writes = require("../utils/measurementWrites").measurementWrites(Meteo, {
  cache: "meteo",
  fields: ["temperature","humidity","windSpeed","windDirection","precipitation"],
  required: ["stationName","temperature","humidity"],
  numberFields: ["temperature","humidity","windSpeed","precipitation"],
  textFields: ["windDirection"],
  createdEvent: "METEO_CREATED",
  updatedEvent: "METEO_UPDATED",
});

exports.createMeteo = writes.create;
exports.updateMeteo = writes.update;
exports.getNearbyMeteo = async (req, res) => {
  try {
    const lat = Number(req.query.lat);
    const lng = Number(req.query.lng);
    const radius = Number(req.query.radius) || 10000;

    if (isNaN(lat) || lat < -90 || lat > 90) {
      return res.status(400).json({ message: "Valid lat query parameter is required" });
    }

    if (isNaN(lng) || lng < -180 || lng > 180) {
      return res.status(400).json({ message: "Valid lng query parameter is required" });
    }

    const cacheKey = createCacheKey("meteo:near", req.query);
    const cached = getCache(cacheKey);

    if (cached) {
      return res.json(cached);
    }

    const records = await Meteo.find({
      location: {
        $near: {
          $geometry: {
            type: "Point",
            coordinates: [lng, lat],
          },
          $maxDistance: radius,
        },
      },
    });

    setCache(cacheKey, records);
    res.json(records);
  } catch (err) {
    res.status(500).json({
      message: "Failed to find nearby meteo records",
      error: err.message,
    });
  }
};
exports.deleteMeteo = async (req, res) => {
  try {
    const record = await Meteo.findByIdAndDelete(req.params.id);

    if (!record) {
      return res.status(404).json({ message: "Meteo record not found" });
    }

    clearCache("meteo:");

    broadcastEvent({
      type: "METEO_DELETED",
      data: record,
    });

    res.json({ message: "Meteo record deleted" });
  } catch (err) {
    res.status(500).json({
      message: "Failed to delete meteo record",
      error: err.message,
    });
  }
};
