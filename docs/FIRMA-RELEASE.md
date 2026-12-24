# Firma de las versiones (APK)

Desde que existen los secretos `RELEASE_KEYSTORE_BASE64` y `RELEASE_KEYSTORE_PASSWORD` en GitHub
(Settings → Secrets and variables → Actions), cada tag `v*` publica APK **firmados con la clave
privada de StudioPaint** (`app-*-release.apk`). Sin esos secretos publica APK de depuración.

- La clave privada **no está en el repo**. La copia que importa está en la carpeta local
  `StudioPaint-clave-privada` (fuera del repo) y debe respaldarse: si se pierde, no se podrán
  publicar actualizaciones que se instalen encima de las anteriores.
- Huella pública del certificado de release:
  - SHA-1: `78:BE:D5:5D:0C:34:54:C1:A7:03:1B:FE:35:B4:3C:C0:F4:B2:6E:37`
  - SHA-256: `78:26:61:0B:33:34:CE:E2:86:B9:36:F6:0C:C5:E4:D6:87:9F:8A:C5:BA:D2:7C:6C:AF:8F:94:BB:6F:B1:FA:2E`
- Android no instala una versión firmada con otra clave encima de otra: al pasar de depuración a
  release hay que **desinstalar** la versión anterior (exporta antes tus dibujos a PNG/JPG).
- El inicio de sesión de Google necesita un segundo cliente OAuth tipo Android con el SHA-1 de
  release (mismo paquete `app.studiopaint`). Ver `docs/GOOGLE-SIGNIN-SETUP.md`.
