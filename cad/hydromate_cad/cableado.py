"""Cableado de la dosificación: del ESP32 a las tomas DOSIS y LUZ y, por un cable Ethernet, a los servos.

Decisión D70. Fuente única de la asignación de pines: la usan los renders y el diagrama.
Coordenadas de la estación (station.py): origen al centro del piso, frente = -Y.
"""
import cadquery as cq

from . import params as P
from . import station as S

V = cq.Vector

# Cable Ethernet (T568B, 8 hilos de 24 AWG): 4 señales, 5 V y GND en par para repartir corriente.
ETHERNET = [  # (color del hilo, función, toma, terminal, origen dentro de la estación)
    ("naranja/blanco", "Señal A", "DOSIS", 3, "GPIO13"),
    ("naranja", "GND", "DOSIS", 1, "GND"),
    ("verde/blanco", "Señal B", "DOSIS", 4, "GPIO26"),
    ("azul", "+5 V servos", "DOSIS", 2, "XL4015 #2"),
    ("azul/blanco", "+5 V servos", "DOSIS", 2, "XL4015 #2"),
    ("verde", "GND", "DOSIS", 1, "GND"),
    ("café/blanco", "Señal pH Up", "LUZ", 2, "GPIO18"),
    ("café", "Señal pH Down", "LUZ", 3, "GPIO19"),
]
WIRE_RGB = {"naranja/blanco": "#F6B26B", "naranja": "#E67E22", "verde/blanco": "#A9D18E",
            "verde": "#2E8B57", "azul": "#2E6FD8", "azul/blanco": "#9DBCEB",
            "café/blanco": "#C9A27E", "café": "#7B4B2A"}
SERVO_OF = {"Señal A": "A", "Señal B": "B", "Señal pH Up": "pH+", "Señal pH Down": "pH-"}

# ESP32 DevKit V1 (30 pines), largo sobre X con la antena hacia +X; headers arriba y abajo.
ESP_LEFT = ["EN", "VP", "VN", "D34", "D35", "D32", "D33", "D25", "D26", "D27", "D14", "D12", "D13", "GND", "VIN"]
ESP_RIGHT = ["D23", "D22", "TX0", "RX0", "D21", "D19", "D18", "D5", "TX2", "RX2", "D4", "D2", "D15", "GND", "3V3"]


def _board(key, at=None):
    """(centro x, z), tamaño en x, tamaño en z y alto de cada placa sobre el tabique.

    at elige entre placas repetidas (los dos XL4015) por su centro."""
    for k, (x, z), rot in S._layout():
        if k == key and (at is None or (x, z) == at):
            L, W, h = P.size(k)
            return (x, z), (L, W) if rot == 0 else (W, L), h
    raise KeyError(key)


def boards():
    """[(rol, nombre, sólido)] placas de la cámara electrónica como bloques simples."""
    out = []
    colors = {"esp32": "pcb_esp", "xl4015": "pcb_blue", "ads1115": "pcb_purple", "d4184": "pcb_red", "bus": "pcb_green"}
    for k, (x, z), rot in S._layout():
        L, W, h = P.size(k)
        sx, sz = (L, W) if rot == 0 else (W, L)
        y1 = S.Y_DIV - 2.5
        out.append((colors[k], k, cq.Solid.makeBox(sx, h, sz, V(x - sx / 2, y1 - h, z - sz / 2))))
    return out


def _esp_pin(name):
    (x, z), (sx, sz), h = _board("esp32")
    for row, zz in ((ESP_LEFT, z - sz / 2 + 1.6), (ESP_RIGHT, z + sz / 2 - 1.6)):
        if name in row:
            i = row.index(name)
            return (x + sx / 2 - 4 - i * 2.54, S.Y_DIV - 2.5 - h, zz)
    raise KeyError(name)


def _female_inner(port, pin):
    """Parte trasera de la hembra lateral (donde llegan los cables por dentro)."""
    n = dict(S.SIDE_DOCKS)[port]
    zs = dict(zip([d for d, _ in S.SIDE_DOCKS], S.SIDE_ZS))
    ft, fw, fl = P.SS_FEMALE[n]
    x = S.WO / 2 - S.T - (fl - P.SS_OUT)
    pitch = fw / n
    y = S.Y_ELEC - fw / 2 + pitch * (pin - 0.5)
    return (x, y, zs[port])


def _source(src):
    if src.startswith("GPIO"):
        return _esp_pin("D" + src[4:])
    if src == "GND":
        (x, z), (sx, sz), h = _board("bus")
        return (x + sx / 2 - 4, S.Y_DIV - 2.5 - h, z + sz / 4)
    (x, z), (sx, sz), h = _board("xl4015", S.XL2_AT)
    return (x + sx / 2 - 5, S.Y_DIV - 2.5 - h, z)            # bornes de salida en el extremo derecho


