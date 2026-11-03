"""Conectores Superseal 1.5 como cajas simples: comprobar holguras y dibujarlos en renders.

Medidas de TE en params.SS_FEMALE / SS_MALE (espesor, ancho, largo). La estación lleva
la hembra; el módulo, el macho, que envuelve a la hembra al conectarse.
Coordenadas de la estación (station.py) salvo que se diga otra cosa.
"""
import cadquery as cq

from . import cartridge as K
from . import params as P
from . import station as S

V = cq.Vector
GAP = 1.0            # el macho conectado queda a 1 mm de la pared
CABLE_D = 5.0


def _box(x0, x1, y0, y1, z0, z1):
    return cq.Solid.makeBox(x1 - x0, y1 - y0, z1 - z0, V(x0, y0, z0))


def _cyl(d, h, base, direction):
    return cq.Solid.makeCylinder(d / 2, h, V(*base), V(*direction))


PLUGGED = ("NIV", "LUX", "T EX", "BOMBA", "DOSIS", "LUZ", "LUCES")   # LUZ lleva el 4.º canal de dosificación (Proteus no tiene canal de luz)


def side(with_male=True, stubs=True):
    """Tomas de los costados: [(rol, nombre, sólido)]. Rol: hembra, macho, cable, tapon.

    stubs agrega un tramo corto de cable; los renders lo omiten porque trazan el cable completo.
    """
    out = []
    w = S.WO / 2
    plugged = set(PLUGGED)
    for docks, sx in ((S.SIDE_DOCKS, 1), (S.LEFT_DOCKS, -1)):
        for (name, n), z in zip(docks, S.SIDE_ZS):
            ft, fw, fl = P.SS_FEMALE[n]
            mt, mw, ml = P.SS_MALE[n]
            y = S.Y_ELEC
            inside = fl - P.SS_OUT
            f = _box(w - S.T - inside, w + P.SS_OUT, y - fw / 2, y + fw / 2, z - ft / 2, z + ft / 2)
            out.append(("hembra", name, f if sx > 0 else f.mirror("YZ")))
            if not with_male:
                continue
            if name in plugged:
                m = _box(w + GAP, w + GAP + ml, y - mw / 2, y + mw / 2, z - mt / 2, z + mt / 2)
                c1 = _cyl(CABLE_D, 25, (w + GAP + ml, y, z), (1, 0, 0))
                c2 = _cyl(CABLE_D, 70, (w + GAP + ml + 25, y, z), (0, 0, -1))
                parts_ = [("macho", m)] + ([("cable", c1), ("cable", c2)] if stubs else [])
                for role, s in parts_:
                    out.append((role, name, s if sx > 0 else s.mirror("YZ")))
            else:
                cap = _box(w + GAP, w + GAP + 24, y - mw / 2, y + mw / 2, z - mt / 2, z + mt / 2)
                out.append(("tapon", name, cap if sx > 0 else cap.mirror("YZ")))
    return out


def male_exit(name):
    """Punto (coordenadas de la estación) donde el cable sale del macho de una toma lateral."""
    w = S.WO / 2
    for docks, sx in ((S.SIDE_DOCKS, 1), (S.LEFT_DOCKS, -1)):
        for (n_, n), z in zip(docks, S.SIDE_ZS):
            if n_ == name:
                return (sx * (w + GAP + P.SS_MALE[n][2]), S.Y_ELEC, z), sx
    raise KeyError(name)


def floor():
    """Hembras del piso: sobresalen FLOOR_OUT hacia abajo dentro de su pozo."""
    out = []
    for (name, n), x in zip(S.SENSOR_DOCKS, S._dock_xs()):
        ft, fw, fl = P.SS_FEMALE[n]
        out.append(("hembra", name, _box(x - ft / 2, x + ft / 2, S.Y_ELEC - fw / 2, S.Y_ELEC + fw / 2,
                                         -S.FLOOR_OUT, fl - S.FLOOR_OUT)))
    return out


def cartridge_male(c):
    """Macho fijo en el collar de la tapa, en coordenadas de la tapa (origen en su base)."""
    mt, mw, ml = P.SS_MALE[c.pins]
    cx, cy = c.cap_xy
    z0 = K.LID_H - K.CAP_IN + 2.0
    return _box(cx - mt / 2, cx + mt / 2, cy - mw / 2, cy + mw / 2, z0, z0 + ml)


def cartridge_offsets():
    """Desplazamiento de cada cartucho conectado, en coordenadas de la estación."""
    return [(c, V(x - c.cap_xy[0], S.Y_ELEC - c.cap_xy[1], -S.PLINTH - c.top_z()))
            for c, x in zip(K.ALL, S._dock_xs())]


def check(step_dir):
    """Volumen de choque de cada conector con la estación (debe ser 0)."""
    from pathlib import Path
    body = cq.importers.importStep(str(Path(step_dir) / "station_body.step")).val()
    rows = []
    for role, name, s in side():
        if role == "cable":
            continue
        # la hembra atraviesa su hueco en la pared a propósito: se mide solo lo que queda fuera de él
        if role == "hembra":
            w = S.WO / 2
            outside = _box(w + 0.2, w + 40, -200, 200, -50, 300)
            inner = _box(-w + S.T + 0.2, w - S.T - 0.2, -200, 200, -50, 300)
            probe = s.intersect(outside.fuse(outside.mirror("YZ")).fuse(inner))
        else:
            probe = s
        rows.append((f"costado {role}", name, probe.intersect(body).Volume()))
    for role, name, s in floor():
        probe = s.intersect(_box(-200, 200, -200, 200, S.T + 0.2, 300).fuse(_box(-200, 200, -200, 200, -50, -0.2)))
        rows.append(("piso hembra", name, probe.intersect(body).Volume()))
    for c, off in cartridge_offsets():
        m = cartridge_male(c).translate(off + V(0, 0, c.h))
        rows.append(("cartucho macho", c.name, m.intersect(body).Volume()))
    return rows


if __name__ == "__main__":
    from pathlib import Path
    out = Path(__file__).resolve().parent.parent / "out" / "step"
    bad = 0
    for kind, name, vol in check(out):
        flag = "OK" if vol < 0.5 else "CHOCA"
        bad += flag != "OK"
        print(f"{flag:5s} {kind:16s} {name:6s} {vol:8.1f} mm3")
    raise SystemExit(1 if bad else 0)
