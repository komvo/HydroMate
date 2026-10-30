"""Genera STEP/STL, vistas previas y reporte del ecosistema 3D HydroMate.

Uso (desde cad/):  .venv/Scripts/python build.py [filtro ...] [--no-render]
Ejemplo:           .venv/Scripts/python build.py station coupon
"""
import sys
import time
from pathlib import Path

import cadquery as cq

from hydromate_cad import common as C, layouts, lid_layout, scene, params as P, parts, pods, render, station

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
    "station_cover": (station.cover, PETG, "cara frontal sobre la cama"),
    "station_gasket": (station.gasket, TPU, "plana"),
    "station_screw_cap": (station.screw_cap, TPU, "imprimir 5"),
    "station_light_pipe": (station.light_pipe, "PETG transparente", "de pie"),
    "station_mount": (_plate_station, PETG, "cara trasera sobre la cama"),
    "station_clamp_floor": (station.clamp_floor, PETG, "plana"),
    "station_clamp_side": (station.clamp_side, PETG, "plana"),
    "dock_sleeve_2": (lambda: C.dock_sleeve(2, P.WALL), TPU, "labio sobre la cama"),
    "dock_sleeve_3": (lambda: C.dock_sleeve(3, P.WALL), TPU, "labio sobre la cama"),
    "dock_sleeve_4": (lambda: C.dock_sleeve(4, P.WALL), TPU, "labio sobre la cama"),
    "ph_pod_body": (pods.PH.body, PETG, "piso sobre la cama"),
    "ph_pod_lid": (pods.PH.lid, PETG, "boca abajo, sin soportes"),
    "ph_pod_gasket": (pods.PH.gasket, TPU, "plana"),
    "ph_split_grommet": (pods.split_grommet, TPU, "brida sobre la cama"),
    "ph_mount": (lambda: _plate_pod(pods.PH, False), PETG, "cara trasera sobre la cama"),
    "tds_pod_body": (pods.TDS.body, PETG, "piso sobre la cama"),
    "tds_pod_lid": (pods.TDS.lid, PETG, "boca abajo, sin soportes"),
    "tds_pod_gasket": (pods.TDS.gasket, TPU, "plana"),
    "tds_mount": (lambda: _plate_pod(pods.TDS, False), PETG, "cara trasera sobre la cama"),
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
    if {"ph_pod_body", "ph_pod_lid", "tds_pod_body", "tds_pod_lid"} <= S.keys():
        a, b = pods.PH, pods.TDS
        dx = a.a + b.a + 15
        out["asm_sensor_pods"] = [
            (S["ph_pod_body"], "#e9e4d4"), (S["ph_pod_lid"].translate(T(0, 0, a.h)), "#7fb685"),
            (S["tds_pod_body"].translate(T(dx, 0, 0)), "#e9e4d4"),
            (S["tds_pod_lid"].translate(T(dx, 0, b.h)), "#7fb685")]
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
