"""Renders de presentación del sistema completo con la identidad de marca (PyVista).

Usa la misma escena que scene.full (STEP ya generados) y asigna materiales por rol.
Paleta: verde hoja #4C9F38 y turquesa #1A9FB5 (docs/marca/README.md).
"""
from pathlib import Path

import cadquery as cq
import numpy as np
import pyvista as pv

from . import scene, sensores

# rol: (color, opacidad, rugosidad)
MATERIAL = {
    "depot": ("#D3DCD7", 0.42, 0.25),
    "lid": ("#3C4A44", 1.0, 0.55),
    "water": ("#1A9FB5", 0.30, 0.1),
    "tower": ("#F3F3EE", 1.0, 0.45),
    "clip": ("#3C4A44", 1.0, 0.55),
    "collar": ("#1A9FB5", 1.0, 0.45),
    "probe": ("#1E2321", 1.0, 0.35),
    "float": ("#F2B33D", 1.0, 0.4),
    "mount": ("#2B3330", 1.0, 0.5),
    "station_body": ("#1F3A2B", 1.0, 0.5),
    "station_cover": ("#F4F6F1", 1.0, 0.45),
    "logo_left": ("#4C9F38", 1.0, 0.45),
    "logo_right": ("#1A9FB5", 1.0, 0.45),
    "cart_body": ("#F4F6F1", 1.0, 0.45),
    "cart_lid": ("#4C9F38", 1.0, 0.45),
    "ss_hembra": ("#A7B0AB", 1.0, 0.4),
    "ss_macho": ("#1C201E", 1.0, 0.4),
    "ss_tapon": ("#2E3431", 1.0, 0.45),
    "ss_cable": ("#151817", 1.0, 0.35),
    "cable": ("#1A1D1C", 1.0, 0.35),
    "hose": ("#C9D6D1", 0.85, 0.2),
    "probe_cap": ("#1F4E79", 1.0, 0.4),
    "glass": ("#DDEFF4", 0.55, 0.05),
    "guard": ("#E8EEF0", 0.5, 0.2),
    "steel": ("#B8BEC2", 1.0, 0.15),
    "sensor_shell": ("#F4F6F1", 1.0, 0.5),
    "dome": ("#FFFFFF", 0.7, 0.1),
    "pump": ("#2B3330", 1.0, 0.45),
    "tube": ("#E3ECEA", 0.75, 0.15),
    "dose_print": ("#F4F6F1", 1.0, 0.45),
    "dose_box": ("#1F3A2B", 1.0, 0.5),
    "bottle": ("#F7F7F2", 0.45, 0.2),
    "bottle_cap": ("#4C9F38", 1.0, 0.45),
    "bottle_lid": ("#4C9F38", 1.0, 0.45),
    "liquid_a": ("#E3B04B", 0.75, 0.1),
    "liquid_b": ("#8DBF5A", 0.75, 0.1),
    "liquid_up": ("#4FA8D8", 0.75, 0.1),
    "liquid_down": ("#E0787A", 0.75, 0.1),
    "valve": ("#DDE3E0", 1.0, 0.4),
    "servo": ("#2C6CB0", 1.0, 0.4),
    "ethernet": ("#3B6EA8", 1.0, 0.35),
    "shrink": ("#151817", 1.0, 0.4),
    "servo_lead": ("#9C5B2E", 1.0, 0.4),
    "pcb_esp": ("#1E3A5F", 1.0, 0.4),
    "pcb_blue": ("#2F5FA7", 1.0, 0.4),
    "pcb_purple": ("#5B3A8C", 1.0, 0.4),
    "pcb_red": ("#B23A3A", 1.0, 0.4),
    "pcb_green": ("#2E7D4F", 1.0, 0.4),
    "netpot": ("#FBFBF7", 1.0, 0.5),
    "light_ring": ("#4C9F38", 1.0, 0.45),
    "goose": ("#1A1D1C", 1.0, 0.45),
    "light_bar": ("#1A1D1C", 1.0, 0.35),
}

# Solo la estación y sus cartuchos, para explicar la conexión de abajo
STATION_ROLES = {"station_body", "station_cover", "logo_left", "logo_right", "cart_body", "cart_lid",
                 "ss_hembra", "ss_macho", "ss_tapon", "ss_cable"}

