# Alta manual de cierre en día de descanso Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Permitir cargar desde Historial un cierre hecho por terceros en día de descanso, con fecha obligatoria, medalla de bronce y opción de guardar sin generar copy.

**Architecture:** Se reutiliza el modelo de datos y el generador de WhatsApp existentes. El formulario vivo en `HistorialScreen` pasa fecha y líneas al `MainViewModel`, que llama al repositorio con `fecha_efectiva` explícita; el callback de compartir es opcional, así que el mismo guardado sirve con o sin copy.

**Tech Stack:** Kotlin, Jetpack Compose, `SQLiteOpenHelper`, JUnit (`kotlin.test`), Gradle wrapper, Python (`numpy`, `sympy`, `Fraction`) para el oracle.

**Spec:** `docs/superpowers/specs/2026-11-27-dia-descanso-design.md`

## Global Constraints

- JDK 21: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`; comandos Gradle desde `android/` con `./gradlew`.
- `compileSdk 35`, `targetSdk 35`, `minSdk 26`.
- Copy exacto de `textoCierre`: `📊 REPORTE DE CIERRE — AULA 21`, `🗓️ FECHA: <fecha>`, `Venta total del día: N platos 👥`, `CONTEO FINAL DE PLATOS VENDIDOS`, líneas `<medalla> <nombre> : N plato(s)`.
- Medallas: `medalla(1)="🥇"`, `medalla(2)="🥈"`, `medalla(3)="🥉"`, `medalla(4+)="🏅"`.
- Orden: platos descendente; empate por `nombre.lowercase()`.
- Personal del formulario: solo `rol == "Mesero" && estado == "Activo"`.
- BD: sin cambio de esquema ni de versión (`aula21.db` sigue en v1).
- UI en español; fecha en `yyyy-MM-dd`; sin parser del copy de WhatsApp.

## Review Focus

- Fecha vacía: debe mostrar error y no guardar. Test: comprobación en el smoke de Task 4.
- Fecha inválida (`2026-13-40`): debe mostrar error sin crashear. Test: smoke de Task 4.
- Copy ya enviado (`No generar copy` marcado): no se abre chooser, pero el cierra se guarda y suma. Test: smoke de Task 4.
- Todos los platos en 0: error `Ingresa al menos un plato`, sin guardar. Test: smoke de Task 4.
- 3.º puesto en un cierre ya guardado: al reenviar desde Historial debe salir `🥉`. Test: `CalculosTest` en Task 1 y preview en smoke de Task 4.

---

### Task 1: Medalla de bronce en el copy

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/domain/Calculos.kt:43-47`
- Modify: `android/app/src/test/java/com/aula21/control/domain/CalculosTest.kt`
- Modify: `tests/test_app_math.py`

**Interfaces:**
- Consumes: nada.
- Produces: `medalla(puesto: Int): String` con los cuatro valores exactos de Global Constraints.

- [ ] **Step 1: Escribir el test que falla**

En `CalculosTest.kt` añadir:

```kotlin
@Test
fun medalla de bronce es tercero y trofeo desde cuarto() {
    assertEquals("🥉", medalla(3))
    assertEquals("🏅", medalla(4))
}
```

En `tests/test_app_math.py`, cambiar `medalla` por `{0: "🥇", 1: "🥈", 2: "🥉"}.get(puesto, "🏅")` y actualizar la línea del tercer puesto en `esperado` a `🥉`. El fixture externo `/tmp/opencode/app-report.txt` quedará viejo; se regenera en Task 4.

- [ ] **Step 2: Verificar que falla**

Run: `cd android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain`
Expected: FAIL en `medalla de bronce es tercero y trofeo desde cuarto`.

- [ ] **Step 3: Implementar `medalla`**

En `Calculos.kt`, añadir el caso `3 -> "🥉"` al `when` existente; dejar `else -> "🏅"`.

- [ ] **Step 4: Verificar que pasa**

Run: `cd android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain`
Expected: BUILD SUCCESSFUL, `failures="0"`.
Run: `python3 tests/test_app_math.py`
Expected: `MATH_OK`.

- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/aula21/control/domain/Calculos.kt android/app/src/test/java/com/aula21/control/domain/CalculosTest.kt tests/test_app_math.py
git commit -m "fix(app): medalla de bronce para el tercer puesto"
```

---

### Task 2: Fecha efectiva explícita en el repositorio

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/data/Repositorio.kt:95-128`

**Interfaces:**
- Consumes: `fechaEfectiva(real)` de `Calculos.kt`.
- Produces: `fun guardarCierre(real: LocalDateTime, lineas: List<CierreLinea>, fechaTurno: LocalDate? = null): Long`.

- [ ] **Step 1: Confirmar llamadores**

Run: `rg -n "guardarCierre\(" android/app/src/main/java`
Expected: solo `MainViewModel.guardarCierre` y la propia declaración. La firma con valor por defecto los mantiene compatibles.

- [ ] **Step 2: Cambiar la firma**

Añadir el parámetro `fechaTurno: LocalDate? = null` y usar `fechaTurno ?: fechaEfectiva(real)` en el `put("fecha_efectiva", ...)`. No tocar el esquema ni el número de versión.

- [ ] **Step 3: Verificar compilación**

Run: `cd android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:compileDebugKotlin --no-daemon --console=plain`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add android/app/src/main/java/com/aula21/control/data/Repositorio.kt
git commit -m "refactor(data): permitir fecha de turno explicita al guardar"
```

---

### Task 3: Acción de guardado manual en el ViewModel

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/MainViewModel.kt`

