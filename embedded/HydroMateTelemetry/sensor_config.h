#pragma once
// Replacement analog TDS module installed on ADS1115 A1 (confirmed by user).
#ifndef HYDROMATE_TDS_SENSOR_ENABLED
#define HYDROMATE_TDS_SENSOR_ENABLED 1
#endif
#ifndef HYDROMATE_TDS_ADC_CHANNEL
#define HYDROMATE_TDS_ADC_CHANNEL 1
#endif
#ifndef HYDROMATE_TDS_CALIBRATION_FACTOR
#define HYDROMATE_TDS_CALIBRATION_FACTOR 1.0f
#endif
// Used only when DS18B20 is invalid; Android explicitly labels uncompensated TDS.
#define HYDROMATE_TDS_REFERENCE_TEMPERATURE_C 25.0f
#define HYDROMATE_SENSOR_POLL_MS 500UL
#define HYDROMATE_PERIODIC_MS 30000UL
#define HYDROMATE_EVENT_MIN_INTERVAL_MS 750UL
#define HYDROMATE_WATER_DEBOUNCE_MS 150UL
// Thresholds concern telemetry changes, not crop limits or actuator commands.
#define HYDROMATE_LIGHT_CHANGE_LUX 50.0f
#define HYDROMATE_LIGHT_CHANGE_RATIO 0.30f
#define HYDROMATE_PH_CHANGE 0.20f
#define HYDROMATE_TEMPERATURE_CHANGE_C 1.0f
#define HYDROMATE_TDS_CHANGE_PPM 50.0f
#define HYDROMATE_TDS_CHANGE_RATIO 0.20f
// Recirculation pump output (D77): GPIO25 active-high straight into the D4184 MOSFET module input,
// with a 10k pull-down to GND (no pull-up) so the pump stays off while the ESP32 boots or resets.
// There is no hardware NOR: the low-level cut-off is done only by the safety task below.
#ifndef HYDROMATE_PUMP_ENABLED
#define HYDROMATE_PUMP_ENABLED 1
#endif
#define HYDROMATE_PUMP_PIN 25
#define HYDROMATE_ALARM_PIN 23
#define HYDROMATE_SAFETY_PERIOD_MS 20UL
// Task watchdog on the safety task: if it stops running, the ESP32 resets and the pull-down
// leaves the pump off.
#define HYDROMATE_SAFETY_WDT_MS 3000UL
// Bench values, not crop settings: start after water is confirmed 5 s; continuous while water.
// Set HYDROMATE_PUMP_OFF_MS > 0 for an ON/OFF cycle once the irrigation schedule is decided.
#define HYDROMATE_PUMP_RESTART_DELAY_MS 5000UL
#define HYDROMATE_PUMP_ON_MS 0UL
#define HYDROMATE_PUMP_OFF_MS 0UL
// Tower lamp (28/11): 3 LED bars with their own resistors, +5 V from XL4015 #2, negative switched
// by MOS1 B with GPIO33 (active high). Bench photoperiod, not a crop recipe: 06:00–22:00 local.
// The ESP32 clock is UTC; Mexico has a fixed UTC-6 (no daylight saving since 2022).
#ifndef HYDROMATE_LIGHTS_ENABLED
#define HYDROMATE_LIGHTS_ENABLED 1
#endif
#define HYDROMATE_LIGHTS_PIN 33
#define HYDROMATE_LIGHTS_ON_MIN (6 * 60)
#define HYDROMATE_LIGHTS_OFF_MIN (22 * 60)
#define HYDROMATE_LIGHTS_UTC_OFFSET_MIN (-360)
// Dosing (D69/D80): four SG90 pinch valves with direct PWM. A=13, B=26, pH Up=18, pH Down=19.
// Servos are always driven closed at boot. Automatic dosing also needs DOSE AUTO ON (NVS, off by
// default), current pH/TDS calibration, water, the pump running and a set clock.
#ifndef HYDROMATE_DOSING_ENABLED
#define HYDROMATE_DOSING_ENABLED 1
#endif
#define HYDROMATE_DOSE_PIN_A 13
#define HYDROMATE_DOSE_PIN_B 26
#define HYDROMATE_DOSE_PIN_PH_UP 18
#define HYDROMATE_DOSE_PIN_PH_DOWN 19
// Servos: MG90S de giro continuo (360°) con liga de cierre (25/11). Sin pulsos el servo queda
// suelto y la liga lleva la leva a "cerrado"; para abrir se manda un pulso fijo y el servo queda
// en equilibrio contra la liga. Sin energía la válvula cierra igual. 0 = servos de posición (SG90).
#ifndef HYDROMATE_SERVO_CONTINUOUS
#define HYDROMATE_SERVO_CONTINUOUS 1
#endif
// Pulso de apertura por válvula (A, B, pH Up, pH Down), medido con embedded/ServoBench:
// del neutro (~1500) hacia el lado que aleja el corte en C del pistón, hasta abrir ~90°.
#define HYDROMATE_SERVO_OPEN_US_A 1650
#define HYDROMATE_SERVO_OPEN_US_B 1650
#define HYDROMATE_SERVO_OPEN_US_PH_UP 1650
#define HYDROMATE_SERVO_OPEN_US_PH_DOWN 1650
// Solo servos de posición (HYDROMATE_SERVO_CONTINUOUS 0): ancho cerrado/abierto y sostener cerrado.
#define HYDROMATE_SERVO_CLOSED_US 600
#define HYDROMATE_SERVO_OPEN_US 1500
#define HYDROMATE_SERVO_HOLD 1
// Recorrido al abrir y regreso por la liga al cerrar (el pulso de dosis cuenta desde que abrió).
#define HYDROMATE_SERVO_MOVE_MS 600UL
// Bench values, not an agronomic recipe: lettuce-like targets, small pulses, long mixing.
#define HYDROMATE_PH_TARGET 6.0f
#define HYDROMATE_PH_BAND 0.3f
#define HYDROMATE_TDS_TARGET 700.0f
#define HYDROMATE_TDS_BAND 100.0f
#define HYDROMATE_DOSE_PULSE_NUTRIENT_MS 1500UL
#define HYDROMATE_DOSE_PULSE_PH_MS 500UL
#define HYDROMATE_DOSE_MAX_OPEN_MS 5000UL
#define HYDROMATE_DOSE_AB_GAP_MS 60000UL
#define HYDROMATE_DOSE_MIX_MS 600000UL
#define HYDROMATE_DOSE_PUMP_PRIME_MS 60000UL
#define HYDROMATE_DOSE_REVERSAL_LOCK_MS 3600000UL
#define HYDROMATE_DOSE_MAX_READING_AGE_MS 5000UL
#define HYDROMATE_DOSE_MAX_NUTRIENT_PER_DAY 8
#define HYDROMATE_DOSE_MAX_PH_PER_DAY 6
#define HYDROMATE_DOSE_NO_RESPONSE_LIMIT 3
#define HYDROMATE_DOSE_PH_MIN_EFFECT 0.05f
#define HYDROMATE_DOSE_TDS_MIN_EFFECT 10.0f
// Calibration validity (D80). After this age dosing blocks until the probe is recalibrated.
#define HYDROMATE_PH_CAL_MAX_AGE_S (14LL * 86400LL)
#define HYDROMATE_TDS_CAL_MAX_AGE_S (30LL * 86400LL)
// Offline queue (D81): 2048 slots x 128 B = 256 KB in LittleFS (partition "spiffs": 896 KB with huge_app).
// While samples wait for ACK the periodic backup drops to every 5 min; events keep full resolution.
#define HYDROMATE_QUEUE_SLOTS 2048
#define HYDROMATE_OFFLINE_PERIODIC_MS 300000UL
// Remote control hm-control-1 (D83): pump pause/resume, automatic dosing on/off, one test pulse.
// 0 rejects every remote command with REMOTE_DISABLED; local protections apply either way.
#ifndef HYDROMATE_REMOTE_CONTROL_ENABLED
#define HYDROMATE_REMOTE_CONTROL_ENABLED 1
#endif
// Alta de Wi-Fi por Bluetooth (D61): app ESP BLE Provisioning, seguridad 1 con HYDROMATE_BLE_POP.
// Con Bluetooth el firmware ocupa ~1.97 MB (93 % de 2 MB): compilar con el esquema
// "Huge APP (3MB No OTA/1MB SPIFFS)" (PartitionScheme=huge_app), ~62 %. La NVS no se mueve (calibración, secuencias y diario de dosis se
// conservan); la cola LittleFS se reformatea al cambiar de esquema: cargar con la cola vacía.
#ifndef HYDROMATE_BLE_PROVISIONING
#define HYDROMATE_BLE_PROVISIONING 1
#endif
// Production builds do not permit plain MQTT. Bank LAN builds may opt in explicitly.
#ifndef HYDROMATE_ALLOW_PLAIN_LAN
#define HYDROMATE_ALLOW_PLAIN_LAN 0
#endif
