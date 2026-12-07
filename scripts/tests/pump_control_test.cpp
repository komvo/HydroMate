#include "../../embedded/HydroMateTelemetry/pump_control.h"
#include <cassert>
#include <iostream>

int main() {
  using namespace hydromate;
  PumpController continuous({5000, 0, 0});
  assert(!continuous.update(0, true));        // Reset never starts the pump immediately.
  assert(!continuous.update(4999, true));
  assert(continuous.update(5000, true));      // Starts after confirmed water.
  assert(continuous.update(900000, true));    // offMs=0: continuous recirculation.
  assert(!continuous.update(900001, false));  // Low level stops it at once.
  assert(continuous.state() == PumpState::BLOCKED_LOW_LEVEL);
  assert(!continuous.update(900002, true));   // Water back: restart delay again.
  assert(!continuous.update(905001, true));
  assert(continuous.update(905002, true));

  PumpController cyclic({1000, 3000, 2000});
  cyclic.update(0, true);
  assert(cyclic.update(1000, true));
  assert(!cyclic.update(4000, true));          // ON 3 s elapsed.
  assert(cyclic.state() == PumpState::CYCLE_OFF);
  assert(!cyclic.update(5999, true));
  assert(cyclic.update(6000, true));           // OFF 2 s elapsed.
  assert(!cyclic.update(6500, false));         // Low level overrides the cycle.

  PumpController wrap({5000, 0, 0});           // millis() overflow keeps unsigned arithmetic valid.
  wrap.update(0xFFFFF000UL, true);
  assert(!wrap.update(0xFFFFFFFFUL, true));
  assert(wrap.update(0x00000F00UL, true));
  // Remote pause (D83): stops at once, never forces ON, low level still wins, restart delay after.
  PumpController paused({5000, 0, 0});
  paused.update(0, true);
  assert(paused.update(5000, true));
  paused.pause(6000, 10000);
  assert(!paused.update(6000, true) && paused.state() == PumpState::PAUSED);
  assert(!paused.update(7000, false) && paused.state() == PumpState::BLOCKED_LOW_LEVEL);
  assert(!paused.update(8000, true) && paused.state() == PumpState::PAUSED);
  assert(!paused.update(16000, true) && paused.state() == PumpState::WAITING_RESTART); // pause over
  assert(!paused.update(20999, true));
  assert(paused.update(21000, true));
  paused.pause(22000, 60000); paused.update(22000, true);
  paused.resume();
  assert(!paused.update(22020, true) && paused.state() == PumpState::WAITING_RESTART);
  PumpController dry({5000, 0, 0});
  dry.pause(0, 1000); dry.resume();
  assert(!dry.update(100, false)); // resume without water never runs the pump
  std::cout << "Pump start delay, low-level block, cycle and millis overflow passed\n";
}
