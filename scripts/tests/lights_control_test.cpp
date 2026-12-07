#include "../../embedded/HydroMateTelemetry/lights_control.h"
#include <cassert>
#include <iostream>

int main() {
  using namespace hydromate;
  const int on = 6 * 60, off = 22 * 60, mx = -360;   // 06:00–22:00, UTC-6
  // 2026-11-28 12:00 UTC = 06:00 local; 03:59 UTC = 21:59 local of the day before.
  const long long noonUtc = 1795867200LL;
  assert(localMinute(noonUtc, mx) == 6 * 60);
  assert(localMinute(noonUtc - 1, mx) == 6 * 60 - 1);
  assert(localMinute(0, mx) == 18 * 60);              // offset never yields a negative minute
  assert(lightDecision(LightMode::AUTO, noonUtc, mx, on, off) == LightState::DAY);
  assert(lightDecision(LightMode::AUTO, noonUtc - 60, mx, on, off) == LightState::NIGHT);
  assert(lightDecision(LightMode::AUTO, noonUtc + 16 * 3600 - 60, mx, on, off) == LightState::DAY);   // 21:59
  assert(lightDecision(LightMode::AUTO, noonUtc + 16 * 3600, mx, on, off) == LightState::NIGHT);      // 22:00
  // No clock: AUTO stays off; forced modes still apply.
  assert(lightDecision(LightMode::AUTO, 0, mx, on, off) == LightState::NO_CLOCK);
  assert(!lightOn(LightState::NO_CLOCK));
  assert(lightOn(lightDecision(LightMode::FORCED_ON, 0, mx, on, off)));
  assert(!lightOn(lightDecision(LightMode::FORCED_OFF, noonUtc, mx, on, off)));
  // Photoperiod across midnight and the "never on" setting.
  assert(inPhotoperiod(23 * 60, 20 * 60, 4 * 60) && inPhotoperiod(60, 20 * 60, 4 * 60));
  assert(!inPhotoperiod(12 * 60, 20 * 60, 4 * 60));
  assert(!inPhotoperiod(12 * 60, 600, 600));
  std::cout << "Light photoperiod, midnight crossing, no-clock and forced modes passed\n";
}
