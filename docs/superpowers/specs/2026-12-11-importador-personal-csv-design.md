# Importador de personal CSV — diseño corto

Fecha: 2026-12-11 · Estado: pendiente de aprobación · App: `conteo-platos` (Android)

## Intent

El backup `.db` ya cubre exportar/importar todo. Falta una herramienta chica,
separada, que controle solo tres cosas: **personal** (nombre, rol, estado,
alias), **turnos** por día de semana (`diurno`/`nocturno`) y **días libres**
por día de semana. Sirve para reflejar altas/bajas y cambios de patrón sin
editar código ni tocar la base a mano.

## Alcance

_incluye_

- Selector de archivo CSV en Ajustes, reutilizando el patrón de copia a caché
  del importador de backup (límite 2 MB, archivo temporario borrado al
  confirmar/cancelar).
- Parser CSV sin dependencias nuevas: UTF-8 con o sin BOM, separador
  detectado por el encabezado (`;`, `,` o tab), campos entre comillas.
- Vista previa antes de escribir: altas, cambios de personal, bajas por
  ausencia, turnos y días libres que cambian, más la lista de errores si los
  hay. Sin errores, recién ahí se puede confirmar.
- Escritura en una sola transacción sobre `persona`, `turno` y
  `turno_semana`, usando el repositorio y la mutex existentes.
- Cambios de persona encolados para sincronización (`guardar` con la
  `base_rev` actual), igual que `guardarPersona`.
- Plantilla de ejemplo y documentación del formato en el README de la app.

_no incluye_

- Parser de Excel `.xlsx` ni de texto tipo WhatsApp (ver Enfoques).
- Fechas concretas: el modelo actual es patrón semanal lunes–domingo, y este
  importador respeta eso. Los días con fecha puntual siguen en Cena.
- Cambios en cierres, historial, auditoría ni esquema de base (sin migración
  ni versión nueva de schema).

## Formato del archivo

Una fila por persona. Encabezado obligatorio; el orden de columnas es libre
(se mapea por nombre, sin mayúsculas ni tildes: `miercoles` = `miércoles`).

| Columna | Requerida | Valores |
|---|---|---|
| `nombre` | sí | texto, único sin distinguir mayúsculas |
| `rol` | sí | `Mesero`, `Barra`, `Cocina`, `Caja`, `Gerencia`, `Seguridad`, `Mantenimiento`, `Otro` |
| `estado` | sí | `Activo`, `Libre`, `Inactivo` |
| `alias` | no | texto (vacío = sin alias) |
| `turno` | no | `diurno`, `nocturno` — turno base de los 7 días |
| `turno_lun` … `turno_dom` | no | `diurno`, `nocturno`, `ninguno` — override por día; vacío = usar la base; resultado final vacío/`ninguno` = sin turno ese día |
| `libre_lun` … `libre_dom` | no | `X` = libra ese día; vacío = trabaja |

Ejemplo:

```csv
nombre;rol;estado;alias;turno;turno_lun;turno_mar;turno_mie;turno_jue;turno_vie;turno_sab;turno_dom;libre_lun;libre_mar;libre_mie;libre_jue;libre_vie;libre_sab;libre_dom
Sergio;Mesero;Activo;;diurno;ninguno;;;;;;X;;;;;
Yelimar;Mantenimiento;Activo;;nocturno;;;;;;;;;;;;;
```

## Semántica (el archivo manda completo)

- Se matchea por `nombre` sin distinguir mayúsculas. Persona nueva: se crea
  con uuid nuevo. Existente: conserva id, uuid, `es_pseudo` e historial.
- **Ausencia = baja:** quien no esté en el archivo (y no sea pseudo) queda
  `Inactivo`, sin turnos ni días libres. Así, una renuncia se refleja
  omitiendo a la persona. La fila no se borra: el historial se conserva.
- `administración` (pseudo) no se importa: si aparece en el archivo, es
  error; si no aparece, queda intacta.
- Estado distinto de `Activo` con turno o días libres cargados es error
  (evita filas ambiguas).
- Turnos importados con `manual = 0`: son el nuevo patrón, y así sigue
  funcionando la suplencia automática de Gressy (Majo/administración libre).
- Se borran las filas de `cena_seleccion` futuras (`fecha >= hoy efectivo`)
  de las personas afectadas (cambiadas o dadas de baja) para que Cena se
  resiembre con el patrón nuevo. El pasado no se toca.
- Solo se encolan para sync las personas insertadas o modificadas; turnos y
  días libres hoy no se sincronizan.

## Validación (todo o nada)

El parser junta **todos** los errores con su línea antes de responder:
encabezado inválido, nombre vacío o duplicado, rol/estado/turno fuera de los
valores permitidos, cantidad de columnas incorrecta, turno/libres en una
persona no activa, fila de `administración`. Si hay errores, no hay vista
previa de cambios ni escritura.

## Enfoques descartadas

- **Excel `.xlsx`:** cómodo para editar, pero leerlo en Android exige una
  librería grande o parsear zip/XML a mano. Frágil para una app offline chica.
- **Texto tipo WhatsApp:** es la fuente semanal real, pero el formato libre
  no distingue “no libra esta semana” de “renunció” y no trae estado/rol
  completos. Queda como segunda etapa solo si se pide.

## Tests

- Parser: separador `;`/`,`/tab, BOM, entrecomillados, encabezado con/sin
  tildes, duplicados, enums inválidos, precedencia base vs override vs
  `ninguno`, valores de libre.
- Repositorio: alta nueva, cambio de estado/rol, baja por ausencia con
  historial intacto, pseudo intacto, reemplazo exacto de turnos y libres,
  borrado solo de cenas futuras, cola de sync solo para personas cambiadas.
- Vista previa: los conteos por grupo coinciden con lo que la importación
  termina aplicando.

## Decisiones ya tomadas en este diseño

Separador detectado automáticamente; `turno` base + override por día con
`ninguno` para excepciones; ausente = `Inactivo`; importados con
`manual = 0`; límite de archivo 2 MB; sin cambio de esquema. Al construir el
APK se sube la versión visible (2.8) sin tocar `versionCode` de schema.
