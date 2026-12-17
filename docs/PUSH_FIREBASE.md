# Notificaciones push con Firebase (D87, RF-21)

El código ya está listo en la app y en el servidor. Falta que **tú** crees el proyecto de Firebase
y pongas dos archivos privados. Ninguno de los dos se sube a Git (`.gitignore` los excluye).

| Archivo | Para qué | Dónde va | ¿Secreto? |
|---|---|---|---|
| `google-services.json` | Identifica la app ante Firebase | `C:\Hydromate\mobile\app\google-services.json` (solo en tu PC) | No es una contraseña, pero se queda fuera del repo |
| Llave de la cuenta de servicio (`hydromate-....json`) | Permite al servidor enviar notificaciones | En tu PC: `C:\Users\danna\.hydromate\firebase-service-account.json`; en la VPS: dentro de `/etc/hydromate/.env` en base64 | **Sí**: quien la tenga puede mandar notificaciones a tu app |

## 1. Crear el proyecto (5 min)

1. Entra a <https://console.firebase.google.com> con tu cuenta de Google → **Crear un proyecto**.
2. Nombre: `HydroMate`. Google Analytics: **desactivado** (no se usa). Crear.

## 2. Registrar la app Android → `google-services.json`

1. En la página del proyecto: ícono de Android (**Agregar app**).
2. Nombre del paquete: **`com.hydromate.mobile`** (exacto). Apodo: `HydroMate`. El SHA-1 no hace falta para FCM.
3. **Descargar google-services.json** y guárdalo en `C:\Hydromate\mobile\app\google-services.json`.
4. Los pasos de «Agregar el SDK» ya están hechos en el código: sáltalos (Siguiente → Ir a la consola).

## 3. Cuenta de servicio → llave para el servidor

1. ⚙ **Configuración del proyecto** → pestaña **Cuentas de servicio** → **Generar nueva clave privada** → Generar.
2. Guarda el JSON como `C:\Users\danna\.hydromate\firebase-service-account.json` (fuera del repo, junto a la llave de firma).
3. En la pestaña **Cloud Messaging** confirma que «API de Firebase Cloud Messaging (V1)» diga **Habilitada**
   (en proyectos nuevos ya lo está). La «API heredada» no se usa.

## 4. Ponerla en la VPS (sin dejar copias)

En PowerShell, desde tu PC (cambia `usuario@vps` por tu acceso SSH):

```powershell
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.hydromate\firebase-service-account.json"))
"HYDROMATE_FCM_SERVICE_ACCOUNT_B64=$b64" | ssh usuario@vps "sudo tee -a /etc/hydromate/.env > /dev/null"
```

Después, en la VPS, redespliega para que el contenedor lea la variable (también lo hace solo el
siguiente cambio en `main`):

```bash
cd /ruta/del/repo && sudo sh deployment/deploy.sh /etc/hydromate/.env
```

## 5. Compilar la app con Firebase

Con `google-services.json` en su lugar, compila de nuevo (Gradle detecta el archivo y aplica el plugin):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
& .\mobile\gradlew.bat -p mobile :app:assembleRelease
```

Sin el archivo la app compila igual, pero en «Más › Notificaciones» dice que esta versión no trae Firebase.

## 6. Comprobar

1. Instala el APK nuevo, inicia sesión y en **Más › Notificaciones** toca **Activar notificaciones**
   (Android 13+ pide permiso). Debe decir «Notificaciones activas en este teléfono».
   Si dice «el servidor todavía no tiene Firebase configurado», falta el paso 4.
2. En la VPS: `docker compose -p hydromate exec api php artisan hydromate:push-test tu@correo` → «Enviadas: 1».
3. Prueba real: sube el pH mínimo por encima de la lectura actual en **Cultivo › Cambiar rangos**;
   con la siguiente lectura llega «{torre}: pH fuera de rango». Regresa el rango y la alerta se cierra.

Si se filtra la llave: Firebase › Cuentas de servicio › administrar en Google Cloud → borrar esa
clave, generar otra y repetir el paso 4.
