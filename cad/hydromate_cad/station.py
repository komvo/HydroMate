"""STATION-01 "Hoja": fuente de 24 V y electrónica en una sola estación.

Dos cámaras separadas por un tabique:
- atrás (contra el depósito): fuente vertical, ventilada por convección
  (entra aire por el piso, sale por los costados arriba). Única conexión
  externa de potencia: el cable de CA por el piso.
- adelante: electrónica sellada con junta TPU. Los 24 V pasan por el tabique,
  sin cable visible. Sensores salen por el piso; potencia por el costado.
La tapa es una hoja con la punta hacia arriba: sus pendientes ≥46° permiten
imprimir el cuerpo de pie sin soportes. Tornillos ocultos bajo tapones TPU.
Origen: centro del piso. Frente = -Y, pared del depósito = +Y.
"""
import cadquery as cq

from . import common as C
from . import enclosure as E
from . import params as P

PSU_L, PSU_W, PSU_T = P.size("psu")       # 197 alto, 130 ancho, 40 espesor
T = P.WALL
WO, R_PLAN = PSU_W + 16, 14.0              # ancho exterior y radio vertical
TERM = 30.0                                 # bornes de la fuente (abajo)
H = T + TERM + PSU_L + 5                    # 235
PSU_D = PSU_T + 4                           # cámara de la fuente
ELEC_D = 32.0                               # cámara electrónica
D = T + PSU_D + T + ELEC_D + T              # 85
Y_BACK, Y_FRONT = D / 2, -D / 2
Y_DIV = Y_FRONT + T + ELEC_D                # cara frontal del tabique
Y_ELEC = (Y_FRONT + T + Y_DIV) / 2          # centro de la cámara electrónica
Y_PSU = (Y_DIV + T + Y_BACK - T) / 2
X_IN = WO / 2 - T

# Abertura en forma de hoja (plano XZ): ancho 120, recta hasta z=110, punta ≈193.
OPEN_W, OPEN_Z0, OPEN_Z1 = 120.0, 14.0, 110.0
ARCH = ((22, 60), (22, 52), (16, 46))       # (dx, ángulo) de cada tramo de la punta
COVER_OFF, SCREW_OFF = 13.0, 6.5
SLOT_XS = (-40.0, 40.0)
FRONT_PORTS = [("AQUA", P.PORT_D), ("NIV", P.PORT_D), ("LUX", P.PORT_D),
               ("TEX", P.PORT_D), ("AUX", P.PORT_D)]
SIDE_PORTS = [("BOMBA", P.PORT_D), ("LUZ", P.PORT_D), ("DOSIS", P.PORT_D)]
SIDE_ZS = (30.0, 56.0, 82.0)
DC_PASS = (-30.0, 22.0)                     # paso de 24 V por el tabique (x, z)
MAINS_XY = (-40.0, None)                    # PG9 de CA en el piso de la fuente
LIGHT_Z = 168.0                              # conducto de luz del LED de estado


def _leaf_pts():
    import math
    pts = [(-OPEN_W / 2, OPEN_Z0), (OPEN_W / 2, OPEN_Z0), (OPEN_W / 2, OPEN_Z1)]
    x, z = OPEN_W / 2, OPEN_Z1
    for dx, ang in ARCH:
        x, z = x - dx, z + dx * math.tan(math.radians(ang))
        pts.append((max(x, 0.0), z))
    right = pts[2:]
    left = [(-px, pz) for px, pz in reversed(right[:-1])]
    return pts[:2] + right + left


def _leaf(off, z0, h):
    """Sólido de hoja en coordenadas locales (u=x, v=z, w=-y), w de z0 a z0+h."""
    wp = cq.Workplane("XY").workplane(offset=z0).polyline(_leaf_pts()).close()
    wp = wp.offset2D(-3.0, "arc").offset2D(3.0 + off, "arc")
    return wp.extrude(h)


def _to_front(wp):
    """Local (u, v, w) → global: u=x, v=z, w hacia el frente desde la cara frontal."""
    return wp.rotate((0, 0, 0), (1, 0, 0), 90).translate((0, Y_FRONT, 0))


