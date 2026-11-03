"""Genera STEP/STL, vistas previas y reporte del ecosistema 3D HydroMate.

Uso (desde cad/):  .venv/Scripts/python build.py [filtro ...] [--no-render]
Ejemplo:           .venv/Scripts/python build.py station coupon
"""
import sys
import time
from pathlib import Path

import cadquery as cq

from hydromate_cad import cartridge as K, common as C, dosis, layouts, lid_layout, luces, scene, params as P, parts, pods, render, station

OUT = Path(__file__).parent / "out"
PETG, TPU = "PETG", "TPU 95A"


STATION_RAIL = 60.0


def _plate_station():
    """Placa con dos rieles; se atornilla a la pared del depósito (M4 + arandela)."""
    return parts.mount_plate(120, STATION_RAIL + 4, station.SLOT_XS, STATION_RAIL)


def _plate_pod(pod, hook):
    h = pod.h - 8
    return parts.mount_plate(60, h, (0.0,), h - 6, hook=hook)


# nombre: (constructor, material, orientación de impresión)
PARTS = {
    "station_body": (station.body, PETG, "de pie, piso sobre la cama; sin soportes"),
    "station_cover": (station.cover, PETG, "cara frontal sobre la cama; el logo de 2 mm se hace con puentes"),
    "station_psu_base": (station.psu_base, PETG, "piso sobre la cama"),
    "station_gasket": (station.gasket, TPU, "plana"),
    "station_screw_cap": (station.screw_cap, TPU, "imprimir 5"),
    "station_light_pipe": (station.light_pipe, "PETG transparente", "de pie"),
    "station_mount": (_plate_station, PETG, "cara trasera sobre la cama"),
    "station_clamp_floor": (station.clamp_floor, PETG, "plana"),
    "station_clamp_side": (station.clamp_side, PETG, "plana; imprimir 2"),
    "dose_base": (dosis.base, PETG, "plana, paneles hacia arriba; se atornilla a la tapa del depósito"),
    "dose_shelf": (dosis.shelf, PETG, "placa sobre la cama"),
    "dose_bottle": (dosis.bottle, PETG, "boca abajo, sin soportes; sin relleno, 6 perímetros, 245–250 °C; imprimir 4"),
    "dose_bottle_lid": (dosis.bottle_lid, PETG, "plana; imprimir 4"),
    "light_ring": (lambda: cq.Workplane().add(luces.ring().rotate(cq.Vector(), cq.Vector(0, 0, 1), -110)), PETG,
                   "plana, casquillos hacia arriba, caja hacia una esquina de la cama; 7 insertos M3"),
    "light_ring_lid": (lambda: cq.Workplane().add(luces.lid()), PETG, "labio hacia arriba"),
    "dock_sleeve_2": (lambda: C.dock_sleeve(2, P.WALL), TPU, "labio sobre la cama"),
    "dock_sleeve_3": (lambda: C.dock_sleeve(3, P.WALL), TPU, "labio sobre la cama"),
    "dock_sleeve_4": (lambda: C.dock_sleeve(4, P.WALL), TPU, "labio sobre la cama"),
    "cart_ph_body": (K.PH.body, PETG, "piso sobre la cama"),
    "cart_ph_lid": (K.PH.lid, PETG, "boca abajo, sin soportes"),
    "cart_ph_gasket": (K.PH.gasket, TPU, "plana"),
    "cart_ph_split_grommet": (pods.split_grommet, TPU, "brida sobre la cama"),
    "cart_tds_body": (K.TDS.body, PETG, "piso sobre la cama"),
    "cart_tds_lid": (K.TDS.lid, PETG, "boca abajo, sin soportes"),
    "cart_tds_gasket": (K.TDS.gasket, TPU, "plana"),
    "cart_temp_body": (K.TEMP.body, PETG, "piso sobre la cama"),
    "cart_temp_lid": (K.TEMP.lid, PETG, "boca abajo, sin soportes"),
    "cart_temp_gasket": (K.TEMP.gasket, TPU, "plana"),
    "cart_male_sleeve_3": (lambda: C.dock_sleeve(3, 2.0, male=True), TPU, "labio sobre la cama; 1 por cartucho"),
    "collar_ph": (lambda: parts.probe_collar("ph"), PETG, "placa sobre la cama (girar 180°)"),
    "collar_tds": (lambda: parts.probe_collar("tds"), PETG, "placa sobre la cama (girar 180°)"),
    "collar_temp": (lambda: parts.probe_collar("temp"), PETG, "placa sobre la cama (girar 180°)"),
    "grommet_ph": (lambda: parts.probe_grommet("ph"), TPU, "brida arriba"),
    "grommet_tds": (lambda: parts.probe_grommet("tds"), TPU, "brida arriba"),
    "grommet_temp": (lambda: parts.probe_grommet("temp"), TPU, "brida arriba"),
    "cable_sleeve": (parts.cable_sleeve, TPU, "de pie"),
    "light_pod_body": (pods.LIGHT.body, PETG, "piso sobre la cama"),
    "light_pod_lid": (pods.LIGHT.lid, PETG, "boca abajo, sin soportes"),
    "light_pod_gasket": (pods.LIGHT.gasket, TPU, "plana"),
    "coupon_fit": (parts.coupon_fit, PETG, "plana; imprimir PRIMERO"),
    "coupon_rail": (parts.coupon_rail, PETG, "plana; imprimir PRIMERO"),
    "coupon_dock": (parts.coupon_dock, PETG, "zócalo sobre la cama; probar tomas PRIMERO"),
}


