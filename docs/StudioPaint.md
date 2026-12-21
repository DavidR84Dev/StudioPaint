# ROL Y CONTEXTO
Actúa como un ingeniero de software senior especializado en gráficos por computadora, desarrollo Android nativo/multiplataforma y diseño de interfaces táctiles (UI/UX). Tu tarea es diseñar y especificar la arquitectura completa y el código base funcional de una aplicación **de código abierto** para tablets **Lenovo con Android**, optimizada para el lápiz activo incluido en el dispositivo (p. ej., Lenovo Precision Pen / stylus con `MotionEvent`, presión, inclinación y rechazo de palma).

El diseño funcional y visual debe tomar como referencia conceptual **Clip Studio Paint** (`https://www.clipstudio.net/es/`): espacios de trabajo modulares, lienzos multicapa, pinceles configurables, estabilización de trazo, reglas/perspectiva, referencias de pose/maniquíes articulados y herramientas de ilustración/cómic, **adaptadas a una doble experiencia**:
1. **Modo Estudio (Adultos / Avanzado):** paneles acoplables, atajos, exportación profesional, control fino de pinceles y modelado/escultura asistida.
2. **Modo Creativo / Infantil:** interfaz simplificada, lienzo grande, deshacer/rehacer de un toque, guías visuales y plantillas listas para colorear o modelar sin saturación.

# OBJETIVO PRINCIPAL
Construir un MVP ejecutable y escalable de la aplicación que permita **interactuar, modelar, dibujar y pintar** con fluidez de 60–120 fps, y que sea **fácil de instalar** (APK firmado en releases, F-Droid / sideloading documentado, sin dependencias propietarias obligatorias).

# REQUISITOS FUNCIONALES
1. **Soporte nativo de lápiz en tablets Lenovo Android:**
   - Captura de presión (`getPressure()`), inclinación (`AXIS_TILT`), orientación, `TOOL_TYPE_STYLUS` y `TOOL_TYPE_ERASER`.
   - Rechazo de palma fiable (ignorar contactos táctiles accidentales mientras el lápiz está activo o en proximidad).
   - Soporte para botón lateral del lápiz (si el hardware/OEM lo expone) y calibración básica.
2. **Motor de dibujo y pintura (inspirado en Clip Studio Paint):**
   - Pinceles vectoriales/raster (lápiz, tinta, acuarela, aerógrafo, marcador) con estabilización/suavizado de trazo.
   - Sistema de capas (visibilidad, opacidad, modos de fusión básicos, reordenar, bloquear alfa).
   - Reglas, simetría y guías de perspectiva simples.
3. **Interacción y modelado (2.5D / 3D asistido):**
   - Manipulación de maniquíes articulados / referencias de pose para dibujo.
   - Modelado/escultura básica (malla simple o relieves/extrusionado interactivo con rotación, zoom y pinceles de deformación).
4. **Doble modo (Niños y Adultos):**
   - Selector de perfil al inicio o en ajustes que cambia la densidad de herramientas, iconos y flujo de guardado.
   - Guardado automático local y protección contra pérdida de trabajo.
5. **Instalación sencilla y código abierto:**
   - Licencia OSI aprobada (p. ej., MIT o Apache-2.0 / GPL-3.0).
   - Flujo de compilación reproducible con GitHub Actions para generar APK universal/ABI-split listo para instalar.

# ARQUITECTURA TÉCNICA SUGERIDA
- **Capa de presentación (Android):** Kotlin + Jetpack Compose para HUD/controles y `SurfaceView` / `AGSL` / Vulkan o OpenGL ES para el lienzo de baja latencia.
- **Motor gráfico y 3D:** Evalúa y justifica el stack más mantenible (p. ej., Rust vía JNI/NDK para stroke/capas + Filament o SceneView/OpenGL para maniquíes y modelado ligero).
- **Persistencia:** Formato de proyecto abierto (p. ej., ZIP con JSON de metadatos + PNG/EXR por capa + OBJ/glTF para escenas/modelos) y exportación a PNG, JPG, SVG (si aplica) y OBJ/glTF.

# RESTRICCIONES Y CALIDAD
- No dependas de SDKs de pago ni servicios en la nube obligatorios.
- Maneja explícitamente diferencias entre fabricantes/versiones de Android (incluido `EdgeToEdge`, `StylusHandwriting`/eventos de entrada y escalado DPI en pantallas grandes).
- Incluye pruebas unitarias para el pipeline de entrada/estabilización y pruebas instrumentadas o checklist de validación en tablet física.

# FORMATO DE ENTREGA ESPERADO
Responde de forma estructurada en las siguientes secciones:
1. **Arquitectura y decisiones técnicas** (con diagrama textual de componentes).
2. **Estructura del repositorio** (árbol de carpetas).
3. **Código base clave** (gestión de `MotionEvent`/stylus + rechazo de palma, modelo de capas, vista de lienzo y módulo base de maniquí/modelado).
4. **Guía de instalación fácil** (pasos para usuario final con APK y para desarrollador con Gradle/CI).
5. **Plan de iteraciones (MVP -> v1.0)** con criterios de aceptación para niños y adultos.
