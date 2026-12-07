# Prueba del alta de Wi-Fi por Bluetooth (D61, 25/11)

El firmware de la torre abre el alta por Bluetooth con la librería WiFiProv de Espressif
(seguridad 1: sesión cifrada y código de posesión). Se usa la app gratuita **ESP BLE
Provisioning** de Espressif (Android/iOS). La app HydroMate todavía no hace el alta.

## Antes de cargar

1. En `embedded/HydroMateTelemetry/secrets.h` (privado) agregar el código de posesión, de
   8 caracteres o más, que no sea la contraseña del Wi-Fi:
   `#define HYDROMATE_BLE_POP "elige-un-codigo"`
2. Esquema de particiones **Huge APP (3MB No OTA/1MB SPIFFS)**: en Arduino IDE, Herramientas →
   Partition Scheme; con arduino-cli, `--fqbn esp32:esp32:esp32:PartitionScheme=huge_app`.
   Con Bluetooth el firmware ocupa 1 965 296 bytes (25/11): no cabe en el esquema de siempre
   (1.25 MB) y llenaría el 93 % de "No OTA"; en Huge APP queda en ~62 %.
3. El cambio de esquema reformatea la cola LittleFS: cargar **con la cola vacía** (monitor
   serie: `QUEUE ... queued=0`). Calibración, secuencias y diario de dosis están en la NVS,
   que no se mueve, y se conservan.

## Cuándo se abre el alta

Orden al arrancar: alta pedida → red dada por Bluetooth → `WIFI_SSID` de `secrets.h` →
alta (si no hay ninguna red). Para pedirla:
- Comando serie `WIFI SETUP`, o
- Mantener el botón **BOOT** 3 s con la torre ya encendida (no al encender: eso entra al
  cargador del ESP32).

La torre se reinicia y anuncia `PROV_hydromate-01`. Bomba, dosificación y muestras siguen
funcionando mientras tanto. Otros comandos: `WIFI STATUS`, `WIFI FORGET` (borra la red
dada por Bluetooth y vuelve a `secrets.h` o al alta).

## Etapas

| # | Prueba | Cómo | Resultado esperado |
|---|---|---|---|
| 1 | Compila y cabe | Compilar con `huge_app`. | Sin error de tamaño. |
| 2 | Arranque sin cambios | Cargar con `WIFI_SSID` lleno y sin pedir alta. | `WIFI red de secrets.h`, `MQTT_CONNECTED`, telemetría como antes. |
| 3 | Pedir alta por serie | `WIFI SETUP`. | Reinicio; `WIFI alta pedida`, `WIFI_PROV_START`. La bomba sigue la lógica del flotador. |
| 4 | Alta con la app | App ESP BLE Provisioning → Provision New Device → sin QR → elegir `PROV_hydromate-01` → código de posesión → red de 2.4 GHz y contraseña. | `WIFI_PROV_CRED ssid=...` (nunca la contraseña), `WIFI_PROV_OK`, `WIFI_PROV_END`, `MQTT_CONNECTED`. |
| 5 | Código incorrecto | Repetir 3–4 con un código equivocado. | La app no se conecta; la torre sigue anunciando. |
| 6 | Contraseña de Wi-Fi incorrecta | Repetir 3–4 con contraseña mala. | `WIFI_PROV_FAIL contraseña incorrecta`; se puede reintentar desde la app. |
| 7 | Persistencia | Desconectar y reconectar la energía. | `WIFI red dada por Bluetooth` sin abrir el alta. |
| 8 | Botón BOOT | Mantener BOOT 3 s. | `WIFI_SETUP boton BOOT` y reinicio en alta. |
| 9 | Olvidar | `WIFI FORGET`. | Reinicio; usa `secrets.h` (o abre el alta si está vacío). |
| 10 | Sin código | Compilar sin `HYDROMATE_BLE_POP` y pedir alta. | `WIFI_PROV_OFF`; Bluetooth no se abre. |

Guardar el log de cada etapa en `docs/evidence/wifi-ble-AAAA-MM-DD.txt`. No marcar una
etapa como comprobada sin su log.

## Agregar torre desde la app HydroMate (D86, 07/12/2026)

La app ya hace el alta sin ESP BLE Provisioning: Más › Cuenta › **Agregar torre**.

| # | Prueba | Cómo | Resultado esperado |
|---|---|---|---|
| 11 | Código de la torre | Monitor serie: `WIFI CODE`. | `WIFI_CODE torre=<id> codigo=XXXXXXXX` (mismo tras reiniciar). |
| 12 | Crear cuenta | App: Crear cuenta (nombre, correo, contraseña de 10+). | Sesión abierta, sin torres. |
| 13 | Alta completa | Torre en alta (BOOT 3 s o `WIFI SETUP`). App: Agregar torre → elegir `<id>` → código y nombre → elegir la red de la lista → contraseña. | Serie: `WIFI_PROV heap despues=` ≥ 40000, `WIFI_PROV_OK`, `WIFI_SETUP_DONE` (reinicio), `ANNOUNCE_OK`, `MQTT_CONNECTED`. App: «¡Torre agregada!» y la torre activa en Inicio. |
| 13b | Lista de redes | En el paso de red. | Solo redes de 2.4 GHz que la torre oye, la más fuerte primero; «Buscar de nuevo» y «Otra red…» funcionan. |
| 14 | Código incorrecto | Igual que 13 con otro código. | App: «El código de la torre no es correcto»; la torre sigue anunciando. |
| 15 | Wi-Fi incorrecto | Igual que 13 con contraseña mala. | App: «La contraseña del Wi-Fi no es correcta»; se puede reintentar. |
| 16 | Usuario MQTT propio | Tras 13, reiniciar la torre. | `ID torre=<id> ... mqtt=propio`, `MQTT_CONNECTED` sin anunciar otra vez. |

Resultado 07/12/2026 (torre `hydromate-01`, Xiaomi Android 14): 13 ✔ por etapas tras las correcciones
de D86 (memoria del arranque de alta, lista de redes, tiempo de espera del anuncio). Desde la PC
(`bleak`): sesión con el código ✔, `prov-scan` 4 redes en 4.9 s ✔. Torre: `WIFI_PROV_OK` →
`WIFI_SETUP_DONE` → `ANNOUNCE_OK vinculada=1` → `MQTT_FAIL code=5` (Mosquitto cargando la contraseña)
→ `MQTT_CONNECTED` → `STORED`. Falta repetir 13 completa desde la app con este firmware.
