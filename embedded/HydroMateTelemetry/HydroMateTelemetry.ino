#include <WiFi.h>
#include <WiFiProv.h>
#include <WiFiClientSecure.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <Preferences.h>
#include <LittleFS.h>
#include <Wire.h>
#include <BH1750.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <Adafruit_ADS1X15.h>
#include <math.h>
#include <esp_task_wdt.h>
#include <time.h>
#include "sensor_config.h"
#include "telemetry_sensors.h"
#include "pump_control.h"
#include "lights_control.h"
#include "dosing_control.h"
#include "calibration.h"
#include "offline_queue.h"
#if __has_include("secrets.h")
#include "secrets.h"
#else
#include "secrets.example.h"
#endif
#ifndef HYDROMATE_BLE_POP
#define HYDROMATE_BLE_POP ""  // código de la torre; vacío: se genera uno y se guarda en NVS (D86)
#endif
#ifndef HYDROMATE_API_URL
#define HYDROMATE_API_URL ""  // vacío: https://<MQTT_HOST>:9443 (alta automática de la torre, D86)
#endif
// No HTTPClient: with Bluetooth it overflows IRAM (1.2 KB); one hand-written POST is enough.
#include <mbedtls/sha256.h>

// Derived from Documentos PDC/tests/PruebaSensores1.ino. Outputs: recirculation pump, alarm and
// the four dosing valves (A/B/pH Up/pH Down), all owned by the safety task.
constexpr uint8_t TEMP_PIN = 4, FLOAT_PIN = 27;
// Uncalibrated pH line from the earlier sensor test. Used for telemetry only until CAL PH SAVE;
// automatic dosing never uses it (ph_cal="default").
constexpr float PH_M = -5.579f, PH_B = 14.066f;
constexpr unsigned long SAMPLE_MS = HYDROMATE_PERIODIC_MS, RETRY_MS = 5000;
constexpr uint64_t RANGE_SIZE = 100;
OneWire oneWire(TEMP_PIN);
DallasTemperature temperatureSensor(&oneWire);
BH1750 lightSensor;
Adafruit_ADS1115 ads;
Preferences storage;
typedef hydromate::QueueIndex<HYDROMATE_QUEUE_SLOTS> QueueIndexType;
// On the heap, created by queueBegin(): a Bluetooth setup boot never creates it and gives those
// ~33 KB to the Bluetooth stack (with the index in RAM it had 8 KB left and answered nothing).
QueueIndexType* queueIndex = nullptr;
// A macro, not a function: a function here would move the Arduino prototypes above the types they use.
#define queuedCount() (queueIndex ? queueIndex->size() : size_t(0))
const char* const QUEUE_PATH = "/queue.bin";
WiFiClient plain;
WiFiClientSecure secure;
PubSubClient mqtt;
bool adsReady = false, lightReady = false, halted = false;
uint64_t nextSequence = 0, limitSequence = 0, pendingSequence = 0;
String pending, telemetryTopic, ackTopic, commandTopic, controlTopic, resultTopic;
// D86: identity of this tower. deviceId = DEVICE_ID of secrets.h or "hydromate-" + MAC; blePop =
// HYDROMATE_BLE_POP or a code generated once (NVS); MQTT user/password come from the server.
String deviceId, blePop, mqttUser, mqttPass;
bool legacyPending = false; // NVS pending written by firmware before D81
String sampleRequestId, lastRequestId;
time_t sampleRequestExpires = 0;
unsigned long requestStarted = 0, conversionStarted = 0, lastSensorPoll = 0;
unsigned long waterCandidateSince = 0;
bool converting = false, waterCandidate = false, waterStable = false, haveSnapshot = false;
bool haveBaseline = false;
float latestTemperature = NAN;
unsigned eventChanges = 0;
hydromate::Snapshot current, baseline;
unsigned long lastSample = 0, lastRetry = 0, lastConnect = 0;
unsigned long lastWifiRetry = 0;
int lastWifiStatus = -1;
// Written by the safety task, read by loop() for logging only.
volatile hydromate::PumpState pumpState = hydromate::PumpState::BLOCKED_LOW_LEVEL;
volatile bool sensorFault = false, alarmOn = false;
hydromate::PumpState loggedPumpState = hydromate::PumpState::CYCLE_OFF;
bool loggedAlarm = true;

// ---- Dosing (D80) ----
constexpr uint8_t DOSE_PINS[hydromate::DOSE_CHANNELS] = {
    HYDROMATE_DOSE_PIN_A, HYDROMATE_DOSE_PIN_B, HYDROMATE_DOSE_PIN_PH_UP, HYDROMATE_DOSE_PIN_PH_DOWN};
constexpr uint32_t SERVO_HZ = 50, SERVO_BITS = 14, SERVO_PERIOD_US = 20000;
constexpr uint32_t SERVO_OPEN_US[hydromate::DOSE_CHANNELS] = {
    HYDROMATE_SERVO_OPEN_US_A, HYDROMATE_SERVO_OPEN_US_B, HYDROMATE_SERVO_OPEN_US_PH_UP, HYDROMATE_SERVO_OPEN_US_PH_DOWN};
Preferences doseStore; // used only by the safety task after setup()
Preferences calStore;  // used only by loop()
hydromate::PhCalibration phCal;
hydromate::TdsCalibration tdsCal;
float lastPhVolts = NAN, lastTdsRawPpm = NAN; // raw values for CAL commands
float phPointVolts[2] = {NAN, NAN}, phPointRef[2] = {NAN, NAN};
String serialLine;
// Tower lamp: not a safety output, so loop() owns it. Mode lives in RAM; a reset returns to AUTO.
hydromate::LightMode lightMode = hydromate::LightMode::AUTO;
hydromate::LightState lightState = hydromate::LightState::NO_CLOCK;
bool lightLoggedOnce = false;
void updateLights();
void printLights();

// loop() -> safety task: latest readings and operator requests. Guarded by `shared`.
portMUX_TYPE shared = portMUX_INITIALIZER_UNLOCKED;
struct DoseReadings { float ph = NAN, tds = NAN; bool phValid = false, tdsValid = false;
                      bool phCal = false, tdsCal = false; unsigned long readAt = 0; } doseReadings;
// `ticket` identifies a remote command (D83); 0 = serial/bench request.
struct DoseRequests { int manualChannel = hydromate::DOSE_NONE; unsigned long manualMs = 0;
                      bool reset = false; int autoMode = -1; unsigned long pauseMs = 0; bool resume = false;
                      unsigned long ticket = 0; } doseRequests;
// safety task -> loop(): status for logs and telemetry.
struct DoseStatus { hydromate::DosePhase phase = hydromate::DosePhase::IDLE;
                    hydromate::DoseBlock block = hydromate::DoseBlock::NONE;
                    hydromate::DoseFault fault = hydromate::DoseFault::NONE;
                    int channel = hydromate::DOSE_NONE; bool autoOn = false, pendingB = false, manualRejected = false;
                    unsigned char pulses[hydromate::DOSE_CHANNELS] = {0, 0, 0, 0};
                    unsigned long since = 0;
                    unsigned long appliedTicket = 0, manualTicket = 0;  // remote command bookkeeping
                    hydromate::DoseBlock manualResult = hydromate::DoseBlock::NONE; } doseStatus, loggedDose;
bool doseLoggedOnce = false;

class NvsJournal : public hydromate::DoseJournal {
 public:
  bool markInProgress(int channel) override { return doseStore.putChar("inprog", channel) == 1; }
  bool clearInProgress() override { return doseStore.putChar("inprog", -1) == 1; }
  bool savePendingB(bool pending) override { return doseStore.putBool("pendb", pending) == 1; }
  bool saveDaily(long day, const unsigned char* pulses) override {
    return doseStore.putLong("day", day) == sizeof(int32_t) &&
           doseStore.putBytes("pulses", pulses, hydromate::DOSE_CHANNELS) == hydromate::DOSE_CHANNELS;
  }
};

void servoWrite(uint8_t pin, uint32_t us) {
  // us = 0 stops the pulses (servo unpowered in position).
  ledcWrite(pin, us * ((1UL << SERVO_BITS) - 1) / SERVO_PERIOD_US);
}

long long clockEpoch() {
  time_t now = time(nullptr);
  return now >= 1704067200 ? static_cast<long long>(now) : 0;
}

hydromate::DoseConfig doseConfig() {
  hydromate::DoseConfig c;
  c.phTarget = HYDROMATE_PH_TARGET; c.phBand = HYDROMATE_PH_BAND;
  c.tdsTarget = HYDROMATE_TDS_TARGET; c.tdsBand = HYDROMATE_TDS_BAND;
  c.pulseMs[hydromate::DOSE_A] = c.pulseMs[hydromate::DOSE_B] = HYDROMATE_DOSE_PULSE_NUTRIENT_MS;
  c.pulseMs[hydromate::DOSE_PH_UP] = c.pulseMs[hydromate::DOSE_PH_DOWN] = HYDROMATE_DOSE_PULSE_PH_MS;
  c.maxOpenMs = HYDROMATE_DOSE_MAX_OPEN_MS; c.servoMoveMs = HYDROMATE_SERVO_MOVE_MS;
  c.abGapMs = HYDROMATE_DOSE_AB_GAP_MS; c.mixMs = HYDROMATE_DOSE_MIX_MS;
  c.pumpPrimeMs = HYDROMATE_DOSE_PUMP_PRIME_MS; c.reversalLockMs = HYDROMATE_DOSE_REVERSAL_LOCK_MS;
  c.maxReadingAgeMs = HYDROMATE_DOSE_MAX_READING_AGE_MS;
  c.maxPulsesPerDay[hydromate::DOSE_A] = c.maxPulsesPerDay[hydromate::DOSE_B] = HYDROMATE_DOSE_MAX_NUTRIENT_PER_DAY;
  c.maxPulsesPerDay[hydromate::DOSE_PH_UP] = c.maxPulsesPerDay[hydromate::DOSE_PH_DOWN] = HYDROMATE_DOSE_MAX_PH_PER_DAY;
  c.noResponseLimit = HYDROMATE_DOSE_NO_RESPONSE_LIMIT;
  c.phMinEffect = HYDROMATE_DOSE_PH_MIN_EFFECT; c.tdsMinEffect = HYDROMATE_DOSE_TDS_MIN_EFFECT;
  return c;
}

