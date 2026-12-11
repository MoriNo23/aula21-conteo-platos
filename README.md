# aula21 — Productividad y Automatizaciones

Control operativo de **Aula 21 Resto Bar (Puerto Ordaz)**.

## App Android

App nativa, offline, con base de datos SQLite en el teléfono. Reemplaza la
planilla para el cierre diario de platos.

| Pestaña | Para qué |
|---------|----------|
| `Cierre` | Eliges meseros activos, escribes platos, ves el total y la vista previa del WhatsApp. Guarda y comparte. |
| `Historial` | Cierres guardados, total del mes/semana, días registrados y mejor mesero. Permite reenviar el reporte y **agregar un cierre manual** (para días de descanso): eliges la fecha, cargas los platos y decides si se genera el copy o solo se guarda. |
| `Cena` | Personas del turno para la cena: se siembra con el personal activo, se ajusta a mano por fecha y genera texto para copiar o compartir. |
| `Ajustes` | Alta/edición de personal. Estado `Activo` / `Libre` / `Inactivo`. Botones para **exportar** el `.db`, **importar** un respaldo (pide confirmación y reemplaza la base actual) y **reiniciar cierres** (pide confirmación; borra el historial y conserva el personal). |

Reglas que aplica la app:

- **Madrugada**: cierre entre 00:00 y 04:59 → fecha efectiva = día anterior.
- **Orden**: mayor a menor platos; empate por nombre A-Z.
- **Medallas**: 🥇 1.º, 🥈 2.º, 🥉 3.º, 🏅 4.º en adelante.
- **Texto WhatsApp**: mismo formato que la planilla.
- **Datos**: SQLite local (`aula21.db`); no requiere internet ni cuenta.

### Importar y exportar por separado

Hay tres herramientas que no se mezclan:

1. **Base de datos (`.db`)** — Ajustes → Exportar/Importar base de datos. Respaldo
   completo: reemplaza personal, cierres y turnos por los del archivo.
2. **Personal CSV** — Ajustes → Importar personal CSV. Una fila por persona con
   `nombre;rol;estado;alias`, turno base `diurno`/`nocturno` (con override por
   día `turno_lun`…`turno_dom`, `ninguno` para excepciones) y días libres por
   día de semana (`libre_lun`…`libre_dom` = `X`). El archivo manda completo:
   quien no esté queda `Inactivo` sin turnos ni libres, con su historial
   conservado. Antes de aplicar hay vista previa (altas, cambios, bajas).
   Plantilla: `docs/plantilla-personal.csv`.
3. **Conteo CSV** — Historial → Exportar/Importar conteo CSV. Una fila por
   línea de cierre (`uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;
   estado;persona;platos;total_cierre;uuid_persona`). Sirve para corregir
   cierres en LibreOffice y reimportarlos: reemplaza solo los cierres que
   vienen en el archivo (con auditoría), sin tocar el personal ni borrar los
   demás. Ejemplo: `docs/ejemplo-conteo.csv`.

Ambos CSV se leen en UTF-8; el separador puede ser `;`, `,` o tab (en
LibreOffice: Guardar como → CSV, UTF-8, separador `;`). Límites: personal
2 MB, conteo 10 MB. Si el archivo tiene errores, no se escribe nada.

### Compilar e instalar

```bash
cd android
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

El APK queda en `android/app/build/outputs/apk/debug/app-debug.apk`.

Para el APK firmado de release:

```bash
cd android
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

La firma usa `android/aula21-release.jks` con las claves de `android/keystore.properties`
(ambos fuera del repo). **Respaldalos**: si se pierden, Android no acepta más
actualizaciones de la app, solo una instalación desde cero. Cambiar de firma
obliga a desinstalar, así que antes hay que exportar la base desde Ajustes e
importarla después.

### Exportar e importar la base de datos

Para cambiar la app de firma o restaurar los datos en otro teléfono:

