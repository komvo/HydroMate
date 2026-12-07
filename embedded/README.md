# Firmware de telemetría — incremento21/10/2026

embedded/HydroMateTelemetry implementa v3: DS18B20, BH1750, flotador y pH ADS1115;
TDS Meter V1.0/Gravity analógico habilitado en ADS1115 A1; EC independiente sin driver.
Ausencia/invalidez transmite null y origen; no TDS simulado de sustitución.
Conserva identidad, pendiente NVS, secuencias y ACK después de persistencia.
Copiar secrets.example.h como secrets.h privado: Wi-Fi, MQTT_HOST público
hydromate-kevin.duckdns.org, MQTT_PORT8884, cuenta MQTT, TLStrue y CA raíz emisora.
No setInsecure; espera NTP y valida CA/hostname. Compilar sin
HYDROMATE_ALLOW_PLAIN_LAN; el opt-in solo habilita banco RFC1918. Desarrollo y
configuración privada actuales permanecen independientes, sin carga automática.
Guía ../docs/PUBLIC_ACCESS.md y ../docs/INTEGRATION.md; contrato v3 en docs.

## Adquisición y envío

`HydroMateTelemetry/HydroMateTelemetry.ino` adapta el sketch original de sensores,
que permanece intacto en `Documentos PDC/tests/PruebaSensores1.ino`.
Además de adquirir y transmitir, gobierna la bomba de recirculación, la alarma y los
cuatro canales de dosificación A/B/pH Up/pH Down (D80).

## Control remoto (D83)

- Suscribe `hydromate/{id}/commands/control` y responde en `.../commands/result`.
- Acciones: `pump_pause` (10–1800 s), `pump_resume`, `dosing_auto`, `dose_pulse` (100 ms al
  tope de 5 s). La tarea `safety` las aplica: la pausa solo apaga; reanudar devuelve la
  decisión al flotador; el pulso pasa por los interbloqueos de D80 y se rechaza con `BUSY`
  si hay otra dosis o mezcla (ya no se encola, tampoco `DOSE TEST`).
- Una orden a la vez, ids repetidos ignorados, vigencia ≤ 35 s con NTP.
- `HYDROMATE_REMOTE_CONTROL_ENABLED 0` rechaza todo con `REMOTE_DISABLED`.
- Serie: `CONTROL id=... action=... ticket=...` y `CONTROL_RESULT id=... status=... reason=...`.
- Pruebas: `pump_control_test.cpp` (pausa, nivel bajo con prioridad, reanudar sin agua) y
  `dosing_control_test.cpp` (resultado del pulso remoto y `BUSY`).

## Salida: luces de la torre (28/11)

- **GPIO33, activo en alto**, a la entrada de MOS1 B. Las barras (con sus propias
  resistencias) reciben +5 V del XL4015 #2 y MOS1 B conmuta su negativo. Ya no hay placas
  del clip ni pulso al botón S1; MOS2 A queda libre.
- Lógica en `lights_control.h`, probada en PC con `scripts/tests/lights_control_test.cpp`:
  prende de `HYDROMATE_LIGHTS_ON_MIN` a `HYDROMATE_LIGHTS_OFF_MIN` (06:00–22:00, valores de
  banco) en hora local con `HYDROMATE_LIGHTS_UTC_OFFSET_MIN` (−360, México). Un horario que
  cruza la medianoche también funciona.
- Sin hora de NTP queda apagada (`NO_CLOCK`). La controla `loop()`: no es salida de seguridad.
- Serie: `LIGHT state=DAY|NIGHT|NO_CLOCK|FORCED_ON|FORCED_OFF mode=AUTO|ON|OFF on=0|1` en cada
  cambio. Banco: `LIGHT STATUS`, `LIGHT ON`, `LIGHT OFF` y `LIGHT AUTO`; ON y OFF duran hasta
  `LIGHT AUTO` o un reinicio.
- `HYDROMATE_LIGHTS_ENABLED 0` deja la salida siempre apagada.
- Límites: el estado de las luces no viaja en la telemetría ni hay orden remota. No se ha
  probado en la estación que GPIO33 quede apagado durante el arranque.

