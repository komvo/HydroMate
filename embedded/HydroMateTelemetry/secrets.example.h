#pragma once
// Copiar como secrets.h (ignorado por Git) y editar SOLO ese archivo privado.
// D86: una torre nueva no necesita nada más que MQTT_HOST y MQTT_ROOT_CA. Su Wi-Fi llega por
// Bluetooth desde la app HydroMate, su identificador sale de la MAC y su usuario MQTT lo da el
// servidor al anunciarse (POST /api/devices/announce).
constexpr char WIFI_SSID[] = "";      // opcional: red fija; vacío = alta por Bluetooth al encender
constexpr char WIFI_PASSWORD[] = "";
constexpr char DEVICE_ID[] = "";      // vacío = "hydromate-" + últimos 3 bytes de la MAC
constexpr char MQTT_HOST[] = "hydromate-kevin.duckdns.org"; // Copiar al archivo privado; configurable.
constexpr uint16_t MQTT_PORT = 8884;
constexpr char MQTT_USER[] = "";      // solo torres anteriores a D86 (usuario compartido)
constexpr char MQTT_PASSWORD[] = "";
constexpr bool MQTT_TLS = true; // Banco LAN plano requiere opt-in de compilación explícito.
constexpr char MQTT_ROOT_CA[] = ""; // Certificado PEM de CA real; también valida la API (HTTPS 9443).
// Código de la torre (8+ caracteres) que pide la app al agregarla. Vacío: se genera uno al primer
// arranque y se guarda en NVS; el comando serie WIFI CODE lo muestra (para la etiqueta de la torre).
#define HYDROMATE_BLE_POP ""
// Opcional: base de la API si no es https://<MQTT_HOST>:9443
// #define HYDROMATE_API_URL "https://hydromate-kevin.duckdns.org:9443"