def inner_wires():
    """[(color, radio, puntos)] cables dentro de la estación, de cada origen a su terminal."""
    out = []
    done = set()
    for color, func, port, pin, src in ETHERNET:
        key = (port, pin, src)
        if key in done:                       # 5 V y GND van con un solo cable por dentro
            continue
        done.add(key)
        a = _source(src)
        b = _female_inner(port, pin)
        mid = (a[0] + (b[0] - a[0]) * 0.6, S.Y_DIV - 30, (a[2] + b[2]) / 2)   # por delante de las placas
        out.append((color, 0.7, [a, (a[0], a[1] - 4, a[2]), mid, (b[0] - 6, b[1], b[2]), b]))
    return out


def diagram_svg():
    """Diagrama de conexiones: origen en la estación → toma → hilo del Ethernet → servo."""
    W, H = 1700, 940
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" font-family="Arial, sans-serif">',
           f'<rect width="{W}" height="{H}" fill="#FFFFFF"/>',
           '<text x="40" y="58" font-size="34" font-weight="bold" fill="#14301F">Cableado de la dosificación</text>',
           '<text x="40" y="94" font-size="20" fill="#5A6F69">Un solo cable Ethernet (8 hilos) de las tomas DOSIS y LUZ '
           'de la estación hasta los cuatro servos SG90</text>']

    def box(x, y, w, h, title, fill, sub=""):
        out.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="12" fill="{fill}" stroke="#14301F" stroke-width="2"/>')
        out.append(f'<text x="{x + w / 2}" y="{y + 32}" text-anchor="middle" font-size="22" font-weight="bold" fill="#FFFFFF">{title}</text>')
        if sub:
            out.append(f'<text x="{x + w / 2}" y="{y + 56}" text-anchor="middle" font-size="16" fill="#E6EEE9">{sub}</text>')

    # columna 1: orígenes dentro de la estación
    src_y = {"GND": 240, "XL4015 #2": 380, "GPIO13": 520, "GPIO26": 580, "GPIO18": 680, "GPIO19": 740}
    box(40, 170, 260, 110, "Bus de tierra", "#2E7D4F", "GND común")
    box(40, 310, 260, 110, "XL4015 #2", "#2F5FA7", "salida 5–6 V")
    box(40, 450, 260, 330, "ESP32 DevKit", "#1E3A5F", "señales PWM 3.3 V")
    for k, y in src_y.items():
        label = {"XL4015 #2": "OUT +", "GND": "GND"}.get(k, k)
        out.append(f'<circle cx="300" cy="{y}" r="7" fill="#F2B33D"/>')
        out.append(f'<text x="285" y="{y + 6}" text-anchor="end" font-size="19" fill="#FFFFFF">{label}</text>')
    # columna 2: tomas de la estación (hembras), terminales numerados
    term_y = {("DOSIS", 1): 240, ("DOSIS", 2): 380, ("DOSIS", 3): 520, ("DOSIS", 4): 580,
              ("LUZ", 1): 640, ("LUZ", 2): 680, ("LUZ", 3): 740}
    out.append('<rect x="560" y="200" width="170" height="410" rx="12" fill="#3C4A44" stroke="#14301F" stroke-width="2"/>')
    out.append('<text x="645" y="185" text-anchor="middle" font-size="22" font-weight="bold" fill="#14301F">DOSIS · Superseal 4 vías</text>')
    out.append('<rect x="560" y="620" width="170" height="160" rx="12" fill="#3C4A44" stroke="#14301F" stroke-width="2"/>')
    out.append('<text x="645" y="810" text-anchor="middle" font-size="22" font-weight="bold" fill="#14301F">LUZ · Superseal 3 vías</text>')
    for (port, pin), y in term_y.items():
        out.append(f'<circle cx="560" cy="{y}" r="7" fill="#FFFFFF" stroke="#14301F" stroke-width="2"/>')
        out.append(f'<circle cx="730" cy="{y}" r="7" fill="#FFFFFF" stroke="#14301F" stroke-width="2"/>')
        txt = "pin 1 · libre" if (port, pin) == ("LUZ", 1) else f"pin {pin}"
        out.append(f'<text x="645" y="{y + 6}" text-anchor="middle" font-size="18" fill="#FFFFFF">{txt}</text>')
    # columna 3: Ethernet
    box(900, 140, 300, 640, "Cable Ethernet", "#3B6EA8", "T568B · 24 AWG")
    eth_y = {}
    for i, (color, func, port, pin, src) in enumerate(ETHERNET):
        y = 230 + i * 66
        eth_y[color] = y
        c = WIRE_RGB[color]
        out.append(f'<rect x="920" y="{y - 13}" width="260" height="26" rx="13" fill="{c}" stroke="#14301F" stroke-width="1"/>')
        if "/" in color:
            out.append(f'<rect x="920" y="{y - 4}" width="260" height="8" fill="#FFFFFF" opacity="0.65"/>')
        out.append(f'<text x="1050" y="{y + 6}" text-anchor="middle" font-size="16" font-weight="bold" fill="#14301F">{color} · {func}</text>')
        # orígenes → tomas
        ty = term_y[(port, pin)]
        out.append(f'<path d="M300 {src_y[src]} C 430 {src_y[src]}, 430 {ty}, 560 {ty}" fill="none" stroke="{c}" stroke-width="5"/>')
        # tomas → Ethernet
        out.append(f'<path d="M730 {ty} C 820 {ty}, 820 {y}, 920 {y}" fill="none" stroke="{c}" stroke-width="5"/>')
    # columna 4: servos (naranja = señal, rojo = +V, café = GND en el SG90)
    servo_y = {"A": 200, "B": 360, "pH+": 520, "pH-": 680}
    for name, y in servo_y.items():
        box(1400, y - 50, 260, 120, f"Servo {name}", "#2C6CB0", "SG90 · válvula pinch")
        for k, (lab, col, dy) in enumerate((("señal", "#F28C28", -20), ("+5 V", "#D93A3A", 10), ("GND", "#7B4B2A", 40))):
            out.append(f'<circle cx="1400" cy="{y + dy}" r="6" fill="{col}"/>')
            out.append(f'<text x="1412" y="{y + dy + 5}" font-size="14" fill="#FFFFFF">{lab}</text>')
    for color, func, port, pin, src in ETHERNET:
        y = eth_y[color]
        c = WIRE_RGB[color]
        if func in SERVO_OF:
            sy = servo_y[SERVO_OF[func]] - 20
            out.append(f'<path d="M1180 {y} C 1290 {y}, 1290 {sy}, 1400 {sy}" fill="none" stroke="{c}" stroke-width="5"/>')
        else:   # 5 V y GND se reparten a los cuatro servos
            dy = 10 if "5 V" in func else 40
            for name, sy in servo_y.items():
                out.append(f'<path d="M1180 {y} C 1290 {y}, 1290 {sy + dy}, 1400 {sy + dy}" fill="none" stroke="{c}" '
                           f'stroke-width="2.5" opacity="0.8"/>')
    out.append(f'<text x="40" y="{H - 60}" font-size="17" fill="#5A6F69">Dentro del módulo de dosificación el Ethernet se abre bajo un termoencogible: '
               'cada señal va a su servo y los pares de 5 V y GND se reparten a los cuatro.</text>')
    out.append(f'<text x="40" y="{H - 32}" font-size="17" fill="#5A6F69">Una válvula se mueve a la vez (firmware), así que el par de 5 V lleva como máximo ~0.7 A. '
               'LUZ 1 queda libre.</text>')
    out.append('</svg>')
    return "\n".join(out)


