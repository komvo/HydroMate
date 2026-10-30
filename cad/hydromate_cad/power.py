"""POWER-01: torre ventilada para la fuente 24 V (197x130x40) en vertical.

Acostada no cabe en la K1C; vertical forma una chimenea a lo largo de la
fuente: aire entra abajo (frente y costados), sale arriba bajo la falda del
capuchón. Bornes abajo: los cables de CA y 24 V salen por el piso con bucle de
goteo. No es hermética a propósito; ubicarla lejos de salpicaduras.
Armado: cablear la fuente afuera, pasar cables por los PG9 del piso y bajar
la fuente desde arriba. Fuente sin ventilador: convección.
Origen: centro del piso. Frente = -Y, pared del depósito = +Y.
"""
import cadquery as cq

from . import common as C
from . import enclosure as E
from . import params as P

PSU_L, PSU_W, PSU_T = P.size("psu")      # largo (vertical), ancho (X), espesor (Y)
TERM = 40.0                              # bornes (cara corta, abajo) y curvatura de cables
AI, BI = C.fit_se(PSU_W + 4, PSU_T + 4 + 2 * 2.5, k=1.08)
A, B = AI + P.WALL, BI + P.WALL
H = P.FLOOR + TERM + PSU_L + 4
SK, SKIRT, CAP_H = 5.0, 14.0, 14.0       # holgura de salida de aire, falda, capuchón
PAD_H = H - SKIRT - 4
SLOT_XS = (-35.0, 35.0)
SCREW_Z = H - 7.0


def _front_only(wp):
    return wp.intersect(cq.Workplane("XY").box(4 * A, 2 * B, 2 * H, centered=(True, False, True))
                        .translate((0, -2 * B, 0)))


def body():
    W = P.WALL
    out = C.safe_fillet(C.se_solid(A, B, H), "<Z", 5.0)
    out = out.cut(C.se_solid(A, B, H, -W, P.FLOOR))
    out, _ = E.rear_slots(out, B, SLOT_XS, 0, PAD_H, 110)
    z0 = P.FLOOR + TERM
    # columnas bajo las esquinas de la fuente
    for sx in (-1, 1):
        for sy in (-1, 1):
            out = out.union(cq.Workplane("XY").box(10, 8, TERM, centered=(True, True, False))
                            .translate((sx * (PSU_W / 2 - 6), sy * (PSU_T / 2 - 5), P.FLOOR)))
    # guías verticales laterales (holgura 0.5 por lado)
    for sx in (-1, 1):
        for y in (-PSU_T / 4, PSU_T / 4):
            xw = C.se_x(A, B, y) - W
            g = PSU_W / 2 + 0.5
            out = out.union(cq.Workplane("XY").box(xw - g + 1, 3, PSU_L - 10, centered=(False, True, False))
                            .translate((g if sx > 0 else -xw - 1, y, z0 + 5)))
    # insertos horizontales para el capuchón
    for sx in (-1, 1):
        xw = C.se_x(A, B, 0) - W
        out = out.union(cq.Workplane("XY").box(8, 10, 9).translate((sx * (xw - 3), 0, SCREW_Z)))
        out = out.cut(cq.Workplane().add(cq.Solid.makeCylinder(
            P.INSERT_D / 2, W + 7, cq.Vector(sx * (xw + W + 0.5), 0, SCREW_Z), cq.Vector(-sx, 0, 0))))
    # entrada de aire: racimo de burbujas al frente y en los costados
    for x, z, d in C.bubbles(7, (-54, 54), (z0 + 6, z0 + 52), (5.0, 10.5), n=24):
        out = out.cut(_front_only(cq.Workplane("XZ").center(x, z).circle(d / 2)
                                  .extrude(B + 5, both=True)))
    for y, z, d in C.bubbles(11, (-14, 14), (z0 + 6, z0 + 52), (5.0, 10.5), n=7):
        out = out.cut(cq.Workplane("YZ").center(y, z).circle(d / 2).extrude(A + 5, both=True))
    # salida de aire bajo la falda del capuchón (frente, fondo y costados)
    for x in range(-50, 51, 20):
        out = out.cut(cq.Workplane("XZ").center(x, H - 9).slot2D(14, 4, 0)
                      .extrude(B + 6, both=True))
    # CA (PG9) y salida 24 V (PG9) por el piso
    for x in (-35.0, 35.0):
        boss, hole = C.port_boss("z", (x, 0, 0), P.PORT_D, P.FLOOR + 4, P.PORT_BOSS_D)
        out = out.union(boss).cut(hole)
    return out