// Owns the pump, alarm and dosing valve pins. Runs in its own FreeRTOS task with higher priority
// than loop(), so Wi-Fi/TLS/MQTT waits never delay a low-level shutdown or a valve closing.
// Without a hardware NOR this task is the only low-level cut-off, so it is under the task watchdog.
void safetyTask(void*) {
  bool watched = esp_task_wdt_add(nullptr) == ESP_OK;
  if (!watched) Serial.println("SAFETY_WDT_FAIL: tarea de seguridad sin watchdog");
  hydromate::PumpController pump({HYDROMATE_PUMP_RESTART_DELAY_MS, HYDROMATE_PUMP_ON_MS, HYDROMATE_PUMP_OFF_MS});
  NvsJournal journal;
  hydromate::DosingController dosing(doseConfig(), journal);
  {
    unsigned char pulses[hydromate::DOSE_CHANNELS] = {0, 0, 0, 0};
    doseStore.getBytes("pulses", pulses, hydromate::DOSE_CHANNELS);
    dosing.restore(doseStore.getChar("inprog", -1), doseStore.getBool("pendb", false),
                   doseStore.getLong("day", -1), pulses);
    dosing.setAuto(doseStore.getBool("auto", false));
  }
  int commanded = hydromate::DOSE_NONE;               // valve currently commanded open
  unsigned long movedAt[hydromate::DOSE_CHANNELS] = {0, 0, 0, 0};
  bool pulsing[hydromate::DOSE_CHANNELS] = {true, true, true, true};
  bool candidate = digitalRead(FLOAT_PIN) == LOW, water = false;
  unsigned long candidateSince = millis();
  for (;;) {
    unsigned long now = millis();
    bool raw = digitalRead(FLOAT_PIN) == LOW;
    if (raw != candidate) { candidate = raw; candidateSince = now; }
    // Losing water acts at once; regaining it must hold for the debounce time.
    if (!candidate) water = false;
    else if (now - candidateSince >= HYDROMATE_WATER_DEBOUNCE_MS) water = true;
    DoseReadings readings; DoseRequests requests;
    portENTER_CRITICAL(&shared);
    readings = doseReadings; requests = doseRequests; doseRequests = DoseRequests();
    portEXIT_CRITICAL(&shared);
    // Remote pump commands only stop the pump or hand the decision back to the local logic.
    if (requests.pauseMs) pump.pause(now, requests.pauseMs);
    if (requests.resume) pump.resume();
    bool run = HYDROMATE_PUMP_ENABLED && pump.update(now, water);
    digitalWrite(HYDROMATE_PUMP_PIN, run ? HIGH : LOW);

    int open = hydromate::DOSE_NONE;
    bool manualRejected = false;
    if (HYDROMATE_DOSING_ENABLED) {
      if (requests.reset) dosing.clearFault();
      if (requests.autoMode >= 0) {
        dosing.setAuto(requests.autoMode == 1);
        doseStore.putBool("auto", requests.autoMode == 1);
      }
      if (requests.manualChannel != hydromate::DOSE_NONE)
        manualRejected = !dosing.requestManual(requests.manualChannel, requests.manualMs, requests.ticket);
      hydromate::DoseInputs in;
      in.now = now; in.epoch = clockEpoch(); in.water = water; in.pumpRunning = run;
      in.pumpRunningMs = run ? now - pump.since() : 0;
      in.phValid = readings.phValid; in.tdsValid = readings.tdsValid;
      in.ph = readings.ph; in.tds = readings.tds;
      in.readingAgeMs = readings.readAt ? now - readings.readAt : ULONG_MAX;
      in.phCalibrated = readings.phCal; in.tdsCalibrated = readings.tdsCal;
      open = dosing.update(in);
      for (int i = 0; i < hydromate::DOSE_CHANNELS; ++i) {
        bool wantOpen = i == open, wasOpen = i == commanded;
        if (HYDROMATE_SERVO_CONTINUOUS) {
          // Abrir = pulso fijo contra la liga; cerrar = soltar (sin pulsos) y la liga regresa.
          if (wantOpen != wasOpen) servoWrite(DOSE_PINS[i], wantOpen ? SERVO_OPEN_US[i] : 0);
          continue;
        }
        if (wantOpen != wasOpen || !pulsing[i] && wantOpen) {
          servoWrite(DOSE_PINS[i], wantOpen ? HYDROMATE_SERVO_OPEN_US : HYDROMATE_SERVO_CLOSED_US);
          movedAt[i] = now; pulsing[i] = true;
        } else if (!HYDROMATE_SERVO_HOLD && pulsing[i] && !wantOpen && now - movedAt[i] >= HYDROMATE_SERVO_MOVE_MS) {
          servoWrite(DOSE_PINS[i], 0);
          pulsing[i] = false;
        }
      }
      commanded = open;
      DoseStatus status;
      status.phase = dosing.phase(); status.block = dosing.block(); status.fault = dosing.fault();
      status.channel = dosing.phase() == hydromate::DosePhase::IDLE ? hydromate::DOSE_NONE : dosing.channel();
      status.autoOn = dosing.autoEnabled(); status.pendingB = dosing.pendingB();
      status.manualRejected = manualRejected; status.since = dosing.phaseSince();
      status.manualTicket = dosing.manualTicket(); status.manualResult = dosing.manualResult();
      for (int i = 0; i < hydromate::DOSE_CHANNELS; ++i) status.pulses[i] = dosing.pulsesToday(i);
      portENTER_CRITICAL(&shared);
      bool keepRejected = doseStatus.manualRejected;
      unsigned long applied = doseStatus.appliedTicket;
      doseStatus = status; doseStatus.manualRejected = manualRejected || keepRejected;
      doseStatus.appliedTicket = applied;
      portEXIT_CRITICAL(&shared);
    }

    bool alarm = !water || sensorFault || halted ||
                 (HYDROMATE_DOSING_ENABLED && dosing.fault() != hydromate::DoseFault::NONE);
    digitalWrite(HYDROMATE_ALARM_PIN, alarm ? HIGH : LOW);
    pumpState = pump.state(); alarmOn = alarm;
    if (requests.ticket) {
      // The command was applied in this cycle; loop() answers it with the resulting state.
      portENTER_CRITICAL(&shared);
      doseStatus.appliedTicket = requests.ticket;
      portEXIT_CRITICAL(&shared);
    }
    if (watched) esp_task_wdt_reset();
    vTaskDelay(pdMS_TO_TICKS(HYDROMATE_SAFETY_PERIOD_MS));
  }
}

void halt(const char* reason) {
  halted = true;
  Serial.printf("HALT: %s. Revisar antes de reiniciar.\n", reason);
}

bool reserveRange() {
  uint64_t start = storage.getULong64("limit", 1);
  if (start == 0 || start > 9223372036854775807ULL - RANGE_SIZE) return false;
  uint64_t end = start + RANGE_SIZE;
  if (storage.putULong64("limit", end) != sizeof(uint64_t)) return false;
  nextSequence = start;
  limitSequence = end;
  return true;
}

// ---- Offline queue (D81): fixed 128-byte slots with CRC in one LittleFS file ----
bool queueReadSlot(uint16_t slot, hydromate::SampleRecord& record) {
  File file = LittleFS.open(QUEUE_PATH, "r");
  if (!file || !file.seek(static_cast<uint32_t>(slot) * hydromate::SLOT_SIZE)) return false;
  uint8_t data[hydromate::SLOT_SIZE];
  bool ok = file.read(data, sizeof(data)) == sizeof(data) && hydromate::decodeSlot(data, record);
  file.close();
  return ok;
}

bool queueWriteSlot(uint16_t slot, const uint8_t* data, size_t length) {
  File file = LittleFS.open(QUEUE_PATH, "r+");
  if (!file || !file.seek(static_cast<uint32_t>(slot) * hydromate::SLOT_SIZE)) return false;
  bool ok = file.write(data, length) == length;
  file.close(); // LittleFS commits on close: a power cut leaves the old or the new slot
  return ok;
}

bool queueRemove(uint64_t sequence) {
  uint16_t slot;
  if (!queueIndex) return false;
  if (!queueIndex->remove(sequence, &slot)) return false;
  uint8_t freeMark = hydromate::SLOT_FREE;
  return queueWriteSlot(slot, &freeMark, 1);
}

// Opens (or creates) the queue file and rebuilds the RAM index from the valid slots.
bool queueBegin() {
  if (!LittleFS.begin(true)) return false;
  if (!LittleFS.exists(QUEUE_PATH)) {
    File file = LittleFS.open(QUEUE_PATH, "w");
    if (!file) return false;
    uint8_t zero[hydromate::SLOT_SIZE] = {0};
    for (size_t i = 0; i < HYDROMATE_QUEUE_SLOTS; ++i)
      if (file.write(zero, sizeof(zero)) != sizeof(zero)) { file.close(); return false; }
    file.close();
  }
  File file = LittleFS.open(QUEUE_PATH, "r");
  if (!file || file.size() != HYDROMATE_QUEUE_SLOTS * hydromate::SLOT_SIZE) return false;
  if (!queueIndex) queueIndex = new (std::nothrow) QueueIndexType();
  if (!queueIndex) return false;
  queueIndex->clear();
  uint8_t data[hydromate::SLOT_SIZE];
  unsigned corrupt = 0;
  for (uint16_t slot = 0; slot < HYDROMATE_QUEUE_SLOTS; ++slot) {
    if (file.read(data, sizeof(data)) != sizeof(data)) { file.close(); return false; }
    hydromate::SampleRecord record;
    if (hydromate::decodeSlot(data, record))
      queueIndex->insert(record.sequence, slot, hydromate::kindOf(record), record.dropped);
    else if (data[0] != hydromate::SLOT_FREE) ++corrupt;
  }
  file.close();
  Serial.printf("QUEUE slots=%u queued=%u corrupt=%u\n", static_cast<unsigned>(HYDROMATE_QUEUE_SLOTS),
                static_cast<unsigned>(queuedCount()), corrupt);
  return true;
}

// Writes a new sample; when full, evicts by priority and carries the loss count forward.
bool queueAppend(hydromate::SampleRecord& record) {
  uint16_t lost = 0;
  if (!queueIndex) return false;
  while (queueIndex->full()) {
    QueueIndexType::Entry victim;
    if (!queueIndex->victim(victim, pending.isEmpty() ? 0 : pendingSequence)) return false;
    if (!queueRemove(victim.sequence)) return false;
    lost += 1 + victim.dropped;
    Serial.printf("QUEUE_EVICT sequence=%llu kind=%u\n", victim.sequence, victim.kind);
  }
  record.dropped += lost;
  int slot = queueIndex->freeSlot();
  if (slot < 0) return false;
  uint8_t data[hydromate::SLOT_SIZE];
  hydromate::encodeSlot(record, data);
  if (!queueWriteSlot(static_cast<uint16_t>(slot), data, sizeof(data))) return false;
  return queueIndex->insert(record.sequence, static_cast<uint16_t>(slot), hydromate::kindOf(record), record.dropped);
}

const char* const MODE_NAMES[] = {"startup", "periodic_poc", "sensor_change", "requested"};
const char* const SOURCE_NAMES[] = {"real", "invalid", "unavailable"};
const char* const CAL_NAMES[] = {"default", "current", "expired"};