VIEWS = {
    # nombre: (posición de cámara, punto focal, etiquetas)
    "sistema": ((2500, -3900, 2100), (0, -40, 780), False),
    "sistema_etiquetas": ((2500, -3900, 2100), (0, -40, 780), True),
    "deposito": ((1100, -1700, 1000), (10, -60, 235), False),
    "torre_luces": ((520, -760, 1700), (0, 0, 1430), False),
    "anillo_caja": ((-520, 380, 1640), (-95, 55, 1432), False),
    "torre_netpots": ((700, -1000, 1150), (0, 0, 980), False),
    "estacion": ((-560, -980, 420), (-165, -300, 175), False),
    "frente": ((-60, -1900, 620), (-60, 0, 250), False),
    "arriba": ((650, -1100, 1250), (0, 0, 250), False),
    "sondas": ((470, -720, 470), (165, -110, 255), False),
    "sensores_externos": ((-1250, -700, 650), (-230, -120, 200), False),
    "dosificacion": ((720, -420, 780), (185, 110, 420), False),
    "valvulas": ((470, -260, 520), (185, 90, 400), False),
}

# etiqueta: (roles que señala, dónde se ancla en su caja: fracción x, y, z)
LABELS = {
    "Torre de cultivo: 9 netpots": (("tower",), (0.5, 0.0, 0.55)),
    "Anillo de luces (4 brazos)": (("light_ring",), (1.0, 0.5, 1.0)),
    "Estación Hoja: fuente y control": (("station_body",), (0.5, 0.0, 0.92)),
    "Cartuchos pH · TDS · temperatura": (("cart_body",), (0.5, 0.0, 0.0)),
    "Sondas en el agua": (("collar",), (1.0, 0.5, 1.0)),
    "Flotador de nivel": (("float",), (0.5, 0.0, 0.5)),
    "Dosificación: A · B · pH+ · pH−": (("bottle",), (1.0, 0.0, 1.0)),
}


def _anchors(meshes):
    pts, txt = [], []
    for text, (roles, (fx, fy, fz)) in LABELS.items():
        b = np.array([m.bounds for r, m in meshes if r in roles])
        lo = b[:, [0, 2, 4]].min(axis=0)
        hi = b[:, [1, 3, 5]].max(axis=0)
        pts.append(lo + (hi - lo) * np.array([fx, fy, fz]))
        txt.append(text)
    return np.array(pts), txt


def _mesh(shape, tol=0.25):
    verts, tris = shape.tessellate(tol, 0.2)
    pts = np.array([(v.x, v.y, v.z) for v in verts])
    faces = np.hstack([[3, *t] for t in tris])
    return pv.PolyData(pts, faces).compute_normals(feature_angle=35, auto_orient_normals=False,
                                                    split_vertices=True)


def _water():
    L, W = scene.L, scene.W
    return (cq.Workplane("XY").box(L - 10, W - 10, 235, centered=(True, True, False))
            .edges("|Z").fillet(30).translate((0, 0, 5)).val())


def _meshes(step_dir, drop=0.0, roles=None, water=True):
    items, notes = scene.full_items(step_dir, drop=drop, connectors=True)
    if water:
        items.append(("water", _water()))
    out = [(role, _mesh(solid)) for role, solid in items if roles is None or role in roles]
    if roles is None:
        for role, r, pts in sensores.cables():
            spline = pv.Spline(np.array(pts, dtype=float), 200)
            out.append((role, spline.tube(radius=r, n_sides=20, capping=True)))
        from . import luces
        paths, bars = luces.arms()
        for role, r, pts in paths:
            pts = [(p.x, p.y, p.z + scene.H) for p in pts]
            out.append((role, pv.Spline(np.array(pts, dtype=float), 120).tube(radius=r, n_sides=16, capping=True)))
        for role, solid in bars:
            solid = solid.translate(cq.Vector(0, 0, scene.H))
            out.append((role, _mesh(solid)))
    return out, notes


def _plotter(size):
    p = pv.Plotter(off_screen=True, window_size=size, lighting="none")
    p.set_background("#F1F4EF", top="#FFFFFF")
    p.add_light(pv.Light(position=(-900, -1400, 1600), focal_point=(0, 0, 150), intensity=0.85))
    p.add_light(pv.Light(position=(1200, -600, 700), focal_point=(0, 0, 150), intensity=0.35))
    p.add_light(pv.Light(position=(0, 1500, 900), focal_point=(0, 0, 150), intensity=0.25))
    p.add_light(pv.Light(light_type="headlight", intensity=0.25))
    return p