## Dosificación (D80)

- Servos MG90S de giro continuo con liga de cierre (25/11): A = GPIO13, B = GPIO26,
  pH Up = GPIO18, pH Down = GPIO19, 50 Hz. Cerrado = sin pulsos (la liga cierra, también sin
  energía); abierto = `HYDROMATE_SERVO_OPEN_US_*` de cada canal, medido con
  `embedded/ServoBench` (`docs/PRUEBA_VALVULAS_LIGA.md`). `HYDROMATE_SERVO_CONTINUOUS 0`
  vuelve al modo de servos de posición (SG90).
- Lógica en `dosing_control.h`, probada en PC con `scripts/tests/dosing_control_test.cpp`;
  la tarea `safety` decide y mueve los servos. Interbloqueos, límites y fallas: DECISIONS D80.
- Automático apagado por defecto; requiere `DOSE AUTO ON` y calibración vigente.
- Comandos serie (115200, fin de línea `
`):
  - `DOSE STATUS` · `DOSE TEST A|B|UP|DOWN <ms>` · `DOSE RESET` · `DOSE AUTO ON|OFF`
  - `CAL SHOW` · `CAL PH <buffer>` (dos veces) · `CAL PH SAVE` · `CAL TDS <ppm>` ·
    `CAL CHECK PH|TDS <referencia>` · `CAL CLEAR`
- Serie: `DOSE phase=... channel=... block=... fault=... pulses=a,b,up,down phase_ms=... uptime_ms=...`
  en cada cambio; `DOSE_FAULT INTERRUPTED_AT_BOOT` al arrancar si quedó una dosis a medias.
- Prueba física pendiente: `docs/PRUEBA_DOSIFICACION.md`. Calibración: `docs/CALIBRACION.md`.

## Wi-Fi por Bluetooth (D61)

- Alta con la app ESP BLE Provisioning (seguridad 1, código `HYDROMATE_BLE_POP` en secrets.h).
- Se abre si no hay red, con `WIFI SETUP` por serie o con BOOT sostenido 3 s. `WIFI STATUS`,
  `WIFI FORGET`. La red dada por Bluetooth tiene prioridad sobre `WIFI_SSID` de secrets.h.
- Compilar con el esquema `PartitionScheme=huge_app` (3 MB de app; con Bluetooth ocupa ~1.97 MB). Pasos y pruebas:
  `docs/PRUEBA_WIFI_BLE.md`.

## Banco de servos

`embedded/ServoBench/ServoBench.ino`: mueve un servo a la vez por serie (CH, US, OFF, RUN,
OPEN, NEUTRAL, STATUS). Sin protecciones: solo para el banco, nunca en la torre.

## Salida: bomba de recirculación

Cableado real (D77; no hay NOR 74HCT02, esa compuerta solo existió en la simulación Proteus):
- **GPIO25, activo en alto**, directo a la entrada del módulo MOSFET D4184 (MOS1 A), con
  **pull-down de 10 kΩ a GND y sin pull-up**: durante el arranque o un reinicio el pin queda en
  alta impedancia y la bomba apagada. GND del ESP32, del módulo y de la fuente de 24 V unidos.
- Bomba 24 V con diodo flyback y fusible retardado.
- **GPIO23: alarma, activa en alto** (LED con 680 Ω).
- El flotador (GPIO27) solo entra al ESP32. **El corte por nivel bajo depende del firmware**:
  la tarea `safety` está vigilada por el watchdog de tareas (3 s); si deja de correr, el ESP32
  se reinicia y el pull-down deja la bomba apagada.

Lógica (`pump_control.h`, probada en PC con `scripts/tests/pump_control_test.cpp`):
- La bomba arranca solo después de confirmar agua durante 5 s, también tras un reinicio o al
  recuperar el nivel.
- Funciona de forma continua mientras haya agua. El ciclo ON/OFF se activa con
  `HYDROMATE_PUMP_OFF_MS > 0`. Son valores de banco, no un riego definido.
