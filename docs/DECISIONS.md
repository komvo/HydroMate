# Decisiones

Fecha de consolidación: 2026-09-30. Las decisiones históricas no se borran:
añadir reemplazo explícito cuando cambien.

| ID | Fecha / fuente | Decisión y razón | Estado |
|---|---|---|---|
| D01 | 30/09; T6 23/09 | ESP32 + MQTT/TLS + Mosquitto + Laravel + PostgreSQL + Android REST. Separar control local y servicios remotos. | Confirmada, arquitectura objetivo |
| D02 | 30/09 | Completar PoC Wokwi→MQTT→Python→Laravel→BD→frontend antes de funciones avanzadas. Reduce alcance del incremento. | Reemplazada por D13 |
| D03 | 30/09 | Broker público, bridge Python, MicroPython, Blade y posible deep sleep son recursos de PoC. No describirlos como producto final. | Ruta anterior; Wokwi/Blade reemplazados por D13 |
| D04 | 30/09; T6 | Seguridad crítica en ESP32, independiente de Internet; orden remota rechazable. | Confirmada |
| D05 | 22/09, planeación; 30/09 | Dosificación como canales A/B/Up/Down; mecanismo pendiente (incluye gravedad/servo/pinch). Evita acoplar negocio a una bomba concreta. | Confirmada abstracción; pendiente mecanismo |
| D06 | Código auditado 30/09 | Conservar measurements y UNIQUE(device_id, sequence); corregir incrementalmente. No reemplazar esquema existente. | Confirmada para PoC; reinicio de secuencia pendiente |
| D07 | Plan interno 22/09 | Basic UNO debía completarse antes de depender de Smart. | Reemplazada solo como prioridad de esta sesión por D02; conservar línea Basic física |
| D08 | T4 16/09; T6 23/09 | Referencia antigua $6,000 reemplazada por techo documental $5,000 de T6. No equivale a saldo ni autoriza compras. | Vigente documental; gasto real pendiente de conciliar |
| D09 | Fuentes del 22/09 | $1,472.25 vs $1,872.74 y estados de bomba/LECA incompatibles; no fusionarlos como hechos. | Pendiente conciliación |
| D10 | 30/09 | Seis documentos compactos en docs/ son el contexto principal; los originales solo se consultan para dudas puntuales. | Confirmada |
| D11 | Auditoría 30/09 | No recrear PostgreSQL ni afirmar pruebas hasta comprobar acceso, versión, volumen y datos. | Confirmada |
| D12 | 30/09 | No instalar Laravel Boost; basta la documentación propia del proyecto. | Confirmada |

No se decidieron hardware final de dosificación, VPS, credenciales, estrategia
final de MQTT, versión/lenguaje de app existente ni compras nuevas.

## Actualización del paso 1 — 2026-09-30
- D13 — Confirmada: PostgreSQL → API → Android mínimo → ESP32 físico.
  Reemplaza D02 y la prioridad Wokwi/Blade de D03. Sensores físicos próximos;
  usar datos sintéticos para avanzar backend/app sin depender de ellos.
- D14 — Implementada: deduplicación atómica por UNIQUE existente y traducción de
  su excepción a 409; filtro opcional device_id, orden created_at/id descendente.
  GET sin filtro conserva consulta general por compatibilidad; app debe filtrarlo.
- D15 — Implementada: query limit inválido devuelve 422 (antes se truncaba a 1–100).
  reason es lista de hasta 10 cadenas de 64 caracteres; enteros limitados a bigint.
- D16 — Temporal: PHP portátil 8.4.26 en .local/php, descargado de windows.php.net
  con SHA-256 comprobado. Resuelve acceso bloqueado a Herd sin instalar globalmente.
- D17 — Confirmada: pruebas automatizadas solo SQLite en memoria con guardia
  explícita; smoke HTTP usa PostgreSQL y conserva registros sintéticos identificados.
  No se aplicó la migración Sanctum pendiente porque autenticación está diferida.

## Paso 2 — contrato de datos, 2026-09-30
- D18 — Seleccionada: contrato v1 documentado sobre el esquema existente; números
  canónicos, unidades explícitas y fixtures sintéticos. No se amplió el esquema.
- D19 — Seleccionada para firmware: sequence persistente por torre, reservas de
  rangos antes de emitir, huecos permitidos; reintento con mismo contenido/clave.
  Implementación y pruebas de recuperación de firmware aún pendientes.
- D20 — Vigente en v1: datos completos obligatorios; sensor ausente produce 422.
  Telemetría parcial, calidad, nivel discreto y magnitud real de luz requieren
  evolución explícita antes de integrar sensores; no sustituir por ceros.
- D21 — Comprobada: PostgreSQL monta volumen Docker local anónimo en
  /var/lib/postgresql/data. Conservar/reutilizar ese volumen al recrear contenedor;
  no asumir que un contenedor nuevo lo adjunta automáticamente. No se reinició.

## Android mínimo — 2026-09-30
- D22 — Implementada: proyecto nuevo mobile/ Kotlin, tras no encontrar HydroMate
  en raíz ni AndroidStudioProjects. No se modificaron proyectos académicos existentes.
- D23 — Implementada: vistas Android nativas y cliente HttpURLConnection, sin
  dependencias de UI/red adicionales para esta pantalla; lógica HTTP separada.
- D24 — Temporal: APK debug con HTTP para API local y USB/adb reverse; release
  no permite cleartext. Target 35, min 26, compile 37; no listo para tienda.
- D25 — Implementada: mostrar recepción y etiqueta test-, consultar historial por
  torre; no presentar sensores como conectados ni datos sintéticos como físicos.
- D26 — Pendiente: prueba en teléfono (sin ADB conectado). Compilación y pruebas
  JVM/HTTP correctas no sustituyen esa comprobación.

## Android UX/UI — 2026-10-03
- D27 — Evolución visual/funcional: navegación Inicio, Historial,
  Cultivo, Control, Más; preparar futuras funciones sin implementarlas ni cambiar API.
- D28 — Implementada: conservar vistas nativas y cliente común; pantallas/componentes
  separados, temas del sistema y gráfica Canvas sobre las 20 recepciones existentes.
  Sin Compose ni nuevas dependencias de producción.
- D29 — Implementada: separar consulta al servidor de comunicación de torre. No inferir
  salud, rangos agronómicos, identidad registrada ni actuadores desde telemetría.
  Antigüedad visual optativa, configurable y desactivada inicialmente.
- D30 — Implementada: consulta inicial y gesto/icono, protección contra simultaneidad,
  cancelación/invalidez al salir de Activity; errores amigables con detalles en Más.
  Validación visual y de gestos/lifecycle en teléfono sigue pendiente (D26).

## Android Aero — 2026-10-03
- D31 — Reemplazada visualmente y en navegación por D36: según el documento de diseño, Aero Día es dirección vigente; reemplaza tema
  automático como inicial de D28 y cinco destinos de D27. Inicio/Historial/
  Cultivo/Ajustes; Equipo secundario. Se conserva opción sistema reversible.
- D32 — Recursos reemplazados por D37; implementada en 0.3: materiales y torre originales en Canvas/drawables;
  Fluent Emoji 3D MIT offline, catálogo/hashes/licencia incluidos. Sin nuevas
  dependencias, fotografías externas ni fuentes redistribuidas.
- D33 — Implementada: demo determinista solo debug, opt-in y marca fija. Sin
  fallback de error, escrituras ni órdenes. Ausencia de sensor sigue rechazando
  la respuesta completa v1. Se añaden límites/estados/secuencia en validación.
- D34 — Implementada: nombres/umbrales por servidor y torre, formularios
  conservados e invalidación por generación/identidad al cambiar fuente o torre.
  No es propiedad/autenticación de torres ni caché de mediciones.
- D35 — Referencia visual, no hardware confirmado: tres niveles/seis sitios en
  el esquema pedido. Fuente física del 24/09 no localizada; D05 continúa vigente.
  La aceptación visual real sigue pendiente; ver AERO_ACCEPTANCE.md y evidencia.

## Android Aero Eco — 2026-10-04
- D36 — A partir de dos guías de diseño (Aero Cristal y Eco 90s): nueva dirección principal,
  cristal con espesor/reflejo, planta natural y portal ecológico luminoso.
  Restablece cinco destinos: Inicio, Historial, Cultivo, Control, Más.
  Reemplaza el acabado y navegación D31; conserva Día inicial y opción sistema.
- D37 — Implementada en 0.4; la parte de iconos queda reemplazada por D39:
  emblema generado con herramienta de imagen y editado, iconos nativos propios;
  reemplazan PNG Fluent de D32 y esquema visual de D35, sin decidir hardware.
  Procedencia y hashes en recursos.json; aviso MIT histórico conservado.
- D38 — Implementada solo debug: revisión visual nativa con configuración local
  de ancho/fuente, sin red/persistencia/órdenes y con marca fija. No sustituye
  MainActivity ni acredita gestos, TalkBack o conectividad física.
  D26 pasa de instalación pendiente a instalación comprobada y QA parcial.

- D39 — Elevar todos los gráficos al nivel del emblema. Implementada
  en 0.5: diez iconos originales prerenderizados de cristal, alfa real y 256 px,
  generados por separado con referencia común; reemplazan iconos Canvas de D37.
  Emblema conservado y reutilizado en launcher adaptativo; biseles, burbujas y
  puntos de Historial refinados con Canvas. Sin motor 3D, dependencias ni cambios
  funcionales. Procedencia y hashes en recursos.json.

- D40 — Propuesta intermedia retirada y reemplazada por D41: el detalle y color fotográficos se
  confunden al reducirlos. Reemplaza el uso indiscriminado de PNG pequeños de D39
  por dos escalas ópticas: hasta 54 dp, símbolos Canvas claros con luz amplia y
  colores controlados; ilustraciones grandes conservan cristal/hojas detallados.
  Barra 36 dp, instrumentos 38 dp. Sin cambios de datos o estados.

- D41 — Ajuste final: solo ajustar los cuatro iconos de navegación
  distintos de Cultivo. Restaurar Cultivo y todos los gráficos de las pantallas.
  Implementada: cuatro variantes PNG con volumen cristalino y menos ruido
  interno; 36 dp. Cultivo original 34 dp. Se elimina la sustitución automática
  por glifos nativos de D40. La simplificación debe conservar riqueza material.

- D42 — 04/10: cambiar recarga, distinguir pH/TDS y orientar el fondo a
  plantas con verde oscuro y cristal verde claro. Implementada en 0.6: fondo
  botánico local con velo de contraste, paneles verde claro translúcidos, textos
  externos claros; recarga con una flecha circular, TDS con vaso/minerales y pH
  mantiene matraz. Reemplaza la paleta celeste principal de D36, conserva Aero/Eco
  y las cuatro variantes de navegación D41. No cambia lógica, datos o hardware.

- D43 — Corrección: fondo demasiado oscuro. Vigente en 0.6: jardín
  mucho más claro con velo menta luminoso, texto oscuro y paneles realmente
  translúcidos (base alfa 110/255, placa 68/255). De noche base 180, placa 130.
  Reemplaza el oscurecimiento diurno de D42; conserva hojas, pH/TDS diferenciados,
  recarga y variantes de navegación. No cambia datos ni lógica.

## Energía, telemetría y procesos — 2026-10-04

- D44 — Confirmado: ESP32 alimentado por fuente de corriente, lector
  de sensores y controlador de bombas. El ahorro debe mantener seguridad local
  D04, identidad por torre y abstracción A/B/Up/Down D05. No cambia hardware comprado.
- D45 — Dirección documentada solicitada, pendiente de implementación/pruebas:
  controlador disponible sin reinicios cada 5 s; modem-sleep, esperas no bloqueantes
  y frecuencia dinámica por etapas. Deep sleep queda excluido de operación normal;
  sustituye su posible traslado desde la PoC histórica D03. Sueño ligero automático
  solo tras validar despertar, pines y reacción; inicialmente bloqueado con actuación,
  dosificación, mezcla o fallo. No se afirma mínimo energético sin comparar medidas.
- D46 — Propuesta de banco, no cadencia física aprobada: medir cada 5 s, transmitir
  cada 300 s estable, 30 s en prueba temporal y avisar por eventos; seguridad tiene
  su propio plazo. v1 D18/D20 sigue vigente: calidad parcial, eventos, unidades
  reales, lotes/hora de captura y confirmación de aplicación requieren evolución
  compatible antes de usarlos. No añadir datos de relleno ni simular entrega.
- D47 — Plan de optimización, no cambios implementados: ENERGY_OPTIMIZATION.md
  prioriza 14 mejoras y ensayos de aceptación. Conservar deduplicación D19 y medir
  antes de índices, retención o ahorro de hardware. Render + Aiven es candidato
  de prueba; sin proveedor contratado ni solución MQTT completa seleccionada.
  No exponer API sin acceso autorizado ni eliminar datos para encajar en una cuota.