// Rebuilds the v3 JSON from a stored record. Same record -> same bytes, on every retry.
String recordJson(const hydromate::SampleRecord& r) {
  JsonDocument doc;
  doc["message_version"] = 3;
  doc["device_id"] = deviceId;
  doc["sequence"] = r.sequence;
  auto reasons = doc["reason"].to<JsonArray>();
  reasons.add(MODE_NAMES[r.mode]);
  if (r.mode == hydromate::MODE_REQUESTED) reasons.add(String("request:") + r.requestId);
  if (r.changes & hydromate::WATER) reasons.add("water_change");
  if (r.changes & hydromate::LIGHT) reasons.add("light_change");
  if (r.changes & hydromate::PH) reasons.add("ph_change");
  if (r.changes & hydromate::TEMPERATURE) reasons.add("temperature_change");
  if (r.changes & hydromate::TDS) reasons.add("tds_change");
  if (r.changes & hydromate::SENSOR_STATE) reasons.add("sensor_state_change");
  if (r.changes & hydromate::ACTUATOR) reasons.add("actuator_change");
  if (r.dropped) reasons.add(String("queue_dropped:") + r.dropped);
  doc["water_present"] = static_cast<bool>(r.water);
  auto sources = doc["sources"].to<JsonObject>();
  static const char* const keys[] = {"temperature_c", "light_lux", "ph", "tds_ppm"};
  for (int i = 0; i < hydromate::SENSOR_COUNT; ++i) {
    if (r.source[i] == hydromate::SRC_REAL) doc[keys[i]] = r.centi[i] / 100.0;
    else doc[keys[i]] = nullptr;
    sources[keys[i]] = SOURCE_NAMES[r.source[i] <= 2 ? r.source[i] : 2];
  }
  sources["water_present"] = "real";
  doc["ec_us_cm"] = nullptr; // No independent EC probe/driver selected; do not infer EC from ppm.
  sources["ec_us_cm"] = "unavailable";
  if (r.capturedAt) {
    time_t acquired = r.capturedAt;
    struct tm utc;
    gmtime_r(&acquired, &utc);
    char timestamp[21];
    strftime(timestamp, sizeof(timestamp), "%Y-%m-%dT%H:%M:%SZ", &utc);
    doc["captured_at"] = timestamp;
  } else doc["captured_at"] = nullptr;
  if (r.hasActuators) {
    auto a = doc["actuators"].to<JsonObject>();
    a["pump"] = hydromate::pumpStateName(static_cast<hydromate::PumpState>(r.pump));
    a["alarm"] = static_cast<bool>(r.alarm);
    a["dosing_enabled"] = static_cast<bool>(r.dosingEnabled);
    a["dosing_auto"] = static_cast<bool>(r.dosingAuto);
    a["dosing_phase"] = hydromate::dosePhaseName(static_cast<hydromate::DosePhase>(r.phase));
    a["dosing_channel"] = hydromate::doseChannelName(r.channel);
    a["dosing_block"] = hydromate::doseBlockName(static_cast<hydromate::DoseBlock>(r.block));
    a["dosing_fault"] = hydromate::doseFaultName(static_cast<hydromate::DoseFault>(r.fault));
    a["pending_b"] = static_cast<bool>(r.pendingB);
    auto pulses = a["pulses_today"].to<JsonArray>();
    for (int i = 0; i < 4; ++i) pulses.add(r.pulses[i]);
    a["ph_calibration"] = CAL_NAMES[r.phCal <= 2 ? r.phCal : 0];
    a["tds_calibration"] = CAL_NAMES[r.tdsCal <= 2 ? r.tdsCal : 0];
  }
  String json;
  serializeJson(doc, json);
  return json;
}

// Puts the next record to send (requested first, else oldest) in `pending`.
void loadNextPending() {
  QueueIndexType::Entry entry;
  if (!queueIndex) return;
  while (pending.isEmpty() && queueIndex->next(entry)) {
    hydromate::SampleRecord record;
    if (queueReadSlot(entry.slot, record) && record.sequence == entry.sequence) {
      pending = recordJson(record);
      pendingSequence = record.sequence;
      return;
    }
    Serial.printf("QUEUE_CORRUPT sequence=%llu: registro ilegible descartado\n", entry.sequence);
    queueRemove(entry.sequence);
  }
}

// ---- Remote control hm-control-1 (D83) ----
// One remote command at a time. The ESP32 validates it, the safety task applies it with every
// local interlock, and the answer carries the resulting state. Nothing here can turn the pump on
// against the float, open two valves, exceed the pulse cap or clear a latched fault.
struct RemoteCommand { bool active = false; String id, action; unsigned long ticket = 0, startedAt = 0; } remote;
String recentCommands[8];
size_t recentCommandNext = 0;
unsigned long nextTicket = 1;
String pendingResult;
unsigned long pendingResultAt = 0;

bool seenCommand(const char* id) {
  for (const String& known : recentCommands) if (known == id) return true;
  return false;
}

void publishCommandResult(const String& id, const char* status, const char* reason) {
  DoseStatus dose = readDoseStatus(false);
  JsonDocument doc;
  doc["v"] = "hm-control-1"; doc["id"] = id; doc["device_id"] = deviceId;
  doc["status"] = status; doc["reason"] = reason;
  doc["pump"] = hydromate::pumpStateName(pumpState);
  doc["dosing_phase"] = hydromate::dosePhaseName(dose.phase);
  doc["dosing_channel"] = hydromate::doseChannelName(dose.channel);
  doc["dosing_auto"] = dose.autoOn;
  doc["dosing_fault"] = hydromate::doseFaultName(dose.fault);
  pendingResult = "";
  serializeJson(doc, pendingResult);
  pendingResultAt = millis();
  Serial.printf("CONTROL_RESULT id=%s status=%s reason=%s uptime_ms=%lu\n", id.c_str(), status, reason, millis());
}

void handleControl(byte* data, unsigned int length) {
  JsonDocument command;
  if (length > 512 || deserializeJson(command, data, length)) return;
  const char* id = command["id"] | "";
  if (strlen(id) != 36) return;
  for (size_t i = 0; i < 36; i++) {
    bool dash = i == 8 || i == 13 || i == 18 || i == 23;
    if (dash ? id[i] != '-' : !isxdigit(static_cast<unsigned char>(id[i]))) return;
  }
  if (seenCommand(id)) return; // QoS 1 redelivery: already answered
  recentCommands[recentCommandNext] = id; recentCommandNext = (recentCommandNext + 1) % 8;
  String commandId(id);
  if (strcmp(command["v"] | "", "hm-control-1")) { publishCommandResult(commandId, "rejected", "INVALID"); return; }
  if (!HYDROMATE_REMOTE_CONTROL_ENABLED) { publishCommandResult(commandId, "rejected", "REMOTE_DISABLED"); return; }
  long long now = clockEpoch();
  if (!now) { publishCommandResult(commandId, "rejected", "CLOCK_UNSET"); return; }
  if (!command["expires_at"].is<int64_t>()) { publishCommandResult(commandId, "rejected", "INVALID"); return; }
  long long expires = command["expires_at"].as<int64_t>();
  if (expires <= now || expires > now + 35) { publishCommandResult(commandId, "rejected", "EXPIRED"); return; }
  if (remote.active) { publishCommandResult(commandId, "rejected", "BUSY"); return; }
  if (halted) { publishCommandResult(commandId, "rejected", "HALTED"); return; }
  const char* action = command["action"] | "";
  DoseRequests request;
  request.ticket = nextTicket++;
  if (!strcmp(action, "pump_pause")) {
    long seconds = command["seconds"] | 0L;
    if (!HYDROMATE_PUMP_ENABLED) { publishCommandResult(commandId, "rejected", "PUMP_DISABLED"); return; }
    if (seconds < 10 || seconds > 1800) { publishCommandResult(commandId, "rejected", "INVALID"); return; }
    request.pauseMs = static_cast<unsigned long>(seconds) * 1000UL;
  } else if (!strcmp(action, "pump_resume")) {
    request.resume = true;
  } else if (!strcmp(action, "dosing_auto")) {
    if (!command["enabled"].is<bool>()) { publishCommandResult(commandId, "rejected", "INVALID"); return; }
    if (!HYDROMATE_DOSING_ENABLED) { publishCommandResult(commandId, "rejected", "DOSING_DISABLED"); return; }
    request.autoMode = command["enabled"].as<bool>() ? 1 : 0;
  } else if (!strcmp(action, "dose_pulse")) {
    long ms = command["ms"] | 0L;
    request.manualChannel = parseChannel(String(command["channel"] | ""));
    if (!HYDROMATE_DOSING_ENABLED) { publishCommandResult(commandId, "rejected", "DOSING_DISABLED"); return; }
    if (request.manualChannel == hydromate::DOSE_NONE || ms < 100 || ms > static_cast<long>(HYDROMATE_DOSE_MAX_OPEN_MS)) {
      publishCommandResult(commandId, "rejected", "INVALID"); return;
    }
    request.manualMs = static_cast<unsigned long>(ms);
  } else { publishCommandResult(commandId, "rejected", "INVALID"); return; }
  portENTER_CRITICAL(&shared);
  doseRequests.ticket = request.ticket;
  if (request.pauseMs) doseRequests.pauseMs = request.pauseMs;
  if (request.resume) doseRequests.resume = true;
  if (request.autoMode >= 0) doseRequests.autoMode = request.autoMode;
  if (request.manualChannel != hydromate::DOSE_NONE) {
    doseRequests.manualChannel = request.manualChannel; doseRequests.manualMs = request.manualMs;
  }
  portEXIT_CRITICAL(&shared);
  remote.active = true; remote.id = commandId; remote.action = action;
  remote.ticket = request.ticket; remote.startedAt = millis();
  Serial.printf("CONTROL id=%s action=%s ticket=%lu\n", id, action, request.ticket);
}

// Answers the active command once the safety task applied it, and (re)sends the answer.
void serviceRemoteCommand() {
  if (remote.active) {
    DoseStatus s = readDoseStatus(false);
    if (s.appliedTicket == remote.ticket) {
      if (remote.action == "dose_pulse") {
        if (s.manualTicket == remote.ticket) {
          bool started = s.manualResult == hydromate::DoseBlock::NONE;
          publishCommandResult(remote.id, started ? "accepted" : "rejected",
                               started ? "STARTED" : hydromate::doseBlockName(s.manualResult));
          remote.active = false;
        }
      } else {
        bool paused = remote.action == "pump_pause";
        // A pause shows PAUSED, or BLOCKED_LOW_LEVEL when the float already stopped the pump.
        publishCommandResult(remote.id, "accepted",
                             paused && pumpState != hydromate::PumpState::PAUSED ? "LOW_LEVEL" : "APPLIED");
        remote.active = false;
      }
    }
    if (remote.active && millis() - remote.startedAt > 2000) {
      publishCommandResult(remote.id, "rejected", "SAFETY_TIMEOUT");
      remote.active = false;
    }
  }
  if (!pendingResult.isEmpty() && mqtt.connected()) {
    if (mqtt.publish(resultTopic.c_str(), pendingResult.c_str(), false)) pendingResult = "";
  }
  // The command expires in 30 s on the server; an answer older than that is useless.
  if (!pendingResult.isEmpty() && millis() - pendingResultAt > 30000) pendingResult = "";
}