def fits_bed(bb):
    return all(d <= m for d, m in zip(sorted((bb.xlen, bb.ylen, bb.zlen)), sorted(P.BED)))


def assemblies(S):
    T = cq.Vector
    out = {}
    if {"station_body", "station_cover", "station_mount"} <= S.keys():
        z = station.H - 25 - (STATION_RAIL + 1)
        out["asm_station"] = [
            (S["station_mount"].translate(T(0, station.D / 2 + 6, z)), "#c9a66b"),
            (S["station_body"], "#e9e4d4"),
            (S["station_cover"], "#7fb685")]
    if {"station_body", "station_cover"} <= S.keys() and all(f"cart_{c.name}_body" in S for c in K.ALL):
        items = [(S["station_body"], "#e9e4d4"), (S["station_cover"], "#7fb685")]
        for c, x in zip(K.ALL, station._dock_xs()):
            off = T(x - c.cap_xy[0], station.Y_ELEC - c.cap_xy[1], -station.PLINTH - c.top_z())
            items += [(S[f"cart_{c.name}_body"].translate(off), "#cfe3f0"),
                      (S[f"cart_{c.name}_lid"].translate(off + T(0, 0, c.h)), "#a7c4a0")]
        out["asm_station_cartuchos"] = items
    return out


def main(argv):
    filters = [a for a in argv if not a.startswith("--")]
    do_render = "--no-render" not in argv
    for sub in ("stl", "step", "preview"):
        (OUT / sub).mkdir(parents=True, exist_ok=True)
    S, rows = {}, []
    for name, (fn, mat, orient) in PARTS.items():
        if filters and not any(f in name for f in filters):
            continue
        t = time.time()
        shape = fn().val()
        bb = shape.BoundingBox()
        ok, fit = shape.isValid(), fits_bed(bb)
        cq.exporters.export(cq.Workplane().add(shape), str(OUT / "stl" / f"{name}.stl"),
                            tolerance=0.05, angularTolerance=0.15)
        cq.exporters.export(cq.Workplane().add(shape), str(OUT / "step" / f"{name}.step"))
        if do_render:
            render.render([(shape, None)], str(OUT / "preview" / f"{name}.png"), title=name)
        S[name] = shape
        dens = 1.27 if mat == PETG else 1.21
        rows.append((name, mat, f"{bb.xlen:.0f}×{bb.ylen:.0f}×{bb.zlen:.0f}",
                     f"{shape.Volume() / 1000 * dens:.0f}", "sí" if fit else "NO",
                     "ok" if ok else "INVÁLIDO", orient))
        print(f"{name:24s} {rows[-1][2]:>14s} cabe={rows[-1][4]} {rows[-1][5]} {time.time() - t:.0f}s",
              flush=True)
    if do_render:
        for name, items in assemblies(S).items():
            render.render(items, str(OUT / "preview" / f"{name}.png"), title=name, elev=14,
                          keep_order=True)
    lines = ["# Reporte de generación", "",
             "| Pieza | Material | Caja mm | Masa sólida g* | Cabe K1C | Sólido | Orientación |",
             "|---|---|---|---|---|---|---|"]
    lines += ["| " + " | ".join(r) + " |" for r in rows]
    lid_layout.draw(str(OUT / "preview" / "lid_layout.png"))
    layouts.draw_all(str(OUT / "preview"))
    if do_render and not filters:
        scene.full(str(OUT / "step"), str(OUT / "preview" / "scene_full.png"))
    lines += ["", "*Masa al 100 % de relleno; la real depende de perímetros y relleno.", "",
              f"Flotador de nivel: pared frontal, x={P.HFLOAT_X:.0f} mm, "
              f"{P.LEVEL_FROM_FLOOR:.0f} mm sobre el fondo.",
              f"Holguras en la tapa (mm): {lid_layout.clearances()}", "",
              "## Supuestos por medir antes de la impresión final", ""]
    lines += [f"- {p}" for p in P.pending()]
    report = "REPORT.md" if not filters else "REPORT_parcial.md"
    (OUT / report).write_text("\n".join(lines) + "\n", encoding="utf-8")
    bad = [r[0] for r in rows if r[4] != "sí" or r[5] != "ok"]
    if bad:
        print("REVISAR:", ", ".join(bad))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
