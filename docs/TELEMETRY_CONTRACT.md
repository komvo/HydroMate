# Telemetría v3 parcial — 2026-10-14

Contrato vigente: v3. Laravel y Android mantienen compatibilidad con v1/v2;
la descripción v2 más abajo queda como referencia histórica.

## Mensaje v3

```json
{"message_version":3,"device_id":"hydromate-01","sequence":901,"reason":["periodic_poc"],"captured_at":"2026-10-14T19:00:00Z","temperature_c":24.3,"light_lux":450.5,"water_present":false,"ph":6.2,"tds_ppm":null,"ec_us_cm":null,"sources":{"temperature_c":"real","light_lux":"real","water_present":"real","ph":"real","tds_ppm":"unavailable","ec_us_cm":"unavailable"}}
```

Ejemplo de formato, no evidencia física. Los seis campos de sensores y las seis
claves `sources` son obligatorios. Cada origen es `real`, `simulated`,
`unavailable` o `invalid`; estos últimos dos requieren valor `null`. Un valor
presente requiere `real` o `simulated`. Números JSON, nunca cadenas; flotador
booleano (`false` es una lectura válida). Se conservan los límites v2;
`ec_us_cm` acepta 0–100000 µS/cm. Productor redondea a dos decimales para
coincidir con almacenamiento. No se convierte TDS en EC ni se inventan valores.

`captured_at` es opcional/null si el reloj no está sincronizado; cuando existe,
UTC exacto `YYYY-MM-DDTHH:mm:ssZ`, como máximo un minuto en el futuro.
`created_at` sigue siendo la recepción asignada por Laravel. La antigüedad usa
el mayor intervalo entre adquisición/recepción y la hora actual; una entrega
tardía no vuelve reciente una adquisición vieja. Sin reloj se informa recepción.

El firmware usa TDS Meter V1.0/Gravity analógico en ADS1115 **A1**, habilitado en
sensor_config.h. Su voltaje se filtra por mediana y se convierte a ppm con la
fórmula del fabricante. Si DS18B20 es válido, compensa con su temperatura; si es
inválido, usa referencia25°C y Android indica «sin compensación térmica»;
temperature_c sigue null/invalid. No equivale a una calibración nueva.
Una lectura TDS fuera de rango transmite null/invalid. EC queda null/unavailable hasta
seleccionar un driver independiente. Sensor conectado con lectura inválida
transmite `null/invalid` sin bloquear los otros sensores. No hay actuadores.

## Objeto opcional `actuators` (v3, D80)

Estado local de salidas al adquirir la muestra; solo cadenas, booleanos y enteros.
Ausente o null en firmware anterior. Prohibido en v1/v2; claves desconocidas → 422.

| Clave | Valores |
|---|---|
| pump | BLOCKED_LOW_LEVEL, WAITING_RESTART, RUNNING, CYCLE_OFF |
| alarm, dosing_enabled, dosing_auto, pending_b | booleano JSON |
| dosing_phase | IDLE, OPENING, OPEN, CLOSING, AB_GAP, MIXING |
| dosing_channel | NONE, A, B, PH_UP, PH_DOWN |
| dosing_block | NONE, FAULT_LATCHED, LOW_LEVEL, PUMP_NOT_RUNNING, CLOCK_UNSET, AUTO_DISABLED, SENSOR_INVALID, SENSOR_STALE, PH_NOT_CALIBRATED, TDS_NOT_CALIBRATED, DAILY_LIMIT, IN_RANGE, BUSY |
| dosing_fault | NONE, INTERRUPTED_AT_BOOT, STORAGE, NO_RESPONSE_PH, NO_RESPONSE_TDS, WRONG_DIRECTION |
| pulses_today | lista de 4 enteros 0–255: A, B, pH Up, pH Down (día UTC) |
| ph_calibration, tds_calibration | default, current, expired |

Cambios de fase, falla, modo automático o estado de bomba agregan `actuator_change` a
`reason` y generan una muestra por evento. Es un reporte, no una orden: no hay control
remoto de actuadores.

## Control remoto hm-control-1 (D83)

Separado de la telemetría v3. Temas MQTT (ACL en `deployment/mosquitto/acl`):

- `hydromate/{device_id}/commands/control` (bridge → ESP32, QoS 1, no retained):
  `{"v":"hm-control-1","id":"<uuid>","action":"...","expires_at":<unix>, ...parámetros}`.
- `hydromate/{device_id}/commands/result` (ESP32 → bridge):
  `{"v":"hm-control-1","id","device_id","status":"accepted|rejected","reason",
  "pump","dosing_phase","dosing_channel","dosing_auto","dosing_fault"}`.