void received(char* topic, byte* data, unsigned int length) {
  if (String(topic) == controlTopic) {
    if (!MQTT_TLS && !HYDROMATE_ALLOW_PLAIN_LAN) return;
    handleControl(data, length);
    return;
  }
  if (String(topic) == commandTopic) {
    if (length>512 || !MQTT_TLS && !HYDROMATE_ALLOW_PLAIN_LAN) return;
    JsonDocument command;
    if (deserializeJson(command,data,length) || strcmp(command["action"] | "","measure")) return;
    const char* id=command["request_id"] | "";
    if (strlen(id)!=36 || !command["expires_at"].is<int64_t>()) return;
    for (size_t i=0;i<36;i++) {
      bool dash=i==8 || i==13 || i==18 || i==23;
      if (dash ? id[i]!='-' : !isxdigit(static_cast<unsigned char>(id[i]))) return;
    }
    time_t expires=command["expires_at"].as<int64_t>(), now=time(nullptr);
    if (expires<=now || expires>now+35 || lastRequestId==id || sampleRequestId==id) return;
    sampleRequestId=id; sampleRequestExpires=expires; requestStarted=millis();
    temperatureSensor.requestTemperatures(); conversionStarted=requestStarted; converting=true;
    lastRetry=millis()-RETRY_MS;
    Serial.println("SAMPLE_REQUEST received; awaiting fresh sensor acquisition");
    return;
  }
  if (String(topic) != ackTopic || pending.isEmpty()) return;
  JsonDocument ack;
  if (deserializeJson(ack, data, length) || !ack["sequence"].is<uint64_t>()) return;
  if (ack["sequence"].as<uint64_t>() != pendingSequence) return;
  const char* status = ack["status"] | "";
  if (strcmp(status, "stored") == 0) {
    // Remove only after API persistence confirmation. Re-delivery remains identical.
    bool removed = legacyPending ? storage.remove("pending") : queueRemove(pendingSequence);
    if (!removed) { halt("No se pudo retirar la muestra de la cola"); return; }
    legacyPending = false;
    Serial.printf("STORED sequence=%llu queued=%u uptime_ms=%lu\n", pendingSequence,
                  static_cast<unsigned>(queuedCount()), millis());
    pending = "";
    loadNextPending();
    lastRetry = millis() - RETRY_MS; // drain the backlog without waiting for the retry period
  } else if (strcmp(status, "rejected") == 0 || strcmp(status, "conflict") == 0) {
    // One disputed sample used to halt all telemetry for good (07/12/2026: sequence 1801). It is
    // still never renumbered: it goes aside whole (serial + NVS "quarantine", the last one) and the
    // queue carries on. `QUEUE QUARANTINE` prints it again.
    Serial.printf("QUARANTINE status=%s sequence=%llu: muestra apartada sin renumerar; la cola sigue\n",
                  status, pendingSequence);
    Serial.println(pending);
    String kept = String("{\"status\":\"") + status + "\",\"sample\":" + pending + "}";
    if (storage.putString("quarantine", kept) == 0) Serial.println("QUARANTINE_NVS_FAIL: solo queda la copia de arriba");
    bool removed = legacyPending ? storage.remove("pending") : queueRemove(pendingSequence);
    if (!removed) { halt("No se pudo apartar la muestra en conflicto"); return; }
    legacyPending = false;
    pending = "";
    loadNextPending();
    lastRetry = millis() - RETRY_MS;
  }
}

float readVoltage(uint8_t channel, adsGain_t gain) {
  if (!adsReady) return NAN;
  ads.setGain(gain);
  ads.readADC_SingleEnded(channel); // Discard first conversion after mux/gain switch.
  float readings[9];
  for (int i=0;i<9;i++) readings[i]=ads.computeVolts(ads.readADC_SingleEnded(channel));
  return hydromate::median(readings,9);
}

void updateTemperature(unsigned long now) {
  if (converting && now-conversionStarted>=200) {
    float temp=temperatureSensor.getTempCByIndex(0);
    latestTemperature=isfinite(temp) && temp!=DEVICE_DISCONNECTED_C && temp>=0 && temp<=50 ? temp : NAN;
    converting=false;
  }
  if (!converting && now-conversionStarted>=1000) {
    temperatureSensor.requestTemperatures(); conversionStarted=now; converting=true;
  }
}

void readSensors() {
  Wire.beginTransmission(0x48);
  bool adcPresent=Wire.endTransmission()==0;
  if (adcPresent && !adsReady) adsReady=ads.begin(0x48,&Wire);
  if (!adcPresent) adsReady=false;
  current.temperature=latestTemperature;
  float lux=lightReady ? lightSensor.readLightLevel() : NAN;
  current.light=isfinite(lux) && lux>=0 && lux<=100000 ? lux : NAN;
  float voltage=readVoltage(0,GAIN_TWOTHIRDS);
  bool phCalibrated=isfinite(phCal.slope);
  float ph=phCalibrated ? hydromate::phFromVolts(phCal,voltage) : PH_M*voltage+PH_B;
  bool voltageOk=isfinite(voltage) && voltage>0.05f && voltage<3.3f;
  lastPhVolts=voltageOk ? voltage : NAN;
  current.ph=voltageOk && ph>=0 && ph<=14 ? ph : NAN;
  float tdsVoltage=HYDROMATE_TDS_SENSOR_ENABLED ? readVoltage(HYDROMATE_TDS_ADC_CHANNEL,GAIN_ONE) : NAN;
  float compensation=isfinite(current.temperature) ? current.temperature : HYDROMATE_TDS_REFERENCE_TEMPERATURE_C;
  float factor=isfinite(tdsCal.factor) ? tdsCal.factor : HYDROMATE_TDS_CALIBRATION_FACTOR;
  lastTdsRawPpm=hydromate::tdsFromVoltage(tdsVoltage,compensation,1.0f);
  current.tds=hydromate::tdsFromVoltage(tdsVoltage,compensation,factor);
  current.water=waterStable;
  haveSnapshot=true;
  // Dosing needs measured temperature: TDS at the 25 °C reference is not good enough to act on.
  long long epoch=clockEpoch();
  portENTER_CRITICAL(&shared);
  doseReadings.ph=current.ph; doseReadings.phValid=isfinite(current.ph);
  doseReadings.tds=current.tds; doseReadings.tdsValid=isfinite(current.tds) && isfinite(current.temperature);
  doseReadings.phCal=hydromate::calibrationCurrent(phCal.at,epoch,HYDROMATE_PH_CAL_MAX_AGE_S);
  doseReadings.tdsCal=hydromate::calibrationCurrent(tdsCal.at,epoch,HYDROMATE_TDS_CAL_MAX_AGE_S);
  doseReadings.readAt=millis();
  portEXIT_CRITICAL(&shared);
  if (haveBaseline) {
    hydromate::Thresholds limits;
    limits.light=HYDROMATE_LIGHT_CHANGE_LUX; limits.lightRelative=HYDROMATE_LIGHT_CHANGE_RATIO;
    limits.ph=HYDROMATE_PH_CHANGE; limits.temperature=HYDROMATE_TEMPERATURE_CHANGE_C;
    limits.tds=HYDROMATE_TDS_CHANGE_PPM; limits.tdsRelative=HYDROMATE_TDS_CHANGE_RATIO;
    eventChanges|=hydromate::changes(baseline,current,limits);
  }
}

void sample(uint8_t mode, unsigned changes, const String& requestId) {
  bool tempValid=isfinite(current.temperature), lightValid=isfinite(current.light);
  bool phValid=isfinite(current.ph), tdsValid=isfinite(current.tds);
  if (!tempValid || !lightValid || !phValid || HYDROMATE_TDS_SENSOR_ENABLED && !tdsValid)
    Serial.println("SENSOR_INVALID: muestra parcial; campos afectados null, nunca cero inventado");
  if (tdsValid && !tempValid) Serial.println("TDS_REFERENCE_TEMP c=25.00; sin compensacion termica medida");
  if (nextSequence >= limitSequence && !reserveRange()) { halt("No se pudo reservar secuencia"); return; }
  hydromate::SampleRecord record;
  record.sequence = nextSequence++;
  record.capturedAt = static_cast<uint32_t>(clockEpoch());
  record.mode = mode;
  record.changes = static_cast<uint8_t>(changes);
  if (mode == hydromate::MODE_REQUESTED) strncpy(record.requestId, requestId.c_str(), 36);
  record.water = current.water;
  auto sensor = [&](int index, float value, bool valid, bool available) {
    record.centi[index] = valid ? static_cast<int32_t>(lround(static_cast<double>(value) * 100.0)) : 0;
    record.source[index] = valid ? hydromate::SRC_REAL : (available ? hydromate::SRC_INVALID : hydromate::SRC_UNAVAILABLE);
  };
  sensor(hydromate::S_TEMPERATURE, current.temperature, tempValid, true);
  sensor(hydromate::S_LIGHT, current.light, lightValid, lightReady);
  sensor(hydromate::S_PH, current.ph, phValid, adsReady);
  sensor(hydromate::S_TDS, current.tds, tdsValid, HYDROMATE_TDS_SENSOR_ENABLED);
  fillActuators(record);
  // The sample is durable before anything is sent; the queue keeps it until ACK stored.
  if (!queueAppend(record)) { halt("No se pudo guardar la muestra en la cola LittleFS"); return; }
  if (mode == hydromate::MODE_REQUESTED) {
    if (storage.putString("lastreq",requestId)!=requestId.length()) { halt("No se pudo guardar solicitud NVS"); return; }
    lastRequestId=requestId;
  }
  baseline=current; haveBaseline=true; eventChanges=0; lastSample=millis();
  Serial.printf("SAMPLE sequence=%llu mode=%s queued=%u dropped=%u uptime_ms=%lu\n", record.sequence, MODE_NAMES[mode],
                static_cast<unsigned>(queuedCount()), record.dropped, millis());
  // A requested sample jumps ahead of the backlog; the one in flight is resent later unchanged.
  if (mode == hydromate::MODE_REQUESTED && !legacyPending) pending = "";
  loadNextPending();
  lastRetry = millis() - RETRY_MS;
}

