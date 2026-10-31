# Diseño 3D modular HydroMate

Revisión 28/10/2026. Estado: **modelado paramétrico generado y verificado en
CAD; ninguna pieza impresa ni probada físicamente.** Fuente: `cad/`. Base
documental: `HydroMate_Dossier_Integral_Diseno_3D_28-10-2026.docx`.
Armado paso a paso: [ARMADO_3D](ARMADO_3D.md).

## Módulos

| Módulo | Piezas (`cad/out/stl`) | Función |
|---|---|---|
| STATION-01 "Hoja" | `station_body`, `station_psu_base`, `station_cover`, `station_gasket`, `station_screw_cap` (×5), `station_light_pipe`, `station_mount` | Fuente de 24 V y electrónica (ESP32, ADS1115, XL4015, 3× D4184, bus) en una sola estación con dos cámaras; todas las entradas y salidas |
| Cartucho pH | `cart_ph_*`, `cart_ph_split_grommet`, `collar_ph`, `grommet_ph` | Placa PH-4502C adentro y macho fijo arriba: se enchufa desde abajo en la toma "pH" de la estación; la sonda entra por su frente |
| Cartucho TDS | `cart_tds_*`, `collar_tds`, `grommet_tds` | Placa TDS adentro; se enchufa en la toma "TDS" |
| Cartucho temperatura del agua | `cart_temp_*`, `collar_temp`, `grommet_temp` | Adaptador DS18B20 adentro; se enchufa en la toma "T AG" |
| LEVEL-01 nivel | — (sin pieza impresa) | Flotador horizontal montado directo en la pared frontal con su empaque y tuerca (barreno con la herramienta que trae), a ~7.5 cm del fondo, junto a la estación; el cable va directo a la entrada NIV |
| LIGHT-01 luces | `light_pod_*` | Cápsula pequeña para la interfaz del botón de la lámpara (PCB por medir) |
| TEMP-A exterior | — (usar modelo descargado) | DS18B20 Solar Shield V2 (Thingiverse 2553127, CC BY): `Base_front/Rear`, `Cap`, `Wall_Mount` |
| LUX | — (usar modelo descargado) | BH1750 housing (Thingiverse 5818208, CC BY): `Base` + `Dome`, domo blanco/translúcido |
| DOSE-01 | pendiente de decisión | Ver sección Dosificación |
| Probetas | `coupon_fit`, `coupon_rail`, `coupon_dock` | Imprimir primero: riel, barreno PG9, insertos, ranura de junta y tomas Superseal de 2/3/4 vías |

Todas las piezas caben en la K1C (220×220×250); la mayor es `station_body`
(148×91×235 mm, impresa de pie). `build.py` detiene la entrega si una pieza no cabe o el
sólido es inválido.

## Arquitectura física

- **Estación "Hoja" (cambio 30/10)**: la fuente y la electrónica van juntas,
  colgadas del depósito como los demás módulos. Una sola caja de 148×91×235 mm
  (más 16 mm de tapa) con dos cámaras separadas por un tabique:
  - **Atrás, contra el depósito**: la fuente vertical (197×130×40), con los
    bornes abajo. Se ventila por convección: entra aire por burbujas en los
    costados, abajo, y sale por burbujas en los costados, arriba. Su único cable
    externo es el de corriente de pared, por el costado izquierdo, abajo.
    La cámara está abierta por abajo: la fuente entra desde ahí y la cierra
    `station_psu_base`, que lleva sus apoyos, el PG9 de CA y la entrada de aire.
  - **Adelante, sellada con junta TPU**: la electrónica sobre el tabique, dentro
    del contorno de la hoja. Los 24 V pasan por el tabique, sin cable visible.
  - **Tapa hoja**: contorno con la punta hacia arriba (pendientes ≥46°, por eso
    el cuerpo se imprime de pie sin soportes). Cinco tornillos M3 fuera de la
    junta, ocultos bajo tapones de TPU. Conducto de luz en PETG transparente
    para el LED de estado del ESP32.
  - **Piezas**: 6 diseños frente a 9 del arreglo anterior (principal, torre,
    capuchón, base y placas).
- **Modelo modular de venta**: la versión básica es la estación con la bomba;
  cada sensor es un módulo independiente que se compra aparte y se conecta a su
  toma. Ningún módulo depende de otro.
- **Conector**: kit de 352 piezas tipo **TE AMP Superseal 1.5** (IP67, paso 6 mm,
  sellos de silicona por cable). Medidas TE: hembra 3 vías 9.3×23.1×32.2 mm,
  4 vías 27.3 de ancho; macho 3 vías 13.8×25.8×42 mm, 4 vías 31.8 de ancho; 2 vías
  estimado por la serie. Los clones varían décimas: `coupon_dock` prueba el ajuste.