def _shoot(meshes, path, pos, focal, size, floor=True, labels=False, clip=None, angle=26):
    p = _plotter(size)
    if floor:
        p.add_mesh(pv.Plane(center=(0, 0, -0.5), direction=(0, 0, 1), i_size=60000, j_size=60000),
                   color="#EEF2EC", ambient=0.55, diffuse=0.45)
    for role, m in meshes:
        if clip is not None:
            m = m.clip(normal=(0, -1, 0), origin=(0, clip, 0), invert=True)
            if m.n_points == 0:
                continue
        color, opacity, rough = (role[5:], 1.0, 0.4) if role.startswith("wire:") else MATERIAL[role]
        p.add_mesh(m, color=color, opacity=opacity, smooth_shading=True, specular=0.25,
                   specular_power=18 + 30 * (1 - rough), ambient=0.18, diffuse=0.85)
    if labels:
        pts, txt = _anchors(meshes)
        p.add_point_labels(pts, txt, font_size=30, text_color="#14301F", shape="rounded_rect",
                           shape_color="#FFFFFF", shape_opacity=0.94, point_color="#F2B33D",
                           point_size=16, render_points_as_spheres=True, always_visible=True, margin=10)
    p.enable_depth_peeling(number_of_peels=8)
    p.enable_anti_aliasing("ssaa")
    p.camera_position = [pos, focal, (0, 0, 1)]
    p.camera.view_angle = angle
    p.screenshot(str(path))
    p.close()
    return path


# Pasos de la conexión de un cartucho: cuánto baja respecto a conectado
STEPS = (("1 Alinear", 75.0), ("2 Empujar", 28.0), ("3 Conectado", 0.0))


def _station_xyz():
    from . import station
    return (-165.0, -scene.W / 2 - 4.0 - (station.D / 2 + 6) + station.Y_ELEC,
            scene.BODY_H - 15 - station.H)


def render_all(step_dir, out_dir, size=(2400, 1600)):
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    meshes, _ = _meshes(step_dir)
    written = [_shoot(meshes, out_dir / f"{name}.png", pos, focal, size, labels=labels)
               for name, (pos, focal, labels) in VIEWS.items()]

    # conexión de abajo: estación sola, tres pasos con la misma cámara
    xs, ys, zs = _station_xyz()
    cam = ((xs - 430, ys - 840, zs + 260), (xs, ys, zs - 30))
    frames = []
    for title, drop in STEPS:
        ms, _ = _meshes(step_dir, drop=drop, roles=STATION_ROLES, water=False)
        frames.append((title, _shoot(ms, out_dir / f"_paso_{int(drop)}.png", *cam, (1200, 1400), floor=False,
                                     angle=30)))
    # corte por el centro de las tomas: se ve el macho cubriendo a la hembra dentro del pozo
    ms, _ = _meshes(step_dir, drop=0.0, roles=STATION_ROLES, water=False)
    wm = wiring_meshes(step_dir)
    from . import cableado
    path = _shoot(wm, out_dir / "estacion_cableado.png", (xs + 260, ys - 520, zs + 260),
                  (xs + 20, ys + 10, zs + 110), (2400, 1600), floor=False, angle=30)
    rows = [(cableado.POWER_RGB["GND"], "GND (WAGO de abajo)"), (cableado.POWER_RGB["5V"], "+5 V lógica (WAGO de arriba)"),
            (cableado.POWER_RGB["XL4015 #2"], "+5 V servos y lámpara (XL4015 #2)"), (cableado.POWER_RGB["24V"], "+24 V bomba")]
    written.append(_legend_side(path, rows + [(cableado.PORT_RGB[k], f"señal {k}") for k in cableado.PORT_RGB]))
    corte = _shoot(ms, out_dir / "conexion_corte.png", (xs - 120, ys - 430, zs + 20), (xs, ys + 25, zs - 25),
                   (2400, 1600), floor=False, clip=ys, angle=24)
    written.append(_legend(corte, [("#A7B0AB", "Hembra: fija en el fondo de la estación"),
                                   ("#1C201E", "Macho: fijo en la tapa del cartucho, lo envuelve al entrar")]))
    written.append(_strip(frames, out_dir / "conexion_pasos.png"))
    written += render_connections(step_dir, out_dir)
    for _, f in frames:
        f.unlink()
    return written


