package com.aula21.control.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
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
    fun `la migracion v1 a v13 conserva cierres y lineas`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()
        val cierres = repo.cierres()

        assertEquals(13, repo.readableDatabase.version)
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
    fun `la migracion v1 a v13 agrega es_pseudo y retira la tabla de sincronizacion`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()

        assertTrue(columnas(repo, "persona").contains("es_pseudo"))
        assertTrue(columnas(repo, "cierre").containsAll(setOf("encargado", "estado")))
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
    fun `la migracion v11 a v13 retira la columna muerta y conserva cierres lineas y auditoria`() {
        crearBaseDatosV11()

        val repo = abrirRepositorio()

        assertEquals(13, repo.readableDatabase.version)
        assertFalse(columnas(repo, "cierre").contains("sincronizado"))
        assertEquals(2, filas(repo, "cierre_linea"))
        assertEquals(1, filas(repo, "cierre_auditoria"))
        val cierre = repo.cierres().single()
        assertEquals(9, cierre.totalPlatos)
        assertEquals(listOf(4, 5), cierre.lineas.map { it.platos })
        assertEquals(3, repo.auditoriaCierre(cierre.id).single().valorAnterior)
    }

    @Test
    fun `reiniciar cierres deja lapidas y conserva las lineas`() {
        crearBaseDatosV11()

        val repo = abrirRepositorio()
        repo.reiniciarCierres()

        assertTrue(repo.cierres().isEmpty())
        assertEquals(1, filas(repo, "cierre"))
        assertEquals(2, filas(repo, "cierre_linea"))
        repo.readableDatabase.rawQuery("SELECT borrado FROM cierre", null).use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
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

    private fun filas(repo: Repositorio, tabla: String): Int {
        return repo.readableDatabase.rawQuery("SELECT COUNT(*) FROM $tabla", null).use { c ->
            c.moveToFirst()
            c.getInt(0)
        }
    }

    private fun crearBaseDatosV11() {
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
                    alias TEXT NOT NULL DEFAULT '',
                    es_pseudo INTEGER NOT NULL DEFAULT 0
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
                    sincronizado INTEGER NOT NULL DEFAULT 0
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

            db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Ana")
                put("rol", "Mesero")
                put("estado", "Activo")
                put("alias", "")
            })
            db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Beto")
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
                put("platos", 4)
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", 2)
                put("persona_nombre", "Beto")
                put("platos", 5)
            })
            db.insertOrThrow("cierre_auditoria", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", 1)
                put("valor_anterior", 3)
                put("autor", "manual")
                put("momento", "2026-11-22T18:40")
            })
            db.version = 11
        } finally {
            db.close()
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

    private fun crearBaseDatosV12() {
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
                    alias TEXT NOT NULL DEFAULT '',
                    es_pseudo INTEGER NOT NULL DEFAULT 0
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
                    estado TEXT NOT NULL DEFAULT 'contado'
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
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", 1)
                put("persona_nombre", "Ana")
                put("platos", 9)
            })
            db.version = 12
        } finally {
            db.close()
        }
    }

    @Test
    fun `las filas con borrado uno no aparecen en las listas`() {
        val repo = abrirRepositorio()
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(1L, "Ana", 4)))
        repo.writableDatabase.execSQL("UPDATE cierre SET borrado = 1")

        assertTrue(repo.cierres().isEmpty())
    }

    @Test
    fun `la migracion deja la base del dueño en la cola para la carga inicial`() {
        crearBaseDatosV12()

        val repo = abrirRepositorio()

        val cola = repo.cambiosPendientes()
        assertEquals(2, cola.size)
        assertEquals(1, cola.count { it.entidad == "persona" })
        val cierre = JSONObject(cola.first { it.entidad == "cierre" }.payload)
        assertTrue(cierre.isNull("base_rev"))
        assertEquals(9, cierre.getJSONObject("datos").getInt("total_platos"))
        assertEquals(1, cierre.getJSONObject("datos").getJSONArray("lineas").length())
    }

    @Test
    fun `guardar una persona encola su cambio`() {
        val repo = abrirRepositorio()
        val persona = repo.personas().first { it.nombre == "María" }

        repo.guardarPersona(persona.copy(estado = "Inactivo"))

        val cambio = JSONObject(repo.cambiosPendientes().single().payload)
        assertEquals("persona", cambio.getString("entidad"))
        assertEquals("Inactivo", cambio.getJSONObject("datos").getString("estado"))
        assertEquals(0, cambio.getJSONObject("datos").getInt("es_pseudo"))
    }

    @Test
    fun `reiniciar cierres deja lapidas y encola los borrados`() {
        val repo = abrirRepositorio()
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(1L, "Ana", 4)))
        repo.guardarCierre(LocalDateTime.of(2026, 12, 4, 18, 30), listOf(CierreLinea(1L, "Ana", 2)))

        repo.reiniciarCierres()

        assertTrue(repo.cierres().isEmpty())
        assertEquals(2, filas(repo, "cierre"))
        val cola = repo.cambiosPendientes()
        assertEquals(2, cola.size)
        assertTrue(cola.all { it.operacion == "borrado" })
        assertTrue(cola.all { JSONObject(it.payload).getBoolean("borrado") })
    }

    @Test
    fun `guardar un cierre encola el cambio con el payload del servidor`() {
        val repo = abrirRepositorio()
        val ana = repo.personas().first { it.nombre == "María" }
        val cierreId = repo.guardarCierre(
            LocalDateTime.of(2026, 12, 3, 18, 30),
            listOf(CierreLinea(ana.id, ana.nombre, 4)),
        )

        val cola = repo.cambiosPendientes()
        assertEquals(1, cola.size)
        val cambio = JSONObject(cola.single().payload)
        assertEquals("cierre", cambio.getString("entidad"))
        assertEquals(repo.cierres().first { it.id == cierreId }.uuid, cambio.getString("uuid"))
        assertTrue(cambio.isNull("base_rev"))
        assertFalse(cambio.getBoolean("borrado"))
        val datos = cambio.getJSONObject("datos")
        assertEquals(4, datos.getInt("total_platos"))
        assertEquals(ana.uuid, datos.getJSONArray("lineas").getJSONObject(0).getString("persona_uuid"))
    }

    @Test
    fun `una base nueva siembra el personal con uuid y rev cero`() {
        val repo = abrirRepositorio()

        val personas = repo.personas()
        assertTrue(personas.isNotEmpty())
        assertTrue(personas.all { it.uuid.isNotBlank() })
        assertTrue(personas.all { it.rev == 0 })
        assertTrue(personas.all { !it.borrado })
    }

    @Test
    fun `la migracion v12 a v13 conserva los datos y agrega las columnas de sincronizacion`() {
        crearBaseDatosV12()

        val repo = abrirRepositorio()

        assertEquals(13, repo.readableDatabase.version)
        val cierre = repo.cierres().single()
        assertEquals(9, cierre.totalPlatos)
        assertEquals("Ana", cierre.lineas.single().nombre)
        assertEquals(9, cierre.lineas.single().platos)
        assertTrue(cierre.uuid.isNotBlank())
        assertEquals(0, cierre.rev)
        assertTrue(columnas(repo, "persona").containsAll(setOf("uuid", "rev", "actualizado_en", "borrado")))
        assertTrue(columnas(repo, "cierre").containsAll(setOf("uuid", "rev", "actualizado_en", "borrado")))
    }
}
