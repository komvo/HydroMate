#pragma once
// Recirculation pump decision logic, free of Arduino calls so it can be tested on a PC.
// There is no hardware interlock (D77): the safety task applies this logic and a task watchdog
// resets the ESP32 if that task stops.

namespace hydromate {
struct PumpConfig {
  unsigned long restartDelayMs; // water must stay confirmed this long before (re)starting
  unsigned long onMs;           // cycle ON time; ignored when offMs is 0
  unsigned long offMs;          // 0 = continuous recirculation while water is present
};

// PAUSED (D83) is a remote stop for a limited time; it never forces the pump on.
enum class PumpState : unsigned char { BLOCKED_LOW_LEVEL, WAITING_RESTART, RUNNING, CYCLE_OFF, PAUSED };

inline const char* pumpStateName(PumpState state) {
  switch (state) {
    case PumpState::BLOCKED_LOW_LEVEL: return "BLOCKED_LOW_LEVEL";
    case PumpState::WAITING_RESTART: return "WAITING_RESTART";
    case PumpState::RUNNING: return "RUNNING";
    case PumpState::PAUSED: return "PAUSED";
    default: return "CYCLE_OFF";
  }
}

class PumpController {
 public:
  explicit PumpController(PumpConfig config) : config_(config) {}

  // water: debounced float reading. Starts blocked, so a reset never runs the pump immediately.
  bool update(unsigned long now, bool water) {
    if (paused_ && now - pausedAt_ >= pauseMs_) paused_ = false;
    if (!water) { state_ = PumpState::BLOCKED_LOW_LEVEL; return false; }
    if (paused_) { if (state_ != PumpState::PAUSED) enter(PumpState::PAUSED, now); return false; }
    switch (state_) {
      case PumpState::BLOCKED_LOW_LEVEL:
      case PumpState::PAUSED: // after a pause the restart delay applies again
        enter(PumpState::WAITING_RESTART, now); break;
      case PumpState::WAITING_RESTART:
        if (now - since_ >= config_.restartDelayMs) enter(PumpState::RUNNING, now);
        break;
      case PumpState::RUNNING:
        if (config_.offMs && now - since_ >= config_.onMs) enter(PumpState::CYCLE_OFF, now);
        break;
      case PumpState::CYCLE_OFF:
        if (now - since_ >= config_.offMs) enter(PumpState::RUNNING, now);
        break;
    }
    return state_ == PumpState::RUNNING;
  }

  // Remote stop (D83). Stopping is always safe; resuming only lets the local logic decide again.
  void pause(unsigned long now, unsigned long ms) { paused_ = ms > 0; pausedAt_ = now; pauseMs_ = ms; }
  void resume() { paused_ = false; }
  bool paused() const { return paused_; }

  PumpState state() const { return state_; }
  unsigned long since() const { return since_; } // when the current state began

 private:
  void enter(PumpState state, unsigned long now) { state_ = state; since_ = now; }
  PumpConfig config_;
  PumpState state_ = PumpState::BLOCKED_LOW_LEVEL;
  unsigned long since_ = 0;
  bool paused_ = false;
  unsigned long pausedAt_ = 0, pauseMs_ = 0;
};
} // namespace hydromate
