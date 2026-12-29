# Publicación en F-Droid y Google Play

## Metadatos
Están en `fastlane/metadata/android/` (formato que F-Droid y Google Play leen): título, descripciones corta y larga y registro de cambios, en inglés (`en-US`) y español (`es-ES`). Las capturas van en `images/phoneScreenshots/` o `images/tenInchScreenshots/` y **aún faltan**: hay que tomarlas en la tablet (la carpeta `cap_pantalla/` está vacía).

El registro de cambios de cada versión se llama `changelogs/<versionCode>.txt` (máx. 500 caracteres).

## Bloqueo conocido: el inicio de sesión con Google
F-Droid solo acepta software libre. `com.google.android.gms:play-services-auth` es una dependencia no libre, así que **el código actual no pasaría la revisión** (o se marcaría con la antifunción *NonFreeDep*).

**Resuelto en la v0.26.0** con dos variantes de compilación:
- `play`: con Google (`play-services-auth`) y permiso `INTERNET`. Código en `app/src/play/`.
- `foss`: sin código de Google y **sin permiso de red**; la sesión es local. Código en `app/src/foss/`.

F-Droid debe compilar `foss` (`gradle assembleFossRelease`). Google Play y los Releases de GitHub publican ambas (`app-play-*` y `app-foss-*`).

## Firma
Los APK de GitHub van firmados con la clave del proyecto. F-Droid firma con su propia clave salvo que se configuren *reproducible builds*, así que quien cambie de origen (GitHub ↔ F-Droid) tendrá que desinstalar y reinstalar. Documentarlo en el README.

## Pasos para F-Droid
1. ~~Resolver el bloqueo anterior (variante `foss`).~~ Hecho en 0.26.0; falta verificar que `gradle assembleFossRelease` no arrastra ninguna dependencia no libre.
2. Añadir capturas y comprobar que `fastlane/metadata` se lee sin errores.
3. Abrir una solicitud en el repositorio `fdroiddata` con el archivo de receta (`metadata/app.studiopaint.yml`) apuntando a una etiqueta de versión.
4. Corregir lo que pida el equipo de revisión.

## Pasos para Google Play
1. Cuenta de desarrollador de Google Play (pago único).
2. Formato **AAB** (hoy se generan APK): añadir una tarea `bundleRelease` al flujo de release.
3. Política de privacidad pública (`docs/PRIVACIDAD.md` publicada en una URL), formulario de seguridad de datos, clasificación de contenido y declaración de público objetivo.
4. Si se declara público infantil: política *Familias* (ver [`ACCESIBILIDAD-Y-NINOS.md`](ACCESIBILIDAD-Y-NINOS.md)).
5. Prueba cerrada con testers antes de producción.
