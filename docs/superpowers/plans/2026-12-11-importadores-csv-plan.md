# Importadores CSV (personal y conteo) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Separar en tres herramientas el respaldo completo `.db`, la nómina semanal (personal/turnos/días libres) y el conteo de platos (cierres), con import/export CSV propios, vista previa y migración v15 para Allan/lyceth.

**Architecture:** Un lector/escritor CSV mínimo compartido (`Csv.kt`, sin dependencias) alimenta dos parsers de dominio (`ImportadorPersonal.kt`, `ImportadorConteo.kt`). `Repositorio` calcula la vista previa y aplica cada importación en una sola transacción sobre las tablas existentes, encolando solo personas/cierres cambiados para sync. `MainViewModel` orquesta copia de archivo, preview y confirmación; Ajustes aloja el importador de personal y Historial el de conteo.

**Tech Stack:** Kotlin + Jetpack Compose, SQLiteOpenHelper, coroutines, JUnit 4 + Robolectric, Gradle con `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`.

**Spec:** `docs/superpowers/specs/2026-12-11-importador-personal-csv-design.md` y `docs/superpowers/specs/2026-12-11-importador-conteo-csv-design.md`, más la corrección de auditoría: Allan y lyceth renunciaron y deben quedar `Inactivo` también en instalaciones ya hechas.

## Global Constraints

- Sin dependencias nuevas. Nada de parser `.xlsx` ni de texto WhatsApp.
- CSV UTF-8 (BOM opcional), separador detectado por encabezado: `;`, `,` o tab; campos entrecomillados soportados.
- Patrón semanal lunes–domingo (1–7); nunca fechas concretas para personal/turnos. Regla de madrugada vigente: 00:00–04:59 → día anterior.
- Match de persona por nombre `COLLATE NOCASE`. `administración` (pseudo) nunca se importa ni se da de baja por ausencia.
- Personal ausente del archivo = `Inactivo`, sin turnos ni libres, con la fila conservada (`borrado = 0`) para no perder historial.
- Turnos importados con `manual = 0` para no romper la suplencia automática de Gressy.
- Conteo: importar nunca borra cierres ausentes del archivo; persona desconocida es error (no se crea personal); el total se recalcula y la diferencia es advertencia.
- Migración v15 dentro de la app, conservando todos los cierres guardados; actualizar `ImportadorBaseDatos.VERSION_ACTUAL` a 15.
- Tests: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --no-daemon --console=plain`.

## Review Focus

1. CSV guardado desde LibreOffice en español (punto y coma, BOM, comillas) → el lector lo abre sin romper tildes ni columnas (Task 1, tests de `CsvTest`; consumido en Tasks 3–4).
2. Archivo parcial de personal que da de baja a quien sí trabaja → vista previa obligatoria con sección de bajas y test de ausencia (Task 3).
3. Reimportar el mismo conteo exportado no debe duplicar cierres ni re-encolar cambios → detección de sin-cambios por uuid + líneas (Task 4).
4. Persona renombrada o inexistente en el conteo → resolver por `uuid_persona` primero y nombre después; si no resuelve, error visible sin escribir (Task 4).
5. Instalación v14 existente con Allan/lyceth activos → migración v15 los pasa a `Inactivo` una sola vez y sync no los reactiva (Task 2).

---

### Task 1: Lector/escritor CSV compartido

**Files:**
- Create: `android/app/src/main/java/com/aula21/control/data/Csv.kt`
- Test: `android/app/src/test/java/com/aula21/control/data/CsvTest.kt`

**Interfaces:**
- Consumes: nada.
- Produces:
  - `Csv.leer(texto: String): ResultadoCsv` con `data class FilaCsv(val numeroLinea: Int, val campos: List<String>)` y `data class ResultadoCsv(val separador: Char, val filas: List<FilaCsv>)`.
  - `Csv.normalizarEncabezado(valor: String): String` (trim, minúsculas, sin tildes, espacios→`_`).
  - `Csv.linea(campos: List<String>, separador: Char = ';'): String` con escape por comillas.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test
fun `detecta punto y coma, ignora BOM y conserva comillas`() {
    val texto = "\uFEFFnombre;nota\nAna;\"hola;mundo\""
    val resultado = Csv.leer(texto)
    assertEquals(';', resultado.separador)
    assertEquals(listOf("nombre", "nota"), resultado.filas[0].campos)
    assertEquals(listOf("Ana", "hola;mundo"), resultado.filas[1].campos)
    assertEquals(2, resultado.filas[1].numeroLinea)
}
```

