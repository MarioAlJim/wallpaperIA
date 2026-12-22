# Fondo Animado de Tormenta (Storm Live Wallpaper) para Android

Fondo de pantalla animado para Android, desarrollado en Kotlin con OpenGL ES 3.0. Dibuja una **tormenta** en vivo: nubes en capas con profundidad, lluvia, viento, rayos que iluminan la escena y gotas sobre la pantalla. El fondo puede ser un cielo de solo nubes, uno de los paisajes incluidos o una foto de la galería.

La app funciona sin conexión: no pide permiso de internet, no tiene anuncios y no recopila datos. Está disponible en español e inglés.

* **Requisitos del teléfono**: Android 7.0 (API 24) o posterior y OpenGL ES 3.0.
* **ID de la app**: `com.teamwolf.storm`

---

## Estructura del Proyecto

El proyecto está organizado en tres módulos de Gradle:

* **`:app`**: servicio del fondo de pantalla (`DynamicWallpaperService`), pantalla de ajustes con vista previa en vivo (`WallpaperSettingsActivity`), perfiles rápidos, tutorial y medición inicial del rendimiento del teléfono (`GpuBenchmark`).
* **`:core`**: configuración guardada en `SharedPreferences` (`ConfigManager` y `ConfigProvider`), hilo de dibujo y ritmo de cuadros (`GLRenderThread` y `FramePacing`), utilidades de OpenGL y límites según la gama del teléfono (`DevicePerformance`).
* **`:wallpaper-storm`**: la escena de tormenta. `SceneManager` controla las nubes, la lluvia, los rayos y el viento, y `StormRenderer` los dibuja. También contiene los shaders y las imágenes.

### Rendimiento

La app dibuja a 60 o 30 FPS, según lo que elija el usuario, y baja a 30 FPS con el ahorro de batería. En el primer inicio mide la GPU y, según la gama del teléfono, limita la resolución, los FPS y la cantidad de lluvia y nubes.

---

## Comandos del Proyecto (Gradle Wrapper)

Dado que es un proyecto de Android estándar, puedes gestionar todas las etapas de desarrollo utilizando el Gradle Wrapper (`gradlew` en Linux/macOS o `gradlew.bat` en Windows) desde el directorio raíz.

### 1. Compilación y Construcción

Para realizar tareas relacionadas con compilar el código y generar binarios:

* **Limpiar el proyecto** (elimina directorios de compilación anteriores):
  ```bash
  # Windows
  gradlew.bat clean
  # Linux/macOS
  ./gradlew clean
  ```

* **Compilar código fuente debug** (verifica que no haya errores de compilación):
  ```bash
  # Windows
  gradlew.bat compileDebugSources
  # Linux/macOS
  ./gradlew compileDebugSources
  ```

* **Construir el APK de desarrollo (Debug)**:
  Genera el APK en `app/build/outputs/apk/debug/app-debug.apk`.
  ```bash
  # Windows
  gradlew.bat assembleDebug
  # Linux/macOS
  ./gradlew assembleDebug
  ```

* **Construir el APK de producción (Release)**:
  Genera el APK optimizado en `app/build/outputs/apk/release/`. Si existe `keystore.properties`, sale firmado como `app-release.apk`; si no, sale sin firmar como `app-release-unsigned.apk`. Para configurar la firma, copia `keystore.properties.example` como `keystore.properties` y pon tus datos. Ni ese archivo ni la clave se suben a git.
  ```bash
  # Windows
  gradlew.bat assembleRelease
  # Linux/macOS
  ./gradlew assembleRelease
  ```

* **Construir el paquete para Google Play (AAB)**:
  Genera `app/build/outputs/bundle/release/app-release.aab`. Los pasos de publicación están en [`docs/PLAY_STORE.md`](docs/PLAY_STORE.md).
  ```bash
  # Windows
  gradlew.bat bundleRelease
  # Linux/macOS
  ./gradlew bundleRelease
  ```

### 2. Ejecución y Despliegue en Dispositivo/Emulador

Asegúrate de tener un emulador abierto o un dispositivo físico conectado mediante ADB:

* **Instalar el APK de depuración**:
  Compila e instala el wallpaper en el dispositivo conectado de forma automática.
  ```bash
  # Windows
  gradlew.bat installDebug
  # Linux/macOS
  ./gradlew installDebug
  ```

* **Desinstalar la aplicación**:
  ```bash
  # Windows
  gradlew.bat uninstallAll
  # Linux/macOS
  ./gradlew uninstallAll
  ```

### 3. Pruebas Unitarias e Integración

Para ejecutar las pruebas del proyecto y garantizar la estabilidad:

* **Ejecutar todas las pruebas unitarias de todos los módulos**:
  ```bash
  # Windows
  gradlew.bat test
  # Linux/macOS
  ./gradlew test
  ```

* **Ejecutar pruebas de un módulo específico**:
  Si solo estás modificando un módulo (por ejemplo, `wallpaper-storm`), puedes ejecutar solo sus pruebas para ahorrar tiempo:
  ```bash
  # Módulo app
  ./gradlew :app:testDebugUnitTest
  
  # Módulo core
  ./gradlew :core:testDebugUnitTest
  
  # Módulo storm
  ./gradlew :wallpaper-storm:testDebugUnitTest
  ```

* **Ejecutar pruebas instrumentadas (AndroidTest)**:
  Ejecuta las pruebas de integración en un emulador o dispositivo conectado (si están configuradas):
  ```bash
  # Windows
  gradlew.bat connectedAndroidTest
  # Linux/macOS
  ./gradlew connectedAndroidTest
  ```

### 4. Calidad de Código y Análisis Estático

* **Ejecutar el Linter de Android (detecta problemas potenciales y bugs)**:
  ```bash
  # Windows
  gradlew.bat lint
  # Linux/macOS
  ./gradlew lint
  ```

---

## Notas sobre Shaders y Recursos Gráficos

* **Shaders (`.vert` / `.frag`)**: están en `wallpaper-storm/src/main/assets/shaders`. **No se precompilan**: se empaquetan como texto dentro de la app y el teléfono los compila al iniciar el fondo, así que un error en un shader no aparece al compilar el proyecto, solo al ejecutar la app.
* **Imágenes de la escena (WebP y JPG)**: las nubes, los rayos y los fondos están en `wallpaper-storm/src/main/assets`. Gradle las empaqueta tal cual, sin optimizarlas, por lo que conviene comprimirlas antes de agregarlas.
* **Recursos de la interfaz (XML)**: los íconos, diseños y textos están en `app/src/main/res` y los procesa **AAPT2** al compilar.
