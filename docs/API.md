# Incremento vigente: API pública — 2026-10-14

## Luces, límites, alertas, perfiles, consumo y push (D87) — 17/12/2026

Todas con token de usuario (`Authorization: Bearer`). Sin acceso a la torre: 404. Rol insuficiente: 403.

| Método y ruta | Quién | Cuerpo / respuesta |
|---|---|---|
| `POST /api/devices/{id}/commands` | owner u operator | Nueva acción `{"action":"light","mode":"on\|off\|auto"}` (firmware 17/12). `mode` con otra acción → 422. La respuesta del ESP32 guarda además `light`, `light_on`, `light_mode` en `result`. |
| `GET /api/devices/{id}/lights` | rol en la torre | Último estado confirmado: `{light, light_on, light_mode, confirmed_at, command_id}`; todo `null` si nunca respondió una orden con luces. La telemetría periódica no trae las luces. |
| `GET /api/devices/{id}/limits` | rol en la torre | `ph_min/max`, `tds_min/max`, `water_temp_min/max`, `light_min/max` (lux, opcional), `offline_minutes`, `is_default`, `crop_profile {id,name}`, `light_check_hours` [8,18]. Sin guardar: predeterminados (lechuga, 10 min). |
| `PUT /api/devices/{id}/limits` | owner u operator | Los mismos campos; máximo > mínimo; `light_min`/`light_max` presentes (pueden ser `null`). Quita el perfil activo. |
| `POST /api/devices/{id}/crop-profile` | owner u operator | `{profile_id}` (base, propio o público) → copia sus rangos a los límites; `firmware_targets_unchanged: true`. |
| `GET /api/devices/{id}/alerts?status=open\|closed\|all&limit=1–200` | rol en la torre | `{open_count, alerts[]}`; cada alerta: `id, type, variable, value, limit_min, limit_max, detail, status, title, message, opened_at, closed_at, notified`. Revisa la desconexión antes de responder. |
| `GET /api/devices/{id}/energy?days=1–31` | rol en la torre | `estimated: true`, `pump_watts: 25`, `days[] {date, pump_minutes, pump_wh}`, `total_wh`. Luces sin estimar (no hay estado en telemetría). |
| `GET /api/crop-profiles` | usuario | Base (`kind: base`), propios (`mine`) y públicos de otros (`public`, con `author`). |
| `POST /api/crop-profiles` · `PUT/DELETE /api/crop-profiles/{id}` | usuario (PUT/DELETE solo el autor; base o ajeno → 403) | `name, crop, notes, source, ph_*, tds_*, water_temp_*, dli_min/max, light_hours, is_public`. |
| `POST /api/crop-profiles/{id}/clone` | usuario | Copia privada (`cloned_from_id`); el original no cambia. `name` opcional. |
| `POST /api/push-tokens` · `DELETE /api/push-tokens?token=` | usuario | Registra/borra el token FCM del teléfono; `server_push_enabled` dice si el servidor tiene Firebase. Cerrar sesión borra el token de esa sesión. |

**Alertas** (`AlertEvaluator`, al guardar cada medición real v2/v3 de hace < 15 min): `out_of_range`
(pH, TDS, temperatura del agua; luz solo de 8 a 18 h locales), `sensor_invalid` (origen `invalid`),
`low_level` (bomba `BLOCKED_LOW_LEVEL`; `CYCLE_OFF` es normal), `dosing_fault` (falla ≠ `NONE`) y
`offline` (tarea `hydromate:check-offline` cada minuto, servicio `scheduler`). Una abierta por
torre/tipo/variable; se cierra sola al normalizarse; si vuelve en < 10 min se reabre sin otro push.
Datos de prueba (`test-*`, `synthetic_test`), simulados y la cola reenviada no generan alertas.

**Push**: al abrir una alerta se envía FCM HTTP v1 a los teléfonos de todos los miembros de la torre
(título «{torre}: {tipo}»). Sin `HYDROMATE_FCM_SERVICE_ACCOUNT_B64` no se envía nada y la alerta queda
`notified: false`. Pruebas: `tests/Feature/TowerCareTest.php`.

## Control remoto hm-control-1 (H-13, D83) — 11/11/2026

| Ruta | Quién | Notas |
|---|---|---|
| `POST /api/devices/{id}/commands` | owner u operator | Cuerpo cerrado: `{"action":"pump_pause","seconds":10–1800}`, `{"action":"pump_resume"}`, `{"action":"dosing_auto","enabled":true}`, `{"action":"dose_pulse","channel":"A|B|UP|DOWN","ms":100–5000}`. Otra clave → 422. Una orden en curso por torre (409). 12/min. → 202 con `id`. |
| `GET /api/commands/{uuid}` | rol en la torre | `status`: `pending`, `sent`, `accepted`, `rejected`, `expired` (no se entregó en 30 s) o `unconfirmed` (se entregó y el ESP32 no respondió: revisar telemetría). `reason` y `result` vienen del ESP32. |
| `GET /api/internal/commands` · `POST /api/internal/commands/{id}/sent` · `POST /api/internal/commands/{id}/result` | bridge | Solo con `X-HydroMate-Bridge-Token`. La respuesta debe ser de la misma torre que la orden. |