def _screw_pts():
    """Puntos de tornillo sobre el contorno de la hoja desplazado SCREW_OFF."""
    x = OPEN_W / 2 + SCREW_OFF
    return [(-x, OPEN_Z0 + 8), (x, OPEN_Z0 + 8), (-x, OPEN_Z1 - 4), (x, OPEN_Z1 - 4),
            (0.0, _leaf_pts()[5][1] + SCREW_OFF + 1)]


def _rounded_box(w, d, h, r, z0=0.0, y0=0.0):
    return (cq.Workplane("XY").workplane(offset=z0).center(0, y0)
            .sketch().rect(w, d).vertices().fillet(r).finalize().extrude(h))


def body():
    out = _rounded_box(WO, D, H, R_PLAN)
    out = C.safe_fillet(out, ">Z", 10.0)
    out = out.edges("<Z").chamfer(1.0)
    # cámaras
    out = out.cut(_rounded_box(2 * X_IN, PSU_D, H - 2 * T, R_PLAN - T, T, Y_PSU))
    out = out.cut(_rounded_box(2 * X_IN, ELEC_D, H - 2 * T, R_PLAN - T, T, Y_ELEC))
    # abertura de hoja, ranura de junta y tornillos ocultos (fuera de la junta)
    out = out.cut(_to_front(_leaf(0, -T - 1, T + 2)))
    mid = 3.1
    out = out.cut(_to_front(_leaf(mid + P.GROOVE_W / 2, -P.GROOVE_D, P.GROOVE_D + 1)
                            .cut(_leaf(mid - P.GROOVE_W / 2, -P.GROOVE_D - 1, P.GROOVE_D + 3))))
    for u, v in _screw_pts():
        boss = cq.Workplane("XY").workplane(offset=-T - 6).center(u, v).circle(4.5).extrude(6.01)
        out = out.union(_to_front(boss))
        hole = cq.Workplane("XY").workplane(offset=-T - 6).center(u, v).circle(P.INSERT_D / 2).extrude(T + 6.1)
        out = out.cut(_to_front(hole))
    # fuente: apoyos bajo las esquinas y paso de 24 V por el tabique
    for sx in (-1, 1):
        out = out.union(cq.Workplane("XY").box(14, PSU_D, TERM, centered=(True, True, False))
                        .translate((sx * (PSU_W / 2 - 7), Y_PSU, T - 0.01)))
    out = out.cut(cq.Workplane("XZ").center(*DC_PASS).circle(8).extrude(-Y_DIV - 4, both=True)
                  .intersect(cq.Workplane("XY").box(40, T + 2, 40).translate((DC_PASS[0], Y_DIV + T / 2, DC_PASS[1]))))
    # puertos: sensores por el piso (abajo), potencia por el costado derecho
    for (_, d), x in zip(FRONT_PORTS, _front_xs()):
        boss, hole = C.port_boss("z", (x, Y_ELEC, 0), d, T + 4, P.PORT_BOSS_D)
        out = out.union(boss).cut(hole)
    for (_, d), z in zip(SIDE_PORTS, SIDE_ZS):
        boss, hole = C.port_boss("x", (WO / 2 + 1.5, Y_ELEC, z), d, T + 3.5, P.PORT_BOSS_D)
        out = out.union(boss).cut(hole)
    boss, hole = C.port_boss("z", (MAINS_XY[0], Y_PSU, 0), P.PORT_D, T + 4, P.PORT_BOSS_D)
    out = out.union(boss).cut(hole)
    # ventilación de la fuente: burbujas en el piso (entrada) y costados arriba (salida)
    for x, y, d in C.bubbles(5, (-5, 58), (Y_PSU - 16, Y_PSU + 16), (4.0, 5.0), n=18, gap=2.0):
        out = out.cut(cq.Workplane("XY").center(x, y).circle(d / 2).extrude(T + 2).translate((0, 0, -1)))
    for y, z, d in C.bubbles(9, (Y_PSU - 15, Y_PSU + 15), (H - 70, H - 18), (5.0, 8.0), n=12):
        out = out.cut(cq.Workplane("YZ").center(y, z).circle(d / 2).extrude(WO / 2 + 2, both=True))
    # soportes de tarjetas sobre el tabique (de pie, mirando al frente)
    for key, (x, z), rot in _layout():
        frame = C.board_cradle(P.size(key), (0, 0), 0, rot)
        frame = frame.rotate((0, 0, 0), (1, 0, 0), 90).translate((x, Y_DIV + 0.01, z))
        out = out.union(frame)
    # ranuras de riel en la espalda
    out, _ = E.rear_slots(out, D / 2, SLOT_XS, 0, H - 20, 110, wall_in=T, proud=6.0)
    return out


