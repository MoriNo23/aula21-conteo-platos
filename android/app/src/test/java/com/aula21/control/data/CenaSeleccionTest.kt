package com.aula21.control.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDate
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
        assertEquals(9, cierres.single().totalPlatos)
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

        assertEquals(4, repo.readableDatabase.version)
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
    fun `sin turno cargado no hay cena`() {
        val repo = abrirRepositorio()
        assertTrue(repo.cenaSeleccion(LocalDate.of(2026, 11, 27)).isEmpty())
    }

    @Test
    fun `cena siembra solo el turno y excluye administracion`() {
        val repo = abrirRepositorio()
        val dia = LocalDate.of(2026, 11, 27)
        val personas = repo.personas()
        val idAdmin = personas.first { it.nombre == "administración" }.id
        val idTurno = personas.first { it.nombre != "administración" }.id
        repo.marcarTurno(dia, idAdmin, true)
        repo.marcarTurno(dia, idTurno, true)

        val seleccion = repo.cenaSeleccion(dia)

        assertEquals(listOf(idTurno), seleccion.map { it.personaId })
        assertTrue(seleccion.all { it.incluida })
    }

    @Test
    fun `agregar persona al turno la hace aparecer y desmarcar no altera otro dia`() {
        val repo = abrirRepositorio()
        val hoy = LocalDate.of(2026, 11, 27)
        val ayer = hoy.minusDays(1)
        val id = repo.personas().first { it.nombre != "administración" }.id
        repo.marcarTurno(hoy, id, true)
        repo.marcarTurno(ayer, id, true)
        repo.marcarCena(hoy, id, false)

        assertTrue(repo.cenaSeleccion(hoy).single { it.personaId == id }.incluida.not())
        assertTrue(repo.cenaSeleccion(ayer).single { it.personaId == id }.incluida)
    }

    @Test
    fun `reincorporar al turno despues de desmarcar en cena lo incluye`() {
        val repo = abrirRepositorio()
        val dia = LocalDate.of(2026, 11, 27)
        val id = repo.personas().first { it.nombre != "administración" }.id
        repo.marcarTurno(dia, id, true)
        assertTrue(repo.cenaSeleccion(dia).single { it.personaId == id }.incluida)

        repo.marcarCena(dia, id, false)
        assertFalse(repo.cenaSeleccion(dia).single { it.personaId == id }.incluida)

        repo.marcarTurno(dia, id, false)
        repo.marcarTurno(dia, id, true)

        assertTrue(repo.cenaSeleccion(dia).single { it.personaId == id }.incluida)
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