## Preparación del taller 5 y repositorio — 2026-10-07

- D48 — PoC con temperatura, pH, iluminación y flotador físicos, TDS
  simulado identificado por variable. Reemplaza la propuesta inicial de solo
  temperatura para el taller; no modifica todavía v1. Lux/nivel discreto deben
  representarse sin porcentajes inventados y TDS simulado no autoriza dosificación.
- D49 — Se acepta OVHcloud VPS-1 compartido con un proyecto similar para
  preparar alojamiento de la PoC. Separar código, datos, credenciales y permisos;
  verificar recursos con ambos proyectos. No afirma contratación/despliegue ni
  selecciona infraestructura definitiva; reemplaza Render+Aiven como candidato
  preferido para este taller, conservando D47 como antecedente.
- D50 — Repositorio GitHub en `komvo` para documentos, pruebas
  y código, antes del taller. Propuesta privada reemplazada por autorización
  explícita posterior de visibilidad pública; documentos originales incluidos,
  secretos/dependencias/cachés/compilaciones excluidos. Autoriza crear y subir la
  versión inicial; sincronización futura requiere commits/push y no implica
  acceso de escritura del compañero.
- D51 — Requisito docente: carpeta de talleres en GitHub (desde 28/10 es `Documentos PDC/`),
  preferentemente PDF; reportes técnicos desde T5 con código, capturas,
  errores/resultados, diagramas y archivos utilizados. Conservar fuentes y
  originales; generar reporte final con evidencia observada, sin completar
  resultados pendientes por simulación o inventar aprobación de entregables.
- D52 — Retirar las tres carpetas y los 18 archivos de
  Documentos PDC señalados en capturas. Reemplaza la inclusión exhaustiva de D50:
  conservar originales locales mediante exclusión de Git, publicar solo las
  fuentes de talleres seleccionadas y sketch tsts; no reescribir historial.

## D53 — Incremento local Taller 5 (2026-10-07)

Se implementa primero el flujo local completo y se
documenta procedimiento reproducible. Telemetría v2 conserva lux reales y nivel
booleano, agrega origen por variable y mantiene v1 compatible. TDS simulado fijo
650 ppm, explícito desde firmware hasta Android; no se usa para dosificación.
Bridge Python/Paho con bandeja SQLite privada y ACK después de persistencia.
Firmware de banco separado del sketch histórico, sin actuadores, NVS para
reserva de secuencia y un pendiente. MQTT sin TLS solamente en banco doméstico
autorizado; VPS requiere TLS/HTTPS, API protegida y separación del compañero.
Se autorizó perfil doméstico privado/regla 1884 local; configuración previa
Mosquitto 1883 y PostgreSQL conservada. Pruebas físicas/nube según STATUS.

## D55 — Producción aislada y despliegue externo desde main (2026-10-14)

La tarea se limita a preparar repositorio, sin acceso SSH ni
solicitar credenciales. Sustituye la propuesta previa de acceso interactivo: ejecutor
existente despliega main con lectura Git; se entrega hook de operación Docker
propia, no workflow con secretos SSH. chitiito-* (incluidas redes/volúmenes/config)
intocable. Proyecto Docker hydromate, API inicialmente 8081 loopback, PostgreSQL
interno y MQTT TLS opcional8884 (1884 únicamente interno). No80/443/8883, host
network ni volúmenes compartidos. .env real solo VPS, configuración por entorno;
migraciones explícitas después del arranque. Entorno local permanece separado.
Sin autenticación completa nueva, Android en VPS ni firmware/actuadores nuevos.
Endpoint HTTPS protegido independiente y certificados deben provisionarlos fuera
de esta tarea; no alterar proxy de chitiito. Detalles en PRODUCTION.md.


## D56 — Publicación aislada y reconciliación de alcance (2026-10-14)

HTTPS8443/MQTT TLS8884 en hostname
hydromate-kevin.duckdns.org, Docker rootless deploy-hydromate, sin SSH ni secretos.
Certificados privados /etc/hydromate/{https,mqtt}; guard de cuenta/socket/daemon
con permisos mediante namespace. URL única HYDROMATE_APP_URL para Laravel/Android.
Integración v3 admite sensores null y TDS/EC ausentes, sin simulaciones producción.
Conservar main íntegro: contexto mantiene rutas docs, talleres/PDFs/evidencias
originales idénticos. No reorganización ni limpieza de duplicados en esta rama.
Sustituye cualquier traslado a .project propuesto en el commit anterior; alcance
reconciliado antes de merge. Antecedentes de main permanecen sin eliminar.

## D57 — Configuración Mosquitto incorporada en imagen (2026-10-14)

Tras el diagnóstico se sustituyen únicamente bind mounts
individuales conf/ACL por COPY --chown1883:1883/--chmod640 durante build de imagen
basada eclipse-mosquitto:2.0.22. Dockerfile termina USER1883:1883. Secretos siguen
externos/read-only y mqtt_data conserva su nombre/persistencia. Sustituye el
empaquetado anterior de configuración montada, sin cambiar arquitectura/tópicos,
TLS8884, listener privado1884, certificados ni contraseñas. Build automatizado
incluye Mosquitto para evitar configuración antigua en imagen cacheada.
Validación local directa/integración TLS; ninguna operación VPS realizada.

## D58 — HTTPS9443 sustituye8443 (2026-10-14)

Se confirma 8443 ocupado por proyecto ajeno, intocable. Se sustituye el puerto
HTTPS de D56 por9443 en Compose/Nginx/gate/plantilla/validadores y documentación.
URL única HYDROMATE_APP_URL=https://hydromate-kevin.duckdns.org:9443; Android
compila ese default y conserva desarrollo independiente. MQTT permanece8884,
listener privado1884, binario propio de Mosquitto1883:1883 y misma persistencia.
No cambios80/443/8443/8883, reglas globales, certificados/secretos ni arquitectura.
Registros históricos8443 se conservan como tales. Validación local no acredita
conectividad VPS. Administrador actualiza solo APP_URL y acceso TCP9443.

## D59 — Base documental de arquitectura integral (2026-10-14)

Se congela la arquitectura principal en un taller académico.
Se consolidan ESP32/control local, Mosquitto MQTT/TLS, consumidor Paho con
bandeja, Laravel/PostgreSQL y Android HTTPS; se preservan v3, identidad
device_id/sequence y tópicos actuales. Base1.0 con14 ADR,12 figuras y trazabilidad:
reports/arquitectura-integral-2026-10-14/. Ratifica decisiones existentes, sin
implementar módulos de control ni migraciones futuras. hm-control-1, nuevas
rutas/tópicos, firmware modular y GPIO de actuación son propuestas etiquetadas.
Cuatro canales A/B/Up/Down conservan mecanismo físico pendiente; límites,
calibraciones, cierre sin energía y tiempos deben validarse antes de habilitarlos.
No reemplaza evidencia histórica ni acredita recepción ESP32→VPS o despliegue
completo. Cambios posteriores mediante ADR sucesor y revisión de contratos.

## D60 — TDS real, eventos y adquisición solicitada (2026-10-21)

Se confirma reemplazo TDS analógico conectado a ADS1115 A1 y DS18B20 GPIO4.
Se reemplaza la deshabilitación previa: mediana de9 conversiones, transferencia
del módulo y compensación con temperatura medida. Si falta temperatura, referencia
25°C identificada en Android; nunca inventar temperatura ni EC. Sin calibración
acreditada. El ESP32 detecta cambios con umbrales configurables, antirrebote y
respaldo30s; conserva el pendiente original hasta ACK de persistencia.

Refrescar debe adquirir y no limitarse a consultar la BD. POST público limitado
para torre conocida, cuerpo vacío y12/min; UUID de30s en caché file existente,
sin migración. El bridge consulta solo por red interna y publica comando measure
QoS1 no retenido; ESP32 valida UUID/caducidad y responde por telemetría v3. Se
confirma únicamente tras guardar una adquisición correlacionada. Sin actuadores,
auth completa ni microservicio nuevo. Android consulta automáticamente cada2s
solo en vistas visibles. Requiere desplegar API/bridge/ACL/Nginx y actualizar
firmware/app; pruebas locales no equivalen a aceptación física pública.

## D61 — T8 acotado y decisiones de continuidad (2026-10-21)

Se concentra el diseño de D59 en los mínimos del taller;
la versión corregida a mano se conserva y la revisión queda en Documentos
PDC/T8_PDC_1288703.docx y PDF. Sustituye para esta entrega el informe
ampliado de D59; el original permanece como antecedente, sin borrar su historial.
Se ratifican ESP32/MQTT TLS/bridge/Laravel/PostgreSQL/Android HTTPS, pines reales
A0 pH/A1 TDS y despliegue rootless9443/8884. Sanctum, FCM y BLE se expresan como
decisiones de diseño para usuarios, avisos y alta Wi-Fi, no como implementación.
Se elige conservar Arduino-ESP32 y modularizar con tareas FreeRTOS donde proceda,
en lugar de la preferencia de migrar a ESP-IDF del informe ampliado: reutiliza el
firmware probado y el core ya admite tareas. Fuentes oficiales citadas en el T8.
Control hm-control-1 conserva su envoltorio separado de telemetría v3; ningún
contrato ejecutable ni componente cambia en esta revisión documental.


## D62 — Documentación vigente (2026-10-27)

Se consolida la documentación en STATUS → PROJECT_CONTEXT → ARCHITECTURE; SETUP y
REPOSITORY describen el estado actual. Se distinguen evidencia observada, diseño
seleccionado y pruebas pendientes. No cambia arquitectura, contrato ni implementación.
Push, merge y despliegue son pasos distintos.


## D63 — Rediseño visual Android «Jardín líquido» (2026-10-27)

Rediseño total que conserva Frutiger Aero y lo ecológico
pero deja el aspecto de web de los 90, tomando como referencia los materiales de
cristal de Apple (Liquid Glass). Reemplaza la dirección visual D43;
mantiene emblema, iconos PNG, fondo botánico y variantes D41.
Vidrio nativo con muestreo de una copia desenfocada del fondo local, barra flotante
en cápsula y listas agrupadas. Sin dependencias, datos, contrato ni lógica nuevos.
Revisado en teléfono el 27/10; detalle en AERO_DESIGN y AERO_ACCEPTANCE.

## D64 — Historial e Inicio orientados a comprensión (2026-10-27)

Análisis UX/UI y mejoras para entender el sistema y el
historial (UX_ANALYSIS.md). Reemplaza los puntos aislados de D43/D63 por línea con
área, eje Y dinámico, promedio, inspección táctil y **cortes visibles** cuando un
intervalo supera 3× la mediana. Así no se dibuja continuidad sobre recepciones faltantes.
Inicio añade minigráficas, cambio frente a la lectura anterior en color neutro (sin
rangos no se califica), precisión por métrica, estado relativo y guía «Entender
HydroMate». Tabla de recepciones con detalle por fila. Sin cambios de API/contrato;
selector de periodos y rangos por cultivo quedan como recomendaciones.

## D65 — Primera salida física: bomba de recirculación local (2026-10-28)

Para la entrega de software integrado se implementa en
`embedded/` la salida tal como se armó en la práctica Proteus. Su alcance es solo la
bomba de recirculación (GPIO25, activo en bajo, NOR 74HCT02 con el flotador) y la
alarma (GPIO23). *Corregido en D77: la NOR no existe en el hardware real.*
- La decisión es local: la bomba arranca 5 s después de confirmar agua, corre de forma
  continua y se apaga de inmediato con nivel bajo.
- Una tarea FreeRTOS de seguridad, separada de las esperas de red, es la dueña de los pines.
- El interbloqueo físico por nivel no depende del firmware.

Sin orden remota, sin dosificación y sin cambios de contrato ni API. Reemplaza
parcialmente la nota «no hay salidas de actuadores» de STATUS; el aplazamiento docente
de la actuación (T5) queda superado para la bomba. Los valores son de banco, no un
riego definido. Prueba física realizada el 28/10, sin registro gráfico.

## D66 — Ecosistema 3D paramétrico en CadQuery (2026-10-28)

Propuesta pendiente de validación física.
- CAD como código (CadQuery 2.8, venv local) con medidas únicas en `cad/hydromate_cad/params.py`.
- Envolventes superelipse; junta TPU con tornillos M3 en pétalos exteriores desde abajo;
  tapas sin barrenos impresas boca abajo.
- ~~Fuente dentro de CTRL-01 en cámara inferior ventilada~~ reemplazado el mismo día:
  la fuente medida (197×130×40) no cabe acostada en la K1C; va en POWER-01, torre
  vertical ventilada en el mismo riel. Alternativa: caja eléctrica comercial.
