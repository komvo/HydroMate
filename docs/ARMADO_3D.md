# Armado del sistema HydroMate (piezas impresas)

Revisión 30/10/2026. Diseño en `cad/` (ver [DESIGN_3D](DESIGN_3D.md)). Ninguna
pieza se ha impreso todavía: esta guía describe el armado previsto y se ajusta
con la primera impresión. Vistas: `cad/out/preview/armado_estacion.png` y
`armado_cartucho.png`.

## 0. Antes de imprimir las piezas grandes

Imprimir `coupon_fit`, `coupon_rail` y `coupon_dock` y probar:

- El riel desliza sin forzar y sin juego lateral (`TOL`).
- El inserto M3 queda derecho (barrenos 3.9 / 4.0 / 4.2 → `INSERT_D`).
- El PG9 rosca en su barreno (`PORT_D`).
- Las tomas Superseal de 2, 3 y 4 vías entran en su funda TPU y el macho entra
  en su pozo (`SS_FEMALE`, `SS_MALE`).

Ajustar `cad/hydromate_cad/params.py`, regenerar con `build.py` y entonces imprimir.

## 1. Material y herramientas

| Comprado | Cantidad |
|---|---|
| Insertos térmicos M3 | 13 estación + 4 por cartucho + 4 luces |
| Tornillos M3 × 12 | 13 estación + 4 por cartucho + 4 luces |
| Tornillos M4 + arandela ancha + tuerca (placa a la pared del depósito) | 4 |
| Prensaestopas PG9 | 1 corriente de pared + 1 TDS + 1 temperatura |
| Kit Superseal: hembras para la estación, machos para cada módulo, terminales, sellos y tapones ciegos | según módulos |
| Cintillos chicos | ~12 |
| Silicón neutro (opcional, sellar los tornillos que atraviesan el depósito) | — |

Herramientas: cautín con punta para insertos, desarmador, pinza crimpadora para
terminales Superseal, broca escalonada o sierra copa de 25 mm, y la herramienta
de barreno del flotador.

## 2. Estación Hoja

1. **Insertos**: 5 en los refuerzos de la tapa (frente del cuerpo, por dentro
   del marco de la hoja), 2 en los postes del piso de la cámara electrónica, 4 en
   los postes de los costados y 2 en las paredes de `station_psu_base`.
2. **Fuente** (cámara trasera, se arma por abajo):
   1. Pasar el cable de corriente de pared por el PG9 de `station_psu_base` y
      conectarlo a los bornes de la fuente (fase, neutro y tierra).
   2. Conectar a la salida de 24 V dos cables con largo suficiente para llegar
      al bus de la cámara electrónica.
   3. Subir la fuente por la abertura inferior, con los bornes abajo, pasando
      los cables de 24 V por el paso del tabique hacia la cámara electrónica.
   4. Cerrar con `station_psu_base` (sus apoyos sostienen la fuente) y fijarla
      con 2 M3 por los costados.
3. **Electrónica** (por la abertura de la hoja): sujetar con cintillos en sus
   marcos del tabique el bus con fusible, el XL4015, los MOSFET, el ADS1115 y el
   ESP32. Conectar los 24 V al bus y ajustar el XL4015 a 5 V antes de conectar
   el ESP32.
4. **Tomas**:
   1. Crimpar cada arnés interior en su hembra Superseal, con sus sellos.
   2. Colocar la funda TPU (`dock_sleeve_2/3/4`) en cada hueco, con el labio
      hacia adentro.
   3. Empujar la hembra desde adentro a través de la funda hasta que sobresalga.
   4. Atornillar el peine correspondiente (`station_clamp_floor` abajo y
      `station_clamp_side` en cada costado) para que no se hunda al conectar.
   5. Las tomas que no se usen llevan el tapón ciego del kit.
   - Abajo: pH, TDS, T AG (cartuchos). Izquierda: NIV, LUX, T EX.
     Derecha: BOMBA, LUZ, DOSIS.
5. **Cerrar**: junta TPU en la ranura del frente, tapa hoja (solo entra en una
   posición), 5 tornillos M3 desde el frente y los 5 tapones TPU encima.
   Presionar el conducto de luz transparente en su orificio, sobre el LED del
   ESP32.
6. **Montar**: atornillar `station_mount` a la pared frontal del depósito, a la
   izquierda (M4 + arandela ancha; sellar con silicón si atraviesa la pared por
   debajo del nivel del agua). Bajar la estación sobre los rieles hasta el tope.

## 3. Cartuchos de sensor (pH, TDS, temperatura del agua)

1. 4 insertos en los pétalos de la tapa.
2. Placa en su marco del piso, sujeta con cintillos (pH: el BNC hacia el frente).
3. Crimpar los 3 cables de la placa (GND, 5 V, señal) en el **macho** Superseal
   con sus sellos. Colocar la funda TPU (`cart_male_sleeve_3`) y meter el macho
   desde arriba en el collar de la tapa hasta que asiente en el reborde inferior.
4. Sonda: pH por el pasacables partido (el BNC no tiene que pasar por él); TDS y
   temperatura por PG9 con `cable_sleeve` (cables de 3–4 mm).
5. Calibrar la placa de pH antes de cerrar (tiene dos potenciómetros).
6. Junta en la ranura, tapa encima y 4 M3 desde abajo por los pétalos.
7. Enchufar desde abajo en su toma de la estación hasta el clic. Para quitarlo:
   presionar la pestaña del conector y jalar hacia abajo.

## 4. En el depósito

1. **Collares**: barrenos de 25 mm en la tapa (x = +120, +175, +230;
   y = −110 mm desde el centro, ver `lid_layout.png`). Colocar cada collar y
   pasar su sonda con la arandela TPU partida a la profundidad deseada.
2. **Flotador de nivel**: barreno en la pared frontal, a ~7.5 cm del fondo,
   entre la estación y la pinza central. Empaque por dentro y tuerca por fuera.
   Su cable termina en un macho de 2 vías a la toma NIV.
3. **Luz y temperatura exterior**: sus cables, con macho de 4 y 3 vías, a las
   tomas LUX y T EX del costado izquierdo.
4. **Potencia**: bomba, luces y dosificación a las tomas del costado derecho.
5. Formar un bucle de goteo en cada cable antes de que suba a su toma.

## 5. Primeras pruebas

- Llenar el depósito sin electrónica y revisar fugas del flotador y de los
  tornillos de la placa (unas horas).
- Encender sin cartuchos: medir 5 V en el bus y revisar que la luz de estado
  se vea.
- Conectar un cartucho a la vez y verificar su lectura.
- Con carga real, medir la temperatura de la cámara de la fuente durante 1–2 h
  (el PETG se deforma cerca de 70 °C).