// ---- Wi-Fi alta por Bluetooth (D61) ----
// Espressif "ESP BLE Provisioning" (Android/iOS) con seguridad 1: sesión cifrada y código de
// posesión (HYDROMATE_BLE_POP en secrets.h). Orden: alta pedida > red dada por BLE > secrets.h > alta.
// Pedir alta: comando serie WIFI SETUP o mantener BOOT (GPIO0) 3 s; se reinicia en modo alta.
// Mientras dura, la bomba, la dosificación y las muestras siguen igual (Wi-Fi no las detiene).
volatile bool provisioning = false, provisioned = false, provFailed = false;
unsigned long bootPressedAt = 0;

void provEvent(arduino_event_t* e) {  // corre en otra tarea: solo banderas y mensajes
  switch (e->event_id) {
    case ARDUINO_EVENT_PROV_START: provisioning = true; Serial.println("WIFI_PROV_START: abrir la app ESP BLE Provisioning"); break;
    case ARDUINO_EVENT_PROV_CRED_RECV:
      Serial.printf("WIFI_PROV_CRED ssid=%s\n", (const char*)e->event_info.prov_cred_recv.ssid); break;  // nunca la contraseña
    case ARDUINO_EVENT_PROV_CRED_FAIL:
      provFailed = true;
      Serial.println(e->event_info.prov_fail_reason == NETWORK_PROV_WIFI_STA_AUTH_ERROR
                         ? "WIFI_PROV_FAIL contraseña incorrecta; repetir desde la app"
                         : "WIFI_PROV_FAIL red no encontrada (¿2.4 GHz?); repetir desde la app");
      break;
    case ARDUINO_EVENT_PROV_CRED_SUCCESS: provisioned = true; Serial.println("WIFI_PROV_OK conectado a la red nueva"); break;
    case ARDUINO_EVENT_PROV_END: provisioning = false; Serial.println("WIFI_PROV_END Bluetooth apagado y memoria liberada"); break;
    default: break;
  }
}

void startProvisioning() {
  if (blePop.length() < 8) {
    Serial.println("WIFI_PROV_OFF: sin codigo de la torre (8+ caracteres); no se abre Bluetooth");
    return;
  }
  static String name = String("PROV_") + deviceId;  // la app filtra por el prefijo PROV_
  static uint8_t uuid[16] = {0xb4, 0xdf, 0x5a, 0x1c, 0x3f, 0x6b, 0xf4, 0xbf, 0xea, 0x4a, 0x82, 0x03, 0x04, 0x90, 0x1a, 0x02};
  provisioning = true;
  Serial.printf("WIFI_PROV heap antes=%u\n", ESP.getFreeHeap());
  WiFiProv.beginProvision(NETWORK_PROV_SCHEME_BLE, NETWORK_PROV_SCHEME_HANDLER_FREE_BTDM, NETWORK_PROV_SECURITY_1,
                          blePop.c_str(), name.c_str(), nullptr, uuid, true);
  Serial.printf("WIFI_PROV heap despues=%u\n", ESP.getFreeHeap());
  Serial.printf("WIFI_PROV dispositivo=%s; pedir en la app el codigo de la torre (WIFI CODE lo muestra)\n", name.c_str());
}

// ---- Alta automática de la torre en el servidor (D86) ----
// Con Wi-Fi, la torre se anuncia en POST /api/devices/announce con su secreto (generado una vez,
// solo en NVS) y el hash de su código; recibe su propio usuario MQTT (= deviceId). La app, con el
// mismo código, la reclama para la cuenta del usuario. Sin respuesta, reintenta cada minuto.
bool announceNeeded = false;
bool setupBoot = false;            // this boot only serves the Bluetooth setup (see setup())
unsigned long setupSavedAt = 0;    // when the new Wi-Fi was saved in a setup boot
unsigned long lastAnnounce = 0;
bool announceTried = false;

String sha256Hex(const String& text) {
  uint8_t out[32];
  mbedtls_sha256(reinterpret_cast<const unsigned char*>(text.c_str()), text.length(), out, 0);
  char hex[65];
  for (int i = 0; i < 32; ++i) snprintf(hex + i * 2, 3, "%02x", out[i]);
  return String(hex);
}

String randomText(size_t length, const char* alphabet) {
  String out;
  size_t size = strlen(alphabet);
  for (size_t i = 0; i < length; ++i) out += alphabet[esp_random() % size];
  return out;
}

void loadIdentity() {
  if (strlen(DEVICE_ID)) deviceId = DEVICE_ID;
  else {
    uint64_t mac = ESP.getEfuseMac();  // bytes in transmission order: the last three identify the board
    char id[24];
    snprintf(id, sizeof(id), "hydromate-%02x%02x%02x", (uint8_t)(mac >> 24), (uint8_t)(mac >> 32), (uint8_t)(mac >> 40));
    deviceId = id;
  }
  if (strlen(HYDROMATE_BLE_POP) >= 8) blePop = HYDROMATE_BLE_POP;
  else {
    blePop = storage.getString("blepop", "");
    if (blePop.length() < 8) {
      blePop = randomText(8, "ABCDEFGHJKMNPQRSTUVWXYZ23456789");  // sin 0/O ni 1/I/L
      storage.putString("blepop", blePop);
    }
  }
  if (storage.getString("devsecret", "").length() != 64) storage.putString("devsecret", randomText(64, "0123456789abcdef"));
  mqttUser = storage.getString("mqttuser", "");
  mqttPass = storage.getString("mqttpass", "");
  announceNeeded = mqttPass.isEmpty();
  Serial.printf("ID torre=%s codigo=%s mqtt=%s\n", deviceId.c_str(), strlen(HYDROMATE_BLE_POP) >= 8 ? "secrets.h" : "generado (WIFI CODE)",
                mqttPass.isEmpty() ? "secrets.h" : "propio");
}

String apiBase() {
  if (strlen(HYDROMATE_API_URL)) return String(HYDROMATE_API_URL);
  return String(MQTT_TLS ? "https://" : "http://") + MQTT_HOST + (MQTT_TLS ? ":9443" : ":8000");
}

// Minimal HTTP/1.0 POST (Connection: close). Returns the status code (<0 on network errors).
int postJson(const String& url, const String& payload, String& answer) {
  int schemeEnd = url.indexOf("://");
  if (schemeEnd < 0) return -1;
  bool https = url.startsWith("https");
  int hostStart = schemeEnd + 3, pathStart = url.indexOf('/', hostStart);
  String hostPort = url.substring(hostStart, pathStart < 0 ? url.length() : pathStart);
  String path = pathStart < 0 ? "/" : url.substring(pathStart);
  int colon = hostPort.indexOf(':');
  String host = colon < 0 ? hostPort : hostPort.substring(0, colon);
  uint16_t port = colon < 0 ? (https ? 443 : 80) : hostPort.substring(colon + 1).toInt();
  WiFiClientSecure tls;
  WiFiClient lan;
  Client* client = &lan;
  // Milliseconds in core 3.x: setTimeout(6) gave up after 6 ms and every announce failed (http=-2).
  lan.setTimeout(8000);
  if (https) { tls.setCACert(MQTT_ROOT_CA); tls.setTimeout(8000); tls.setHandshakeTimeout(15); client = &tls; }
  if (!client->connect(host.c_str(), port)) {
    char reason[96] = "";
    if (https) tls.lastError(reason, sizeof(reason));
    Serial.printf("HTTP_CONNECT_FAIL host=%s port=%u tls=%d heap=%u bloque=%u error=%s\n", host.c_str(), port, https,
                  ESP.getFreeHeap(), heap_caps_get_largest_free_block(MALLOC_CAP_8BIT), reason);
    return -2;
  }
  // HTTP/1.0: the proxy then never answers with chunked encoding.
  client->print(String("POST ") + path + " HTTP/1.0\r\nHost: " + hostPort + "\r\nContent-Type: application/json\r\n"
                "Accept: application/json\r\nConnection: close\r\nContent-Length: " + payload.length() + "\r\n\r\n" + payload);
  unsigned long started = millis();
  String raw;
  while ((client->connected() || client->available()) && millis() - started < 8000) {
    while (client->available()) { raw += (char)client->read(); if (raw.length() > 4096) break; }
    delay(5);
  }
  client->stop();
  if (!raw.startsWith("HTTP/1.")) return -3;
  int status = raw.substring(9, 12).toInt();
  int bodyStart = raw.indexOf("\r\n\r\n");
  answer = bodyStart < 0 ? String() : raw.substring(bodyStart + 4);
  return status;
}

void announce() {
  JsonDocument body;
  body["device_id"] = deviceId;
  body["secret"] = storage.getString("devsecret", "");
  body["pop_hash"] = sha256Hex(deviceId + ":" + blePop);
  String payload, answer;
  serializeJson(body, payload);
  int status = postJson(apiBase() + "/api/devices/announce", payload, answer);
  if (status == 200) {
    JsonDocument doc;
    if (deserializeJson(doc, answer) || !doc["mqtt_password"].is<const char*>()) { Serial.println("ANNOUNCE_FAIL respuesta invalida"); return; }
    mqttUser = doc["mqtt_username"] | deviceId.c_str();
    mqttPass = doc["mqtt_password"].as<const char*>();
    storage.putString("mqttuser", mqttUser);
    storage.putString("mqttpass", mqttPass);
    announceNeeded = false;
    Serial.printf("ANNOUNCE_OK torre=%s vinculada=%d; el servidor activa su MQTT en ~10 s\n", deviceId.c_str(), doc["claimed"] | false);
    if (mqtt.connected()) mqtt.disconnect();  // reconecta con su propio usuario
  } else if (status == 409) {
    announceNeeded = false;
    Serial.println("ANNOUNCE_ID_TAKEN otra torre ya usa este identificador; cambiar DEVICE_ID o borrar la torre en el servidor");
  } else Serial.printf("ANNOUNCE_FAIL http=%d; reintento en 60 s\n", status);
}

void serviceAnnounce(unsigned long now, bool clockReady) {
  if (!announceNeeded || provisioning || WiFi.status() != WL_CONNECTED || !clockReady) return;
  if (announceTried && now - lastAnnounce < 60000) return;
  announceTried = true;
  lastAnnounce = now;
  // Two TLS sessions (MQTT + HTTPS) don't fit in the heap ("Generic error", 34 KB largest block):
  // drop MQTT for the moment of the announce; it reconnects on its own (with the new user).
  if (mqtt.connected() && heap_caps_get_largest_free_block(MALLOC_CAP_8BIT) < 48000) {
    Serial.println("ANNOUNCE: MQTT pausado para liberar memoria TLS");
    mqtt.disconnect();
  }
  announce();
}

