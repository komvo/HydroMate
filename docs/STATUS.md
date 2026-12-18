# Estado actual de HydroMate

## Al 17/12/2026 — entrega 1.0.0 (D87, rama `entrega-final-1.0`, pendiente de llevar a `main`)

**Hecho y probado:**
- Luces con orden `light` (on/off/auto), con el último estado confirmado y su hora en Control.
- Límites por torre y alertas: fuera de rango, sensor inválido, nivel bajo, falla de dosificación y sin conexión.
- Servicio `scheduler` en el compose para el aviso sin conexión.
- Perfiles de cultivo:
  - 3 base con fuente (lechuga, albahaca, fresa).
  - Crear, editar, duplicar, clonar públicos y activar.
- Modo automático/manual con la nota de las protecciones.
- Energía estimada de la bomba.
  (En la 1.0.1 ya no se muestra en la app.)
- App 1.0.1 (18/12): pestañas con el dedo, «Dosificación» en Control y sin consumo estimado ni Créditos (D87).
- Estado de calibración en Control.
- App **1.0.0** (versionCode 10) con APK release firmado.
- Pruebas:
  - PHPUnit, puente MQTT y JVM de Android en verde.
  - `lintDebug` sin errores.
  - `assembleRelease` firmado.

**Hecho sin probar de punta a punta:**
- Push FCM. El servidor y la app están listos y hay una prueba con FCM simulado.
- Falta crear el proyecto de Firebase y poner sus dos archivos fuera del repositorio (`PUSH_FIREBASE.md`).
- Mientras tanto, las alertas se ven en la app y en Inicio.

**Necesita firmware o la torre:**
- La telemetría periódica no trae el estado de las luces, así que no se estima su consumo.
- La calibración solo se hace por serie en la torre: pH y TDS siguen en `default` desde el 14/12.
- Faltan capturas y recorrido con TalkBack en el teléfono real. Las capturas actuales son del emulador.

---

## Al 14/12/2026

**En producción** (`https://hydromate-kevin.duckdns.org:9443`, `/api/version` = commit vivo; la
VPS se actualiza sola desde `main` cada 2 min):
- Cuentas y torres por usuario (D82), control remoto (D83) y versión visible: desplegados el 06/12.
- Alta sin administrador (D86, 07/12): cuenta creada en la app; «Agregar torre» pasa el Wi-Fi por
  Bluetooth eligiendo la red de una lista que escanea la torre (solo 2.4 GHz); la torre se anuncia
  y recibe su propio usuario MQTT; Mosquitto recarga las contraseñas cada 10 s.

**Probado con la torre real el 07/12** (`hydromate-01`, Xiaomi Android 14): alta por Bluetooth
completa, reinicio, anuncio, MQTT con usuario propio y lecturas guardadas. Correcciones que salieron
de esa prueba en D86 (memoria del arranque de alta, tiempo de espera del anuncio, lista de redes).

**Calibración:** el usuario ajustó los sensores (08/12), pero `CAL SHOW` (14/12) muestra pH y TDS en
`default`, sin fecha: falta la calibración por serie de `CALIBRACION.md`. Sin ella no hay dosificación automática.

**Pendiente — software:**
- Resuelto 14/12: una muestra en conflicto (1801, captada el 07/12) ya no detiene la cola; queda apartada
  en NVS (`QUEUE QUARANTINE`) y las demás se guardaron. Grabado en `hydromate-01`.
- App 14/12: quitar torre de la cuenta, mensajes en lenguaje sencillo y datos técnicos solo en modo
  desarrollador (7 toques en la versión).
- Con la estación sellada el botón BOOT no es accesible: falta que la torre abra el alta sola si no
  encuentra su Wi-Fi.
- Respaldos (D84): programar el cron en la VPS y una copia fuera de ella.

**Pendiente — banco, sin piezas impresas:**
- Válvulas con liga y servo (`PRUEBA_VALVULAS_LIGA.md`); confirmar si los MG90S son de giro
  continuo (el firmware lo asume). Faltan 2 válvulas por imprimir.
- Bomba por el MOSFET desde GPIO25, corriente medida y fusible elegido (`PRUEBA_BOMBA_FUSIBLE.md`).
- Sin asignar todavía: arneses Superseal crimpados a su medida, XL4015 a 5 V, barrenos del
  depósito y prueba de fugas del flotador, desconexión larga y control remoto en físico.

