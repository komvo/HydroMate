"""DOSE-01: dosificación por gravedad (decisión D67), impresa y sin electrónica propia.

Cuatro frascos impresos en PETG, de pie sobre una repisa; cada uno drena por un
embudo a una espiga en el fondo, baja por manguera de silicona a su válvula y cruza
la tapa del depósito. El módulo se atornilla sobre la tapa para que el frasco siempre
quede arriba de la salida. Sin presión: la tapa del frasco solo cubre y ventila.

Válvulas: las pinch con SG90 que ya están impresas (Thingiverse 5367793, CC BY-NC).
No se copia su geometría: la base trae dos paneles verticales con los barrenos de sus
dos tornillos y la manguera baja derecho por el canal de la válvula, como en el
proyecto original. Cada servo recibe su PWM directo de un GPIO del ESP32 (13, 26, 18,
19) y se alimenta del XL4015 #2 a 5–6 V. Un solo cable Ethernet llega de las tomas DOSIS
y LUZ de la estación y se abre en el módulo en los cuatro cables de servo (D70), sin caja.

Origen: centro de la base, apoyada en la tapa (z=0). Frente = -Y (lado de la estación).
"""
import cadquery as cq

from . import params as P
from . import common as C

PITCH = 72.0                    # separación entre canales
CH = [(-PITCH / 2, PITCH / 2, "A"), (PITCH / 2, PITCH / 2, "B"),
      (-PITCH / 2, -PITCH / 2, "pH+"), (PITCH / 2, -PITCH / 2, "pH-")]
SIDE = 2 * PITCH + 16           # 160: base y repisa
BASE_T, SHELF_T = 5.0, 6.0
FRONT = 20.0                    # ceja al frente con la grapa del cable Ethernet
POST_H = 100.0                  # alto de los paneles: de la base a la repisa
PANEL_T = 8.0
# Válvula pinch (medida de sus STL): placa 40×45.5×10, canal de manguera a lo largo de
# su eje X, a 18.4 mm del centro y a 4.5 mm de la cara que apoya; dos tornillos de
# 2.2 mm en (±7, -9). Con el soporte y el SG90 sobresale ≈45 mm del panel.
VALVE = (40.0, 45.5)
VALVE_TUBE_Y, VALVE_TUBE_Z = -18.4, 4.5
VALVE_SCREWS = [(-7.0, -9.0), (7.0, -9.0)]
VALVE_Z = BASE_T + 52.0         # centro de la válvula sobre la base
TUBE_OD, TUBE_ID = 6.0, 4.0     # silicona
TUBE_HOLE = 10.0                # paso de manguera por la base y la tapa del depósito
CRADLE_H = 30.0
SHELF_Z = BASE_T + POST_H       # cara inferior de la repisa

# Frasco impreso: paredes sólidas (sin relleno), embudo al fondo y espiga integrada
BW, BH = 64.0, 130.0            # exterior: 64×64, 130 de alto (≈330 mL)
WALL = 2.5
SKIRT = 4.0                     # faldón: el frasco apoya en él; la espiga sale por la repisa
FUNNEL_H = 32.0                 # embudo de las esquinas a la salida (≈40° en la diagonal)
BARB_L, BARB_D, BARB_RIDGE, BORE = 16.0, 4.6, 5.4, 2.4
LID_T, LID_LIP, LID_CLEAR = 3.0, 6.0, 0.6


def _rbox(w, d, h, r, z0=0.0, y0=0.0):
    return (cq.Workplane("XY").box(w, d, h, centered=(True, True, False))
            .edges("|Z").fillet(r).translate((0, y0, z0)))


def _panel_y(cy):
    """Cara del panel que lleva las válvulas de los canales con centro cy (la manguera queda a 4.5 mm)."""
    return cy - VALVE_TUBE_Z if cy > 0 else cy + VALVE_TUBE_Z