void startWifi() {
  WiFi.onEvent(provEvent);
  WiFi.setAutoReconnect(true);
  bool requested = storage.getBool("wifireprov", false);
  if (requested) storage.putBool("wifireprov", false);  // una sola vez: un reinicio no lo repite
  if (HYDROMATE_BLE_PROVISIONING && requested) { Serial.println("WIFI alta pedida"); startProvisioning(); return; }
  if (storage.getBool("wifible", false)) { Serial.println("WIFI red dada por Bluetooth"); WiFi.begin(); return; }
  if (strlen(WIFI_SSID)) { Serial.println("WIFI red de secrets.h"); WiFi.begin(WIFI_SSID, WIFI_PASSWORD); return; }
  if (HYDROMATE_BLE_PROVISIONING) { Serial.println("WIFI sin red configurada"); startProvisioning(); return; }
  Serial.println("WIFI sin red: completar WIFI_SSID en secrets.h o habilitar HYDROMATE_BLE_PROVISIONING");
}

void requestProvisioning(const char* why) {
  storage.putBool("wifireprov", true);
  Serial.printf("WIFI_SETUP %s: reinicio en modo alta por Bluetooth\n", why);
  Serial.flush();
  delay(200);
  ESP.restart();  // bomba al pull-down, válvulas cerradas por la liga; arranca igual que tras un corte
}

void serviceWifi(unsigned long now) {
  if (provisioned) {
    provisioned = false;
    storage.putBool("wifible", true);
    if (setupBoot) setupSavedAt = millis() | 1;
    // Recién dada de alta: anunciarse ya, para que la app la pueda vincular a la cuenta.
    announceNeeded = true; announceTried = false;
  }
  // BOOT sostenido 3 s (no al encender: eso entra al cargador del ESP32).
  if (digitalRead(0) == LOW) {
    if (!bootPressedAt) bootPressedAt = now;
    else if (now - bootPressedAt >= 3000) requestProvisioning("boton BOOT");
  } else bootPressedAt = 0;
}

void wifiCommand(const String& arg) {
  if (arg == "STATUS") {
    Serial.printf("WIFI status=%d ssid=%s rssi=%d ip=%s origen=%s alta=%d\n", WiFi.status(), WiFi.SSID().c_str(),
                  WiFi.RSSI(), WiFi.localIP().toString().c_str(),
                  storage.getBool("wifible", false) ? "bluetooth" : (strlen(WIFI_SSID) ? "secrets" : "ninguno"),
                  static_cast<bool>(provisioning));
    Serial.printf("WIFI heap libre=%u minimo=%u bloque=%u\n", ESP.getFreeHeap(), ESP.getMinFreeHeap(),
                  heap_caps_get_largest_free_block(MALLOC_CAP_8BIT));
  } else if (arg == "CODE") {
    // Código que pide la app al agregar la torre (también sirve con ESP BLE Provisioning).
    Serial.printf("WIFI_CODE torre=%s codigo=%s\n", deviceId.c_str(), blePop.c_str());
  } else if (arg == "SETUP") {
    requestProvisioning("comando serie");
  } else if (arg == "FORGET") {
    storage.putBool("wifible", false);
    WiFi.disconnect(true, true);  // borra la red guardada por el Wi-Fi del ESP32
    Serial.println("WIFI_FORGET red de Bluetooth borrada; se usa secrets.h o se abre el alta");
    Serial.flush();
    delay(200);
    ESP.restart();
  } else Serial.println("WIFI_ERROR uso: WIFI STATUS|CODE|SETUP|FORGET");
}

void setup() {
  // Outputs OFF before anything else; the external pull-down keeps the pump off during reset.
  digitalWrite(HYDROMATE_PUMP_PIN, LOW);
  pinMode(HYDROMATE_PUMP_PIN, OUTPUT);
  digitalWrite(HYDROMATE_ALARM_PIN, LOW);
  pinMode(HYDROMATE_ALARM_PIN, OUTPUT);
  digitalWrite(HYDROMATE_LIGHTS_PIN, LOW);
  pinMode(HYDROMATE_LIGHTS_PIN, OUTPUT);
  Serial.begin(115200);
  pinMode(FLOAT_PIN, INPUT_PULLUP);
  pinMode(0, INPUT_PULLUP);  // BOOT: sostener 3 s para el alta de Wi-Fi por Bluetooth
  // Watch only the safety task; a panic resets the ESP32 and the pump falls to its pull-down.
  esp_task_wdt_config_t wdt = {HYDROMATE_SAFETY_WDT_MS, 0, true};
  if (esp_task_wdt_reconfigure(&wdt) != ESP_OK && esp_task_wdt_init(&wdt) != ESP_OK)
    Serial.println("SAFETY_WDT_FAIL: no se pudo configurar el watchdog");
  if (HYDROMATE_DOSING_ENABLED) {
    // Close every valve before anything else. Continuous servos: no pulses, the band closes them.
    // Positional servos: one at a time so the servo supply sees one stall.
    for (int i = 0; i < hydromate::DOSE_CHANNELS; ++i) {
      if (!ledcAttach(DOSE_PINS[i], SERVO_HZ, SERVO_BITS)) Serial.printf("DOSE_PWM_FAIL gpio=%u\n", DOSE_PINS[i]);
      if (HYDROMATE_SERVO_CONTINUOUS) { servoWrite(DOSE_PINS[i], 0); continue; }
      servoWrite(DOSE_PINS[i], HYDROMATE_SERVO_CLOSED_US);
      delay(HYDROMATE_SERVO_MOVE_MS);
    }
    if (!doseStore.begin("hmdosing", false)) Serial.println("DOSE_NVS_FAIL: la primera dosis quedara en falla STORAGE");
    int inProgress = doseStore.getChar("inprog", -1);
    if (inProgress != hydromate::DOSE_NONE)
      Serial.printf("DOSE_FAULT INTERRUPTED_AT_BOOT channel=%s: valvula cerrada, dosificacion bloqueada hasta DOSE RESET\n",
                    hydromate::doseChannelName(inProgress));
  }
  if (calStore.begin("hmcal", false)) {
    phCal.slope = calStore.getFloat("ph_m", NAN); phCal.offset = calStore.getFloat("ph_b", NAN);
    phCal.at = calStore.getLong64("ph_at", 0);
    tdsCal.factor = calStore.getFloat("tds_k", NAN); tdsCal.at = calStore.getLong64("tds_at", 0);
  } else Serial.println("CAL_NVS_FAIL: sin calibracion; dosificacion automatica bloqueada");
  if (xTaskCreatePinnedToCore(safetyTask, "safety", 4096, nullptr, 3, nullptr, 1) != pdPASS)
    Serial.println("SAFETY_TASK_FAIL: bomba y valvulas permanecen apagadas/cerradas");
  Serial.printf("PUMP enabled=%d gpio=%d activo_alto; corte por nivel solo por firmware (sin NOR)\n",
                HYDROMATE_PUMP_ENABLED, HYDROMATE_PUMP_PIN);
  Wire.begin(21,22);
  temperatureSensor.begin();
  temperatureSensor.setResolution(10);
  temperatureSensor.setWaitForConversion(false);
  temperatureSensor.requestTemperatures(); converting=true; conversionStarted=millis();
  Serial.printf("SENSORS ds18b20_count=%u gpio=4; TDS ADS1115 A%u\n",temperatureSensor.getDeviceCount(),HYDROMATE_TDS_ADC_CHANNEL);
  waterCandidate=waterStable=digitalRead(FLOAT_PIN)==LOW;
  waterCandidateSince=millis();
  lightReady = lightSensor.begin(BH1750::CONTINUOUS_HIGH_RES_MODE);
  adsReady = ads.begin(0x48, &Wire);
  if (!storage.begin("hmtelemetry", false)) { halt("NVS no disponible"); return; }
  if (!reserveRange()) { halt("Reserva NVS fallida"); return; }
  loadIdentity();
  if (HYDROMATE_BLE_PROVISIONING && blePop.length() >= 8 &&
      (storage.getBool("wifireprov", false) || (!storage.getBool("wifible", false) && !strlen(WIFI_SSID)))) {
    // D86 setup boot: only safety (own task) and Bluetooth. No queue, MQTT or sampling, so the
    // Bluetooth stack has memory to answer. Once the Wi-Fi is saved, restart into a normal boot.
    setupBoot = true;
    startWifi();
    return;
  }
  pending = storage.getString("pending", "");
  lastRequestId=storage.getString("lastreq", "");
  if (!pending.isEmpty()) {
    JsonDocument old;
    if (deserializeJson(old, pending) || !old["sequence"].is<uint64_t>() ||
        strcmp(old["device_id"] | "", deviceId.c_str()) != 0) { halt("Pendiente corrupto o identidad cambiada"); return; }
    pendingSequence = old["sequence"].as<uint64_t>();
    legacyPending = true; // firmware anterior a D81: se envia tal cual y se borra de NVS con el ACK
    Serial.printf("RESTORED sequence=%llu; pendiente NVS anterior conservado\n", pendingSequence);
    Serial.println(pending);
  }
  if (!queueBegin()) { halt("LittleFS/cola no disponible"); return; }
  loadNextPending();
  telemetryTopic = String("hydromate/") + deviceId + "/telemetry";
  ackTopic = String("hydromate/") + deviceId + "/ack";
  commandTopic=String("hydromate/")+deviceId+"/commands/measure";
  controlTopic=String("hydromate/")+deviceId+"/commands/control";
  resultTopic=String("hydromate/")+deviceId+"/commands/result";
  if (!strlen(MQTT_HOST)) { halt("Completar secrets.h privado"); return; }
  if (MQTT_TLS) {
    if (MQTT_PORT != 8884) { halt("Produccion MQTT TLS requiere puerto 8884"); return; }
    if (!strlen(MQTT_ROOT_CA)) { halt("Falta CA TLS; no se usa conexion insegura"); return; }
    secure.setCACert(MQTT_ROOT_CA);
    mqtt.setClient(secure);
  } else {
    IPAddress address;
    bool parsed = address.fromString(MQTT_HOST);
    bool privateLan = parsed && (address[0] == 10 || (address[0] == 172 && address[1] >= 16 && address[1] <= 31) || (address[0] == 192 && address[1] == 168));
    if (!HYDROMATE_ALLOW_PLAIN_LAN || !privateLan) { halt("MQTT plano solo banco LAN privado con opt-in; nube requiere TLS"); return; }
    mqtt.setClient(plain);
  }
  mqtt.setServer(MQTT_HOST, MQTT_PORT);
  mqtt.setCallback(received);
  mqtt.setBufferSize(2048);
  mqtt.setSocketTimeout(3);
  startWifi();
  configTime(0, 0, "pool.ntp.org");
  lastSample = millis() - SAMPLE_MS;
  lastConnect = millis() - RETRY_MS;
  Serial.println("Telemetria v3: TDS A1, cambios y solicitudes; respaldo 30s; bomba y dosificacion locales.");
}

