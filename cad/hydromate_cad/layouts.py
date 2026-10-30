"""Planos 2D explicativos: qué va dentro de cada módulo y hacia dónde salen los cables."""
import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.patches import Circle, Polygon, Rectangle  # noqa: E402

from . import common as C  # noqa: E402
from . import pods, station  # noqa: E402
from . import params as P  # noqa: E402

NAMES = {"esp32": "ESP32", "ads1115": "ADS1115\n(ADC)", "bus": "Bus 24V/5V\nWAGO+fusible",
         "xl4015": "XL4015\n24→5 V", "d4184": "MOSFET\nD4184", "ph4502c": "Placa pH",
         "tds": "Placa TDS", "ds_adapt": "Adapt.\nDS18B20", "light_if": "Interfaz\nbotón LED"}
ANALOG, POWERC, OTHER = "#cfe3f0", "#f6d8b8", "#e6efd9"
COLOR = {"esp32": OTHER, "ads1115": ANALOG, "bus": POWERC, "xl4015": POWERC, "d4184": POWERC,
         "ph4502c": ANALOG, "tds": ANALOG, "ds_adapt": ANALOG, "light_if": OTHER}


def _outline(ax, a, b, fc="#f7f7f2"):
    ax.add_patch(Polygon(C.se_points(a, b), closed=True, fc=fc, ec="#3f6e64", lw=2))
    ax.add_patch(Polygon(C.se_points(a - P.WALL, b - P.WALL), closed=True, fill=False,
                         ec="#3f6e64", lw=0.8, ls=":"))


def _board(ax, key, xy, rot):
    L, W, _ = P.size(key)
    w, h = (L, W) if rot == 0 else (W, L)
    x, y = xy
    o = P.OVERHANG.get(key)
    if o:   # salientes (BNC/conectores) punteados
        if rot == 0:
            ax.add_patch(Rectangle((x - w / 2 - o[0], y - 4), o[0], 8, fill=False, ls="--", ec="#555"))
            ax.add_patch(Rectangle((x + w / 2, y - 4), o[1], 8, fill=False, ls="--", ec="#555"))
        else:
            ax.add_patch(Rectangle((x - 5, y - h / 2 - o[0]), 10, o[0], fill=False, ls="--", ec="#555"))
            ax.add_patch(Rectangle((x - 5, y + h / 2), 10, o[1], fill=False, ls="--", ec="#555"))
    ax.add_patch(Rectangle((x - w / 2, y - h / 2), w, h, fc=COLOR[key], ec="#333"))
    ax.text(x, y, NAMES[key], ha="center", va="center", fontsize=7)


def _port(ax, x, y, label, arrow, color="#c0392b"):
    ax.add_patch(Circle((x, y), P.PORT_D / 2, fc="white", ec=color, lw=1.6))
    dx, dy = arrow
    ax.annotate("", (x + dx, y + dy), (x, y), arrowprops=dict(arrowstyle="->", color=color, lw=1.4))
    ax.text(x + dx * 1.25, y + dy * 1.25, label, ha="center", va="center", fontsize=7.5,
            color=color, weight="bold")


def _rear(ax, b, xs, text):
    for x in xs:
        ax.add_patch(Rectangle((x - P.DOVE_W_TIP / 2, b - 1), P.DOVE_W_TIP, 5, fc="#c9a66b", ec="#333"))
    ax.text(0, b + 12, text, ha="center", fontsize=8, color="#7a5c2e")


def _finish(ax, fig, path, title, lim):
    ax.set_title(title, fontsize=11, weight="bold")
    ax.set_xlim(-lim[0], lim[0])
    ax.set_ylim(-lim[1], lim[1])
    ax.set_aspect("equal")
    ax.axis("off")
    fig.tight_layout()
    fig.savefig(path, facecolor="white")
    plt.close(fig)


