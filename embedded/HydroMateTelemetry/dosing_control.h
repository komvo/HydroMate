#pragma once
// Dosing logic for the four gravity pinch valves (nutrient A, nutrient B, pH Up, pH Down).
// Free of Arduino calls so every interlock is tested on a PC (scripts/tests/dosing_control_test.cpp).
// The safety task calls update() every period and opens at most the one valve it returns.
#include <cmath>

namespace hydromate {
enum DoseChannel { DOSE_A = 0, DOSE_B = 1, DOSE_PH_UP = 2, DOSE_PH_DOWN = 3, DOSE_CHANNELS = 4, DOSE_NONE = -1 };

inline const char* doseChannelName(int channel) {
  static const char* const names[] = {"A", "B", "PH_UP", "PH_DOWN"};
  return channel >= 0 && channel < DOSE_CHANNELS ? names[channel] : "NONE";
}

enum class DosePhase { IDLE, OPENING, OPEN, CLOSING, AB_GAP, MIXING };

// First precondition that prevents a new dose; NONE means a dose may start.
enum class DoseBlock {
  NONE, FAULT_LATCHED, LOW_LEVEL, PUMP_NOT_RUNNING, CLOCK_UNSET, AUTO_DISABLED,
  SENSOR_INVALID, SENSOR_STALE, PH_NOT_CALIBRATED, TDS_NOT_CALIBRATED, DAILY_LIMIT, IN_RANGE, BUSY
};

// Latched until a person inspects the module and clears it (DOSE RESET).
enum class DoseFault { NONE, INTERRUPTED_AT_BOOT, STORAGE, NO_RESPONSE_PH, NO_RESPONSE_TDS, WRONG_DIRECTION };

inline const char* dosePhaseName(DosePhase p) {
  switch (p) {
    case DosePhase::IDLE: return "IDLE";
    case DosePhase::OPENING: return "OPENING";
    case DosePhase::OPEN: return "OPEN";
    case DosePhase::CLOSING: return "CLOSING";
    case DosePhase::AB_GAP: return "AB_GAP";
    default: return "MIXING";
  }
}

inline const char* doseBlockName(DoseBlock b) {
  switch (b) {
    case DoseBlock::NONE: return "NONE";
    case DoseBlock::FAULT_LATCHED: return "FAULT_LATCHED";
    case DoseBlock::LOW_LEVEL: return "LOW_LEVEL";
    case DoseBlock::PUMP_NOT_RUNNING: return "PUMP_NOT_RUNNING";
    case DoseBlock::CLOCK_UNSET: return "CLOCK_UNSET";
    case DoseBlock::AUTO_DISABLED: return "AUTO_DISABLED";
    case DoseBlock::SENSOR_INVALID: return "SENSOR_INVALID";
    case DoseBlock::SENSOR_STALE: return "SENSOR_STALE";
    case DoseBlock::PH_NOT_CALIBRATED: return "PH_NOT_CALIBRATED";
    case DoseBlock::TDS_NOT_CALIBRATED: return "TDS_NOT_CALIBRATED";
    case DoseBlock::DAILY_LIMIT: return "DAILY_LIMIT";
    case DoseBlock::IN_RANGE: return "IN_RANGE";
    default: return "BUSY";
  }
}

inline const char* doseFaultName(DoseFault f) {
  switch (f) {
    case DoseFault::NONE: return "NONE";
    case DoseFault::INTERRUPTED_AT_BOOT: return "INTERRUPTED_AT_BOOT";
    case DoseFault::STORAGE: return "STORAGE";
    case DoseFault::NO_RESPONSE_PH: return "NO_RESPONSE_PH";
    case DoseFault::NO_RESPONSE_TDS: return "NO_RESPONSE_TDS";
    default: return "WRONG_DIRECTION";
  }
}

struct DoseConfig {
  float phTarget, phBand;          // dose pH Up below target-band, pH Down above target+band
  float tdsTarget, tdsBand;        // dose A then B below target-band; never doses for high TDS
  unsigned long pulseMs[DOSE_CHANNELS]; // valve open time per automatic pulse
  unsigned long maxOpenMs;         // hard cap for any opening, automatic or manual
  unsigned long servoMoveMs;       // time the SG90 needs to reach a position
  unsigned long abGapMs;           // recirculation between A and B so concentrates never meet
  unsigned long mixMs;             // recirculation after a dose before measuring its effect
  unsigned long pumpPrimeMs;       // pump must have been running this long before dosing
  unsigned long reversalLockMs;    // no pH Down after pH Up (and vice versa) inside this window
  unsigned long maxReadingAgeMs;   // pH/TDS older than this are stale
  unsigned char maxPulsesPerDay[DOSE_CHANNELS];
  unsigned char noResponseLimit;   // consecutive pulses without effect before latching a fault
  float phMinEffect, tdsMinEffect; // minimum improvement that counts as a response
};

struct DoseInputs {
  unsigned long now = 0;      // millis()
  long long epoch = 0;        // UTC seconds; 0 while the clock is not set
  bool water = false;         // debounced float, same source as the pump
  bool pumpRunning = false;
  unsigned long pumpRunningMs = 0;
  bool phValid = false, tdsValid = false;
  float ph = NAN, tds = NAN;
  unsigned long readingAgeMs = 0;
  bool phCalibrated = false, tdsCalibrated = false; // calibrated and not expired
};

// Persistent journal (NVS on the ESP32). A false return means the write failed.
class DoseJournal {
 public:
  virtual ~DoseJournal() {}
  virtual bool markInProgress(int channel) = 0; // written BEFORE the valve opens
  virtual bool clearInProgress() = 0;           // written after the valve is closed again
  virtual bool savePendingB(bool pending) = 0;
  virtual bool saveDaily(long day, const unsigned char* pulses) = 0;
};

class DosingController {
 public:
  DosingController(const DoseConfig& config, DoseJournal& journal) : config_(config), journal_(journal) {
    for (int i = 0; i < DOSE_CHANNELS; ++i) pulses_[i] = 0;
  }

