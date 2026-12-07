#pragma once
// Store-and-forward queue for telemetry while the network, broker, bridge or API is down (D81).
// Pure C++ (no Arduino), tested on a PC with scripts/tests/offline_queue_test.cpp.
//
// Each sample is a fixed 128-byte binary slot with CRC32 in one LittleFS file. The JSON is rebuilt
// from the slot on every send, so retransmissions are byte-identical (the bridge compares them).
#include <stddef.h>
#include <stdint.h>
#include <string.h>

namespace hydromate {
enum SampleMode : uint8_t { MODE_STARTUP = 0, MODE_PERIODIC = 1, MODE_SENSOR_CHANGE = 2, MODE_REQUESTED = 3 };
enum SourceCode : uint8_t { SRC_REAL = 0, SRC_INVALID = 1, SRC_UNAVAILABLE = 2 };
enum SensorIndex { S_TEMPERATURE = 0, S_LIGHT = 1, S_PH = 2, S_TDS = 3, SENSOR_COUNT = 4 };
// Eviction priority: periodic samples go first, then events; requested samples last.
enum SampleKind : uint8_t { KIND_PERIODIC = 0, KIND_EVENT = 1, KIND_REQUESTED = 2 };

struct SampleRecord {
  uint64_t sequence = 0;
  uint32_t capturedAt = 0;       // UTC seconds; 0 = clock not set (captured_at null)
  uint8_t mode = MODE_PERIODIC;
  uint8_t changes = 0;           // hydromate::Change bits
  uint16_t dropped = 0;          // older samples evicted to make room for this one
  char requestId[37] = {0};
  uint8_t water = 0;
  int32_t centi[SENSOR_COUNT] = {0, 0, 0, 0}; // value * 100, already rounded
  uint8_t source[SENSOR_COUNT] = {SRC_UNAVAILABLE, SRC_UNAVAILABLE, SRC_UNAVAILABLE, SRC_UNAVAILABLE};
  uint8_t hasActuators = 0;
  uint8_t pump = 0, alarm = 0, dosingEnabled = 0, dosingAuto = 0, phase = 0, block = 0, fault = 0, pendingB = 0;
  int8_t channel = -1;
  uint8_t pulses[4] = {0, 0, 0, 0};
  uint8_t phCal = 0, tdsCal = 0; // 0 default, 1 current, 2 expired
};

inline SampleKind kindOf(const SampleRecord& r) {
  if (r.mode == MODE_REQUESTED) return KIND_REQUESTED;
  // Startup and any detected change (water, sensors, actuators) are events. The loss counter does
  // not change the kind: when a record carrying it is evicted, its count moves to the next one.
  return r.mode == MODE_PERIODIC && r.changes == 0 ? KIND_PERIODIC : KIND_EVENT;
}

const size_t SLOT_SIZE = 128;
const uint8_t SLOT_MAGIC = 0xA5, SLOT_VERSION = 1, SLOT_FREE = 0x00;

inline uint32_t crc32(const uint8_t* data, size_t length) {
  uint32_t crc = 0xFFFFFFFFu;
  for (size_t i = 0; i < length; ++i) {
    crc ^= data[i];
    for (int b = 0; b < 8; ++b) crc = (crc >> 1) ^ (0xEDB88320u & (0u - (crc & 1u)));
  }
  return ~crc;
}

namespace detail {
struct Writer {
  uint8_t* p; size_t n;
  explicit Writer(uint8_t* data) : p(data), n(0) {}
  void u8(uint8_t v) { p[n++] = v; }
  void u16(uint16_t v) { for (int i = 0; i < 2; ++i) u8(static_cast<uint8_t>(v >> (8 * i))); }
  void u32(uint32_t v) { for (int i = 0; i < 4; ++i) u8(static_cast<uint8_t>(v >> (8 * i))); }
  void u64(uint64_t v) { for (int i = 0; i < 8; ++i) u8(static_cast<uint8_t>(v >> (8 * i))); }
  void bytes(const void* d, size_t len) { memcpy(p + n, d, len); n += len; }
};
struct Reader {
  const uint8_t* p; size_t n;
  explicit Reader(const uint8_t* data) : p(data), n(0) {}
  uint8_t u8() { return p[n++]; }
  uint16_t u16() { uint16_t v = 0; for (int i = 0; i < 2; ++i) v |= static_cast<uint16_t>(u8()) << (8 * i); return v; }
  uint32_t u32() { uint32_t v = 0; for (int i = 0; i < 4; ++i) v |= static_cast<uint32_t>(u8()) << (8 * i); return v; }
  uint64_t u64() { uint64_t v = 0; for (int i = 0; i < 8; ++i) v |= static_cast<uint64_t>(u8()) << (8 * i); return v; }
  void bytes(void* d, size_t len) { memcpy(d, p + n, len); n += len; }
};
} // namespace detail

// Writes exactly SLOT_SIZE bytes; the last four are the CRC of the rest.
inline void encodeSlot(const SampleRecord& r, uint8_t* slot) {
  memset(slot, 0, SLOT_SIZE);
  detail::Writer w{slot};
  w.u8(SLOT_MAGIC); w.u8(SLOT_VERSION);
  w.u64(r.sequence); w.u32(r.capturedAt); w.u8(r.mode); w.u8(r.changes); w.u16(r.dropped);
  w.bytes(r.requestId, 36);
  w.u8(r.water);
  for (int i = 0; i < SENSOR_COUNT; ++i) w.u32(static_cast<uint32_t>(r.centi[i]));
  for (int i = 0; i < SENSOR_COUNT; ++i) w.u8(r.source[i]);
  w.u8(r.hasActuators); w.u8(r.pump); w.u8(r.alarm); w.u8(r.dosingEnabled); w.u8(r.dosingAuto);
  w.u8(r.phase); w.u8(r.block); w.u8(r.fault); w.u8(r.pendingB); w.u8(static_cast<uint8_t>(r.channel));
  w.bytes(r.pulses, 4); w.u8(r.phCal); w.u8(r.tdsCal);
  uint32_t crc = crc32(slot, SLOT_SIZE - 4);
  w.n = SLOT_SIZE - 4; w.u32(crc);
}

// False for a free slot, a torn write (power cut) or any corruption.
inline bool decodeSlot(const uint8_t* slot, SampleRecord& r) {
  if (slot[0] != SLOT_MAGIC || slot[1] != SLOT_VERSION) return false;
  detail::Reader c{slot + SLOT_SIZE - 4};
  if (c.u32() != crc32(slot, SLOT_SIZE - 4)) return false;
  detail::Reader rd{slot};
  rd.n = 2;
  r.sequence = rd.u64(); r.capturedAt = rd.u32(); r.mode = rd.u8(); r.changes = rd.u8(); r.dropped = rd.u16();
  rd.bytes(r.requestId, 36); r.requestId[36] = 0;
  r.water = rd.u8();
  for (int i = 0; i < SENSOR_COUNT; ++i) r.centi[i] = static_cast<int32_t>(rd.u32());
  for (int i = 0; i < SENSOR_COUNT; ++i) r.source[i] = rd.u8();
  r.hasActuators = rd.u8(); r.pump = rd.u8(); r.alarm = rd.u8(); r.dosingEnabled = rd.u8(); r.dosingAuto = rd.u8();
  r.phase = rd.u8(); r.block = rd.u8(); r.fault = rd.u8(); r.pendingB = rd.u8(); r.channel = static_cast<int8_t>(rd.u8());
  rd.bytes(r.pulses, 4); r.phCal = rd.u8(); r.tdsCal = rd.u8();
  return r.mode <= MODE_REQUESTED;
}

// RAM index of the occupied slots, ordered by sequence. Capacity N slots.
template <size_t N>
class QueueIndex {
 public:
  struct Entry { uint64_t sequence; uint16_t slot; uint8_t kind; uint16_t dropped; };