DoseStatus readDoseStatus(bool clearRejected) {
  portENTER_CRITICAL(&shared);
  DoseStatus status = doseStatus;
  if (clearRejected) doseStatus.manualRejected = false;
  portEXIT_CRITICAL(&shared);
  return status;
}

const char* calibrationState(long long at, long long maxAge) {
  if (at <= 0) return "default";
  return hydromate::calibrationCurrent(at, clockEpoch(), maxAge) ? "current" : "expired";
}

// Optional v3 object (D80): local actuator state at acquisition, stored with the sample.
void fillActuators(hydromate::SampleRecord& r) {
  DoseStatus status = readDoseStatus(false);
  r.hasActuators = 1;
  r.pump = static_cast<uint8_t>(static_cast<hydromate::PumpState>(pumpState));
  r.alarm = alarmOn; r.dosingEnabled = HYDROMATE_DOSING_ENABLED; r.dosingAuto = status.autoOn;
  r.phase = static_cast<uint8_t>(status.phase); r.block = static_cast<uint8_t>(status.block);
  r.fault = static_cast<uint8_t>(status.fault); r.pendingB = status.pendingB;
  r.channel = static_cast<int8_t>(status.channel);
  for (int i = 0; i < hydromate::DOSE_CHANNELS; ++i) r.pulses[i] = status.pulses[i];
  auto code = [](bool present, long long at, long long maxAge) -> uint8_t {
    if (!present || at <= 0) return 0;
    return hydromate::calibrationCurrent(at, clockEpoch(), maxAge) ? 1 : 2;
  };
  r.phCal = code(isfinite(phCal.slope), phCal.at, HYDROMATE_PH_CAL_MAX_AGE_S);
  r.tdsCal = code(isfinite(tdsCal.factor), tdsCal.at, HYDROMATE_TDS_CAL_MAX_AGE_S);
}

void printDoseStatus(const DoseStatus& s) {
  Serial.printf("DOSE phase=%s channel=%s block=%s fault=%s auto=%d pending_b=%d pulses=%u,%u,%u,%u phase_ms=%lu uptime_ms=%lu\n",
                hydromate::dosePhaseName(s.phase), hydromate::doseChannelName(s.channel),
                hydromate::doseBlockName(s.block), hydromate::doseFaultName(s.fault), s.autoOn, s.pendingB,
                s.pulses[0], s.pulses[1], s.pulses[2], s.pulses[3], s.since, millis());
}

void logActuators() {
  hydromate::PumpState state = pumpState;
  bool alarm = alarmOn;
  if (state != loggedPumpState || alarm != loggedAlarm) {
    if (state != loggedPumpState) eventChanges |= hydromate::ACTUATOR;
    loggedPumpState = state; loggedAlarm = alarm;
    Serial.printf("PUMP state=%s alarm=%d uptime_ms=%lu\n", hydromate::pumpStateName(state), alarm, millis());
  }
  if (!HYDROMATE_DOSING_ENABLED) return;
  DoseStatus s = readDoseStatus(true);
  if (s.manualRejected) Serial.println("DOSE_TEST_REJECTED: canal o tiempo fuera de limite (maximo HYDROMATE_DOSE_MAX_OPEN_MS)");
  bool changed = !doseLoggedOnce || s.phase != loggedDose.phase || s.channel != loggedDose.channel ||
                 s.fault != loggedDose.fault || s.autoOn != loggedDose.autoOn;
  if (!changed && s.block == loggedDose.block) return;
  // Phase/fault changes are telemetry events; block changes are only logged.
  if (changed && doseLoggedOnce) eventChanges |= hydromate::ACTUATOR;
  loggedDose = s; doseLoggedOnce = true;
  printDoseStatus(s);
}

int parseChannel(const String& name) {
  if (name == "A") return hydromate::DOSE_A;
  if (name == "B") return hydromate::DOSE_B;
  if (name == "UP") return hydromate::DOSE_PH_UP;
  if (name == "DOWN") return hydromate::DOSE_PH_DOWN;
  return hydromate::DOSE_NONE;
}

void printCalibration() {
  Serial.printf("CAL_STATE ph=%s m=%.4f b=%.4f at=%lld | tds=%s k=%.4f at=%lld | now=%lld\n",
                isfinite(phCal.slope) ? calibrationState(phCal.at, HYDROMATE_PH_CAL_MAX_AGE_S) : "default",
                phCal.slope, phCal.offset, phCal.at,
                isfinite(tdsCal.factor) ? calibrationState(tdsCal.at, HYDROMATE_TDS_CAL_MAX_AGE_S) : "default",
                tdsCal.factor, tdsCal.at, clockEpoch());
  Serial.printf("CAL_LIVE ph_v=%.4f ph=%.3f tds_raw=%.2f tds=%.2f temp=%.2f\n",
                lastPhVolts, current.ph, lastTdsRawPpm, current.tds, current.temperature);
}

// Bench/operator commands over USB serial (115200, line ending \n). Physical access only;
// remote control goes through the authenticated API (H-12/H-13), not through this parser.
void handleCommand(String line) {
  line.trim(); line.toUpperCase();
  if (line.isEmpty()) return;
  Serial.printf("CMD %s\n", line.c_str());
  int space1 = line.indexOf(' '), space2 = space1 < 0 ? -1 : line.indexOf(' ', space1 + 1);
  String verb = space1 < 0 ? line : line.substring(0, space1);
  String arg1 = space1 < 0 ? "" : line.substring(space1 + 1, space2 < 0 ? line.length() : space2);
  String arg2 = space2 < 0 ? "" : line.substring(space2 + 1);
  arg2.trim();
  long long epoch = clockEpoch();
  if (verb == "CAL") {
    if (arg1 == "SHOW" || arg1 == "READ") { printCalibration(); return; }
    if (arg1 == "CLEAR") {
      calStore.clear(); phCal = hydromate::PhCalibration(); tdsCal = hydromate::TdsCalibration();
      phPointVolts[0] = phPointVolts[1] = NAN;
      Serial.println("CAL_CLEARED: pH/TDS vuelven a valores por defecto; dosificacion automatica bloqueada");
      return;
    }
    if (arg1 == "PH" && arg2 == "SAVE") {
      hydromate::PhCalibration cal;
      if (!epoch) { Serial.println("CAL_ERROR reloj sin NTP: no se puede fechar la calibracion"); return; }
      if (!hydromate::phFromTwoPoints(phPointVolts[0], phPointRef[0], phPointVolts[1], phPointRef[1], cal)) {
        Serial.println("CAL_ERROR pH: faltan dos buffers distintos o la pendiente esta fuera de rango (sonda/buffer)");
        return;
      }
      cal.at = epoch;
      bool ok = calStore.putFloat("ph_m", cal.slope) && calStore.putFloat("ph_b", cal.offset) &&
                calStore.putLong64("ph_at", cal.at);
      if (!ok) { Serial.println("CAL_ERROR NVS: calibracion pH no guardada"); return; }
      phCal = cal;
      Serial.printf("CAL_PH_SAVED m=%.4f b=%.4f p1=%.2f@%.4fV p2=%.2f@%.4fV at=%lld\n", cal.slope, cal.offset,
                    phPointRef[0], phPointVolts[0], phPointRef[1], phPointVolts[1], cal.at);
      phPointVolts[0] = phPointVolts[1] = NAN;
      return;
    }
    if (arg1 == "PH") {
      float ref = arg2.toFloat();
      if (ref < 1 || ref > 13 || !isfinite(lastPhVolts)) { Serial.println("CAL_ERROR uso: CAL PH <4.00|6.86|7.00|9.18|10.01> con sonda leyendo"); return; }
      int slot = !isfinite(phPointVolts[0]) || fabsf(phPointRef[0] - ref) < 0.5f ? 0 : 1;
      phPointVolts[slot] = lastPhVolts; phPointRef[slot] = ref;
      Serial.printf("CAL_PH_POINT slot=%d ref=%.2f volts=%.4f\n", slot + 1, ref, lastPhVolts);
      return;
    }
    if (arg1 == "TDS") {
      hydromate::TdsCalibration cal;
      float ref = arg2.toFloat();
      if (!epoch) { Serial.println("CAL_ERROR reloj sin NTP"); return; }
      if (!isfinite(current.temperature)) { Serial.println("CAL_ERROR TDS requiere DS18B20 valido en la solucion"); return; }
      if (!hydromate::tdsFactorFromReference(lastTdsRawPpm, ref, cal)) {
        Serial.println("CAL_ERROR TDS: uso CAL TDS <ppm patron>; factor fuera de 0.5-2.0 o lectura invalida");
        return;
      }
      cal.at = epoch;
      if (!calStore.putFloat("tds_k", cal.factor) || !calStore.putLong64("tds_at", cal.at)) {
        Serial.println("CAL_ERROR NVS: calibracion TDS no guardada"); return;
      }
      tdsCal = cal;
      Serial.printf("CAL_TDS_SAVED k=%.4f ref=%.1f raw=%.2f temp=%.2f at=%lld\n", cal.factor, ref, lastTdsRawPpm,
                    current.temperature, cal.at);
      return;
    }
    if (arg1 == "CHECK") {
      int space3 = arg2.indexOf(' ');
      String what = space3 < 0 ? arg2 : arg2.substring(0, space3);
      float ref = space3 < 0 ? NAN : arg2.substring(space3 + 1).toFloat();
      float measured = what == "PH" ? current.ph : what == "TDS" ? current.tds : NAN;
      if (!isfinite(ref) || !isfinite(measured)) { Serial.println("CAL_ERROR uso: CAL CHECK PH|TDS <referencia>"); return; }
      float error = measured - ref;
      Serial.printf("CAL_CHECK %s ref=%.2f measured=%.3f error=%.3f error_pct=%.2f temp=%.2f at=%lld\n", what.c_str(),
                    ref, measured, error, 100.0f * error / ref, current.temperature, epoch);
      return;
    }
  }
  if (verb == "DOSE") {
    DoseRequests request;
    if (arg1 == "STATUS") { printDoseStatus(readDoseStatus(false)); return; }
    if (arg1 == "RESET") request.reset = true;
    else if (arg1 == "AUTO" && (arg2 == "ON" || arg2 == "OFF")) request.autoMode = arg2 == "ON" ? 1 : 0;
    else if (arg1 == "TEST") {
      int space3 = arg2.indexOf(' ');
      request.manualChannel = parseChannel(space3 < 0 ? arg2 : arg2.substring(0, space3));
      request.manualMs = space3 < 0 ? 0 : arg2.substring(space3 + 1).toInt();
      if (request.manualChannel == hydromate::DOSE_NONE || request.manualMs == 0) {
        Serial.println("DOSE_ERROR uso: DOSE TEST A|B|UP|DOWN <ms>"); return;
      }
    } else { Serial.println("DOSE_ERROR uso: DOSE STATUS|RESET|AUTO ON|AUTO OFF|TEST <canal> <ms>"); return; }
    if (!HYDROMATE_DOSING_ENABLED) { Serial.println("DOSE_ERROR dosificacion deshabilitada en compilacion"); return; }
    portENTER_CRITICAL(&shared);
    if (request.reset) doseRequests.reset = true;
    if (request.autoMode >= 0) doseRequests.autoMode = request.autoMode;
    if (request.manualChannel != hydromate::DOSE_NONE) {
      doseRequests.manualChannel = request.manualChannel; doseRequests.manualMs = request.manualMs;
    }
    portEXIT_CRITICAL(&shared);
    Serial.println("DOSE_REQUEST enviada a la tarea de seguridad; ver lineas DOSE");
    return;
  }
  if (verb == "WIFI") { wifiCommand(arg1); return; }
  if (verb == "QUEUE") {
    if (arg1 == "QUARANTINE") {
      String kept = storage.getString("quarantine", "");
      Serial.println(kept.isEmpty() ? "QUARANTINE ninguna" : (String("QUARANTINE ") + kept).c_str());
    } else Serial.printf("QUEUE queued=%u pending=%llu next=%llu limit=%llu halted=%d\n", static_cast<unsigned>(queuedCount()),
                         pending.isEmpty() ? 0ULL : pendingSequence, nextSequence, limitSequence, halted);
    return;
  }
  if (verb == "PUMP") {
    // Bench (H-10): repeat starts and stops for current/voltage captures without moving the float.
    // Same path as the remote pause: it can only stop the pump; RESUME hands control back to the
    // float logic (restart delay included). It never turns the pump on.
    if (arg1 == "STATUS") {
      Serial.printf("PUMP state=%s alarm=%d enabled=%d gpio=%d uptime_ms=%lu\n", hydromate::pumpStateName(pumpState),
                    static_cast<bool>(alarmOn), HYDROMATE_PUMP_ENABLED, HYDROMATE_PUMP_PIN, millis());
      return;
    }
    DoseRequests request;
    if (arg1 == "PAUSE") {
      long seconds = arg2.toInt();
      if (seconds < 1 || seconds > 1800) { Serial.println("PUMP_ERROR uso: PUMP PAUSE <1-1800 s>"); return; }
      request.pauseMs = static_cast<unsigned long>(seconds) * 1000UL;
    } else if (arg1 == "RESUME") request.resume = true;
    else { Serial.println("PUMP_ERROR uso: PUMP STATUS|PAUSE <s>|RESUME"); return; }
    portENTER_CRITICAL(&shared);
    if (request.pauseMs) doseRequests.pauseMs = request.pauseMs;
    if (request.resume) doseRequests.resume = true;
    portEXIT_CRITICAL(&shared);
    Serial.printf("PUMP_REQUEST %s uptime_ms=%lu\n", arg1.c_str(), millis());
    return;
  }
  if (verb == "LIGHT") {
    // ON/OFF override the photoperiod until LIGHT AUTO or a reset.
    if (arg1 == "STATUS") { printLights(); return; }
    if (!HYDROMATE_LIGHTS_ENABLED) { Serial.println("LIGHT_ERROR luces deshabilitadas en compilacion"); return; }
    if (arg1 == "ON") lightMode = hydromate::LightMode::FORCED_ON;
    else if (arg1 == "OFF") lightMode = hydromate::LightMode::FORCED_OFF;
    else if (arg1 == "AUTO") lightMode = hydromate::LightMode::AUTO;
    else { Serial.println("LIGHT_ERROR uso: LIGHT STATUS|ON|OFF|AUTO"); return; }
    lightLoggedOnce = false;  // always report the result of the command
    updateLights();
    return;
  }
  Serial.println("CMD_ERROR comandos: CAL SHOW|PH <ref>|PH SAVE|TDS <ppm>|CHECK PH|TDS <ref>|CLEAR; DOSE STATUS|TEST|RESET|AUTO; PUMP STATUS|PAUSE <s>|RESUME; LIGHT STATUS|ON|OFF|AUTO; WIFI STATUS|CODE|SETUP|FORGET; QUEUE STATUS|QUARANTINE");
}

