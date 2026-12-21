<p align="center"><img src="docs/logo.svg" width="120" alt="Logo de StudioPaint"></p>

# StudioPaint

App de dibujo y pintura de código abierto para tablets Android con lápiz activo (probada como objetivo en tablets Lenovo). Licencia **GPL-3.0-or-later**.

*English: open-source drawing app for Android tablets with an active pen.*

Se inspira en los conceptos de los programas de ilustración profesionales (capas, pinceles configurables, estabilización, reglas, maniquíes) con dos experiencias: **Estudio** (adultos) y **Creativo** (infantil, interfaz simple). No usa código, marca ni recursos de ningún otro producto.

## Estado

Versión **0.1.0 (M0)**: primer corte funcional. La CI compila y las 14 pruebas unitarias pasan. **Todavía no se ha probado en una tablet real.** Lo que hay y lo que falta está en [`docs/ITERACIONES.md`](docs/ITERACIONES.md).

Hoy hace: dibujar con presión, borradora (extremo del lápiz o botón), rechazo de palma, suavizado de trazo, deshacer/rehacer, 8 colores, modo Estudio y Creativo, guardar PNG.

## Instalar (usuario)

1. Abre la página de [Releases](https://github.com/DavidR84Dev/StudioPaint/releases) y descarga `app-universal-debug.apk`.
2. Cópialo a la tablet (cable, Drive o correo) y ábrelo desde el gestor de archivos.
3. Android pedirá permiso para *instalar apps desconocidas* para esa aplicación. Actívalo.
4. Abre StudioPaint, elige **Studio** o **Creative** y dibuja.

Los APK actuales son de depuración (firmados con una clave temporal): sirven para probar, no para una tienda. Requiere Android 10 (API 29) o superior. Los PNG se guardan en `Android/data/app.studiopaint/files/exports/`.

## Compilar (desarrollador)

Requisitos: JDK 17 y Android SDK (plataforma 34). Con Android Studio basta con abrir la carpeta.

```
gradle wrapper                         # una sola vez, genera ./gradlew
./gradlew :app:testDebugUnitTest       # pruebas unitarias
./gradlew :app:assembleDebug           # APK en app/build/outputs/apk/debug/
```

Sin instalar nada: sube tus cambios a GitHub y [`build.yml`](.github/workflows/build.yml) compila y prueba. Para publicar un APK: `git tag v0.2.0 && git push origin v0.2.0` y [`release.yml`](.github/workflows/release.yml) crea el Release.

## Estructura del repositorio

```
app/src/main/kotlin/app/studiopaint/
  MainActivity.kt        selector de modo y pantalla de dibujo (Compose)
  input/                 PalmFilter, Stabilizer, Pressure (lógica pura, con pruebas)
  canvas/                CanvasView (MotionEvent) y DrawingState (trazos, deshacer)
  ui/theme/              colores, medidas y tema (de replica/design)
app/src/main/res/        icono adaptativo (logo)
app/src/test/            pruebas unitarias del lápiz y el suavizado
docs/                    ITERACIONES.md, CHECKLIST-TABLET.md, logo.svg, especificación original
replica/                 mapa de análisis, arquitectura, esquema SQL, diseño, bitácora
.github/workflows/       build.yml (CI), release.yml (APK en Releases)
```

## Documentación

- [Especificación original](docs/StudioPaint.md)
- [Arquitectura y decisiones](replica/architecture.md) · [Esquema](replica/schema.sql)
- [Plan de iteraciones y criterios de aceptación](docs/ITERACIONES.md)
- [Checklist de validación en tablet](docs/CHECKLIST-TABLET.md)
- [Diseño y componentes](replica/design/components.md) · [Bitácora de construcción](replica/build-log.md)
- [Cómo contribuir](CONTRIBUTING.md)

## Licencia

GPL-3.0-or-later, ver [LICENSE](LICENSE). Los recursos incluidos (logo, íconos, plantillas) deben ser originales o de licencia compatible.
