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
    fun `la migracion v1 a v11 conserva cierres y lineas`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()
        val cierres = repo.cierres()

        assertEquals(11, repo.readableDatabase.version)
        assertEquals(1, cierres.size)
        assertEquals(LocalDateTime.of(2026, 11, 22, 18, 30), cierres.single().fechaHoraReal)
        assertEquals(LocalDate.of(2026, 11, 22), cierres.single().fechaEfectiva)
        assertEquals(9, cierres.single().totalPlatos)
        assertEquals("Ana", cierres.single().lineas.single().nombre)
        assertEquals(9, cierres.single().lineas.single().platos)
        assertEquals("", cierres.single().encargado)
        assertEquals("contado", cierres.single().estado)
    }

    @Test
    fun `la migracion v1 a v11 agrega es_pseudo y retira la tabla de sincronizacion`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()

        assertTrue(columnas(repo, "persona").contains("es_pseudo"))
        assertTrue(columnas(repo, "cierre").containsAll(setOf("encargado", "estado", "sincronizado")))
        assertTrue(columnas(repo, "cierre_auditoria").containsAll(setOf("autor", "momento", "valor_anterior")))
        assertFalse(contieneTabla(repo, "operacion_sincronizacion"))
    }

    @Test
    fun `administracion se marca como pseudousuario`() {
        val repo = abrirRepositorio()

        val pseudos = repo.readableDatabase.rawQuery(
            "SELECT nombre FROM persona WHERE es_pseudo = 1",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

        assertEquals(listOf("administración"), pseudos)
        assertFalse(repo.personas().first { it.nombre == "María" }.esPseudo)
    }

    @Test
    fun `una base nueva no crea la tabla de sincronizacion`() {
        val repo = abrirRepositorio()

        assertFalse(contieneTabla(repo, "operacion_sincronizacion"))
    }

    @Test
    fun `guardar cierre deja sincronizado en cero`() {
        val repo = abrirRepositorio()

        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
        )

        repo.readableDatabase.rawQuery(
            "SELECT sincronizado FROM cierre",
            null,
        ).use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
    }

    @Test
    fun `corregir cierre conserva la fila y guarda la auditoria de los valores anteriores`() {
        val repo = abrirRepositorio()
        val real = LocalDateTime.of(2026, 11, 22, 18, 30)
        val id = repo.guardarCierre(
            real,
            listOf(CierreLinea(7, "Ana", 9), CierreLinea(8, "Beto", 3)),
        )

        val corregido = repo.guardarCierre(
            real.plusMinutes(10),
            listOf(CierreLinea(7, "Ana", 12)),
            fechaTurno = LocalDate.of(2026, 11, 22),
            cierreId = id,
            estado = "corregido",
        )

        assertEquals(id, corregido)
        assertEquals(1, repo.cierres().size)
        val cierre = repo.cierres().single()
        assertEquals(12, cierre.totalPlatos)
        assertEquals("Ana", cierre.lineas.single().nombre)
        assertEquals("corregido", cierre.estado)
        val auditoria = repo.auditoriaCierre(id)
        assertEquals(2, auditoria.size)
        assertEquals(9, auditoria.single { it.personaId == 7L }.valorAnterior)
        assertEquals(3, auditoria.single { it.personaId == 8L }.valorAnterior)
        assertEquals("manual", auditoria.single { it.personaId == 7L }.autor)
    }

    @Test
    fun `un cierre normal queda visible en historial`() {
        val repo = abrirRepositorio()

        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
        )

        val cierre = repo.cierres().single()
        assertEquals(LocalDate.of(2026, 11, 22), cierre.fechaEfectiva)
        assertEquals(9, cierre.totalPlatos)
    }

    @Test
    fun `un cierre manual queda visible en historial`() {
        val repo = abrirRepositorio()

        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(7, "Ana", 9)),
            fechaTurno = LocalDate.of(2026, 11, 15),
        )

        assertEquals(LocalDate.of(2026, 11, 15), repo.cierres().single().fechaEfectiva)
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

    private fun contieneTabla(repo: Repositorio, tabla: String): Boolean {
        return repo.readableDatabase.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(tabla),
        ).use { it.moveToFirst() }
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
