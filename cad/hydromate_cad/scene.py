"""Escenas explicativas: depósito con todos los módulos y detalle del riel.

Usa los STEP ya generados en out/step (rápido). Coordenadas: centro del
depósito en XY, piso z=0, frente hacia -Y.
"""
from pathlib import Path

import cadquery as cq

from . import cartridge as K, conectores, lid_layout, luces, parts, pods, render, sensores, station, torre
from . import params as P

L, W, H = P.DEPOT[0]
BODY_H = H - 10.0          # cuerpo 330 + tapa 10
V = cq.Vector


def _load(step_dir, name):
    return cq.importers.importStep(str(Path(step_dir) / f"{name}.step")).val()


def depot():
    body = cq.Workplane("XY").box(L, W, BODY_H, centered=(True, True, False)).edges("|Z").fillet(35)
    body = body.cut(cq.Workplane("XY").box(L - 8, W - 8, BODY_H, centered=(True, True, False))
                    .edges("|Z").fillet(31).translate((0, 0, 4)))
    lid = (cq.Workplane("XY").box(L + 6, W + 6, 10, centered=(True, True, False))
           .edges("|Z").fillet(37).translate((0, 0, BODY_H)))
    tower = (cq.Workplane("XY").circle(P.TOWER_OD[0] / 2).circle(P.TOWER_OD[0] / 2 - torre.WALL).extrude(H)
             .union(cq.Workplane().add(torre.tube().translate(V(0, 0, H)))))
    lid = lid.cut(cq.Workplane("XY").circle(P.TOWER_OD[0] / 2 + 1).extrude(H + 10))
    for (x, y, hole, _) in lid_layout.HOLES.values():
        lid = lid.cut(cq.Workplane("XY").center(x, y).circle(hole / 2).extrude(H + 10))
    clips = None
    for x, y, w, d in ((0, -W / 2 - 4, 2 * P.CLIP_HALF, 8), (0, W / 2 + 4, 2 * P.CLIP_HALF, 8),
                       (-L / 2 - 4, 0, 8, 2 * P.CLIP_HALF), (L / 2 + 4, 0, 8, 2 * P.CLIP_HALF)):
        c = cq.Workplane("XY").box(w, d, 55).translate((x, y, BODY_H - 22))
        clips = c if clips is None else clips.union(c)
    return body.val(), lid.val(), tower.val(), clips.val()


def _on_front_wall(module, plate, b_mod, x, z_bottom):
    """Placa con su cara trasera contra la pared frontal; módulo colgado del riel.

    Los módulos ya tienen la espalda en +Y y los puertos en -Y: no se giran.
    """
    yp = -W / 2 - parts.PLATE_T          # cara frontal de la placa
    plate = plate.translate(V(x, yp, z_bottom))
    module = module.translate(V(x, yp - (b_mod + 4), z_bottom))
    return module, plate


