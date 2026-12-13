# Dibs

Cliente Android nativo (Kotlin + Jetpack Compose) para [Seerr](https://github.com/seerr-team/seerr) (Overseerr / Jellyseerr).

## Problema que resuelve

Cuando estás fuera de casa y tu servidor doméstico (Plex/Jellyfin + Seerr + Radarr/Sonarr) se encuentra apagado o inaccesible, Dibs te permite buscar contenidos y solicitar películas y series en cualquier momento. Las solicitudes se guardan en una cola local protegida (Room) y se envían de forma automática en segundo plano apenas tu servidor vuelva a responder (por ejemplo, al llegar a casa y conectarte a tu red local Wi-Fi).

## Características principales

- **Búsqueda offline-first:** Tendencias, sinopsis, detalles y pósters se consultan directamente contra la API de TMDB (The Movie Database). La app es completamente funcional aunque el servidor Seerr esté apagado.
- **Detalle completo, como en Seerr:** sinopsis, eslogan, clasificación, duración y géneros; una tabla con estado, fechas de estreno (cines, digital, físico) o de emisión, recaudación, presupuesto, idioma y país originales, dirección, guion, creadores, estudios o cadena y la nota de TMDB; dónde se ve en streaming en tu país; enlaces a TMDB, IMDb y TheTVDB; la colección (con sus otras películas); reparto con fotos y personajes; recomendaciones y títulos similares; palabras clave.
- **Temporadas y episodios:** en las series se eligen las temporadas a pedir (o todas, incluidos los especiales). Cada temporada se despliega para ver sus episodios con título, fecha, sinopsis e imagen. Las temporadas que Seerr ya tiene aparecen bloqueadas (tocarlas avisa "Ya en Seerr") y nunca se piden de nuevo. Mientras un pedido sigue en el teléfono, sus temporadas se cambian tocándolo en Pedidos.
- **Pedidos sincronizados con Seerr:** la pestaña **Pedidos** muestra arriba lo que todavía está solo en el teléfono (sección "Pendientes", visible solo si hay algo) y debajo tus pedidos en Seerr, con póster, año, temporadas, estado (pedido, procesando, disponible, disponible en parte, rechazado) y cuándo se pidió. La lista se descarga al conectarse con Seerr, al recuperar la red y en cada envío en segundo plano; lo que borrás en el servidor desaparece de la app. En Descubrir, los pósters marcan con un ícono lo que ya está en Seerr.
- **Watchlist:** la estrella en el detalle de cada título lo agrega o lo quita de tu watchlist de Seerr, y la pestaña **Watchlist** la muestra como una grilla de pósters. Funciona sin conexión: el cambio se ve al instante y se manda solo cuando Seerr vuelve a responder (`POST /api/v1/watchlist`, `DELETE /api/v1/watchlist/{tmdbId}`; la lista se lee de `GET /api/v1/discover/watchlist`). Con un usuario de Seerr vinculado a Plex, Seerr muestra la watchlist de Plex pero la estrella guarda en la lista propia de Seerr, así que los cambios no se ven en la pestaña; con Jellyfin, Emby o sin Plex funciona completa.
- **Borrar deslizando:** deslizar un pedido de Seerr lo elimina (los archivos quedan) o borra la película o serie de Radarr/Sonarr con sus archivos. Qué hace cada lado y si pregunta antes se elige en Ajustes; por defecto deslizar a la izquierda elimina el pedido, y siempre pregunta.
- **Cola local en Room:** Cada solicitud almacena el `tmdbId`, tipo de medio (`movie` o `tv`), título, URL del póster y temporadas elegidas, con clave única `(mediaType, tmdbId)` para impedir duplicados.
- **Sincronización en segundo plano con WorkManager:**
  - Chequeo de estado previo (`GET /api/v1/status` con timeout de 5s) para verificar que el servidor esté activo antes de intentar enviar pedidos.
  - Envío automático de solicitudes (`POST /api/v1/request`).
  - Descarga de tus pedidos (`GET /api/v1/request?requestedBy=…`, títulos desde `GET /api/v1/{movie|tv}/{id}`); borrado con `DELETE /api/v1/request/{id}` y, para quitar archivos, `DELETE /api/v1/media/{id}/file` y `DELETE /api/v1/media/{id}`.
  - Manejo de códigos HTTP: `200` y `409` (ya solicitado previamente) se consideran éxitos y remueven el ítem de la cola; si Seerr rechaza un pedido (API key inválida, sin permiso, sin cuota) queda en la cola y Pedidos muestra el motivo.
  - Disparadores: al encolar un ítem, al abrir la app y periódicamente cada 15 minutos. Si quedan pedidos sin enviar, también apenas el teléfono se conecta a un Wi-Fi o, con "Solo Wi-Fi" desactivado, cuando una VPN como Tailscale se conecta o se cae (aunque la app esté cerrada).
- **Opciones avanzadas de Seerr:** perfil de calidad, carpeta raíz y etiquetas, como en el diálogo de pedido de Seerr (con los predeterminados de anime para anime). Se leen de Seerr cuando está en línea y se guardan en el teléfono, así funcionan sin conexión. Si al enviar algo ya no existe en el servidor, se usa el predeterminado o se quita la etiqueta, y una notificación lo avisa.
- **Errores claros:** los errores de TMDB dicen qué pasó y tienen "Reintentar" (y se reintentan solos cuando vuelve la red); el estado de Seerr se ve en Ajustes; Ajustes valida la URL.
- **Idioma:** español o inglés (o el del sistema), en Ajustes. Títulos y sinopsis de TMDB vienen en ese idioma.
- **Pantalla:** la etiqueta PELÍCULA / SERIE se puede ocultar en Ajustes › Pantalla.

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
5. **Deslizar un pedido** (opcional): la acción de cada lado (nada, eliminar pedido, borrar archivos) y si pregunta antes de eliminar un pedido o borrar archivos. Borrar archivos no se puede deshacer.

## Créditos

<a href="https://www.themoviedb.org/"><img src="docs/tmdb-logo.svg" alt="The Movie Database (TMDB)" width="120"></a>

This product uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB.