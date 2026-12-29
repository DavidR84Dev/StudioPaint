# Revisión de accesibilidad y de normas para apps infantiles

Revisión hecha sobre el código de la v0.25.0 (diciembre de 2026). Distingue lo que **se comprobó en el código** de lo que **hay que verificar en la tablet**. No es una certificación.

## A. Modo Creative (niños)

| Requisito | Estado | Evidencia |
| --- | --- | --- |
| Sin anuncios ni analíticas | Cumple | No hay bibliotecas de anuncios ni de analítica en `build.gradle.kts` |
| Sin enlaces externos | Cumple | No hay `ACTION_VIEW` ni URL en el código de la app |
| Ajustes (cuenta, idioma, diagnóstico) tras la compuerta | Cumple | `Gallery.kt`: `guard { showSettings = true }` |
| Cambio de modo, borrar todo y compartir tras la compuerta | Cumple | `MainActivity.kt`: `gateMode`, `gateClear`, `showShareGate` |
| Borrar un proyecto desde la galería | Cumple | `guard()` en `Gallery.kt` |
| Funciones técnicas ocultas (maniquí avanzado, texto, manga, pluma, guías) | Cumple | Las secciones se declaran con `if (!kids)` |
| Compuerta no trivial | Parcial | Es una suma de dos dígitos entre 6 y 9; un niño lector puede resolverla. Mejora posible: operación mayor o mantener pulsado |
| Sin red | Parcial | El permiso `INTERNET` existe en toda la app (lo pide el inicio de sesión de Google). El modo Creative no abre conexiones, pero el permiso sigue declarado |
| Dependencia de Google Play Services | Resuelto en 0.26.0 | La variante `foss` no incluye Google ni el permiso `INTERNET` (ver [`FDROID.md`](FDROID.md)) |

Si se publica en Google Play con público infantil: declarar el público objetivo, política de privacidad pública, no usar SDK no certificados, y que la parte con cuenta (adultos) esté claramente separada. La decisión sobre cuentas está en [`BACKEND-PLAN.md`](BACKEND-PLAN.md): los niños no tienen cuenta.

## B. Accesibilidad

### Comprobado en el código
- Los botones de las secciones del panel (`ToolTile`) llevan etiqueta de texto accesible (`PanelUi.kt`).
- Los colores (paletas, rueda, recientes) exponen su código hexadecimal como descripción.
- El lienzo expone una descripción para lectores de pantalla.
- Los botones flotantes de mostrar y ocultar paneles tienen descripción y 44 dp.
- Tamaño mínimo de destino: viene de `SpDims.minTarget` (más grande en Creative).
- Idiomas con escritura de derecha a izquierda: `supportsRtl="true"` y árabe incluido.

### Límites conocidos
- Dibujar con lápiz o dedo no es utilizable con TalkBack ni con teclado: es inherente a una app de dibujo. Se puede dar accesibilidad al resto de la interfaz (menús, galería, ajustes), no al trazo.
- Varios iconos solo aparecen dentro de botones con texto; los iconos sueltos del panel (p. ej. casillas de guías) dependen del texto vecino.
- Los controles deslizantes de Material tienen accesibilidad básica, pero sus etiquetas están en un `Text` aparte, no asociadas al control.

### Por verificar en la tablet (lista de comprobación)
1. TalkBack: recorrer galería → crear dibujo → panel → exportar y comprobar que todo se lee con sentido.
2. Tamaño de fuente del sistema al máximo: el panel lateral y los diálogos (texto, sólidos, color) no recortan botones.
3. Contraste de los textos secundarios (`textMuted`) sobre el fondo del panel: debe ser al menos 4.5:1 (hay herramienta `contrast.py` en las habilidades `replica`; el tema de StudioPaint no se ha pasado por ella).
4. Modo oscuro / colores forzados.
5. Orientación vertical y horizontal; ventana dividida.
6. Teclado externo: tabulación entre botones del panel.

## C. Acciones recomendadas antes de v1.0
1. ~~Decidir la variante `foss` sin Google~~ Hecho (0.26.0).
2. Endurecer la compuerta para adultos.
3. Ejecutar la lista B en la tablet y corregir lo que falle.
4. ~~Quitar el permiso `INTERNET` de la variante `foss`~~ Hecho (0.26.0).
