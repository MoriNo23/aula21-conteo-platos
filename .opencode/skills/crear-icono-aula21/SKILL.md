---
name: crear-icono-aula21
description: >-
  Compone el icono de una app del contenedor Aula 21 a partir del logo general
  (assets/logo-aula21.png) y un plato SVG, usando solo HTML/CSS y exportando PNG
  1024x1024 con zona segura para recortes. Sin IA generativa. Guarda el resultado
  en assets/ y en el repo de la app destino.
---

# Crear icono Aula 21

## Overview

Esta skill reproduce el flujo ya usado en el contenedor `aula21-productividad`:
tomar el logo del letrero AULA 21 como recurso fuente, superponer un plato para
identificar la app de conteo, y exportar un PNG cuadrado que sobreviva al
recorte circular/squircle de Android y iPhone. Vive a nivel contenedor, no de
una app, y sirve para la app actual y la futura.

Regla dura: **no usar generación de imágenes con IA**. Si el modelo de imagen
falla o está sin saldo, no se intenta de nuevo: se compone con HTML/CSS.

## Dependencies

- `modern-web-guidance`: invocar al principio, porque el flujo es HTML/CSS.
  Buscar con `npx -y modern-web-guidance@latest search "compose images and export PNG"`.
  No usar `canvas-html` (es volátil y solo funciona en un motor); usar DOM + CSS
  y exportar con `browse.screenshot`.
- Herramientas `browse`: navegar, evaluar el DOM y capturar el elemento `#icon`.
- `shell`: servir el HTML con `python3 -m http.server` y copiar archivos.

## Quick Start

Decir: "crea el icono para la app de conteo con el logo de Aula 21 y el plato".
La skill debe terminar con `assets/app-icon-<app>.png` y una copia en el repo
de la app indicada.

## Workflow

### 1. Verificar el recurso fuente

- Leer `assets/logo-aula21.png`. Si no existe:
  - preguntar por una ruta local o un link de Drive; **no inventar** el logo;
  - si el usuario autoriza buscarlo en WhatsApp Web: abrir
    `https://web.whatsapp.com/`, entrar al grupo `COCINA AULA 21`, abrir
    `Info. del grupo` → avatar → `Ver foto`, localizar el `img` con
    `naturalWidth` 640, tomar su URL `blob:` y capturar ese elemento a 640×640.
- Guardar siempre el resultado en `assets/logo-aula21.png`.

### 2. Obtener el plato

- Preferir `assets/plate.svg` si ya existe.
- Si no, descargar un SVG transparente de Twemoji (`1f37d.svg`, "fork and knife
  with plate") desde jsDelivr y guardarlo como `assets/plate.svg`.
- Si la descarga falla, preguntar por otro SVG; no generar uno con IA.

### 3. Componer con HTML/CSS

- Escribir un HTML temporal en `assets/icon-compose.html` con un contenedor
  `#icon` de 1024×1024, fondo negro.
- Valores que funcionaron y deben conservarse salvo petición contraria:
  - logo dentro de `#logoFrame` de 640×640 con `overflow:hidden`, centrado en
    48%/43%; imagen de 730×730 con `left:-45px; top:-45px` para recortar el
    borde gris del PNG original;
  - plato con `right:210px; bottom:210px; width:180px; height:180px`;
  - filtro del plato: `sepia(.32) saturate(1.5) brightness(1.02) contrast(1.15)`
    y `drop-shadow(0 0 14px rgba(255,190,50,.45))`.
- Zona segura: todo lo importante debe quedar entre 160 y 864 px en ambos ejes.
  Nada crítico en las esquinas: Androidrecorta en círculo y iPhone en squircle.

### 4. Exportar PNG

- Servir el contenedor: `python3 -m http.server 8123 --bind 127.0.0.1`.
- Abrir `http://127.0.0.1:8123/assets/icon-compose.html` con `browse`.
- Verificar que `logo.complete` y `plate.complete` sean `true`.
- Capturar con `browse.screenshot({ selector:'#icon', scale:'device' })` en
  1024×1024. Si la ruta absoluta es rechazada, usar una ruta relativa
  (por ejemplo `icon-src/icon.png`), que se guarda en la carpeta privada.
- Detener el servidor al terminar.

### 5. Guardar en los destinos

- Copiar el PNG a `assets/app-icon-<nombre-app>.png` (recurso general del
  contenedor, con permisos 644).
- Copiarlo al repo de la app destino. Para Android:
  `android/app/src/main/res/drawable/ic_launcher_<nombre>.png` y actualizar
  `android:icon="@drawable/ic_launcher_<nombre>"` en el `AndroidManifest.xml`.
- Para la PWA futura, usar `assets/app-icon-<nombre-app>.png` como entrada.
- Si no se indicó la app destino, preguntar antes de tocar su repo.

## Error handling

- Sin logo o sin ruta: preguntar al usuario; no recrear con IA.
- Sin plato disponible: usar el SVG local o pedir otro; no dibujar uno con IA.
- Falla la captura: reintentar una vez; si vuelve a fallar, reportar el error y
  dejar el HTML listo para que el usuario lo abra.
- Falla el servidor HTTP: verificar el puerto y reiniciarlo; no cambiar el
  método de exportación sin permiso.

## Common Mistakes

- Poner el plato en la esquina inferior derecha: queda cortado por la máscara.
- Usar el PNG del logo sin recortar: arrastra el borde gris del screenshot original.
- Subir `versionCode` sin cambiarlo al entregar el APK: el teléfono dice que la
  versión no cambió. Al actualizar el APK por un cambio de icono, subir también
  `versionCode` y `versionName`.