Más casos en el mismo archivo: separador coma y tab, CRLF, comilla escapada `""`, `Csv.linea` escapa solo cuando hace falta, `normalizarEncabezado("Miércoles ") == "miercoles"`.

- [ ] **Step 2: Run test to verify it fails**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests "com.aula21.control.data.CsvTest" --no-daemon --console=plain`
Expected: FAIL, error de compilación “unresolved reference Csv”.

- [ ] **Step 3: Implement `Csv.leer`**

Máquina de estados sobre el texto completo: quita BOM inicial, elige el separador contando candidatos en la primera línea fuera de comillas, parte registros respetando comillas y `""` escapado, conserva el número de línea de inicio de cada registro. Sin validación semántica: eso es de cada parser.

- [ ] **Step 4: Run test to verify it passes**

Run: mismo comando del Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C conteo-platos add android/app/src/main/java/com/aula21/control/data/Csv.kt android/app/src/test/java/com/aula21/control/data/CsvTest.kt
git -C conteo-platos commit -m "feat(csv): lector y escritor CSV compartido"
```

### Task 2: Migración v15 — Allan y lyceth quedan Inactivo

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/data/Repositorio.kt:20-21` (versión 14→15), `onUpgrade` (bloque `oldVersion < 15`), `sembrarDiasLibres`, `sembrarTurnos`, `sembrarPersonal`
- Modify: `android/app/src/main/java/com/aula21/control/data/ImportadorBaseDatos.kt:287` (`VERSION_ACTUAL` 14→15)
- Test: `android/app/src/test/java/com/aula21/control/data/RepositorioTest.kt` (actualizar asserts de versión 14 y de semillas) + `ImportadorBaseDatosTest` si fija versión

**Interfaces:**
- Consumes: `encolarEn`/`Payloads` existentes de `Repositorio`.
- Produces: instalaciones v14 migran sin perder cierres; `Allan` y `lyceth` quedan `Inactivo` sin turnos/libres en DBs existentes y fuera de las semillas nuevas.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test
fun `la migracion v14 a v15 pasa Allan y lyceth a inactivo conservando cierres`() {
    // crear base v14 con Allan/lyceth activos y un cierre; abrir con el Repositorio actual
    assertEquals(15, repo.readableDatabase.version)
    assertEquals("Inactivo", repo.personas().first { it.nombre == "Allan" }.estado)
    assertEquals("Inactivo", repo.personas().first { it.nombre.equals("lyceth", true) }.estado)
    assertTrue(repo.turnosDelDia(1).keys.none { it == idDe("Allan") })
    assertEquals(1, repo.cierres().size) // el historial no se pierde
}
```

Actualizar además: los asserts que esperan versión `14`, el lunes libre ya no incluye a Allan (`RepositorioTest.kt:47`) y el nocturno semanal ya no incluye a Allan (`RepositorioTest.kt:99-101`).