- **Cómo se conecta un módulo**: la estación tiene **tomas hembra integradas**
  (contactos con corriente protegidos) y cada módulo trae el **macho**.
  - **Cartuchos (abajo)**: pH, TDS y temperatura del agua son cajas con su placa
    adentro y el macho fijo en un collar de la tapa; se enchufan desde abajo en
    3 tomas empotradas en pozos del zócalo, sin cable entre cartucho y
    estación. El collar tiene un reborde que recibe el empuje al conectar. La
    sonda entra por el frente del cartucho (pH con su BNC por pasacables TPU
    partido Ø16.5). Medidas: pH 49×101×49, TDS 48×96×49, T° 42×62×49 mm
    (con tapa; el macho sobresale 22 mm). Caben lado a lado bajo la estación.
  - **Costado izquierdo (sensores por cable)**: NIV (2), LUX (4, I²C), T EX (3).
  - **Costado derecho (potencia)**: BOMBA (2), LUZ (3), DOSIS (4).
  - Ambos costados con visera a 45° sobre las tomas.
  - Toma integrada: la hembra entra a presión en una funda TPU (`dock_sleeve_*`)
    que sella contra la pared; un peine interior por fila (`station_clamp_*`)
    evita que se hunda al conectar. Tomas sin usar: tapón ciego del kit.
  - Corriente de pared: PG9 en el costado izquierdo de la cámara de la fuente
    (único cable que no es de un módulo).
  - Recomendación eléctrica: mismo orden en todas las tomas de 3 vías (GND, 5 V,
    señal) y entradas del ESP32/ADS1115 protegidas a 5 V, para que conectar un
    módulo en otra toma no dañe nada.
- Los cables de sonda de 3–4 mm llevan `cable_sleeve` en los PG9 (mínimo 4 mm).
- **Depósito** (medido, aprox.): 580×480 mm, cuerpo de 330 mm
  y tapa de 10 mm, esquinas redondeadas, torre de 6" al centro y una pinza de
  cierre al centro de cada lado. La tapa asienta en un borde de 10×10 mm que
  **no** se usa para colgar: un gancho quedaría entre la tapa y el sello.
- **Dónde va cada módulo** (plano `cad/out/preview/lid_layout.png`):
  un collar por sonda en la tapa (barrenos de 25 mm en x = +120, +175 y +230,
  y = −110 desde el centro). En la pared frontal, sin tapar la pinza central: la
  estación a la izquierda (15 mm bajo el borde, 8 cm sobre el piso), el
  flotador de nivel al centro-izquierda a 7.5 cm del fondo. Los cartuchos de
  sensor cuelgan enchufados bajo la estación (~18 mm sobre el piso).
  La estación cuelga de una placa con dos rieles atornillada a la pared del
  depósito con M4 y arandela ancha (≈1.5 kg con la fuente; no usar solo VHB).
  Al abrir la tapa del depósito, los cables de sonda (largos) dan la holgura.
  Se supone la torre centrada; si no lo está, conservar las mismas holguras.
- **Montaje universal**: todos los módulos llevan atrás una ranura hembra
  cola de milano (14→20 mm, 5 mm) abierta hacia abajo; se cuelgan deslizando
  sobre una placa con rieles macho. Se usan placas planas; el gancho
  (`hook=True`) queda disponible en código, sin uso en este depósito.
- **Collar "brote" por sonda**: disco Ø46 que tapa la luz de su barreno (menos
  algas), centrador, funda con arandela TPU partida para ajustar la profundidad.

## Principios de diseño aplicados