**Pendiente — al llegar las impresiones:** pegado, tomas con junta y silicón (~24 h de curado),
empalme de luces en el anillo, montaje y pruebas de sellado (2 h sumergido), fugas y temperatura
interna con carga (1–2 h). Guía: `ARMADO_3D.md`.

---

Consolidación documental: 27/10/2026. Últimas evidencias físicas: 21/10/2026.
La consolidación no repitió ensayos de hardware ni consultó la VPS.

## Implementación y evidencia

- Flujo ESP32 → MQTT TLS8884 → Mosquitto/bridge → Laravel/PostgreSQL → Android
  HTTPS9443 observado. Identidad `hydromate-01`.
- Ensayo de 14 adquisiciones4201–4214:14 STORED, cero publicaciones fallidas
  después de conectar; rechazo previo de autenticación documentado. Tiempo
  SAMPLE→STORED258–577ms, media409ms; no incluye Android.
- Integración posterior4601–4604: TDS770.32–771.05ppm y23.50°C reales;
  coincidencia con GET público y cambios de luz/nivel. No acredita calibración.
- Android Inicio/Historial muestran lecturas y fecha. Última captura de historial
  del incremento:4718, TDS768.76ppm/23.50°C. Capturas del reporte también conservan
  otras secuencias/horas; no deben mezclarse como una única medición.
- Fuentes: `evidence/public-flow-esp32-android-2026-10-21.json` y
  `evidence/tds-events-2026-10-21.json`, PNG y anexos del Taller5.

## Incremento vigente

TDS A1 con mediana de 9 conversiones y compensación DS18B20. Si temperatura es
inválida, referencia 25°C etiquetada; temperatura sigue null/invalid. EC permanece
null/unavailable. Cambios significativos envían eventos; respaldo 30 s, adquisición
500ms, flotador150ms y mínimo750ms entre muestras, según sensor_config.h.
Un pendiente NVS conserva identidad/contenido hasta ACK stored.

Refrescar: POST público acotado → UUID30s en caché → bridge → commands/measure →
ESP32 → telemetría v3 correlacionada → persistencia. Vistas visibles consultan2s.
Ensayo local aislado verificado; despliegue y solicitud física confirmados.

## Pruebas registradas el 21/10

PHP 29 pruebas/194 comprobaciones; Python 10/10 en entorno configurado, pruebas C++
de conversión/mediana/eventos. Android debug/release y lint pasaron; JVM 33,
31 ejecutadas y 2 opt-in omitidas. Pipeline local MQTT TLS→bridge→PostgreSQL→GET,
10 mensajes y casos inválido/duplicado/conflicto comprobados con fixtures.
Son resultados fechados; elegir y ejecutar nuevamente lo pertinente al modificar
código. SETUP distingue dependencias, opt-in y efectos de cada prueba.

## Arquitectura seleccionada e implementación incompleta

D65 (28/10): el firmware gobierna la **bomba de recirculación** con decisión local.
- Pines (D77): GPIO25 activo en alto directo al módulo MOSFET, con pull-down de 10 kΩ;
  alarma en GPIO23. No hay NOR: el corte por nivel es del firmware, con watchdog en la
  tarea de seguridad.
- Comportamiento: arranca 5 s después de confirmar agua, se apaga de inmediato con
  nivel bajo y una tarea de seguridad es la dueña de los pines.
- Comprobado: compila y la lógica pasa la prueba C++ en PC.
- Prueba física: **pendiente**. Lo del 28/10 fue solo la bomba conectada directo a
  24 V; el módulo MOSFET y el control desde GPIO25 no estaban conectados (D77). La
  corriente de arranque tampoco se midió.

D80 (11/11): **dosificación A/B/pH Up/pH Down implementada en firmware**, probada en PC
(`dosing_control_test.cpp`, `calibration_test.cpp`) y compilada para ESP32 (core 3.3.12).
- Una válvula a la vez, pulso con tope de 5 s, interbloqueos por nivel, bomba, reloj,
  sensores, calibración vigente y límite diario; diario NVS de dosis en curso, A→B
  encadenado, fallas enclavadas con alarma. Detalle en DECISIONS D80.
- Calibración pH (2 puntos) y TDS (1 punto) por serie con fecha y vigencia
  (`docs/CALIBRACION.md`). Sin calibración vigente no hay dosificación automática.
