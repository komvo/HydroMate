# HydroMate — Análisis UX/UI de la app Android

2026-10-27 · Análisis posterior al rediseño Jardín líquido.
Objetivo: que la app enseñe mejor qué está pasando en la torre y que el historial
se entienda de un vistazo. Implementación: D64. Revisión en teléfono: AERO_ACCEPTANCE.

## Restricciones que el diseño debe respetar

- La API entrega como máximo **20 lecturas** recientes por torre; no hay selector de
  día/semana/mes sin cambiar el backend (fuera de alcance).
- **No hay rangos de cultivo** configurados: la app no puede decir «bien» o «mal».
  El color nunca califica un valor; la dirección de un cambio se muestra en texto.
- La API no declara cadencia de muestreo. Las mediciones llegan por evento,
  respaldo de 30 s o solicitud. Unir puntos con línea no debe ocultar huecos.
- Ausente es ausente: nunca se sustituye por cero ni se interpola.

## Principios consultados

| Fuente | Idea aplicada |
|---|---|
| Apple HIG — Charting data | Gráfica simple con detalle bajo demanda; titular que resuma la conclusión; estilo coherente entre gráficas del mismo dato. |
| Apple HIG — Charts / Health | Eje Y dinámico ajustado a los datos; línea con marcas de punto para ver tendencia y valores; resumen (promedio/rango) junto a la gráfica. |
| Apple Stocks / Health | Arrastrar sobre la gráfica muestra el valor y la hora del punto; al soltar vuelve al último. |
| NN/g — Dashboards (atributos preatentivos) | Posición y longitud para cantidades; gráficas de línea para tendencias; no usar color como magnitud ni como único código. |
| Nielsen — 10 heurísticas | Visibilidad del estado; lenguaje del usuario; reconocer en vez de recordar; minimalismo; ayuda contextual. |
| Diseño «glanceable» | El dato clave primero; jerarquía clara; lo que cambia poco va abajo. |
| Apps hidropónicas (Hydrofy, Hydroflow, Growee) | Tendencias por métrica junto al último valor; historial por métrica; indicadores visuales de cambio. |

## Hallazgos en la versión D63

**Historial (problema principal)**
1. La gráfica de puntos aislados forma una retícula de bolitas: no se lee tendencia
   ni magnitud. No tiene eje Y con valores ni marcas de tiempo.
2. No hay titular: el usuario tiene que deducir qué pasó (subió, bajó, se mantuvo).
3. No se puede consultar un punto concreto; los valores están solo en la lista.
4. La lista de 20 recepciones repite párrafos («pH… · Temperatura…») difíciles de
   comparar fila a fila; las etiquetas «Datos de prueba» se repiten 20 veces.
5. Mín./máx. y fechas aparecen como texto suelto bajo la gráfica, sin jerarquía.

**Inicio**
6. «Sin rango configurado» se repite en cada instrumento: ruido sin información nueva.
7. Los instrumentos muestran el valor pero no su contexto (¿cambió desde la lectura
   anterior?). Las tarjetas no llevan al detalle.
8. Todos los valores usan dos decimales (23.00 °C, 510.00 ppm): precisión aparente que
   el sensor no aporta y que dificulta la lectura.
9. El estado muestra una fecha absoluta larga; «hace 3 min» se entiende antes.
10. No se explica cómo llegan los datos ni qué hace «solicitar medición».

**Toda la app**
11. Falta un glosario breve de qué mide cada sensor, en lenguaje del usuario.
12. La carga solo se comunica con texto; un indicador de actividad es más visible.

## Cambios implementados

**Historial**
- **Titular**: último valor grande, cambio entre la primera y la última lectura en
  lenguaje claro («Subió 0.08 en 1 h 16 min») y su número de lecturas.
- **Gráfica de línea con área**: eje Y dinámico con 3 marcas redondeadas, horas de
  inicio/fin, línea de promedio discontinua y último punto resaltado.
  **Huecos visibles**: la línea se corta si el intervalo supera 3× la mediana de los
  intervalos. Así no se dibuja continuidad donde no hubo recepciones. Reemplaza los
  puntos aislados de D43.
