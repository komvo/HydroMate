# Piezas impresas (STL)

Todas salen de `cad/build.py` en `cad/out/stl/` (y STEP en `cad/out/step/`).
Caben en la Creality K1C (220 × 220 × 250). La orientación de impresión de cada
una está en la tercera columna de `PARTS` en `build.py`.

## Estación "Hoja" (fuente y electrónica)

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `station_body` | 1 | PETG | Colgada en la pared frontal del depósito, por fuera | Cuerpo de dos cámaras: atrás la fuente de 24 V (ventilada), adelante la electrónica sellada. Lleva las tomas Superseal del piso y de los costados, las viseras, los soportes de las placas y el logo grabado |
| `station_cover` | 1 | PETG | Frente de `station_body` | Tapa con forma de gota-hoja del logo; cierra la cámara electrónica sobre la junta con 5 tornillos M3 |
| `station_gasket` | 1 | TPU 95A | Ranura alrededor de la abertura de `station_body` | Junta que sella la tapa contra el cuerpo |
| `station_screw_cap` | 5 | TPU 95A | Sobre cada tornillo de la tapa | Tapón que oculta el tornillo y evita que entre agua por el barreno |
| `station_light_pipe` | 1 | PETG transparente | Barreno de la tapa, frente al LED del ESP32 | Conducto que lleva la luz de estado del ESP32 hacia afuera |
| `station_psu_base` | 1 | PETG | Abajo de la cámara de la fuente | Base removible: sostiene la fuente, lleva el prensaestopas PG9 del cable de CA y la entrada de aire |
| `station_mount` | 1 | PETG | Atornillada a la pared del depósito (M4) | Placa con 2 rieles cola de milano donde se desliza y cuelga la estación |
| `station_clamp_floor` | 1 | PETG | Dentro del cuerpo, sobre las 3 tomas del piso | Peine que aprieta por detrás las hembras pH, TDS y T AG |
| `station_clamp_side` | 2 | PETG | Dentro del cuerpo, uno por costado | Peine que aprieta por detrás las hembras de cada costado |
| `dock_sleeve_2` | 2 | TPU 95A | Tomas BOMBA y NIV | Funda que sella la hembra de 2 vías en su hueco de la pared |
| `dock_sleeve_3` | 6 | TPU 95A | Tomas LUZ, LUCES, T EX, pH, TDS y T AG | Igual, para hembras de 3 vías |
| `dock_sleeve_4` | 2 | TPU 95A | Tomas DOSIS y LUX | Igual, para hembras de 4 vías |

## Cartuchos de sensores (se enchufan abajo de la estación)

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `cart_ph_body` | 1 | PETG | Toma "pH" del piso de la estación | Caja de la placa PH-4502C; la sonda entra por el frente |
| `cart_ph_lid` | 1 | PETG | Arriba de `cart_ph_body` | Tapa con el macho Superseal fijo que se enchufa a la estación |
| `cart_ph_gasket` | 1 | TPU 95A | Entre cuerpo y tapa del cartucho pH | Junta del cartucho |
| `cart_ph_split_grommet` | 1 | TPU 95A | Entrada de la sonda de pH | Pasacables partido para el cable con BNC (no pasa por un PG9) |
| `cart_tds_body` | 1 | PETG | Toma "TDS" | Caja de la placa TDS |
| `cart_tds_lid` | 1 | PETG | Arriba de `cart_tds_body` | Tapa con el macho Superseal |
| `cart_tds_gasket` | 1 | TPU 95A | Cartucho TDS | Junta |
| `cart_temp_body` | 1 | PETG | Toma "T AG" | Caja del adaptador del DS18B20 del agua |
| `cart_temp_lid` | 1 | PETG | Arriba de `cart_temp_body` | Tapa con el macho Superseal |
| `cart_temp_gasket` | 1 | TPU 95A | Cartucho de temperatura | Junta |
| `cart_male_sleeve_3` | 3 | TPU 95A | Macho de cada cartucho | Funda que sella el macho en su collar de la tapa |
| `cable_sleeve` | 2 | TPU 95A | Prensaestopas PG9 de TDS y temperatura | Engruesa el cable de 3–4 mm de la sonda al rango que sella el PG9 (4–8 mm) |

## Sondas en la tapa del depósito

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `collar_ph` | 1 | PETG | Barreno de 1" en la tapa del depósito | Collar "brote" que se atornilla sobre la tapa y guía la sonda de pH hacia el agua |
| `collar_tds` | 1 | PETG | Igual | Guía de la sonda TDS |
| `collar_temp` | 1 | PETG | Igual | Guía del DS18B20 del agua |
| `grommet_ph` | 1 | TPU 95A | Dentro de `collar_ph` | Arandela partida que abraza la sonda (0.2 mm de interferencia) y la sostiene a su altura |
| `grommet_tds` | 1 | TPU 95A | Dentro de `collar_tds` | Igual |
| `grommet_temp` | 1 | TPU 95A | Dentro de `collar_temp` | Igual |

## Dosificación (sobre la tapa del depósito)

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `dose_base` | 1 | PETG | Atornillada a la tapa del depósito | Placa con los paneles de las 4 válvulas pinch SG90 y la grapa del cable Ethernet |
| `dose_shelf` | 1 | PETG | Sobre `dose_base` | Repisa con 4 cunas para los frascos |
| `dose_bottle` | 4 | PETG | En cada cuna de `dose_shelf` | Frasco de una pieza (A, B, pH+ y pH−) con embudo y espiga para la manguera de silicona |
| `dose_bottle_lid` | 4 | PETG | Arriba de cada frasco | Tapa que solo se apoya, con ventila |

Las válvulas pinch son el modelo de Thingiverse 5367793 (CC BY-NC): se descargan
de ahí y no se suben al repositorio.

## Luces de la torre

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `light_ring` | 1 | PETG | Arriba de la torre de PVC, abajo de la tapa de la torre | Abrazadera partida (1 tornillo M3) con 4 casquillos para los brazos de la lámpara, ranura interior para los cables y caja de control para las placas del clip |
| `light_ring_lid` | 1 | PETG | Sobre la caja de control del anillo | Tapa de la caja de control (2 tornillos M3) |

## Probetas (imprimir primero)

| STL | Cant. | Material | Dónde va | Función |
|---|---|---|---|---|
| `coupon_fit` | 1 | PETG | — | Prueba de holguras, insertos M3 y ranura de junta; con ella se ajusta `TOL` |
| `coupon_rail` | 1 | PETG | — | Prueba del riel cola de milano contra `station_mount` |
| `coupon_dock` | 1 | PETG | — | Prueba de las tomas Superseal de 2, 3 y 4 vías antes de imprimir la estación |

## Pieza que ya no se usa

| STL | Estado |
|---|---|
| `light_pod_body`, `light_pod_lid`, `light_pod_gasket` | Cápsula LIGHT-01 para la interfaz del botón de la lámpara. Quedó reemplazada por el anillo de luces y su caja de control (D72, D73); la toma LUZ ahora lleva pH Up/Down (D70). No imprimir. |