| Principio | Dónde |
|---|---|
| Lenguaje orgánico con sentido | Estación con tapa hoja, cartuchos y cápsulas guijarro, nervaduras de hoja, ventilas en racimo de burbujas (Frutiger Aero), collares "brote" |
| Sellado y tornillos ocultos | Junta TPU en ranura; M3 fuera de la junta, ocultos bajo tapones TPU (estación) o desde abajo en pétalos (cápsulas) |
| Agua: goteo hacia afuera | Tomas mirando hacia abajo y empotradas, visera sobre las laterales, conector IP67, sin aberturas hacia arriba |
| Separación eléctrica y térmica | Fuente ventilada en cámara trasera / electrónica sellada adelante; 24 V internos; analógico a la izquierda, potencia a la derecha |
| A prueba de errores (poka-yoke) | Sensores abajo y potencia al costado, número de vías distinto (2/3/4), etiquetas grabadas sobre cada toma |
| Tolerancia a variantes | Cunas perimetrales con puentes para cintillo, sin depender de barrenos (vendedores reportan 51–62 mm para XL4015) |
| Mantenimiento con una herramienta | Solo tornillos M3 + insertos térmicos; tapas removibles sin desconectar; módulos deslizan a una mano |
| Ergonomía y semántica | Tomas a 20 mm, conector de un clic sin herramienta; sensores abajo, potencia al costado; la punta de la hoja indica arriba |
| Minimizar piezas (DFMA) | Fuente y control en una estación; tapa que solo entra en una posición; un tipo de prensaestopas y de tornillo |
| Estado discreto | Conducto de luz del LED de estado en lugar de pantallas o luces brillantes |
| Diseño para impresión | Sin soportes: voladizos ≤45°, conos bajo pétalos, tapas impresas boca abajo; holgura 0.3 mm; probetas antes de piezas grandes |
| Ecología | Desarmable y reparable (sin pegamento), módulos reemplazables, material mínimo, probetas pequeñas para no desperdiciar piezas grandes |

## Medidas: estado

Referencias (vendedor/modelo descargado), no medidas propias:
ESP32 DevKit V1 30 pines 51.5×28.3; ADS1115 28.3×17.8; XL4015 hasta 62×26.3
(variantes 51×26.3×14 y 54×23); D4184 15 A 34×17×12; adaptador DS18B20
23×20.5; PG9 rosca 15.2 mm.

Medidas propias (28/10, aproximadas): fuente 197×130×40, bornes abajo en
una cara corta, sin ventilador; placa pH 42×33, componentes 12.5 mm de alto,
BNC sobresale 17 mm y pines 5 mm (el BNC mira a los puertos); placa TDS 42×32,
conectores de 5 mm de alto, centrados en los lados cortos y sobresaliendo
10 mm y 8 mm; sondas pH Ø12 y TDS Ø13 (parte ancha); cables de sonda 3–4 mm.
Barreno de cada collar fijado por diseño: 25 mm (1").
Modelos enviados: válvula pinch base 40×45.5, disco Ø30 (SG90, tubo PTFE
6 mm); BH1750 base 79×40×18, domo Ø40×24; Solar Shield V2 Ø46×~79 total;
caja ESP32 externa 65×54.5 (confirma placa ~51×28).

**Medir antes de imprimir finales**: PCB de la interfaz LIGHT-01 (cuando se
defina el circuito del botón). Al perforar, confirmar el diámetro
de la torre (168 hidráulico o 160 sanitario) y su posición en la tapa.

## Dosificación (DOSE-01): recomendación

No imprimir depósitos (PETG poroso con químicos). Comprar frascos HDPE/PP
rectangulares de 250 mL (p. ej. Nalgene 2018-0250 ~61×61×146) e imprimir solo
un bastidor. Entre gravedad+válvula pinch y bomba peristáltica, se recomienda
**peristáltica**: queda cerrada sin energía por diseño (el rodillo aprieta la
manguera), la dosis depende del tiempo y no de la altura de líquido, y usa los
MOSFET existentes. La válvula pinch descargada (CC BY-NC, uso no comercial)
solo es aceptable con resorte normalmente cerrado y calibración por nivel.
Decisión pendiente; no se modeló todavía.

## Impresión inicial sugerida

PETG 0.20 mm, 5 perímetros, 35–40 % giroide; TPU 95A a 20–30 mm/s para
juntas y arandelas. Orden: `coupon_fit` + `coupon_rail` → ajustar `TOL`,
`INSERT_D`, `PORT_D`, `SS_FEMALE` → collares y arandelas con sondas reales → cartuchos →
estación. Probar estanqueidad con cajas vacías; ninguna pieza es IP65 por sí
misma. Vigilar la temperatura de la cámara de la fuente (PETG ~70 °C de
deformación) durante 1–2 h a carga real antes de cerrar.

## Fuentes consultadas

Dimensiones de vendedores: [Handson XL4015](https://www.handsontec.com/dataspecs/module/XL4015-5A-PS.pdf),
[Sigmanortec D4184](https://sigmanortec.ro/en/dual-power-mosfet-module-15a-400w),
[Thinkrobotics PH-4502C](https://thinkrobotics.com/products/ph4502c-ph-meter),
[Tinkered ESP32 DevKit V1](https://tinkered.ai/components/esp32-devkit-v1),
[GX16 Probots](https://probots.co.in/gx16-2-pin-aviation-connector-panel-mount.html).
Modelos Thingiverse
5367793, 5818208, 2553127 y 4771598 (licencias en cada ZIP).
