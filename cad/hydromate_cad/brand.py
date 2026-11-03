"""Símbolo de la marca (gota-hoja-circuito) como polígonos 2D para grabar o incrustar.

Misma geometría que docs/marca/logo/isotipo.svg: gota inclinada 12°, nervadura curva,
dos ramas a 45° con sensores y tallo que continúa la curva. Se trabaja en el espacio
del SVG (100 unidades, y hacia abajo) y se entrega en milímetros con v hacia arriba.
"""
import math

from shapely import affinity
from shapely.geometry import LineString, Point, Polygon
from shapely.ops import unary_union

K, BLEND, STEM_T, TILT = 1.5, 0.45, 0.16, 12.0
VEIN_W, PAD_R = 5.6, 4.6

HOJA, AGUA = "#4C9F38", "#1A9FB5"      # paleta Sol


def _bez(p0, p1, p2, p3, n=32):
    return [tuple((1-t)**3*a + 3*(1-t)**2*t*b + 3*(1-t)*t*t*c + t**3*d for a, b, c, d in zip(p0, p1, p2, p3))
            for t in (i / n for i in range(n + 1))]


def _quad(p0, p1, p2, n=16):
    return [tuple((1-t)**2*a + 2*(1-t)*t*b + t*t*c for a, b, c in zip(p0, p1, p2))
            for t in (i / n for i in range(n + 1))]


def _arc(a0, a1, n=48):
    return [(50 + 32 * math.cos(math.radians(a0 + (a1 - a0) * i / n)),
             63 + 32 * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)]


def _raw():
    """Partes del símbolo en el espacio del SVG (sin girar)."""
    fy = K / 1.84
    T = 63 - 59 * fy
    c1x = 69 + (1.84 - K) * 8
    mix = lambda p, q: (p[0] + (q[0] - p[0]) * BLEND, p[1] + (q[1] - p[1]) * BLEND)
    tip = mix((50, T), (58, T + 2))
    r1 = mix((c1x, 63 - 36*fy), (66, 63 - 38*fy))
    r2 = mix((82, 63 - 18*fy), (82, 63 - 22*fy))
    l1 = mix((18, 63 - 18*fy), (18, 63 - 20*fy))
    l2 = mix((100 - c1x, 63 - 36*fy), (26, 63 - 47*fy))
    drop = Polygon(_bez(tip, r1, r2, (82, 63)) + _arc(0, 180) + _bez((18, 63), l1, l2, tip))

    M = [(50, 95), (50, 70), (50.8, 44), tip]
    cub = lambda t: tuple((1-t)**3*p + 3*(1-t)**2*t*q + 3*(1-t)*t*t*r + t**3*u for p, q, r, u in zip(*M))

    def t_at_y(y):
        lo, hi = 0.0, 1.0
        for _ in range(40):
            mid = (lo + hi) / 2
            lo, hi = (mid, hi) if cub(mid)[1] > y else (lo, mid)
        return (lo + hi) / 2

    curve = lambda t0, t1, n=40: [cub(t0 + (t1 - t0) * i / n) for i in range(n + 1)]

    # nervadura, ramas y sensores
    lb, rb, dx = cub(t_at_y(61)), cub(t_at_y(75)), 12
    lp, rp = (lb[0] - dx, lb[1] - dx), (rb[0] + dx, rb[1] - dx)
    lines = [LineString(curve(t_at_y(88), t_at_y(29))),
             LineString([lb, lp, (lp[0], lp[1] - 5)]),
             LineString([rb, rp, (rp[0], rp[1] - 5)])]
    vein = unary_union([ln.buffer(VEIN_W / 2, quad_segs=12) for ln in lines]
                       + [Point(lp[0], lp[1] - 8.2).buffer(PAD_R, quad_segs=16),
                          Point(rp[0], rp[1] - 8.2).buffer(PAD_R, quad_segs=16)])

    # mitad del agua: contorno derecho, esquina inferior suavizada y regreso por la nervadura
    tb = t_at_y(91.5)
    A = _arc(0, 80)
    right = Polygon(_bez(tip, r1, r2, (82, 63)) + A + _quad(A[-1], (51.2, 95.1), cub(tb))
                    + curve(tb, 1.0)[1:])
    right = right.buffer(0).intersection(drop)

    # tallo: prolongación de la curva bajo la gota, más fino hacia la punta
    t_in, t_end, n = t_at_y(91), -STEM_T, 14
    cp = [cub(t_in + (t_end - t_in) * i / n) for i in range(n + 1)]
    left_side, right_side = [], []
    for i, p in enumerate(cp):
        q, o = cp[min(i + 1, n)], cp[max(i - 1, 0)]
        ln = math.hypot(q[0] - o[0], q[1] - o[1]) or 1
        nx, ny = (q[1] - o[1]) / ln, -(q[0] - o[0]) / ln
        w = 4.0 + (2.1 - 4.0) * i / n
        left_side.append((p[0] + nx * w, p[1] + ny * w))
        right_side.append((p[0] - nx * w, p[1] - ny * w))
    stem = unary_union([Polygon(left_side + right_side[::-1]), Point(cp[-1]).buffer(2.1, quad_segs=8)])

    left = unary_union([drop, stem]).difference(right)
    return {"left": left, "right": right, "vein": vein, "outline": unary_union([drop, stem])}


def symbol(height, center=(0.0, 0.0)):
    """Polígonos del símbolo en mm (u a la derecha, v hacia arriba), centrados por su contorno.

    Devuelve {"left", "right", "vein", "outline"}; left y right ya vienen sin la nervadura.
    """
    parts = _raw()
    out = {}
    for name, g in parts.items():
        g = affinity.rotate(g, TILT, origin=(50, 63))          # mismo giro que el SVG
        out[name] = affinity.scale(g, 1, -1, origin=(0, 0))     # y hacia arriba
    x0, y0, x1, y1 = out["outline"].bounds
    s = height / (y1 - y0)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    for name in out:
        g = affinity.translate(out[name], -cx, -cy)
        out[name] = affinity.translate(affinity.scale(g, s, s, origin=(0, 0)), *center)
    out["left"] = out["left"].difference(out["vein"])
    out["right"] = out["right"].difference(out["vein"])
    return out


def polygons(geom):
    """Lista de Polygon a partir de Polygon o MultiPolygon."""
    return list(geom.geoms) if hasattr(geom, "geoms") else [geom]
