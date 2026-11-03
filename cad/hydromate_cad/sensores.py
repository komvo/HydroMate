"""Sensores comprados y sus cables, simplificados para los renders de presentación.

Formas aproximadas de lo que hay en el presupuesto: sonda de pH con tapa y bulbo
de vidrio, sonda TDS de dos pines, DS18B20 en tubo de acero, flotador horizontal,
BH1750 en domo, DS18B20 exterior en protector solar y bomba sumergible.
Coordenadas globales de la escena (scene.py): centro del depósito, piso z=0, frente -Y.
"""
import cadquery as cq

from . import cartridge as K
from . import conectores as CN
from . import dosis as DS
from . import lid_layout
from . import params as P
from . import station as S

V = cq.Vector
L, W, H = P.DEPOT[0]
COLLAR_TOP = H + 13.6          # cara superior del collar (out/REPORT: collar 54 mm, 40 bajo la tapa)
WATER_Z = 240.0
LUX_AT = (-225.0, -40.0)
SHIELD_AT = (-L / 2 - 45, 40.0, 230.0)
PUMP_AT = (120.0, 70.0)
DOSE_AT = (185.0, 120.0)        # centro del módulo de dosificación sobre la tapa


def _cyl(r, z0, z1, x, y):
    return cq.Solid.makeCylinder(r, z1 - z0, V(x, y, z0))


def station_origin():
    from . import parts, scene
    return V(-165.0, -W / 2 - parts.PLATE_T - (S.D / 2 + 6), scene.BODY_H - 15 - S.H)


def probes():
    """[(rol, sólido)] de las tres sondas en sus collares y lo que queda de cable arriba."""
    out = []
    x, y = lid_layout.HOLES["pH"][:2]
    out += [("probe", _cyl(6.0, 215, COLLAR_TOP + 14, x, y)),                    # cuerpo epóxico
            ("probe_cap", _cyl(7.2, COLLAR_TOP + 2, COLLAR_TOP + 18, x, y)),     # tapa superior
            ("glass", cq.Solid.makeSphere(4.6, V(x, y, 214))),                    # bulbo de vidrio
            ("guard", _cyl(6.3, 200, 226, x, y).cut(_cyl(5.3, 199, 227, x, y)))]  # protector abierto
    x, y = lid_layout.HOLES["TDS"][:2]
    out += [("probe", _cyl(6.5, 210, 262, x, y))]
    for dx in (-2.5, 2.5):
        out.append(("steel", _cyl(0.7, 198, 211, x + dx, y)))
    x, y = lid_layout.HOLES["T agua"][:2]
    out += [("steel", _cyl(3.0, 205, 255, x, y)),
            ("steel", cq.Solid.makeSphere(3.0, V(x, y, 205)))]
    return out


def others():
    """Flotador, BH1750 en domo, protector solar con DS18B20 y bomba sumergible."""
    out = []
    fx, fz, yw = P.HFLOAT_X, P.LEVEL_FROM_FLOOR, -W / 2
    out += [("float", cq.Solid.makeCylinder(9, 18, V(fx, yw - 14, fz), V(0, 1, 0))),
            ("float", cq.Solid.makeCylinder(4, 45, V(fx, yw + 4, fz), V(0, 1, 0))),
            ("float", cq.Solid.makeCylinder(13, 22, V(fx - 11, yw + 55, fz), V(1, 0, 0)))]
    lx, ly = LUX_AT
    out += [("sensor_shell", _cyl(19, H, H + 7, lx, ly)),
            ("dome", cq.Solid.makeSphere(15, V(lx, ly, H + 7)).cut(_cyl(20, H - 20, H + 7, lx, ly)))]
    sx, sy, sz = SHIELD_AT
    for i in range(6):                                   # platos apilados del protector solar
        z = sz - 30 + i * 10
        plate = cq.Solid.makeCone(32 - i * 1.2, 22 - i * 1.2, 5, V(sx, sy, z))
        out.append(("sensor_shell", plate.cut(_cyl(14, z - 1, z + 6, sx, sy)) if i < 5 else plate))
    out += [("sensor_shell", cq.Solid.makeBox(45, 8, 70, V(sx, sy - 4, sz - 50))),
            ("steel", _cyl(3.0, sz - 26, sz + 10, sx, sy))]
    px, py = PUMP_AT
    out += [("pump", cq.Solid.makeBox(62, 46, 40, V(px - 31, py - 23, 2))),
            ("pump", _cyl(8, 42, 52, px, py))]
    return out


def dosing():
    """[(rol, sólido)] del módulo de dosificación colocado sobre la tapa."""
    off = V(DOSE_AT[0], DOSE_AT[1], H)
    return [(r, s.translate(off)) for r, s in DS.printed() + DS.bottles() + DS.valves()]


def _cart_port(c, x_dock, drop=0.0):
    o = station_origin()
    cx = o.x + x_dock
    y = o.y + S.Y_ELEC - c.cap_xy[1] - (c.b + 1.5)
    z = o.z - S.PLINTH - c.top_z() + P.FLOOR + 12 - drop
    return cx, y, z


