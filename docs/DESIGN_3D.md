# Diseño 3D modular HydroMate

Revisión 28/10/2026. Estado: **modelado paramétrico generado y verificado en
CAD; ninguna pieza impresa ni probada físicamente.** Fuente: `cad/`. Base
documental: `HydroMate_Dossier_Integral_Diseno_3D_28-10-2026.docx`.
Armado paso a paso: [ARMADO_3D](ARMADO_3D.md).

## Módulos

| Módulo | Piezas (`cad/out/stl`) | Función |
|---|---|---|
| STATION-01 "Hoja" | `station_body`, `station_psu_base`, `station_cover`, `station_gasket`, `station_screw_cap` (×5), `station_light_pipe`, `station_mount` | Fuente de 24 V y electrónica (ESP32, ADS1115, 2× XL4015, 3× MOSFET doble, bus de 2 WAGO) en una sola estación con dos cámaras; todas las entradas y salidas |
| Cartucho pH | `cart_ph_*`, `cart_ph_split_grommet`, `collar_ph`, `grommet_ph` | Placa PH-4502C adentro y macho fijo arriba: se enchufa desde abajo en la toma "pH" de la estación; la sonda entra por su frente |
| Cartucho TDS | `cart_tds_*`, `collar_tds`, `grommet_tds` | Placa TDS adentro; se enchufa en la toma "TDS" |
| Cartucho temperatura del agua | `cart_temp_*`, `collar_temp`, `grommet_temp` | Adaptador DS18B20 adentro; se enchufa en la toma "T AG" |
| LEVEL-01 nivel | — (sin pieza impresa) | Flotador horizontal montado directo en la pared frontal con su empaque y tuerca (barreno con la herramienta que trae), a ~7.5 cm del fondo, junto a la estación; el cable va directo a la entrada NIV |
| LIGHT-02 anillo | `light_ring`, `light_ring_lid` | Abrazadera partida en lo alto de la torre: 4 casquillos para los brazos de la lámpara, ranura interior de cables y caja de control con tapa para las placas del clip (D72, D73) |
| LIGHT-01 luces | `light_pod_*` | Cápsula pequeña para la interfaz del botón de la lámpara (PCB por medir) |
| TEMP-A exterior | — (usar modelo descargado) | DS18B20 Solar Shield V2 (Thingiverse 2553127, CC BY): `Base_front/Rear`, `Cap`, `Wall_Mount` |
| LUX | — (usar modelo descargado) | BH1750 housing (Thingiverse 5818208, CC BY): `Base` + `Dome`, domo blanco/translúcido |
| DOSE-01 | `dose_base`, `dose_shelf`, `dose_bottle` (×4), `dose_bottle_lid` (×4) | Cuatro frascos impresos por gravedad con válvulas pinch SG90; ver sección Dosificación |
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
  - **Tapa hoja (D75)**: silueta de la gota-hoja del logo. Base redondeada
    (squircle), lo más ancho a z = 92 y punta curvada a la derecha en z = 197.
    Las curvas de la punta no bajan de 49°, por eso el cuerpo se imprime de pie
    sin soportes. Cinco tornillos M3 fuera de la junta
    (2 abajo, 2 a los lados a z = 78 entre dos tomas, y la punta), ocultos bajo
    tapones de TPU.
  - **Logo grabado con profundidad**: la gota se hunde y la nervadura queda a ras,
    en relieve. En la tapa mide 100 mm y va a 2 mm, con refuerzo detrás para que el
    fondo quede de 3 mm. Boca abajo, el fondo se imprime como puente de ≤32 mm sin
    soportes. En el costado izquierdo (34 mm, entre viseras y ventilas) y arriba
    (50 mm) va a 1.5 mm en la pared de 3. El fondo se puede pintar verde y azul. Conducto de luz en PETG transparente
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
  - **Costado derecho (potencia)**: BOMBA (2), LUZ (3), DOSIS (4), LUCES (3, anillo de la torre: +5 V, negativo conmutado, botón S1).
  - Ambos costados con visera a 45° de 14 mm sobre cada toma. Tomas a z = 30, 62 y
    94 mm (32 mm entre centros). Con 22 mm entre tomas y viseras de 20 mm, la visera
    de una toma invadía el conector de la de arriba. Ahora la de arriba también libra
    el tornillo superior de la tapa.
  - Franja plana en cada costado y esquinas internas de la cámara electrónica con
    r = 2 mm. La hembra de 4 vías ocupa casi los 32 mm de la cámara y antes caía
    en la esquina redondeada, donde la funda no sellaba.
  - Comprobación: `python -m hydromate_cad.conectores` mide el choque de cada
    hembra, macho y tapón, laterales y del piso, con la estación. Todos deben dar 0.
  - Tapa: el símbolo de la marca va grabado 0.8 mm (`brand.py`) en lugar de las
    nervaduras anteriores.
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
ADS1115 28.3×17.8; adaptador DS18B20 23×20.5; PG9 rosca 15.2 mm.

