"""Escenas explicativas: depósito con todos los módulos y detalle del riel.

Usa los STEP ya generados en out/step (rápido). Coordenadas: centro del
depósito en XY, piso z=0, frente hacia -Y.
"""
from pathlib import Path

import cadquery as cq

from . import lid_layout, parts, pods, render, station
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
    tower = cq.Workplane("XY").circle(P.TOWER_OD[0] / 2).circle(P.TOWER_OD[0] / 2 - 6).extrude(H + 260)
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


def full(step_dir, out_png):
    body, lid, tower, clips = depot()
    S = lambda n: _load(step_dir, n)
    items = [(body, "#cfe0e8", 0.25), (lid, "#9fb8c4", 0.55), (tower, "#4a86b0"), (clips, "#c0392b")]
    # un collar por sonda en la tapa
    for key, name in (("ph", "pH"), ("tds", "TDS"), ("temp", "T agua")):
        cx, cy = lid_layout.HOLES[name][:2]
        items.append((S(f"collar_{key}").translate(V(cx, cy, H)), "#7fb685"))
        items.append((cq.Solid.makeCylinder(P.PROBE_D[key][0] / 2, 220, V(cx, cy, 110)), "#444"))
    hx, hy = lid_layout.HOLES["TDS"][:2]
    # flotador horizontal montado en la pared frontal (cuerpo afuera, brazo adentro)
    fx, fz, yw = P.HFLOAT_X, P.LEVEL_FROM_FLOOR, -W / 2
    items += [(cq.Solid.makeCylinder(9, 18, V(fx, yw - 14, fz), V(0, 1, 0)), "#f1c40f"),
              (cq.Solid.makeCylinder(4, 45, V(fx, yw + 4, fz), V(0, 1, 0)), "#f1c40f"),
              (cq.Solid.makeCylinder(13, 22, V(fx - 11, yw + 55, fz), V(1, 0, 0)), "#f1c40f")]
    # módulos pH y TDS en la pared frontal derecha
    for pod, x in ((pods.PH, 125.0), (pods.TDS, 215.0)):
        z = BODY_H - 20 - (pod.h + 16)
        m, p = _on_front_wall(S(f"{pod.name}_pod_body"), S(f"{pod.name}_mount"), pod.b, x, z)
        lid_p = S(f"{pod.name}_pod_lid").translate(V(x, -W / 2 - parts.PLATE_T - (pod.b + 4), z + pod.h))
        items += [(p, "#c9a66b"), (m, "#e9e4d4"), (lid_p, "#7fb685")]
    # estación Hoja (fuente + electrónica) en la pared frontal izquierda
    z_st = BODY_H - 15 - station.H
    x_st = -165.0
    y_st = -W / 2 - parts.PLATE_T - (station.D / 2 + 6)
    rail_z = z_st + station.H - 25 - 61
    items += [(S("station_mount").translate(V(x_st, -W / 2 - parts.PLATE_T, rail_z)), "#c9a66b"),
              (S("station_body").translate(V(x_st, y_st, z_st)), "#e9e4d4"),
              (S("station_cover").translate(V(x_st, y_st, z_st)), "#7fb685")]
    notes = [(0, 0, H + 270, "Torre PVC 6\""),
             (hx + 40, hy, H + 60, "Un collar por sonda\n(pH, TDS, T agua)"),
             (fx, yw - 60, fz - 40, "Flotador de nivel\n(en la pared)"),
             (170, -W / 2 - 120, BODY_H + 40, "Módulos pH y TDS"),
             (x_st, y_st - 80, z_st + station.H + 10, "Estación Hoja\n(fuente + control)"),
             (0, -W / 2 - 10, BODY_H + 20, "pinza")]
    render.render(items, out_png, elev=20, azim=-62, size=(12, 9),
                  title="HydroMate: depósito con todos los módulos", notes=notes)
