# Configurar el inicio de sesión con Google

StudioPaint usa el selector de cuentas de Google (Google Play services) solo para saber **quién eres**:
pide nombre y correo. No recibe tu contraseña, no guarda tokens y **no accede a Drive ni a otros
servicios de Google**. La sesión (usuario, fecha, dispositivo) se guarda en una base SQLite local
(`accounts.db`). Los dibujos siempre quedan en la tablet.

Para que el botón **Iniciar sesión con Google** funcione, Google exige registrar la app una vez
(es gratis y no necesita código):

1. Entra a <https://console.cloud.google.com/> y crea un proyecto (p. ej. `StudioPaint`).
2. **APIs y servicios → Pantalla de consentimiento de OAuth:**
   - Tipo de usuario: **Externo**.
   - Nombre de la app: `StudioPaint`; correo de asistencia: el tuyo.
   - No hace falta añadir permisos extra (email y perfil son básicos).
   - Mientras esté en modo **Pruebas**, añade tu cuenta de Google en **Usuarios de prueba**.
3. **APIs y servicios → Credenciales → Crear credenciales → ID de cliente de OAuth:**
   - Tipo de aplicación: **Android**.
   - Nombre del paquete: `app.studiopaint`
   - Huella digital SHA-1: la de la clave fija de depuración, en
     [`keystore/FINGERPRINTS.txt`](../keystore/FINGERPRINTS.txt).
4. Espera unos minutos (puede tardar hasta 30) e inicia sesión desde la app.

Notas:

- No hay que copiar ningún ID dentro de la app: Google reconoce la app por paquete + SHA-1.
- Las compilaciones anteriores a 0.4.0 usaban otra clave de firma: hay que desinstalarlas antes.
- La clave fija es **pública a propósito** y solo firma compilaciones de prueba. La publicación
  definitiva usará una clave privada (secreto de GitHub) y un nuevo SHA-1 en el paso 3.
- Si la app muestra «El inicio de sesión de Google no está configurado [10]», falta o no coincide
  alguno de los pasos (casi siempre el SHA-1, el paquete o el usuario de prueba).
- También se puede usar la app **sin cuenta**.

## APK firmado de release

Las versiones firmadas con la clave de release (ver `docs/FIRMA-RELEASE.md`) tienen otro SHA-1:
crea un **segundo** cliente OAuth tipo Android con el mismo paquete `app.studiopaint` y el SHA-1
`78:BE:D5:5D:0C:34:54:C1:A7:03:1B:FE:35:B4:3C:C0:F4:B2:6E:37`. Puedes dejar el de depuración.
