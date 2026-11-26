# Dibs

Cliente Android nativo (Kotlin + Jetpack Compose) para [Seerr](https://github.com/seerr-team/seerr) (Overseerr / Jellyseerr).

## Problema que resuelve

Cuando estás fuera de casa y tu servidor doméstico (Plex/Jellyfin + Seerr + Radarr/Sonarr) se encuentra apagado o inaccesible, Dibs te permite buscar contenidos y solicitar películas y series en cualquier momento. Las solicitudes se guardan en una cola local protegida (Room) y se envían de forma automática en segundo plano apenas tu servidor vuelva a responder (por ejemplo, al llegar a casa y conectarte a tu red local Wi-Fi).

## Características principales

- **Búsqueda offline-first:** Tendencias, sinopsis, detalles y pósters se consultan directamente contra la API de TMDB (The Movie Database). La app es completamente funcional aunque el servidor Seerr esté apagado.
- **Detalle y temporadas:** Al tocar un póster se ve la sinopsis, año, géneros y reparto. En las series se eligen las temporadas a pedir (o todas, incluidos los especiales), y se pueden cambiar mientras el pedido sigue en cola tocándolo en Pendientes.
- **Cola local en Room:** Cada solicitud almacena el `tmdbId`, tipo de medio (`movie` o `tv`), título, URL del póster y temporadas elegidas, con clave única `(mediaType, tmdbId)` para impedir duplicados.
- **Sincronización en segundo plano con WorkManager:**
  - Chequeo de estado previo (`GET /api/v1/status` con timeout de 5s) para verificar que el servidor esté activo antes de intentar enviar pedidos.
  - Envío automático de solicitudes (`POST /api/v1/request`).
  - Manejo de códigos HTTP: `200` y `409` (ya solicitado previamente) se consideran éxitos y remueven el ítem de la cola; si Seerr rechaza un pedido (API key inválida, sin permiso, sin cuota) queda en la cola y Pendientes muestra el motivo.
  - Disparadores: al encolar un ítem, al abrir la app y periódicamente cada 15 minutos. Si quedan pedidos sin enviar, también apenas el teléfono se conecta a un Wi-Fi o, con "Solo Wi-Fi" desactivado, cuando una VPN como Tailscale se conecta o se cae (aunque la app esté cerrada).
- **Opciones avanzadas de Seerr:** perfil de calidad, carpeta raíz y etiquetas, como en el diálogo de pedido de Seerr (con los predeterminados de anime para anime). Se leen de Seerr cuando está en línea y se guardan en el teléfono, así funcionan sin conexión. Si al enviar algo ya no existe en el servidor, se usa el predeterminado o se quita la etiqueta, y una notificación lo avisa.
- **Errores claros:** los errores de TMDB dicen qué pasó y tienen "Reintentar" (y se reintentan solos cuando vuelve la red); el estado de Seerr se ve en Ajustes; Ajustes valida la URL.
- **Idioma:** español o inglés (o el del sistema), en Ajustes. Títulos y sinopsis de TMDB vienen en ese idioma.

## Stack tecnológico

- **Lenguaje:** Kotlin
- **UI:** Jetpack Compose + Material 3
- **Base de datos:** Room (KSP)
- **Tareas en segundo plano:** WorkManager
- **Configuración:** Jetpack Preferences DataStore
- **Networking:** Retrofit + OkHttp + kotlinx.serialization
- **Carga de imágenes:** Coil 3
- **Compatibilidad:** Android 8.0+ (minSdk 26, targetSdk 37)

## Configuración

La primera vez que abrís la app te pide permiso para las notificaciones y después te muestra una pantalla para conectarla (se puede saltear y completar más tarde). Los mismos datos están siempre en la pestaña **Ajustes**:
1. **URL de Seerr:** Dirección de tu servidor (ej. `http://192.168.1.10:5055`; si falta `http://` se agrega solo). También acepta `https://`: con un certificado público (Let's Encrypt, Tailscale, un proxy inverso) funciona directo; con uno propio, instalá tu CA en Android (Ajustes › Seguridad › Cifrado y credenciales).
2. **API Key de Seerr:** Obtenida en Seerr > Ajustes > General > Clave API.
3. **Token de TMDB:** Token de lectura ("API Read Access Token") de themoviedb.org > Ajustes > API.
4. **Solo Wi-Fi** (activado por defecto): la cola se envía solo por Wi-Fi. Desactivalo si tu Seerr es accesible por datos móviles (p. ej. con Tailscale).

## Versión release

La llave de firma vive fuera del repo y su contraseña no se escribe en ningún archivo: `scripts/release.sh` la pide (sin mostrarla) y se la pasa solo a esa compilación.

1. Crear la llave, una sola vez:
   ```bash
   mkdir -p ~/.android-signing && chmod 700 ~/.android-signing
   keytool -genkeypair -v -storetype PKCS12 -keystore ~/.android-signing/dibs-release.jks \
       -alias dibs -keyalg RSA -keysize 4096 -validity 10000
   chmod 600 ~/.android-signing/dibs-release.jks
   ```
2. Guardar una copia de `dibs-release.jks` y su contraseña (por ejemplo en un gestor de contraseñas). Sin ellas no se puede actualizar la app instalada.
3. Compilar: `./scripts/release.sh` → `app/build/outputs/apk/release/app-release.apk`. Otra ubicación de la llave: `DIBS_KEYSTORE=/ruta/a/la.jks ./scripts/release.sh`.
4. Para cada versión nueva, subir `versionCode` (y `versionName`) en `app/build.gradle.kts`.

## Créditos

<a href="https://www.themoviedb.org/"><img src="docs/tmdb-logo.svg" alt="The Movie Database (TMDB)" width="120"></a>

This product uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB.