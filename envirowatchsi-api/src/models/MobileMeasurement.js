const mongoose = require("mongoose");

const mobileMeasurementSchema = new mongoose.Schema({
  _id: String,
  topic: { type: String, required: true },
  measuredAt: { type: Date, required: true },
  latitude: { type: Number, required: true },
  longitude: { type: Number, required: true },
  simulated: { type: Boolean, required: true },
  value: Number,
  image: { type: Buffer, select: false },
}, { timestamps: { createdAt: true, updatedAt: false } });

mobileMeasurementSchema.index({ createdAt: -1 });

module.exports = mongoose.model("MobileMeasurement", mobileMeasurementSchema);
