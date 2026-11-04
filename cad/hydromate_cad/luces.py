"""Anillo de luces: abrazadera partida que se cierra con un tornillo M3 en lo alto de la torre.

Recibe los 4 brazos flexibles de la lámpara de cultivo comprada (barras de 27 cm,
brazos de 38 cm, USB 5 V; se quita el clip original). Cada brazo entra en un
casquillo y lo aprieta un prisionero M3 en inserto. Los cables bajan por el
casquillo a una ranura abierta en la cara interior del anillo (la cierra el
propio tubo) y llegan a la caja de control, donde van las dos placas del clip
(driver "LED Y40" y la de 4 botones). De ahí baja un cable de 3 hilos a la toma
LUCES: +5 V, negativo conmutado y la línea del botón S1, que el ESP32 "presiona"
con un canal MOSFET (D73). Todas prenden a la vez.
Origen: eje de la torre, cara inferior del anillo en z = 0.
"""
import math

import cadquery as cq

from . import params as P
from . import torre as T

V = cq.Vector
GOOSE_D = (9.0, "MEDIR")         # diámetro del brazo flexible donde entraba al clip
ID = T.OD + 0.8
RING_H = 22.0
RAD = 12.0                       # espesor radial del anillo
GROOVE_W, GROOVE_D = 8.0, 6.0    # ranura de cables en la cara interior
ARMS = (0.0, 90.0, 180.0, 270.0)
SLIT_AT, SLIT_W = 45.0, 3.0
EXIT_AT = 150.0                  # pasa entre los netpots al bajar (torre.free_angles)
# Caja de control: placas del clip original (MEDIR; estimadas de las fotos)
DRIVER = ((50.0, 13.0, 5.0), "MEDIR")     # placa "LED Y40" con U1 y los 2 transistores
BUTTONS = ((45.0, 15.0, 9.0), "MEDIR")    # placa S1–S4 con LEDs D1–D6
CTRL_R, CTRL_W = 22.0, 74.0               # cuánto sobresale del anillo y largo tangencial
CTRL_IN_W, CTRL_FLOOR = 56.0, 3.0
LID_T = 2.5
SOCK_H, SOCK_DEPTH = 24.0, 20.0
Z = T.ABOVE - T.TOP_FREE - RING_H - SOCK_H   # altura del anillo sobre la tapa del depósito


def _at(ang, r, z=0.0):
    a = math.radians(ang)
    return V(r * math.cos(a), r * math.sin(a), z)


def _rot(solid, ang):
    return solid.rotate(V(0, 0, 0), V(0, 0, 1), ang)


