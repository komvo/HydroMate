# Demostración del control remoto (H-13, D83)

Objetivo: demostrar con el equipo real un flujo de control **de ida y vuelta**
(app → API → bridge → ESP32 → bridge → API → app) y que las protecciones locales del
ESP32 siguen mandando aunque la orden venga de lejos.

## Preparación

- Backend con las migraciones D82/D83, `HYDROMATE_BRIDGE_TOKEN` configurado y una cuenta
  `owner` u `operator` de `hydromate-01` (PRODUCTION.md). Mosquitto con el ACL nuevo
  (`commands/control` y `commands/result`).
- Firmware D83 cargado, con NTP (las órdenes vencen en 30 s y el ESP32 rechaza sin hora).
- Bomba conectada por el módulo MOSFET (D77) o, para la primera vez, un foco de 24 V
  como carga de prueba. Monitor serie con marca de tiempo guardado en
  `docs/evidence/control-remoto-AAAA-MM-DD.txt`.
- Grabar video mostrando a la vez el teléfono, la bomba (o foco) y el monitor serie.

## Casos

| # | Acción en la app (Control) | Condición física | Esperado en el teléfono | Esperado en serie / equipo |
|---|---|---|---|---|
| 1 | Pausar bomba 5 min | Con agua, bomba recirculando | «El ESP32 aplicó la orden»; estado «en pausa remota» | `CONTROL id=... action=pump_pause`, `PUMP state=PAUSED`, `CONTROL_RESULT ... accepted APPLIED`; la bomba se apaga |
| 2 | Reanudar bomba | Con agua | Aplicada; estado «esperando para arrancar» y luego «recirculando» | `PUMP state=WAITING_RESTART` y a los 5 s `RUNNING` |
| 3 | Reanudar bomba | **Sin agua** (flotador abajo) | Aplicada, pero la bomba sigue «detenida por nivel bajo» | La bomba **no** arranca: la orden no puede encenderla contra el flotador |
| 4 | Pulso de prueba A, 500 ms | Sin agua | «Rechazada: nivel de agua bajo» | `CONTROL_RESULT ... rejected LOW_LEVEL`; ninguna válvula se mueve |
| 5 | Pulso de prueba A, 500 ms | Con agua, bomba > 60 s | «Abrió la válvula…» | `DOSE phase=OPENING channel=A`, cierre a ~900 ms |
| 6 | Pulso de prueba B inmediatamente después del 5 | — | «Rechazada: hay otra dosis o mezcla en curso» | `rejected BUSY` |
| 7 | Activar/desactivar dosificación automática | — | Aplicada; el estado cambia | `DOSE ... auto=1/0` |
| 8 | Pausar bomba con el bridge detenido | — | Tras 30 s: «Nadie la entregó a tiempo» (`expired`) | Nada en serie |
| 9 | Cuenta con rol `viewer` | — | Botones desactivados, «solo lectura»; la API responde 403 si se fuerza | — |
| 10 | Bajar el flotador **durante** la pausa y subirlo al terminar | — | Estado «detenida por nivel bajo» | El nivel bajo tiene prioridad sobre la pausa |

Para cada caso guardar además `GET /api/commands/{id}` (con el token) y anotar los tiempos
de `created_at`, `sent_at` y `answered_at`.

## Resultados

| # | Fecha | Respuesta en la app | Tiempo creada → respondida | Log / video | ¿Cumple? |
|---|---|---|---|---|---|
| 1 | | | | | |
| 2 | | | | | |
| 3 | | | | | |
| 4 | | | | | |
| 5 | | | | | |
| 6 | | | | | |
| 7 | | | | | |
| 8 | | | | | |
| 9 | | | | | |
| 10 | | | | | |

Los casos 3, 4 y 10 son los que demuestran que las protecciones locales se mantienen:
no marcar la demostración como completa sin ellos.