- Al perder el agua se apaga de inmediato (sin esperar el antirrebote).
- La alarma se enciende con nivel bajo, con temperatura/pH/TDS inválidos o con `HALT`.
- La tarea FreeRTOS `safety` es la dueña de los pines. Corre cada 20 ms con prioridad mayor que
  `loop()`, así que las esperas de Wi-Fi/TLS/MQTT no retrasan el corte. Si no se puede crear, los
  pines quedan en apagado. Serie: `SAFETY_WDT_FAIL` si no se pudo activar el watchdog.
- Serie: `PUMP state=RUNNING|WAITING_RESTART|BLOCKED_LOW_LEVEL|CYCLE_OFF|PAUSED alarm=0|1`.
- Banco (D85): `PUMP STATUS`, `PUMP PAUSE <1-1800 s>`, `PUMP RESUME` para repetir arranques al
  medir corriente sin mover el flotador. Solo detienen o devuelven la decisión al flotador.

**Límites:**
- No hay orden remota de bomba: la decisión es local y MQTT solo pide mediciones.
- El estado de la bomba no viaja en la telemetría v3; incluirlo requiere cambiar el contrato.
- `HYDROMATE_PUMP_ENABLED 0` deja la salida siempre apagada.
- La corriente de arranque real de la bomba sigue sin medirse.
- **El control de la bomba desde el ESP32 no se ha probado físicamente.** La prueba del 28/10 fue
  la bomba conectada directo a 24 V, sin módulo MOSFET. Primero probar con una carga de prueba
  (LED o foco de 24 V): apagada al arrancar/reiniciar, prende 5 s después de confirmar agua y se
  apaga al instante sin agua.

- DS18B20 GPIO 4, flotador GPIO 27 (LOW = agua).
- I2C SDA21/SCL22: BH1750 y ADS1115 0x48; pH A0 y TDS A1.
- pH usa la calibración guardada con `CAL PH SAVE`; sin ella conserva M=-5.579 y B=14.066
  de la prueba previa, etiquetado `ph_calibration=default`, y no se dosifica.
