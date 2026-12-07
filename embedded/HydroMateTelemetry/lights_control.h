#pragma once
// Tower lamp (28/11): the clip boards are gone and the LED bars (with their own resistors) run
// straight from +5 V, switched on the low side by MOS1 B. Pure logic, testable on a PC.

namespace hydromate {
// AUTO follows the photoperiod; FORCED_* come from the serial LIGHT command and last until
// LIGHT AUTO or a reset (kept in RAM only).
enum class LightMode : unsigned char { AUTO, FORCED_ON, FORCED_OFF };
enum class LightState : unsigned char { DAY, NIGHT, NO_CLOCK, FORCED_ON, FORCED_OFF };

inline const char* lightModeName(LightMode mode) {
  switch (mode) {
    case LightMode::FORCED_ON: return "ON";
    case LightMode::FORCED_OFF: return "OFF";
    default: return "AUTO";
  }
}

inline const char* lightStateName(LightState state) {
  switch (state) {
    case LightState::DAY: return "DAY";
    case LightState::NIGHT: return "NIGHT";
    case LightState::NO_CLOCK: return "NO_CLOCK";
    case LightState::FORCED_ON: return "FORCED_ON";
    default: return "FORCED_OFF";
  }
}

// Minutes since local midnight for a fixed UTC offset (Mexico has no daylight saving since 2022).
inline int localMinute(long long epoch, int utcOffsetMin) {
  long long s = (epoch + utcOffsetMin * 60LL) % 86400LL;
  if (s < 0) s += 86400LL;
  return static_cast<int>(s / 60);
}

// onMin == offMin means never on. onMin > offMin is a photoperiod that crosses midnight.
inline bool inPhotoperiod(int minute, int onMin, int offMin) {
  if (onMin == offMin) return false;
  if (onMin < offMin) return minute >= onMin && minute < offMin;
  return minute >= onMin || minute < offMin;
}

// epoch 0 = clock not set yet: AUTO keeps the lamp off rather than guess the time.
inline LightState lightDecision(LightMode mode, long long epoch, int utcOffsetMin, int onMin, int offMin) {
  if (mode == LightMode::FORCED_ON) return LightState::FORCED_ON;
  if (mode == LightMode::FORCED_OFF) return LightState::FORCED_OFF;
  if (epoch <= 0) return LightState::NO_CLOCK;
  return inPhotoperiod(localMinute(epoch, utcOffsetMin), onMin, offMin) ? LightState::DAY : LightState::NIGHT;
}

inline bool lightOn(LightState state) { return state == LightState::DAY || state == LightState::FORCED_ON; }
} // namespace hydromate
