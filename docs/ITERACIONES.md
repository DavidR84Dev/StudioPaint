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

## M3: manga, atuendos y objetos (CERRADO en la versión 0.25.0)
Revisión hecha en diciembre de 2026 al ampliar el alcance: la app sirve para diseñar atuendos, diseñar objetos, dibujar manga y hacer diseño libre. No hace falta un motor 3D ni OpenGL: el motor 2D por teselas basta. Lo que falta son cinco piezas, en este orden de valor:
1. **Selección y transformación**: rectángulo, lazo y varita; mover, escalar, rotar, voltear, copiar, cortar a capa nueva. Lo necesitan los tres usos.
2. **Máscaras de recorte y relleno con degradado o patrón**: la capa de tela se recorta al contorno de la prenda; tramas y degradados como relleno.
3. **Manga**: herramienta de viñetas con medianil, tramas (punteado y líneas) por tono, líneas de velocidad y de enfoque, pincel G-pen con afinado, formatos de página B5/A4 a 600 ppp.
4. **Texto y globos**: motor de texto, globos de diálogo y de pensamiento con cola, y onomatopeyas.
5. **Trazados editables (pluma Bézier)** y guías de elipse, círculo y cuadrícula isométrica, para objetos y líneas limpias; primitivas 3D de referencia (cubo, cilindro, esfera) reutilizando `model3d`.
- Adultos: un atuendo plano con dos telas recortadas por prenda; una página de manga con tres viñetas, tonos y un globo con texto; un objeto en perspectiva con elipses guiadas.
- Niños: viñetas y globos con plantillas, sin menús técnicos.

## v1.0: lanzamiento
Documentación completa, metadatos para F-Droid, APK firmado con clave propia, política de privacidad (la única conexión es el inicio de sesión opcional con Google; el modo Creative no la usa), revisión de accesibilidad y de normas aplicables a apps infantiles.
- Adultos: flujo completo de dibujar, exportar y volver a abrir sin pérdida de datos; los proyectos de versiones anteriores se abren.
- Niños: sin red, sin anuncios, sin enlaces externos accesibles; compuerta para adultos en ajustes y salida.
- Quedan fuera de alcance: animación y nube. (Manga, atuendos y objetos pasan a M3, antes de v1.0.)

**M3, cierre (diciembre de 2026):** las cinco piezas están hechas (v0.21 a v0.25) y se probaron en la tablet sin fallos: selección y transformación, recorte/degradados/tramas/varita, manga, texto y globos, pluma Bézier con guías de elipse e isométrica y sólidos 3D de referencia. Latencia del lápiz: mediana 7 ms, p95 8 ms.

## Estado de la v1.0 (en curso)
Hecho en documentación: [manual](MANUAL.md), [política de privacidad](PRIVACIDAD.md), [metadatos F-Droid/Play](FDROID.md) (`fastlane/metadata`), [revisión de accesibilidad y niños](ACCESIBILIDAD-Y-NINOS.md) y el [plan de base de datos y cuentas](BACKEND-PLAN.md) (posterior a la v1.0).
Pendiente antes de etiquetar 1.0.0:
- Decidir la variante `foss` sin Google Play Services (bloquea F-Droid y facilita "Familias").
- Capturas de pantalla para las fichas.
- Lista de comprobación de accesibilidad en la tablet y endurecer la compuerta para adultos.
- Salida en AAB para Google Play y publicar la política de privacidad en una URL.
