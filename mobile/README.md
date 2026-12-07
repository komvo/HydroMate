# Android producción: incremento vigente — 2026-10-14

## Control remoto (H-13, D83) — 11/11/2026

- La pestaña **Control** muestra el estado que reporta el ESP32 (`actuators` de la última
  lectura): bomba, alarma, fase de dosificación, automático, falla y pulsos del día.
- Acciones para owner/operator: pausar bomba 5 min, reanudar, activar/desactivar
  dosificación automática y pulso de prueba (canal y 500/1000/2000 ms, con confirmación).
  Con rol viewer los botones están desactivados.
- Cada orden espera la respuesta del ESP32 y la explica («Rechazada: nivel de agua bajo»,
  «sin confirmar», etc.); después vuelve a consultar la telemetría.
- Pruebas JVM: `RemoteControlTest.kt`.


## Cuenta y permisos (H-12, D82) — 11/11/2026

- Ajustes › **Cuenta**: correo y contraseña → token del servidor (vence en 30 días).
  Se guarda por servidor y entorno en almacenamiento privado de la app; `allowBackup` está
  desactivado. La contraseña no se guarda.
- «Mis torres» lista solo las torres de la cuenta con su rol; elegir una cambia la torre
  activa. Sin sesión no se consulta el servidor (estado «Inicia sesión»).
- 401 (token vencido o revocado) cierra la sesión local. 403 → «Tu acceso es de solo
  lectura». 404 → «Torre no disponible» (sin acceso o sin telemetría).
- «Cerrar sesión» revoca el token en el servidor y lo borra del teléfono.
- Pruebas JVM: `AuthTest.kt` (login, mensaje de contraseña incorrecta, HTTPS obligatorio en
  producción, cabecera `Authorization` en cada consulta).


URL base https://hydromate-kevin.duckdns.org:9443, sin /api. Se configura mediante
HYDROMATE_APP_URL; Gradle toma por defecto solo esa línea pública de .env.example
raíz. Nunca lee .env privado. Perfiles separados: release solo producción HTTPS,
sin demo/fallback; debug conserva desarrollo/demo. v3 soporta sensores null/origen,
EC independiente, TDS real opcional y antigüedad; producción exige real_only=1 y rechaza
simulaciones. Inicio/Historial manejan carga, vacío y error HTTP.
Desde el incremento del21/10, Inicio/Historial abiertos consultan cada2s sin
solicitar adquisiciones. Refrescar manualmente sí pide una adquisición al ESP32
y espera su UUID confirmado; informa falta de respuesta, API antigua o límite
de solicitudes. Requiere desplegar también API/bridge/ACL/Nginx de esta versión.
TDS usa temperatura real si existe; si falta, muestra su referencia de25°C.
Guías ../docs/PUBLIC_ACCESS.md y ../docs/INTEGRATION.md. Los apartados siguientes
se preservan como antecedentes; su propiedad Gradle antigua queda reemplazada por
HYDROMATE_APP_URL. No se empaqueta la CA exclusiva de ensayos JVM en el APK.

## Marca HydroMate en la app (04/11/2026)

Se conserva el Jardín líquido (fondo vegetal, cristal e iconos 3D) y se suma la
identidad de ../docs/marca/README.md sin cambiar el funcionamiento:

- Logo completo en el encabezado de Inicio: Sol de día, Bosque de noche.
  Firma pequeña del logo sobre los títulos de Historial, Cultivo, Control y Más.
- Isotipo como marca de sección y en Créditos. Inclinación fija, dos colores.
- Urbanist (títulos y valores) y Manrope (texto). Fuentes variables OFL en
  assets/fonts; licencias en assets/licenses. Los diálogos del sistema no las usan.
- Paleta: verde y azul Profunda para texto y botones de día; Bosque y amarillo
  sol para avisos de noche. Los botones principales usan un degradado verde a azul.
- Ícono del lanzador: icono-degradado como ícono adaptativo vectorial.
- Los vectores brand_*.xml y launcher_brand_foreground.xml se generan desde los
  SVG de docs/marca. Las venas del ícono repiten el degradado del fondo porque
  VectorDrawable no admite máscaras.

## Documentación anterior preservada

# HydroMate Android — 0.6.0 Jardín de cristal

Cliente Kotlin nativo de Laravel. Consulta hasta 20 recepciones por torre;
Android no accede directamente a PostgreSQL, MQTT ni actuadores.

## Dirección vigente

Frutiger Aero/Eco según los dos MD solicitados el 04/10: fondo vegetal luminoso, cristal verde claro translúcido, botones
convexos, emblema botánico húmedo y cinco destinos: Inicio, Historial, Cultivo,
Control, Más. Vistas programáticas Android, Canvas, dieciséis PNG locales con alfa y un fondo JPEG optimizado.
Sin Compose, WebView, motor 3D ni dependencias nuevas.