- Montaje: placas planas en la pared exterior (el borde de la tapa no se usa: rompería el
  sello). ~~POWER-01 fuera de la caja, en muro y luego sobre la base "Raíz"~~
  reemplazado el 30/10: fuente y electrónica se integran en la estación "Hoja" (dos
  cámaras, 24 V internos), colgada del depósito; un solo cable externo de potencia.
- Puertos con prensaestopas PG9 (comprados) + pigtail al conector automotriz de 14 vías;
  pH por pasacables TPU partido por su BNC.
- Montaje universal por riel cola de milano. ~~AQUA: una cápsula con las tres placas y un
  cable de 7–8 hilos~~ reemplazado el 30/10 por el modelo de venta modular: un módulo
  independiente por sensor con conector macho Superseal 1.5; la estación tiene tomas
  hembra integradas (selladas con funda TPU) y un collar por sonda en la tapa. Desde el
  30/10, pH, TDS y temperatura del agua son cartuchos con su placa que se enchufan
  directo bajo la estación (sin cable intermedio); nivel, luz y temperatura exterior
  llegan por cable a las tomas del costado izquierdo.
- Dosificación: frascos comprados + bastidor impreso; se recomienda peristáltica sobre
  gravedad/pinch. No decidido.

## D67 — Dosificación por gravedad con válvula pinch (2026-11-02)

Reemplaza la recomendación de bomba peristáltica de D66: el usuario confirma que
DOSE-01 funciona por **gravedad con la válvula pinch de Thingiverse 5367793**
(servo SG90, disco Ø30, base 40×45.5). Cierra D05 en cuanto al mecanismo:

- Cuatro canales (nutriente A, nutriente B, pH arriba, pH abajo), cada uno con
  frasco HDPE/PP comprado de 250 mL invertido, manguera de silicona y su válvula.
- El módulo va sobre la tapa del depósito: los frascos quedan por encima de la
  salida y la manguera baja directo por la tapa, sin pasar por encima del borde.
- La toma DOSIS (4 vías) lleva 24 V, GND, SDA y SCL. El módulo regula 5 V para los
  servos y los mueve con un controlador PWM por I²C (p. ej. PCA9685); la estación
  no necesita cambios.
- Pendientes que siguen de D66: resorte o leva que deje la válvula cerrada sin
  energía (un SG90 sin alimentación no sostiene la posición), calibración de la
  dosis por nivel de frasco y licencia del modelo (CC BY-NC, solo uso no comercial:
  para vender el módulo hay que pedir permiso al autor o rediseñar la válvula).

## D68 — Dosificador impreso y alineado con Proteus (2026-11-02)

Ajusta D67 para respetar el circuito ya armado en Proteus (T9, hoja 2) sin agregar
componentes:

- Cada canal A/B/Up/Down es un MOSFET IRLZ44N de la estación, con la compuerta NOR
  de nivel, que enciende una carga de 12 V (XL4015 #2). El servo SG90 de la válvula
  de Thingiverse no encaja (pide PWM). El actuador debe ser una carga de 12 V que
  quede cerrada sin energía: válvula solenoide NC o pinch con solenoide y resorte.
  Pendiente de elegir; el CAD reserva su volumen.
- Cableado: la toma DOSIS (4 vías) y la toma LUZ (3 vías; Proteus no tiene canal de
  luz) llevan 12 V común y el regreso de cada canal a una caja de empalme en el
  módulo, sin electrónica.
- Frascos impresos en PETG (decisión del usuario, sin compras nuevas): de pie, con
  embudo y espiga integrada para la manguera de silicona; tapa que solo se apoya,
  con ventila. Hermeticidad por perfil de impresión, con prueba de 24 h con agua;
  si fuga, recubrir el interior con parafina.

## D69 — Válvulas pinch con SG90 ya construidas y PWM directo (2026-11-02)

Reemplaza el punto del actuador de D68. Las cuatro válvulas pinch de Thingiverse
5367793 ya están impresas con su SG90, así que se usan tal cual:

- Cada servo recibe su PWM directo de un GPIO del ESP32: A = 13, B = 26, pH Up = 18,
  pH Down = 19. Se usa el 26 en lugar del 14 del T8, porque el 14 da pulsos al arrancar.
  Los servos no pasan por los MOSFET; los módulos MOSFET quedan para la bomba y lo que
  siga.
- Alimentación de los servos: XL4015 #2 ajustado a 5–6 V (no a 12 V), separado del
  XL4015 #1 de la lógica para que sus picos no reinicien al ESP32. GND común.
- Tomas: DOSIS (4 vías) = 5 V, GND, señal A, señal B; LUZ (3 vías) = GND, señal Up,
  señal Down. La caja de empalme del módulo las reparte a los cuatro servos.
- Montaje: dos paneles verticales en la base del dosificador con los barrenos de los
  dos tornillos de la válvula; la manguera baja derecho por su canal, como en el
  proyecto original. Del modelo descargado no se copia geometría (CC BY-NC); sus STL
  no se versionan.
- Normalmente cerrada por firmware: al arrancar se manda "cerrado" antes que nada;
  tras cada movimiento se puede dejar de mandar pulsos para que el servo no se caliente.
  Falta comprobar en banco que la manguera apretada no regrese al servo sin
  alimentación; si lo hace, agregar un tope o resorte impreso.
- Proteus no cambia: la dosificación ahí sigue como carga conmutada por MOSFET; se
  documenta como diferencia entre simulación y circuito real.

## D70 — Un solo cable Ethernet a la dosificación, sin caja de empalme (2026-11-02)

Ajusta D69. De la estación al módulo de dosificación va **un solo cable Ethernet**
(8 hilos de 24 AWG, código T568B); cerca de la estación se divide en dos colas con
los machos de DOSIS y LUZ, y en el módulo se abre bajo un termoencogible en los
cuatro cables de servo. Se elimina la caja de empalme; la base trae una grapa
para el cable con cincho.

| Hilo | Función | Toma y pin | Dentro de la estación |
|---|---|---|---|
| naranja/blanco | señal A | DOSIS 3 | GPIO13 |
| verde/blanco | señal B | DOSIS 4 | GPIO26 |
| café/blanco | señal pH Up | LUZ 2 | GPIO18 |
| café | señal pH Down | LUZ 3 | GPIO19 |
| azul + azul/blanco | +5 V servos | DOSIS 2 | salida del XL4015 #2 (5–6 V) |
| naranja + verde | GND | DOSIS 1 | bus de tierra |

LUZ 1 queda libre. 5 V y GND van en par para repartir la corriente; con una
válvula moviéndose a la vez (firmware) el par lleva como máximo ≈0.7 A. Fuente
única de esta tabla: `cad/hydromate_cad/cableado.py`; diagrama en
`docs/cimatank/render/cableado_dosificacion.svg`.

## D71 — Segundo XL4015 para los servos (2026-11-02)

Los dos XL4015 comprados se separan: el #1 a 5 V solo para la lógica (ESP32,
sensores, ADS1115) y el #2 a 5–6 V solo para los servos de dosificación, para que
los picos de arranque de los servos no reinicien al ESP32 ni metan ruido en las
lecturas de pH y TDS. El #2 va en una cuna nueva sobre el tabique, horizontal,
arriba del ESP32 (x = 0, z = 186), el único espacio libre de la cámara electrónica;
queda detrás del arco de la hoja, así que se ajusta y se cablea antes de montarlo.
Su entrada de 24 V sale del mismo paso del tabique que el #1.

## D72 — Torre modelada y anillo de luces con toma LUCES propia (2026-11-02)

- **Torre** (`torre.py`, medidas aprox. del usuario): tubo PVC blanco de 6" que
  sobresale 1.20 m de la tapa; 9 cortes de ~4" con la ceja doblada hacia afuera;
  filas de 3 netpots de 3" a 30, 60 y 90 cm, cada fila girada 90° respecto a la de
  abajo; netpots inclinados 45°. Arriba quedan 80 mm libres para la tapa de la torre
  (por diseñar).
- **Luces**: la lámpara comprada (4 barras de 27 cm, brazos flexibles de 38 cm, USB
  5 V con controlador de temporizador y 3 modos). Se quita el clip y los 4 brazos
  entran en los casquillos de un anillo partido (`luces.py`) que abraza el tubo con
  un tornillo M3 y queda arriba de la última fila. Cada brazo lo aprieta un
  prisionero M3 en inserto. Los cables bajan a una ranura en la cara interior del
  anillo (la cierra el tubo) y se unen en la caja de empalme en un solo cable, que
  baja por fuera del tubo a 150° (único hueco entre netpots) hasta la estación.
  Prenden todas a la vez.
- **Conexión**: 4.ª toma del costado derecho, LUCES (Superseal 2 vías, z = 126 mm):
  1 = +5 V, 2 = negativo conmutado. La toma LUZ sigue con pH Up/Down (D70). Para
  la toma nueva el peine lateral tiene 4 ranuras y sus postes pasan a 13 y 143 mm.
- **Eléctrico**: el +5 V sale del XL4015 #2 ajustado a 5.0 V (los SG90 trabajan bien
  a 5 V; antes 5–6 V en D71) y lo conmuta un canal libre de los MOSFET dobles
  (lado bajo) con GPIO33, que no da pulsos al arrancar.
- **Por confirmar**: diámetro del brazo flexible donde entraba al clip
  (`luces.GOOSE_D`, supuesto 9 mm); corriente del adaptador de la lámpara (etiqueta);
  y si el controlador de la lámpara **prende solo al regresar la energía**. Si arranca
  apagado, el ESP32 no puede prenderla cortando los 5 V y habrá que decidir otra
  forma. El firmware aún no controla las luces.

## D73 — El ESP32 prende la lámpara "presionando" su botón (2026-11-02) — reemplazada el 28/11

Ya no aplica: ver "Luces sin la tarjeta del clip (28/11)" al final.

Ajusta D72. La lámpara **arranca apagada** al recibir energía, así que cortar los
5 V no basta. Su control viene en el clip: una placa driver ("LED Y40", con U1 y dos
transistores para los canales rojo y azul) y una placa de 4 botones (S1 encendido,
S2–S4 modo, temporizador y brillo, con LEDs D1–D6). Sin comprar nada:

- Las dos placas pasan a la **caja de control del anillo** (`luces.ring`, con tapa
  `luces.lid` y 2 tornillos M3). Los brazos siguen llegando a la placa driver como
  en el clip.
