<p align="center">
  <img src="docs/screenshots/icono.png" width="110" alt="Ícono de Musica" />
</p>

<h1 align="center">Musica</h1>

<p align="center">
  Reproductor de música para Android que encuentra las canciones guardadas en tu celular<br/>
  y te deja escucharlas, organizarlas y personalizarlas.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Media3-ExoPlayer-FF8A3D" alt="Media3 ExoPlayer" />
</p>

---

<p align="center">
  <a href="https://github.com/alejandrogonzalezchavez742-cyber/M-sica/releases/latest">
    <img src="https://img.shields.io/github/v/release/alejandrogonzalezchavez742-cyber/M-sica?label=Descargar%20APK&logo=android&color=FF8A3D" alt="Descargar APK" />
  </a>
</p>

## Capturas

<p align="center">
  <img src="docs/screenshots/01_canciones.png" width="260" alt="Lista de canciones" />
  &nbsp;
  <img src="docs/screenshots/02_reproductor.png" width="260" alt="Reproductor a pantalla completa" />
  &nbsp;
  <img src="docs/screenshots/04_mas_escuchadas.png" width="260" alt="Más escuchadas" />
</p>

<p align="center">
  <img src="docs/screenshots/03_favoritas.png" width="260" alt="Favoritas" />
  &nbsp;
  <img src="docs/screenshots/05_mis_listas.png" width="260" alt="Mis listas" />
  &nbsp;
  <img src="docs/screenshots/06_lista.png" width="260" alt="Dentro de una lista" />
</p>

> Las capturas usan canciones y portadas de demostración.

## Funciones

**Tu música, automáticamente**
- Detecta todas las canciones del teléfono (MP3, M4A, FLAC, OGG, WAV…), sin tonos ni notas de voz.
- Buscador por canción, artista o álbum.

**Reproductor**
- Pantalla completa con la portada grande y el fondo difuminado con sus colores.
- Play/pausa, anterior/siguiente, retroceder 10 s, adelantar 30 s, aleatorio y repetir (todas o una).
- Sigue sonando en segundo plano, con controles en la notificación y en la pantalla de bloqueo.
- Se pausa sola al desconectar los audífonos.

**Bibliotecas**
- ❤️ **Favoritas**: toca el corazón de cualquier canción.
- 📈 **Más escuchadas**: ranking automático. Una canción cuenta cuando la escuchas al menos 30 segundos (o la mitad), así que las que te saltas no suman.
- 📂 **Mis listas**: crea, renombra y elimina listas, agrega canciones o «Reproducir a continuación».

**Portadas**
- Muestra la portada incrustada en cada archivo de audio.
- Puedes poner **tu propia imagen** de la galería a cualquier canción o lista (menú ⋮ → *Cambiar imagen…*).

## Cómo instalarla

**Opción rápida:** descarga el APK desde [Releases](https://github.com/alejandrogonzalezchavez742-cyber/M-sica/releases/latest) e instálalo en tu celular.

**Desde el código:**

1. Clona el repositorio:
   ```bash
   git clone https://github.com/alejandrogonzalezchavez742-cyber/M-sica.git
   ```
2. Ábrelo con **Android Studio** y espera a que termine el *Gradle Sync*.
3. Conecta tu celular con la **depuración USB** activada (o usa un emulador) y pulsa ▶ **Run**.
4. Acepta el permiso para leer tu música.

También puedes generar el APK con:

```bash
./gradlew assembleDebug
# queda en app/build/outputs/apk/debug/app-debug.apk
```

## Tecnologías

| | |
|---|---|
| Lenguaje | Kotlin |
| Interfaz | Android Views + Material 3 |
| Reproducción | AndroidX **Media3** (ExoPlayer + MediaSessionService) |
| Imágenes | **Coil** con un cargador propio de portadas incrustadas |
| Música del teléfono | `MediaStore` |
| Datos guardados | JSON local (favoritas, conteos y listas) |

**Requisitos:** Android 7.0 (API 24) o superior.

## Estructura del código

```
app/src/main/java/com/example/musica/
├── MainActivity.kt      Pantalla principal: pestañas, búsqueda, listas y mini reproductor
├── PlayerActivity.kt    Reproductor a pantalla completa
├── PlaybackService.kt   Servicio de reproducción en segundo plano y conteo de escuchas
├── MusicScanner.kt      Busca las canciones del teléfono
├── Library.kt           Favoritas, más escuchadas y listas (se guardan en el teléfono)
├── ArtLoader.kt         Saca las portadas de los archivos de audio
├── CoverStore.kt        Imágenes personalizadas elegidas de la galería
├── SongAdapter.kt       Filas de canciones
├── PlaylistAdapter.kt   Filas de listas
└── Shared.kt            Diálogos y utilidades comunes
```

## Permisos

| Permiso | Para qué |
|---|---|
| `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` | Leer las canciones del teléfono |
| `POST_NOTIFICATIONS` | Mostrar los controles en la notificación |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Seguir reproduciendo con la app cerrada |

Para las imágenes personalizadas se usa el selector de fotos del sistema, que no pide permiso de galería: la app solo ve la imagen que eliges.
