# Configurar el inicio de sesión con Google y Drive

StudioPaint usa el diálogo de autorización de Google (Google Play services) con el permiso
`drive.file`: la app **solo ve los archivos que ella misma crea**, en una carpeta `StudioPaint`
de tu Drive. No recibe tu contraseña y no guarda tokens; la sesión (usuario, fecha, dispositivo)
se guarda en una base SQLite local (`accounts.db`).

Para que el botón **Iniciar sesión con Google** funcione, Google exige registrar la app una vez
(es gratis y no necesita código):

1. Entra a <https://console.cloud.google.com/> y crea un proyecto (p. ej. `StudioPaint`).
2. **APIs y servicios → Biblioteca →** busca **Google Drive API** y pulsa **Habilitar**.
3. **APIs y servicios → Pantalla de consentimiento de OAuth:**
   - Tipo de usuario: **Externo**.
   - Nombre de la app: `StudioPaint`; correo de asistencia: el tuyo.
   - Permisos (scopes): añade `.../auth/drive.file` (es el único que usa la app).
   - Mientras esté en modo **Pruebas**, añade tu cuenta de Google en **Usuarios de prueba**.
4. **APIs y servicios → Credenciales → Crear credenciales → ID de cliente de OAuth:**
   - Tipo de aplicación: **Android**.
   - Nombre del paquete: `app.studiopaint`
   - Huella digital SHA-1: la de la clave fija de depuración, que queda en
     [`keystore/FINGERPRINTS.txt`](../keystore/FINGERPRINTS.txt) (la genera la CI una sola vez).
5. Espera unos minutos, instala el APK de la versión 0.4.0 o posterior y pulsa **Iniciar sesión con Google**.

Notas:

- Las compilaciones anteriores a 0.4.0 estaban firmadas con una clave distinta en cada build. Android
  no deja actualizar encima: hay que **desinstalar** la versión vieja (se pierden los dibujos locales
  de esa instalación; expórtalos antes a PNG/JPG).
- La clave fija es **pública a propósito** y solo firma compilaciones de prueba. La publicación
  definitiva usará una clave privada guardada como secreto de GitHub y un nuevo SHA-1 en el paso 4.
- Si el botón muestra «El inicio de sesión de Google no está configurado», falta alguno de los pasos
  anteriores (casi siempre el SHA-1 o el usuario de prueba).
- Reglas de sincronización: gana la versión más reciente; si se editó en los dos lados, la copia local
  que se sustituye se guarda en `projects/backups`. Borrar un dibujo en la tablet **no** lo borra de Drive.