def ring():
    ri, ro = ID / 2, ID / 2 + RAD
    rm = ri + 9.5                # casquillos y salida libran la cara del tubo
    out = cq.Solid.makeCylinder(ro, RING_H).cut(cq.Solid.makeCylinder(ri, RING_H))
    # orejas del cierre a los lados del corte
    for s in (-1, 1):
        ear = cq.Solid.makeBox(20, 8, RING_H, V(ro - 4, s * (SLIT_W / 2 + 4) - 4, 0))
        out = out.fuse(_rot(ear, SLIT_AT))
    # casquillos de los brazos, con prisionero M3 en inserto hacia afuera
    for ang in ARMS:
        c = _at(ang, rm)
        boss = cq.Solid.makeCylinder(GOOSE_D[0] / 2 + 4, SOCK_H, c + V(0, 0, RING_H - 0.01))
        out = out.fuse(boss)
    # caja de control hacia afuera, abierta arriba (la cierra lid()); se imprime plano
    box = _ctrl_box
    out = out.fuse(box(ro - 2, ro + CTRL_R, CTRL_W, 0, RING_H))
    out = out.clean()
    # ranura interior (abierta hacia el tubo) en todo el anillo menos junto al corte
    groove = (cq.Solid.makeCylinder(ri + GROOVE_D, GROOVE_W, V(0, 0, (RING_H - GROOVE_W) / 2))
              .cut(cq.Solid.makeCylinder(ri - 1, GROOVE_W + 2, V(0, 0, (RING_H - GROOVE_W) / 2 - 1))))
    stop = _rot(cq.Solid.makeBox(ro + 30, 16, RING_H + 2, V(0, -8, -1)), SLIT_AT)
    out = out.cut(groove.cut(stop))
    for ang in ARMS:
        c = _at(ang, rm)
        out = out.cut(cq.Solid.makeCylinder(GOOSE_D[0] / 2 + 0.3, SOCK_DEPTH, c + V(0, 0, RING_H + SOCK_H - SOCK_DEPTH)))
        # paso del cable del casquillo a la ranura
        # r 2.5 y 1.5 hacia adentro: con r 3 en rm rompía la cara exterior del anillo
        out = out.cut(cq.Solid.makeCylinder(2.5, RING_H + SOCK_H, _at(ang, rm - 1.5, (RING_H - GROOVE_W) / 2)))
        out = out.cut(cq.Solid.makeBox(rm - ri + 2, 6, GROOVE_W, V(0, -3, 0))
                      .rotate(V(0, 0, 0), V(0, 0, 1), ang).translate(_at(ang, ri - 1, (RING_H - GROOVE_W) / 2)))
        a = math.radians(ang)
        d = V(math.cos(a), math.sin(a), 0)
        zs = RING_H + SOCK_H - SOCK_DEPTH / 2
        out = out.cut(cq.Solid.makeCylinder(P.INSERT_D / 2, GOOSE_D[0] / 2 + 5, c + V(0, 0, zs), d))
    out = out.cut(box(ro, ro + CTRL_R - 2.5, CTRL_IN_W, CTRL_FLOOR, RING_H + 1))      # hueco de las placas
    g0 = (RING_H - GROOVE_W) / 2
    out = out.cut(box(ri - 1, ro + 1, 7, g0, g0 + GROOVE_W))                          # de la ranura a la caja
    out = out.cut(cq.Solid.makeCylinder(3.0, 6, _cable_hole(-1)))                      # el cable sale hacia abajo
    for p in _lid_pts():                                                               # insertos de la tapa
        out = out.cut(cq.Solid.makeCylinder(P.INSERT_D / 2, P.INSERT_DEPTH, p + V(0, 0, RING_H - P.INSERT_DEPTH + 0.01)))
    # corte de la abrazadera y tornillo M3 tangencial (inserto en una oreja)
    out = out.cut(_rot(cq.Solid.makeBox(ro + 30, SLIT_W, RING_H + 2, V(0, -SLIT_W / 2, -1)), SLIT_AT))
    a = math.radians(SLIT_AT)
    t = V(-math.sin(a), math.cos(a), 0)
    sp = _at(SLIT_AT, ro + 6, RING_H / 2)
    out = out.cut(cq.Solid.makeCylinder(P.M3_CLEAR / 2, 30, sp - t * 15, t))
    out = out.cut(cq.Solid.makeCylinder(P.M3_HEAD_D / 2 + 0.3, 10, sp - t * (SLIT_W / 2 + 8 + 5), t))
    out = out.cut(cq.Solid.makeCylinder(P.INSERT_D / 2, P.INSERT_DEPTH, sp + t * (SLIT_W / 2 + 8 - P.INSERT_DEPTH + 0.01), t))
    return out.clean()


def _ctrl_box(r0, r1, w, z0, z1):
    return _rot(cq.Solid.makeBox(r1 - r0, w, z1 - z0, V(r0, -w / 2, z0)), EXIT_AT)


def _lid_pts():
    """Insertos M3 de la tapa, en las paredes de los extremos de la caja."""
    r = ID / 2 + RAD + CTRL_R / 2 - 1
    off = (CTRL_W + CTRL_IN_W) / 4
    return [_rot(cq.Vertex.makeVertex(r, s * off, 0), EXIT_AT).Center() for s in (-1, 1)]


def _cable_hole(z):
    return _at(EXIT_AT, ID / 2 + RAD + CTRL_R / 2 - 1, z)


def lid():
    """Tapa de la caja de control: placa con labio que centra y dos tornillos M3."""
    ro = ID / 2 + RAD
    out = _ctrl_box(ro - 2, ro + CTRL_R, CTRL_W, RING_H, RING_H + LID_T)
    out = out.fuse(_ctrl_box(ro + 0.3, ro + CTRL_R - 2.8, CTRL_IN_W - 0.6, RING_H - 1.5, RING_H))
    for p in _lid_pts():
        out = out.cut(cq.Solid.makeCylinder(P.M3_CLEAR / 2, 10, p + V(0, 0, RING_H - 3)))
    return out.clean()


def arms():
    """[(rol, radio, puntos) | (rol, sólido)] brazos flexibles y barras de luz, para los renders."""
    rm = ID / 2 + 9.5
    paths, bars = [], []
    for k, ang in enumerate(ARMS):
        a = math.radians(ang + 20)
        u = V(math.cos(a), math.sin(a), 0)
        c = _at(ang, rm, Z + RING_H + SOCK_H - 4)
        tip = u * 300 + V(0, 0, Z + 210)
        paths.append(("goose", GOOSE_D[0] / 2, [c, c + V(0, 0, 90), u * 160 + V(0, 0, Z + 270), tip]))
        bar_dir = (u * 0.9 + V(0, 0, -0.42)).normalized()
        bars.append(("light_bar", cq.Solid.makeCylinder(9.0, 270, tip, bar_dir)))
    return paths, bars


def cable_path():
    """Cable de la salida del anillo, por fuera del tubo, hasta la tapa del depósito (z de la torre)."""
    r = T.R + 5
    pts = [_cable_hole(Z), _at(EXIT_AT, r, Z - 60)]
    pts += [_at(EXIT_AT, r, z) for z in (900, 600, 300, 60)]
    return pts