def station_front(path):
    """Vista frontal sin tapa: tarjetas sobre el tabique y fuente detrás."""
    S = station
    fig, ax = plt.subplots(figsize=(7.5, 9.5), dpi=110)
    ax.add_patch(Rectangle((-S.WO / 2, -S.PLINTH), S.WO, S.H + S.PLINTH, fc="#f7f7f2", ec="#3f6e64", lw=2))
    ax.add_patch(Rectangle((-S.PSU_W / 2, S.T + S.TERM), S.PSU_W, S.PSU_L, fill=False,
                           ec="#999", ls="--"))
    ax.text(S.PSU_W / 2 - 4, S.H - 22, "fuente 24 V\n(cámara trasera)", ha="right",
            fontsize=7.5, color="#777")
    ax.add_patch(Polygon(S._leaf_pts(), closed=True, fill=False, ec="#7fb685", lw=2))
    for key, (x, z), rot in S._layout():
        L, Wd, _ = P.size(key)
        w, h = (L, Wd) if rot == 0 else (Wd, L)
        ax.add_patch(Rectangle((x - w / 2, z - h / 2), w, h, fc=COLOR[key], ec="#333"))
        ax.text(x, z, NAMES[key], ha="center", va="center", fontsize=6.5)
    for (name, n), x in zip(S.SENSOR_DOCKS, S._dock_xs()):
        ft, fw, _ = P.SS_FEMALE[n]
        ax.add_patch(Rectangle((x - ft / 2, -S.PLINTH), ft, S.PLINTH, fc="#2b2b2b", ec="#c0392b"))
        ax.annotate(f"{name}\n{n} vías", (x, -S.PLINTH), (x, -S.PLINTH - 30), ha="center", fontsize=7,
                    color="#c0392b", weight="bold", arrowprops=dict(arrowstyle="<-", color="#c0392b"))
    for (name, n), z in zip(S.SIDE_DOCKS, S.SIDE_ZS):
        ax.add_patch(Rectangle((S.WO / 2, z - 4.65), P.SS_OUT, 9.3, fc="#2b2b2b", ec="#c0392b"))
        ax.text(S.WO / 2 + 26, z, f"{name} ({n})", va="center", fontsize=7.5, color="#c0392b", weight="bold")
    _port(ax, *S.DC_PASS, "24 V\n(interno)", (0, 0.01), "#8e44ad")
    ax.annotate("CA 127 V (fondo, atrás)", (S.MAINS_XY[0], -S.PLINTH), (S.MAINS_XY[0] - 40, -S.PLINTH - 55), fontsize=8,
                color="#c0392b", weight="bold", arrowprops=dict(arrowstyle="->", color="#c0392b"))
    ax.text(0, S.LIGHT_Z, "●", color="#2b8fd6", ha="center", va="center", fontsize=9)
    ax.text(12, S.LIGHT_Z, "luz de estado", fontsize=7, va="center", color="#2b5d75")
    ax.set_xlim(-S.WO / 2 - 45, S.WO / 2 + 75)
    ax.set_ylim(-S.PLINTH - 75, S.H + 15)
    ax.set_aspect("equal")
    ax.axis("off")
    ax.set_title("Estación Hoja · vista frontal sin tapa", fontsize=11, weight="bold")
    fig.tight_layout()
    fig.savefig(path, facecolor="white")
    plt.close(fig)


def sensor_pods(path):
    """Módulos pH y TDS: una placa por cápsula, sonda entra y cable fijo sale."""
    fig, axs = plt.subplots(1, 2, figsize=(11, 5.5), dpi=110)
    for ax, pod, labels in ((axs[0], pods.PH, ["sonda pH\n(BNC)", "cable fijo\n→ toma pH"]),
                            (axs[1], pods.TDS, ["sonda TDS", "cable fijo\n→ toma TDS"])):
        _outline(ax, pod.a, pod.b)
        for k, xy, r in pod.layout:
            _board(ax, k, xy, r)
        for lab, x in zip(labels, pod.port_xs()):
            _port(ax, x, -C.se_y(pod.a, pod.b, x), lab, (0, -26))
        _rear(ax, pod.b, (0.0,), "riel → pared del depósito")
        ax.set_title(f"Módulo {pod.title} · vista superior sin tapa", fontsize=10, weight="bold")
        ax.set_xlim(-pod.a - 25, pod.a + 25)
        ax.set_ylim(-pod.b - 55, pod.b + 25)
        ax.set_aspect("equal")
        ax.axis("off")
    fig.tight_layout()
    fig.savefig(path, facecolor="white")
    plt.close(fig)


