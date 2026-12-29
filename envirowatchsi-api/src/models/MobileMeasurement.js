const mongoose = require("mongoose");

const extremeEventSchema = new mongoose.Schema({
  topic: { type: String, required: true },
  threshold: { type: Number, required: true },
}, { _id: false });

const mobileMeasurementSchema = new mongoose.Schema({
  _id: String,
  topic: { type: String, required: true },
  measuredAt: { type: Date, required: true },
  latitude: { type: Number, required: true },
  longitude: { type: Number, required: true },
  simulated: { type: Boolean, required: true },
  value: Number,
  cloudClass: String,
  extremeEvent: extremeEventSchema,
  image: { type: Buffer, select: false },
}, { timestamps: { createdAt: true, updatedAt: false } });

mobileMeasurementSchema.index({ createdAt: -1 });

mobileMeasurementSchema.index({ createdAt: -1, _id: -1 }, {
  partialFilterExpression: { "extremeEvent.topic": { $exists: true } },
});

module.exports = mongoose.model("MobileMeasurement", mobileMeasurementSchema);