El ESP32 descarta ids repetidos (redelivery QoS 1), rechaza sin hora NTP, vencida o con
más de 35 s de vigencia, con otra orden en curso o fuera de rango, y aplica la orden en la
tarea de seguridad con los mismos interbloqueos que la lógica local. Motivos: `APPLIED`,
`STARTED`, `LOW_LEVEL`, `PUMP_NOT_RUNNING`, `FAULT_LATCHED`, `DAILY_LIMIT`, `BUSY`,
`CLOCK_UNSET`, `EXPIRED`, `REMOTE_DISABLED`, `DOSING_DISABLED`, `PUMP_DISABLED`, `HALTED`,
`SAFETY_TIMEOUT`, `INVALID`. `pump` agrega el estado `PAUSED` (también en `actuators`).

## Cambios y solicitud de adquisición

Además del respaldo periódico30s, el productor compara lecturas filtradas con la
última muestra preparada. Motivos: light_change, water_change, ph_change,
temperature_change, tds_change y sensor_state_change; umbrales en sensor_config.h.
El flotador usa antirrebote150ms; adquisición cada500ms y separación mínima750ms
entre muestras. No son umbrales de cultivo ni órdenes de dosificación.
Un pendiente NVS conserva identidad/contenido hasta STORED; cambios durante una
desconexión se agregan para enviar el estado reciente tras recuperar el pendiente,
sin garantizar un archivo de cada transición intermedia.

El bridge publica QoS1/no-retained en hydromate/{device_id}/commands/measure:
`{"action":"measure","request_id":"UUID","expires_at":1792564870}`.
expires_at es Unix UTC; el ESP32 valida tipo, UUID, vencimiento y duplicados.
Una adquisición solicitada incluye reason=["requested","request:UUID",...].
Solo una medición v3 real/invalid/unavailable correlacionada, adquirida dentro
del plazo y persistida, satisface la solicitud; una fila periódica no la satisface.

## Consultas y estado

- `POST /api/measurements`: 201 registrado, 422 campos incorrectos, 409 identidad
  `(device_id, sequence)` duplicada; mensajes comprensibles y errores por campo.
- `GET /api/measurements?device_id=hydromate-01&limit=20`: historial por recepción.
  `sequence=N&limit=1` permite recuperar exactamente una identidad para reintentos.
- `GET /api/measurements/latest?device_id=hydromate-01`: última fila, 404 sin datos.
- `GET /api/devices/hydromate-01/status`: `no_data`, `recent` o `stale`, fechas,
  edad y umbral. Describe antigüedad de telemetría, no presencia MQTT ni salud
  eléctrica. Umbral 120 s por defecto (`TELEMETRY_FRESHNESS_SECONDS`).
- `real_only=1` en consultas/estado excluye versiones sin origen, identidades
  `test-*` y sensores simulados. Origen declarado no autentica un sensor.
- Android producción solicita `real_only=1`, exige HTTPS y rechaza además
  `synthetic_test` o cualquier origen simulado. Conserva desarrollo/demo debug
  separado, sin fallback. Usa cabecera `X-HydroMate-Freshness-Seconds` del GET
  para calcular el estado de esas mismas filas, evitando mezclar respuestas.

## Referencia histórica preservada

# Telemetría v2 física — 2026-10-07

v2 implementada en Laravel/PostgreSQL/Android e integrador local. Firmware
preparado; ejecución física según STATUS. Contrato v1 preservado en
[TELEMETRY_CONTRACT_V1.md](TELEMETRY_CONTRACT_V1.md) y aceptado sin `message_version`.
Los endpoints e índice único `(device_id, sequence)` no cambian.

## Mensaje v2

```json
{"message_version":2,"device_id":"hydromate-01","sequence":1,"reason":["periodic_poc"],"temperature_c":24.3,"light_lux":450.5,"water_present":true,"ph":6.2,"tds_ppm":650,"sources":{"temperature_c":"real","light_lux":"real","water_present":"real","ph":"real","tds_ppm":"simulated"}}
```

Este ejemplo describe el formato; sus números no acreditan mediciones físicas.

| Campo | Validación / significado |
|---|---|
| message_version | Entero JSON 2 obligatorio para v2; no cadena "2" |
| device_id | Identidad estable, string no vacío de hasta 64; MQTT restringe a letras/dígitos/_/- |
| sequence | Entero positivo hasta bigint; misma adquisición pendiente conserva objeto y secuencia |
| reason / sample_number | Opcionales; límites heredados v1 |
| temperature_c | Número 0–50 °C |
| light_lux | Número 0–100 000 lux; no PAR ni porcentaje |
| water_present | Booleano JSON; false es nivel bajo válido, no dato faltante |
| ph | Número 0–14, sin unidad |
| tds_ppm | Número 0–1000 ppm; no EC |
| sources | Cinco claves de sensores exactas; cada una `real` o `simulated` |

v2 exige los cinco valores y su origen. Sensor inválido/null bloquea registro;
firmware no sustituye por cero ni publica una lectura antigua como nueva.
No enviar porcentajes/estados v1 junto a v2. Campos antiguos quedan null en BD
para v2; v1 conserva sus valores y tiene campos nuevos null.
Estos límites son del prototipo, no objetivos de cultivo ni prueba de autenticidad.
El origen lo declara el productor; la API no comprueba físicamente el sensor.