def _valve_frame(x, y):
    """Coordenadas locales de la válvula → módulo. Local: X a lo largo del canal (vertical),
    Y a lo ancho de la placa (horizontal; el cuerpo crece hacia el costado), Z separación del panel."""
    sx = -1 if x < 0 else 1
    sy = -1 if y < 0 else 1
    face = _panel_y(y)

    def to_mod(lx, ly, lz):
        return (x + sx * (ly - VALVE_TUBE_Y), face + sy * lz, VALVE_Z + lx)
    return to_mod


def base():
    """Placa sobre la tapa con dos paneles verticales para las válvulas y la grapa del cable al frente."""
    y0 = -FRONT / 2
    out = _rbox(SIDE, SIDE + FRONT, BASE_T, 8.0, 0, y0)
    for x, y, _ in CH:
        out = out.cut(cq.Workplane("XY").center(x, y).circle(TUBE_HOLE / 2).extrude(BASE_T + 1))
    for cy in (-PITCH / 2, PITCH / 2):
        yc = _panel_y(cy) + (PANEL_T / 2 if cy < 0 else -PANEL_T / 2)
        panel = cq.Workplane("XY").box(SIDE - 6, PANEL_T, POST_H, centered=(True, True, False)).translate((0, yc, BASE_T))
        # ventana al centro (aligera y deja pasar los cables de los servos)
        panel = panel.cut(cq.Workplane("XY").box(30, PANEL_T + 2, POST_H - 40, centered=(True, True, False))
                          .translate((0, yc, BASE_T + 20)))
        for cx in (-PITCH / 2, PITCH / 2):
            to_mod = _valve_frame(cx, cy)
            for lx, ly in VALVE_SCREWS:          # piloto de 1.8 mm para tornillo de 2.2
                px, _, pz = to_mod(lx, ly, 0)
                panel = panel.cut(cq.Solid.makeCylinder(0.9, PANEL_T + 4, cq.Vector(px, yc - PANEL_T / 2 - 2, pz),
                                                        cq.Vector(0, 1, 0)))
        for px in (-SIDE / 2 + 16, SIDE / 2 - 16):   # insertos para la repisa
            panel = panel.cut(cq.Workplane("XY").workplane(offset=BASE_T + POST_H - P.INSERT_DEPTH - 1)
                              .center(px, yc).circle(P.INSERT_D / 2).extrude(P.INSERT_DEPTH + 2))
        out = out.union(panel)
    # tornillos a la tapa del depósito (M4)
    for x in (-SIDE / 2 + 9, SIDE / 2 - 9):
        for y in (-SIDE / 2 - FRONT + 9, SIDE / 2 - 9):
            out = out.cut(cq.Workplane("XY").center(x, y).circle(2.25).extrude(BASE_T + 1))
    # grapa del cable Ethernet (Ø6): dos postes con ranura para un cincho
    gx, gy = CABLE_IN[0], CABLE_IN[1]
    for dx in (-8.0, 8.0):
        post = _rbox(6, 6, 12, 1.5, BASE_T).translate((gx + dx, gy, 0))
        post = post.cut(cq.Workplane("XY").box(8, 2.2, 4).translate((gx + dx, gy, BASE_T + 7)))
        out = out.union(post)
    return out


def shelf():
    """Repisa con cuatro cunas: el frasco apoya su faldón y la espiga baja por el centro."""
    out = _rbox(SIDE, SIDE, SHELF_T, 8.0)
    for x, y, name in CH:
        cradle = _rbox(BW + 2 * 2.4 + 1, BW + 2 * 2.4 + 1, CRADLE_H, 6.0, SHELF_T).cut(
            _rbox(BW + 1, BW + 1, CRADLE_H + 2, 5.0, SHELF_T))
        # muesca al frente para tomar el frasco y etiqueta grabada del canal
        cradle = cradle.cut(cq.Workplane("XY").box(BW * 0.4, 20, CRADLE_H, centered=(True, True, False))
                            .translate((0, -(BW / 2 + 2), SHELF_T + 12)))
        out = out.union(cradle.translate((x, y, 0)))
        out = out.cut(cq.Workplane("XY").center(x, y).circle(TUBE_HOLE / 2 + 1).extrude(SHELF_T + 1))
        label = (cq.Workplane("XZ").workplane(offset=-(y - BW / 2 - 3.4))
                 .center(x, SHELF_T + 6).text(name, 6, -0.8, kind="bold", halign="center", valign="center"))
        out = out.cut(label)
    for cy in (-PITCH / 2, PITCH / 2):
        yc = _panel_y(cy) + (PANEL_T / 2 if cy < 0 else -PANEL_T / 2)
        for px in (-SIDE / 2 + 16, SIDE / 2 - 16):
            out = out.cut(cq.Workplane("XY").center(px, yc).circle(P.M3_CLEAR / 2).extrude(SHELF_T + 1))
    return out


