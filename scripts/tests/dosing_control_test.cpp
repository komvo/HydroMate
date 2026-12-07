#include "../../embedded/HydroMateTelemetry/dosing_control.h"
#include <cassert>
#include <iostream>

using namespace hydromate;

struct FakeJournal : DoseJournal {
  int inProgress = DOSE_NONE; bool pendingB = false; long day = -1;
  unsigned char pulses[DOSE_CHANNELS] = {0, 0, 0, 0};
  bool fail = false; int writes = 0;
  bool markInProgress(int channel) override { ++writes; if (fail) return false; inProgress = channel; return true; }
  bool clearInProgress() override { ++writes; if (fail) return false; inProgress = DOSE_NONE; return true; }
  bool savePendingB(bool p) override { ++writes; if (fail) return false; pendingB = p; return true; }
  bool saveDaily(long d, const unsigned char* p) override {
    ++writes; if (fail) return false;
    day = d; for (int i = 0; i < DOSE_CHANNELS; ++i) pulses[i] = p[i];
    return true;
  }
};

DoseConfig config() {
  DoseConfig c;
  c.phTarget = 6.0f; c.phBand = 0.3f; c.tdsTarget = 700; c.tdsBand = 100;
  c.pulseMs[DOSE_A] = c.pulseMs[DOSE_B] = 1500; c.pulseMs[DOSE_PH_UP] = c.pulseMs[DOSE_PH_DOWN] = 500;
  c.maxOpenMs = 5000; c.servoMoveMs = 400; c.abGapMs = 60000; c.mixMs = 600000;
  c.pumpPrimeMs = 60000; c.reversalLockMs = 3600000; c.maxReadingAgeMs = 5000;
  c.maxPulsesPerDay[DOSE_A] = c.maxPulsesPerDay[DOSE_B] = 8;
  c.maxPulsesPerDay[DOSE_PH_UP] = c.maxPulsesPerDay[DOSE_PH_DOWN] = 2;
  c.noResponseLimit = 3; c.phMinEffect = 0.05f; c.tdsMinEffect = 10;
  return c;
}

const long long EPOCH = 1793000000LL; // a day in November 2026

DoseInputs ready(unsigned long now, float ph, float tds) {
  DoseInputs in;
  in.now = now; in.epoch = EPOCH + now / 1000; in.water = true; in.pumpRunning = true; in.pumpRunningMs = 120000;
  in.phValid = in.tdsValid = true; in.ph = ph; in.tds = tds; in.readingAgeMs = 500;
  in.phCalibrated = in.tdsCalibrated = true;
  return in;
}

// Runs the controller from `from` to `to` in 20 ms safety-task steps; returns how long `channel` was open.
unsigned long run(DosingController& d, DoseInputs in, unsigned long from, unsigned long to, int channel) {
  unsigned long open = 0;
  for (unsigned long t = from; t < to; t += 20) {
    in.now = t; in.epoch = EPOCH + t / 1000;
    int valve = d.update(in);
    assert(valve == DOSE_NONE || valve == d.channel()); // never more than one valve
    if (valve == channel) open += 20;
  }
  return open;
}