  // Called once at boot with what the journal held. A dose still marked in progress means power
  // or the firmware failed with a valve open: the amount is unknown, so dosing stays latched.
  void restore(int inProgress, bool pendingB, long day, const unsigned char* pulses) {
    if (inProgress != DOSE_NONE) fault_ = DoseFault::INTERRUPTED_AT_BOOT;
    pendingB_ = pendingB;
    day_ = day;
    for (int i = 0; i < DOSE_CHANNELS; ++i) pulses_[i] = pulses ? pulses[i] : 0;
  }

  void setAuto(bool enabled) { auto_ = enabled; }
  bool autoEnabled() const { return auto_; }

  // Manual bench/remote pulse. Same physical interlocks and daily limits as automatic dosing;
  // sensors and calibration are not required because it is used to calibrate the valve flow.
  // Never queued behind a running dose: if not IDLE the answer is BUSY at once. The outcome of
  // `ticket` (NONE = started, else the blocking reason) is reported by manualTicket/manualResult
  // after the next update().
  bool requestManual(int channel, unsigned long ms, unsigned long ticket = 0) {
    if (channel < 0 || channel >= DOSE_CHANNELS || ms == 0 || ms > config_.maxOpenMs) return false;
    if (phase_ != DosePhase::IDLE) { report(ticket, DoseBlock::BUSY); return true; }
    manualChannel_ = channel; manualMs_ = ms; manualTicketPending_ = ticket;
    return true;
  }
  unsigned long manualTicket() const { return manualTicket_; }
  DoseBlock manualResult() const { return manualResult_; }

  // Only a person clears a latched fault, after checking bottles, hoses and valves.
  void clearFault() {
    fault_ = DoseFault::NONE;
    noResponsePh_ = noResponseTds_ = 0;
    if (!journal_.clearInProgress()) fault_ = DoseFault::STORAGE;
  }

  // Returns the channel whose valve must be open now, or DOSE_NONE (all closed).
  int update(const DoseInputs& in) {
    rollDay(in.epoch);
    bool physicalOk = in.water && in.pumpRunning && in.pumpRunningMs >= config_.pumpPrimeMs;
    switch (phase_) {
      case DosePhase::IDLE:
        startNext(in);
        break;
      case DosePhase::OPENING:
        if (!physicalOk) abort(in.now);
        else if (in.now - since_ >= config_.servoMoveMs) enter(DosePhase::OPEN, in.now);
        break;
      case DosePhase::OPEN:
        // The dose time runs from the end of the servo travel; maxOpenMs is the hard ceiling.
        if (!physicalOk) abort(in.now);
        else if (in.now - since_ >= openMs_ || in.now - since_ >= config_.maxOpenMs) enter(DosePhase::CLOSING, in.now);
        break;
      case DosePhase::CLOSING:
        if (in.now - since_ >= config_.servoMoveMs) finishClose(in.now);
        break;
      case DosePhase::AB_GAP:
        if (in.now - since_ >= config_.abGapMs) enter(DosePhase::IDLE, in.now);
        break;
      case DosePhase::MIXING:
        if (in.now - since_ >= config_.mixMs) { evaluateResponse(in); enter(DosePhase::IDLE, in.now); }
        break;
    }
    block_ = phase_ == DosePhase::IDLE ? lastBlock_ : DoseBlock::BUSY;
    return phase_ == DosePhase::OPENING || phase_ == DosePhase::OPEN ? channel_ : DOSE_NONE;
  }

