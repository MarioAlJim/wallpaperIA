# Publicación en Google Play: Storm Live Wallpaper (app de pago)

## 1. Identidad de la app

| Campo | Valor |
|---|---|
| ID de paquete (`applicationId`) | `com.teamwolf.storm` (**permanente**: no se puede cambiar tras la primera subida) |
| Versión | `versionCode 1` / `versionName 1.0.0` (sube `versionCode` en cada actualización) |
| Nombre en el teléfono | ES: *Fondo Animado de Tormenta* · EN: *Storm Live Wallpaper* |
| SDK | minSdk 31 · targetSdk 36 |
| Archivo a subir | `app/build/outputs/bundle/release/app-release.aab` |
| Firma | Clave de subida `keystore/release.jks` (no está en git). Activa **Play App Signing** al crear la app. |

> Guarda una copia de seguridad de `keystore/release.jks` y `keystore.properties` fuera del equipo. Si se pierde la clave de subida hay que pedir un reseteo a Google.

## 2. Precio (app de pago)

- Requiere un **perfil de pagos / cuenta de comerciante** vinculado a Play Console (Configuración → Perfil de pagos).
- Una app de pago **puede pasar a gratuita, pero una gratuita nunca puede volver a ser de pago**. Decide el precio antes de publicar.
- En *Monetización → Precio de la app* fija el precio base; Play convierte a cada moneda local (revísalo para MXN y USD).
- Activa **Protección automática** (Play Console → Release → Integridad de la app) para reducir la piratería del APK; no requiere cambios en el código.
- La app no tiene anuncios ni compras dentro de la app: en el cuestionario marca *No contiene anuncios*.

## 3. Ficha de Play Store

### Español (es-419 / es-ES)

**Título** (≤30): `Fondo Animado de Tormenta`

**Descripción breve** (≤80):
`Tormenta en vivo con lluvia, rayos y nubes en 3D para tu pantalla de inicio.`

**Descripción completa**:

```
Convierte tu pantalla en una tormenta viva. Nubes en capas que se desplazan con profundidad, lluvia que cae desde el cielo o desde las nubes, rayos que iluminan toda la escena y gotas que resbalan sobre el cristal.

⚡ RAYOS Y RELÁMPAGOS
• Rayos con crecimiento animado y destellos que iluminan nubes y fondo
• Toca la pantalla para lanzar un rayo
• 7 colores de rayo, incluido el modo aleatorio
• Frecuencia y duración ajustables

🌧 LLUVIA REALISTA
• Intensidad desde llovizna hasta lluvia torrencial
• 6 colores de lluvia y tres velocidades
• Gotas en la pantalla con refracción

☁ NUBES Y VIENTO
• Nubes en varias capas con efecto de profundidad
• Líneas de viento con dirección e intensidad configurables
• Ciclo de tormenta variable: la intensidad sube y baja sola

🏔 FONDOS
• 13 paisajes: montaña, valle, bosque, pico rocoso, lago, picos y pinos, acantilado, ciudad, mar abierto, faro, dunas, volcán, cumbres nevadas
• Modo solo nubes
• Usa una foto de tu galería como fondo

📱 PENSADO PARA TU TELÉFONO
• Efecto de inclinación (parallax) con el sensor de movimiento
• Vista previa en vivo mientras ajustas
• Perfiles rápidos y tutorial integrado
• Frecuencia de 60 o 30 FPS; con el ahorro de batería baja solo a 30 FPS
• Renderizado por GPU con OpenGL ES 3.0

🔒 PRIVACIDAD TOTAL
Sin anuncios, sin cuentas, sin acceso a internet y sin recopilar datos. Tu foto nunca sale de tu dispositivo.
```

### English (en-US)

**Title** (≤30): `Storm Live Wallpaper`

**Short description** (≤80):
`A living storm with rain, lightning and layered 3D clouds on your home screen.`

**Full description**:

```
Turn your screen into a living storm. Layered clouds drifting with depth, rain falling from the sky or from the clouds, lightning that lights up the whole scene and droplets sliding down the glass.

⚡ LIGHTNING
• Animated bolts with flashes that light up clouds and background
• Tap the screen to strike lightning
• 7 lightning colors, including random
• Adjustable frequency and duration

🌧 REALISTIC RAIN
• From light drizzle to torrential downpour
• 6 rain colors and three speeds
• On-screen droplets with refraction

☁ CLOUDS & WIND
• Multi-layer clouds with a depth effect
• Wind lines with adjustable direction and strength
• Variable storm cycle: intensity rises and falls on its own

🏔 BACKGROUNDS
• 13 landscapes: mountain, valley, forest, rocky peak, lake, peaks & pines, coastal cliff, city, open sea, lighthouse, dunes, volcano, snowy peaks
• Clouds-only mode
• Use a photo from your gallery as the background

📱 BUILT FOR YOUR PHONE
• Tilt parallax using the motion sensor
• Live preview while you tweak settings
• Quick profiles and a built-in tutorial
• 60 or 30 FPS; drops to 30 FPS automatically in battery saver
• GPU rendering with OpenGL ES 3.0

🔒 TOTAL PRIVACY
No ads, no accounts, no internet access and no data collection. Your photo never leaves your device.
```