- La toma LUCES pasa a **3 vías**: 1 = +5 V (XL4015 #2 a 5.0 V), 2 = negativo de la
  lámpara, conmutado por un canal MOSFET con **GPIO33**, 3 = línea de S1, que otro
  canal MOSFET con **GPIO32** lleva a tierra para "presionar". Un pin del ESP32 no se
  conecta directo: la línea del botón puede estar a 5 V.
- Prender: GPIO33 alto (da energía), esperar ~0.5 s, pulso de ~150 ms en GPIO32.
  Apagar: GPIO33 bajo. Como al cortar la energía la lámpara siempre vuelve a
  arrancar apagada, el ESP32 siempre sabe su estado.
- Antes de soldar: con el multímetro en continuidad, ver cuál pata de S1 va a IN−
  (tierra). El cable va a la **otra** pata.
- Por probar: en qué modo y brillo prende tras el pulso (si no queda en rojo+azul al
  100 %, el firmware puede dar pulsos extra a S2 o S4 con más canales MOSFET; quedan
  2 libres). Medir las dos placas (`luces.DRIVER`, `luces.BUTTONS`, estimadas de las
  fotos) y el brazo flexible (`luces.GOOSE_D`). Hace falta un par Superseal de 3 vías
  más entre los comprados. El firmware aún no lo implementa.

## D74 — Mapa completo de conexiones (2026-11-02)

`cableado.PORT_PINS` es la fuente única de qué terminal de cada toma va a qué
lugar dentro de la estación (tomas de 3 vías: GND, +5 V, señal). pH en ADS1115 A0 y
el orden de LUX (GND, +5 V, SDA, SCL) son supuestos; lo demás sale de D60, D65, D70
y D73. Renders: `conexiones_sistema` (cada cable exterior del color de su toma),
`conexiones_derecha`, `conexiones_izquierda` y `estacion_cableado` (por dentro).

Hallazgo: el bus de 2 conectores tipo WAGO de 5 entradas no alcanza. Solo las
tomas piden 7 tierras y 5 cables de +5 V, más las tierras y +5 V de las placas
(XL4015, ESP32, ADS1115, MOSFET). Sin comprar nada: unir con soldadura y
termoencogible las tierras de cada grupo de tomas (piso, costado izquierdo,
costado derecho) en un solo cable antes del WAGO, y lo mismo con los +5 V.

## D75 — Tapa con silueta del logo y símbolo grabado en el cuerpo (2026-11-02)

La abertura y la tapa de la estación siguen la gota-hoja del logo en lugar del
arco de tramos rectos: base squircle (`P.N_SHAPE`), lo más ancho en z = 92, punta
en (5, 197), curvada a la derecha. Cada curva llega a la punta con su propio
ángulo (62° y 52°). La pendiente mínima es 49°, así el cuerpo sigue imprimiéndose
de pie sin soportes. Todas las placas quedan dentro de la abertura igual que antes
(el XL4015 #2 sigue detrás de la punta). El MOSFET de abajo queda a 1 mm del borde.

Se probó un tallo que bajaba por el zócalo y se descartó. Los tornillos se recolocan sobre
el contorno desplazado: 2 abajo, 2 a los lados y la punta. Los de los lados van a
z = 78, entre las tomas de 62 y 94: su poste queda a la profundidad de las hembras
y en lo más ancho de la hoja (z = 92) chocaba con DOSIS. Las etiquetas pH,
TDS y T AG se acercan al centro porque la base es redonda.

El logo va grabado con profundidad: la gota se hunde y la nervadura queda a ras,
en relieve. En la tapa va a 2 mm (antes 0.8), con un refuerzo de 2.5 mm detrás en
la cavidad, así el fondo queda de 3 mm. La tapa se imprime boca abajo: el fondo de
cada mitad es un puente de ≤32 mm (verde 32, azul 23) sin soportes. En el cuerpo
va a 1.5 mm en la pared de 3: 34 mm en el costado izquierdo y 50 mm arriba. El
fondo se puede pintar verde y azul.
Sin colisiones entre tapa y cuerpo; el build completo pasa.

Corrección del cuerpo: la cámara electrónica tenía esquinas internas de r 2 en toda
su altura y rompía la esquina exterior redondeada (r 14). Arriba y abajo de las tomas
laterales quedaba una ranura vertical en las dos esquinas del frente. Ahora la
cámara usa r 11 (paralela a la exterior) y solo a la altura de las tomas conserva
r 2, donde la franja plana cubre la esquina. El STL del cuerpo sale cerrado. El de
la tapa tiene una costura de 3 mm en el labio interior (10 bordes abiertos) que los
slicers reparan solos.

## D76 — Revisión de todos los STL y correcciones (2026-11-03)

Se revisaron las 42 piezas: bordes abiertos y aristas no-manifold de la malla, y
paredes de menos de 0.8 mm con rayos hacia adentro. Se corrigió:

- Cartuchos y cápsula (`enclosure.body`): la cavidad recta terminaba 0.01 mm arriba
  del loft del borde y dejaba un anillo de 0.01 mm con bordes abiertos. Los conos de
  los pétalos quedaban con filo de 0.2 mm por el barreno de la cabeza M3: ahora
  empiezan con 0.8 mm alrededor. La ranura de la junta se metió 0.45 mm para dejar
  1.3 mm de pared afuera (antes 0.85); la junta se movió igual.
- Frasco (`dosis.bottle`): el embudo terminaba en un cuadrado 0.01 más chico que el
  hueco y dejaba un anillo de 0.005 mm. Ahora termina en un rectángulo redondeado
  metido en la pared.
- Anillo de luces: el paso del cable de cada brazo salía 0.5 mm por la cara exterior.
  Ahora es de r 2.5 y está 1.5 mm hacia adentro.
- Estación: el techo de las cámaras tenía aristas vivas bajo el redondeo exterior de
  10 y la pared quedaba de 0.1 mm. Ahora el techo de la fuente lleva r 4 y el de la
  electrónica r 7.
- Collares: el rebaje de la brida de la arandela dejaba 0.2 mm de pared arriba. La
  parte superior de la funda ahora es más gruesa.
- Se borraron de `cad/out` los STL viejos `dose_box`, `dose_box_lid` y `dose_post`.

Queda la costura de 3 mm en el labio interior de `station_cover` (10 bordes
abiertos): sale de arcos diminutos que crea `offset2D`. Un contorno alternativo
dejaba la computadora sin responder, así que se dejó como está; los slicers la
reparan al importar. La cápsula `light_pod_*` ya no se usa (D72, D73). Tabla de
piezas: `docs/PIEZAS.md`.

## D77 — Bomba sin NOR: activo en alto y watchdog (2026-11-05)

Corrige D65. La NOR 74HCT02 solo existió en la simulación Proteus (T9); nunca se acordó ni
se tiene en el hardware real. La «prueba física» del 28/10 fue la bomba conectada directo a
24 V: el módulo MOSFET y el control desde GPIO25 no se conectaron. Con el firmware de D65
conectado directo al módulo, la bomba habría funcionado invertida (prendida sin agua y al
arrancar).

- GPIO25 pasa a **activo en alto**, directo a la entrada del módulo D4184 (MOS1 A), con
  pull-down de 10 kΩ a GND y sin pull-up. El pin queda en alta impedancia al arrancar o
  reiniciar, así que la bomba queda apagada sin depender del firmware.
- El corte por nivel bajo lo hace solo la tarea `safety` (cada 20 ms, misma lógica de D65).
  Se vigila con el watchdog de tareas (3 s, con pánico): si se cuelga, el ESP32 se reinicia.
  El peor caso es que la bomba trabaje en seco unos segundos.
- Prueba física pendiente: primero con una carga de prueba y después con la bomba, midiendo
  la corriente de arranque.
- Los documentos de la entrega T10 (28/10) describen la NOR y no se modifican; esta
  decisión los corrige.
- Dosificación (por implementar): las válvulas pinch SG90 solo quedan cerradas mientras el
  servo las sostiene. Antes de automatizarla, probar que la manguera no regrese el servo sin
  energía y agregar una liga o resorte que cierre la válvula. En firmware: cerrar todo al
  arrancar, una válvula a la vez con tiempo máximo, marca «dosis en curso» en NVS (si sigue al
  arrancar: alarma y dosificación bloqueada, sin repetir) y, opcional, detección de apagón en
  el riel de 24 V (divisor a GPIO34 y capacitor de 3300–4700 µF / 35 V) para cerrar la válvula
  abierta con la energía restante.

## D78 — Tuercas M3 cautivas en lugar de insertos térmicos (2026-11-09)

No se consiguieron insertos térmicos M3 ni tornillos M3 × 12/14 ni prisioneros M3 en
Tijuana. Con lo comprado (M3 × 16, tuercas hexagonales M3, M4 × 16 hexagonales, pijas
#4 × 1/2" cabeza plana) se cambia la tornillería del CAD:

- Cada barreno de inserto es ahora un paso M3 con hueco o ranura para tuerca
  (`common.nut_trap`), con 3 mm de PETG (`NUT_BACK`) del lado donde jala el tornillo.
  Todo usa M3 × 16 sin cortar: tapa de la estación (la cabeza se hunde a 6.5 mm,
  `COVER_SEAT`; tuerca atrás del poste, por dentro), peines (realce de 5 mm en cada
  tornillo), base de la fuente, pétalos de cartuchos, repisa de dosificación y anillo
  de luces. Holgura de la tuerca en `NUT_CLR`, se ajusta con `coupon_fit`.
- Prisioneros de los brazos de la lámpara: M4 × 16 hexagonal que rosca directo en un
  piloto de 3.5 mm, con realce de 5 mm en el casquillo (~8.7 mm de rosca); la cabeza
  queda afuera y sirve de perilla.
- Válvulas pinch: pija #4 × 1/2" desde atrás del panel (avellanado en caja de 3 mm)
  que rosca en el barreno de 2.2 de la válvula. Al revés (por la válvula) solo
  entraba 2.7 mm al panel.

## D79 — Resultados de la primera probeta (2026-11-10)

- Riel cola de milano y tuerca M3 cautiva: bien. Las ranuras de 5.6, 5.8 y 6.0 entre
  caras recibieron la tuerca; se fija `NUT_CLR` = 0.2 (5.7).
- PG9: el barreno de 15.5 es correcto, pero la pared de 14 mm de la probeta no dejaba
  llegar la tuerca de adentro (rosca de 16 mm, tuerca de 10 mm). La pared en el barreno
  queda en `PG9_WALL` = 5 mm: la base de la fuente se hace de 5 y en los cartuchos se
  rebaja por dentro un asiento de 23 mm para la tuerca (botón de 27 mm).
- Válvula pinch: el SG90 no entraba en el soporte `Top.stl` de Thingiverse 5367793
  (hueco 11.7 × 22.4). `hydromate_cad/valvula.py` hace una copia local con cada tramo
  del hueco 0.35 mm más grande por lado, con su misma forma; el STL no se versiona (CC BY-NC).
- Tomas Superseal (`coupon_dock`): el ancho del hueco está bien, pero faltaban 1.1 mm de
  alto y la lengüeta en T quedaba floja en los tres tamaños . Con el croquis corregido del riel (canal 10 × 3, 4 entre labios,
  cordón de 4 × 0.5 en la cara) la lengüeta se rehace con 0.15 por lado y muesca para
  el cordón; el hueco sube a 14.1 + holgura (faltaba 1.1 mm frente al riel) y redondea
  3 mm las cuatro esquinas para que la carcasa asiente sola.
- `coupon_dock` (18/11, croquis del usuario): se quita la lengüeta en T. El hueco cierra
  hasta la cara de la carcasa (solo el cuerpo, 14.1 − 4 = 10.1 + holgura) y los dos rieles
  en L pasan por dos muescas de su medida (de la punta del labio, y = 2, a la cara de afuera
  de la pared, y = 6; 4 de hondo), con 1 mm de rebaje al centro entre ellas. Esquinas a
  4 mm (antes 3). Igual en 2, 3 y 4 vías. La pared del riel (1 mm) es estimada.
  La placa pasa de 80 × 50 a marcos de 4 mm alrededor de cada hueco en escalera
  (59 × 35, ~¼ del plástico); sin números, los anchos distinguen cada toma.
- Nueva `coupon_fit`: PG9 con asiento, pilotos M4 (3.3 / 3.5 / 3.7), paso M4 4.5 y la
  tuerca M3 final.


## D80 — Dosificación A/B/pH Up/pH Down en firmware con interbloqueos (2026-11-11)

Atiende la observación B27 (canales sin implementar). Implementado y probado en PC;
**la prueba física sigue pendiente** (`docs/PRUEBA_DOSIFICACION.md`).

- Lógica en `embedded/HydroMateTelemetry/dosing_control.h`, sin llamadas Arduino, con
  `scripts/tests/dosing_control_test.cpp`. La tarea `safety` (20 ms, watchdog) es dueña
  de los cuatro servos, igual que de la bomba: las esperas de Wi-Fi/TLS no retrasan el
  cierre de una válvula.
- Servos SG90 por PWM directo (D69): A = 13, B = 26, pH Up = 18, pH Down = 19, 50 Hz.
  Al arrancar se mandan los cuatro a «cerrado» uno por uno, antes de crear la tarea.
- Una sola válvula abierta a la vez. Pulso fijo por canal (nutriente 1.5 s, pH 0.5 s),
  tope duro de 5 s para cualquier apertura, 400 ms de recorrido del servo.
- Interbloqueos para iniciar (en este orden): falla enclavada, nivel bajo, bomba sin
  correr al menos 60 s, reloj sin NTP, automático apagado, pH/TDS inválidos (TDS exige
  DS18B20 válido), lectura con más de 5 s, pH o TDS sin calibración vigente, límite diario.
- Durante la dosis: si se pierde el agua o la bomba se detiene, la válvula se cierra de
  inmediato (pulso abortado, sí cuenta para el límite diario).
- Orden: primero nutrientes (A, 60 s de recirculación, luego B), después pH. B pendiente
  se guarda en NVS y se completa antes que cualquier otra cosa, aun tras reinicio.
  TDS alto no se corrige (requiere agua; queda para aviso).
- 10 min de mezcla tras cada dosis. pH Up y pH Down se excluyen 1 h entre sí.
  Límites diarios por día UTC: 8 pulsos A/B, 6 pulsos pH por canal, guardados en NVS.
- Diario NVS (`hmdosing`): «dosis en curso» se escribe **antes** de abrir y se borra al
  cerrar. Si existe al arrancar: falla `INTERRUPTED_AT_BOOT`, alarma y dosificación
  bloqueada hasta `DOSE RESET` por serie, después de revisar el módulo.
- Fallas enclavadas: `INTERRUPTED_AT_BOOT`, `STORAGE` (NVS no escribe: nunca abre),
  `NO_RESPONSE_PH/TDS` (3 dosis seguidas sin efecto mínimo de 0.05 pH / 10 ppm: frasco
  vacío, válvula trabada) y `WRONG_DIRECTION` (el valor se movió al revés: frascos o
  mangueras cruzados, sonda dañada). Todas encienden la alarma GPIO23.
- Automático apagado por defecto (`DOSE AUTO ON` en NVS) y bloqueado sin calibración.
  `DOSE TEST <canal> <ms>` permite pulsos manuales de banco con los mismos interbloqueos
  físicos y límites, para medir el caudal de cada válvula.
- Calibración (`calibration.h`, `docs/CALIBRACION.md`): pH de dos puntos y TDS de un punto
  por comandos serie, guardada en NVS con fecha. Vigencia: pH 14 días, TDS 30 días.
  La recta pH anterior (-5.579/14.066) solo se usa para telemetría, etiquetada `default`.
- Telemetría v3 agrega el objeto opcional `actuators` (bomba, alarma, fase, canal, bloqueo,
  falla, pulsos del día y estado de calibración). Laravel lo valida con vocabulario
  cerrado y lo guarda en la columna JSON `actuators`.
- Valores de banco, no receta agronómica: objetivos pH 6.0 ± 0.3 y TDS 700 ± 100 ppm en
  `sensor_config.h`. Los pulsos se ajustan con el caudal medido.
- Sin control remoto: la dosificación no recibe órdenes por MQTT. Eso queda para después
  de la autenticación por usuario y torre (H-12/H-13).

## D81 — Cola de telemetría durante desconexiones (2026-11-11)

Atiende la observación de que solo se conservaba una medición pendiente.

- Antes: un objeto pendiente en NVS; no se tomaban muestras nuevas hasta su ACK.
- Ahora: toda muestra se escribe en `/queue.bin` (LittleFS, partición `spiffs` de
  1.375 MB) como registro binario de 128 B con CRC32: 2048 registros, 256 KB. Un archivo
  por muestra no cabe: LittleFS ocupa un bloque de 4 KB por archivo (≈350 muestras).
- El JSON se reconstruye del registro en cada envío, así los reintentos son idénticos.
- Política (tabla en TELEMETRY_CONTRACT): eventos y solicitudes se conservan; el
  respaldo periódico baja a 5 min con cola y es lo primero que se descarta; las pérdidas
  se informan con `queue_dropped:N` y el conteo se arrastra si se descarta el registro
  que lo llevaba.
- Envío en orden de secuencia, una a la vez con ACK de aplicación; la solicitada desde
  la app va primero. Tras `stored`, la siguiente sale sin esperar los 5 s.
- Laravel ordena por `COALESCE(captured_at, created_at)` (en PostgreSQL convierte
  `created_at` como UTC) para que el reenvío no aparezca como lectura actual.
- Probado en PC: codificación/CRC, registro roto, orden, prioridad de desalojo y una
  simulación de 24 h sin red (300 muestras, 64 lugares: se conservan los 13 eventos y
  todo descarte queda contado). PHP: reenvío tras 3 h no cambia `latest` ni `status`.
- Pendiente: prueba física de corte prolongado (`docs/PRUEBA_DESCONEXION.md`) y
  ordenamiento probado contra PostgreSQL real (las pruebas usan SQLite).

## D82 — Usuarios, torres con rol y credencial del bridge (2026-11-11)

Atiende H-12 y la observación de autenticación: antes cualquiera con la URL leía
telemetría y pedía lecturas.

- Sanctum con tokens personales (habilidad `app`, 30 días); sin sesión de navegador.
- Tablas `devices` (device_id de telemetría) y `device_user` con rol `owner`, `operator`
  o `viewer`. Gates `device.view` y `device.operate`; sin acceso → 404 para no revelar
  torres ajenas.
- Sin registro público: cuentas, torres y roles por comandos artisan del administrador.
  Cambiar contraseña revoca todas las sesiones.
- El bridge deja de depender solo de la red: `X-HydroMate-Bridge-Token` en ingestión y
  rutas internas; producción sin secreto responde 503 (falla cerrada). La verificación
  tras un 409 pasa a `/api/internal/measurements`.
- Login limitado a 5 intentos/min por correo+IP; mismo 401 para correo o contraseña.
- Android: Ajustes › Cuenta, token por servidor/entorno en almacenamiento privado,
  lista de torres con rol, 401 cierra la sesión local.
- Base para H-13: el control remoto solo podrá habilitarse para `device.operate`,
  nunca con el esquema público anterior.
- Pendiente: despliegue en la VPS (pasos en PRODUCTION.md), almacenamiento del token con
  Android Keystore si se exige más que el sandbox de la app, y administración de miembros
  desde la app (hoy solo artisan).

## D83 — Control remoto hm-control-1 de ida y vuelta (2026-11-11)

Atiende H-13: la pantalla de control era solo presentación.

- Acciones cerradas: `pump_pause` (10–1800 s), `pump_resume`, `dosing_auto` y `dose_pulse`
  (canal, 100–5000 ms). Se excluyen a propósito «encender bomba» y «borrar falla».
- Flujo: app → `POST /api/devices/{id}/commands` (gate `device.operate`) → tabla
  `device_commands` → bridge publica `commands/control` (QoS 1) y marca `sent` → ESP32
  valida y entrega a la tarea `safety` → responde en `commands/result` con su estado → bridge
  → `result` en la API → la app consulta `GET /api/commands/{id}`.
- El ESP32 conserva la última palabra: la pausa solo apaga; reanudar vuelve a la lógica del
  flotador (con su espera de 5 s); el pulso pasa por los interbloqueos de D80; con otra dosis
  o mezcla en curso se rechaza `BUSY` en lugar de encolarse (también por serie).
- Una orden en curso por torre (API 409 y ESP32 `BUSY`). Vencimiento 30 s; el ESP32 acepta
  hasta 35 s y exige NTP. Ids repetidos se ignoran (8 en RAM).
- `unconfirmed` se distingue de `expired`: la orden pudo aplicarse aunque la respuesta no
  llegara; la app pide revisar el estado reportado antes de repetirla. Una respuesta tardía
  se guarda igual, porque es lo que hizo el equipo.
- `PAUSED` se agrega a los estados de bomba (firmware, validación de `actuators`, app).
- ACL: el dispositivo lee `commands/control` y escribe `commands/result`; el bridge al revés.
- Pruebas: C++ (pausa, prioridad del nivel bajo, resultado de pulso, BUSY), PHP
  (`DeviceCommandTest`: ida y vuelta, roles, vocabulario, una en curso, vencimiento,
  respuesta de otra torre, token del bridge), bridge (vocabulario y origen de respuestas),
  Android (`RemoteControlTest`).
- Pendiente: demostración física (`docs/PRUEBA_CONTROL_REMOTO.md`) y despliegue.

## D84 — Respaldo y restauración de PostgreSQL y del bridge (2026-11-11)

Atiende la observación de que no había un procedimiento comprobado.

- `deployment/backup.sh`: `pg_dump` custom sin dueño ni privilegios (validado con
  `pg_restore --list`), copia en línea de la bandeja SQLite del bridge con
  `integrity_check`, conteos por tabla y por estado, manifiesto con última migración y
  commit, `SHA256SUMS`, escritura en `.partial` y renombre atómico, retención (14).
  Usa el contenedor del bridge si corre o su imagen si existe; nunca construye ni descarga.
- `deployment/restore.sh`: exige `--yes`, verifica checksums, detiene escritores, recrea la
  base con dueño `hydromate`, `pg_restore --role=hydromate --exit-on-error`, compara conteos
  y se detiene si difieren, reemplaza la bandeja de forma atómica y la verifica, arranca,
  migra hacia adelante y corre el healthcheck.
- Ambos exigen Docker rootless como `deploy.sh`; `HYDROMATE_BACKUP_LOCAL_TEST=1` solo
  permite otro daemon con un proyecto distinto de `hydromate` (simulacros).
- Fuera del respaldo: secretos (se guardan aparte), sesiones de Mosquitto, logs y caché.
- Comprobado con `scripts/backup_restore_drill.sh` (pérdida total de volúmenes y restauración;
  respaldo alterado rechazado). La retención se probó aparte con directorios simulados.
- Pendiente: cron y copia fuera de la VPS, y repetir el simulacro allí.

## D85 — Prueba de la bomba y criterio del fusible (2026-11-11)

Atiende «la prueba física de la bomba carece de evidencias» y H-10.

- La P7 del 28/10 se corrige con una errata junto al anexo entregado (el JSON no se edita):
  describía la NOR de Proteus y la daba por comprobada, pero la bomba estaba directo a 24 V.
- Comandos serie de banco `PUMP PAUSE/RESUME/STATUS` (misma vía que la pausa remota D83):
  repiten arranques para capturar corriente sin tocar el flotador y nunca encienden la bomba.
- Criterio del fusible, aplicado por `scripts/fuse_check.py` sobre las mediciones: continua
  ≤ 0.75 × nominal × temperatura; I²t de arranque ≤ 0.22 × I²t de fusión (factor de la hoja
  del fabricante); nominal ≤ elemento más débil de la rama; apertura en falla ≤ 5 s según la
  curva. Por el arranque del motor se espera un fusible retardado (T).
- Procedimiento y tabla de evidencia: `docs/PRUEBA_BOMBA_FUSIBLE.md` (comportamiento con foco
  y con bomba, niveles eléctricos, caída del riel, pico al apagar, temperatura y corrientes).
- Pendiente: todas las mediciones y la elección del fusible concreto.

## Estación en tres piezas pegadas (18/11)

- El cuerpo entero (174 × 91 × 248) no se podía imprimir en la cama de 220. El alto lo fija
  la fuente de pie (197 + bornes abajo + zócalo de las tomas del piso); acostarla haría la
  estación de ~263 de ancho con las tomas laterales, peor para la cama. Se mantiene la forma
  y se corta en tres piezas que se pegan: base (z −24…3, zócalo + piso de la cámara
  electrónica), medio (3…213) y techo (213…224, arriba del tornillo de la punta en z 209).
- Machihembrado en cada corte: lengüeta de 1.2 × 3 centrada en la pared de 3 (pieza de
  abajo) y ranura de 1.6 × 3.4 (pieza de arriba), calculadas de la sección real, así siguen
  paredes, tabique, postes y la almohadilla del riel. Todo se imprime de pie, corte sobre la
  cama, sin soportes; el techo cierra con puentes de 32 y 44 mm.
- El zócalo bajo la cámara electrónica era un bloque macizo: ahora es hueco (piel de 2 abajo,
  paredes de 2 en cada pozo). Cuerpo de ~808 g a ~731 g.
- `params.BED` limita el alto a 220 (la K1C da 250 nominal) para dejar margen.
- Se borraron salidas viejas (`cad/Versiones anteriores`, PNG sueltos en `cad/`, `out/petalo`,
  `out/ph`) y `out/stl`, `out/step`, `out/preview` se regeneran desde cero: ya no hay
  `station_body.stl`, solo las tres piezas (el `station_body.step` entero queda solo para escenas).

## Menos material sin perder sello ni resistencia (21/11)

Objetivo: entregar en 1–2 semanas con una impresora compartida (cama 220 × 220), así que
cada gramo y cada hora cuentan. Estimado antes: ~2.26 kg impresos (3 perímetros, 15 % de
relleno). Cambios, todos sin tornillería nueva (siguen bastando los M3 × 16, M4 × 16 y
pijas #4 ya comprados):
- `params.WALL` 3.0 → 2.4 (6 perímetros de 0.4): la pared sigue sin relleno, por eso sella
  igual con las juntas TPU. Aplica a estación, cartuchos y cápsula de luz. El machihembrado
  de la estación baja a lengüeta de 1.0 (0.5 de PETG a cada lado de la ranura).
- Frascos de dosificación: pared 2.5 → 2.0 (5 perímetros). No tienen presión, solo gravedad.
- `dose_base`: dos ventanas en la placa (entre los paneles y atrás de las mangueras); quedan
  paneles, pasos de manguera, M4 y grapa del cable.
- `dose_shelf`: hueco de 46 × 46 dentro de cada cuna; el faldón del frasco apoya en una ceja
  de ~7 mm y la espiga baja libre.

## Botellas Electrolit en lugar de frascos impresos (21/11)

- Los 4 frascos impresos costaban ~435 g con sus tapas y 12–16 h de impresora. Se cambian
  por botellas Electrolit 625 mL reutilizadas, boca abajo: la tapa lleva un agujero de 5 mm
  hecho con cautín y la manguera de silicona de 6 entra a presión (sin espiga ni pegamento);
  el fondo se corta a 25 mm para rellenar por arriba y que ventile sola.
- `dose_shelf`: asiento de 8 mm que centra cada tapa (la tapa carga el peso sobre la
  repisa) y 4 columnas en las esquinas con espiga. `dose_ring`: aro plano de 2.4 que entra
  en las espigas y abraza el cuerpo de las botellas; se imprime plano, sin voladizos y sin
  tornillos (no sobran M3: los 32 están asignados).
- `dose_bottle_lid` se rehace redonda y delgada (1.2) para el fondo cortado.
- Medidas supuestas, marcadas MEDIR en `dosis.py`: cuerpo Ø68, alto 205, tapa Ø38 y 45 de
  la tapa al cuerpo. Con el paso de 72 entre canales caben botellas de hasta ~71 de Ø.
- Material de DOSE-01 (estimado, 3 perímetros y 15 % de relleno): de ~810 g a ~375 g.

## Tomas de la estación con el hueco de coupon_dock (21/11)

- La estación seguía con el hueco viejo (hembra TE de 9.3 de espesor dentro de una funda
  TPU). Ahora las 10 tomas (3 del piso, 7 de los costados) usan el hueco con muescas de
  `coupon_dock` (`common.dock_hole`, mismas medidas `SS_BIG_*`/`SS_RAIL_*`), centrado en el
  eje de la carcasa, con los rieles hacia arriba en los dos costados.
- Sello: junta TPU plana (`dock_gasket_2/3/4`, 1 mm) bajo el escalón de los 20 mm, en lugar
  de `dock_sleeve_*`; silicón neutro por dentro retiene la carcasa. La boca sobresale
  20 + 1 de junta (`FLOOR_OUT` = 21).
- Viseras y pozos del piso se dimensionan con la boca real (palanca 17.8 de espesor,
  `SS_BIG_FRONT_W` de ancho: REF TE, MEDIR) y no solo con el macho.
- `coupon_dock` usa ahora el espesor real de pared (`P.WALL` = 2.4).
- `conectores.py` revisa choques con la carcasa real (atrás con rieles, boca con palanca).
- Otros recortes del 21/11: almohadilla del riel solo en el tramo del riel (80 mm, antes a
  todo lo alto) con dos topes abajo; tapa de 16 → 12 mm de fondo (conducto de luz 12.5);
  ventanas arriba y abajo de las válvulas en los paneles de `dose_base`.
- Sin soportes (21/11): viseras laterales con la cara de abajo a 45° y 12 mm de alto (con la
  cara plana abajo pedían soporte; a 14 rozaban la boca de 17.8 de la toma de arriba);
  chaflán de 45° bajo la almohadilla del riel, con las ranuras abiertas a través de él;
  en `station_psu_base` los bloques de los tornillos y el botón del PG9 bajan hasta el piso.
- Esquinas del hueco de las tomas a 4 mm (pedido del usuario) contra la carcasa estimada en
  r 3: ~0.27 mm de apriete en cada esquina. Lo decide `coupon_dock`: si no entra, bajar
  `SS_DOCK_R` a `SS_BIG_REAR_R`.
- Cartuchos y cápsula: con `WALL` 2.4 el reborde interior de la junta crecía a ~50° y pedía
  soporte en todo el perímetro; ahora el loft se alarga para quedar a 45° (`enclosure.body`).
  El borde de abajo pasa de redondeo a chaflán. Voladizo medido de ~1600 a ~630 mm² por cuerpo.
- `station_mount` sale en el STL ya en posición de impresión (`build.PRINT_ROT`); el STEP no se gira.

## Brazos de la lámpara con su propia tuerca (25/11)

- Medidas del usuario: rosca de 8.5 mm y ~10 mm de largo; tuerca hexagonal de 10 mm entre
  caras y 4.5–5 de alto (se toma 5); hombro del brazo de 10 mm de Ø y 13 de alto.
- Los casquillos de 24 mm con prisionero M4 que roscaba en el PETG se cambian por bases de
  12.4 mm: asiento de 10.4 × 3 mm donde el hombro solo entra para centrarse y detenerse,
  placa de 3 mm con barreno de 8.9, bolsa de la tuerca (10.3 entre caras, 5.4 de alto) con
  ranura hacia afuera como las tuercas M3, y 1 mm de piso. La rosca de 10 cruza placa y
  tuerca y sobran ~1.6 mm, que bajan a un barreno que llega 2 mm dentro del anillo.
  El brazo se enrosca girándolo y el hombro aprieta la placa contra la tuerca. Los M4 × 16
  quedan de repuesto.
- El escalón bajo el hombro es angosto (~0.55 mm por lado); el asiento de 3 mm le da el
  apoyo lateral.
- Las bases sobresalen del anillo: abajo llevan un cono a 45° (sin soportes); el techo de la
  bolsa es un puente de ~10 mm. Pared exterior junto al paso del cable: 2.5 mm.
- `light_ring`: 206 → 194 g, 46 → 34 mm de alto; el anillo sube 12 mm (Z 1074 → 1086).

## Liga de cierre en la válvula pinch y cama Prueba 2 (25/11)

- Los servos de las válvulas son MG90S que el usuario cree de giro continuo (360°), no SG90.
  Sin topes ni sensor de posición, la referencia la da una liga: con el servo sin pulsos la
  liga lleva el disco (leva excéntrica de ~5.1 mm) a "cerrado"; para abrir se manda un pulso
  fijo y el servo queda en equilibrio contra la liga. Sin energía la válvula cierra igual.
- `valvula.py` hace `Disco_corte_c.stl`: copia local del disco de Thingiverse 5367793 con un
  corte en C (hueco Ø3.2, entrada 1.6) a 60° del punto alto de la leva, fuera del arco donde
  toca el pistón. Una sola muesca; el disco se voltea para tenerla del otro lado. La liga
  jala en diagonal hacia el lado de la manguera, por encima del soporte del servo.
- `dosis.py`: 3 ganchos por válvula en el panel (45°, 55° y 65° desde el lado del pistón, a
  36–38 mm del eje), poste de sección rombo con pestaña en la punta, sin soportes. El eje
  real no está medido (se supone a 5.1 mm del centro del disco, en el borde de la placa).
- Firmware: `HYDROMATE_SERVO_CONTINUOUS 1`: cerrado = sin pulsos, abierto =
  `HYDROMATE_SERVO_OPEN_US_*` por canal; al arrancar no se manda ningún pulso. Banco:
  `embedded/ServoBench`, procedimiento `docs/PRUEBA_VALVULAS_LIGA.md`.
- Pendiente físico: que la liga regrese el MG90S sin energía (si no, este método no sirve) y
  medir el pulso de apertura de cada canal.

## Alta de Wi-Fi por Bluetooth (25/11)

- Implementa D61 con WiFiProv de Espressif: BLE, seguridad 1 (sesión cifrada + código de
  posesión `HYDROMATE_BLE_POP` en secrets.h) y la app ESP BLE Provisioning. Sin código no se
  abre el Bluetooth. Al terminar se libera la memoria del Bluetooth.
- Orden: alta pedida (`WIFI SETUP` o BOOT 3 s) > red dada por BLE > `WIFI_SSID` > alta.
  Nunca se imprime la contraseña. Bomba, dosis y muestras siguen durante el alta.
- Con Bluetooth el firmware pasa de 1.16 a 1.97 MB (compilado 25/11): no cabe en 1.25 MB y
  llenaría el 93 % de `no_ota`. Esquema `huge_app` (3 MB app, ~62 %; 896 KB de LittleFS para la
  cola de 256 KB). Sin OTA, que el firmware no usa. La NVS no se mueve; la cola se reformatea al
  cambiar de esquema. Pruebas: `docs/PRUEBA_WIFI_BLE.md`.
- La app HydroMate no hace el alta todavía.
- `cama_prueba_2.py`: la cama Prueba 1 al día no cabe en una sola (dentro del anillo habría que
  ocupar ~92 % del espacio libre). A = anillo, tapa, 3 collares y coupon_dock (54 mm, ~139 g);
  B = 3 válvulas completas (10.9 mm, ~21 g).

## Luces sin la tarjeta del clip (28/11)

Reemplaza D73. Al instalar la lámpara se arrancó un pad de la tarjeta de botones y la zona de
sus 4 hilos quedó demasiado saturada para repararla. El usuario confirmó que **las barras
tienen sus propias resistencias**, así que se quitan las dos placas del clip:

- En la caja de control del anillo, el común + de las barras va al rojo del cable y sus
  negativos rojo y azul van unidos al negro. Prenden juntas en rojo + azul (morado); el color
  separado no hace falta. La caja conserva la medida pensada para las placas.
- La toma LUCES usa solo 2 de sus 3 vías: 1 = +5 V (XL4015 #2 a 5.0 V), 2 = negativo
  conmutado por MOS1 B con **GPIO33**, activo en alto. La vía 3 queda con tapón ciego y MOS2 A
  queda libre. No subir el XL4015 #2 arriba de 5.0–5.2 V: las resistencias de las barras están
  calculadas para 5 V.
- Quedan **3 barras funcionando**. La cuarta no quedó conectada (su cable se cortó de más) y
  repararla cuesta mucho trabajo; sus hilos van aislados por separado.
- Probado por el usuario con 5 V: las 3 barras prenden parejo. No se ha medido la corriente de
  la lámpara; hace falta para confirmar que el XL4015 #2 aguanta lámpara y servos juntos.
- Firmware (`lights_control.h`, prueba `scripts/tests/lights_control_test.cpp`): fotoperiodo
  de banco de 06:00 a 22:00 hora local (`HYDROMATE_LIGHTS_ON_MIN`/`OFF_MIN`), con UTC−6 fijo
  porque México no tiene horario de verano desde 2022. Sin hora de NTP la lámpara queda
  apagada. Serie: `LIGHT STATUS|ON|OFF|AUTO`; ON y OFF duran hasta `LIGHT AUTO` o un
  reinicio. La controla `loop()`, no la tarea `safety`, porque no es una salida de seguridad.
- Pendiente: estado de las luces en la telemetría y orden remota (requieren cambiar el
  contrato), y probar en la estación que GPIO33 no prenda la lámpara durante el arranque.

## Siguiente cama con la v2 (28/11)

- La cama Prueba 2 (anillo, tapa, collares v2 y `coupon_dock`) salió bien: el hueco de las tomas
  (`common.dock_hole`, esquinas de 4 mm) queda validado. La v2 usa el mismo hueco, así que se
  sigue con la v2 por el ahorro de material (decisión del usuario).
- `v2/dosis.py`: la base lleva los 3 ganchos de la liga por válvula, iguales a los de v1 (25/11).
  La celosía del panel deja macizo el tramo donde salen. Sin islas; `cama_01_PETG` pasa de 143 a 148 g.
- Plan de camas sin otros cambios (`out/v2/camas/CAMAS.md`); la siguiente es `cama_01_PETG`.

## Estación v2: logo, paso del PG9, fuente y chequeo de ensamble (28/11)

Revisión pedida por el usuario al ver en Tinkercad el logo encimado con la persiana y el paso del
PG9 de la base. Se agregó `cad/ensamble_v2.py` (estación armada) y se ampliaron `revisar_v2.py` y
`build_v2.py`; los tres encontraron más de lo que se veía.

- Logo del costado: en z = 134 se encimaba con la persiana de salida (z ≥ 130). Pasa a la pared de
  la cámara de la fuente entre las dos persianas (alto 33, centro y = 10.8, z = 95) con 0.5 de
  refuerzo por dentro (el grabado de 0.6 dejaba la pared de 1.26 en 0.66).
- Paso del PG9 (base): el barreno del tornillo de la base se juntaba con él (ojo de cerradura) y
  quedaban tiras de 0.45 y 0.47 mm arriba y abajo. Ahora el PG9 baja 1 y se corre 2.45 hacia el
  tabique (2.0 de pared al tornillo), el paso es una ranura abierta abajo con techo en gota
  (puente de ~9) y el corte base/medio sube de z = 1.68 a 4 (3.3 de pared sobre el paso). La base
  de la fuente ya sale por abajo con el PG9 y su cable puestos.
- La fuente no entraba: las esquinas de atrás tenían radio de 14 por fuera y 12.7 por dentro y la
  esquina de una caja de 130 × 40 quedaba fuera de la curva (~7000 mm³ de choque). Atrás pasan a 5
  por fuera y 3.74 por dentro (libra 0.57); adelante siguen en 14.
- El refuerzo interior del corte (2 mm) también estaba dentro de la cámara de la fuente: chocaba con
  la fuente (1.5 de holgura) y con la base de la fuente (0.3). Ahí la unión queda a tope, pegada;
  el machihembrado sigue en la cámara electrónica. El refuerzo sube 5.4 sobre el corte (antes 4):
  sobre la ranura de 3.4 quedaba una tapa de 0.6.
- Base de la fuente: el bloque del tornillo salía de su contorno en la esquina; se recorta.
- STL abiertos: la unión de la lengüeta dejaba caras casi coincidentes; la cara de arriba de la base
  tenía 140 agujeros diminutos y el mallador la saltaba (STL sin esa cara; también había grietas en
  la versión anterior). Ahora cada pieza se corta del cuerpo entero con rebanada + prisma de la
  lengüeta, y `build_v2.py` falla si una cara no se malla.
- `revisar_v2.py`: también corta en X y Y (las tiras entre barrenos no se ven por capas) y confirma
  cada tira con su grosor real en 3D (cuerda por la normal), para no marcar cortes tangentes a
  cilindros. Los cortes se cierran aunque la malla tenga uniones en T.
- `ensamble_v2.py`: choques con todo armado, camino de montaje (fuente y su base por abajo, medio,
  techo, tapa, viseras, cartuchos) y reglas de la pared (`estacion.check_layout`). El apriete de
  las esquinas de las tomas (~5 mm³ por toma) se acepta: es el que salió perfecto en `coupon_dock`.
- Unión de las piezas: el refuerzo se mete 0.3 en la pared (su borde, curva aproximada con
  segmentos, quedaba a micras de la pared real: superficie interna doble en las esquinas) y la
  lengüeta pierde todo lo de menos de 1.2 (las puntas junto al tabique medían 0.49).
- Marcas revisadas a mano y aceptadas, cada una con su zona, en `revisar_v2.ACEPTADO`: filos de 45°
  de persianas, ganchos en rombo y postes en gota; filos de cola de milano (probados con las
  probetas); puentes de 10–11 sobre las tomas laterales y los internos de la tapa; filo donde la
  ranura de tuerca cruza los pétalos de las tapas de cartucho. Una marca fuera de su zona sale REV.
- `camas_v2.py` escribe también cada pieza por separado (`cama_XX_piezas/`), en su lugar de la
  cama: Tinkercad no separa un STL junto.
- Resultado: `ensamble_v2.py` TODO OK; `revisar_v2.py` sin marcas nuevas en las piezas por imprimir.
- Opciones para bajar material, medidas y sin aplicar (las decide el usuario): tabique 1.68 → 1.26
  (−16 g), logo de la tapa 2.0 → 1.0 de hondo con refuerzo de 1.5 (−7 g), franjas bajo los paneles
  de `dose_base` de 5 → 3 (−11 g), persianas que salgan 3 y no 4 (−8 g, menos protección de lluvia),
  usar el fondo cortado de cada botella como tapa en lugar de `dose_bottle_lid` (−44 g).

## Dosificación con embudo y botella entera; interior de la estación reacomodado (28/11)

- Botellas (usuario): no se cortan. La tapa lleva un agujero y la botella va boca abajo sobre un
  embudo; para rellenar se saca la botella tapando el agujero, se llena y se vuelve a poner con
  cuidado (lo que escurre cae al embudo; la manguera la cierra la válvula). Medidas: cuerpo 67 × 67,
  170 de alto hasta la tapa, tapa Ø41 (se toma 42) × 23. Sin medir: de la cara de la tapa al cuerpo
  cuadrado (se toman 60).
- Funciona como bebedero: con la válvula cerrada el embudo se llena hasta tapar el agujero y se
  detiene; al abrir entra aire y la botella lo vuelve a llenar. La tapa no debe sellar: apoya en 4
  aletas del cono y el aire entra entre 4 dedos (borde continuo de 8 y dedos hasta 24, más que la
  tapa de 23). Agujero de la tapa recomendado de 6–8 mm: más chico, la tensión superficial puede
  frenar la entrada de aire.
- `dose_funnel` (×4, pieza nueva): cople abajo donde la manguera de 6 entra 12 a presión (barreno
  5.8 con chaflán), cono a 45°; se imprime parado sin soportes y asienta por su cono en un avellanado
  de 45° de la repisa (se saca para lavarlo). El cople termina 3 mm arriba de las válvulas.
- Fuera `dose_bottle_lid` (4 piezas). Con botellas de 67 el paso entre canales baja de 78 a 73:
  base 172 → 162, repisa y aro 10 mm más chicos. El aro sube para abrazar el cuerpo (76 sobre la repisa).
  La repisa ya no va en cama aparte.
- Interior de la estación (`estacion._layout`): el XL4015 #2 quedaba detrás de la punta de la hoja y
  el ADS1115, el bus y los MOSFET tapaban los cables de las tomas LUX, TDS, BOMBA, LUZ y T AG. Se
  reacomodó con una búsqueda en cuadrícula de 1 mm: todo dentro de la hoja, 12 mm libres detrás de
  cada toma, bus junto al paso de 24 V, MOS1 (bomba y luces) junto a BOMBA, XL4015 #2 junto a DOSIS,
  ESP32 parado con el USB arriba y su LED frente al conducto de luz (que se mueve a x = 3). Siguen
  los 3 MOSFET dobles; MOS2 y MOS3 de reserva.
- Topes de abajo de la espalda: llegan a la pared del depósito (6 del riel + 4 de la placa); antes
  quedaban a 4 mm y la estación colgada se inclinaba ~1.3°.
- `ensamble_v2.py` revisa ahora estación (más riel, junta, conducto de luz, tapones, cables de las
  tomas y tarjetas dentro de la hoja), los 3 cartuchos (caja, tapa, junta, tarjeta, macho y sus
  cables, PG9 o pasacables, largo de los tornillos de los pétalos) y la dosificación (válvulas,
  repisa, embudos, aro, botellas y mangueras, en su orden de montaje).
- Segunda vuelta de `ensamble_v2.py` (28/11): el cono del embudo chocaba con la parte de arriba del
  panel de las válvulas (su cara está a 4.5 del eje de la manguera). Ahora el cono empieza arriba del
  panel y abajo de la repisa solo baja el cople, con pared de 3 líneas (radio 4.1); la repisa lleva un
  realce de 4 con el avellanado donde asienta. Aro a 89 sobre la repisa.
- Cartuchos: la placa de pH rozaba las esquinas redondeadas de la boca del reborde (no pasaba derecha).
  El cartucho v2 se ensancha hasta que la placa pase con 0.5 de holgura: pH 46 → 49 de ancho, TDS
  45 → 47. Bajo la estación queda 1 mm entre pH y TDS. pH 1 mm más alto (10.5 entre lo más alto de su
  tarjeta y la salida de cables del macho).
- Recortes de material aprobados por el usuario (28/11) y aplicados: tabique de la estación de 1.68 a
  1.26 (3 líneas; separa cámaras, no da afuera); logo de la tapa de 2.0 a 1.0 de hondo con refuerzo de
  1.5 (el fondo del grabado sigue de 3); franjas bajo los paneles de `dose_base` de 5 a 3 (el panel baja
  a la franja); persianas que salen 3 en vez de 4.
- Sin aro ni columnas (usuario, 28/11): la botella se sostiene solo de su tapa en el embudo. El embudo
  lleva borde continuo hasta 2 mm arriba de la orilla de la tapa (25 sobre su cara) con labio a 45° que
  guía la tapa y recibe lo que escurra al acomodarla; holgura de 0.75 sobre 42 (1.25 con la tapa real
  de 41; por ahí entra el aire). El asiento de la repisa sube a 8 para aguantar la palanca. Con la tapa
  real la botella cabecea hasta ~5.7° antes de apoyarse en el borde. Repisa de 92 → 11 de alto,
  fuera `dose_ring`; volumen de la dosificación −6.5 cm³ y bastante menos tiempo de impresión.
- Logo y nombres (usuario, 28/11): logo en hendidura en las piezas que se ven (tapa de la estación,
  costado izquierdo, techo de 50 con refuerzo por dentro, tapas de cartucho chico, embudos de 12 en la
  pared del borde, base de dosificación de 14 entre las válvulas y repisa de 9). Abajo de 40 mm el logo
  va sin nervadura (sus líneas no se imprimirían). Sin logo: base de la fuente y placa del riel (ocultas),
  TPU y piezas de terceros. Los nombres de las tomas salen de la tapa (quedaban chicos, girados y sobre los
  tornillos): cada visera lleva en relieve el nombre de su toma (7 viseras, una por toma; en el costado
  izquierdo se giran 180° para que se lean) y el frente del zócalo lleva pH, TDS y T AG. Tapas de
  cartucho sin las nervaduras decorativas: nombre y logo chico.
- Cartucho TDS de 48 (no 47): con a = 23.5 OpenCascade deja la tapa corrupta; el ensanche brinca esos
  anchos. Bajo la estación quedan 0.5 mm entre pH y TDS.
- `camas_v2.py` deja una carpeta por cama (`out/v2/camas/cama_XX_…/`) con la cama completa, su imagen
  y cada pieza en su STL; los TPU en su propia cama.
- Mallas (28/11): en Tinkercad los cartuchos se veían con caras faltantes. El sólido de CadQuery era
  válido, pero OpenCascade dejaba uniones en T al exportar (cientos de aristas abiertas en cartuchos,
  viseras y estación). `hydromate_cad/malla.py` suelda vértices, parte los triángulos de las uniones en T
  y tapa huecos chicos; `build_v2.py` lo aplica a cada STL y falla si queda malla abierta. Las 69 STL de
  las camas quedan cerradas y con el mismo volumen.
- Acople cartucho–estación revisado con números: el macho cae centrado bajo su hembra, el pozo deja 2.7
  y 0.7 mm por lado y el macho cubre los 20 de la boca; sobra 1 mm, así que el cartucho cuelga del
  conector 1 mm abajo de la estación (sin choque). Lo no validado es la sujeción del macho en la tapa
  (bolsillo con funda TPU, medidas REF de TE, no el hueco de coupon_dock): probeta `coupon_macho` en
  `out/v2/camas/00_probeta_macho_cartucho/` para imprimir antes de los cartuchos.

## Estación compacta con la fuente afuera (06/12)

- El usuario saca la fuente de 24 V de la estación (va aparte, sin caja impresa) y pide encogerla al
  máximo sin perder función. Se rehízo `cad/hydromate_cad/v2/estacion.py`; la versión con la fuente
  adentro queda en `estacion_fuente_adentro.py` solo para comparar.
- Lo que fija cada medida (medido): **fondo 79.2** no baja, porque los cartuchos miden 98 de largo con
  la toma a 30 de su frente, y su espalda debe librar la pared del depósito (eje de las tomas del piso a
  61.5 de la espalda, como antes). **Ancho 135.5 → 113**: las tomas del piso pasan de cada 49 a
  −44.5 / 0 / +44 con el cartucho de temperatura (39 de ancho) al centro; orden visto de frente pH,
  T AG, TDS. **Alto 228 → 162** (+ zócalo 24): lo fijan las 4 tomas del costado derecho con su visera.
- Tapa: con la silueta de hoja, la punta (≥46° para imprimir de pie) pedía ~215 de alto para que las 8
  tarjetas pasaran por la abertura. El usuario eligió una abertura de rectángulo redondeado (85.5 × 127,
  r 10) con la gota-hoja grabada en la tapa (h 96). 8 tornillos M3 (antes 5), entre tomas, a ≤ 64 uno de
  otro por el contorno; 8 tapones TPU. Los M3 de la base de la fuente quedan libres, así que no hay que
  comprar nada.
- Una sola cámara sellada (paredes de 4 líneas). Las tarjetas van en la pared de atrás y las tomas de
  los costados en la mitad de adelante (eje y = −8), a 12+ mm de las tarjetas. Las 8 tarjetas de antes
  se acomodaron con una búsqueda en cuadrícula, cada una con su cuna dentro de la abertura menos 1 mm.
  MOS2 y MOS3 siguen de reserva.
- Entrada de 24 V (usuario): el PG9 que antes era de la CA, en el costado izquierdo, abajo y atrás
  (y 21, z 20), con anillo interior de 2 (pared total 3.68 ≤ 5) y barreno en gota. El cable de la fuente
  queda fijo, con gaza de goteo.
- El conducto de luz pasa a ser una barra de ~76 que cruza la cámara hasta 2 mm del LED del ESP32
  (el ESP32 está en la espalda, a ~62 de la tapa).
- Impresión: el cuerpo (zócalo + paredes, 164 de alto) cabe de pie en una pieza y el techo (22) va
  aparte, boca abajo, pegado con el mismo machihembrado. El corte está en la orilla de arriba de la
  abertura (z 140): de pie, ese dintel plano era un puente de 65 mm (revisar_v2); boca abajo en el techo
  no lleva puente. Las esquinas de arriba de la abertura son chaflanes de 45° (8) y las de abajo
  redondas (r 10). La ranura de la junta cruza el corte en los chaflanes: ahí el pegado debe quedar
  completo (aceptado en revisar_v2: pared de 0.24 entre las dos ranuras en 1.4 mm²). El zócalo queda
  abierto abajo con nervios (el piso son puentes de ≤ 15). Ya no hay persianas ni base de la fuente.
- Tornillos de la tapa a 7.5 de la abertura (con 6.5 el barreno quedaba a 0.7 de la ranura de la
  junta); los de los lados pegados a la pared (sin tira delgada). Tiras del riel terminan 6 abajo del
  corte, enteras en el cuerpo.
- Resultado medido (sólido de los STL): estación 382.5 → 251.5 cm³ de PETG (cuerpo 153.4, techo 30.7,
  tapa 67.4), −34 %. Camas: de 5 de PETG + 1 de TPU a 4 + 1; PETG estimado por `camas_v2.py`
  587 → 496 g; la cama más alta baja de 213 a 164 mm. `ensamble_v2.py estacion`: TODO OK.

## Dosificación sin base: un soporte por canal con la válvula que ya se imprimió (06/12)

- El usuario quiere quitar la base de dosificación (172 × 192 × 105 de una pieza: tarda mucho, se puede
  despegar y gasta material) y conservar los embudos. Las bombas peristálticas no son opción (compra).
- Se descartaron por compra o por falta de tiempo: regulador de disco de venoclisis girado por servo,
  electroválvulas, llaves de paso médicas, aire a presión en las botellas. Se dibujaron dos opciones sin
  compras: (1) embudo-válvula integrado, en el que el disco del servo aprieta la manguera contra la pared
  del soporte, y (2) el mismo soporte con la válvula pinch de Thingiverse atornillada. El usuario eligió
  la **(2)**: ya tiene 2 válvulas impresas y tiene 10 días para entregar, sin tiempo de probar un
  mecanismo nuevo (la (1) parecía funcionar mejor, pero sin probar).
- `cad/hydromate_cad/v2/dosis_modulo.py`, pieza `v2_dose_holder` (×4, todas iguales). Es un panel de 5
  con la cara de la válvula a 4.5 del eje de la manguera, como en v1. La válvula va de z 8 a 48 sobre
  la tapa, con los mismos 2 barrenos #4 avellanados desde atrás y los mismos 3 ganchos de la liga. Arriba
  lleva un asiento cónico de 45° (pared de 3, 11 de alto) para el `dose_funnel` sin cambios. El pie mide
  68 × 42 × 3, con 2 costillas de atrás y 2 M4. Se imprime de pie sin soportes; `revisar_v2` sale limpio
  (solo las puntas de los ganchos, ya aceptadas antes).
- Acomodo: mangueras en los mismos 4 puntos que la base (cuadro de 78); cada soporte va girado
  0/90/180/270° con la válvula hacia afuera. Conjunto 165 × 165 sin choques entre soportes, válvulas
  (como caja de 40 × 45.5 × 45) y embudos. La tapa de la botella baja de ~126 a 85 mm sobre la tapa del
  depósito.
- Tornillería: 8 M4 (las 4 de la base + las 4 hexagonales de repuesto) y 8 pijas #4 (las mismas).
  Los 4 M3 de la repisa quedan libres. No hay que comprar nada. Faltan 2 válvulas pinch por imprimir
  (el usuario tiene 2; se usan los mismos STL de `out/stl/valvula/`).
- Resultado (sólido de los STL): base 159.8 + repisa 44.2 = 204 cm³ → 4 soportes × 28.6 = 114.4 cm³
  (−44 %). Con los embudos: 250.4 → 160.8 cm³. Las 2 válvulas de más suman ~10 cm³ cada una. La pieza
  más alta de la dosificación baja de 105 a 74 mm. Camas: de 4 de PETG + 1 de TPU a 3 + 1; PETG estimado
  por `camas_v2.py` 496 → 434 g. Los STL anteriores quedan en `out/v2/stl_base_dosis_vieja/`.


## Astillas en las esquinas de arriba del cuerpo (06/12)

- El usuario vio en Tinkercad las esquinas de arriba del cuerpo de la estación llenas de triángulos en
  abanico. Causa: al unir la pared (contorno muestreado en cuerdas de 0.4) con la ceja interior del
  machihembrado (buffer de shapely) quedaban ~120 huequitos triangulares de < 0.1 mm² que se extruían
  como astillas de 4 mm de alto (z 136–140), en las 4 esquinas del cuerpo y del techo.
- `estacion._solid_poly` rellena los huecos de < 1 mm² y simplifica a 0.02 la ceja y la banda del
  machihembrado. Tras regenerar: 0 astillas en las esquinas y 0 degenerados; `revisar_v2` y
  `ensamble_v2.py estacion` (TODO OK) sin cambios en medidas. Camas regeneradas.


## D86 — Cuentas y torres sin administrador (07/12/2026)

Reemplaza el «sin registro público» de D82. Antes, cada persona y cada torre se daban de alta a mano
en la VPS (`hydromate:user`, `hydromate:tower`, `hydromate:grant` y una línea en el `passwd` de
Mosquitto). Ahora:

- **Cuenta:** «Crear cuenta» en la app (`POST /api/auth/register`, 3/min por IP). Empieza sin torres.
- **Identidad de la torre:** `DEVICE_ID` de `secrets.h` o `hydromate-` + 3 bytes de la MAC. Al primer
  arranque genera un secreto (64 hex, solo NVS) y, si `HYDROMATE_BLE_POP` está vacío, un código de 8
  caracteres sin 0/O/1/I/L (NVS; `WIFI CODE` por serie lo muestra, para la etiqueta).
- **Anuncio:** con Wi-Fi, la torre llama `POST /api/devices/announce` con su secreto y
  `sha256("id:código")`. El primer secreto gana (409 a otro); una torre creada antes por el
  administrador toma el secreto en su primer anuncio. La respuesta trae su usuario MQTT propio
  (usuario = `device_id`, contraseña nueva en cada anuncio; el servidor guarda solo el hash `$7$`).
  Se hace a mano por TLS (HTTP/1.0): HTTPClient desborda la IRAM con Bluetooth (+1.2 KB).
- **Mosquitto:** su entrada junta el `passwd` estático (bridge y usuario viejo) con
  `GET /api/internal/mqtt/passwd` (token del bridge) cada 10 s y recarga con SIGHUP si cambió.
  Las torres solo alcanzan sus temas por `pattern ... hydromate/%u/...` en la ACL.
- **Agregar torre (app):** permiso de dispositivos cercanos → busca `PROV_<id>` → código + Wi-Fi →
  sesión de seguridad 1 de ESP (X25519 + AES-CTR, escrita sin dependencias y probada con los vectores
  del RFC 7748) → `prov-config` → espera conexión → `POST /api/devices/claim` con el mismo código
  (10/min por usuario) → la cuenta queda **owner**. Saber el código equivale a tener la torre en la mano.
- Límites: el código impreso es la llave; quien lo tenga puede reclamar la torre (queda como otro
  owner). Los comandos artisan siguen sirviendo para invitar operadores o viewers y para revocar.
- **Primera prueba real (07/12/2026), lo que se corrigió:**
  - Con el Bluetooth encendido la torre tenía **8.7 KB** libres (bloque mayor 2.9 KB) y no
    contestaba nada por GATT; al colgar el teléfono, Bluedroid caía (`assert list_remove`). Un sketch
    mínimo de alta en la misma placa sí respondía. Causa: el índice de la cola (33 KB) fijo en RAM.
    Ahora el índice se crea en el heap al iniciar la cola, y el **arranque de alta** (BOOT 3 s,
    `WIFI SETUP` o torre sin red) solo corre seguridad + Bluetooth: 45 KB libres. Al guardar la red
    la torre se reinicia y arranca normal (cola de 2048, MQTT, anuncio).
  - La app ya no escribe el nombre de la red: tras el código, la torre busca redes (`prov-scan`) y
    se elige de la lista; su radio solo oye 2.4 GHz, así que una red de 5 GHz no aparece. Queda
    «Otra red…» para redes ocultas. La pantalla no gira durante el alta (recrear la actividad
    cerraba los diálogos) y el MTU es opcional (algunos teléfonos no reciben respuesta).
  - El anuncio fallaba (`http=-2`): en el core 3.x `setTimeout()` es en milisegundos (6 = 6 ms) y
    dos sesiones TLS (MQTT + HTTPS) no caben juntas. El anuncio va antes que MQTT y, si falta memoria,
    pausa MQTT un momento. Verificado: anuncio → usuario MQTT propio (~10 s) → lecturas guardadas.

## D87 — Entrega 1.0.0: luces, límites, alertas, push y perfiles de cultivo (17/12/2026)

Cierre del alcance para la entrega final. Todo es aditivo: una migración que solo crea tablas
(`2026_12_17_000001`), rutas nuevas y la API anterior sin cambios.

- **Luces:**
  - `{"action":"light","mode":"on|off|auto"}` por `POST /api/devices/{id}/commands` (owner u operator).
  - El bridge lo acepta en su vocabulario cerrado.
  - La respuesta de la torre guarda `light`, `light_on` y `light_mode` en el resultado del comando.
  - `GET /devices/{id}/lights` devuelve el último estado **confirmado**. La telemetría periódica no trae las luces, así que la app muestra ese estado con su hora y no lo inventa.
- **Límites por torre** (`device_limits`):
  - Rangos de pH, TDS, temperatura del agua y luz (lux, solo se juzga de 8 a 18 h, hora de Ciudad de México), más los minutos para el aviso sin conexión (10 por omisión).
  - Sin fila guardada se usan los rangos de lechuga.
  - Editan owner u operator.
- **Alertas** (`alerts`):
  - Las evalúa `AlertEvaluator` al guardar cada muestra real, con estos tipos:
    - fuera de rango;
    - sensor `invalid`;
    - `BLOCKED_LOW_LEVEL` o `water_present` inválido;
    - `dosing_fault` distinto de `NONE`.
  - Hay una alerta abierta por tipo y variable, y se cierra sola cuando el valor vuelve.
  - Si se reabre antes de 10 min no se vuelve a notificar.
  - Se ignoran las muestras de prueba, las sintéticas y las captadas hace más de 15 min (cola atrasada).
  - Si algo falla al evaluar, la muestra se guarda igual.
- **Sin conexión:**
  - El servicio nuevo `scheduler` (`schedule:work`) corre `hydromate:check-offline` cada minuto.
  - Abre la alerta cuando la torre lleva más de N minutos sin reportar y la cierra con la siguiente muestra.
- **Push (FCM HTTP v1):**
  - Hay registro y baja de token por usuario y por sesión, y cerrar sesión borra los tokens de esa sesión.
  - La cuenta de servicio viaja en base64 en `HYDROMATE_FCM_SERVICE_ACCOUNT_B64`, en el `.env` de la VPS y nunca en el repositorio.
  - Los tokens inválidos se borran solos.
  - La app aplica el plugin de Google Services solo si existe `app/google-services.json` (ignorado por git).
  - Sin esa configuración, las alertas se ven en la app y la pantalla dice que el teléfono no recibe push.
  - Pasos: `PUSH_FIREBASE.md`.
- **Perfiles de cultivo** (`crop_profiles`):
  - Tres perfiles base con fuente (lechuga, albahaca, fresa).
  - Se pueden crear, editar, duplicar, borrar y publicar.
  - Un perfil público ajeno solo se clona, y la copia es privada.
  - Activar un perfil copia sus rangos a los límites de la torre.
  - **No cambia la dosificación:** el firmware sigue con pH 6.0 y TDS 700 ppm (D80), y la app lo dice junto al perfil.
- **Modo automático/manual (app):**
  - «Pasar a manual» apaga la dosificación automática.
  - «Volver a automático» reanuda la bomba, la dosificación y las luces en automático.
  - La app recuerda siempre que las protecciones de nivel siguen activas.
- **Energía estimada:**
  - Se calcula el tiempo de bomba `RUNNING` integrado entre muestras con huecos de hasta 120 s, por 25 W.
  - Se marca «estimado».
  - Las luces no se estiman porque la telemetría no trae su estado.
- **Calibración:**
  - La app muestra `ph_calibration` y `tds_calibration` y explica cómo calibrar en la torre (`CALIBRACION.md`).
  - No hay calibración remota porque el firmware no la tiene.
- **App 1.0.0** (versionCode 10):
  - APK release firmado con una llave fuera del repositorio (`~/.hydromate/`).
  - Pantalla nueva de Alertas, aviso de alertas en Inicio y notificaciones en «Más».
  - Revisión heurística y de accesibilidad en `UX_ANALYSIS.md`.

**Ajustes 1.0.1 (18/12, primera prueba con plantas):**
- Se quitó de la app el consumo estimado (el endpoint `energy` sigue en la API) y la sección Créditos. Las licencias de las fuentes siguen dentro del APK (`assets/licenses`).
- «Entender HydroMate» pasó de Inicio a «Más».
- Las pestañas se recorren deslizando el dedo sobre el contenido o sobre la barra. La gráfica del Historial conserva su gesto, y un arrastre nunca cuenta como toque en un botón.
- Control reemplaza «Calibración de sensores» por «Dosificación»: lista todo lo que le falta a la torre para dosificar sola. El firmware solo informa el primer bloqueo.
- El aviso de calibración aparece solo si la torre reporta `default` o `expired`. La torre seguía en `default`: ajustar el potenciómetro de la placa no guarda nada, falta `CAL PH SAVE` / `CAL TDS` por serie.

Límites conocidos:
- El push no se ha probado de punta a punta mientras no exista el proyecto de Firebase.
- El estado de las luces depende de que la torre conteste la orden.
- El servicio `scheduler` es nuevo en el compose de producción.
