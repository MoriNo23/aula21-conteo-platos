package com.aula21.control.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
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
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepositorioTest {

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
    fun `la migracion v1 a v2 conserva cierres y lineas`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()
        val cierres = repo.cierres()

        assertEquals(1, cierres.size)
        assertEquals(LocalDateTime.of(2026, 11, 22, 18, 30), cierres.single().fechaHoraReal)
        assertEquals(LocalDate.of(2026, 11, 22), cierres.single().fechaEfectiva)
        assertEquals(9, cierres.single().totalPlatos)
        assertEquals(1, cierres.single().lineas.size)
        assertEquals("Ana", cierres.single().lineas.single().nombre)
        assertEquals(9, cierres.single().lineas.single().platos)
        assertEquals("", cierres.single().encargado)
        assertEquals("contado", cierres.single().estado)
        assertTrue(cierres.single().sincronizado)
    }

    @Test
    fun `la migracion v1 a v2 agrega estado encargado auditoria y cola`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()
        repo.readableDatabase.rawQuery("SELECT COUNT(*) FROM cierre", null).use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }

        assertTrue(columnas(repo, "cierre").containsAll(setOf("encargado", "estado", "sincronizado")))
        assertTrue(columnas(repo, "cierre_auditoria").containsAll(setOf("autor", "momento", "valor_anterior")))
        assertTrue(columnas(repo, "operacion_sincronizacion").containsAll(setOf("tipo", "estado", "cierre_id")))
    }

    @Test
    fun `una operacion queda pendiente y luego se marca enviada`() {
        val repo = abrirRepositorio()
        val cierreId = repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
        )

        val guardar = repo.operacionesSincronizacion().single { it.tipo == TipoOperacion.GUARDAR }
        assertEquals(EstadoOperacion.PENDIENTE, guardar.estado)
        assertEquals(cierreId, guardar.cierreId)

        val corregirId = repo.registrarOperacionPendiente(TipoOperacion.CORREGIR, cierreId)
        assertEquals(
            TipoOperacion.CORREGIR,
            repo.operacionesSincronizacion().single { it.id == corregirId }.tipo,
        )

        repo.marcarOperacionSincronizada(guardar.id)
        assertEquals(
            EstadoOperacion.ENVIADA,
            repo.operacionesSincronizacion().single { it.id == guardar.id }.estado,
        )
        assertEquals(
            EstadoOperacion.PENDIENTE,
            repo.operacionesSincronizacion().single { it.id == corregirId }.estado,
        )
        assertFalse(repo.cierres().single().sincronizado)

        repo.marcarOperacionSincronizada(corregirId)
        assertTrue(repo.operacionesSincronizacion().all { it.estado == EstadoOperacion.ENVIADA })
        assertTrue(repo.cierres().single().sincronizado)
    }

    @Test
    fun `un cierre normal queda visible en historial y pendiente`() {
        val repo = abrirRepositorio()

        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
        )

        val cierre = repo.cierres().single()
        assertEquals(LocalDate.of(2026, 11, 22), cierre.fechaEfectiva)
        assertEquals(9, cierre.totalPlatos)
        assertFalse(cierre.sincronizado)
        assertEquals(
            EstadoOperacion.PENDIENTE,
            repo.operacionesSincronizacion().single().estado,
        )
    }

    @Test
    fun `un cierre manual queda visible en historial y pendiente`() {
        val repo = abrirRepositorio()

        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
            fechaTurno = LocalDate.of(2026, 11, 15),
        )

        val cierre = repo.cierres().single()
        assertEquals(LocalDate.of(2026, 11, 15), cierre.fechaEfectiva)
        assertFalse(cierre.sincronizado)
        assertEquals(
            EstadoOperacion.PENDIENTE,
            repo.operacionesSincronizacion().single().estado,
        )
    }

    private fun abrirRepositorio(): Repositorio {
        return Repositorio(context).also { repositorio = it }
    }

    private fun columnas(repo: Repositorio, tabla: String): Set<String> {
        return repo.readableDatabase.rawQuery("PRAGMA table_info($tabla)", null).use { c ->
            buildSet {
                val indice = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) add(c.getString(indice))
            }
        }
    }

    private fun crearBaseDatosV1() {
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
                    total_platos INTEGER NOT NULL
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

            val cierreId = db.insertOrThrow("cierre", null, ContentValues().apply {
                put("fecha_hora_real", "2026-11-22T18:30")
                put("fecha_efectiva", "2026-11-22")
                put("total_platos", 9)
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", 7)
                put("persona_nombre", "Ana")
                put("platos", 9)
            })
            db.version = 1
        } finally {
            db.close()
        }
    }
}