- [ ] **Step 2: Run test to verify it fails**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests "com.aula21.control.data.RepositorioTest" --no-daemon --console=plain`
Expected: FAIL (`version == 14`, Allan sigue activo).

- [ ] **Step 3: Implementar la migración y limpiar semillas**

En `onUpgrade`, bloque `oldVersion < 15`: por cada nombre en `["Allan", "lyceth"]` (match `COLLATE NOCASE`, `es_pseudo = 0`, `borrado = 0`) leer id/uuid/rev, poner `estado = 'Inactivo'`, encolar `guardar` con ese `base_rev` (para que sync no lo reactive), borrar sus filas de `turno` y `turno_semana`, y borrar `cena_seleccion` con `fecha >= fechaEfectiva(now)` de esa persona. En semillas: quitar a `lyceth` y `Allan` de `sembrarPersonal`, a Allan del lunes en `sembrarDiasLibres`, y a Allan de los nocturnos en `sembrarTurnos`.

- [ ] **Step 4: Run test to verify it passes**

Run: mismo comando del Step 2 más `--tests "com.aula21.control.data.ImportadorBaseDatosTest"`. Expected: PASS en ambas clases.

- [ ] **Step 5: Commit**

```bash
git -C conteo-platos add android/app/src/main/java/com/aula21/control/data/Repositorio.kt android/app/src/main/java/com/aula21/control/data/ImportadorBaseDatos.kt android/app/src/test/java/com/aula21/control/data/RepositorioTest.kt android/app/src/test/java/com/aula21/control/data/ImportadorBaseDatosTest.kt
git -C conteo-platos commit -m "fix(personal): migracion v15 deja inactivos a Allan y lyceth"
```

### Task 3: Importador de personal — parser, vista previa y escritura

**Files:**
- Create: `android/app/src/main/java/com/aula21/control/data/ImportadorPersonal.kt`
- Modify: `android/app/src/main/java/com/aula21/control/data/Repositorio.kt` (métodos nuevos, patrón de `guardarPersona`/`aplicarPull`)
- Test: `android/app/src/test/java/com/aula21/control/data/ImportadorPersonalTest.kt` y casos en `RepositorioTest.kt`

**Interfaces:**
- Consumes: `Csv.leer`/`Csv.normalizarEncabezado` (Task 1); `ReglasCierre.ROLES`/`ESTADOS`; `Payloads.persona`/`datosPersona`.
- Produces:
  - `data class PersonalImportado(val nombre: String, val rol: String, val estado: String, val alias: String, val turnos: Map<Int, String>, val libres: Set<Int>)`
  - `data class ResultadoPersonal(val filas: List<PersonalImportado>, val errores: List<String>)`
  - `ImportadorPersonal.leer(texto: String): ResultadoPersonal`
  - `data class VistaPreviaPersonal(val altas: List<String>, val cambios: List<String>, val bajas: List<String>, val detalleTurnos: List<String>, val detalleLibres: List<String>, val sinCambios: Int)`
  - `Repositorio.vistaPreviaPersonal(filas: List<PersonalImportado>): VistaPreviaPersonal`
  - `Repositorio.importarPersonal(filas: List<PersonalImportado>)` (una transacción; IllegalArgumentException si el contenido viola las invariantes del parser)

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test
fun `turno base con override ninguno y libre por dia`() {
    val texto = "nombre;rol;estado;alias;turno;turno_lun;turno_mar;libre_lun;libre_mar\n" +
        "Sergio;Mesero;Activo;;diurno;ninguno;;X;\n"
    val resultado = ImportadorPersonal.leer(texto)
    assertTrue(resultado.errores.isEmpty())
    val sergio = resultado.filas.single()
    assertEquals(setOf(2, 3, 4, 5, 6, 7), sergio.turnos.keys)
    assertEquals(setOf(1), sergio.libres)
}

@Test
fun `ausente queda inactivo y el pseudo no se toca`() {
    // repo sembrado; importar solo a Maria
    repo.importarPersonal(listOf(mariaActiva))
    assertEquals("Inactivo", repo.personas().first { it.nombre == "Allan" }.estado)
    assertNotEquals("Inactivo", repo.personas().first { it.esPseudo }.estado)
}
```

Sumar casos: duplicado por mayúsculas, rol/estado/turno inválido, no-activo con turno/libres = error, fila `administración` = error, encabezado sin `nombre` = error.

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests "com.aula21.control.data.ImportadorPersonalTest" --no-daemon --console=plain`
Expected: FAIL, “unresolved reference ImportadorPersonal”.

- [ ] **Step 3: Implementar parser**

Mapear columnas por encabezado normalizado. Requeridas: `nombre`, `rol`, `estado`. Opcionales: `alias`, `turno`, `turno_lun…turno_dom`, `libre_lun…libre_dom`. Turno efectivo por día: override si no está vacío; si el resultado es `ninguno`/vacío, sin fila ese día. Juntar todos los errores con número de línea; si hay errores, `filas` vacía.

- [ ] **Step 4: Implementar vista previa e importación en `Repositorio`**

`vistaPreviaPersonal` compara contra `personas()` + `turnoSemana()` + `turnosDelDia(1..7)` sin escribir. `importarPersonal` abre transacción: upsert por nombre (nueva con uuid; existente conservando id/uuid/`es_pseudo`, encolando solo si cambió rol/estado/alias), ausentes no-pseudo a `Inactivo` (encolar si cambió), reemplazo exacto de `turno` (con `manual = 0`) y `turno_semana` por persona, y borrado de `cena_seleccion` futura de tocados. Cerrar con `setTransactionSuccessful`.

- [ ] **Step 5: Run tests to verify they pass**

Run: `--tests "com.aula21.control.data.ImportadorPersonalTest" --tests "com.aula21.control.data.RepositorioTest"`. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git -C conteo-platos add android/app/src/main/java/com/aula21/control/data/ImportadorPersonal.kt android/app/src/main/java/com/aula21/control/data/Repositorio.kt android/app/src/test/java/com/aula21/control/data/ImportadorPersonalTest.kt android/app/src/test/java/com/aula21/control/data/RepositorioTest.kt
git -C conteo-platos commit -m "feat(personal): importar nomina CSV con vista previa"
```