- **Inspección**: tocar y arrastrar muestra regla, valor y hora; al soltar vuelve a
  la última lectura. La animación de entrada respeta la desactivación de animaciones.
- **Resumen**: tres datos (mín., promedio, máx.) con la precisión de cada métrica.
- **Qué mide**: explicación breve de la métrica elegida.
- **Tabla de recepciones**: columnas alineadas (hora, pH, °C, TDS, luz). Se resalta la
  métrica elegida, los días van separados por encabezado y cada fila abre su detalle
  completo (agua, secuencia, origen). Las marcas comunes se indican una sola vez. Con
  letra grande se usa una lista apilada.

**Inicio**
- Cada instrumento muestra la **minigráfica** de las últimas lecturas (mismo estilo
  que Historial) y el **cambio desde la lectura anterior** con flecha y texto,
  en color neutro. Tocar abre el Historial de esa métrica.
- Una sola nota de contexto: «Sin rangos de cultivo: los valores no se califican».
- Precisión por métrica: pH 2 decimales, temperatura 1, TDS/luz/EC enteros.
- Estado en lenguaje natural («Última lectura hace 3 min») con hora exacta debajo e
  indicador de actividad mientras se consulta o se solicita una medición.
- Sección **Entender HydroMate**: «Cómo llegan tus datos» y «Qué mide cada sensor».

## Revisión heurística de la versión 1.0.0 (D87, 17/12/2026)

Revisión con las 10 heurísticas de Nielsen sobre las pantallas de la versión 1.0.0.
Se probó en el emulador (`VisualCheckActivity`, 360 dp, letra ×1 y ×2) con datos
de demostración. Gravedad: 3 = importante, 2 = menor, 1 = cosmético. Las de
gravedad 3 se corrigieron antes de la entrega.

| Pantalla | Heurística | Hallazgo | Grav. | Estado |
| --- | --- | --- | --- | --- |
| Control | H1 Visibilidad del estado | Las luces no viajan en la telemetría: el usuario no sabría si están prendidas. | 3 | Corregido: se muestra el último estado **confirmado por la torre** y su hora; si nunca se ha confirmado, lo dice. |
| Control | H5 Prevención de errores | Pausar la bomba o apagar la dosificación sin confirmar. | 3 | Corregido: todas las órdenes de bomba y dosificación piden confirmación con lo que va a pasar. |
| Control | H2 Lenguaje del mundo real | `CYCLE_OFF` se leía como falla. | 3 | Corregido: «en descanso del ciclo · es normal: recircula 2 min y descansa 1 min». |
| Control | H1 / H10 | En modo manual no quedaba claro que el nivel bajo sigue protegiendo la bomba. | 3 | Corregido: nota fija «Las protecciones de nivel siguen activas en cualquier modo». |
| Control | H7 Flexibilidad | Volver a automático requería tres órdenes. | 2 | Corregido: botón «Volver a automático» envía las tres en orden. |
| Control | H10 Ayuda | La calibración no se puede hacer desde la app y no se explicaba. | 2 | Corregido: estado vigente / sin calibrar / vencida y ayuda «Cómo calibrar» (se hace en la torre). |
| Cultivo | H2 / H10 | Un perfil de cultivo podría hacer creer que cambia la dosificación. | 3 | Corregido: aviso visible «La torre sigue dosificando hacia pH 6.0 y TDS 700 ppm». |
| Cultivo | H5 | Rangos invertidos o fuera de escala. | 3 | Corregido: validación en el diálogo (mín < máx, dentro de los límites del sensor) y en el servidor. |
| Cultivo | H4 Consistencia | Perfiles base, propios y públicos mezclados. | 2 | Corregido: agrupados con su tipo, autor y fuente; un perfil ajeno solo se puede clonar. |
| Cultivo | Accesibilidad | Con letra ×2 «Temperatura del agua» se partía a media palabra. | 3 | Corregido: con letra grande la etiqueta va arriba y el valor abajo. |
| Alertas | H1 | Sin push, el usuario no se enteraría de una alerta. | 3 | Corregido: aviso en Inicio con el número de alertas abiertas y acceso directo; la pantalla dice si este teléfono recibe push. |
| Alertas | H9 Recuperarse de errores | Error de red sin salida. | 2 | Corregido: mensaje y «Reintentar». |
| Cultivo, Control, Alertas | H3 Control y libertad | Cuenta sin torres: las pantallas pedían datos de una torre inexistente. | 3 | Corregido: mensaje «Tu cuenta todavía no tiene torres. Agrega la tuya en «Más › Agregar torre»», sin llamar al servidor. |
| Todas | H3 | Sin sesión, las pantallas nuevas quedaban vacías. | 3 | Corregido: explican qué falta y llevan a «Iniciar sesión». |
| Alertas | H6 Reconocer antes que recordar | Alertas no está en la barra inferior. | 1 | Aceptado: se llega desde el aviso de Inicio, Control y la notificación; la barra resalta Inicio. |
| Inicio | H8 Diseño minimalista | Con letra ×2 la tarjeta principal ocupa toda la pantalla. | 1 | Aceptado: el contenido se lee completo al desplazarse. |