def cap():
    """Capuchón contra goteo; el aire sale por la holgura SK bajo la falda."""
    a, b = A + SK, B + SK
    out = C.se_solid(a, b, CAP_H)
    out = out.faces(">Z").edges().chamfer(8.0)
    out = C.safe_fillet(out, ">Z", 3.0)
    out = out.union(C.se_band(a, b, 0, -2.0, SKIRT, -SKIRT))
    out = out.cut(C.se_solid(a, b, CAP_H - 2.5, -2.0, -0.01)
                  .faces(">Z").edges().chamfer(6.0))
    # topes que apoyan en el borde de la torre y dejan pasar el aire
    for x in (-A * 0.6, 0.0, A * 0.6):
        for sy in (-1, 1):
            out = out.union(cq.Workplane("XY").box(10, SK + 4, 2.01, centered=(True, True, False))
                            .translate((x, sy * (C.se_y(A, B, x) + 0.5), 0)))
    for sx in (-1, 1):
        out = out.cut(cq.Workplane().add(cq.Solid.makeCylinder(
            P.M3_CLEAR / 2, 14, cq.Vector(sx * (a + 2), 0, SCREW_Z - H), cq.Vector(-sx, 0, 0))))
    out = out.cut(C.leaf_veins(CAP_H, center=(-6, 0), length=A * 1.2, scale=0.8))
    return out.cut(C.engrave("24 V", CAP_H, A * 0.55, 0, size=6))


# --- Base "Raíz": tronco hueco, raíces tabulares y espina con riel ------------
STAND_H = 110.0                          # la torre queda a 11 cm del piso
FOOT = (100.0, 88.0)                     # huella (semiejes); cabe en la K1C
SPINE_H = 72.0
ROOT_ANGLES = (0, 40, 140, 180, 220, 270, 320)   # sin raíz atrás: salida de cables


def _trunk_wires(off):
    """Tallo: ancho en el pie, cintura al centro y abierto bajo la plataforma."""
    return [C.se_wire(56 + off, 42 + off, 0, 4.0).val(),
            C.se_wire(48 + off, 32 + off, 0, 52.0).val(),
            C.se_wire(A + 2 + off, B + 6 + off, 0, STAND_H - 6).val()]


def _ellipse_r(a, b, angle):
    import math
    t = math.radians(angle)
    return 1 / math.sqrt((math.cos(t) / a) ** 2 + (math.sin(t) / b) ** 2)


def _root(angle):
    """Raíz tabular: nace en la cintura del tronco y se abre cóncava hasta el pie."""
    r_g = _ellipse_r(*FOOT, angle) - 5
    r_in, h = _ellipse_r(48, 32, angle) - 3, 64.0
    pts = [(0, 0), (r_g, 0), (r_g, 4)]
    for i in range(1, 16):
        z = 4 + (h - 4) * i / 15
        pts.append((r_in + (r_g - r_in) * (1 - (z - 4) / (h - 4)) ** 2.6, z))
    pts.append((0, h))
    prof = cq.Workplane("XZ").polyline(pts).close().extrude(3.5, both=True)
    return prof.rotate((0, 0, 0), (0, 0, 1), angle)


def stand():
    """Pie de la torre POWER. Origen: centro del piso; frente = -Y."""
    z_top = STAND_H
    ground = C.safe_fillet(C.se_solid(*FOOT, 5.0), ">Z", 2.0)
    out = ground.union(cq.Workplane().add(cq.Solid.makeLoft(_trunk_wires(0), False)))
    for ang in ROOT_ANGLES:
        out = out.union(_root(ang))
    # plataforma con borde que centra la torre (el borde no toca la almohadilla trasera)
    plat_a, plat_b = A + 8, B + 14
    out = out.union(C.safe_fillet(C.se_solid(plat_a, plat_b, 6.0, 0, z_top - 6), "<Z", 3.0))
    lip = C.se_band(A, B, 3.6, 0.6, 6.0, z_top)
    lip = lip.cut(cq.Workplane("XY").box(130, 40, 20, centered=(True, False, False))
                  .translate((0, B - 14, z_top - 1)))
    out = out.union(lip)
    # hueco del tronco y huecos para los prensaestopas del piso de la torre
    inner = cq.Workplane().add(cq.Solid.makeLoft(_trunk_wires(-3.5), False))
    out = out.cut(inner.union(C.se_solid(50, 36, 6, 0, -1)))
    for x in (-35.0, 35.0):
        out = out.cut(cq.Workplane("XY").workplane(offset=z_top - 8).center(x, 0).circle(14).extrude(20))
    # arco trasero por donde salen los cables (entre dos raíces)
    arch = (cq.Workplane("XZ").center(0, 22).slot2D(34, 30, 90).extrude(-120)
            .union(cq.Workplane("XY").box(30, 120, 22, centered=(True, False, False))))
    out = out.cut(arch)
    # espina trasera con riel cola de milano y burbujas
    y0 = B + 4
    spine = (cq.Workplane("XY").box(110, 6, SPINE_H + 6, centered=(True, False, False))
             .translate((0, y0, z_top - 6)))
    spine = C.safe_fillet(spine, "|Y", 12.0)
    for x, z, d in C.bubbles(3, (-17, 17), (z_top + 8, z_top + SPINE_H - 6), (4.5, 11.0), n=12):
        if True:
            spine = spine.cut(cq.Workplane("XZ").center(x, z).circle(d / 2).extrude(B + 30, both=True))
    out = out.union(spine)
    for x in SLOT_XS:
        out = out.union(C.dovetail(SPINE_H - 4).translate((x, y0 + 0.01, z_top + 0.5)))
    # firma en el pie: nervaduras de hoja al frente
    return out.cut(C.leaf_veins(5.0, center=(0, -FOOT[1] + 30), length=70, scale=0.7, depth=0.6))