void printLights() {
  Serial.printf("LIGHT state=%s mode=%s on=%d gpio=%d horario=%02d:%02d-%02d:%02d utc_offset_min=%d uptime_ms=%lu\n",
                hydromate::lightStateName(lightState), hydromate::lightModeName(lightMode),
                hydromate::lightOn(lightState), HYDROMATE_LIGHTS_PIN,
                HYDROMATE_LIGHTS_ON_MIN / 60, HYDROMATE_LIGHTS_ON_MIN % 60,
                HYDROMATE_LIGHTS_OFF_MIN / 60, HYDROMATE_LIGHTS_OFF_MIN % 60,
                HYDROMATE_LIGHTS_UTC_OFFSET_MIN, millis());
}

void updateLights() {
  hydromate::LightState state = HYDROMATE_LIGHTS_ENABLED
      ? hydromate::lightDecision(lightMode, clockEpoch(), HYDROMATE_LIGHTS_UTC_OFFSET_MIN,
                                 HYDROMATE_LIGHTS_ON_MIN, HYDROMATE_LIGHTS_OFF_MIN)
      : hydromate::LightState::FORCED_OFF;
  if (lightLoggedOnce && state == lightState) return;
  lightState = state; lightLoggedOnce = true;
  digitalWrite(HYDROMATE_LIGHTS_PIN, hydromate::lightOn(state) ? HIGH : LOW);
  printLights();
}

void pollSerial() {
  while (Serial.available()) {
    char c = static_cast<char>(Serial.read());
    if (c == '\n' || c == '\r') { handleCommand(serialLine); serialLine = ""; }
    else if (serialLine.length() < 64) serialLine += c;
  }
}

void loop() {
  logActuators();
  pollSerial();
  updateLights();
  serviceWifi(millis());
  if (setupBoot) {
    // Restart when Bluetooth closes (the app already read CONNECTED), or 30 s after saving.
    if (setupSavedAt && (!provisioning || millis() - setupSavedAt > 30000)) {
      Serial.println("WIFI_SETUP_DONE: red guardada; reinicio normal");
      Serial.flush();
      delay(200);
      ESP.restart();
    }
    delay(20);
    return;
  }
  if (halted) { delay(50); return; }
  unsigned long now = millis();
  bool rawWater=digitalRead(FLOAT_PIN)==LOW;
  if (rawWater!=waterCandidate) { waterCandidate=rawWater; waterCandidateSince=now; }
  if (now-waterCandidateSince>=HYDROMATE_WATER_DEBOUNCE_MS) waterStable=waterCandidate;
  updateTemperature(now);
  if (!haveSnapshot || now-lastSensorPoll>=HYDROMATE_SENSOR_POLL_MS) {
    lastSensorPoll=now; readSensors();
    sensorFault=!isfinite(current.temperature) || !isfinite(current.ph) ||
                HYDROMATE_TDS_SENSOR_ENABLED && !isfinite(current.tds);
  }
  int wifiStatus = WiFi.status();
  if (wifiStatus != lastWifiStatus) {
    Serial.printf("WIFI_STATUS code=%d uptime_ms=%lu\n", wifiStatus, now);
    lastWifiStatus = wifiStatus;
  }
  if (wifiStatus != WL_CONNECTED && !provisioning && now-lastWifiRetry >= 30000) {
    lastWifiRetry = now;
    WiFi.reconnect();
    Serial.println("WIFI_RETRY");
  }
  bool clockReady = !MQTT_TLS || time(nullptr) >= 1704067200;
  // The first announce goes before MQTT: it hands out this tower's own MQTT user.
  bool announceFirst = announceNeeded && !announceTried;
  if (WiFi.status() == WL_CONNECTED && !mqtt.connected() && now-lastConnect >= RETRY_MS && clockReady && !announceFirst) {
    lastConnect = now;
    String clientId = String("hm-") + deviceId;
    // D86: its own user from the server; the shared secrets.h user only until the first announce.
    bool own = !mqttPass.isEmpty();
    if (mqtt.connect(clientId.c_str(), own ? mqttUser.c_str() : MQTT_USER, own ? mqttPass.c_str() : MQTT_PASSWORD)) {
      mqtt.subscribe(ackTopic.c_str(), 1);
      mqtt.subscribe(commandTopic.c_str(), 1);
      mqtt.subscribe(controlTopic.c_str(), 1);
      lastRetry = millis() - RETRY_MS;
      // Mosquitto takes up to ~10 s to load a new password: a rejection right after an
      // announce must not trigger another one once the login works.
      if (own) announceNeeded = false;
      Serial.println("MQTT_CONNECTED");
    } else {
      int state = mqtt.state();
      Serial.printf("MQTT_FAIL code=%d\n", state);
      // Rejected credentials (4/5): ask the server for new ones (next announce in <= 60 s).
      if (state == MQTT_CONNECT_BAD_CREDENTIALS || state == MQTT_CONNECT_UNAUTHORIZED) announceNeeded = true;
    }
  }
  serviceAnnounce(now, clockReady);
  mqtt.loop();
  serviceRemoteCommand();
  now=millis();
  updateTemperature(now);
  if (!sampleRequestId.isEmpty() && time(nullptr)>=sampleRequestExpires) {
    sampleRequestId=""; Serial.println("SAMPLE_REQUEST expired; no fabricated response");
  }
  // Sampling no longer waits for the previous ACK (D81): every sample goes to the queue.
  unsigned long periodic=hydromate::periodicInterval(queuedCount(),mqtt.connected(),SAMPLE_MS,HYDROMATE_OFFLINE_PERIODIC_MS);
  if (clockReady && haveSnapshot) {
    if (!sampleRequestId.isEmpty()) {
      if (now-requestStarted>=200) {
        readSensors(); sample(hydromate::MODE_REQUESTED,eventChanges,sampleRequestId); sampleRequestId="";
      }
    } else if (!haveBaseline || now-lastSample>=periodic ||
               eventChanges && now-lastSample>=HYDROMATE_EVENT_MIN_INTERVAL_MS) {
      sample(!haveBaseline ? hydromate::MODE_STARTUP : eventChanges ? hydromate::MODE_SENSOR_CHANGE : hydromate::MODE_PERIODIC,
             eventChanges,String());
    }
  }
  if (!pending.isEmpty() && mqtt.connected() && now-lastRetry >= RETRY_MS) {
    lastRetry = now;
    bool sent = mqtt.publish(telemetryTopic.c_str(), pending.c_str(), false);
    Serial.printf("SEND sequence=%llu accepted=%d uptime_ms=%lu\n", pendingSequence, sent, millis());
  }
  delay(10);
}
