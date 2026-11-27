# Alta manual de cierre en día de descanso

## Intento

Cuando el responsable está de descanso, terceros hacen el conteo y lo dejan en
WhatsApp con un copy igual o parecido al de la app. El responsable necesita
cargar ese conteo en el **Historial** de la app para que cuente en los totales
y pueda reenviarse con el mismo formato.

## Decisiones tomadas en la conversación

- **Enfoque elegido: formulario manual con fecha** (opción 1). Se descartó pegar
  el copy de WhatsApp porque un texto "parecido" puede romper un parser, y se
  descartó la etiqueta `Descanso` porque obligaría a migrar la BD.
- **La fecha es obligatoria.** Si el campo se deja vacío, el formulario exige
  fecha; no se autodetecta ni se aplica la regla de madrugada. Se elige directamente
  la `fecha_efectiva` del turno.
- **Opción "No generar copy":** si ese día ya se envió el reporte a WhatsApp,
  el formulario permite guardar sin compartir. En ese modo se oculta la vista
  previa y no se abre el chooser; el guardado y los totales son idénticos.
- **Medallas del copy:** `🥇` 1.º, `🥈` 2.º, `🥉` 3.º, `🏅` 4.º en adelante, en
  Cierre, Historial y al compartir.
- **Personal del formulario:** solo meseros `Activo`, la misma lista que la
  pestaña Cierre. Decisión del builder, corregible en la revisión de este doc.
- **Duplicados:** se permiten varios cierres con la misma fecha; no se fusionan.

## Cambios

- `ui/HistorialScreen.kt`: botón `Agregar cierre de descanso` cerca de los
  resúmenes; diálogo con campo de fecha (validación), una fila por mesero con
  su número de platos, casilla `No generar copy`, vista previa condicional y
  botones `Guardar y compartir` / `Solo guardar`.
- `MainViewModel.kt`: nueva acción para guardar el cierre manual con la fecha
  elegida; recibe un callback de compartir opcional (null = solo guardar).
- `data/Repositorio.kt`: `guardarCierre` admite una `fecha_efectiva` opcional
  (por defecto la regla de madrugada actual). Sin cambio de esquema ni versión.
- `domain/Calculos.kt`: `medalla(3) = "🥉"`; `medalla(4+)` sigue `"🏅"`.
- Pruebas: `CalculosTest.kt` y `tests/test_app_math.py` (oracle Python con
  `numpy`, `sympy` y `Fraction`) se ajustan al nuevo emoji.

## Fuera de alcance

Parser del copy de WhatsApp, columna `origen`, migración de BD, requisición.

## Riesgo

Un cierre manual cargado con datos equivocados entra en los totales del mes
exactamente igual que un cierre real. La fecha es obligatoria para reducir ese
riesgo; no hay edición ni borrado de un cierre individual (solo el reinicio
global de cierres desde Ajustes).