- Telemetría v3 con objeto opcional `actuators`; Laravel lo valida y guarda (PHP 30/208).
  Desplegar primero el backend (migración `actuators`) y después el firmware nuevo:
  sin la columna la API responde 500 y el bridge reintenta sin perder la muestra.
- Prueba física: **pendiente**, procedimiento en `docs/PRUEBA_DOSIFICACION.md`. El cierre
  sin energía del SG90 sigue sin comprobar (`HYDROMATE_SERVO_HOLD 1` hasta entonces).

D81 (11/11): **historial durante desconexión**. Cola LittleFS de 2048 muestras con CRC,
prioridad de eventos sobre periódicas, respaldo cada 5 min sin conexión y aviso
`queue_dropped:N` de cualquier pérdida. La API ordena por hora de adquisición.
Probado en PC (simulación de 24 h) y PHP 31/217; compila para ESP32 (87 % flash).
Corte prolongado físico: **pendiente**, `docs/PRUEBA_DESCONEXION.md`.

D82 (11/11): **autenticación y autorización por torre (H-12)**. Login con token Sanctum,
torres con dueño/operador/lector, 404 para torres ajenas, credencial separada del bridge,
cuentas solo por artisan. Android con Ajustes › Cuenta. PHP 40/287, Android JVM 42 (4
opt-in omitidas), lint y release; bridge 7/7. **No desplegado**: requiere el paso a paso
de PRODUCTION.md (token del bridge, migración, cuenta y torre).

D83 (11/11): **control remoto funcional de ida y vuelta (H-13)**. hm-control-1 con pausa
y reanudación de bomba, dosificación automática y pulso de prueba; API con rol
operator/owner, una orden en curso, vencimiento a 30 s y estados `unconfirmed`/`expired`;
bridge con publicación y retorno de respuestas; ESP32 aplica en la tarea de seguridad con
sus interbloqueos; pantalla Control de Android funcional. PHP 46/338, Android JVM 46 (4
opt-in), bridge 9/9, C++ y compilación ESP32 (88 %). Demostración física: **pendiente**,
`docs/PRUEBA_CONTROL_REMOTO.md`.

D84 (11/11): **respaldo y restauración comprobados** de PostgreSQL y de la bandeja del
bridge (`deployment/backup.sh`, `restore.sh`): checksums, conteo de filas comparado,
retención 14. Simulacro de pérdida total de volúmenes en proyecto aislado: todo volvió
(`docs/evidence/backup-restore-2026-11-11/`). Pendiente en la VPS: programar cron, copia
fuera del servidor y un simulacro con datos reales.

D85 (11/11): **prueba de la bomba y fusible (H-10) preparada, sin medir**. Errata de la
P7 del 28/10 (no validó la salida: bomba directo a 24 V), comandos de banco `PUMP
PAUSE/RESUME/STATUS`, `scripts/fuse_check.py` (I²t de arranque, reglas continua/arranque/
protección/falla; 4 pruebas) y `docs/PRUEBA_BOMBA_FUSIBLE.md`. Las corrientes, tiempos y
el fusible elegido dependen de mediciones en banco.

No están completos avisos/FCM, BLE,
perfiles ni control remoto de luces o de recetas (las luces ya siguen un horario local en el firmware, 28/11). D61 conserva Arduino-ESP32 modular;
no obliga a migrar a ESP-IDF. Control hm-control-1 es diseño; measure ya existe.

## Entregas y presupuesto

- `Documentos PDC/T5_PDC_1288703.docx` y PDF:17 páginas, presupuesto corregido.
- `Documentos PDC/T8_PDC_1288703.docx` y PDF:15 páginas; decisiones y 16 mínimos.
- `T6_PDC_1288703_act` es referencia de requisitos actualizada; los anteriores
  y el informe ampliado de 41 páginas son antecedentes, no versiones vigentes.
- Fuentes/anexos T5: `Documentos PDC/T5_anexos/entrega-2026-10-21/` desde la raíz.
- Compras anteriores $2,055.94 + electrónica pagada $1,168 + segundo TDS $270 =
  $3,493.94 MXN. Máximo $6,000; disponible $2,506.06. Desglose electrónico $1,174.23:
  diferencia $6.23 sin motivo identificado. VPS prestada $0.
- Entrega final del proyecto: 2/12/2026. Cronograma es planificación, no ejecución.

## Git y siguiente acción