### Recursos gráficos (pendientes de captura en dispositivo)

| Recurso | Requisito | Estado |
|---|---|---|
| Ícono | 512×512 PNG, 32 bits | `docs/store/play_store_icon_512.png` |
| Gráfico de funciones | 1024×500 PNG/JPG | `docs/store/play_store_feature_1024x500_es.png` (ficha en español) y `..._en.png` (ficha en inglés) |
| Capturas de teléfono | Mín. 2 (recomendado 4–8), 16:9 o 9:16, lado corto ≥ 1080 px para destacarse | Pendiente: pantalla de inicio con tormenta, rayo, modo solo nubes, ajustes |
| Video (opcional) | URL de YouTube | Muy recomendable para un fondo animado |

## 4. Contenido de la app (Play Console → Política → Contenido de la app)

| Sección | Respuesta |
|---|---|
| Política de privacidad | Publicar `privacy-policy.html` en una URL pública (p. ej. GitHub Pages) y pegar la URL |
| Anuncios | No contiene anuncios |
| Acceso a la app | Toda la funcionalidad está disponible sin restricciones |
| Público objetivo | 13+ (no dirigida a niños: evita requisitos de la política de Familias) |
| Clasificación de contenido (IARC) | Categoría *Utilidad / Personalización*; responder "No" a violencia, sexo, lenguaje, drogas, apuestas, interacción entre usuarios, compras digitales y ubicación |
| Seguridad de los datos | **No recopila ni comparte datos**. No hay cifrado en tránsito porque no hay transmisión. No hay solicitud de eliminación de cuenta porque no hay cuentas |
| App gubernamental / financiera / salud | No |
| Categoría | Personalización |

## 5. Pasos de publicación

1. Generar el bundle: `.\gradlew.bat bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.
2. Play Console → *Crear app* → nombre, idioma predeterminado (español), **App**, **De pago**.
3. Completar *Contenido de la app* (sección 4) y la ficha (sección 3).
4. *Pruebas → Prueba interna*: subir el `.aab`, agregar testers y probar en al menos un teléfono de 60 Hz y otro de 90/120 Hz.
5. Cuentas personales nuevas: Google exige una **prueba cerrada con 12 testers durante 14 días** antes de poder publicar en producción.
6. *Producción → Crear versión*: subir el mismo `.aab` (o uno con `versionCode` mayor), notas de la versión y enviar a revisión.

## 6. Checklist técnico verificado

- [x] `targetSdk 36` (cumple el requisito vigente de Play)
- [x] R8 + reducción de recursos en release; archivo de mapeo incluido en el `.aab`
- [x] Firmado con la clave de subida
- [x] Sin permisos peligrosos; sin `INTERNET`
- [x] Sin librerías nativas (no aplica el requisito de páginas de 16 KB)
- [x] Ícono adaptable con capa monocroma (íconos temáticos de Android 13+)
- [x] Nombre localizado ES/EN
- [x] Salidas de release excluidas de git

## 7. Regenerar los gráficos

El ícono y los banners se dibujan con PowerShell (System.Drawing) usando la misma geometría que `res/drawable/ic_launcher_*.xml`:

```powershell
.\tools\store\render_icon.ps1 -Out docs\store\play_store_icon_512.png -Size 512
.\tools\store\render_banner.ps1 -Out docs\store\play_store_feature_1024x500_es.png -Title 'Fondo Animado de Tormenta' -Tagline 'Lluvia, rayos y nubes en vivo' -Background wallpaper-storm\src\main\assets\background\background.jpg -IconPng docs\store\play_store_icon_512.png
.\tools\store\render_banner.ps1 -Out docs\store\play_store_feature_1024x500_en.png -Title 'Storm Live Wallpaper' -Tagline 'Live rain, lightning and clouds' -Background wallpaper-storm\src\main\assets\background\background.jpg -IconPng docs\store\play_store_icon_512.png
```

Si cambias el ícono vectorial, actualiza también las coordenadas en `render_icon.ps1`.
