# Plan de iteraciones (MVP a v1.0)

Estado de cada hito: ver las versiones publicadas en [Releases](https://github.com/DavidR84Dev/StudioPaint/releases).
"Adultos" = modo Estudio. "Niños" = modo Creativo.

## M0: corte vertical (versión 0.1.0, hecho salvo validación en tablet)
Dibujar con presión, borradora, rechazo de palma, suavizado, deshacer, guardar PNG, selector de modo.
- Aceptación general: la CI compila y las pruebas pasan; el checklist de tablet secciones 1 a 3 se completa en una tablet real.
- Adultos: un trazo con el lápiz sigue la punta sin saltos; apoyar la palma no deja marcas.
- Niños: se elige "Creative", se dibuja con botones de 64 dp o más y se deshace con un toque.

## M1: MVP usable (0.2 a 0.9): CERRADO en la versión 0.9.5
Capas (añadir, borrar, ordenar, visibilidad, opacidad), zoom/desplazar/rotar, pinceles lápiz, tinta y marcador con tamaño, opacidad y espaciado, panel de color, galería de proyectos, formato de proyecto ZIP, guardado automático y recuperación tras cierre inesperado, exportar PNG y JPG, rechazo de palma con historial de trazos, escalado DPI y pantalla completa, APK firmado en Releases.
- Adultos: 10 capas en un lienzo de 4096 x 4096 sin cierres; paneles visibles junto al lienzo sin taparlo; cerrar la app a la fuerza y recuperar el trabajo al abrir; latencia de trazo medida y registrada.
- Niños: abrir, dibujar, deshacer con un solo toque y guardar sin entrar a menús; ningún botón peligroso (borrar proyecto, ajustes) sin compuerta para adultos.
- Calidad: pruebas unitarias de entrada y suavizado en verde; checklist de tablet completo.
- **Cierre (diciembre de 2026):** probado en una Lenovo TB336FU (Android 16): trazos, capas, galería, renombrar, exportar a `Pictures/StudioPaint`, modo Creative con compuerta, cambio de modo, deshacer/rehacer/limpiar, inicio de sesión con Google y APK firmado con clave propia. Pendiente de registrar: la cifra de latencia (el diagnóstico está en Ajustes) y una prueba formal de 10 capas a 4096 x 4096. Se retiró la sincronización con Google Drive: el inicio de sesión es solo de identidad y los dibujos nunca salen de la tablet.

## M2: herramientas completas (0.6 a 0.9)
Aerógrafo y acuarela, editor de curva de presión, modos de fusión, bloqueo alfa, reglas, simetría y perspectiva, calibración del lápiz, predicción de movimiento y renderizado de baja latencia, plantillas para colorear, maniquí articulado, relieve/modelado básico y exportación OBJ/glTF.
- Adultos: el trazo con regla o simetría coincide con la guía; un maniquí se posa, se rota y se exporta; exportación glTF abre en un visor externo.
- Niños: una plantilla para colorear se abre y se colorea sin salir de la zona del dibujo; el maniquí aparece con poses preestablecidas, sin menús técnicos.
- Rendimiento: 60 fps sostenidos al dibujar en la Lenovo objetivo; las herramientas 3D se ocultan con un aviso si la GPU no las soporta.

## v1.0: lanzamiento
Documentación completa, metadatos para F-Droid, APK firmado con clave propia, política de privacidad (la única conexión es el inicio de sesión opcional con Google; el modo Creative no la usa), revisión de accesibilidad y de normas aplicables a apps infantiles.
- Adultos: flujo completo de dibujar, exportar y volver a abrir sin pérdida de datos; los proyectos de versiones anteriores se abren.
- Niños: sin red, sin anuncios, sin enlaces externos accesibles; compuerta para adultos en ajustes y salida.
- Quedan fuera de alcance: manga (paneles, tramas, globos), animación y nube.
