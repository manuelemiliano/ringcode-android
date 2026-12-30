# TimbreQR (RingCode Android)

Aplicación Android nativa (Kotlin + Jetpack Compose) para gestión de timbres digitales mediante códigos QR, videollamadas WebRTC 1 a 1 en tiempo real, señalización con Laravel Reverb (WebSockets), notificaciones push con Firebase Cloud Messaging (FCM), soporte para condominios, geovalla física, modo pausa y grabación local de videollamadas en MP4.

---

## Tabla de contenidos

1. [Arquitectura y tecnologías](#arquitectura-y-tecnologías)
2. [Requerimientos](#requerimientos)
3. [Configuración del proyecto](#configuración-del-proyecto)
4. [Instrucciones de compilación](#instrucciones-de-compilación)
5. [Permisos requeridos](#permisos-requeridos)
6. [Formatos de endpoints (API REST y WebSockets)](#formatos-de-endpoints-api-rest-y-websockets)
7. [Solución de problemas comunes](#solución-de-problemas-comunes)

---

## Arquitectura y tecnologías

- **Lenguaje / UI**: Kotlin `2.4.21`, Jetpack Compose (Material 3), Navigation Compose.
- **Red y serialización**: Retrofit `2.12.0`, OkHttp `4.10.0`, Moshi `1.15.2` (con KSP).
- **Persistencia local**: Room `2.7.0` y DataStore Preferences `1.1.7`.
- **Tiempo real**: Stream WebRTC (`1.3.8`) + WebSockets (Laravel Reverb / protocolo Pusher).
- **Cámara y QR**: CameraX (`1.5.0`) + ZXing Core (`3.5.3`).
- **Servicios de llamada**: `TelecomManager` (`TimbreConnectionService`) y `ForegroundService` (`phoneCall|camera|microphone`).
- **Grabación local**: `MediaCodec` (H.264 + AAC) + `MediaMuxer` (MP4) sobre el stream WebRTC (`WebRtcStreamRecorder`).

---

## Requerimientos

| Componente | Versión / Requisito |
| :--- | :--- |
| **Android Studio** | Versión reciente compatible con AGP `9.1.1` |
| **JDK** | Java 11 o superior (recomendado el JBR incluido en Android Studio) |
| **Gradle** | `9.3.1` (incluido vía wrapper) |
| **Android Gradle Plugin** | `9.1.1` |
| **Android SDK** | `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24` (Android 7.0+) |
| **Dispositivo de pruebas** | Dispositivo físico recomendado (WebRTC + cámara + micrófono + GPS) |

---

## Configuración del proyecto

### 1. Archivo `local.properties`
Asegúrate de tener configurado el SDK de Android en `local.properties` en la raíz del proyecto:

```properties
sdk.dir=C\:\\Users\\TU_USUARIO\\AppData\\Local\\Android\\Sdk
```

### 2. Variables de entorno (`.env`)
El proyecto utiliza `secrets-gradle-plugin`. Si requieres configurar claves (por ejemplo `GEMINI_API_KEY`), copia `.env.example` a `.env`:

```bash
cp .env.example .env
```

### 3. URLs base de API y WebSockets
En `app/build.gradle.kts` se definen las URLs por defecto (`BuildConfig`):
- `DEFAULT_API_BASE_URL`: `"https://api.timbreqr.example/api/v1/"`
- `DEFAULT_REVERB_WS_URL`: `"wss://api.timbreqr.example/app/timbreqr"`

También pueden ajustarse desde la pantalla de configuración dentro de la app (`SettingsScreen`).

### 4. Firebase (`google-services.json`)
Para notificaciones push (FCM), coloca el archivo `google-services.json` dentro de `app/`.  
El plugin está configurado con `MissingGoogleServicesStrategy.WARN`, por lo que compilará aunque no exista en desarrollo local, pero las notificaciones FCM no funcionarán sin él.

### 5. Firma (`signingConfigs`)
En `app/build.gradle.kts` existen dos configuraciones:
- `debug`: usa `debug.keystore` en la raíz (`storePassword = "android"`, `keyAlias = "androiddebugkey"`).
- `release`: lee las variables de entorno `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` (alias `upload`), o busca `${rootDir}/my-upload-key.jks`.

---

## Instrucciones de compilación

### Desde Android Studio
1. Abre la carpeta del proyecto (`timbreqr`).
2. Espera a que finalice **Gradle Sync**.
3. Selecciona un dispositivo o emulador y presiona **Run (`Shift + F10`)**.

### Desde línea de comandos (Windows / PowerShell)
Si usas el JBR de Android Studio directamente con el wrapper:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# Compilar fuentes Kotlin (Debug)
& "$env:JAVA_HOME\bin\java.exe" -Xmx2048m "-Dorg.gradle.appname=gradlew" -cp "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain compileDebugKotlin

# Generar APK Debug
& "$env:JAVA_HOME\bin\java.exe" -Xmx2048m "-Dorg.gradle.appname=gradlew" -cp "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain assembleDebug

# Ejecutar pruebas unitarias
& "$env:JAVA_HOME\bin\java.exe" -Xmx2048m "-Dorg.gradle.appname=gradlew" -cp "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain testDebugUnitTest
```

### En Linux / macOS
```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Los APKs generados se guardan en:
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk`

---

## Permisos requeridos

Declarados en `app/src/main/AndroidManifest.xml`:
- `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`: videollamadas WebRTC, escaneo QR y grabación local MP4.
- `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`: validación de geovalla física (`RF-05`).
- `POST_NOTIFICATIONS`: avisos de timbre e invitaciones (Android 13+).
- `MANAGE_OWN_CALLS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL`, `FOREGROUND_SERVICE_CAMERA`, `FOREGROUND_SERVICE_MICROPHONE`: gestión de llamadas entrantes/activas con `TelecomManager` (Android 14+).

---

## Formatos de endpoints (API REST y WebSockets)

Base URL por defecto: `/api/v1/` (configurada en `TimbreApiService.kt`).  
Las rutas privadas requieren cabecera `Authorization: Bearer <access_token>`.  
Las fechas utilizan formato **ISO 8601 UTC** (ej. `2026-12-30T18:00:00Z`).

### A. Autenticación y dispositivo

| Método | Endpoint | Body / Parámetros | Respuesta |
| :--- | :--- | :--- | :--- |
| `POST` | `auth/register` | `{ email, password, name }` | `{ message }` |
| `POST` | `auth/verify-email` | `{ email, code, device_id, fcm_token }` | `{ access_token, user }` |
| `POST` | `auth/resend-verification` | `{ email }` | `{ message }` |
| `POST` | `auth/login` | `{ email, password, device_id, fcm_token }` | `{ access_token, user }` |
| `POST` | `auth/forgot-password` | `{ email }` | `{ message }` |
| `POST` | `auth/reset-password` | `{ email, code, password }` | `{ message }` |
| `POST` | `auth/logout` | — | `200 / 204` |
| `PUT` | `user/fcm-token` | `{ device_id, fcm_token }` | `{ message }` |
| `GET` | `user/profile` | — | `UserDto` |

### B. Timbres, QR, Geovalla y Modo Pausa

| Método | Endpoint | Body / Parámetros | Respuesta |
| :--- | :--- | :--- | :--- |
| `GET` | `doorbells` | Query opcional: `role` | `List<DoorbellDto>` |
| `POST` | `doorbells` | `CreateDoorbellRequest` | `DoorbellDto` |
| `GET` | `doorbells/{uuid}` | Path: `uuid` | `DoorbellDto` |
| `PUT` | `doorbells/{uuid}` | `CreateDoorbellRequest` | `DoorbellDto` |
| `DELETE` | `doorbells/{uuid}` | Path: `uuid` | `200 / 204` |
| `POST` | `doorbells/{uuid}/pause` | `PauseDoorbellRequest` | `DoorbellDto` |
| `DELETE` | `doorbells/{uuid}/pause` | Path: `uuid` | `DoorbellDto` |

**Ejemplo `CreateDoorbellRequest`**:
```json
{
  "name": "Casa Principal",
  "type": "individual",
  "asset_category": "house",
  "geofence_enabled": true,
  "lat": 19.432608,
  "lng": -99.133209,
  "radius_meters": 80,
  "qr_style_config": {
    "fg_color": "#0F172A",
    "bg_color": "#FFFFFF",
    "accent_color": "#0D9488",
    "frame_style": "architectural",
    "dot_style": "rounded",
    "header_text": "TIMBRE DIGITAL",
    "footer_text": "Escanea para tocar el timbre"
  }
}
```
Valores válidos:
- `type`: `"individual"` | `"condominium"`
- `asset_category`: `"house"` | `"apartment"` | `"office"` | `"vehicle"` | `"object"` | `"flyer"`
- `frame_style`: `"architectural"` | `"brass"` | `"minimal"` | `"condominium"`
- `dot_style`: `"square"` | `"rounded"` | `"dots"`

**Ejemplo `PauseDoorbellRequest`**:
```json
{
  "duration_preset": "custom",
  "paused_until": "2026-12-30T18:00:00Z",
  "pause_message": "No estamos disponibles en este momento."
}
```
Valores de `duration_preset`: `"2h"` | `"8h"` | `"1w"` | `"indefinite"` | `"custom"` (`paused_until` requerido en ISO 8601 UTC cuando es `"custom"`).

### C. Condominios (Unidades interiores)

| Método | Endpoint | Body | Respuesta |
| :--- | :--- | :--- | :--- |
| `GET` | `doorbells/{uuid}/units` | — | `List<CondoUnitDto>` |
| `POST` | `doorbells/{uuid}/units` | `{ unit_label, owner_email }` | `CondoUnitDto` |
| `DELETE` | `doorbells/{uuid}/units/{unit_uuid}` | — | `200 / 204` |

### D. Miembros e Invitaciones

| Método | Endpoint | Body | Respuesta |
| :--- | :--- | :--- | :--- |
| `GET` | `doorbells/{uuid}/members` | — | `List<MemberDto>` |
| `POST` | `doorbells/{uuid}/members/invite-email` | `{ email }` | `{ message }` |
| `POST` | `doorbells/{uuid}/members/invite-code` | — | `{ code, expires_at }` |
| `POST` | `invitations/redeem-code` | `{ code }` | `DoorbellDto` |
| `GET` | `invitations` | — | `List<InvitationDto>` |
| `POST` | `invitations/{id}/accept` | — | `{ message }` |
| `POST` | `invitations/{id}/reject` | — | `200 / 204` |
| `DELETE` | `doorbells/{uuid}/members/{user_id}` | — | `200 / 204` |

### E. Llamadas y Señalización WebRTC (Residente)

| Método | Endpoint | Body | Respuesta |
| :--- | :--- | :--- | :--- |
| `GET` | `calls/ice-servers` | — | `IceServersResponse` |
| `POST` | `calls/{call_uuid}/answer` | — | `{ message }` |
| `POST` | `calls/{call_uuid}/reject` | — | `200 / 204` |
| `POST` | `calls/{call_uuid}/signal` | `CallSignalRequest` | `200 / 204` |
| `POST` | `calls/{call_uuid}/end` | — | `{ message }` |
| `GET` | `doorbells/{uuid}/logs` | Query: `page` (default `1`) | `PaginatedLogsResponse` |

**Formato `CallSignalRequest`**:
```json
{
  "type": "offer",
  "payload": {
    "type": "offer",
    "sdp": "v=0\r\n...",
    "candidate": null,
    "sdpMid": null,
    "sdpMLineIndex": null
  }
}
```
(`type`: `"offer"` | `"answer"` | `"ice-candidate"`).

### F. Endpoints Públicos (Visitante)

| Método | Endpoint | Headers / Body | Respuesta |
| :--- | :--- | :--- | :--- |
| `GET` | `public/qr/{qr_hash}` | — | `PublicQrResponse` |
| `POST` | `public/calls/initiate` | `Multipart`: `qr_hash`, `unit_uuid?`, `lat?`, `lng?`, `snapshot?` | `InitiateCallResponse` |
| `POST` | `public/calls/{call_uuid}/signal` | Header `X-Visitor-Token` + `CallSignalRequest` | `200 / 204` |
| `POST` | `public/calls/{call_uuid}/cancel` | Header `X-Visitor-Token` | `200 / 204` |

### G. WebSockets (Laravel Reverb Auth)

| Método | Endpoint | Body | Respuesta |
| :--- | :--- | :--- | :--- |
| `POST` | URL completa de broadcasting auth | `BroadcastingAuthRequest` | `BroadcastingAuthResponse` |

---

## Solución de problemas comunes

### 1. Error `detectado dubious ownership` en Git (Windows)
Si el proyecto está en un disco externo o partición sin permisos NTFS estándar:
```powershell
git config --global --add safe.directory E:/AndroidStudioProjects/timbreqr
```

### 2. Error de firma al compilar `release` o `debug`
- **Debug**: verifica que exista `debug.keystore` en la raíz del proyecto, o quita temporalmente `signingConfig = signingConfigs.getByName("debugConfig")` en `app/build.gradle.kts` si deseas usar el keystore debug por defecto de Android Studio.
- **Release**: asegúrate de definir `KEYSTORE_PATH`, `STORE_PASSWORD` y `KEY_PASSWORD` en el entorno, o colocar `my-upload-key.jks` en la raíz.

### 3. `java` no reconocido o error de versión de JDK
Verifica que `JAVA_HOME` apunte a JDK 11+ (por ejemplo `C:\Program Files\Android\Android Studio\jbr`). En Android Studio: **Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**.

### 4. La videollamada no conecta o se queda en `Negociando WebRTC...`
- Verifica que ambos extremos tengan acceso a internet o al mismo servidor de señalización Reverb (`wss://...`).
- En redes móviles con NAT simétrico o firewalls corporativos, el endpoint `GET calls/ice-servers` debe devolver servidores **TURN** válidos además de STUN.
- Revisa que la URL de API y WebSocket en Ajustes coincida con tu servidor Laravel.

### 5. Problemas al grabar videollamada (MP4)
- Asegúrate de haber concedido los permisos de **Cámara** y **Micrófono** antes de iniciar la llamada.
- Las grabaciones se guardan en almacenamiento interno de la app (`files/recordings/llamada_<uuid>_<timestamp>.mp4`) y se consultan desde la Bitácora.
- Si el micrófono está bloqueado por políticas del dispositivo durante una llamada VoIP, el grabador `WebRtcStreamRecorder` hace respaldo automático a grabación solo de video sin detener la aplicación.

### 6. El servicio en primer plano falla en Android 14+
Asegúrate de que los permisos `CAMERA`, `RECORD_AUDIO` y `POST_NOTIFICATIONS` hayan sido aceptados por el usuario antes de iniciar `CallForegroundService`, ya que Android 14+ exige que el permiso correspondiente esté otorgado antes de iniciar un servicio con `foregroundServiceType="phoneCall|camera|microphone"`.