**Interfaces:**
- Consumes: `repositorio.guardarCierre(real, lineas, fechaTurno)` de Task 2; `textoCierre(fecha, lineas)`.
- Produces: `fun guardarCierreManual(fecha: LocalDate, lineas: List<LineaConteo>, alCompartir: ((String) -> Unit)?)`.

- [ ] **Step 1: Implementar la acción**

Añadir `guardarCierreManual`: `real = LocalDateTime.now()`; en `Dispatchers.IO` llamar a `repositorio.guardarCierre(real, lineas.map { CierreLinea(...) }, fecha)`; luego `cargarTodo()`, `mensaje = "Cierre guardado"` y `alCompartir?.invoke(textoCierre(fecha, lineas))`. En `catch`, `mensaje = "No se pudo guardar: ..."` igual que `guardarCierre`. El callback `null` significa "no generar copy".

- [ ] **Step 2: Verificar compilación**

Run: `cd android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:compileDebugKotlin --no-daemon --console=plain`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/aula21/control/MainViewModel.kt
git commit -m "feat(app): guardar cierre manual con fecha elegida"
```

---

### Task 4: Formulario en Historial y verificación end-to-end

**Files:**
- Modify: `android/app/src/main/java/com/aula21/control/ui/HistorialScreen.kt:37-114`
- Modify: `README.md`

**Interfaces:**
- Consumes: `vm.personas`, `vm.cierres`, `vm.guardarCierreManual(fecha, lineas, alCompartir)` y `compartirArchivo`/`compartirTexto` de `ui/App.kt` (usar el mismo patrón `Intent.ACTION_SEND` ya presente en `Aula21App`).
- Produces: botón `Agregar cierre de descanso` y diálogo funcional.

- [ ] **Step 1: Añadir estado y botón**

En `HistorialScreen`, justo después de los `ResumenCard`, añadir un `Button` con texto `Agregar cierre de descanso` que abra el diálogo. Estado: `fechaTexto: String`, `conteosManuales: mutableStateMapOf<Long, String>`, `sinCopy: Boolean`, `error: String?`. Parsear con `runCatching { LocalDate.parse(fechaTexto) }.getOrNull()`.

- [ ] **Step 2: Diálogo con validación**

`AlertDialog` con: campo `Fecha del turno` (placeholder `yyyy-MM-dd`, `KeyboardType.Date`); una `OutlinedTextField` numérica por mesero activo (`rol == "Mesero" && estado == "Activo"`), con `valor.filter { it.isDigit() }.take(3)`; casilla `No generar copy (ya lo envié a WhatsApp)`; texto de error visible. Validaciones, en este orden: vacío → `Escribe la fecha del turno`; inválida → `Usa el formato yyyy-MM-dd`; total 0 → `Ingresa al menos un plato`. Solo se llama a `vm.guardarCierreManual` si pasan todas.

- [ ] **Step 3: Copy condicional**

Si `!sinCopy`, mostrar `SelectionContainer` con `textoCierre(fecha!!, lineas)` y el botón `Guardar y compartir` pasando el callback que abre el chooser de texto. Si `sinCopy`, ocultar la vista previa y mostrar el botón `Solo guardar` pasando `null`. Al guardar, cerrar el diálogo.

- [ ] **Step 4: Verificar compilación y APK**

Run: `cd android && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon --console=plain`
Expected: BUILD SUCCESSFUL, `failures="0"`.

- [ ] **Step 5: Smoke en emulador**

Iniciar emulador `athena-smoke` (systemd-run unit `aula21-emulator`), `adb install -r app/build/outputs/apk/debug/app-debug.apk`, abrir `com.aula21.control/.MainActivity`, ir a Historial. Con `adb shell uiautomator dump` comprobar, en este orden:

1. Tocar `Agregar cierre de descanso`, dejar fecha vacía, tocar guardar → aparece `Escribe la fecha del turno`; `select count(*) from cierre` vía `run-as com.aula21.control sqlite3 databases/aula21.db` no aumenta.
2. Escribir `2026-13-40` → aparece `Usa el formato yyyy-MM-dd`, sin crashear.
3. Escribir `2026-11-20`, dejar todos los platos en 0 → aparece `Ingresa al menos un plato`.
4. Cargar María 11, lyceth 9, Sergio 6 → la vista previa muestra `🥉` en la tercera línea.
5. Marcar `No generar copy`, tocar `Solo guardar` → **no** aparece chooser; la BD tiene una fila con `fecha_efectiva='2026-11-20'` y `total_platos=26`.
6. Repetir sin marcar la casilla con fecha `2026-11-21` → aparece el chooser "Compartir reporte" y la BD tiene una segunda fila con `total_platos=26`.

- [ ] **Step 6: Oracle y documentación**

Capturar el texto del chooser del paso 6 con `uiautomator dump` + `html.unescape` a `/tmp/opencode/app-report.txt` y ejecutar `python3 tests/test_app_math.py /tmp/opencode/app-report.txt`; expected: `APP_OK` y `MATH_OK` (el fixture viejo ya no sirve porque el tercer puesto ahora es `🥉`). En `README.md`, añadir el botón nuevo a la fila `Historial` y el cambio de medallas.

- [ ] **Step 7: Commit**

```bash
git add android/app/src/main/java/com/aula21/control/ui/HistorialScreen.kt README.md
git commit -m "feat(historial): alta manual de cierre con opcion sin copy"
```
