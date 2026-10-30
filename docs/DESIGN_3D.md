# Diseño 3D modular HydroMate

Revisión 28/10/2026. Estado: **modelado paramétrico generado y verificado en
CAD; ninguna pieza impresa ni probada físicamente.** Fuente: `cad/`. Base
documental: `HydroMate_Dossier_Integral_Diseno_3D_28-10-2026.docx`.

## Módulos

| Módulo | Piezas (`cad/out/stl`) | Función |
|---|---|---|
| STATION-01 "Hoja" | `station_body`, `station_cover`, `station_gasket`, `station_screw_cap` (×5), `station_light_pipe`, `station_mount` | Fuente de 24 V y electrónica (ESP32, ADS1115, XL4015, 3× D4184, bus) en una sola estación con dos cámaras; todas las entradas y salidas |
| AQUA-01 agua | `aqua_holder`, `aqua_grommet_*`, `aqua_pod_*`, `aqua_ph_split_grommet`, `aqua_cable_sleeve`, `aqua_mount_flat` | Portasondas pH/TDS/temperatura sobre la tapa + cápsula con PH-4502C, placa TDS y adaptador DS18B20 |
| LEVEL-01 nivel | — (sin pieza impresa) | Flotador horizontal montado directo en la pared frontal con su empaque y tuerca (barreno con la herramienta que trae), a ~7.5 cm del fondo, junto a la estación; el cable va directo a la entrada NIV |
| LIGHT-01 luces | `light_pod_*` | Cápsula pequeña para la interfaz del botón de la lámpara (PCB por medir) |
| TEMP-A exterior | — (usar modelo descargado) | DS18B20 Solar Shield V2 (Thingiverse 2553127, CC BY): `Base_front/Rear`, `Cap`, `Wall_Mount` |
| LUX | — (usar modelo descargado) | BH1750 housing (Thingiverse 5818208, CC BY): `Base` + `Dome`, domo blanco/translúcido |
| DOSE-01 | pendiente de decisión | Ver sección Dosificación |
| Probetas | `coupon_fit`, `coupon_rail` | Imprimir primero: riel, barreno PG9, insertos 3.9/4.0/4.2, ranura de junta |

Todas las piezas caben en la K1C (220×220×250); la mayor es `station_body`
(148×91×235 mm, impresa de pie). `build.py` detiene la entrega si una pieza no cabe o el
sólido es inválido.

## Arquitectura física

- **Estación "Hoja" (cambio 30/10)**: la fuente y la electrónica van juntas,
  colgadas del depósito como los demás módulos. Una sola caja de 148×91×235 mm
  (más 16 mm de tapa) con dos cámaras separadas por un tabique:
  - **Atrás, contra el depósito**: la fuente vertical (197×130×40), con los
    bornes abajo. Se ventila por convección: entra aire por burbujas de 4–5 mm
    en el piso y sale por burbujas en los costados, arriba. Su único cable
    externo es el de corriente de pared, por el piso.
  - **Adelante, sellada con junta TPU**: la electrónica sobre el tabique, dentro
    del contorno de la hoja. Los 24 V pasan por el tabique, sin cable visible.
  - **Tapa hoja**: contorno con la punta hacia arriba (pendientes ≥46°, por eso
    el cuerpo se imprime de pie sin soportes). Cinco tornillos M3 fuera de la
    junta, ocultos bajo tapones de TPU. Conducto de luz en PETG transparente
    para el LED de estado del ESP32.
  - **Piezas**: 6 diseños frente a 9 del arreglo anterior (principal, torre,
    capuchón, base y placas).
- **Puertos**: sensores por el piso de la estación (AQUA, NIV, LUX, TEX, AUX),
  potencia por el costado derecho (BOMBA, LUZ, DOSIS) y corriente de pared por
  el piso de la cámara trasera. El USB del ESP32 se usa con la tapa abierta
  (menos aberturas que sellar). Todos con **PG9 IP68 (cable 4–8 mm, ya comprados)**,
  barreno 15.5 mm y separación de 26 mm para girar la llave. El conector
  automotriz de 14 vías es cable-a-cable: cada cable sale por PG9 y termina en
  un pigtail corto con el conector; las cavidades sin usar llevan tapón ciego.
  Excepción: la sonda de pH entra con su BNC por un pasacables TPU partido
  (Ø16.5); alternativa: pasamuros BNC hembra-hembra. Los cables de sonda miden
  3–4 mm, por debajo del mínimo del PG9 (4 mm): llevan `aqua_cable_sleeve`,
  funda TPU partida que los lleva a 5.5 mm dentro del prensaestopas.
