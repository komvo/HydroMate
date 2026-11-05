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

## D73 — El ESP32 prende la lámpara "presionando" su botón (2026-11-02)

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