- Inicio: emblema/torre compactos, un aviso de consulta, cuatro instrumentos y nivel.
- Historial: puntos aislados y lista de recepciones, fechas y unidades.
- Cultivo y Control: perfiles/integración pendientes explícitos; sin órdenes.
- Más: conexión, diagnóstico plegable, apariencia y créditos.
- Pantallas estrechas/texto grande: una columna, menos decoración y reflujo.
- Jardín con paneles claros inicial; se respeta la elección guardada de seguir sistema.

Diseño y recursos: ../docs/AERO_DESIGN.md, ../docs/recursos.json y
../THIRD_PARTY_NOTICES. El emblema, las ilustraciones y el fondo se generaron con una herramienta de imagen
y se editaron con una misma referencia de material/luz; procedencia en el manifiesto.
Solo Inicio, Historial, Control y Más de la barra usan cuatro variantes de cristal
con menos detalle. Cultivo y los iconos de las pantallas conservan los originales.
Recarga usa una flecha circular y TDS un vaso con minerales, distinto del matraz
de pH. Superficies y puntos perlados son gráficos nativos propios. Los PNG Fluent
anteriores se retiraron; se conserva su aviso MIT histórico.

## Datos y demostración

No cambió la lógica funcional en este incremento: recepción no equivale a
captura; luz/nivel son porcentajes relativos, sin rangos agronómicos configurados.
Servidor disponible no confirma ESP32 ni sensores. Valores ausentes: raya.
Contrato v1 estricto y protección de respuestas tardías conservados.

Debug: Más → Demostración → Lecturas de ejemplo. Marca permanente
“Demostración · datos simulados”; nunca se activa por un fallo. Escenarios de
carga, vacío, error, antigua, sensor ausente (rechazo v1) y una/20 lecturas.
No guarda mediciones ni envía órdenes. Salir con “Conexión real”.

VisualCheckActivity es una revisión **adicional solo debug**, iniciada de forma
explícita por el script capture_eco_review.py. Recibe ancho/fuente/pantalla y
renderiza las mismas vistas con marca de prueba. No usa repositorio ni
preferencias y no cambia ajustes globales. Sirve para composición, no para
certificar interacción real, teclado, TalkBack o red. Ambas demos quedan fuera
de release.

## Compilar y verificar

Versiones conservadas: AGP 9.3.1, Gradle 9.5.0, JBR 25 de Android Studio,
compile SDK 37, target 35, min 26. Desde mobile/:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain |
    Tee-Object -FilePath C:\Hydromate\.local\garden-validation.log
```

HYDROMATE_TEST_API=http://127.0.0.1:8000 activa la prueba GET solo cuando los
servicios existentes están disponibles. Sin variable, se omite expresamente.
Después de capturas: usar verify_eco.py con las rutas de evidencia 0.6 para
conservar los resultados previos. Receta completa
y límites: ../docs/AERO_ACCEPTANCE.md.

APK: app/build/outputs/apk/debug/app-debug.apk. Release se compila sin firmar
para validar exclusión de fixtures y HTTP; no es una publicación de tienda.

## Teléfono por USB

Arrancar servicios según ../docs/SETUP.md y conectar/autorizar teléfono.
Con ADB instalado y el serial obtenido de devices:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
& $adb -s SERIAL install -r C:\Hydromate\mobile\app\build\outputs\apk\debug\app-debug.apk
& $adb -s SERIAL reverse tcp:8000 tcp:8000
& $adb -s SERIAL shell am start -f 0x10008000 -n com.hydromate.mobile/.MainActivity
```

Servidor USB: http://127.0.0.1:8000. Identificador sintético existente:
test-api-0865fd385681. Reverse no publica la API ni modifica firewall; comprobar
de nuevo tras desconectar. Emulador habitual: 10.0.2.2:8000. Wi-Fi/LAN requieren
una etapa explícita; el backend actual escucha solo loopback.

## Resultado del 04/10

17 tests JVM correctos y 1 integración omitida (Docker daemon no disponible).
Debug/release compilados, lint 0 errores/3 avisos (incluido retrato del visor debug). Instalado por USB en
Android 13. 26 revisiones de composición nativa: cinco pantallas, estados,
320/360/412 dp, fuentes 1/1.3/2, final de scroll y noche; sin recortes detectados.

Pendientes manuales: teclado/edición, giro final, gestos, TalkBack/foco,
lifecycle completo y GET real por USB. La revisión aislada no acredita esos
resultados. Evidencia: ../docs/evidence/android-garden-2026-10-04.json.
