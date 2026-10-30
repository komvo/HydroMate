"""Cartuchos de sensor: placa adentro y conector macho fijo arriba.

Cada cartucho se enchufa desde abajo en una toma hembra empotrada de la
estación (sin cable entre ambos). La sonda entra por el frente con su
prensaestopas o pasacables. El macho queda en un collar que lo sostiene al
enchufar: un reborde inferior recibe el empuje y deja pasar los cables.
Origen: centro del piso del cartucho; el macho apunta a +Z. Frente = -Y.
"""
import math

import cadquery as cq

from . import common as C
from . import enclosure as E
from . import params as P

PETALS = (35, 145, 215, 325)
N = 5                         # superelipse más rectangular: cartuchos compactos
LID_H = 16.0
NUT = 14.0                    # zona de la tuerca del prensaestopas al frente
CAP_IN = 20.0                 # parte del macho dentro del cartucho
COLLAR_T = 2.4


class Cartridge:
    def __init__(self, name, board, rot, probe_d, pins, h_in, title, n=N):
        self.name, self.board, self.rot, self.n = name, board, rot, n
        self.probe_d, self.pins, self.title = probe_d, pins, title
        L, W, _ = P.size(board)
        L += sum(P.OVERHANG.get(board, (0, 0)))
        bw, bd = ((L, W) if rot == 0 else (W, L))
        bw, bd = bw + 4.0, bd + 4.0
        mt, mw, _ = P.SS_MALE[pins]
        cw, cd = mt + 2 * (P.SLEEVE_T + COLLAR_T), mw + 2 * (P.SLEEVE_T + COLLAR_T)
        Lc = max(bw, cw, P.PORT_BOSS_D + 6)
        Wc = max(bd, cd) + NUT
        ai, bi = min((C.fit_se(Lc, Wc, k=1.02 + 0.01 * i, n=n) for i in range(40)),
                     key=lambda ab: ab[0] * ab[1])
        self.a, self.b = (math.ceil((v + P.WALL) * 2) / 2 for v in (ai, bi))
        self.h = P.FLOOR + h_in
        inner_front = -(self.b - P.WALL) + NUT
        self.board_xy = (0.0, (inner_front + (self.b - P.WALL)) / 2)
        self.cap_xy = (0.0, inner_front + cd / 2 - 2)

    def body(self):
        out = E.body(self.a, self.b, self.h, PETALS, n=self.n)
        o = P.OVERHANG.get(self.board, (0, 0))
        sh = (o[0] - o[1]) / 2
        x, y = self.board_xy
        xy = (x + sh, y) if self.rot == 0 else (x, y + sh)
        out = out.union(C.board_cradle(P.size(self.board), xy, P.FLOOR - 0.01, self.rot))
        boss, hole = C.wall_port(self.a, self.b, "-y", 0.0, P.FLOOR + 12, self.probe_d, n=self.n)
        return out.union(boss).cut(hole)

    def lid(self):
        out = E.lid(self.a, self.b, LID_H, PETALS, title=(self.title, 0, -self.b + 12, 5),
                    veins=dict(center=(0, self.b * 0.35), length=self.a * 1.1, scale=0.55), n=self.n)
        mt, mw, _ = P.SS_MALE[self.pins]
        s = P.SLEEVE_T
        cx, cy = self.cap_xy
        z0 = LID_H - CAP_IN
        collar = C._rrect(mt + 2 * (s + COLLAR_T), mw + 2 * (s + COLLAR_T), LID_H - z0, 3.0, z0)
        out = out.union(collar.translate((cx, cy, 0)))
        pocket = C._rrect(mt + 2 * s, mw + 2 * s, CAP_IN, 1.5, z0 + 2.0)
        window = C._rrect(mt - 3.0, mw - 7.0, 6, 1.0, z0 - 1)
        return out.cut(pocket.translate((cx, cy, 0.01))).cut(window.translate((cx, cy, 0)))

    def gasket(self):
        return E.gasket(self.a, self.b, n=self.n)

    def top_z(self):
        """Altura de la cara superior de la tapa (apoya contra el fondo de la estación)."""
        return self.h + LID_H


PH = Cartridge("ph", "ph4502c", 90, 16.5, 3, 30.0, "pH")
TDS = Cartridge("tds", "tds", 90, P.PORT_D, 3, 30.0, "TDS")
TEMP = Cartridge("temp", "ds_adapt", 0, P.PORT_D, 3, 30.0, "T°", n=4)
ALL = (PH, TDS, TEMP)