  size_t size() const { return size_; }
  bool full() const { return size_ >= N; }
  const Entry& at(size_t i) const { return entries_[i]; }

  void clear() { size_ = 0; memset(used_, 0, sizeof(used_)); }

  // Lowest unused slot, or -1 when full.
  int freeSlot() const {
    for (size_t s = 0; s < N; ++s) if (!(used_[s / 8] & (1u << (s % 8)))) return static_cast<int>(s);
    return -1;
  }

  // Keeps sequence order (boot scan finds slots in any order). False if full or duplicated.
  bool insert(uint64_t sequence, uint16_t slot, uint8_t kind, uint16_t dropped = 0) {
    if (full() || slot >= N || isUsed(slot)) return false;
    size_t pos = size_;
    while (pos > 0 && entries_[pos - 1].sequence > sequence) { entries_[pos] = entries_[pos - 1]; --pos; }
    if (pos > 0 && entries_[pos - 1].sequence == sequence) {
      for (size_t i = pos; i < size_; ++i) entries_[i] = entries_[i + 1];
      return false;
    }
    entries_[pos].sequence = sequence; entries_[pos].slot = slot; entries_[pos].kind = kind;
    entries_[pos].dropped = dropped;
    ++size_;
    used_[slot / 8] |= static_cast<uint8_t>(1u << (slot % 8));
    return true;
  }

  bool remove(uint64_t sequence, uint16_t* slot = nullptr) {
    for (size_t i = 0; i < size_; ++i) {
      if (entries_[i].sequence != sequence) continue;
      if (slot) *slot = entries_[i].slot;
      used_[entries_[i].slot / 8] &= static_cast<uint8_t>(~(1u << (entries_[i].slot % 8)));
      for (size_t j = i; j + 1 < size_; ++j) entries_[j] = entries_[j + 1];
      --size_;
      return true;
    }
    return false;
  }

  // Next to send: an app-requested sample first (someone is waiting for it), else the oldest.
  bool next(Entry& out) const {
    if (!size_) return false;
    for (size_t i = 0; i < size_; ++i)
      if (entries_[i].kind == KIND_REQUESTED) { out = entries_[i]; return true; }
    out = entries_[0];
    return true;
  }

  // What to evict when full: oldest periodic, else oldest event, else oldest of all.
  // `exclude` is the sample currently in flight, which is never evicted. The caller adds
  // 1 + out.dropped to the loss counter of the next record, so no loss goes unreported.
  bool victim(Entry& out, uint64_t exclude) const {
    for (uint8_t kind = KIND_PERIODIC; kind <= KIND_REQUESTED; ++kind)
      for (size_t i = 0; i < size_; ++i)
        if (entries_[i].kind == kind && entries_[i].sequence != exclude) { out = entries_[i]; return true; }
    return false;
  }

 private:
  bool isUsed(uint16_t slot) const { return used_[slot / 8] & (1u << (slot % 8)); }
  Entry entries_[N];
  size_t size_ = 0;
  uint8_t used_[(N + 7) / 8] = {0};
};

// While samples are waiting (no ACK) the periodic backup slows down; events keep full resolution.
inline unsigned long periodicInterval(size_t queued, bool connected, unsigned long onlineMs, unsigned long offlineMs) {
  return !connected || queued >= 2 ? offlineMs : onlineMs;
}
} // namespace hydromate