No existen «encender bomba» ni «borrar falla»: reanudar solo devuelve la decisión al
ESP32 (que arranca si hay agua) y las fallas de dosificación se borran en el equipo.


## Autenticación y permisos por torre (H-12, D82) — 11/11/2026

**Reemplaza el acceso público de lectura descrito abajo.** Toda ruta de la app exige un
token de usuario; el bridge usa una credencial de servicio distinta.

| Ruta | Quién | Notas |
|---|---|---|
| `POST /api/auth/login` | público | `{email, password, device_name}` → `{token, expires_at, user, devices[]}`. 5 intentos/min por correo+IP, 20 por IP. Misma respuesta 401 para correo inexistente o contraseña mala. |
| `POST /api/auth/logout` | usuario | Revoca el token usado. |
| `GET /api/me` | usuario | Usuario y torres con su rol. |
| `GET /api/measurements?device_id=` | rol en la torre | `device_id` ahora es obligatorio. |
| `GET /api/measurements/latest?device_id=` | rol en la torre | |
| `GET /api/devices/{id}/status` | rol en la torre | |
| `POST /api/devices/{id}/measurement-requests` | owner u operator | viewer → 403. |
| `GET /api/measurement-requests/{uuid}` | rol en la torre de la solicitud | |
| `POST /api/measurements`, `GET /api/internal/measurements`, `GET /api/internal/measurement-requests` | bridge | Cabecera `X-HydroMate-Bridge-Token`. Nunca un token de usuario. Sin token configurado en producción → 503. |

- Token: `Authorization: Bearer <token>` (Sanctum, habilidad `app`, vence a los
  `HYDROMATE_TOKEN_DAYS` = 30 días). Sanctum solo acepta tokens, no sesión de navegador.
- Sin acceso a una torre la respuesta es **404**, igual que si no existiera: no se pueden
  descubrir torres ajenas. Sin token: 401. Rol insuficiente: 403.
- Roles: `owner` (administra), `operator` (puede pedir acciones: lecturas hoy, control
  remoto cuando exista), `viewer` (solo lectura). El control remoto de bomba o dosificación
  queda condicionado a `device.operate` y nunca a un acceso público.
- No hay registro público. Administración (en el contenedor `api`):
  `php artisan hydromate:user <correo> <nombre> [--generate]`,
  `hydromate:tower <device_id> <nombre>`, `hydromate:grant <device_id> <correo> <rol>`,
  `hydromate:revoke <device_id> <correo>`, `hydromate:logout-all <correo>` (teléfono perdido).
  Cambiar la contraseña con `hydromate:user` cierra todas las sesiones de esa cuenta.
- Pruebas: `tests/Feature/AuthorizationTest.php` (aislamiento entre usuarios, roles, tokens
  vencidos/revocados/sin habilidad, credencial del bridge, límite de intentos, comandos).


HTTPS9443 permite consultas GET/HEAD y la solicitud limitada de adquisición
descrita abajo. POST /api/measurements permanece interno para el bridge.
Guía [PUBLIC_ACCESS](PUBLIC_ACCESS.md). La referencia histórica se conserva abajo.

## Solicitar una medición nueva — incremento21/10/2026

- POST /api/devices/{device_id}/measurement-requests con cuerpo {}:202 con id UUID,
  state=pending y expires_at. Solo torres ya registradas, máximo12 solicitudes/min;
  clics concurrentes reutilizan una solicitud pendiente. No acepta acciones ni
  parámetros de actuadores. 404 torre desconocida,422 cuerpo incorrecto,429 límite.
- GET /api/measurement-requests/{UUID}: pending, stored o expired; stored incluye
  la measurement correlacionada. Nunca sustituye una respuesta pendiente por
  una lectura anterior. Plazo30s; metadata efímera90s en caché de archivos existente.
- GET /api/internal/measurement-requests: exclusivo de la red privada; el bridge
  consulta solicitudes y las publica por MQTT. No expuesto por Nginx público.

Este incremento conserva lecturas públicas y limita la nueva escritura a pedir
adquisiciones; no incorpora autenticación completa ni comandos genéricos.
Android consulta automáticamente lecturas en primer plano cada2s. Su botón de
refresco crea solicitud, espera medición correlacionada y luego consulta historial.

## Actualización de integración — 14/10/2026