def _legend(path, rows):
    """Agrega una leyenda de colores abajo de la imagen."""
    from PIL import Image, ImageDraw, ImageFont
    im = Image.open(path).convert("RGB")
    d = ImageDraw.Draw(im)
    try:
        font = ImageFont.truetype("arial.ttf", 46)
    except OSError:
        font = ImageFont.load_default()
    x, y = 90, im.height - 70 * len(rows) - 50
    for color, text in rows:
        d.rounded_rectangle((x, y, x + 48, y + 48), 8, fill=color, outline="#14301F", width=2)
        d.text((x + 70, y + 24), text, fill="#14301F", font=font, anchor="lm")
        y += 70
    im.save(path)
    return path


def wiring_meshes(step_dir):
    """Estación sin tapa con sus placas, cables internos y el Ethernet que sale a la dosificación."""
    from . import cableado
    o = sensores.station_origin()
    roles = {"station_body", "cart_body", "cart_lid", "ss_hembra", "ss_macho", "ss_tapon", "mount"}
    ms, _ = _meshes(step_dir, roles=roles, water=False)
    for role, _, solid in cableado.boards():
        ms.append((role, _mesh(solid.translate(o))))
    for rgb, r, pts, _ in cableado.all_wires():
        pts = [(x + o.x, y + o.y, z + o.z) for x, y, z in pts]
        ms.append(("wire:" + rgb, pv.Spline(np.array(pts, float), 120).tube(radius=r, n_sides=12)))
    for role, r, pts in sensores.cables():
        ms.append((role, pv.Spline(np.array(pts, float), 200).tube(radius=r, n_sides=20, capping=True)))
    return ms


DEST = {"pH": "sonda pH", "TDS": "sonda TDS", "T AG": "sonda T agua", "NIV": "flotador de nivel",
        "LUX": "sensor de luz BH1750", "T EX": "DS18B20 exterior", "BOMBA": "bomba 24 V",
        "DOSIS": "dosificador (Ethernet)", "LUZ": "dosificador pH+/pH- (Ethernet)", "LUCES": "anillo de luces"}


def connection_meshes(step_dir):
    """Sistema completo; cada cable exterior del color de la toma a la que llega (cableado.PORT_RGB)."""
    from . import cableado, conectores as CN, luces
    o = sensores.station_origin()
    ends = {}
    for name in cableado.PORT_RGB:
        try:
            (x, y, z), sx = CN.male_exit(name)
            ends[name] = (np.array((x + o.x, y + o.y, z + o.z)), sx)
        except KeyError:
            pass
    items, _ = scene.full_items(step_dir, connectors=True)
    items.append(("water", _water()))
    ms = [(role, _mesh(solid)) for role, solid in items]
    paths, bars = luces.arms()
    for role, r, pts in paths:
        pts = [(q.x, q.y, q.z + scene.H) for q in pts]
        ms.append((role, pv.Spline(np.array(pts, dtype=float), 120).tube(radius=r, n_sides=16, capping=True)))
    ms += [(role, _mesh(solid.translate(cq.Vector(0, 0, scene.H)))) for role, solid in bars]
    probes = iter(("pH", "TDS", "T AG"))
    for role, r, pts in sensores.cables():
        tube = pv.Spline(np.array(pts, dtype=float), 200).tube(radius=r, n_sides=20, capping=True)
        port = None
        if role == "cable" and r < 2.5 and pts[0][2] > 150 and abs(pts[0][1] + 110) < 5:
            port = next(probes)                       # cables de sonda: salen de los collares de la tapa
        elif role in ("cable", "ethernet") and r < 3.5:
            last = np.array(pts[-1], float)
            d = {k: np.linalg.norm(last - v) for k, (v, _) in ends.items()}
            k = min(d, key=d.get)
            port = k if d[k] < 60 else ("DOSIS" if role == "ethernet" else None)
        ms.append((("wire:" + cableado.PORT_RGB[port]) if port else role, tube))
    return ms, ends