int main() {
  // Boot: nothing open, auto disabled by default, blocked until enabled.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr);
    assert(d.update(ready(0, 7.0f, 400)) == DOSE_NONE);
    assert(d.block() == DoseBlock::AUTO_DISABLED);
  }
  // Each interlock blocks a new dose, in priority order.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    DoseInputs in = ready(0, 7.0f, 700);
    in.water = false; d.update(in); assert(d.block() == DoseBlock::LOW_LEVEL);
    in = ready(0, 7.0f, 700); in.pumpRunning = false; d.update(in); assert(d.block() == DoseBlock::PUMP_NOT_RUNNING);
    in = ready(0, 7.0f, 700); in.pumpRunningMs = 59999; d.update(in); assert(d.block() == DoseBlock::PUMP_NOT_RUNNING);
    in = ready(0, 7.0f, 700); in.epoch = 0; d.update(in); assert(d.block() == DoseBlock::CLOCK_UNSET);
    in = ready(0, 7.0f, 700); in.phValid = false; d.update(in); assert(d.block() == DoseBlock::SENSOR_INVALID);
    in = ready(0, 7.0f, 700); in.readingAgeMs = 5001; d.update(in); assert(d.block() == DoseBlock::SENSOR_STALE);
    in = ready(0, 7.0f, 700); in.phCalibrated = false; d.update(in); assert(d.block() == DoseBlock::PH_NOT_CALIBRATED);
    in = ready(0, 7.0f, 700); in.tdsCalibrated = false; d.update(in); assert(d.block() == DoseBlock::TDS_NOT_CALIBRATED);
    assert(j.writes == 1); // only the first daily save; nothing was opened
    assert(d.update(ready(0, 6.1f, 700)) == DOSE_NONE && d.block() == DoseBlock::IN_RANGE);
  }
  // pH Down: journal written before opening, exact open time, closed and cleared, then mixing.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    DoseInputs in = ready(0, 6.8f, 700);
    assert(d.update(in) == DOSE_PH_DOWN);
    assert(j.inProgress == DOSE_PH_DOWN && j.pulses[DOSE_PH_DOWN] == 1);
    unsigned long open = run(d, in, 20, 2000, DOSE_PH_DOWN);
    // 20 ms already open at t=0, servo travel 400 ms + 500 ms dose.
    assert(open + 20 >= 900 && open + 20 <= 940);
    assert(d.phase() == DosePhase::MIXING && j.inProgress == DOSE_NONE);
    // pH effect: 6.8 -> 6.2 after mixing counts as a response and is back in range.
    assert(run(d, ready(0, 6.2f, 700), 2000, 602100, DOSE_PH_DOWN) == 0 && d.block() == DoseBlock::IN_RANGE);
    assert(d.fault() == DoseFault::NONE);
    // pH Up is locked out for an hour after pH Down (no fighting/overshoot loop).
    DoseInputs low = ready(602200, 5.5f, 700);
    assert(d.update(low) == DOSE_NONE && d.block() == DoseBlock::IN_RANGE);
  }
  // Water lost mid-dose: valve closes at once, pulse still counted, no response judged.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    DoseInputs in = ready(0, 5.5f, 700);
    assert(d.update(in) == DOSE_PH_UP);
    in.now = 600; assert(d.update(in) == DOSE_PH_UP);
    in.now = 620; in.water = false;
    assert(d.update(in) == DOSE_NONE && d.lastAborted());
    in.now = 1100; d.update(in);
    assert(d.phase() == DosePhase::MIXING && j.inProgress == DOSE_NONE && j.pulses[DOSE_PH_UP] == 1);
  }
  // A then B after the gap, B pending survives a reboot, pair judged as one nutrient dose.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    DoseInputs in = ready(0, 6.0f, 500);
    assert(d.update(in) == DOSE_A);
    run(d, in, 20, 3000, DOSE_A);
    assert(d.phase() == DosePhase::AB_GAP && j.pendingB);
    // Reboot during the gap: the new controller doses B first, even with auto off and sensors bad.
    DosingController after(config(), j);
    after.restore(j.inProgress, j.pendingB, j.day, j.pulses);
    DoseInputs bad = ready(70000, 6.0f, 500); bad.phValid = false;
    assert(after.update(bad) == DOSE_B);
    run(after, bad, 70020, 73000, DOSE_B);
    assert(!j.pendingB && after.phase() == DosePhase::MIXING);
    assert(j.pulses[DOSE_A] == 1 && j.pulses[DOSE_B] == 1);
  }
  // Reboot with a valve marked open: latched fault, alarm via fault(), only DOSE RESET clears it.
  {
    FakeJournal j; j.inProgress = DOSE_A;
    DosingController d(config(), j);
    d.restore(j.inProgress, false, -1, nullptr); d.setAuto(true);
    assert(d.update(ready(0, 7.0f, 400)) == DOSE_NONE);
    assert(d.fault() == DoseFault::INTERRUPTED_AT_BOOT && d.block() == DoseBlock::FAULT_LATCHED);
    assert(d.requestManual(DOSE_A, 500) && d.update(ready(20, 7.0f, 400)) == DOSE_NONE); // manual blocked too
    d.clearFault();
    assert(j.inProgress == DOSE_NONE && d.update(ready(40, 7.0f, 700)) == DOSE_PH_DOWN);
  }
  // Journal write failure: never opens.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, EPOCH / 86400, nullptr); d.setAuto(true);
    j.fail = true;
    assert(d.update(ready(0, 7.0f, 700)) == DOSE_NONE && d.fault() == DoseFault::STORAGE);
  }
  // Daily limit (2 pH pulses in this config), reset on the next UTC day.
  {
    FakeJournal j; DosingController d(config(), j);
    unsigned char used[DOSE_CHANNELS] = {0, 0, 0, 2};
    d.restore(DOSE_NONE, false, EPOCH / 86400, used); d.setAuto(true);
    assert(d.update(ready(0, 7.0f, 700)) == DOSE_NONE && d.block() == DoseBlock::DAILY_LIMIT);
    DoseInputs tomorrow = ready(20, 7.0f, 700); tomorrow.epoch = EPOCH + 86400;
    assert(d.update(tomorrow) == DOSE_PH_DOWN && j.pulses[DOSE_PH_DOWN] == 1);
  }
  // No response three times (empty bottle / stuck valve) latches NO_RESPONSE_PH.
  {
    FakeJournal j; DoseConfig c = config(); c.maxPulsesPerDay[DOSE_PH_DOWN] = 10;
    DosingController d(c, j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    unsigned long t = 0;
    for (int i = 0; i < 3; ++i) {
      assert(d.fault() == DoseFault::NONE);
      run(d, ready(0, 6.8f, 700), t, t + 602000, DOSE_PH_DOWN);
      t += 602000;
    }
    assert(d.fault() == DoseFault::NO_RESPONSE_PH);
    assert(d.update(ready(t, 6.8f, 700)) == DOSE_NONE && d.block() == DoseBlock::FAULT_LATCHED);
  }
  // pH moving the wrong way after pH Down (swapped bottles/hoses) latches at once.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    run(d, ready(0, 6.8f, 700), 0, 1500, DOSE_PH_DOWN);
    run(d, ready(0, 7.0f, 700), 1500, 603000, DOSE_PH_DOWN);
    assert(d.fault() == DoseFault::WRONG_DIRECTION);
  }
  // Manual bench pulse: capped, needs water+pump, not sensors/calibration/auto.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr);
    assert(!d.requestManual(DOSE_B, 5001) && !d.requestManual(7, 100));
    DoseInputs in = ready(0, 6.0f, 700); in.phValid = in.tdsValid = in.phCalibrated = false;
    assert(d.requestManual(DOSE_B, 2000));
    assert(d.update(in) == DOSE_B);
    unsigned long open = run(d, in, 20, 4000, DOSE_B) + 20;
    assert(open >= 2400 && open <= 2440);
    assert(!j.pendingB && d.phase() == DosePhase::MIXING);
    DoseInputs dry = ready(0, 6.0f, 700); dry.water = false;
    FakeJournal j2; DosingController d2(config(), j2); d2.restore(DOSE_NONE, false, -1, nullptr);
    assert(d2.requestManual(DOSE_A, 500) && d2.update(dry) == DOSE_NONE && d2.block() == DoseBlock::LOW_LEVEL);
  }
  // Pump stopping (ON/OFF cycle) during a dose closes the valve.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    DoseInputs in = ready(0, 6.0f, 500);
    assert(d.update(in) == DOSE_A);
    in.now = 500; in.pumpRunning = false;
    assert(d.update(in) == DOSE_NONE && d.lastAborted());
    in.now = 1000; d.update(in);
    assert(d.phase() == DosePhase::MIXING && !j.pendingB); // aborted A does not chain B
  }
  // millis() overflow during a dose keeps timing correct.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr); d.setAuto(true);
    unsigned long start = 0xFFFFFF00UL;
    DoseInputs in = ready(start, 6.8f, 700);
    assert(d.update(in) == DOSE_PH_DOWN);
    unsigned long open = 20;
    for (unsigned long i = 1; i < 100; ++i) { in.now = start + i * 20; if (d.update(in) == DOSE_PH_DOWN) open += 20; }
    assert(open >= 900 && open <= 940);
  }
  // Remote pulse outcome (D83): started, rejected by an interlock, or BUSY without queuing.
  {
    FakeJournal j; DosingController d(config(), j);
    d.restore(DOSE_NONE, false, -1, nullptr);
    DoseInputs dry = ready(0, 6.0f, 700); dry.water = false;
    assert(d.requestManual(DOSE_A, 500, 11));
    d.update(dry);
    assert(d.manualTicket() == 11 && d.manualResult() == DoseBlock::LOW_LEVEL);
    assert(d.requestManual(DOSE_A, 500, 12));
    assert(d.update(ready(20, 6.0f, 700)) == DOSE_A);
    assert(d.manualTicket() == 12 && d.manualResult() == DoseBlock::NONE);
    assert(d.requestManual(DOSE_B, 500, 13)); // valve A still open
    assert(d.manualTicket() == 13 && d.manualResult() == DoseBlock::BUSY);
    run(d, ready(0, 6.0f, 700), 40, 3000, DOSE_B);
    assert(j.pulses[DOSE_B] == 0); // the busy request was not queued
  }
  std::cout << "Dosing interlocks, timing, A/B pairing, journal, limits and faults passed\n";
}
