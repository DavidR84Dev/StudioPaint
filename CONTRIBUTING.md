# Contribuir

- Abre un issue antes de un cambio grande. Describe el dispositivo (modelo de tablet, lápiz, versión de Android) si reportas un fallo del lápiz.
- Rama por cambio, un commit claro por idea. La CI (`build.yml`) debe quedar en verde: compila y corre las pruebas.
- Código nuevo de entrada o suavizado lleva pruebas unitarias. Lo que depende del hardware se añade al [checklist de tablet](docs/CHECKLIST-TABLET.md).
- Cada archivo fuente lleva `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Dependencias: solo compatibles con GPL-3.0 (Apache-2.0, MIT, BSD). Nada de SDKs propietarios, anuncios, analítica ni servicios en la nube obligatorios.
- Recursos (íconos, pinceles, plantillas, maniquí): originales o CC0/CC-BY, con la fuente anotada. No se copia nada de otras aplicaciones.
- Colores y medidas salen de `replica/design/tokens*.json`; no pongas valores sueltos en los componentes.