## MQTT y confirmación de persistencia

- Telemetría: `hydromate/{device_id}/telemetry`, JSON UTF-8, no retained.
- ACK: `hydromate/{device_id}/ack`, `{"sequence":1,"status":"stored"}`.
- Estados ACK: stored, rejected, conflict. Solo stored permite retirar pendiente.
- PubSubClient publica QoS 0 y reintenta idéntico objeto cada 5 s; ACK de aplicación
  confirma persistencia y es distinto del ACK de transporte MQTT.
- Bridge Paho suscribe QoS 1, confirma transporte después de guardar bandeja
  SQLite local y procesa POST sin acceder directamente a PostgreSQL.
- API 201 → stored; 422/otros 4xx → rejected; timeout/conexión/5xx → pendiente,
  reintentos con espera creciente hasta 30 s. No renumera ni altera el payload.
- 409 → stored solo si consulta y verifica igualdad de todos los campos enviados.
  Búsqueda limitada a 100 recepciones; si no prueba igualdad marca conflict para
  revisión. Mismo identificador con otro contenido no sobrescribe la bandeja.
- Firmware (D81) guarda **cada muestra** en una cola LittleFS de 2048 registros
  antes de enviarla y la retira solo con ACK `stored`. Envía de una en una, en orden
  de secuencia; una muestra solicitada desde la app pasa al frente. Reserva bloques
  de 100 secuencias; reiniciar salta el bloque; huecos permitidos.
- Si se borra NVS, reconciliar identidad/secuencia antes de reutilizar torre.
- Bandeja bridge persiste tras reinicio.

## Desconexión prolongada (D81)

Política de qué se conserva y qué se pierde mientras no hay ACK (Wi-Fi, broker,
bridge o API caídos):

| Información | Tratamiento |
|---|---|
| Arranque, cambio de nivel, cambio de sensor (umbral), sensor que falla o vuelve, cambio de bomba/dosificación (`actuator_change`) | **Se conserva siempre** a resolución completa (mínimo 750 ms entre muestras). Solo se descarta si la cola está llena de eventos. |
| Solicitudes desde la app (`requested`) | Se conservan y se envían primero al reconectar. |
| Respaldo periódico | Pasa de 30 s a **5 min** mientras haya cola; es lo primero que se descarta al llenarse (el más antiguo). |
| Muestra en vuelo | Nunca se descarta. |
| Cualquier descarte | No es silencioso: la siguiente muestra lleva `queue_dropped:N` en `reason` con el número de muestras perdidas antes de ella. |
| Cambios entre dos lecturas (500 ms) | No se registran; la telemetría no es un registrador continuo. |

- Capacidad: 2048 × 128 B = 256 KB. Solo con periódicas cada 5 min son ≈ 7 días;
  con un evento por minuto, ≈ 34 h. El índice usa 32 KB de RAM.
- Cada registro lleva CRC32; un corte de energía durante una escritura invalida solo
  ese registro (`QUEUE slots=... corrupt=N` al arrancar). Todo lo confirmado se conserva
  tras reinicio o corte de energía.
- El JSON se reconstruye del registro en cada reintento: misma secuencia → mismos bytes,
  así el bridge reconoce duplicados.
- `captured_at` es la hora de adquisición. La API ordena listados, `latest` y `status`
  por `COALESCE(captured_at, created_at)`: una muestra reenviada horas después no
  reemplaza a la lectura más reciente. Sin NTP, `captured_at` es null y la muestra cae
  en el orden de recepción (limitación documentada).
- Firmware anterior: si al actualizar queda un pendiente NVS, se envía primero tal cual
  y se borra con su ACK.
- Prueba física: `docs/PRUEBA_DESCONEXION.md`.

## Tiempo, cadencia y etiquetas

Laravel asigna created_at/updated_at en UTC: recepción, no adquisición. Android
muestra fecha local, última recepción e historial. No se afirma "en vivo".
Respaldo cada 30 s en línea y cada 5 min con cola pendiente; eventos siempre. Con red
caída conserva el historial según la política D81 (sección anterior). Las vistas
ordenan por adquisición; la recepción tardía sigue visible en created_at.

TDS fijo 650 ppm simulado, identificado en Android. Ensayos PC usan `test-*`,
synthetic_test y TODOS los sources simulated. No son filas de sensores físicos.

## Red de banco y nube

Banco: API 127.0.0.1:8000; teléfono por adb reverse; broker autenticado 1884
en loopback e IP Wi-Fi. MQTT LAN sin TLS es excepción acotada de banco. Mosquitto
anterior 1883 conservado. BD local no cambia exposición previa.
Nube pendiente: HTTPS, MQTT/TLS y ACL por torre, API protegida, credenciales/datos
separados del compañero. Firmware incluye TLS con CA, sin fallback inseguro.