def cables(drop=0.0):
    """[(rol, radio, puntos)] de cada cable o manguera, para dibujarlos como tubo suave."""
    o = station_origin()
    out = []
    tops = {"pH": COLLAR_TOP + 18, "TDS": COLLAR_TOP, "T agua": COLLAR_TOP}
    for (name, key), c, xd in zip((("pH", "ph"), ("TDS", "tds"), ("T agua", "temp")), K.ALL, S._dock_xs()):
        hx, hy = lid_layout.HOLES[name][:2]
        px, py, pz = _cart_port(c, xd, drop)
        k = (hx - 175) / 55          # -1, 0, 1: separa un poco los tres cables
        # por la tapa hacia el frente, baja pegado a la estación y entra por abajo con un bucle de goteo
        out.append(("cable", 2.2, [(hx, hy, tops[name]), (hx, hy, tops[name] + 26), (hx - 25, hy - 40, tops[name] + 30),
                          (-40 + 7 * k, -W / 2 + 25, H + 12), (-76 + 6 * k, -W / 2 - 6, H + 9),
                          (-80 + 6 * k, -W / 2 - 14, H - 40), (-82 + 6 * k, -W / 2 - 16, 70),
                          (px + 28, -296, 8), (px + 4, -352, 8), (px, py - 18, pz - 6), (px, py - 2, pz)]))

    # sensores por cable: del sensor a la salida del macho en su toma lateral
    def port(name):
        (x, y, z), sx = CN.male_exit(name)
        return (o.x + x, o.y + y, o.z + z), sx

    (ex, ey, ez), _ = port("NIV")
    fx, fz = P.HFLOAT_X, P.LEVEL_FROM_FLOOR
    out.append(("cable", 2.0, [(fx, -W / 2 - 14, fz), (fx, -W / 2 - 30, fz - 10), (fx - 30, -300, 4),
                      (-250, -330, 4), (ex - 28, ey - 6, ez - 50), (ex - 22, ey, ez), (ex, ey, ez)]))
    (ex, ey, ez), _ = port("LUX")
    lx, ly = LUX_AT
    out.append(("cable", 2.0, [(lx, ly - 19, H + 3), (lx - 4, ly - 45, H + 6), (lx - 25, -W / 2 + 30, H + 10),
                      (lx - 45, -W / 2 - 5, H + 14), (lx - 70, -W / 2 - 22, H - 60),
                      (ex - 24, ey - 4, ez + 30), (ex - 18, ey, ez), (ex, ey, ez)]))
    (ex, ey, ez), _ = port("T EX")
    sx, sy, sz = SHIELD_AT
    out.append(("cable", 2.0, [(sx, sy, sz - 26), (sx, sy - 12, sz - 40), (sx, -150, sz - 45),
                      (ex - 30, ey + 10, ez + 20), (ex - 18, ey, ez), (ex, ey, ez)]))
    (ex, ey, ez), _ = port("BOMBA")
    px, py = PUMP_AT
    out.append(("cable", 2.8, [(px + 31, py, 30), (px + 50, py - 40, 60), (110, -200, 200), (70, -W / 2 + 12, 318),
                      (50, -W / 2 + 4, H + 12), (30, -W / 2 - 12, H - 30), (5, -W / 2 - 22, 200),
                      (ex + 30, ey + 6, ez + 30), (ex + 18, ey, ez), (ex, ey, ez)]))
    # manguera de la bomba a la base de la torre
    out.append(("cable", 7.0, [(px, py, 50), (px - 5, py - 5, 75), (px - 25, py - 25, 80), (55, 50, 60)]))
    # mangueras de dosificación: frasco → válvula → dentro del depósito
    dx, dy = DOSE_AT
    for r, pts in DS.tubes():
        out.append(("tube", r, [(x + dx, y + dy, z + H) for x, y, z in pts]))
    # cable Ethernet de la grapa del dosificador; cerca de la estación se divide en dos colas
    cx, cy, cz = DS.cable_entry()
    sx, sy, sz = cx + dx, cy + dy, cz + H
    (dx1, dy1, dz1), _ = port("DOSIS")
    (lx1, ly1, lz1), _ = port("LUZ")
    split = (dx1 + 40, dy1 - 18, (dz1 + lz1) / 2 + 6)
    out.append(("ethernet", 3.0, [(sx, sy + 12, sz), (sx, sy - 8, sz), (sx - 50, -40, H + 9),
                                  (-20, -W / 2 + 20, H + 9), (-40, -W / 2 - 8, H + 5),
                                  (-42, -W / 2 - 20, H - 50), (split[0] + 6, split[1] + 4, split[2] + 20), split]))
    out.append(("shrink", 3.6, [split, (split[0] - 6, split[1], split[2] - 3)]))
    for (ex, ey, ez) in ((dx1, dy1, dz1), (lx1, ly1, lz1)):
        out.append(("ethernet", 1.9, [(split[0] - 6, split[1], split[2] - 3), (ex + 22, ey - 6, ez),
                                      (ex + 10, ey, ez), (ex, ey, ez)]))
    # luces: del anillo baja por la torre entre los netpots, cruza la tapa y llega a LUCES
    from . import luces
    (ex, ey, ez), _ = port("LUCES")
    pts = [(x, y, z + H) for x, y, z in luces.cable_path()]
    x0, y0, _ = pts[-1]
    pts += [(x0 + 10, y0 - 40, H + 8), (-10, -W / 2 + 25, H + 9), (-30, -W / 2 - 6, H + 6),
            (-34, -W / 2 - 18, H - 40), (ex + 34, ey - 10, ez + 26), (ex + 14, ey, ez), (ex, ey, ez)]
    out.append(("cable", 2.2, pts))
    # dentro del módulo: el Ethernet se abre en cuatro cables de servo
    bx, by, bz = DS.BREAKOUT
    out.append(("ethernet", 3.0, [(cx + dx, cy + dy + 12, cz + H), (bx + dx, by + dy - 14, bz + H - 12),
                                  (bx + dx, by + dy - 2, bz + H)]))
    out.append(("shrink", 3.6, [(bx + dx, by + dy - 6, bz + H), (bx + dx, by + dy, bz + H)]))
    for _, pts in DS.servo_leads():
        out.append(("servo_lead", 1.2, [(x + dx, y + dy, z + H) for x, y, z in pts]))
    return out