### Accesibilidad comprobada

- **Áreas táctiles:** botones de 52 dp de alto (mínimo 48 dp) y filas de lista de 56 dp
  (`Components.kt`).
- **Contraste (WCAG 2.1):**
  - Texto principal `#14301F` sobre tarjetas: entre 9.6:1 y 12.8:1.
  - Texto secundario `#3B5545`: entre 5.5:1 y 7.3:1.
  - Avisos `#8A4A00`: mínimo 4.6:1.
  - Errores `#A51F1B`: mínimo 5.0:1.
  - Blanco sobre el botón principal: 5.3:1.
  - Todo cumple AA para texto normal (4.5:1). El verde de la opción seleccionada solo se usa en texto grande en negritas (AA grande, 3:1).
- **TalkBack:**
  - Cada fila de rango se lee como una sola frase («pH: 5.5 – 6.5»).
  - Los botones segmentados anuncian «seleccionado».
  - El resumen de alertas y el estado de carga son regiones vivas.
  - Los íconos decorativos no se anuncian.
  - Esto se revisó en el código y en el árbol de accesibilidad; no se recorrió con TalkBack encendido en un teléfono real.
- **Letra grande:** revisado con escala ×2 en 360 dp en Control, Cultivo y Alertas. Con letra grande, los botones en fila pasan a columna.

### Flujo de primer uso

1. Instalar y abrir la app. Sin sesión, Inicio dice «Inicia sesión» y explica que se entra en «Más › Cuenta».
2. «Crear cuenta» (D86).
3. «Agregar torre» por Bluetooth.
4. Inicio muestra las lecturas.

En cada paso hay un botón que lleva al siguiente. No hay pantallas que dependan de un paso anterior sin explicarlo: sin sesión piden iniciarla, y sin torre piden agregarla.

## Recomendaciones no implementadas (requieren decisión o backend)

- Bandas de referencia del perfil activo dentro de la gráfica de historial (los
  rangos ya existen desde D87; falta dibujarlos).
- Selector 24 h / 7 d / 30 d con agregados por hora/día (necesita endpoint de
  historial con ventana y agregación).
- Comparar varias métricas en una gráfica normalizada (útil con más datos).
- Recorrido completo con TalkBack y capturas en el teléfono real.

## Fuentes

- [Apple HIG — Charting data](https://developer.apple.com/design/human-interface-guidelines/charting-data)
- [Apple HIG — Charts](https://developer.apple.com/design/human-interface-guidelines/charts)
- [NN/g — Dashboards: preattentive attributes](https://www.nngroup.com/articles/dashboards-preattentive/)
- [Apple Health trends (análisis externo)](https://leancrew.com/all-this/2024/11/apple-health-trends/)
- [Hydrofy en App Store](https://apps.apple.com/app/id6752546729)
- [Glanceable UX](https://uxdesign.cc/glanceable-ux-turning-information-into-instant-understanding-bc2317283ef4)
- [Peripheral displays / glanceability (Berkeley)](https://www2.eecs.berkeley.edu/Pubs/TechRpts/2006/EECS-2006-113.pdf)