def full_items(step_dir, drop=0.0, connectors=False):
    """Piezas de la escena completa como (rol, sólido) y las notas de cada módulo.

    El rol identifica el material: lo usan la vista técnica y los renders de presentación.
    drop baja los cartuchos (vista explotada); connectors agrega los Superseal y sus cables.
    """
    body, lid, tower, clips = depot()
    S = lambda n: _load(step_dir, n)
    items = [("depot", body), ("lid", lid), ("tower", tower), ("clip", clips)]
    # un collar por sonda en la tapa
    for key, name in (("ph", "pH"), ("tds", "TDS"), ("temp", "T agua")):
        cx, cy = lid_layout.HOLES[name][:2]
        items.append(("collar", S(f"collar_{key}").translate(V(cx, cy, H))))
        if not connectors:
            items.append(("probe", cq.Solid.makeCylinder(P.PROBE_D[key][0] / 2, 220, V(cx, cy, 110))))
    hx, hy = lid_layout.HOLES["TDS"][:2]
    # flotador horizontal montado en la pared frontal (cuerpo afuera, brazo adentro)
    fx, fz, yw = P.HFLOAT_X, P.LEVEL_FROM_FLOOR, -W / 2
    if connectors:
        items += sensores.probes() + sensores.others() + sensores.dosing()
    else:
        items += [("float", cq.Solid.makeCylinder(9, 18, V(fx, yw - 14, fz), V(0, 1, 0))),
                  ("float", cq.Solid.makeCylinder(4, 45, V(fx, yw + 4, fz), V(0, 1, 0))),
                  ("float", cq.Solid.makeCylinder(13, 22, V(fx - 11, yw + 55, fz), V(1, 0, 0)))]
    # estación Hoja (fuente + electrónica) en la pared frontal izquierda
    z_st = BODY_H - 15 - station.H
    x_st = -165.0
    y_st = -W / 2 - parts.PLATE_T - (station.D / 2 + 6)
    rail_z = z_st + station.H - 25 - 61
    items += [("mount", S("station_mount").translate(V(x_st, -W / 2 - parts.PLATE_T, rail_z))),
              ("station_body", S("station_body").translate(V(x_st, y_st, z_st))),
              ("station_cover", S("station_cover").translate(V(x_st, y_st, z_st)))]
    for key, solid in station.logo_inlays().items():
        items.append((f"logo_{key}", solid.translate(V(x_st, y_st, z_st))))
    st = V(x_st, y_st, z_st)
    for c, x in zip(K.ALL, station._dock_xs()):
        off = V(x_st + x - c.cap_xy[0], y_st + station.Y_ELEC - c.cap_xy[1],
                z_st - station.PLINTH - c.top_z() - drop)
        items += [("cart_body", S(f"cart_{c.name}_body").translate(off)),
                  ("cart_lid", S(f"cart_{c.name}_lid").translate(off + V(0, 0, c.h)))]
        if connectors:
            items.append(("ss_macho", conectores.cartridge_male(c).translate(off + V(0, 0, c.h))))
    if connectors:
        for role, _, solid in conectores.side(stubs=False):
            items.append((f"ss_{role}", solid.translate(st)))
        for role, _, solid in conectores.floor():
            items.append((f"ss_{role}", solid.translate(st)))
    # netpots y anillo de luces con sus brazos (barras de la lámpara comprada)
    items += [("netpot", pot.translate(V(0, 0, H))) for pot in torre.netpots()]
    items.append(("light_ring", luces.ring().translate(V(0, 0, H + luces.Z))))
    items.append(("light_ring", luces.lid().translate(V(0, 0, H + luces.Z))))
    notes = {"tower": ((0, 0, H + torre.ABOVE + 20), "Torre PVC 6\""),
             "probes": ((hx + 40, hy, H + 60), "Un collar por sonda\n(pH, TDS, T agua)"),
             "float": ((fx, yw - 60, fz - 40), "Flotador de nivel\n(en la pared)"),
             "station": ((x_st, y_st - 80, z_st + station.H + 10), "Estación Hoja\n(fuente + control)"),
             "clip": ((0, -W / 2 - 10, BODY_H + 20), "pinza")}
    return items, notes


TECH_COLORS = {"depot": ("#cfe0e8", 0.25), "lid": ("#9fb8c4", 0.55), "tower": ("#4a86b0",), "netpot": ("#f2f2ee",), "light_ring": ("#4C9F38",),
               "clip": ("#c0392b",), "collar": ("#7fb685",), "probe": ("#444",), "float": ("#f1c40f",),
               "mount": ("#c9a66b",), "station_body": ("#e9e4d4",), "station_cover": ("#7fb685",),
               "logo_left": ("#4C9F38",), "logo_right": ("#1A9FB5",),
               "cart_body": ("#cfe3f0",), "cart_lid": ("#a7c4a0",)}


def full(step_dir, out_png):
    items, notes = full_items(step_dir)
    render.render([(solid, *TECH_COLORS[role]) for role, solid in items], out_png, elev=20, azim=-62,
                  size=(12, 9), title="HydroMate: depósito con todos los módulos",
                  notes=[(*pos, text) for pos, text in notes.values()])
