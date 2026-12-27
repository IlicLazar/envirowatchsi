const Hydro = require("../models/Hydro");
const { broadcastEvent } = require("../websocket/websocketServer");
const { getCache, setCache, clearCache, createCacheKey } = require("../utils/cache");

const { buildFilterQuery } = require("../utils/filterUtils");

exports.getAllHydro = async (req, res) => {
  try {
    const cacheKey = createCacheKey("hydro:all", req.query);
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

    const records = await Hydro.find(query).sort({ measuredAt: -1 });

    setCache(cacheKey, records);

    res.json(records);
  } catch (err) {
    res.status(500).json({
      message: "Failed to get hydro records",
      error: err.message,
    });
  }
};

const writes = require("../utils/measurementWrites").measurementWrites(Hydro, {
  cache: "hydro",
  fields: ["riverName","waterLevel","waterFlow"],
  required: ["stationName","riverName"],
  numberFields: ["waterLevel","waterFlow"],
  textFields: ["riverName"],
  createdEvent: "HYDRO_CREATED",
  updatedEvent: "HYDRO_UPDATED",
});

exports.createHydro = writes.create;
exports.updateHydro = writes.update;
exports.getNearbyHydro = async (req, res) => {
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

    const cacheKey = createCacheKey("hydro:near", req.query);
    const cached = getCache(cacheKey);

    if (cached) {
      return res.json(cached);
    }

    const records = await Hydro.find({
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
      message: "Failed to find nearby hydro records",
      error: err.message,
    });
  }
};

exports.deleteHydro = async (req, res) => {
  try {
    const record = await Hydro.findByIdAndDelete(req.params.id);

    if (!record) {
      return res.status(404).json({
        message: "Hydro record not found",
      });
    }

    clearCache("hydro:");

    broadcastEvent({
      type: "HYDRO_DELETED",
      data: record,
    });

    res.json({
      message: "Hydro record deleted",
    });
  } catch (err) {
    res.status(500).json({
      message: "Failed to delete hydro record",
      error: err.message,
    });
  }
};
