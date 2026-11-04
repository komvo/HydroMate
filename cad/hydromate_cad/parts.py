"""Piezas simples: portasondas, placas de montaje, nivel, arandelas y probetas."""
import math

import cadquery as cq

from . import common as C
from . import params as P

# --- Collar por sonda (cada módulo es independiente) ---------------------------
COLLAR_HOLE = 25.0          # barreno de 1 in en la tapa por sonda
COLLAR_D, PAD_T = 46.0, 4.0
SLEEVE_WALL, SLEEVE_UP, SLEEVE_DOWN = 2.4, 10.0, 40.0
PAD_D = COLLAR_D


def _bore(key):
    return P.PROBE_D[key][0] + 2 * P.GROMMET_T + 0.3


def probe_collar(key):
    """Collar "brote": apoya sobre la tapa, centra en su barreno y guía la sonda.

    z=0 es la cara superior de la tapa. La placa tapa la luz del barreno.
    """
    od = _bore(key) + 2 * SLEEVE_WALL
    out = C.safe_fillet(cq.Workplane("XY").circle(COLLAR_D / 2).extrude(PAD_T), ">Z", 1.5)
    out = out.union(cq.Workplane("XY").workplane(offset=-P.LID_T[0])
                    .circle(COLLAR_HOLE / 2 - 0.4).extrude(P.LID_T[0]))
    sl = cq.Workplane("XY").workplane(offset=-SLEEVE_DOWN).circle(od / 2).extrude(SLEEVE_DOWN + PAD_T)
    # arriba más gruesa: el rebaje de la brida (r b/2 + 2.2) dejaba 0.2 mm de pared
    up = cq.Workplane("XY").circle(_bore(key) / 2 + 2.2 + 1.2).extrude(PAD_T + SLEEVE_UP)
    out = out.union(sl).union(C.safe_fillet(up, ">Z", 1.0))
    b = _bore(key)
    out = out.cut(cq.Workplane("XY").workplane(offset=-SLEEVE_DOWN - 1).circle(b / 2)
                  .extrude(SLEEVE_DOWN + PAD_T + SLEEVE_UP + 2))
    out = out.cut(cq.Workplane("XY").workplane(offset=PAD_T + SLEEVE_UP - 1.6)
                  .circle(b / 2 + 2.2).extrude(2))
    for ang in (0, 120, 240):
        a = math.radians(ang + 90)
        r = COLLAR_D / 2 - 5
        out = out.cut(cq.Workplane("XY").center(r * math.cos(a), r * math.sin(a))
                      .circle(P.M3_CLEAR / 2).extrude(PAD_T + 1))
        out = out.cut(cq.Workplane("XY").workplane(offset=PAD_T - 0.6)
                      .center(0.55 * r * math.cos(a + 1.05), 0.55 * r * math.sin(a + 1.05))
                      .slot2D(9, 1.2, math.degrees(a + 1.05)).extrude(1))
    return out


def probe_grommet(key, split=True):
    """Arandela TPU: interferencia 0.2 mm por lado sobre la sonda."""
    d = P.PROBE_D[key][0]
    od = _bore(key) - 0.2
    g = cq.Workplane("XY").circle(od / 2).extrude(14)
    g = g.union(cq.Workplane("XY").workplane(offset=14).circle(od / 2 + 2.0).extrude(1.5))
    g = g.cut(cq.Workplane("XY").workplane(offset=-1).circle(d / 2 - 0.2).extrude(18))
    if split:
        g = g.cut(cq.Workplane("XY").box(0.8, od, 40).translate((0, od / 2, 0)))
    return g


# --- Montaje universal --------------------------------------------------------
PLATE_T = 4.0


def mount_plate(width, height, rail_xs, rail_len, hook=False, screws=True):
    """Placa con rieles macho. Cara trasera (y=PLATE_T) contra el depósito.

    hook=True agrega un gancho que monta sobre un labio de espesor RIM_T;
    hook=False deja la cara trasera plana para cinta VHB o tornillos.
    """
    out = cq.Workplane("XY").box(width, PLATE_T, height, centered=(True, False, False))
    out = C.safe_fillet(out, "|Y", 6.0)
    for x in rail_xs:
        out = out.union(C.dovetail(rail_len).translate((x, 0.01, 1.0)))
        # chaflán de entrada en la punta superior del riel
        out = out.cut(cq.Workplane("XY").box(30, 12, 2).rotate((0, 0, 0), (1, 0, 0), 45)
                      .translate((x, -6, 1.0 + rail_len)))
    if hook:
        rim = P.RIM_T[0] + 0.4
        out = out.union(cq.Workplane("XY").box(width * 0.6, PLATE_T + rim + 3, 4,
                                               centered=(True, False, False))
                        .translate((0, 0, height)))
        out = out.union(cq.Workplane("XY").box(width * 0.6, 3, 18, centered=(True, False, False))
                        .translate((0, PLATE_T + rim, height - 14)))
    if screws:
        for x in (-width / 2 + 10, width / 2 - 10):
            for z in (10, height - 10):
                out = out.cut(cq.Workplane("XZ").center(x, z).circle(2.25).extrude(-20, both=True))
    return out


def cable_sleeve(length=16.0, od=5.5):
    """Funda TPU partida: lleva cables de 3–4 mm al rango de sellado del PG9."""
    g = cq.Workplane("XY").circle(od / 2).circle(P.CABLE_D / 2 - 0.25).extrude(length)
    return g.cut(cq.Workplane("XY").box(0.6, od, length * 3).translate((0, od / 2, 0)))


# --- Probetas de ajuste antes de imprimir piezas grandes ----------------------
def coupon_fit():
    """Ranura hembra, puerto PG7, insertos 3.9/4.0/4.2 y tramo de ranura de junta."""
    out = cq.Workplane("XY").box(70, 30, 14, centered=(True, False, False))
    slot = C.dovetail(30.02, P.TOL).rotate((0, 0, 0), (1, 0, 0), 90)
    out = out.cut(slot.translate((-18, 30.01, 14.01)))
    out = out.cut(cq.Workplane("XY").center(8, 15).circle(P.PORT_D / 2).extrude(20))
    for i, d in enumerate((3.9, 4.0, 4.2)):
        out = out.cut(cq.Workplane("XY").workplane(offset=14 - P.INSERT_DEPTH)
                      .center(25, 6 + 9 * i).circle(d / 2).extrude(10))
    return out.cut(cq.Workplane("XY").workplane(offset=14 - P.GROOVE_D)
                   .center(-31, 15).rect(P.GROOVE_W, 26).extrude(5))


def coupon_dock():
    """Probeta de las tomas: un pozo y hueco de funda para 2, 3 y 4 vías."""
    out = cq.Workplane("XY").box(80, 50, 3, centered=(True, True, False))
    out = out.union(cq.Workplane("XY").box(80, 50, 24, centered=(True, True, False))
                    .translate((0, 0, -24)))
    for n, x in ((2, -25), (3, 0), (4, 25)):
        mt, mw, _ = P.SS_MALE[n]
        out = out.cut(C._rrect(mt + 1.4, mw + 1.4, 25, 2.0, -25).translate((x, 0, 0)))
        _, pocket = C.dock(n, 3.0)
        out = out.cut(pocket.rotate((0, 0, 0), (1, 0, 0), 180).translate((x, 0, 0)))
    return out


def coupon_rail():
    rail = C.dovetail(28).rotate((0, 0, 0), (1, 0, 0), -90).translate((0, -14, PLATE_T - 0.01))
    return cq.Workplane("XY").box(30, 30, PLATE_T, centered=(True, True, False)).union(rail)
