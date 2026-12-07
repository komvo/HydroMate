#include "../../embedded/HydroMateTelemetry/offline_queue.h"
#include <cassert>
#include <iostream>
#include <vector>

using namespace hydromate;

SampleRecord record(uint64_t seq, uint8_t mode, uint8_t changes) {
  SampleRecord r;
  r.sequence = seq; r.capturedAt = 1793000000u + static_cast<uint32_t>(seq); r.mode = mode; r.changes = changes;
  r.water = 1; r.centi[S_TEMPERATURE] = 2350; r.centi[S_PH] = 612; r.centi[S_TDS] = 70012; r.centi[S_LIGHT] = -1;
  r.source[S_TEMPERATURE] = r.source[S_PH] = r.source[S_TDS] = SRC_REAL; r.source[S_LIGHT] = SRC_INVALID;
  return r;
}

int main() {
  // Slot encoding: exact round trip, torn writes and freed slots are rejected.
  {
    SampleRecord r = record(9223372036854775807ULL, MODE_REQUESTED, 0);
    memcpy(r.requestId, "123e4567-e89b-12d3-a456-426614174000", 36);
    r.dropped = 513; r.hasActuators = 1; r.pump = 2; r.channel = -1; r.pulses[3] = 6; r.phCal = 2;
    uint8_t slot[SLOT_SIZE];
    encodeSlot(r, slot);
    SampleRecord d;
    assert(decodeSlot(slot, d));
    assert(d.sequence == r.sequence && d.capturedAt == r.capturedAt && d.mode == MODE_REQUESTED);
    assert(strcmp(d.requestId, r.requestId) == 0 && d.dropped == 513 && d.channel == -1);
    assert(d.centi[S_TDS] == 70012 && d.centi[S_LIGHT] == -1 && d.source[S_LIGHT] == SRC_INVALID);
    assert(d.pulses[3] == 6 && d.phCal == 2 && d.pump == 2);
    uint8_t again[SLOT_SIZE]; encodeSlot(d, again);
    assert(memcmp(slot, again, SLOT_SIZE) == 0); // deterministic: retransmission stays identical
    slot[40] ^= 1; assert(!decodeSlot(slot, d)); // torn/corrupt write
    encodeSlot(r, slot); slot[0] = SLOT_FREE; assert(!decodeSlot(slot, d));
    assert(kindOf(record(1, MODE_PERIODIC, 0)) == KIND_PERIODIC);
    assert(kindOf(record(1, MODE_PERIODIC, 1)) == KIND_EVENT);
    SampleRecord lossy = record(1, MODE_PERIODIC, 0); lossy.dropped = 1;
    assert(kindOf(lossy) == KIND_PERIODIC); // losses are carried forward, not a priority upgrade
    assert(kindOf(record(1, MODE_STARTUP, 0)) == KIND_EVENT);
  }
  // Index: order by sequence whatever the slot order found at boot; duplicates refused.
  {
    QueueIndex<8> q;
    assert(q.insert(30, 5, KIND_PERIODIC) && q.insert(10, 2, KIND_EVENT) && q.insert(20, 0, KIND_PERIODIC));
    assert(!q.insert(20, 1, KIND_EVENT) && !q.insert(40, 5, KIND_EVENT));
    assert(q.size() == 3 && q.at(0).sequence == 10 && q.at(2).sequence == 30);
    assert(q.freeSlot() == 1);
    QueueIndex<8>::Entry e;
    assert(q.next(e) && e.sequence == 10);
    assert(q.insert(50, 1, KIND_REQUESTED) && q.next(e) && e.sequence == 50); // requested jumps the line
    assert(q.victim(e, 0) && e.sequence == 20);  // oldest periodic, not the older event
    assert(q.victim(e, 20) && e.sequence == 30); // in-flight sample is never evicted
    uint16_t slot;
    assert(q.remove(20, &slot) && slot == 0 && q.freeSlot() == 0 && !q.remove(20));
  }
  // 24 h outage simulation, 64 slots: 5-min periodic backup + float changes every 2 h.
  {
    const size_t CAP = 64;
    QueueIndex<CAP> q;
    uint64_t seq = 1; unsigned dropped = 0, events = 0, total = 0;
    unsigned long lastPeriodic = 0;
    uint16_t pendingDropped = 0;
    auto add = [&](uint8_t mode, uint8_t changes) {
      SampleRecord r = record(seq++, mode, changes);
      while (q.full()) {
        QueueIndex<CAP>::Entry v; assert(q.victim(v, 0)); q.remove(v.sequence);
        pendingDropped += 1 + v.dropped; ++dropped;
      }
      r.dropped = pendingDropped; pendingDropped = 0;
      assert(q.insert(r.sequence, static_cast<uint16_t>(q.freeSlot()), kindOf(r), r.dropped));
      ++total;
      if (kindOf(r) != KIND_PERIODIC) ++events;
    };
    add(MODE_STARTUP, 0);
    for (unsigned long t = 1; t <= 86400; ++t) {
      unsigned long interval = periodicInterval(q.size(), false, 30, 300);
      assert(interval == 300);
      if (t % 7200 == 0) add(MODE_SENSOR_CHANGE, 1); // water_change
      else if (t - lastPeriodic >= interval) { add(MODE_PERIODIC, 0); lastPeriodic = t; }
    }
    assert(q.size() == CAP && dropped == total - CAP);
    // Every float change and the startup survive the outage; periodic samples were thinned.
    unsigned keptEvents = 0;
    for (size_t i = 0; i < q.size(); ++i) if (q.at(i).kind != KIND_PERIODIC) ++keptEvents;
    assert(keptEvents == events && events == 13);
    // Losses are never silent: the dropped counters still in the queue add up to every eviction.
    unsigned reported = 0;
    for (size_t i = 0; i < q.size(); ++i) reported += q.at(i).dropped;
    assert(reported == dropped);
    // Replay on reconnection is in acquisition order.
    for (size_t i = 1; i < q.size(); ++i) assert(q.at(i - 1).sequence < q.at(i).sequence);
    assert(periodicInterval(0, true, 30, 300) == 30 && periodicInterval(1, true, 30, 300) == 30);
    std::cout << "24h outage: " << total << " samples, kept " << q.size() << " (" << keptEvents
              << " events), dropped " << dropped << " periodic\n";
  }
  std::cout << "Offline queue slots, CRC, ordering, eviction priority and outage simulation passed\n";
}