Vigente [contrato v3](TELEMETRY_CONTRACT.md): seis variables con origen explícito,
valores null para ausencia/invalidez, EC independiente y hora de adquisición UTC.
v1/v2 siguen aceptadas. `real_only=1` filtra simulaciones en historial/última/estado;
`sequence=N` permite recuperar una fila exacta por identidad.
`GET /api/devices/{device_id}/status` devuelve no_data/recent/stale y fechas;
no representa una prueba de conexión MQTT. Historial incluye cabecera
`X-HydroMate-Freshness-Seconds` (120 por defecto), usada por Android para
evaluar antigüedad sin ocultar una adquisición vieja recibida recientemente.
Todos los sensores se consultan en una misma fila; no se requieren endpoints
separados por temperatura/pH/nivel/luz/TDS/EC. Detalles y pruebas reproducibles:
[INTEGRATION](INTEGRATION.md).

## Referencia histórica v1: primer cliente Android

Los ejemplos siguientes conservan el banco inicial; no describen la exposición
pública actual ni el contrato físico v3. Prevalecen las secciones anteriores,
TELEMETRY_CONTRACT.md y PUBLIC_ACCESS.md. La restricción de no exponer el POST
de mediciones sigue vigente; las consultas y solicitudes limitadas sí tienen
acceso público por HTTPS9443.

Base de desarrollo: http://127.0.0.1:8000. JSON; enviar Accept: application/json.
El primer banco Android usaba LAN o USB reverse; producción usa HTTPS9443.
Regla del banco inicial: no exponerlo directamente a Internet. El despliegue
actual aplica Nginx y rutas restringidas; filtro no equivale a autorización.

## Registrar
Actualización 07/10: también acepta v2 físico en los mismos endpoints. Ver
TELEMETRY_CONTRACT.md: message_version=2 entero JSON, lux, water_present booleano
y sources por variable. Campos antiguos se conservan para v1 y quedan null en
filas v2. No mezclar porcentajes y lux en el mismo POST.

POST /api/measurements con Content-Type: application/json:
```json
{"device_id":"hydromate-01","sequence":1,"sample_number":1,"reason":["startup"],"temperature_c":24.3,"light_pct":65.2,"light_state":"MEDIA","water_level_pct":82.4,"water_level_state":"LLENO","ph":6.2,"tds_ppm":650}
```
201: objeto {status, message, measurement}. 409: medición duplicada, sin modificar
la original. 422: {message, errors}, indicando campos inválidos.
No reutilizar device_id + sequence para una lectura distinta.

## Consultar
- GET /api/measurements?device_id=hydromate-01&limit=20: array JSON, más reciente
  primero; [] si no hay filas. Limit 1–100, predeterminado 20; inválido devuelve 422.
- GET /api/measurements/latest?device_id=hydromate-01: objeto de medición;
  404 con {status:"error",message:"No hay mediciones"} si aún no existe.
Sin filtro se consultan todas las torres: Android debe enviar device_id.
Las mediciones incluyen id, campos del POST y created_at/updated_at del servidor.
Orden de consulta: created_at e id descendentes; no depende del valor sequence.
Los campos físicos obligatorios conservan rangos de ARCHITECTURE, aún de prototipo.

## Datos de prueba actuales
Dispositivo test-api-0865fd385681; 11 lecturas sintéticas. No son sensores reales.
No usar este dispositivo como identidad del ESP32 físico.

## Contrato del productor
Ver TELEMETRY_CONTRACT.md para unidades, reintentos, secuencia persistente, sensores
ausentes y tiempo de recepción. Ejemplos ejecutables: tests/Fixtures/telemetry
dentro del backend. No se añadieron campos ni cambiaron endpoints en el paso 2.

## Cuentas y torres por la app (D86, 07/12/2026)

| Método y ruta | Quién | Cuerpo | Respuesta |
|---|---|---|---|
| `POST /api/auth/register` | público (3/min por IP) | `name`, `email`, `password` (10+), `device_name` | 201 como login (token, user, devices vacío); 422 correo repetido o contraseña corta |
| `POST /api/devices/announce` | la torre (público, 6/min) | `device_id`, `secret` (64 hex), `pop_hash` = sha256("id:código") | 200 `mqtt_username`, `mqtt_password`, `claimed`; 409 `ID_TAKEN` |
| `POST /api/devices/claim` | usuario con token (10/min) | `device_id`, `code`, `name` opcional | 200 `{device_id, name, role: owner}`; 404 `NOT_ANNOUNCED` (reintentar); 422 `BAD_CODE` |
| `GET /api/internal/mqtt/passwd` | Mosquitto (token del bridge; el proxy no la publica) | — | texto `id:$7$...` por torre |
| `GET /api/version` | público | — | `{commit}` desplegado |
