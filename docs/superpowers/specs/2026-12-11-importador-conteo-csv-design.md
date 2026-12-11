# Import/export de conteo de platos CSV — diseño corto

Fecha: 2026-12-11 · Estado: pendiente de aprobación · App: `conteo-platos` (Android)

## Intent

Separar el conteo de platos del backup general y del personal. Ya existen dos
herramientas que no se tocan: exportar/importar la base `.db` completa, y el
importador de personal/turnos/días libres. Este segundo par de botones mueve
**solo los cierres**: exportarlos a CSV para revisarlos/editarlos en
LibreOffice y volver a importarlos ya corregidos.

## Alcance

_incluye_

- En Historial: **Exportar conteo CSV** (comparte el archivo) e **Importar
  conteo CSV** (selector → vista previa → confirmación).
- Export en CSV UTF-8 con BOM, separador `;`, una fila por línea de cierre.
- Import con validación total previa, vista previa por grupos (nuevos,
  reemplazos, sin cambios, errores, advertencias) y escritura en una sola
  transacción.
- Reutiliza el lector CSV chico del importador de personal (mismo criterio de
  separador/comillas/BOM), sin dependencias nuevas.

_no incluye_

- Cambiar personal, turnos o días libres: una persona desconocida en el
  archivo es error, no se crea.
- Borrar cierres ausentes del archivo: importar nunca elimina cierres que no
  vienen en el archivo.
- Parser de Excel `.xlsx`.

## Formato (una fila por línea de cierre)

```csv
uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;estado;persona;platos;total_cierre;uuid_persona
```

| Columna | Regla |
|---|---|
| `uuid_cierre` | lo pone el export; en el import puede ir vacío en filas nuevas (la app genera uno) |
| `fecha_hora_real` | ISO `yyyy-MM-ddTHH:mm:ss` (se acepta espacio en vez de `T`) |
| `fecha_efectiva` | ISO `yyyy-MM-dd`; vacío = se calcula con la regla de madrugada (00:00–04:59 → día anterior) |
| `encargado` | texto libre (`turno`, `manual`, …) |
| `estado` | `contado` o `corregido` |
| `persona` | nombre tal como está en Personal; vacío solo para marcar un cierre sin líneas |
| `platos` | entero > 0 |
| `total_cierre` | informativo: el import lo recalcula y avisa si no coincide |
| `uuid_persona` | lo pone el export; el import resuelve primero por uuid y después por nombre |

Orden del export: fecha efectiva descendente, persona A–Z. Un cierre sin
líneas se exporta con una fila de `persona` vacía y `platos = 0` para no
perderse al reimportar.

## Semántica de importación

- Las filas se agrupan por `uuid_cierre` (o por fecha+encargado+estado si el
  uuid está vacío). Cada grupo es un cierre completo: reemplaza sus líneas.
- Match con lo existente: por uuid (primero) o por `fecha_hora_real` +
  `fecha_efectiva` si hay uno solo. Si el uuid existe pero está borrado
  (lápida de sync), es error: hay que exportar de nuevo.
- Reemplazo con auditoría: al pisar un cierre existente se guarda el valor
  anterior por persona, igual que al corregir desde Historial.
- Sincronización: cada cierre nuevo o cambiado se encola como `guardar` con
  su `base_rev` si ya existía; los sin cambios no se encolan.
- Todo o nada: si el archivo tiene errores, no se escribe ningún cierre.

## Validación

Se juntan todos los errores con su línea: fechas ilegibles, `platos` no
entero o ≤ 0 (salvo la fila marcador de cierre vacío), persona duplicada
dentro del mismo cierre, persona desconocida, `estado` inválido, cantidad de
columnas incorrecta. Advertencias (no bloquean): `total_cierre` distinto de
la suma, persona resuelta por nombre y no por uuid, uuid vacío.

## Tests

- Export: texto exacto para una muestra (orden, comillas, BOM, cierre vacío).
- Parser/agrupador: fechas con `T` y con espacio, uuid vacío, duplicados,
  marker de cierre vacío, persona desconocida.
- Repositorio: alta nueva, reemplazo con auditoría, sin cambios no encola,
  rollback si un grupo falla, los cierres ausentes del archivo quedan intactos.