def bottle():
    """Frasco impreso de una pieza: faldón, embudo con salida al centro y espiga para la manguera.

    Se imprime boca abajo (el borde sobre la cama): el embudo queda como techo a ~40° y la
    espiga es lo último que se imprime. Sin relleno: 6 perímetros (≈2.5 mm) y 6 capas de piso.
    """
    r = 6.0
    inner = BW - 2 * WALL
    z_f = SKIRT                          # punta del embudo (cara exterior)
    z_top_f = SKIRT + FUNNEL_H           # donde el embudo llega a las paredes
    walls = _rbox(BW, BW, BH, r).cut(_rbox(inner, inner, BH + 2, r - WALL, -1))
    # embudo: casco entre una pirámide-cono exterior e interior
    # arriba el embudo termina en un rectángulo redondeado metido en la pared: el exterior a
    # media pared y el interior 0.2 más grande que el hueco (la pared lo rellena). Con un
    # cuadrado de esquinas vivas 0.01 más chico quedaba un anillo de 0.005 mm sin cerrar.
    def _loft(r0, z0, w, rr, z1):
        top = _rbox(w, w, 1, rr, z1 - 1).faces(">Z").wires().val()
        return cq.Workplane().add(cq.Solid.makeLoft([cq.Wire.makeCircle(r0, cq.Vector(0, 0, z0), cq.Vector(0, 0, 1)),
                                                     top], True))
    outer_f = _loft(BARB_D / 2 + WALL, z_f, inner + WALL, r - WALL / 2, z_top_f)
    inner_f = _loft(BORE / 2 + 0.6, z_f + WALL, inner + 0.2, r - WALL + 0.1, z_top_f + 0.01)
    funnel = outer_f.cut(inner_f)
    # espiga hacia abajo: dos crestas para que la silicona no se salga
    barb = cq.Workplane("XY").workplane(offset=z_f - BARB_L).circle(BARB_D / 2).extrude(BARB_L + WALL)
    for k in (2.0, 7.0):
        barb = barb.union(cq.Workplane("XY").workplane(offset=z_f - BARB_L + k)
                          .circle(BARB_RIDGE / 2).workplane(offset=3).circle(BARB_D / 2).loft())
    out = walls.union(funnel).union(barb)
    out = out.cut(cq.Workplane("XY").workplane(offset=z_f - BARB_L - 1).circle(BORE / 2).extrude(BARB_L + WALL + 3))
    return out


def bottle_lid():
    """Tapa que solo se apoya: labio que centra y barreno de ventila (imprimir 4)."""
    inner = BW - 2 * WALL - LID_CLEAR
    out = _rbox(BW, BW, LID_T, 6.0)
    out = out.union(_rbox(inner, inner, LID_LIP, 6.0 - WALL, -LID_LIP + 0.01)
                    .cut(_rbox(inner - 4, inner - 4, LID_LIP + 2, 2.0, -LID_LIP - 1)))
    out = out.cut(cq.Workplane("XY").center(BW / 2 - 12, BW / 2 - 12).circle(1.2).extrude(LID_T + 1))
    # agarradera
    return out.union(_rbox(26, 8, 7, 3.0, LID_T - 0.01))


# --- Colocación para renders --------------------------------------------------
LIQUID = {"A": "liquid_a", "B": "liquid_b", "pH+": "liquid_up", "pH-": "liquid_down"}


