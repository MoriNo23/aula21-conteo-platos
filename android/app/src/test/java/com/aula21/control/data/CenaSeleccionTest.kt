package com.aula21.control.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.aula21.control.domain.fechaEfectiva
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CenaSeleccionTest {
    private val context = RuntimeEnvironment.getApplication()
    private var repositorio: Repositorio? = null

    @Before
    fun setUp() {
        context.deleteDatabase("aula21.db")
    }

    @After
    fun tearDown() {
        repositorio?.close()
        repositorio = null
        context.deleteDatabase("aula21.db")
    }

    @Test
    fun `migracion v2 a v3 crea cena_seleccion y conserva cierres y personas`() {
        crearBaseDatosV2()

        val repo = abrirRepositorio()

        val cierres = repo.cierres()
        assertEquals(1, cierres.size)
        assertEquals(9,cierres.single().totalPlatos)
        assertEquals("Ana", cierres.single().lineas.single().nombre)
        assertTrue(repo.personas().any { it.nombre == "Ana" })

        val columnas = repo.readableDatabase.rawQuery("PRAGMA table_info(cena_seleccion)", null).use { c ->
            buildSet {
                val indice = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) add(c.getString(indice))
            }
        }
        assertEquals(setOf("fecha", "persona_id", "nombre", "incluida", "registrado_en"), columnas)

        val pk = repo.readableDatabase.rawQuery("PRAGMA table_info(cena_seleccion)", null).use { c ->
            buildSet {
                val nameIdx = c.getColumnIndexOrThrow("name")
                val pkIdx = c.getColumnIndexOrThrow("pk")
                while (c.moveToNext()) {
                    if (c.getInt(pkIdx) > 0) add(c.getString(nameIdx))
                }
            }
        }
        assertEquals(setOf("fecha", "persona_id"), pk)
    }

    @Test
    fun `migracion v3 a v4 crea turno_dia y conserva cierres`() {
        crearBaseDatosV3()

        val repo = abrirRepositorio()

        assertEquals(15,repo.readableDatabase.version)
        assertEquals(1, repo.cierres().size)
        val columnas = repo.readableDatabase.rawQuery("PRAGMA table_info(turno_dia)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }
        assertEquals(setOf("fecha", "persona_id"), columnas)
    }

    @Test
    fun `marcar turno persiste y se puede desmarcar`() {
        val repo = abrirRepositorio()
        val id = repo.personas().first().id
        val dia = LocalDate.of(2026, 11, 27)

        repo.marcarTurno(dia, id, true)
        assertEquals(setOf(id), repo.turnoDelDia(dia))
        repo.marcarTurno(dia, id, false)
        assertEquals(emptySet<Long>(), repo.turnoDelDia(dia))
    }

    @Test
    fun `cena se siembra desde el patron del dia de semana`() {
        val repo = abrirRepositorio()
        val lunes = fechaDelDia(1)

        val seleccion = repo.cenaSeleccion(lunes)

        assertEquals(18, seleccion.size)
        assertEquals(12, seleccion.count { it.incluida })
    }

    @Test
    fun `cambiar el patron semanal cambia la cena de ese dia`() {
        val repo = abrirRepositorio()
        val lunes = fechaDelDia(1)
        val id = repo.personas().first { it.nombre == "Sergio" }.id

        repo.marcarTurnoSemana(1, id, false)
        assertTrue(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)
        repo.marcarTurnoSemana(1, id, true)
        assertFalse(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)
    }

    @Test
    fun `desmarcar en un dia no altera otro dia`() {
        val repo = abrirRepositorio()
        val lunes = fechaDelDia(1)
        val martes = fechaDelDia(2)
        val id = repo.personas().first { it.nombre == "María" }.id
        repo.marcarCena(lunes, id, false)

        assertFalse(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)
        assertTrue(repo.cenaSeleccion(martes).single { it.personaId == id }.incluida)
    }

    @Test
    fun `reincorporar al turno despues de desmarcar en cena lo incluye`() {
        val repo = abrirRepositorio()
        val lunes = fechaDelDia(1)
        val id = repo.personas().first { it.nombre == "Sergio" }.id
        repo.marcarTurnoSemana(1, id, true)
        assertFalse(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)

        repo.marcarCena(lunes, id, true)
        assertTrue(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)

        repo.marcarTurnoSemana(1, id, false, corte = lunes)

        assertTrue(repo.cenaSeleccion(lunes).single { it.personaId == id }.incluida)
    }

    @Test
    fun `migracion v4 a v5 convierte turnos por fecha y conserva cierres`() {
        crearBaseDatosV4()

        val migrado = abrirRepositorio()

        assertEquals(15,migrado.readableDatabase.version)
        assertEquals(1, migrado.cierres().size)
        val yovanka = migrado.personas().first { it.nombre == "Yovanka" }.id
        assertTrue(yovanka !in migrado.turnoSemana()[1].orEmpty())
    }

    @Test
    fun `reincorporar limpia el desmarcado usando la fecha de corte local`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(7)
        val id = repo.personas().first { it.nombre == "Sergio" }.id
        repo.marcarCena(dia, id, false)

        repo.marcarTurnoSemana(7, id, false, corte = dia)

        assertTrue(repo.cenaSeleccion(dia).single { it.personaId == id }.incluida)
    }

    @Test
    fun `el patron semilla coincide con el copy y excluye administracion`() {
        val repo = abrirRepositorio()
        val semanas = repo.turnoSemana()

        assertEquals(listOf(6, 7, 6, 0, 0, 0, 1), (1..7).map { semanas[it].orEmpty().size })
        val admin = repo.personas().first { it.nombre == "administración" }.id
        assertTrue((1..7).all { admin !in semanas[it].orEmpty() })
    }

    @Test
    fun `cena del domingo usa el dia 7 y respeta desmarcados`() {
        val repo = abrirRepositorio()
        val domingo = fechaDelDia(7)
        val ender = repo.personas().first { it.nombre == "Ender" }.id

        val seleccion = repo.cenaSeleccion(domingo)

        assertEquals(18, seleccion.size)
        assertEquals(17, seleccion.count { it.incluida })
        assertFalse(seleccion.single { it.personaId == ender }.incluida)

        repo.marcarTurnoSemana(7, ender, false)
        assertTrue(repo.cenaSeleccion(domingo).single { it.personaId == ender }.incluida)

        repo.marcarTurnoSemana(7, ender, true)
        assertFalse(repo.cenaSeleccion(domingo).single { it.personaId == ender }.incluida)
    }

    @Test
    fun `migracion v8 a v9 descarta selecciones viejas de cena`() {
        crearBaseDatosV5ConSeleccionVieja()
        val dia = fechaDelDia(7)

        val migrado = abrirRepositorio()

        assertEquals(15,migrado.readableDatabase.version)
        val ali = migrado.personas().first { it.nombre == "Ali" }.id
        assertTrue(migrado.cenaSeleccion(dia).single { it.personaId == ali }.incluida)
    }

    @Test
    fun `migracion v7 a v8 descarta seleccion vieja de cena`() {
        val dia = fechaDelDia(7)
        Repositorio(context).use { it.personas() }
        val archivo = context.getDatabasePath("aula21.db")
        SQLiteDatabase.openDatabase(archivo.absolutePath, null, 0).use { db ->
            val ender = db.rawQuery("SELECT id FROM persona WHERE nombre = 'Ender'", null).use { c ->
                c.moveToFirst(); c.getLong(0)
            }
            db.delete("cena_seleccion", "fecha = ?", arrayOf(dia.toString()))
            db.insertWithOnConflict(
                "cena_seleccion",
                null,
                ContentValues().apply {
                    put("fecha", dia.toString())
                    put("persona_id", ender)
                    put("nombre", "Ender")
                    put("incluida", 1)
                    put("registrado_en", "2026-11-29T10:00:00")
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.version = 7
        }

        val migrado = abrirRepositorio()

        assertEquals(15,migrado.readableDatabase.version)
        val ender = migrado.personas().first { it.nombre == "Ender" }.id
        assertFalse(migrado.cenaSeleccion(dia).single { it.personaId == ender }.incluida)
    }

    @Test
    fun `migracion v8 a v9 repone los libres del copy`() {
        Repositorio(context).use { it.personas() }
        val archivo = context.getDatabasePath("aula21.db")
        SQLiteDatabase.openDatabase(archivo.absolutePath, null, 0).use { db ->
            db.delete("turno_semana", null, null)
            db.version = 8
        }
        val dia = fechaDelDia(7)

        val migrado = abrirRepositorio()

        assertEquals(15,migrado.readableDatabase.version)
        assertEquals(1, migrado.turnoSemana()[7].orEmpty().size)
        val ender = migrado.personas().first { it.nombre == "Ender" }.id
        assertTrue(ender in migrado.turnoSemana()[7].orEmpty())
        assertEquals(17, migrado.cenaSeleccion(dia).count { it.incluida })
    }

    @Test
    fun `cena excluye al pseudousuario aunque cambie de nombre`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(7)
        repo.readableDatabase.rawQuery(
            "SELECT id FROM persona WHERE es_pseudo = 1",
            null,
        ).use { c ->
            c.moveToFirst()
            val id = c.getLong(0)
            repo.writableDatabase.update(
                "persona",
                ContentValues().apply { put("nombre", "Recepcion") },
                "id = ?",
                arrayOf(id.toString()),
            )
        }

        val nombres = repo.cenaSeleccion(dia).map { it.nombre }

        assertFalse("Recepcion" in nombres)
        assertTrue(repo.personas().any { it.nombre == "Recepcion" && it.esPseudo })
    }

    @Test
    fun `la cena incluye a administracion aunque sea pseudo`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(2)

        val admin = repo.cenaSeleccion(dia).single { it.nombre == "administración" }

        assertTrue(admin.incluida)
    }

    @Test
    fun `la cena no muestra a quien tiene turno diurno`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(2)

        val seleccion = repo.cenaSeleccion(dia)

        assertEquals("diurno", seleccion.single { it.nombre == "Sergio" }.turno)
        assertEquals("nocturno", seleccion.single { it.nombre == "Gressy" }.turno)
    }

    @Test
    fun `un turno nocturno en dia libre sigue contado como libre`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(1)
        val yelimar = repo.personas().first { it.nombre == "Yelimar" }.id

        repo.marcarTurnoSemana(1, yelimar, true)

        val fila = repo.cenaSeleccion(dia).single { it.personaId == yelimar }
        assertTrue(fila.libre)
        assertEquals("nocturno", fila.turno)
    }

    @Test
    fun `cenaSeleccion marca quien libra ese dia`() {
        val repo = abrirRepositorio()
        val dia = fechaDelDia(7)
        val ender = repo.personas().first { it.nombre == "Ender" }.id
        val maria = repo.personas().first { it.nombre == "María" }.id

        val seleccion = repo.cenaSeleccion(dia)

        assertTrue(seleccion.single { it.personaId == ender }.libre)
        assertFalse(seleccion.single { it.personaId == maria }.libre)
    }

    private fun crearBaseDatosV5ConSeleccionVieja() {
        crearBaseDatosV2()
        val archivo = context.getDatabasePath("aula21.db")
        SQLiteDatabase.openDatabase(archivo.absolutePath, null, 0).use { db ->
            db.execSQL(
                """
                CREATE TABLE cena_seleccion (
                    fecha TEXT NOT NULL, persona_id INTEGER NOT NULL, nombre TEXT NOT NULL,
                    incluida INTEGER NOT NULL, registrado_en TEXT NOT NULL,
                    PRIMARY KEY (fecha, persona_id)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE TABLE turno_dia (fecha TEXT NOT NULL, persona_id INTEGER NOT NULL, PRIMARY KEY (fecha, persona_id))",
            )
            db.execSQL(
                "CREATE TABLE turno_semana (dia_semana INTEGER NOT NULL, persona_id INTEGER NOT NULL, PRIMARY KEY (dia_semana, persona_id))",
            )
            val ali = db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Ali")
                put("rol", "Cocina")
                put("estado", "Activo")
                put("alias", "")
            })
            db.insertOrThrow("cena_seleccion", null, ContentValues().apply {
                put("fecha", fechaDelDia(7).toString())
                put("persona_id", ali)
                put("nombre", "Ali")
                put("incluida", 1)
                put("registrado_en", "2026-11-29T10:00:00")
            })
            db.version = 5
        }
    }

    private fun crearBaseDatosV4() {
        crearBaseDatosV3()
        val archivo = context.getDatabasePath("aula21.db")
        SQLiteDatabase.openDatabase(archivo.absolutePath, null, 0).use { db ->
            db.execSQL(
                """
                CREATE TABLE turno_dia (
                    fecha TEXT NOT NULL,
                    persona_id INTEGER NOT NULL,
                    PRIMARY KEY (fecha, persona_id),
                    FOREIGN KEY (persona_id) REFERENCES persona(id)
                )
                """.trimIndent(),
            )
            val id = db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Yovanka")
                put("rol", "Mantenimiento")
                put("estado", "Activo")
                put("alias", "")
            })
            db.insertOrThrow("turno_dia", null, ContentValues().apply {
                put("fecha", fechaDelDia(1).toString())
                put("persona_id", id)
            })
            db.version = 4
        }
    }

    private fun fechaDelDia(dia: Int): LocalDate {
        var fecha = fechaEfectiva(LocalDateTime.now())
        while (fecha.dayOfWeek.value != dia) fecha = fecha.plusDays(1)
        return fecha
    }

    private fun crearBaseDatosV3() {
        crearBaseDatosV2()
        val archivo = context.getDatabasePath("aula21.db")
        SQLiteDatabase.openDatabase(archivo.absolutePath, null, 0).use { db ->
            db.execSQL(
                """
                CREATE TABLE cena_seleccion (
                    fecha TEXT NOT NULL,
                    persona_id INTEGER NOT NULL,
                    nombre TEXT NOT NULL,
                    incluida INTEGER NOT NULL,
                    registrado_en TEXT NOT NULL,
                    PRIMARY KEY (fecha, persona_id),
                    FOREIGN KEY (persona_id) REFERENCES persona(id)
                )
                """.trimIndent(),
            )
            db.version = 3
        }
    }

    private fun abrirRepositorio(): Repositorio = Repositorio(context).also { repositorio = it }

    private fun crearBaseDatosV2() {
        val archivo = context.getDatabasePath("aula21.db")
        archivo.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(archivo, null)
        try {
            db.execSQL(
                """
                CREATE TABLE persona (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    nombre TEXT NOT NULL COLLATE NOCASE UNIQUE,
                    rol TEXT NOT NULL,
                    estado TEXT NOT NULL,
                    alias TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE cierre (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    fecha_hora_real TEXT NOT NULL,
                    fecha_efectiva TEXT NOT NULL,
                    total_platos INTEGER NOT NULL,
                    encargado TEXT NOT NULL DEFAULT '',
                    estado TEXT NOT NULL DEFAULT 'contado',
                    sincronizado INTEGER NOT NULL DEFAULT 1
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE cierre_linea (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    cierre_id INTEGER NOT NULL,
                    persona_id INTEGER NOT NULL,
                    persona_nombre TEXT NOT NULL,
                    platos INTEGER NOT NULL,
                    FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_cierre_fecha ON cierre(fecha_efectiva)")
            db.execSQL("CREATE INDEX idx_linea_cierre ON cierre_linea(cierre_id)")
            db.execSQL(
                """
                CREATE TABLE cierre_auditoria (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    cierre_id INTEGER NOT NULL,
                    persona_id INTEGER NOT NULL,
                    valor_anterior INTEGER NOT NULL,
                    autor TEXT NOT NULL,
                    momento TEXT NOT NULL,
                    FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_auditoria_cierre ON cierre_auditoria(cierre_id)")
            db.execSQL(
                """
                CREATE TABLE operacion_sincronizacion (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tipo TEXT NOT NULL CHECK (tipo IN ('GUARDAR', 'CORREGIR')),
                    cierre_id INTEGER NOT NULL,
                    creada_en TEXT NOT NULL,
                    estado TEXT NOT NULL DEFAULT 'PENDIENTE'
                        CHECK (estado IN ('PENDIENTE', 'ENVIADA')),
                    FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_operacion_cierre ON operacion_sincronizacion(cierre_id)")
            db.execSQL("CREATE INDEX idx_operacion_estado ON operacion_sincronizacion(estado)")

            db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Ana")
                put("rol", "Mesero")
                put("estado", "Activo")
                put("alias", "")
            })
            val cierreId = db.insertOrThrow("cierre", null, ContentValues().apply {
                put("fecha_hora_real", "2026-11-22T18:30")
                put("fecha_efectiva", "2026-11-22")
                put("total_platos", 9)
                put("encargado", "")
                put("estado", "contado")
                put("sincronizado", 1)
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", 1)
                put("persona_nombre", "Ana")
                put("platos", 9)
            })
            db.version = 2
        } finally {
            db.close()
        }
    }
}