# --- Todas las tomas -----------------------------------------------------------
# (toma, terminal, función, origen). Orden de las tomas de 3 vías: GND, +5 V, señal.
# Fuentes: D60 (TDS en ADS1115 A1, DS18B20 en GPIO4), firmware (flotador GPIO27), D65 (bomba),
# D70 (dosificación), D73 (luces). pH en A0 y el orden de LUX se suponen (por confirmar).
PORT_PINS = [
    ("pH", 1, "GND", "GND"), ("pH", 2, "+5 V", "5V"), ("pH", 3, "Po (pH)", "ADS A0"),
    ("TDS", 1, "GND", "GND"), ("TDS", 2, "+5 V", "5V"), ("TDS", 3, "señal TDS", "ADS A1"),
    ("T AG", 1, "GND", "GND"), ("T AG", 2, "+5 V", "5V"), ("T AG", 3, "1-Wire", "GPIO4"),
    ("NIV", 1, "GND", "GND"), ("NIV", 2, "flotador", "GPIO27"),
    ("LUX", 1, "GND", "GND"), ("LUX", 2, "+5 V", "5V"), ("LUX", 3, "SDA", "GPIO21"), ("LUX", 4, "SCL", "GPIO22"),
    ("T EX", 1, "GND", "GND"), ("T EX", 2, "+5 V", "5V"), ("T EX", 3, "1-Wire", "GPIO4"),
    ("BOMBA", 1, "+24 V", "24V"), ("BOMBA", 2, "negativo bomba", "MOS1 A"),
    ("DOSIS", 1, "GND", "GND"), ("DOSIS", 2, "+5 V servos", "XL4015 #2"),
    ("DOSIS", 3, "señal A", "GPIO13"), ("DOSIS", 4, "señal B", "GPIO26"),
    ("LUZ", 2, "señal pH Up", "GPIO18"), ("LUZ", 3, "señal pH Down", "GPIO19"),
    ("LUCES", 1, "+5 V lámpara", "XL4015 #2"), ("LUCES", 2, "negativo lámpara", "MOS1 B"),
    ("LUCES", 3, "botón S1", "MOS2 A"),
]
# Color de cada toma (cables de señal); GND negro y alimentación roja en todas.
PORT_RGB = {"pH": "#00B4D8", "TDS": "#1B7F3B", "T AG": "#7B61C9", "NIV": "#F2B33D", "LUX": "#B5D334",
            "T EX": "#E07A9F", "BOMBA": "#E76F51", "DOSIS": "#3B6EA8", "LUZ": "#C9A27E", "LUCES": "#C05BE0"}