def draw_all(folder):
    station_front(f"{folder}/layout_station.png")
    sensor_pods(f"{folder}/layout_sensor_pods.png")
    rail_explainer(f"{folder}/rail_detail.png")


def rail_explainer(path):
    """Riel cola de milano: corte superior y secuencia lateral de colgado."""
    fig, (a1, a2) = plt.subplots(1, 2, figsize=(12, 6), dpi=110,
                                 gridspec_kw=dict(width_ratios=[1, 1.25]))
    r0, r1, h, t = P.DOVE_W_ROOT, P.DOVE_W_TIP, P.DOVE_H, P.TOL
    # --- corte visto desde arriba
    a1.add_patch(Rectangle((-40, 4), 80, 10, fc="#bbbbbb", ec="#333"))
    a1.text(0, 9, "PARED DEL DEPÓSITO", ha="center", va="center", fontsize=8)
    a1.add_patch(Rectangle((-30, 0), 60, 4, fc="#c9a66b", ec="#333"))
    a1.add_patch(Polygon([(-r0 / 2, 0), (r0 / 2, 0), (r1 / 2, -h), (-r1 / 2, -h)], fc="#c9a66b", ec="#333"))
    a1.text(34, 2, "placa (pegada\no atornillada)", fontsize=8, va="center")
    mod = [(-38, -h - 3 - 18), (38, -h - 3 - 18), (38, 0 - 0.3), (r0 / 2 + t, -0.3),
           (r1 / 2 + t, -h - t), (-r1 / 2 - t, -h - t), (-r0 / 2 - t, -0.3), (-38, -0.3)]
    a1.add_patch(Polygon(mod, fc="#e9e4d4", ec="#333"))
    a1.text(0, -h - 13, "ESPALDA DEL MÓDULO", ha="center", fontsize=8)
    a1.annotate("el riel es más ancho en la punta:\nel módulo no se puede despegar\nhacia el frente, solo deslizar",
                (r1 / 2, -h), (14, -38), fontsize=8, arrowprops=dict(arrowstyle="->"))
    a1.set_title("Corte visto desde arriba", fontsize=10, weight="bold")
    a1.set_xlim(-45, 60)
    a1.set_ylim(-48, 18)
    a1.set_aspect("equal")
    a1.axis("off")
    # --- secuencia lateral
    def side(ax, x0, z_mod, label):
        ax.add_patch(Rectangle((x0, 0), 6, 120, fc="#bbbbbb", ec="#333"))
        ax.add_patch(Rectangle((x0 - 4, 20), 4, 45, fc="#c9a66b", ec="#333"))
        ax.add_patch(Rectangle((x0 - 9, 21), 5, 42, fc="#a8823f", ec="#333"))
        ax.add_patch(Rectangle((x0 - 9 - 60, z_mod), 60, 52, fc="#e9e4d4", ec="#333"))
        ax.add_patch(Rectangle((x0 - 9 - 0.01, z_mod), 5.3, 47, fc="white", ec="#777", ls="--"))
        ax.add_patch(Rectangle((x0 - 9 - 60, z_mod + 52), 60, 10, fc="#7fb685", ec="#333"))
        ax.text(x0 - 40, z_mod + 26, "módulo", ha="center", fontsize=8)
        ax.text(x0 - 35, -10, label, ha="center", fontsize=9, weight="bold")
    side(a2, 80, 75, "1) Pegar la placa y\nbajar el módulo")
    a2.annotate("", (40, 70), (40, 105), arrowprops=dict(arrowstyle="->", lw=2, color="#c0392b"))
    side(a2, 190, 16, "2) Queda colgado;\nse quita subiéndolo")
    a2.text(84, 12, "riel", fontsize=7, rotation=90)
    a2.text(84, 128, "pared", fontsize=7, ha="center")
    a2.set_title("Vista lateral", fontsize=10, weight="bold")
    a2.set_xlim(0, 210)
    a2.set_ylim(-25, 140)
    a2.set_aspect("equal")
    a2.axis("off")
    fig.suptitle("Riel de colgado: igual que un colgador de cuadro, pero que no se suelta",
                 fontsize=12, weight="bold")
    fig.tight_layout()
    fig.savefig(path, facecolor="white")
    plt.close(fig)
