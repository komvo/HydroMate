#include "../../embedded/HydroMateTelemetry/calibration.h"
#include <cassert>
#include <iostream>

int main() {
  using namespace hydromate;
  PhCalibration ph;
  // Points consistent with the earlier line pH = -5.579 V + 14.066.
  assert(phFromTwoPoints(1.2652f, 7.0f, 1.8029f, 4.0f, ph));
  assert(std::fabs(ph.slope + 5.579f) < 0.01f && std::fabs(ph.offset - 14.066f) < 0.01f);
  assert(std::fabs(phFromVolts(ph, 1.2652f) - 7.0f) < 0.005f);
  assert(!phFromTwoPoints(1.2f, 7.0f, 1.21f, 4.0f, ph));   // volts barely change: dead probe
  assert(!phFromTwoPoints(1.2f, 7.0f, 1.8f, 6.86f, ph));   // same buffer twice
  assert(!phFromTwoPoints(1.8f, 7.0f, 1.2f, 4.0f, ph));    // inverted sign: swapped buffers
  assert(!phFromTwoPoints(1.2f, 7.0f, 1.3f, 4.0f, ph));    // slope -30 pH/V: implausible
  assert(!phFromTwoPoints(NAN, 7.0f, 1.8f, 4.0f, ph));
  assert(!std::isfinite(phFromVolts(PhCalibration(), 1.2f))); // uncalibrated gives no value

  TdsCalibration tds;
  assert(tdsFactorFromReference(1300, 1413, tds) && std::fabs(tds.factor - 1.0869f) < 0.001f);
  assert(!tdsFactorFromReference(400, 1413, tds));  // factor 3.5: wrong solution or probe
  assert(!tdsFactorFromReference(20, 40, tds));     // probe in air / nearly pure water
  assert(!tdsFactorFromReference(NAN, 1413, tds));

  const long long day = 86400;
  assert(calibrationCurrent(1000, 1000 + 14 * day, 14 * day));
  assert(!calibrationCurrent(1000, 1001 + 14 * day, 14 * day)); // expired
  assert(!calibrationCurrent(0, 5000, 14 * day));               // never calibrated
  assert(!calibrationCurrent(5000, 0, 14 * day));               // clock not set
  assert(!calibrationCurrent(5000, 4000, 14 * day));            // calibrated "in the future"
  std::cout << "pH two-point, TDS factor and calibration expiry passed\n";
}
