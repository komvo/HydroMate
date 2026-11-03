"""Parámetros únicos del ecosistema 3D HydroMate (mm).

Estados: CONF = medido/confirmado, REF = referencia de vendedor o modelo
descargado, MEDIR = supuesto que debe validarse con calibrador antes de imprimir
la pieza final. Cambiar aquí y reconstruir con build.py; ninguna otra pieza
debe tener números de componentes escritos a mano.
"""

# --- Impresora y material (Creality K1C, PETG/TPU) -------------------------
BED = (220.0, 220.0, 250.0)   # volumen nominal K1C
WALL = 3.0                    # pared PETG general
FLOOR = 3.0
TOL = 0.3                     # holgura deslizante por lado
N_SHAPE = 4.0                 # exponente de la superelipse: 2 = elipse, 4 = "squircle"

# Inserto roscado M3 por calor (hueco PETG) y tornillos M3 de cierre.
INSERT_D, INSERT_DEPTH = 4.0, 6.0
M3_CLEAR, M3_HEAD_D, M3_HEAD_H = 3.4, 6.5, 2.2

# Junta TPU 95A en ranura: sobresale ~25 % para compresión.
GROOVE_W, GROOVE_D = 2.2, 1.8
GASKET_W, GASKET_H = 1.8, 2.4

# Puertos: prensaestopas PG9 IP68 (cable 4–8 mm, ya comprados)
# con pigtail corto al conector automotriz sellado de 14 vías (cable a cable).
PORT_D = 15.5          # REF PG9: rosca 15.2 mm
PORT_BOSS_D = 23.5
PORT_PITCH = 26.0      # deja girar la llave de la tuerca PG9 (~19–20 mm)
PORT_AC_D = PORT_D

# Conector sellado tipo TE AMP Superseal 1.5 (kit de 352 piezas, IP67, paso 6 mm).
# (espesor, ancho, largo) por número de vías. REF de fichas TE; los clones del
# kit varían décimas: verificar con coupon_dock antes de imprimir la estación.
SS_FEMALE = {2: (9.3, 17.1, 32.2), 3: (9.3, 23.1, 32.2), 4: (9.3, 27.3, 32.2)}   # toma (estación)
SS_MALE = {2: (13.8, 19.8, 42.0), 3: (13.8, 25.8, 42.0), 4: (13.8, 31.8, 42.0)}   # cable del módulo
SS_OUT = 20.0          # cuánto sobresale la toma hacia afuera para que entre el macho
SLEEVE_T = 1.0         # funda TPU que sella la toma en la pared
PORT_GX16_D = 16.2     # REF barreno GX16 16 mm

# Riel universal cola de milano: misma interfaz para todos los módulos.
DOVE_W_ROOT, DOVE_W_TIP, DOVE_H = 14.0, 20.0, 5.0

# --- Componentes (largo, ancho, alto) --------------------------------------
COMP = {
    # Fuente medida 28/10 (aprox.): largo x ancho x espesor.
    "psu":     ((197.0, 130.0, 40.0), "CONF"),
    # Medidas 02/11 (aprox.): ESP32 con pines recortados, solo los que se usan.
    "esp32":   ((51.0, 23.0, 11.0), "CONF"),
    "ads1115": ((28.3, 17.8, 8.0), "REF"),
    "xl4015":  ((51.0, 21.0, 17.0), "CONF"),
    "d4184":   ((30.0, 18.0, 12.0), "CONF"),   # módulo doble MOSFET (Noyito)
    "bus":     ((30.0, 37.0, 8.0), "CONF"),    # 2 conectores tipo WAGO de 5 (30x18x8) lado a lado
    # Medidas 28/10: pH 42x33, alto total 16 con BNC;
    # TDS 42x32, conectores de 5 mm de alto.
    "ph4502c": ((42.0, 33.0, 16.0), "CONF"),
    "tds":     ((42.0, 32.0, 8.0), "CONF"),    # G2GKJ1022
    "ds_adapt": ((23.0, 20.5, 10.0), "REF"),
    "light_if": ((40.0, 30.0, 15.0), "MEDIR"),  # interfaz pulsador LIGHT-01
}
# Salientes centrados en los lados cortos (lado A, lado B), mm, medidos 28/10.
# TDS: conector grande 10, corto 8. pH: BNC 17, pines 5; componentes 12.5 alto.
OVERHANG = {"tds": (10.0, 8.0), "ph4502c": (17.0, 5.0)}

N_MOSFET = 3   # bomba 24 V, luces, reserva

# Sondas sumergidas (diámetro del cuerpo que pasa por la funda).
PROBE_D = {"ph": (12.0, "CONF"), "tds": (13.0, "CONF"), "temp": (6.0, "REF")}
CABLE_D = 3.5          # cables de sonda 3–4 mm (medido); menor que el mínimo PG9
GROMMET_T = 1.6        # espesor TPU entre sonda y funda

# --- Instalación en el depósito ---------------------------------------------
LID_HOLE_D = (51.0, "DISEÑO")  # sierra copa 2 in en la tapa del depósito
LID_T = (2.0, "DISEÑO")        # collar centrador; no crítico si la tapa es más gruesa
# Depósito 51 L medido 28/10 (aprox.), esquinas redondeadas.
# El borde donde asienta la tapa (10 alto x 10 fondo) NO se usa para colgar:
# un gancho rompería el sello. Los módulos van con placa plana en la pared.
# Alto = cuerpo 330 + tapa 10 (piso → cara superior de la tapa). Pinzas de
# cierre al centro de los 4 lados: dejar libre ±CLIP_HALF y CLIP_DROP bajo el borde.
DEPOT = ((580.0, 480.0, 340.0), "CONF")
CLIP_HALF, CLIP_DROP = 70.0, 70.0
RIM_T = (5.0, "N/A")           # solo para la placa con gancho (no recomendada)
TOWER_OD = (168.0, "REF")      # PVC 6 in; 160 si es sanitario: medir al perforar
LEVEL_FROM_FLOOR = 75.0        # nivel mínimo a 5–10 cm del fondo
# Flotador horizontal: se monta directo en la pared frontal con su empaque y
# tuerca (el barreno se hace con la herramienta que trae).
HFLOAT_X = -40.0               # pared frontal, entre la estación y la pinza central


def size(key):
    return COMP[key][0]


def pending():
    """Lista de supuestos que deben medirse antes de imprimir finales."""
    out = [f"COMP.{k} {v[0]}" for k, v in COMP.items() if v[1] == "MEDIR"]
    out += [f"PROBE_D.{k} {v[0]}" for k, v in PROBE_D.items() if v[1] == "MEDIR"]
    for name in ():
        val = globals()[name]
        if val[1] == "MEDIR":
            out.append(f"{name} {val[0]}")
    return out