  DosePhase phase() const { return phase_; }
  DoseBlock block() const { return block_; }
  DoseFault fault() const { return fault_; }
  int channel() const { return channel_; }
  bool pendingB() const { return pendingB_; }
  bool lastAborted() const { return aborted_; }
  unsigned char pulsesToday(int channel) const { return pulses_[channel]; }
  unsigned long phaseSince() const { return since_; }

 private:
  void enter(DosePhase phase, unsigned long now) { phase_ = phase; since_ = now; }

  void rollDay(long long epoch) {
    if (epoch <= 0) return;
    long day = static_cast<long>(epoch / 86400);
    if (day == day_) return;
    day_ = day;
    for (int i = 0; i < DOSE_CHANNELS; ++i) pulses_[i] = 0;
    if (!journal_.saveDaily(day_, pulses_)) fault_ = DoseFault::STORAGE;
  }

  DoseBlock physicalBlock(const DoseInputs& in) const {
    if (fault_ != DoseFault::NONE) return DoseBlock::FAULT_LATCHED;
    if (!in.water) return DoseBlock::LOW_LEVEL;
    if (!in.pumpRunning || in.pumpRunningMs < config_.pumpPrimeMs) return DoseBlock::PUMP_NOT_RUNNING;
    // Daily limits are stored per UTC day; without a clock a reboot could reset them.
    if (in.epoch <= 0) return DoseBlock::CLOCK_UNSET;
    return DoseBlock::NONE;
  }

  bool underLimit(int channel) const { return pulses_[channel] < config_.maxPulsesPerDay[channel]; }

  bool recent(int channel, unsigned long now) const {
    return lastDoseValid_[channel] && now - lastDoseAt_[channel] < config_.reversalLockMs;
  }

  void startNext(const DoseInputs& in) {
    DoseBlock physical = physicalBlock(in);
    if (manualChannel_ != DOSE_NONE) {
      int channel = manualChannel_;
      manualChannel_ = DOSE_NONE;
      if (physical != DoseBlock::NONE) { lastBlock_ = physical; report(manualTicketPending_, physical); return; }
      if (!underLimit(channel)) { lastBlock_ = DoseBlock::DAILY_LIMIT; report(manualTicketPending_, DoseBlock::DAILY_LIMIT); return; }
      start(channel, manualMs_, true, in);
      report(manualTicketPending_, phase_ == DosePhase::OPENING ? DoseBlock::NONE : DoseBlock::FAULT_LATCHED);
      return;
    }
    if (physical != DoseBlock::NONE) { lastBlock_ = physical; return; }
    // B always follows A, before any other decision, and does not depend on the sensors.
    if (pendingB_) {
      if (!underLimit(DOSE_B)) { lastBlock_ = DoseBlock::DAILY_LIMIT; return; }
      start(DOSE_B, config_.pulseMs[DOSE_B], false, in);
      return;
    }
    if (!auto_) { lastBlock_ = DoseBlock::AUTO_DISABLED; return; }
    if (!in.phValid || !in.tdsValid) { lastBlock_ = DoseBlock::SENSOR_INVALID; return; }
    if (in.readingAgeMs > config_.maxReadingAgeMs) { lastBlock_ = DoseBlock::SENSOR_STALE; return; }
    if (!in.phCalibrated) { lastBlock_ = DoseBlock::PH_NOT_CALIBRATED; return; }
    if (!in.tdsCalibrated) { lastBlock_ = DoseBlock::TDS_NOT_CALIBRATED; return; }
    // Nutrients first: A/B also shift pH, which is corrected after mixing.
    if (in.tds < config_.tdsTarget - config_.tdsBand) {
      if (!underLimit(DOSE_A) || !underLimit(DOSE_B)) { lastBlock_ = DoseBlock::DAILY_LIMIT; return; }
      start(DOSE_A, config_.pulseMs[DOSE_A], false, in);
      return;
    }
    int channel = DOSE_NONE;
    if (in.ph > config_.phTarget + config_.phBand && !recent(DOSE_PH_UP, in.now)) channel = DOSE_PH_DOWN;
    else if (in.ph < config_.phTarget - config_.phBand && !recent(DOSE_PH_DOWN, in.now)) channel = DOSE_PH_UP;
    if (channel == DOSE_NONE) { lastBlock_ = DoseBlock::IN_RANGE; return; }
    if (!underLimit(channel)) { lastBlock_ = DoseBlock::DAILY_LIMIT; return; }
    start(channel, config_.pulseMs[channel], false, in);
  }