POWER_RGB = {"GND": "#1A1A1A", "5V": "#D93A3A", "24V": "#8B1E1E", "XL4015 #2": "#F08080"}


def _pin_xyz(port, pin):
    """Parte trasera de la hembra (piso o costado) en el terminal pedido."""
    floor = dict(S.SENSOR_DOCKS)
    if port in floor:
        n = floor[port]
        x = dict(zip([d for d, _ in S.SENSOR_DOCKS], S._dock_xs()))[port]
        ft, fw, fl = P.SS_FEMALE[n]
        return (x, S.Y_ELEC - fw / 2 + fw / n * (pin - 0.5), fl - S.FLOOR_OUT)
    for docks, sx in ((S.SIDE_DOCKS, 1), (S.LEFT_DOCKS, -1)):
        names = [d for d, _ in docks]
        if port in names:
            n = dict(docks)[port]
            z = S.SIDE_ZS[names.index(port)]
            ft, fw, fl = P.SS_FEMALE[n]
            x = sx * (S.WO / 2 - S.T - (fl - P.SS_OUT))
            return (x, S.Y_ELEC - fw / 2 + fw / n * (pin - 0.5), z)
    raise KeyError(port)


def _src_xyz(src, k):
    """Origen dentro de la estación; k separa varios cables que salen del mismo lugar."""
    y = lambda h: S.Y_DIV - 2.5 - h
    if src.startswith("GPIO"):
        return _esp_pin("D" + src[4:])
    if src == "GND":                                   # WAGO de abajo del bus
        (x, z), (sx, sz), h = _board("bus")
        return (x - sx / 2 + 4 + (k % 5) * 5.5, y(h), z - sz / 4)
    if src == "5V":                                    # WAGO de arriba del bus (sale del XL4015 #1)
        (x, z), (sx, sz), h = _board("bus")
        return (x - sx / 2 + 4 + (k % 5) * 5.5, y(h), z + sz / 4)
    if src == "24V":
        return (S.DC_PASS[0], S.Y_DIV - 1, S.DC_PASS[1])
    if src.startswith("ADS"):
        (x, z), (sx, sz), h = _board("ads1115")
        return (x - sx / 2 + 6 + int(src[-1]) * 2.54, y(h), z - sz / 2 + 2)
    if src.startswith("MOS"):                          # bornes de salida a la derecha de cada módulo
        mods = sorted(zz for kk, (xx, zz), _ in S._layout() if kk == "d4184")
        (x, z), (sx, sz), h = _board("d4184", (33.0, mods[int(src[3]) - 1]))
        return (x + sx / 2 - 3, y(h), z + (-4 if src.endswith("A") else 4))
    return _source(src)


def all_wires():
    """[(rgb, radio, puntos, toma)] un cable por terminal de cada toma, desde su origen."""
    out, used = [], {}
    for port, pin, func, src in PORT_PINS:
        k = used.get(src, 0)
        used[src] = k + 1
        rgb = POWER_RGB.get(src, PORT_RGB[port])
        a, b = _src_xyz(src, k), _pin_xyz(port, pin)
        floor = port in dict(S.SENSOR_DOCKS)
        front = S.Y_DIV - 26 - (k % 4) * 2
        if floor:
            pts = [a, (a[0], a[1] - 4, a[2]), (a[0] * 0.5 + b[0] * 0.5, front, a[2] * 0.4 + b[2] * 0.6),
                   (b[0], b[1], b[2] + 10), b]
        else:
            pts = [a, (a[0], a[1] - 4, a[2]), (a[0] + (b[0] - a[0]) * 0.6, front, (a[2] + b[2]) / 2),
                   (b[0] - 6 * (1 if b[0] > 0 else -1), b[1], b[2]), b]
        out.append((rgb, 0.7, pts, port))
    return out
