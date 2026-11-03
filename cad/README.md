# CAD paramétrico HydroMate (CadQuery)

Modelos 3D como código: cada medida vive en `hydromate_cad/params.py` y todas
las piezas se regeneran desde ahí. Diseño, criterios y pendientes en
[`docs/DESIGN_3D.md`](../docs/DESIGN_3D.md).

## Preparar (una vez, sin instalación global)

```bash
python -m venv .venv
.venv/Scripts/python -m pip install cadquery matplotlib shapely pyvista
```

Probado con Python 3.13, CadQuery 2.8.0 y matplotlib 3.11 en Windows 11.

## Generar

```bash
.venv/Scripts/python build.py               # todo (~10 min)
.venv/Scripts/python build.py aqua coupon   # solo piezas cuyo nombre contiene el filtro
.venv/Scripts/python build.py --no-render   # sin PNG
```

Produce `out/stl/*.stl` (imprimir), `out/step/*.step` (abrir/editar en
FreeCAD, Fusion u Onshape), `out/preview/*.png` y `out/REPORT.md` (tamaño,
masa, si cabe en la K1C y supuestos por medir). `out/` es reproducible.

## Estructura

| Archivo | Qué contiene |
|---|---|
| `params.py` | Impresora, holguras, puertos, componentes y medidas por validar |
| `common.py` | Contorno superelipse, puertos en pared curva, riel cola de milano, cunas, grabados |
| `enclosure.py` | Cuerpo sellado, tapa domo, junta TPU, ranuras traseras |
| `station.py` | Estación "Hoja": cuerpo de dos cámaras (fuente + electrónica), tapa hoja, junta, tapones y conducto de luz |
| `pods.py` | Cápsulas AQUA-01 y LIGHT-01, pasacables partido del pH |
| `parts.py` | Portasondas, arandelas TPU, placas de montaje, funda de cable, probetas |
| `render.py` | Vista previa PNG sin interfaz gráfica |
| `scene.py` | Depósito con todos los módulos colocados (`scene_full.png`) |
| `brand.py` | Símbolo de la marca como polígonos; se graba en la tapa de la estación |
| `conectores.py` | Superseal como cajas: `python -m hydromate_cad.conectores` comprueba que ninguna toma choque (todo debe dar 0) |
| `sensores.py` | Sondas, sensores comprados y trazado de cables, solo para renders |
| `torre.py` | Torre PVC 6" con 9 repisas y netpots de 3" (solo para escenas) |
| `luces.py` | Anillo de luces: abrazadera con 4 casquillos, ranura de cables y empalme |
| `cableado.py` | Asignación de pines de la dosificación (ESP32 → DOSIS/LUZ → Ethernet → servos), cables internos y diagrama |
| `dosis.py` | DOSE-01: base con paneles para las válvulas pinch, repisa, frascos impresos y tapas |
| `presentacion.py` | Renders de presentación con colores de marca: `python -m hydromate_cad.presentacion` → `out/presentacion/` |
| `layouts.py`, `lid_layout.py` | Planos 2D: interior de cada módulo, riel y barrenos de la tapa |
