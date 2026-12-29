<p align="center"><img src="docs/logo.svg" width="120" alt="Logo de StudioPaint"></p>

# StudioPaint

App de dibujo y pintura de código abierto para tablets Android con lápiz activo (probada en una tablet Lenovo con Android 16). Licencia **GPL-3.0-or-later**.

*English: open-source drawing app for Android tablets with an active pen.*

Se inspira en los conceptos de los programas de ilustración profesionales (capas, pinceles configurables, estabilización) con dos experiencias: **Studio** (adultos) y **Creative** (infantil, interfaz simple con control parental). No usa código, marca ni recursos de ningún otro producto.

## Estado

Versión **0.25.0**, probada en una tablet Lenovo TB336FU (Android 16). Camino a la v1.0: documentación, metadatos de F-Droid y revisión de accesibilidad y de normas infantiles (ver [`docs/ITERACIONES.md`](docs/ITERACIONES.md)). La CI compila y pasa las pruebas en cada cambio.

Qué hace hoy (guía completa en [`docs/MANUAL.md`](docs/MANUAL.md)):

- **Dibujo:** lápiz con presión, rechazo de palma, estabilización, pinceles (lápiz, tinta, pluma G, marcador, aerógrafo, acuarela), curva de presión, capas con fusión, bloqueo alfa y recorte, lienzos de hasta 4096 × 4096 por teselas.
- **Guías:** regla, simetría, perspectiva, elipse, isométrica, cuadrícula.
- **Selección y relleno:** rectángulo, elipse, lazo y varita; mover, escalar, rotar; degradados, tramas, rueda cromática con teoría del color, cuentagotas.
- **Manga y diseño:** páginas B5/A4/A5, viñetas, tonos, líneas de enfoque y velocidad, texto y globos, pluma Bézier, autoformas, plantillas de estilo.
- **3D:** maniquí articulado, relieve, sólidos de referencia, exportación OBJ y glTF.
- **Galería** con miniaturas, guardado automático, exportar PNG/JPG y compartir.
- **Modo Creative** con compuerta para adultos; **10 idiomas**.
- Inicio de sesión opcional con Google (solo identidad; nada sale de la tablet). Ver [`docs/PRIVACIDAD.md`](docs/PRIVACIDAD.md).

Documentación: [manual](docs/MANUAL.md) · [privacidad](docs/PRIVACIDAD.md) · [plan de base de datos y cuentas](docs/BACKEND-PLAN.md) · [F-Droid y Google Play](docs/FDROID.md) · [accesibilidad y niños](docs/ACCESIBILIDAD-Y-NINOS.md) · [firma de release](docs/FIRMA-RELEASE.md).

## Instalar (usuario)

1. Abre la página de [Releases](https://github.com/DavidR84Dev/StudioPaint/releases) y descarga `app-play-universal-release.apk` (con inicio de sesión de Google) o `app-foss-universal-release.apk` (sin Google y sin permiso de red). También hay uno por CPU (la mayoría de tablets son `arm64-v8a`).
2. Cópialo a la tablet (cable, Drive o correo) y ábrelo desde el gestor de archivos.
3. Android pedirá permiso para *instalar apps desconocidas* para esa aplicación. Actívalo.
4. Abre StudioPaint, elige **Studio** o **Creative** y dibuja.

Las versiones publicadas están firmadas con la clave de release del proyecto (ver [`docs/FIRMA-RELEASE.md`](docs/FIRMA-RELEASE.md)) y marcadas como *pre-release*. Si tienes una versión antigua firmada con otra clave (anterior a la 0.9.1), desinstálala antes. Requiere Android 10 (API 29) o superior.

## Compilar (desarrollador)

Requisitos: JDK 17 y Android SDK (plataforma 34). Con Android Studio basta con abrir la carpeta.

```
gradle wrapper                         # una sola vez, genera ./gradlew
./gradlew :app:testPlayDebugUnitTest   # pruebas unitarias
./gradlew :app:assemblePlayDebug       # con Google: app/build/outputs/apk/play/debug/
./gradlew :app:assembleFossDebug       # sin Google ni red: app/build/outputs/apk/foss/debug/
```

Sin instalar nada: sube tus cambios a GitHub y [`build.yml`](.github/workflows/build.yml) compila y prueba. Para publicar: `git tag v0.9.3 && git push origin v0.9.3` y [`release.yml`](.github/workflows/release.yml) crea el Release. Si el repositorio tiene los secretos `RELEASE_KEYSTORE_BASE64` y `RELEASE_KEYSTORE_PASSWORD`, los APK salen firmados con la clave de release; si no, de depuración.

## Estructura del repositorio

```
app/src/main/kotlin/app/studiopaint/
  MainActivity.kt        selector de modo y pantalla de dibujo (Compose)
  Gallery.kt, Gate.kt    galería de dibujos y compuerta para adultos
  AccountUi.kt, LocaleHelper.kt   ajustes, cuenta e idiomas
  account/               sesión local (SQLite) e inicio de sesión con Google
  input/                 PalmFilter, Stabilizer, Pressure, LatencyStats (lógica pura, con pruebas)
  canvas/                CanvasView (MotionEvent), DrawingState y TileGrid (capas por bloques)
  project/               ProjectStore: guardado por bloques en un ZIP por dibujo
  ui/theme/              colores, medidas y tema
app/src/main/res/        textos en 10 idiomas, icono adaptativo
app/src/test/            pruebas unitarias (lápiz, bloques, textos, latencia)
docs/                    plan, checklist de tablet, firma, inicio de sesión, logo
keystore/                clave de depuración pública a propósito (no es la de release)
.github/workflows/       build.yml (CI), release.yml (APK en Releases)
```

## Documentación

- [Plan de iteraciones y criterios de aceptación](docs/ITERACIONES.md)
- [Checklist de validación en tablet](docs/CHECKLIST-TABLET.md)
- [Firma de las versiones](docs/FIRMA-RELEASE.md) · [Inicio de sesión con Google](docs/GOOGLE-SIGNIN-SETUP.md)
- [Cómo contribuir](CONTRIBUTING.md)

## Licencia

GPL-3.0-or-later, ver [LICENSE](LICENSE). Los recursos incluidos (logo, íconos, plantillas) deben ser originales o de licencia compatible.