1. Abre **Ajustes → Exportar base de datos** y guarda el archivo `.db`.
2. Desinstala la versión anterior. Esto borra sus datos locales, por eso el paso 1 es obligatorio.
3. Instala la versión nueva.
4. Abre **Ajustes → Importar base de datos**, elige el archivo con el selector del
   sistema y confirma **Importar**.
5. Revisa **Historial** y **Ajustes**. Los respaldos v1 se migran automáticamente
   a v3; también se aceptan respaldos v2 y v3.

La importación **reemplaza** la base actual, no fusiona historial ni personal.
Antes de cambiarla, la app conserva un respaldo local `aula21.db.bak`; si la
importación falla, restaura automáticamente la base anterior. Cancelar el
selector o la confirmación no modifica ningún dato. Los archivos de más de
100 MB, los que no son SQLite y las bases de una versión futura se rechazan
sin tocar la base actual.

#### Prueba manual con un export real

1. Instala la v1.2 en un emulador o dispositivo y crea un cierre de prueba.
2. Exporta la base desde **Ajustes** y conserva ese `.db` real.
3. Desinstala la v1.2 e instala el APK actual.
4. Importa el archivo, confirma y verifica que el cierre, sus líneas y el
   personal aparecen en **Historial** y **Ajustes** sin reiniciar la app.
5. Repite la importación, cancela el selector y cancela la confirmación; la
   base debe permanecer intacta.

### Verificación matemática en Python

Oracle independiente con `numpy`, `sympy` y `Fraction`. Valida madrugada,
orden con empates, medallas y el texto exacto del WhatsApp. Si le pasas un
archivo con el texto generado por la app, lo compara contra el oracle:

```bash
python3 tests/test_app_math.py /tmp/opencode/app-report.txt
```

> La requisición de insumos queda para la siguiente versión. Esta primera
> entrega cubre el conteo de platos, que era la necesidad urgente.

## Planilla (referencia)

La planilla sigue en el repo como respaldo/histórico. La app es la fuente de
verdad para el cierre de platos.

| Archivo | Para qué |
|---------|----------|
| `Aula21_Control.ods` | Planilla LibreOffice / Collabora / Google Sheets |
| `Aula21_Control.xlsx` | Mismo contenido en Excel/Google Sheets |
| `scripts/generate_sheet.py` | Generador de ambos archivos |

## Pestañas de la planilla

| Pestaña | Quién edita | Para qué |
|---------|-------------|----------|
| `CONFIG` | Tú (poco) | Altas/bajas de personal y catálogo. Estado: Activo / Libre / Inactivo |
| `CIERRE` | Tú (cada turno) | Elegir meseros + platos → WhatsApp + vuelca a HISTORIAL |
| `REQUISICIÓN` | Tú (chef pide) | Elegir área + conteos → WhatsApp + vuelca a HISTORIAL |
| `HISTORIAL` | Nadie (fórmulas) | Registro automático + resúmenes por mesero/día |
| `DASHBOARD` | Nadie (fórmulas) | Total mes/semana, mejor mesero, alertas |
| `HORARIO (solo referencia)` | Otro chef | Se reemplaza cada semana. NO alimenta fórmulas |

## Reglas de la planilla

- **Madrugada**: cierre 00:00–04:59 → fecha efectiva = día anterior.
- **Nombres canónicos** = los de comandas (`lyceth`, `Kelly`, `jexciel`...).
  Alias del otro chef (`Liseth`, `Kely`, `Jegciel`) en columna D de CONFIG.
- **Libre/Inactivo**: no aparece en cierre, conserva historial.
- Sin FILTER/SORT/TEXTJOIN: se usan INDEX/MATCH/COUNTIF/SUMIF (compatibles
  con LibreOffice, Collabora, Google Sheets y Excel).

## Regenerar planilla

```bash
python3 -m venv /tmp/xlvenv && /tmp/xlvenv/bin/pip install openpyxl
/tmp/xlvenv/bin/python3 scripts/generate_sheet.py
libreoffice --headless --convert-to ods --outdir . Aula21_Control.xlsx
```