def render_connections(step_dir, out_dir, size=(2400, 1600)):
    """Todo armado con los cables del color de su toma, más acercamientos con etiquetas."""
    from . import cableado
    out_dir = Path(out_dir)
    ms, ends = connection_meshes(step_dir)
    rows = [(cableado.PORT_RGB[k], f"{k} → {DEST[k]}") for k in cableado.PORT_RGB]
    written = []
    path = _shoot(ms, out_dir / "conexiones_sistema.png", (2300, -3600, 1900), (-60, -60, 760), (2400, 2400))
    written.append(_legend_side(path, rows))
    xs, ys, zs = _station_xyz()

    def labeled(name, pos, focal, which, angle=30):
        pts = np.array([ends[k][0] + np.array((ends[k][1] * 34, -6, 8)) for k in which])
        p = _plotter(size)
        for role, m in ms:
            color, opacity, rough = (role[5:], 1.0, 0.4) if role.startswith("wire:") else MATERIAL[role]
            p.add_mesh(m, color=color, opacity=opacity, smooth_shading=True, specular=0.25,
                       specular_power=18 + 30 * (1 - rough), ambient=0.18, diffuse=0.85)
        p.add_point_labels(pts, [f"{k}: {DEST[k]}" for k in which], font_size=30, text_color="#14301F",
                           shape="rounded_rect", shape_color="#FFFFFF", shape_opacity=0.94, point_color="#F2B33D",
                           point_size=16, render_points_as_spheres=True, always_visible=True, margin=10)
        p.enable_depth_peeling(number_of_peels=8)
        p.enable_anti_aliasing("ssaa")
        p.camera_position = [pos, focal, (0, 0, 1)]
        p.camera.view_angle = angle
        p.screenshot(str(out_dir / name))
        p.close()
        written.append(out_dir / name)

    right = [n for n, _ in __import__("hydromate_cad.station", fromlist=["x"]).SIDE_DOCKS]
    left = [n for n, _ in __import__("hydromate_cad.station", fromlist=["x"]).LEFT_DOCKS]
    labeled("conexiones_derecha.png", (xs + 520, ys - 330, zs + 230), (xs + 95, ys, zs + 70), right)
    labeled("conexiones_izquierda.png", (xs - 560, ys - 380, zs + 230), (xs - 95, ys, zs + 70), left)
    return written


def _legend_side(path, rows):
    """Leyenda de colores en una franja abajo de la imagen."""
    from PIL import Image, ImageDraw, ImageFont
    im = Image.open(path).convert("RGB")
    try:
        font = ImageFont.truetype("arial.ttf", 44)
        bold = ImageFont.truetype("arialbd.ttf", 52)
    except OSError:
        font = bold = ImageFont.load_default()
    cols, rh = 2, 70
    band = 120 + rh * ((len(rows) + cols - 1) // cols)
    out = Image.new("RGB", (im.width, im.height + band), "#FFFFFF")
    out.paste(im, (0, 0))
    d = ImageDraw.Draw(out)
    d.text((90, im.height + 50), "Cada cable tiene el color de la toma de la estación a la que llega",
           fill="#14301F", font=bold, anchor="lm")
    for i, (color, text) in enumerate(rows):
        x = 90 + (i % cols) * (im.width // cols)
        y = im.height + 110 + (i // cols) * rh
        d.rounded_rectangle((x, y, x + 48, y + 48), 8, fill=color, outline="#14301F", width=2)
        d.text((x + 70, y + 24), text, fill="#14301F", font=font, anchor="lm")
    out.save(path)
    return path


def _strip(frames, path):
    """Une los pasos en una sola imagen con su título."""
    from PIL import Image, ImageDraw, ImageFont
    imgs = [Image.open(f) for _, f in frames]
    w, h = imgs[0].size
    band = 140
    out = Image.new("RGB", (w * len(imgs), h + band), "#FFFFFF")
    d = ImageDraw.Draw(out)
    try:
        font = ImageFont.truetype("arialbd.ttf", 64)
    except OSError:
        font = ImageFont.load_default()
    for i, ((title, _), im) in enumerate(zip(frames, imgs)):
        out.paste(im, (i * w, band))
        d.text((i * w + w / 2, band / 2), title, fill="#14301F", font=font, anchor="mm")
    out.save(path)
    return path


if __name__ == "__main__":
    import sys
    base = Path(__file__).resolve().parent.parent / "out"
    for path in render_all(base / "step", base / "presentacion"):
        print(path)
    sys.exit(0)
