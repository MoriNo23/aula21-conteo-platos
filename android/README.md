# App Android — Aula21 Cierre

App Android nativa (Kotlin + Jetpack Compose + SQLite) para el cierre diario de
platos. Offline, sin backend ni cuenta.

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
- `MainViewModel.kt`: carga datos y guarda cierres/personal fuera del hilo UI.
- `ui/`: pantallas Compose y tema.

## Base de datos

```text
persona(id, nombre UNIQUE, rol, estado, alias)
cierre(id, fecha_hora_real, fecha_efectiva, total_platos)
cierre_linea(id, cierre_id FK, persona_id, persona_nombre, platos)
```

`persona_nombre` se guarda como foto del momento: si luego renombras o
desactivas a alguien, el historial no cambia.

## Pendiente (v1.1)

- Requisición de insumos (conteo anterior/actual, variación, ⚠️ PEDIR).
- Respaldo/exportación CSV o JSON.
- Distribución fuera del teléfono (APK firmado de release).