- **AQUA** propone **un solo cable de 7–8 hilos** a la estación (5 V, 3.3 V,
  GND, PO pH, señal TDS, TDS conmutado, DATA DS18B20) en vez de tres
  conectores. Si se prefieren conectores separados, cambiar `FRONT_PORTS` en
  `station.py`.
- **Depósito** (medido, aprox.): 580×480 mm, cuerpo de 330 mm
  y tapa de 10 mm, esquinas redondeadas, torre de 6" al centro y una pinza de
  cierre al centro de cada lado. La tapa asienta en un borde de 10×10 mm que
  **no** se usa para colgar: un gancho quedaría entre la tapa y el sello.
- **Dónde va cada módulo** (plano `cad/out/preview/lid_layout.png`):
  portasondas en la tapa (barreno Ø51, centro +175/−95 mm desde el centro, a
  63 mm de la torre). En la pared frontal, sin tapar la pinza central: la
  estación a la izquierda (15 mm bajo el borde, 8 cm sobre el piso), el
  flotador de nivel al centro-izquierda a 7.5 cm del fondo y AQUA a la derecha.
  La estación cuelga de una placa con dos rieles atornillada a la pared del
  depósito con M4 y arandela ancha (≈1.5 kg con la fuente; no usar solo VHB).
  Al abrir la tapa del depósito, los cables de sonda (largos) dan la holgura.
  Se supone la torre centrada; si no lo está, conservar las mismas holguras.
- **Montaje universal**: todos los módulos llevan atrás una ranura hembra
  cola de milano (14→20 mm, 5 mm) abierta hacia abajo; se cuelgan deslizando
  sobre una placa con rieles macho. Se usan placas planas; el gancho
  (`hook=True`) queda disponible en código, sin uso en este depósito.
- **Portasondas "nenúfar"**: placa Ø104 que bloquea la luz del agujero
  (menos algas), collar centrador en el agujero de la tapa, tres fundas
  paralelas unidas por un alma triangular y arandelas TPU partidas que
  permiten ajustar la profundidad de cada sonda.

## Principios de diseño aplicados

| Principio | Dónde |
|---|---|
| Lenguaje orgánico con sentido | Estación con tapa hoja, cápsulas guijarro, nervaduras de hoja, ventilas en racimo de burbujas (Frutiger Aero), portasondas nenúfar |
| Sellado y tornillos ocultos | Junta TPU en ranura; M3 fuera de la junta, ocultos bajo tapones TPU (estación) o desde abajo en pétalos (cápsulas) |
| Agua: goteo hacia afuera | Puertos al frente con bucle de goteo, falda que cubre ventilas, sin aberturas hacia arriba |
| Separación eléctrica y térmica | Fuente ventilada en cámara trasera / electrónica sellada adelante; 24 V internos; analógico a la izquierda, potencia a la derecha |
| A prueba de errores (poka-yoke) | Lados distintos por tipo de puerto, etiquetas grabadas, AQUA PG9 y pH Ø16 de tamaño distinto |
| Tolerancia a variantes | Cunas perimetrales con puentes para cintillo, sin depender de barrenos (vendedores reportan 51–62 mm para XL4015) |
| Mantenimiento con una herramienta | Solo tornillos M3 + insertos térmicos; tapas removibles sin desconectar; módulos deslizan a una mano |
| Ergonomía y semántica | Separación de 26 mm entre puertos (llave PG9); sensores abajo, potencia al costado; la punta de la hoja indica arriba |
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
Agujero del portasondas fijado por diseño: sierra copa 2" (51 mm).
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
`INSERT_D`, `PORT_D` → `aqua_holder` y arandelas con sondas reales → cápsulas →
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
