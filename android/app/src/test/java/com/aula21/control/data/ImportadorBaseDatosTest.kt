package com.aula21.control.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportadorBaseDatosTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repositorio: Repositorio
    private lateinit var importador: ImportadorBaseDatos
    private val archivosTemporales = mutableListOf<File>()

    @Before
    fun setUp() {
        limpiarArchivos()
        repositorio = Repositorio(context)
        importador = ImportadorBaseDatos(context)
    }

    @After
    fun tearDown() {
        repositorio.close()
        limpiarArchivos()
    }

    @Test
    fun `importa un respaldo v1 y lo migra a v2 sin perder datos`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 1)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals("Ana importada", repositorio.personas().single().nombre)
        val cierre = repositorio.cierres().single()
        assertEquals(9, cierre.totalPlatos)
        assertEquals("Ana importada", cierre.lineas.single().nombre)
        assertTrue(contieneTabla(repositorio, "cierre_auditoria"))
        assertFalse(contieneTabla(repositorio, "operacion_sincronizacion"))
    }

    @Test
    fun `importa un respaldo v2 conservando sus datos`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 2)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals("Ana importada", repositorio.personas().single().nombre)
        assertEquals(9, repositorio.cierres().single().totalPlatos)
        assertTrue(contieneTabla(repositorio, "cierre_auditoria"))
        assertFalse(contieneTabla(repositorio, "operacion_sincronizacion"))
    }

    @Test
    fun `rechaza un archivo invalido y conserva la base actual`() {
        crearDatosActuales()
        val invalido = archivoTemporal("invalido.db").apply { writeText("no soy SQLite") }

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(invalido, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("SQLite"))
        assertEquals(
            "Personal actual",
            repositorio.personas().single { it.nombre == "Personal actual" }.nombre,
        )
        assertEquals(3, repositorio.cierres().single().totalPlatos)
        assertFalse(archivoBaseDatos().resolveSibling("aula21.db.bak").exists())
    }

    @Test
    fun `rechaza un archivo mayor de 100 MB y conserva la base actual`() {
        crearDatosActuales()
        val demasiadoGrande = archivoTemporal("demasiado-grande.db")
        RandomAccessFile(demasiadoGrande, "rw").use { archivo ->
            archivo.setLength(ImportadorBaseDatos.MAX_SIZE_BYTES + 1)
        }

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(demasiadoGrande, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("100 MB"))
        assertEquals(
            "Personal actual",
            repositorio.personas().single { it.nombre == "Personal actual" }.nombre,
        )
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `rechaza una base sin las tablas requeridas y conserva la base actual`() {
        crearDatosActuales()
        val incompleta = archivoTemporal("incompleta.db")
        val db = SQLiteDatabase.openOrCreateDatabase(incompleta, null)
        try {
            db.execSQL("CREATE TABLE otro (id INTEGER PRIMARY KEY)")
            db.version = 1
        } finally {
            db.close()
        }

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(incompleta, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("tablas requeridas"))
        assertEquals(
            "Personal actual",
            repositorio.personas().single { it.nombre == "Personal actual" }.nombre,
        )
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `rechaza un respaldo v2 sin las tablas de sincronizacion`() {
        crearDatosActuales()
        val incompleto = crearRespaldo(version = 2, conTablasV2 = false)

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(incompleto, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("tablas requeridas"))
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `importa un respaldo v10 con es_pseudo`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 10)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals("Ana importada", repositorio.personas().single().nombre)
        assertEquals(9, repositorio.cierres().single().totalPlatos)
        assertTrue(columnas(repositorio, "persona").contains("es_pseudo"))
    }

    @Test
    fun `importa un respaldo v10 sin las tablas de sincronizacion`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 10, conTablasV2 = false)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals(9, repositorio.cierres().single().totalPlatos)
        assertFalse(contieneTabla(repositorio, "operacion_sincronizacion"))
    }

    @Test
    fun `importa un respaldo v11 y lo migra a v13 sin la columna muerta`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 11)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals(9, repositorio.cierres().single().totalPlatos)
        assertFalse(columnas(repositorio, "cierre").contains("sincronizado"))
    }

    @Test
    fun `rechaza un respaldo v10 sin es_pseudo y conserva la base actual`() {
        crearDatosActuales()
        val incompleto = crearRespaldo(version = 10, conEsPseudo = false)

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(incompleto, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("es_pseudo"))
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `rechaza una version futura y conserva la base actual`() {
        crearDatosActuales()
        val futuro = crearRespaldo(version = 16)

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(futuro, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("Actualiza la app"))
        assertEquals(
            "Personal actual",
            repositorio.personas().single { it.nombre == "Personal actual" }.nombre,
        )
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `importa el respaldo de la version actual`() {
        crearDatosActuales()
        val origen = archivoTemporal("respaldo-actual.db")
        // El respaldo es una copia del archivo vivo de la base.
        repositorio.close()
        repositorio.archivoBaseDatos().copyTo(origen, overwrite = true)
        repositorio = Repositorio(context)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals("Personal actual", repositorio.personas().single { it.nombre == "Personal actual" }.nombre)
        assertEquals(3, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `rechaza un respaldo v14 sin la tabla turno`() {
        crearDatosActuales()
        val origen = archivoTemporal("respaldo-v14-sin-turno.db")
        repositorio.close()
        repositorio.archivoBaseDatos().copyTo(origen, overwrite = true)
        SQLiteDatabase.openOrCreateDatabase(origen, null).use { db ->
            db.execSQL("DROP TABLE turno")
            db.execSQL("PRAGMA user_version = 14")
        }
        repositorio = Repositorio(context)

        val error = assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(origen, repositorio)
        }

        assertTrue(error.message.orEmpty().contains("turno"))
    }

    @Test
    fun `importa un respaldo v13 exportado por la version anterior`() {
        crearDatosActuales()
        val origen = archivoTemporal("respaldo-v13-real.db")
        // Un respaldo de la 2.6: esquema v14 menos la tabla turno, con user_version 13.
        repositorio.close()
        repositorio.archivoBaseDatos().copyTo(origen, overwrite = true)
        SQLiteDatabase.openOrCreateDatabase(origen, null).use { db ->
            db.execSQL("DROP TABLE turno")
            db.execSQL("PRAGMA user_version = 13")
        }
        repositorio = Repositorio(context)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertTrue(contieneTabla(repositorio, "turno"))
        assertEquals(3, repositorio.cierres().single().totalPlatos)
        assertEquals("Personal actual", repositorio.cierres().single().lineas.single().nombre)
    }

    @Test
    fun `importa un respaldo v3 y lo migra a v4 con turno_dia`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 3)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertTrue(contieneTabla(repositorio, "turno_dia"))
        assertEquals(9, repositorio.cierres().single().totalPlatos)
    }

    @Test
    fun `importa un respaldo v4 y convierte sus turnos a v5`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 4)

        repositorio = importador.importar(origen, repositorio)

        assertEquals(15, repositorio.readableDatabase.version)
        assertEquals(9, repositorio.cierres().single().totalPlatos)
        val yovanka = repositorio.personas().first { it.nombre == "Yovanka" }.id
        assertTrue(yovanka !in repositorio.turnoSemana()[1].orEmpty())
    }

    @Test
    fun `conserva un respaldo bak de la base anterior y elimina old`() {
        crearDatosActuales()
        val origen = crearRespaldo(version = 2)

        repositorio = importador.importar(origen, repositorio)

        val respaldo = archivoBaseDatos().resolveSibling("aula21.db.bak")
        val viejo = archivoBaseDatos().resolveSibling("aula21.db.old")
        val temporal = archivoBaseDatos().resolveSibling("aula21.db.tmp")
        assertTrue(respaldo.exists())
        assertFalse(viejo.exists())
        assertFalse(temporal.exists())
        SQLiteDatabase.openDatabase(respaldo.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery(
                "SELECT COUNT(*) FROM persona WHERE nombre = ?",
                arrayOf("Personal actual"),
            ).use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
        }
    }

    @Test
    fun `restaura la base anterior si falla la migracion importada`() {
        crearDatosActuales()
        val incompatible = crearRespaldo(version = 1, conColumnaEncargado = true)

        assertThrows(ImportacionBaseDatosException::class.java) {
            importador.importar(incompatible, repositorio)
        }

        repositorio = Repositorio(context)
        assertEquals(
            "Personal actual",
            repositorio.personas().single { it.nombre == "Personal actual" }.nombre,
        )
        assertEquals(3, repositorio.cierres().single().totalPlatos)
        assertFalse(archivoBaseDatos().resolveSibling("aula21.db.old").exists())
    }

    private fun crearDatosActuales() {
        repositorio.guardarPersona(
            Persona(nombre = "Personal actual", rol = "Mesero", estado = "Activo"),
        )
        repositorio.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(1, "Personal actual", 3)),
        )
    }

    private fun crearRespaldo(
        version: Int,
        conColumnaEncargado: Boolean = false,
        conTablasV2: Boolean = true,
        conEsPseudo: Boolean = true,
    ): File {
        val archivo = archivoTemporal("respaldo-v$version.db")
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
            if (conColumnaEncargado || version >= 2) {
                db.execSQL("ALTER TABLE cierre ADD COLUMN encargado TEXT NOT NULL DEFAULT ''")
            }
            if (version >= 2) {
                db.execSQL("ALTER TABLE cierre ADD COLUMN estado TEXT NOT NULL DEFAULT 'contado'")
                db.execSQL("ALTER TABLE cierre ADD COLUMN sincronizado INTEGER NOT NULL DEFAULT 1")
                if (conTablasV2) {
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
                }
            }

            if (version >= 3) {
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
            }

            if (version >= 4) {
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
            }
            if (version >= 5) {
                db.execSQL(
                    """
                    CREATE TABLE turno_semana (
                        dia_semana INTEGER NOT NULL CHECK (dia_semana BETWEEN 1 AND 7),
                        persona_id INTEGER NOT NULL,
                        PRIMARY KEY (dia_semana, persona_id),
                        FOREIGN KEY (persona_id) REFERENCES persona(id)
                    )
                    """.trimIndent(),
                )
            }
            if (version >= 10 && conEsPseudo) {
                db.execSQL("ALTER TABLE persona ADD COLUMN es_pseudo INTEGER NOT NULL DEFAULT 0")
            }

            val personaId = db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Ana importada")
                put("rol", "Mesero")
                put("estado", "Activo")
                put("alias", "")
            })
            val cierreId = db.insertOrThrow("cierre", null, ContentValues().apply {
                put("fecha_hora_real", "2026-11-22T18:30")
                put("fecha_efectiva", "2026-11-22")
                put("total_platos", 9)
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", personaId)
                put("persona_nombre", "Ana importada")
                put("platos", 9)
            })
            if (version == 4) {
                val yovankaId = db.insertOrThrow("persona", null, ContentValues().apply {
                    put("nombre", "Yovanka")
                    put("rol", "Mantenimiento")
                    put("estado", "Activo")
                    put("alias", "")
                })
                db.insertOrThrow("turno_dia", null, ContentValues().apply {
                    put("fecha", "2026-11-30")
                    put("persona_id", yovankaId)
                })
            }
            db.version = version
        } finally {
            db.close()
        }
        return archivo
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

    private fun archivoTemporal(nombre: String): File {
        return File(context.cacheDir, nombre).also { archivosTemporales += it }
    }

    private fun archivoBaseDatos(): File = context.getDatabasePath("aula21.db")

    private fun limpiarArchivos() {
        context.deleteDatabase("aula21.db")
        val base = context.getDatabasePath("aula21.db")
        listOf("aula21.db.bak", "aula21.db.old", "aula21.db.tmp", "aula21.db.bak.tmp").forEach {
            base.resolveSibling(it).delete()
        }
        File(base.parentFile, "aula21.db-wal").delete()
        File(base.parentFile, "aula21.db-shm").delete()
        archivosTemporales.forEach { it.delete() }
        archivosTemporales.clear()
    }
}
