# App Android — Aula21 Cierre

App Android nativa (Kotlin + Jetpack Compose + SQLite) para el cierre diario de
platos. Offline: la app funciona sin internet y, si se configura, sincroniza
con el servidor de Aula21.

## Requisitos

- JDK 21
- Android SDK 35 (`compileSdk 35`, `minSdk 26`)
- `local.properties` con `sdk.dir=/ruta/al/Android/Sdk`

## Comandos

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:assembleDebug
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Arquitectura

```
Compose UI (Cierre / Historial / Ajustes)
        |
        v
MainViewModel (estado + corrutinas)
        |
        v
Repositorio (SQLiteOpenHelper)
        |
        v
aula21.db
```

- `domain/Calculos.kt`: reglas puras (fecha de madrugada, ranking, medallas,
  texto WhatsApp). Test en `app/src/test/.../CalculosTest.kt` y oracle en
  `tests/test_app_math.py` (raíz del repo).
- `data/Repositorio.kt`: esquema y consultas SQLite.
- `data/Payloads.kt`, `data/SyncCliente.kt`, `data/Sincronizador.kt`: el JSON
  del cambio, el cliente HTTP y el ciclo pull → push.
- `MainViewModel.kt`: carga datos y guarda cierres/personal fuera del hilo UI.
- `ui/`: pantallas Compose y tema.

## Base de datos

Esquema v14 (el patrón de días libres sigue al mensaje vigente y los turnos se
guardan por día en `turno`; Cena oculta el turno diurno y Alexandra cuenta
aunque sea pseudo):

```text
persona(id, nombre UNIQUE, rol, estado, alias, es_pseudo,
        uuid UNIQUE, rev, actualizado_en, borrado)
cierre(id, fecha_hora_real, fecha_efectiva, total_platos, encargado, estado,
       uuid UNIQUE, rev, actualizado_en, borrado)
cierre_linea(id, cierre_id FK, persona_id, persona_nombre, platos)
cola_sync(id, entidad, entidad_uuid, operacion, payload, base_rev,
          estado, propuesta_id, intentos, creado_en)
turno(dia_semana, persona_id, tipo, manual)
```

`persona_nombre` se guarda como foto del momento: si luego renombras o
desactivas a alguien, el historial no cambia.

`uuid` es el identificador con el que el servidor conoce la fila, `rev` la
versión que el servidor tiene de ella (el cambio local manda con la `rev` que
tenía: si el servidor ya tiene otra, hay conflicto) y `borrado` es la lápida:
nada se borra de verdad, porque el servidor necesita saber qué se borró.

`cola_sync` es la cola de salida: cada cambio local (un cierre guardado, una
persona editada) queda ahí hasta que el servidor lo acepta. `estado` es
`pendiente` (espera el push) o `propuesta` (el equipo solo propone; espera que
el dueño la apruebe). Cuando el dueño la aprueba desde el panel, la app trae la
versión oficial y el cambio sale de la cola; si la rechaza, el cierre local
queda descartado. Editar un cierre que ya está propuesto reemplaza la propuesta
por el dato nuevo.

## Sincronización

La app puede sincronizar con el servidor de Aula21
(`https://aula21-sync.aula21.workers.dev`). Todo se configura en
**Ajustes → Sincronización**:

- **URL del servidor**: la de arriba (o el servidor propio).
- **Clave**: la clave del equipo o la del dueño. La clave se guarda en las
  preferencias del teléfono, **nunca** en `aula21.db` (esa base se exporta y se
  comparte). La clave del dueño no va en el APK del equipo.
- **Nombre de este dispositivo**: el nombre que aparece en el panel del
  servidor.

El teléfono funciona sin internet: cada cambio queda en la cola y sale solo
cuando vuelve la conexión. Con la clave del **equipo**, los cierres no se
escriben solos: quedan como propuesta y el dueño los aprueba desde el panel
(`https://aula21-sync.aula21.workers.dev/v1/panel`). Si el servidor ya tiene
otra versión del mismo cierre, la app muestra el conflicto campo por campo
("Platos: 25 → 30") y el usuario decide: tomar la del servidor, mantener lo
suyo o dejarlo para después.

## Pendiente (v1.1)

- Requisición de insumos (conteo anterior/actual, variación, ⚠️ PEDIR).
- Respaldo/exportación CSV o JSON.
- Distribución fuera del teléfono (APK firmado de release).