- TDS: mediana de nueve tensiones, [fórmula SEN0244 del fabricante](https://wiki.dfrobot.com/sen0244) y factor configurable;
  compensación DS18B20 cuando válido. Si falta temperatura, referencia25°C,
  identificada en Android sin inventar una temperatura medida. EC no se deriva.
- JSON v3: respaldo cada30s y envío por cambios filtrados. sensor_config.h fija
  adquisición500ms, antirrebote del flotador150ms y separación mínima750ms.
  Umbrales de cambio: luz50lux o30% (ruido mínimo5lux), pH0.20, temperatura1°C,
  TDS50ppm o20% (ruido mínimo10ppm). No son límites de cultivo.
- DS18B20 se convierte asincrónicamente a10bits; diagnóstico SENSORS anuncia
  cantidad detectada en GPIO4. Si es inválido, temperature_c queda null.
- NVS reserva secuencias por bloques de 100. Cada muestra se guarda en la cola
  LittleFS `/queue.bin` (D81, `offline_queue.h`, probada con `offline_queue_test.cpp`)
  antes de publicar; se reintenta el mismo objeto cada 5 s hasta ACK `stored` y luego
  sale la siguiente de inmediato. Política de descarte: docs/TELEMETRY_CONTRACT.md.
- Serie: `QUEUE slots=2048 queued=N corrupt=N` al arrancar, `SAMPLE ... queued=N dropped=N`,
  `STORED ... queued=N`, `QUEUE_EVICT sequence=... kind=0|1|2`.
- `rejected`/`conflict` detienen envío y conservan pendiente para diagnóstico.
- Sensores inválidos transmiten null/invalid; los demás continúan. Cero es válido
  para TDS si la conversión física está dentro de rango. Flotador no permite
  detectar por software un cable roto.
- MQTT recibe exclusivamente solicitudes de adquisición en
  hydromate/hydromate-01/commands/measure, con UUID/plazo; deduplica y vence de forma
  segura, sin actuar salidas. reason incluye request:UUID en la muestra solicitada.
  La muestra solicitada se envía antes que la cola atrasada.
- Estado Wi-Fi se registra como código numérico sin imprimir credenciales; si no
  conecta, reintenta cada 30 s. El ESP32 requiere una red compatible con 2.4 GHz.
- No borrar NVS ni cambiar DEVICE_ID con mensajes pendientes sin reconciliar la
  identidad. Si se borra toda NVS, usar identidad nueva o reconciliar con la BD.

Dependencias observadas: ESP32 core 3.3.11; BH1750 1.3.0, OneWire 2.3.8,
DallasTemperature 4.0.6, Adafruit ADS1X15 2.6.2, BusIO 1.17.4.
CLI aislado: PubSubClient 2.8 y ArduinoJson 7.4.2 en `.local/arduino-libraries`.
Fuentes de esos ZIP: [PubSubClient v2.8](https://github.com/knolleary/pubsubclient/tree/v2.8)
y [ArduinoJson v7.4.2](https://github.com/bblanchon/ArduinoJson/tree/v7.4.2).
Integrador: [documentación oficial Paho](https://eclipse.dev/paho/files/paho.mqtt.python/html/client.html).

Copiar `secrets.example.h` a `secrets.h`, excluido de Git. Configurar Wi-Fi y broker.
MQTT sin TLS es únicamente la etapa de banco LAN; para nube usar MQTT_TLS=true,
puerto TLS, CA válida, reloj sincronizado y credenciales/ACL del despliegue real.
No se usa `setInsecure()` ni hay fallback de TLS a conexión sin cifrado.

Compilar desde raíz, con Arduino CLI incluido en Arduino IDE:

```powershell
$cli = "$env:LOCALAPPDATA/Programs/Arduino IDE/resources/app/lib/backend/resources/arduino-cli.exe"
& $cli compile --config-file C:/Hydromate/.local/arduino-cli.yaml --jobs 2 --fqbn esp32:esp32:esp32 --libraries C:/Hydromate/.local/arduino-libraries --build-path C:/Hydromate/.local/firmware-build C:/Hydromate/embedded/HydroMateTelemetry
& $cli board list
# Verificar puerto antes de cargar; COM3 es detección actual, no constante universal.
& $cli upload --config-file C:/Hydromate/.local/arduino-cli.yaml --fqbn esp32:esp32:esp32 --port COM3 --input-dir C:/Hydromate/.local/firmware-build C:/Hydromate/embedded/HydroMateTelemetry
& $cli monitor --port COM3 --config baudrate=115200
```

Estado de carga/ejecución física y límites de evidencia: `docs/STATUS.md`.
La configuración aislada conserva `directories.data` en Arduino15 instalado y
usa `.local/arduino-user` como sketchbook; las cinco bibliotecas de sensores se
copiaron desde la instalación existente a `.local/arduino-libraries`, sin cambiar
sus fuentes originales. Evita buscar todo el sketchbook OneDrive en cada build.
Esto no implementa el controlador final. La bomba ya corre en una tarea de seguridad
separada de las esperas de sensores y red; la dosificación, cuando se agregue, debe seguir
el mismo criterio e incluir límites de dosis, exclusión Up/Down y tiempos máximos.


### Arduino IDE: ArduinoJson.h no encontrado

El IDE utiliza su sketchbook (en esta PC OneDrive/Documents/Arduino), mientras
la compilación CLI aislada usa .local/arduino-libraries. Para reutilizar las dos
bibliotecas MQTT/JSON ya descargadas en el IDE, desde la raíz:

```powershell
& scripts/install_arduino_ide_libraries.ps1
```

Si el IDE usa otro sketchbook, pasar -SketchbookPath con esa ruta. El script
copia únicamente dependencias ausentes y conserva las existentes. Si el IDE
seguía abierto y no detecta la biblioteca nueva, guardar y volver a abrirlo.
Seleccionar ESP32 Dev Module y el puerto detectado, no asumir COM3 universal.
Para MQTT TLS, MQTT_ROOT_CA debe contener el PEM real con BEGIN/END CERTIFICATE,
no una descripción, ruta ni enlace. Wi-Fi/cuenta/CA permanecen en secrets.h
ignorado por Git. No borrar NVS ni cargar con opt-in MQTT plano para producción.
