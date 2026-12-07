#pragma once
// pH two-point and TDS one-point calibration. Pure functions, tested on a PC
// (scripts/tests/calibration_test.cpp). Procedure and evidence: docs/CALIBRACION.md.
#include <cmath>

namespace hydromate {
struct PhCalibration {
  float slope = NAN, offset = NAN; // pH = slope * volts + offset
  long long at = 0;                // UTC seconds of the calibration; 0 = never calibrated
};

struct TdsCalibration {
  float factor = NAN;              // multiplies the SEN0244 formula
  long long at = 0;
};

// The ADS1115 reads the probe board amplifier. Its sign and gain are fixed by the board, so a
// slope outside this range means a wrong buffer, a dead probe or a disconnected cable.
const float PH_SLOPE_MIN = -12.0f, PH_SLOPE_MAX = -2.5f;
const float TDS_FACTOR_MIN = 0.5f, TDS_FACTOR_MAX = 2.0f;

inline bool phFromTwoPoints(float volts1, float ph1, float volts2, float ph2, PhCalibration& out) {
  if (!std::isfinite(volts1) || !std::isfinite(volts2) || !std::isfinite(ph1) || !std::isfinite(ph2)) return false;
  if (std::fabs(ph1 - ph2) < 1.5f || std::fabs(volts1 - volts2) < 0.05f) return false;
  float slope = (ph2 - ph1) / (volts2 - volts1);
  if (slope < PH_SLOPE_MIN || slope > PH_SLOPE_MAX) return false;
  out.slope = slope;
  out.offset = ph1 - slope * volts1;
  return true;
}

inline float phFromVolts(const PhCalibration& cal, float volts) {
  if (!std::isfinite(volts) || !std::isfinite(cal.slope) || !std::isfinite(cal.offset)) return NAN;
  return cal.slope * volts + cal.offset;
}

// measuredPpm is the reading with factor 1.0 at the solution temperature (already compensated).
inline bool tdsFactorFromReference(float measuredPpm, float referencePpm, TdsCalibration& out) {
  if (!std::isfinite(measuredPpm) || !std::isfinite(referencePpm) || measuredPpm <= 50 || referencePpm <= 50) return false;
  float factor = referencePpm / measuredPpm;
  if (factor < TDS_FACTOR_MIN || factor > TDS_FACTOR_MAX) return false;
  out.factor = factor;
  return true;
}

// Calibration is current only with a set clock, not in the future and younger than maxAgeS.
inline bool calibrationCurrent(long long at, long long now, long long maxAgeS) {
  return at > 0 && now > 0 && now >= at && now - at <= maxAgeS;
}
} // namespace hydromate