### Task 4: Export/import de conteo — parser, exportador y escritura

**Files:**
- Create: `android/app/src/main/java/com/aula21/control/data/ImportadorConteo.kt`
- Modify: `android/app/src/main/java/com/aula21/control/data/Repositorio.kt` (`importarCierres` con la misma auditoría/encolado de `guardarCierre`)
- Test: `android/app/src/test/java/com/aula21/control/data/ImportadorConteoTest.kt` y casos en `RepositorioTest.kt`

**Interfaces:**
- Consumes: `Csv.leer`/`Csv.linea` (Task 1); `Repositorio.cierres()`, `uuidDePersona` (privado, reutilizar dentro de `Repositorio`); `Payloads.cierre`/`datosCierre`.
- Produces:
  - `data class LineaImportada(val persona: String, val platos: Int, val uuidPersona: String?)`
  - `data class CierreImportado(val uuid: String?, val fechaHoraReal: LocalDateTime, val fechaEfectiva: LocalDate, val encargado: String, val estado: String, val lineas: List<LineaImportada>)`
  - `data class ResultadoConteo(val cierres: List<CierreImportado>, val errores: List<String>, val advertencias: List<String>)`
  - `ImportadorConteo.leer(texto: String): ResultadoConteo`
  - `ImportadorConteo.exportar(cierres: List<Cierre>, uuidPersona: (Long) -> String?): String`
  - `data class VistaPreviaConteo(val nuevos: List<String>, val reemplazos: List<String>, val sinCambios: Int, val errores: List<String>, val advertencias: List<String>)`
  - `Repositorio.vistaPreviaConteo(cierres: List<CierreImportado>): VistaPreviaConteo`
  - `Repositorio.importarCierres(cierres: List<CierreImportado>): Int` (cantidad aplicada; transaccional; IllegalArgumentException ante persona desconocida o uuid tombstone)

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test
fun `exportar genera una fila por linea con BOM y cierre vacio`() {
    val texto = ImportadorConteo.exportar(listOf(cierreConLineas, cierreVacio)) { "uuid-$it" }
    assertTrue(texto.startsWith("\uFEFFuuid_cierre;"))
    assertTrue(texto.contains(";Ana;5;5;uuid-7")) // persona con su uuid para reimportar
    assertTrue(texto.contains(";;0;0;"))          // marcador de cierre sin líneas
}

@Test
fun `reimportar lo exportado no aplica cambios ni encola`() {
    val repo = repoConCierre(ana = 5)
    val previa = repo.vistaPreviaConteo(ImportadorConteo.leer(ImportadorConteo.exportar(repo.cierres()) { uuidDe(it) }).cierres)
    assertEquals(1, previa.sinCambios)
    assertTrue(repo.cambiosPendientes().isEmpty())
}
```

Sumar casos: agrupar por uuid, uuid vacío por clave natural, fecha con espacio, `fecha_efectiva` vacía calculada, duplicado misma persona, `platos` inválido, `total_cierre` distinto = advertencia, persona desconocida = error en previa.

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests "com.aula21.control.data.ImportadorConteoTest" --no-daemon --console=plain`
Expected: FAIL, “unresolved reference ImportadorConteo”.

- [ ] **Step 3: Implementar parser y exportador**

`exportar`: encabezado fijo, BOM, `;`, escape con `Csv.linea`, orden fecha descendente y persona A–Z, fila marcador para cierres sin líneas. `leer`: mapea por encabezado normalizado, agrupa filas por uuid o clave natural, valida fechas/enteros/estados/duplicados y junta errores+advertencias con línea. Sin tocar DB.

- [ ] **Step 4: Implementar previa e importación en `Repositorio`**

Resolver persona por `uuid_persona` y luego por nombre (incluye `Inactivo`, excluye `borrado = 1`); desconocida → error en previa. Match de cierre por uuid no borrado, luego por fecha_hora_real+fecha_efectiva único; uuid tombstone → error. `importarCierres`: transacción única; al reemplazar, `registrarAuditoria` con las líneas viejas, reemplazar líneas, total recalculado, encolar `guardar` solo si cambió algo; los cierres ausentes del archivo no se tocan.

- [ ] **Step 5: Run tests to verify they pass**