Rama de trabajo: `talleres-5-8-documentacion`. Verificar el estado real con Git;
un push no implica despliegue en vivo.


## Validación de esta consolidación — 27/10/2026

Se actualizaron contexto, arquitectura, guías de arranque/Git y referencias de
API/integración.
Pruebas ejecutadas: Python bridge 5/5 y validación de puertos públicos 2/2,
sin contactar la VPS. 34 enlaces locales comprobados sin destinos ausentes y diff sin errores; no se repiten pruebas
PHP/Android, flasheo ni hardware porque no cambia código o configuración.
Los Word/PDF académicos permanecen sin modificaciones. No commit/push/merge.


## Rediseño Android Jardín líquido — 27/10/2026

D63 implementado en `mobile/` (solo UI): vidrio esmerilado sobre el fondo botánico,
barra flotante y nuevas pantallas. Build debug/release, lint y JVM (33; 4 opt-in
omitidas) correctos. Instalado por USB y revisado con 26 capturas nativas sin
recortes ni objetivos <48 dp tras cuatro correcciones; commit local sin push.
Pendientes en [AERO_ACCEPTANCE](AERO_ACCEPTANCE.md).

## Historial e Inicio comprensibles — 27/10/2026

Análisis en [UX_ANALYSIS](UX_ANALYSIS.md). Gráfica de línea con huecos, inspección
táctil, resumen y tabla en Historial; minigráficas, cambios y guía en Inicio.
Build debug/release y lint correctos; JVM 39 (35 ejecutadas, 4 opt-in omitidas).
Revisado en teléfono: 26 capturas sin recortes tras seis correcciones;
arrastre, diálogos y TalkBack sin verificar (AERO_ACCEPTANCE).

## Entrega inicial de software integrado — 28/10/2026

Documento nuevo `Documentos PDC/Software_integrado_PDC_1288703.docx` y PDF;
fuentes en `Documentos PDC/T10_anexos/`, resumen en SOFTWARE_INTEGRATION.md.
Completa diagramas de módulos/modelo/bosquejo, diccionario de veinte columnas,
pseudocódigo de tres procesos y plan de siete pruebas, sin modificar T5/T8.
Pruebas repetidas el 27/10: ESP32 compilado (82% flash/15% RAM), PHPUnit 29/194,
Python 10/10, Android 39 (35 ejecutadas/4 omitidas), lint y debug/release correctos;
aislamiento Compose validado con fixtures. Sin flasheo, nueva adquisición ni VPS.
Actuación sigue abierta o condicionada a autorización docente de esta etapa.
Ver límites físicos/manuales en el informe. Sin commit, push, merge ni despliegue.
Documento final de 12 páginas revisado visualmente completo; 9 enlaces locales
comprobados y formatos de URL/fecha verificados.

Prueba del 28/10: tras reiniciar el ESP32, siguió
funcionando sin conexión y al recuperarla llegaron las mediciones más recientes
sin duplicarse. Word/PDF y plan P4/P6 se actualizan como comprobados; no se
acredita reinicio del bridge.
La evidencia real anterior de Android conserva su fecha. Registro en
`Documentos PDC/T10_anexos/entrega-2026-10-28/confirmacion-pruebas-2026-10-28.json`.

## Diseño 3D paramétrico — 28/10/2026

Modelado en CadQuery (`cad/`, entorno local `cad/.venv`), resumen en
`docs/DESIGN_3D.md`: estación "Hoja" (fuente 197×130×40 y electrónica en una
sola caja de dos cámaras) con tomas Superseal integradas, módulos de sensor
en cartuchos enchufables bajo la estación (pH, TDS y temperatura del agua), un
collar por sonda, LIGHT-01, placas de riel y probetas.
Verificado: sólidos válidos, todas las piezas caben en la K1C, STL/STEP/PNG
generados por `build.py`. No verificado: impresión, ajuste, estanqueidad,
temperatura de la fuente. Placas pH/TDS y fuente medidas a mano
(aprox.), igual que sondas y cables; resto de vendedor. Depósito 580×480, cuerpo 330
(aprox.); plano de barrenos y ubicación de módulos generado; estación en la pared frontal. Flotador de nivel horizontal
montado directo en la pared frontal. Luces: 3 de las 4 barras conectadas directo, sin las placas del clip (28/11). DOSE-01 no modelado (decisión pendiente).