  void start(int channel, unsigned long ms, bool manual, const DoseInputs& in) {
    if (!journal_.markInProgress(channel)) { fault_ = DoseFault::STORAGE; lastBlock_ = DoseBlock::FAULT_LATCHED; return; }
    // Counted at start: an aborted pulse still delivered an unknown amount.
    ++pulses_[channel];
    if (!journal_.saveDaily(day_, pulses_)) {
      fault_ = DoseFault::STORAGE;
      journal_.clearInProgress();
      lastBlock_ = DoseBlock::FAULT_LATCHED;
      return;
    }
    channel_ = channel; openMs_ = ms < config_.maxOpenMs ? ms : config_.maxOpenMs;
    manual_ = manual; aborted_ = false;
    before_ = channel == DOSE_PH_UP || channel == DOSE_PH_DOWN ? (in.phValid ? in.ph : NAN)
                                                               : (in.tdsValid ? in.tds : NAN);
    if (channel == DOSE_A) beforeAb_ = before_;
    lastBlock_ = DoseBlock::NONE;
    enter(DosePhase::OPENING, in.now);
  }

  void report(unsigned long ticket, DoseBlock result) { manualTicket_ = ticket; manualResult_ = result; }

  void abort(unsigned long now) { aborted_ = true; enter(DosePhase::CLOSING, now); }

  void finishClose(unsigned long now) {
    if (!journal_.clearInProgress()) fault_ = DoseFault::STORAGE;
    lastDoseAt_[channel_] = now; lastDoseValid_[channel_] = true;
    if (channel_ == DOSE_A && !manual_ && !aborted_) {
      pendingB_ = true;
      if (!journal_.savePendingB(true)) fault_ = DoseFault::STORAGE;
      enter(DosePhase::AB_GAP, now);
      return;
    }
    if (channel_ == DOSE_B && pendingB_) {
      pendingB_ = false;
      if (!journal_.savePendingB(false)) fault_ = DoseFault::STORAGE;
      before_ = beforeAb_; // the A+B pair is evaluated as one nutrient dose
    }
    enter(DosePhase::MIXING, now);
  }

  void evaluateResponse(const DoseInputs& in) {
    // Manual and aborted pulses are not a controlled dose; pH/TDS must be readable to judge.
    if (manual_ || aborted_ || !std::isfinite(before_)) return;
    bool ph = channel_ == DOSE_PH_UP || channel_ == DOSE_PH_DOWN;
    if (ph ? !in.phValid : !in.tdsValid) return;
    float now = ph ? in.ph : in.tds;
    float improvement = channel_ == DOSE_PH_DOWN ? before_ - now : now - before_;
    float minimum = ph ? config_.phMinEffect : config_.tdsMinEffect;
    unsigned char& count = ph ? noResponsePh_ : noResponseTds_;
    // Clear movement the wrong way means swapped bottles/hoses or a failing probe.
    if (improvement <= -2 * minimum) { fault_ = DoseFault::WRONG_DIRECTION; return; }
    if (improvement >= minimum) { count = 0; return; }
    if (++count >= config_.noResponseLimit) fault_ = ph ? DoseFault::NO_RESPONSE_PH : DoseFault::NO_RESPONSE_TDS;
  }

  DoseConfig config_;
  DoseJournal& journal_;
  DosePhase phase_ = DosePhase::IDLE;
  DoseBlock block_ = DoseBlock::NONE, lastBlock_ = DoseBlock::NONE;
  DoseFault fault_ = DoseFault::NONE;
  bool auto_ = false, pendingB_ = false, manual_ = false, aborted_ = false;
  int channel_ = DOSE_NONE, manualChannel_ = DOSE_NONE;
  unsigned long since_ = 0, openMs_ = 0, manualMs_ = 0;
  unsigned long manualTicketPending_ = 0, manualTicket_ = 0;
  DoseBlock manualResult_ = DoseBlock::NONE;
  unsigned long lastDoseAt_[DOSE_CHANNELS] = {0, 0, 0, 0};
  bool lastDoseValid_[DOSE_CHANNELS] = {false, false, false, false};
  unsigned char pulses_[DOSE_CHANNELS];
  unsigned char noResponsePh_ = 0, noResponseTds_ = 0;
  long day_ = -1;
  float before_ = NAN, beforeAb_ = NAN;
};
} // namespace hydromate
