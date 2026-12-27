const AirQuality = require("../models/AirQuality");
const { broadcastEvent } = require("../websocket/websocketServer");
const { getCache, setCache, clearCache, createCacheKey } = require("../utils/cache");

const { buildFilterQuery } = require("../utils/filterUtils");

exports.getAllAirQuality = async (req, res) => {
  try {
    const cacheKey = createCacheKey("air-quality:all", req.query);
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

    const records = await AirQuality.find(query).sort({ measuredAt: -1 });

    setCache(cacheKey, records);
    res.json(records);
  } catch (err) {
    res.status(500).json({
      message: "Failed to get air quality records",
      error: err.message,
    });
  }
};

const writes = require("../utils/measurementWrites").measurementWrites(AirQuality, {
  cache: "air-quality",
  fields: ["pm10","pm2_5","o3","co","so2","airQualityIndex"],
  required: ["stationName","airQualityIndex"],
  numberFields: ["pm10","pm2_5","o3","co","so2","airQualityIndex"],
  textFields: [],
  createdEvent: "AIR_QUALITY_CREATED",
  updatedEvent: "AIR_QUALITY_UPDATED",
});

exports.createAirQuality = writes.create;
exports.updateAirQuality = writes.update;
exports.getNearbyAirQuality = async (req, res) => {
  try {
    const lat = Number(req.query.lat);
    const lng = Number(req.query.lng);
    const radius = Number(req.query.radius) || 10000;

    if (isNaN(lat) || lat < -90 || lat > 90) {
      return res.status(400).json({
        message: "Valid lat query parameter is required",
      });
    }

    if (isNaN(lng) || lng < -180 || lng > 180) {
      return res.status(400).json({
        message: "Valid lng query parameter is required",
      });
    }

    const cacheKey = createCacheKey("air-quality:near", req.query);
    const cached = getCache(cacheKey);

    if (cached) {
      return res.json(cached);
    }

    const records = await AirQuality.find({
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
      message: "Failed to find nearby air quality records",
      error: err.message,
    });
  }
};

exports.deleteAirQuality = async (req, res) => {
  try {
    const record = await AirQuality.findByIdAndDelete(req.params.id);

    if (!record) {
      return res.status(404).json({
        message: "Air quality record not found",
      });
    }

    clearCache("air-quality:");

    broadcastEvent({
      type: "AIR_QUALITY_DELETED",
      data: record,
    });

    res.json({
      message: "Air quality record deleted",
    });
  } catch (err) {
    res.status(500).json({
      message: "Failed to delete air quality record",
      error: err.message,
    });
  }
};
