# Checklist de validación en tablet física

Dispositivo: ______ (modelo) · Android: ____ · Lápiz: ______ · Versión de la app: ____ · Fecha: ____
Marca: OK / FALLA / N/A y anota lo observado. Reporta las fallas como issue con el modelo.

## 1. Instalación y arranque
- [ ] El APK se instala y la app abre sin cierres
- [ ] Aparece el selector Studio / Creative; ambos abren el lienzo
- [ ] Rotar la tablet no pierde el dibujo ni cierra la app
- [ ] El lienzo llega al borde sin barras mal colocadas (pantalla completa)

## 2. Lápiz
- [ ] El trazo sigue la punta sin saltos ni retraso notable
- [ ] Más presión da más grosor, de forma gradual
- [ ] El extremo borrador del lápiz borra (si existe)
- [ ] Botón lateral (si existe): anotar si hace algo
- [ ] Inclinación: anotar si la app la recibe (M2 la usará)
- [ ] Trazos rápidos y curvas cerradas no quedan con ángulos ni huecos

## 3. Rechazo de palma
- [ ] Apoyar la mano mientras se dibuja no deja marcas
- [ ] Apoyar la mano antes de acercar el lápiz no deja marcas
- [ ] Con el lápiz alejado, el dedo dibuja solo si nunca se usó el lápiz en la sesión (comportamiento esperado de M0)
- [ ] Un toque accidental durante un trazo no lo corta ni lo deforma

## 4. Herramientas
- [ ] Deshacer y rehacer funcionan varias veces seguidas
- [ ] Tamaño + y -, y cambio de color, afectan al siguiente trazo
- [ ] Borrar con el botón Erase y volver al lápiz
- [ ] Guardar crea un PNG en `Android/data/app.studiopaint/files/exports/` y se ve bien (fondo blanco)

## 5. Modo Creative
- [ ] Botones grandes y fáciles de tocar con un dedo
- [ ] Deshacer con un toque
- [ ] Sin opciones peligrosas a mano

## 6. Estabilidad y rendimiento
- [ ] 5 minutos de dibujo continuo sin cierres ni lentitud creciente
- [ ] Un dibujo con muchos trazos (200 o más) sigue respondiendo; anota cuándo el deshacer se vuelve lento
- [ ] Cambiar a otra app y volver no pierde el dibujo (M1: guardado automático)
- [ ] Sensación de latencia (baja / media / alta): ____

## 7. M1 y posteriores
- [ ] Capas, zoom, galería, recuperación tras cierre forzado, exportar JPG
- [ ] M2: reglas, simetría, perspectiva, maniquí, modelado, glTF/OBJ