def _front_xs():
    n = len(FRONT_PORTS)
    return [(i - (n - 1) / 2) * P.PORT_PITCH for i in range(n)]


def _layout():
    """(clave, (x, z) del centro, rotación) sobre el tabique; todo dentro de la hoja."""
    lay = [("bus", (0.0, 40.0), 0), ("xl4015", (0.0, 92.0), 90),
           ("ads1115", (-40.0, 60.0), 0), ("esp32", (0.0, 145.0), 0)]
    for z in (30.0, 52.0, 74.0):
        lay.append(("d4184", (40.0, z), 0))
    return lay


def cover():
    """Tapa hoja: se imprime boca abajo; cara frontal lisa con grabados."""
    h, top = 16.0, 16.0
    out = _leaf(COVER_OFF, 0, h)
    out = out.faces(">Z").edges().chamfer(6.0)
    out = C.safe_fillet(out, ">Z", 2.0)
    shell = out
    out = out.union(_leaf(-0.4, -3, 3).cut(_leaf(-2.4, -4, 5)))           # labio que centra
    out = out.cut(_leaf(-2.4, -3.1, 2.5 + 3.1))                            # hueco sobre la abertura
    cav = _leaf(COVER_OFF - 3, 2.5, h - 2.5 - 2.5).faces(">Z").edges().chamfer(4.0)
    out = out.cut(cav)
    for u, v in _screw_pts():
        out = out.union(cq.Workplane("XY").center(u, v).circle(5).extrude(top).intersect(shell))
        out = out.cut(cq.Workplane("XY").center(u, v).circle(P.M3_CLEAR / 2).extrude(top + 1))
        out = out.cut(cq.Workplane("XY").workplane(offset=top - 4.2).center(u, v)
                      .circle(P.M3_HEAD_D / 2).extrude(2.3))
        out = out.cut(cq.Workplane("XY").workplane(offset=top - 2).center(u, v).circle(4.1).extrude(3))
    # conducto de luz del LED de estado
    out = out.union(cq.Workplane("XY").center(0, LIGHT_Z).circle(4.5).extrude(top))
    out = out.cut(cq.Workplane("XY").center(0, LIGHT_Z).circle(2.6).extrude(top + 1))
    # grabados: puertos de abajo, potencia al costado, nervadura de hoja central
    for (name, _), x in zip(FRONT_PORTS, _front_xs()):
        out = out.cut(C.engrave(name, top, x, OPEN_Z0 + 6, size=4.2))
    for (name, _), z in zip(SIDE_PORTS, SIDE_ZS):
        out = out.cut(C.engrave(name, top, OPEN_W / 2 - 6, z, size=3.8, angle=90))
    veins = C.leaf_veins(top, center=(0, 0), length=110, scale=1.0)
    out = out.cut(veins.rotate((0, 0, 0), (0, 0, 1), 90).translate((0, 102, 0)))
    return _to_front(out)


def gasket():
    mid = 3.1
    g = _leaf(mid + P.GASKET_W / 2, 0, P.GASKET_H).cut(_leaf(mid - P.GASKET_W / 2, -1, P.GASKET_H + 2))
    return g


def screw_cap():
    """Tapón TPU que oculta cada tornillo de la tapa (imprimir 5)."""
    return (cq.Workplane("XY").circle(4.0).extrude(1.8)
            .union(cq.Workplane("XY").circle(3.0).extrude(-1.2)))


def light_pipe():
    """Conducto de luz en PETG transparente para el LED del ESP32."""
    return (cq.Workplane("XY").circle(2.45).extrude(16.5)
            .union(C.safe_fillet(cq.Workplane("XY").workplane(offset=16.5).circle(4.2).extrude(1.6), ">Z", 1.2)))
