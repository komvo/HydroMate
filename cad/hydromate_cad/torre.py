"""Torre de cultivo: tubo PVC blanco de 6" con 9 repisas para netpots de 3".

Medidas del usuario (aprox.): el tubo sobresale 1.20 m de la tapa del depósito;
tres filas de 3 netpots a 30, 60 y 90 cm sobre la tapa, cada fila girada 90°
respecto a la de abajo. Cada repisa sale de un corte de ~4" calentado y doblado
hacia afuera; el netpot entra inclinado 45°. La tapa de arriba aún no existe:
se dejan TOP_FREE mm libres. Origen: centro del tubo sobre la tapa (z = 0).
"""
import math

import cadquery as cq

from . import params as P

V = cq.Vector
OD = P.TOWER_OD[0]
R = OD / 2
WALL = 5.0                        # REF: PVC 6" hidráulico
ABOVE = 1200.0                    # medida del usuario (aprox.)
ROWS = (300.0, 600.0, 900.0)      # altura de cada fila sobre la tapa (aprox.)
ROW_TURN = 90.0                   # cada fila girada respecto a la de abajo
PER_ROW = 3
SLOT_W = 101.6                    # corte de 4"
TILT = 45.0                       # inclinación del netpot respecto a la vertical
RIM_OUT = 32.0                    # el borde del netpot queda todo fuera del tubo, apoyado en la ceja
TOP_FREE = 80.0                   # reservado para la tapa de la torre (por diseñar)
LIP_T = WALL

# Netpot de 3" (REF de catálogo; blanco): borde con ceja, cuerpo cónico ranurado
POT_RIM_D, POT_RIM_H = 84.0, 5.0
POT_TOP_D, POT_BOT_D, POT_H = 74.0, 56.0, 76.0


def pot_angles():
    """[(fila, z, ángulo en grados)] de los 9 netpots."""
    return [(i, z, (i * ROW_TURN + k * 360.0 / PER_ROW) % 360.0)
            for i, z in enumerate(ROWS) for k in range(PER_ROW)]


def _frame(z, ang):
    """Centro del borde y eje del netpot (unitario, hacia arriba y afuera)."""
    a, t = math.radians(ang), math.radians(TILT)
    u = V(math.cos(a), math.sin(a), 0)
    axis = V(u.x * math.sin(t), u.y * math.sin(t), math.cos(t))
    return u * (R + RIM_OUT) + V(0, 0, z), axis


def _cyl(r, base, axis, length):
    return cq.Solid.makeCylinder(r, length, base, axis)


def tube():
    """Tubo con los 9 cortes y la ceja doblada hacia afuera que sostiene cada netpot."""
    out = cq.Solid.makeCylinder(R, ABOVE).cut(cq.Solid.makeCylinder(R - WALL, ABOVE))
    for _, z, ang in pot_angles():
        c, ax = _frame(z, ang)
        hole = _cyl(POT_TOP_D / 2 + 1.0, c - ax * 140, ax, 160)
        out = out.cut(hole)
        # ceja: media concha bajo el netpot, del tubo hacia el borde del netpot
        shell = (_cyl(POT_TOP_D / 2 + 1.0 + LIP_T, c - ax * 40, ax, 38)
                 .cut(_cyl(POT_TOP_D / 2 + 1.0, c - ax * 41, ax, 40)))
        a = math.radians(ang)
        up = V(-math.cos(a) * math.cos(math.radians(TILT)), -math.sin(a) * math.cos(math.radians(TILT)),
               math.sin(math.radians(TILT)))
        half = cq.Workplane(cq.Plane(c, ax.cross(up), up)).rect(400, 400).extrude(-400).val()
        lip = shell.intersect(half).cut(cq.Solid.makeCylinder(R - 0.5, ABOVE))
        out = out.fuse(lip)
    return out.clean()


def netpot():
    """Netpot de 3" en su marco: borde en z=0, cuerpo hacia -Z."""
    rim = cq.Solid.makeCylinder(POT_RIM_D / 2, POT_RIM_H).cut(cq.Solid.makeCylinder(POT_TOP_D / 2 - 2, POT_RIM_H))
    body = cq.Solid.makeCone(POT_BOT_D / 2, POT_TOP_D / 2, POT_H, V(0, 0, -POT_H))
    inner = cq.Solid.makeCone(POT_BOT_D / 2 - 1.6, POT_TOP_D / 2 - 1.6, POT_H, V(0, 0, -POT_H + 1.6))
    pot = body.cut(inner)
    for k in range(10):                       # ranuras de la malla
        slot = cq.Solid.makeBox(7, 60, POT_H - 22, V(-3.5, 0, -POT_H + 12))
        pot = pot.cut(slot.rotate(V(0, 0, 0), V(0, 0, 1), k * 36))
    return rim.fuse(pot).clean()


def netpots():
    """Los 9 netpots colocados en la torre."""
    base = netpot()
    out = []
    for _, z, ang in pot_angles():
        c, ax = _frame(z, ang)
        a = math.radians(ang)
        s = base.rotate(V(0, 0, 0), V(-math.sin(a), math.cos(a), 0), TILT)
        out.append(s.rotate(V(0, 0, 0), V(0, 0, 1), 0).translate(c))
    return out


def free_angles(margin=0.0):
    """Ángulos (°) donde un cable puede bajar por fuera del tubo sin tocar ningún netpot."""
    half = math.degrees((POT_RIM_D / 2 + margin) / R)
    used = sorted({a for _, _, a in pot_angles()})
    return [a for a in range(0, 360, 5)
            if all(min(abs(a - u), 360 - abs(a - u)) > half for u in used)]
