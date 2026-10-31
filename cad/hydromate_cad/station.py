"""STATION-01 "Hoja": fuente de 24 V y electrónica en una sola estación.

Dos cámaras separadas por un tabique:
- atrás (contra el depósito): fuente vertical, ventilada por convección
  (entra aire por el piso, sale por los costados arriba). Única conexión
  externa de potencia: el cable de CA por el piso.
- adelante: electrónica sellada con junta TPU. Los 24 V pasan por el tabique,
  sin cable visible. Tomas Superseal integradas: sensores en el piso,
  potencia en el costado; cada módulo se conecta con su cable fijo.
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
TERM = 22.0                                 # sobre el piso interior; + zócalo = 44 para bornes
H = T + TERM + PSU_L + 2                    # cubierta: de z=0 (cubierta inferior) a la tapa
PLINTH = 24.0                               # zócalo con pozos para las tomas del piso
FLOOR_OUT = 22.0                            # la toma del piso baja 22 mm dentro de su pozo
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
# Tomas Superseal hembra integradas: (etiqueta, vías). Cada módulo trae su cable
# fijo con el macho. Sensores por el piso; potencia por el costado derecho.
# Abajo: cartuchos de sensor (placa adentro, macho fijo). Costado izquierdo:
# sensores que llegan por cable. Costado derecho: potencia.
SENSOR_DOCKS = [("pH", 3), ("TDS", 3), ("T AG", 3)]
LEFT_DOCKS = [("NIV", 2), ("LUX", 4), ("T EX", 3)]
SIDE_DOCKS = [("BOMBA", 2), ("LUZ", 3), ("DOSIS", 4)]
DOCK_PITCH = 52.0
HOOD = 16.0                                 # protector: cubre 16 de los 20 mm de la toma
SIDE_ZS = (34.0, 56.0, 78.0)
PLUG_IN = P.SS_FEMALE[3][2] - FLOOR_OUT     # parte de la toma del piso dentro de la caja
SIDE_IN = P.SS_FEMALE[3][2] - P.SS_OUT
DC_PASS = (-30.0, 22.0)                     # paso de 24 V por el tabique (x, z)
MAINS_Z = -11.0                             # PG9 de CA en la base de la fuente (costado izq.)
BASE_SCREW_Z = -12.0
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
    out = _rounded_box(WO, D, H + PLINTH, R_PLAN, -PLINTH)
    out = C.safe_fillet(out, ">Z", 10.0)
    out = out.edges("<Z").chamfer(1.0)
    # cámaras: la de la fuente baja hasta el zócalo; la electrónica tiene cubierta en z=0
    # cámara de la fuente abierta por abajo: la fuente entra desde ahí y la cierra psu_base()
    out = out.cut(_rounded_box(2 * X_IN, PSU_D, H + PLINTH - T + 1, R_PLAN - T, -PLINTH - 1, Y_PSU))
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
    # paso de 24 V por el tabique
    out = out.cut(cq.Workplane("XZ").center(*DC_PASS).circle(8).extrude(-Y_DIV - 4, both=True)
                  .intersect(cq.Workplane("XY").box(40, T + 2, 40).translate((DC_PASS[0], Y_DIV + T / 2, DC_PASS[1]))))
    # tomas del piso para cartuchos: pozos abiertos abajo; la toma queda 2 mm adentro
    for (_, n), x in zip(SENSOR_DOCKS, _dock_xs()):
        mt, mw, _ = P.SS_MALE[n]
        well = C._rrect(mt + 1.4, mw + 1.4, PLINTH + 1, 2.0, -PLINTH - 1).translate((x, Y_ELEC, 0))
        _, pocket = C.dock(n, T)
        out = out.cut(well).cut(_floor(pocket, x))
    # tomas de los costados: sobresalen 20 mm con visera a 45° encima
    for docks, sx in ((SIDE_DOCKS, 1), (LEFT_DOCKS, -1)):
        for (_, n), z in zip(docks, SIDE_ZS):
            _, pocket = C.dock(n, T)
            out = out.cut(_side(pocket, z, sx))
            ft, fw, _ = P.SS_MALE[n]
            visor = (cq.Workplane("XZ").polyline([(0, 0), (20, 0), (0, 20)]).close()
                     .extrude(fw / 2 + 3, both=True))
            if sx < 0:
                visor = visor.mirror("YZ")
            out = out.union(visor.translate((sx * (WO / 2 - 0.01), Y_ELEC, z + ft / 2 + 1.5)))
    # postes con inserto para los peines que sujetan las tomas
    for sx in (-1, 1):
        x = sx * FLOOR_POST
        out = out.union(cq.Workplane("XY").box(9, 9, PLUG_IN - T, centered=(True, True, False))
                        .translate((x, Y_ELEC, T - 0.01)))
        out = out.cut(cq.Workplane("XY").workplane(offset=PLUG_IN - P.INSERT_DEPTH + 0.5)
                      .center(x, Y_ELEC).circle(P.INSERT_D / 2).extrude(10))
        xw = WO / 2 - T
        for sz in (-1, 1):
            z = SIDE_MID + sz * SIDE_POST
            post = (cq.Workplane("XY").box(SIDE_IN - T, 9, 9, centered=(False, True, True))
                    .translate((xw - (SIDE_IN - T) + 0.01, Y_ELEC, z)))
            hole = (cq.Workplane("YZ").workplane(offset=xw - (SIDE_IN - T) - 1).center(Y_ELEC, z)
                    .circle(P.INSERT_D / 2).extrude(P.INSERT_DEPTH + 1))
            if sx < 0:
                post, hole = post.mirror("YZ"), hole.mirror("YZ")
            out = out.union(post).cut(hole)
    # paso del prensaestopas de CA (montado en la base de la fuente) y tornillos de la base
    out = out.cut(cq.Workplane("YZ").workplane(offset=-WO / 2 - 1).center(Y_PSU, MAINS_Z)
                  .circle(P.PORT_BOSS_D / 2 + 0.5).extrude(T + 2))
    for sx in (-1, 1):
        out = out.cut(cq.Workplane("YZ").workplane(offset=-WO / 2 - 1).center(Y_PSU + 12, BASE_SCREW_Z)
                      .circle(P.M3_CLEAR / 2).extrude(T + 2).mirror("YZ") if sx > 0 else
                      cq.Workplane("YZ").workplane(offset=-WO / 2 - 1).center(Y_PSU + 12, BASE_SCREW_Z)
                      .circle(P.M3_CLEAR / 2).extrude(T + 2))
    # ventilación de la fuente: entra abajo por los costados y sale arriba (chimenea)
    for y, z, d in C.bubbles(5, (Y_PSU - 15, Y_PSU + 15), (6.0, 26.0), (4.0, 6.0), n=8):
        out = out.cut(cq.Workplane("YZ").center(y, z).circle(d / 2).extrude(WO / 2 + 2, both=True))
    for y, z, d in C.bubbles(9, (Y_PSU - 15, Y_PSU + 15), (H - 70, H - 18), (5.0, 8.0), n=12):
        out = out.cut(cq.Workplane("YZ").center(y, z).circle(d / 2).extrude(WO / 2 + 2, both=True))
    # soportes de tarjetas sobre el tabique (de pie, mirando al frente)
    for key, (x, z), rot in _layout():
        frame = C.board_cradle(P.size(key), (0, 0), 0, rot)
        frame = frame.rotate((0, 0, 0), (1, 0, 0), 90).translate((x, Y_DIV + 0.01, z))
        out = out.union(frame)
    # ranuras de riel en la espalda
    out, _ = E.rear_slots(out, D / 2, SLOT_XS, -PLINTH, H + PLINTH - 20, 110, wall_in=T, proud=6.0)
    return out


def _dock_xs():
    n = len(SENSOR_DOCKS)
    return [(i - (n - 1) / 2) * DOCK_PITCH for i in range(n)]


def _floor(wp, x):
    """Marco local de toma → cubierta de la cámara electrónica (z=0, hacia abajo)."""
    return wp.rotate((0, 0, 0), (1, 0, 0), 180).translate((x, Y_ELEC, 0))


def _side(wp, z, sx=1):
    """Marco local de toma → costado derecho (sx=1) o izquierdo (sx=-1)."""
    return wp.rotate((0, 0, 0), (0, 1, 0), 90 * sx).translate((sx * WO / 2, Y_ELEC, z))


FLOOR_POST = 66.0                           # postes de los peines (cabe dentro de x=±70)
SIDE_MID = 56.0
SIDE_POST = 39.0


def _comb(positions, span_w, post):
    """Peine que presiona la parte trasera de una fila de tomas.

    Deja libre el centro de cada toma (por ahí salen los cables con sus sellos)
    y apoya en los bordes. Marco local: fila a lo largo de X, apoyo en z=0.
    """
    ext = post + 4.5
    comb = cq.Workplane("XY").box(2 * ext, span_w, 4, centered=(True, True, False))
    comb = C.safe_fillet(comb, "|Z", 3.0)
    for x in positions:
        comb = comb.cut(cq.Workplane("XY").box(5.0, span_w + 2, 10).translate((x, 0, 0)))
    for sx in (-1, 1):
        comb = comb.cut(cq.Workplane("XY").center(sx * (ext - 4.5), 0).circle(P.M3_CLEAR / 2).extrude(10))
    return comb


def clamp_floor():
    """Peine de las tomas del piso (se atornilla con 2 M3 a los postes)."""
    return _comb(_dock_xs(), 16.0, FLOOR_POST)


def clamp_side():
    """Peine de las tomas de un costado (imprimir 2: izquierdo y derecho)."""
    return _comb([z - SIDE_MID for z in SIDE_ZS], 16.0, SIDE_POST)


def _layout():
    """(clave, (x, z) del centro, rotación) sobre el tabique; todo dentro de la hoja."""
    lay = [("bus", (-2.0, 42.0), 0), ("xl4015", (-2.0, 95.0), 90),
           ("ads1115", (-35.0, 66.0), 0), ("esp32", (0.0, 145.0), 0)]
    for z in (34.0, 56.0, 78.0):
        lay.append(("d4184", (33.0, z), 0))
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
    for (name, _), x in zip(SENSOR_DOCKS, _dock_xs()):
        out = out.cut(C.engrave(name, top, x, OPEN_Z0 + 6, size=3.6))
    for (name, _), z in zip(LEFT_DOCKS, SIDE_ZS):
        out = out.cut(C.engrave(name, top, -OPEN_W / 2 + 6, z, size=3.8, angle=90))
    for (name, _), z in zip(SIDE_DOCKS, SIDE_ZS):
        out = out.cut(C.engrave(name, top, OPEN_W / 2 - 6, z, size=3.8, angle=90))
    veins = C.leaf_veins(top, center=(0, 0), length=110, scale=1.0)
    out = out.cut(veins.rotate((0, 0, 0), (0, 0, 1), 90).translate((0, 102, 0)))
    return _to_front(out)


def psu_base():
    """Base de la fuente: cierra por abajo su cámara.

    Lleva los apoyos sobre los que descansa la fuente, el prensaestopas de CA y
    la entrada de aire. Se fija con 2 M3 por los costados (insertos en sus paredes).
    """
    w, d, t = 2 * X_IN - 0.6, PSU_D - 0.6, 2.4
    z0 = -PLINTH
    out = _rounded_box(w, d, PLINTH, R_PLAN - T - 0.3, z0)
    out = out.cut(_rounded_box(w - 2 * t, d - 2 * t, PLINTH, R_PLAN - T - 2.7, z0 + T))
    for sx in (-1, 1):
        top = H - T - PSU_L - 1.0          # 1 mm de holgura entre la fuente y el techo
        out = out.union(cq.Workplane("XY").box(14, d - 2 * t + 0.02, top - (z0 + T), centered=(True, True, False))
                        .translate((sx * (PSU_W / 2 - 7), 0, z0 + T - 0.01)))
        blk = cq.Workplane("XY").box(8, 9, 10).translate((sx * (w / 2 - t - 4), 12, BASE_SCREW_Z))
        hole = (cq.Workplane("YZ").workplane(offset=sx * (w / 2) - (P.INSERT_DEPTH + 1 if sx > 0 else 0))
                .center(12, BASE_SCREW_Z).circle(P.INSERT_D / 2).extrude(P.INSERT_DEPTH + 1))
        out = out.union(blk).cut(hole)
    boss, hole = C.port_boss("x", (-w / 2, 0, MAINS_Z), P.PORT_D, t + 3, P.PORT_BOSS_D)
    out = out.union(boss).cut(hole)
    for x, y, d_ in C.bubbles(5, (-5, 50), (-d / 2 + 6, d / 2 - 6), (4.0, 5.0), n=14, gap=2.0):
        out = out.cut(cq.Workplane("XY").workplane(offset=z0 - 1).center(x, y).circle(d_ / 2).extrude(T + 2))
    return out.translate((0, Y_PSU, 0))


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