Run: `--tests "com.aula21.control.data.ImportadorConteoTest" --tests "com.aula21.control.data.RepositorioTest"`. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git -C conteo-platos add android/app/src/main/java/com/aula21/control/data/ImportadorConteo.kt android/app/src/main/java/com/aula21/control/data/Repositorio.kt android/app/src/test/java/com/aula21/control/data/ImportadorConteoTest.kt android/app/src/test/java/com/aula21/control/data/RepositorioTest.kt
git -C conteo-platos commit -m "feat(conteo): exportar e importar cierres CSV"
```

### Task 5: Cableado UI, plantilla, docs y APK 2.8

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/MainViewModel.kt` (generalizar `copiarRespaldo` a `copiarArchivo(uri, maxBytes, prefijo)`; estados `vistaPersonal`, `vistaConteo`, errores por diálogo; funciones abajo)
- Modify: `android/app/src/main/java/com/aula21/control/ui/AjustesScreen.kt` (botón y diálogo del importador de personal, junto a los botones de backup)
- Modify: `android/app/src/main/java/com/aula21/control/ui/HistorialScreen.kt` (botones de exportar/importar conteo)
- Modify: `android/app/src/main/java/com/aula21/control/ui/App.kt` (pasar `compartirArchivo` a Historial)
- Create: `docs/plantilla-personal.csv`, `docs/ejemplo-conteo.csv`
- Modify: `README.md` (sección App Android: dos importadores CSV nuevos)
- Modify: `android/app/build.gradle.kts:22-23` (`versionCode 19`, `versionName "2.8"`)
- Test: `android/app/src/test/java/com/aula21/control/MainViewModelTest.kt` (preview/confirmar con repo en memoria)

**Interfaces:**
- Consumes: Tasks 1–4 completas.
- Produces:
  - `MainViewModel.seleccionarPersonalCsv(uri: Uri)`, `confirmarImportacionPersonal()`, `cancelarImportacionPersonal()`
  - `MainViewModel.seleccionarConteoCsv(uri: Uri)`, `confirmarImportacionConteo()`, `cancelarImportacionConteo()`
  - `MainViewModel.exportarConteoCsv(alCompartir: (File) -> Unit)` — escribe `aula21-conteo-yyyyMMdd-HHmm.csv` en caché y lo comparte vía FileProvider existente.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test
fun `preview de personal lista bajas antes de confirmar`() = runTest {
    // repo sembrado con Ana activa; archivo solo con Beto
    vm.seleccionarPersonalCsvDesdeTexto("nombre;rol;estado\nBeto;Mesero;Activo\n")
    assertTrue(vm.vistaPersonal!!.bajas.contains("Ana"))
    assertEquals("Activo", repo.personas().first { it.nombre == "Ana" }.estado) // aún no aplicado
}
```

(El ViewModel acepta un método interno `...DesdeTexto` solo si simplifica el test; si no, el test copia un temporal y llama `seleccionarPersonalCsv(Uri.fromFile(...))`.)

- [ ] **Step 2: Run test to verify it fails**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests "com.aula21.control.MainViewModelTest" --no-daemon --console=plain`
Expected: FAIL, “unresolved reference seleccionarPersonalCsv”.

- [ ] **Step 3: Implementar cableado**

Copiar archivo con límite (personal 2 MB, conteo 10 MB), leer con el parser correspondiente bajo `Dispatchers.IO`, guardar previa en estado, mostrar diálogo con errores o resumen y Confirmar/Cancelar en la pantalla dueña (Ajustes para personal, Historial para conteo). Confirmar ejecuta la importación con `mutex`, recarga (`cargarTodo`, turnos, semana) y limpia el temporal. Exportar conteo genera el archivo y llama a `compartirArchivo`.

- [ ] **Step 4: Plantilla, docs y versión**

Crear las dos plantillas con ejemplos reales mínimos, documentar formato y límites en `README.md`, y subir a `versionCode 19` / `versionName "2.8"`.

- [ ] **Step 5: Verificación completa**

Run: `cd conteo-platos/android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain`
Expected: BUILD SUCCESSFUL, 0 fallos. APK en `android/app/build/outputs/apk/debug/app-debug.apk`.

- [ ] **Step 6: Commit**

```bash
git -C conteo-platos add android/app/src/main/java/com/aula21/control/MainViewModel.kt android/app/src/main/java/com/aula21/control/ui/AjustesScreen.kt android/app/src/main/java/com/aula21/control/ui/HistorialScreen.kt android/app/src/main/java/com/aula21/control/ui/App.kt android/app/src/test/java/com/aula21/control/MainViewModelTest.kt android/app/build.gradle.kts README.md docs/plantilla-personal.csv docs/ejemplo-conteo.csv
git -C conteo-platos commit -m "feat(importadores): cableado UI de personal y conteo CSV, version 2.8"
```