def bottles():
    """[(rol, sólido)] frascos impresos de pie con su tapa y el líquido adentro."""
    out = []
    z0 = SHELF_Z + SHELF_T
    b, lid = bottle().val(), bottle_lid().val()
    inner = BW - 2 * WALL - 1
    for x, y, name in CH:
        out.append(("bottle", b.translate(cq.Vector(x, y, z0))))
        out.append(("bottle_lid", lid.translate(cq.Vector(x, y, z0 + BH))))
        liq = _rbox(inner, inner, 55, 5.0, z0 + SKIRT + FUNNEL_H + 1).translate((x, y, 0)).val()
        out.append((LIQUID[name], liq))
    return out


def valves():
    """Envolvente de cada válvula pinch montada en su panel (placa, soporte, SG90 y disco)."""
    out = []

    def block(to_mod, l0, l1):
        pts = [to_mod(lx, ly, lz) for lx in (l0[0], l1[0]) for ly in (l0[1], l1[1]) for lz in (l0[2], l1[2])]
        xs, ys, zs = zip(*pts)
        return cq.Solid.makeBox(max(xs) - min(xs), max(ys) - min(ys), max(zs) - min(zs),
                                cq.Vector(min(xs), min(ys), min(zs)))

    for x, y, _ in CH:
        f = _valve_frame(x, y)
        sy = -1 if y < 0 else 1
        out.append(("valve", block(f, (-20, -22.75, 0), (20, 22.75, 9.5))))      # placa con el canal
        out.append(("valve", block(f, (-10, -19.3, 9.5), (10, 19.3, 20.4))))     # soporte del servo
        out.append(("servo", block(f, (-6.1, -11.0, 20.4), (6.1, 11.5, 43.0))))  # SG90
        out.append(("servo", block(f, (-6.1, -16.0, 36.0), (6.1, 16.5, 38.5))))  # orejas
        cx_, cy_, cz_ = f(0, 22.75, 0)
        out.append(("valve", cq.Solid.makeCylinder(15, 4.8, cq.Vector(cx_, cy_, cz_), cq.Vector(0, sy, 0))))
    return out


def tubes(depth=70.0):
    """[(radio, puntos)] de cada manguera: baja derecho de la espiga, por el canal de la válvula, a la tapa."""
    out = []
    z_tip = SHELF_Z + SHELF_T + SKIRT - BARB_L
    for x, y, _ in CH:
        out.append((TUBE_OD / 2, [(x, y, z_tip + 4), (x, y, z_tip - 10), (x, y, VALVE_Z),
                                  (x, y, BASE_T + 4), (x, y, 0), (x, y, -depth)]))
    return out


CABLE_IN = (0.0, -SIDE / 2 - FRONT / 2)     # grapa del cable sobre la base (x, y)
BREAKOUT = (0.0, -SIDE / 2 + 30.0, BASE_T + 30.0)   # donde se abre el cable, frente a los paneles


def cable_entry():
    """Punto donde el cable Ethernet llega a la grapa, en coordenadas del módulo."""
    return CABLE_IN[0], CABLE_IN[1] - 10, BASE_T + 4


def servo_leads():
    """[(canal, puntos)] cable de cada servo desde donde se abre el Ethernet; los de atrás
    cruzan por las ventanas de los paneles."""
    out = []
    bx, by, bz = BREAKOUT
    for x, y, name in CH:
        f = _valve_frame(x, y)
        end = f(0, -11.0, 31.0)               # salida del cable del SG90
        if y < 0:
            pts = [(bx, by, bz), (x * 0.4, by - 6, bz + 10), (end[0], end[1] - 6, end[2]), end]
        else:
            pts = [(bx, by, bz), (0, 0, BASE_T + 50), (x * 0.4, -by + 6, bz + 14), (end[0], end[1] + 6, end[2]), end]
        out.append((name, pts))
    return out


def printed():
    """[(rol, sólido)] piezas impresas colocadas en el módulo (sin frascos)."""
    return [("dose_print", base().val()), ("dose_print", shelf().translate((0, 0, SHELF_Z)).val())]