Medidas propias (02/11, aproximadas): ESP32 51×23×11 (se recortan los pines y
se sueldan solo los que se usan); XL4015 51×21×17 (los dos); módulo doble MOSFET
Noyito 30×18×12 (los tres); conector tipo WAGO de 5 entradas 30×18×8 (el bus son
dos lado a lado, 30×37×8). Con estas medidas las placas no se tocan entre sí ni
con la carcasa o la tapa, y queda ≥12 mm delante de cada una para los cables.
Los conectores Superseal aún no llegan: falta probar `coupon_dock`.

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

## Dosificación (DOSE-01): gravedad, frascos impresos y válvulas pinch

Decisiones D67 a D70. El módulo va sobre la tapa del depósito, atrás a la
derecha, para que el frasco siempre quede arriba de la salida (sin sifón). Piezas
en `dosis.py`: base con dos paneles verticales y grapa de cable, repisa con
cuatro cunas etiquetadas, cuatro frascos y cuatro tapas.

- **Frasco impreso** (64×64×130, ≈380 mL): faldón de apoyo, embudo hacia el
  centro y espiga integrada para manguera de silicona de 4/6 mm, sujeta con
  cincho. Se imprime boca abajo, sin soportes: el embudo queda como techo a
  ≈40°. Perfil para que no fugue: PETG a 245–250 °C, flujo +5 %, ventilador
  20–30 %, **sin relleno**, 6 perímetros (≈2.5 mm), 6 capas de piso y techo,
  paredes exteriores lentas. Prueba: lleno de agua 24 h sobre papel seco y
  luego con la solución real. Si fuga, recubrir por dentro con parafina
  derretida (sin pasar de ~65 °C). Soluciones de pH diluidas (≈10 %).
- **Tapa**: solo se apoya (no hay presión); labio que centra, ventila de
  2.4 mm y agarradera. Rellenar = levantar la tapa y verter.
- **Válvulas**: las pinch con SG90 de Thingiverse 5367793 ya impresas. Medidas
  tomadas de sus STL: placa 40×45.5×10, canal de manguera a lo largo de la
  placa, a 18.4 mm del centro y 4.5 mm sobre la cara que apoya; dos tornillos
  de 2.2 mm en (±7, -9); con soporte y servo sobresale ≈45 mm. Se atornillan a
  los paneles de la base (piloto de 1.8 mm) con la manguera vertical. No se
  copia su geometría ni se versionan sus STL (CC BY-NC).
- **Eléctrico** (D70, `cableado.py`): PWM directo del ESP32 (A 13, B 26, Up 18,
  Down 19); servos a 5–6 V del XL4015 #2. Un solo cable Ethernet: DOSIS 1 GND,
  2 +5 V, 3 A, 4 B; LUZ 2 Up, 3 Down. En el módulo el cable se abre bajo un
  termoencogible en los cuatro cables de servo; sin caja de empalme.
- **Alimentación de los servos**: XL4015 #2 en su propia cuna, horizontal, arriba del
  ESP32 (centro x = 0, z = 186; `station.XL2_AT`). Queda detrás del arco de la hoja:
  ajustar su salida a 5–6 V y poner sus cables **antes** de montarlo. El #1 sigue
  a 5 V solo para la lógica; tierras unidas en el bus.
- **Pendiente**: comprobar en banco que la válvula no se abra sin alimentación.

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

## Torre y anillo de luces (D72)

`torre.py` modela el tubo de 6" (1.20 m sobre la tapa), las 9 repisas y los
netpots de 3" (medidas de catálogo, REF) y `luces.py` el anillo. Netpots a 30, 60 y
90 cm, filas giradas 90°; ningún netpot toca el tubo ni a otro. Con esa rotación los
netpots ocupan todos los múltiplos de 30° salvo 30°, 150° y 270°: por 150° baja el
cable de las luces. El anillo (211×210×46 mm girado 110°, cabe en la K1C) se imprime plano con
los casquillos hacia arriba y la caja de control hacia una esquina y se desliza desde arriba antes de poner la tapa de la
torre; queda a 1074 mm sobre la tapa del depósito. Renders: `torre_luces`,
`torre_netpots` y `sistema`.
