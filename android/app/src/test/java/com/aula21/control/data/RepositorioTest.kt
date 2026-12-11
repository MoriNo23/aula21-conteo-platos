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
    fun `el patron de libres de la v14 es el del mensaje vigente`() {
        val repo = abrirRepositorio()
        val nombres = repo.personas().associateBy { it.id }.mapValues { it.value.nombre }
        val porDia = (1..7).associateWith { dia ->
            repo.turnoSemana()[dia].orEmpty().mapNotNull { nombres[it] }.toSet()
        }

        assertEquals(15, repo.readableDatabase.version)
        assertEquals(setOf("Jeremías", "Sergio", "Jesús", "Ali", "Margarito", "Yelimar"), porDia[1])
        assertEquals(setOf("jexciel", "Yesmar", "Jesús", "Carlos", "Majo", "René", "Yovanka"), porDia[2])
        assertEquals(setOf("María", "Kelly", "Ender", "René", "Anthony", "Gressy"), porDia[3])
        assertTrue(porDia[4]!!.isEmpty())
        assertTrue(porDia[5]!!.isEmpty())
        assertTrue(porDia[6]!!.isEmpty())
        assertEquals(setOf("Ender"), porDia[7])
    }

    @Test
    fun `la migracion v14 a v15 pasa Allan y lyceth a inactivo conservando cierres`() {
        val anterior = abrirRepositorio()
        val maria = anterior.personas().first { it.nombre == "María" }
        // La semilla nueva ya no los trae: se insertan como en una base v14 real.
        anterior.guardarPersona(Persona(nombre = "Allan", rol = "Cocina", estado = "Activo"))
        anterior.guardarPersona(Persona(nombre = "lyceth", rol = "Mesero", estado = "Activo", alias = "Liseth"))
        val allanId = anterior.personas().first { it.nombre == "Allan" }.id
        anterior.writableDatabase.execSQL(
            "INSERT INTO turno (dia_semana, persona_id, tipo, manual) VALUES (1, ?, 'nocturno', 0)",
            arrayOf(allanId.toString()),
        )
        anterior.writableDatabase.execSQL(
            "INSERT INTO turno_semana (dia_semana, persona_id) VALUES (1, ?)",
            arrayOf(allanId.toString()),
        )
        anterior.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(maria.id, "María", 9)),
        )
        anterior.writableDatabase.execSQL("PRAGMA user_version = 14")
        anterior.close()
        repositorio = null

        val repo = abrirRepositorio()

        assertEquals(15, repo.readableDatabase.version)
        assertEquals("Inactivo", repo.personas().first { it.nombre == "Allan" }.estado)
        assertEquals("Inactivo", repo.personas().first { it.nombre.equals("lyceth", true) }.estado)
        assertFalse(repo.turnosDelDia(1).containsKey(allanId))
        assertFalse(repo.turnoSemana()[1].orEmpty().contains(allanId))
        assertEquals(1, repo.cierres().size)
        assertEquals(9, repo.cierres().single().totalPlatos)
    }

    @Test
    fun `la migracion v13 a v14 reescribe el patron y conserva cierres`() {
        val anterior = abrirRepositorio()
        val ana = anterior.personas().first { it.nombre == "María" }
        val sergio = anterior.personas().first { it.nombre == "Sergio" }
        anterior.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(ana.id, "María", 9)),
        )
        val db = anterior.writableDatabase
        db.execSQL("DELETE FROM turno_semana")
        db.execSQL("INSERT INTO turno_semana (dia_semana, persona_id) VALUES (4, ?)", arrayOf(sergio.id.toString()))
        db.execSQL("DROP TABLE turno")
        db.execSQL("PRAGMA user_version = 13")
        anterior.close()
        repositorio = null

        val repo = abrirRepositorio()

        assertEquals(15, repo.readableDatabase.version)
        assertEquals(1, repo.cierres().size)
        assertEquals(9, repo.cierres().single().totalPlatos)
        assertEquals("María", repo.cierres().single().lineas.single().nombre)
        assertTrue(repo.turnoSemana()[4].isNullOrEmpty())
        val lunes = repo.turnoSemana()[1].orEmpty()
        assertTrue(lunes.any { id -> repo.personas().first { it.id == id }.nombre == "Sergio" })
    }

    @Test
    fun `la tabla turno nace sembrada con diurnos y nocturnos`() {
        val repo = abrirRepositorio()
        fun tiposDe(nombre: String) = repo.readableDatabase.rawQuery(
            "SELECT t.dia_semana, t.tipo FROM turno t JOIN persona p ON p.id = t.persona_id " +
                "WHERE p.nombre = ? ORDER BY t.dia_semana",
            arrayOf(nombre),
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getInt(0), c.getString(1)) } }

        assertEquals((2..7).associateWith { "diurno" }, tiposDe("Sergio"))
        assertEquals(mapOf(1 to "diurno"), tiposDe("jexciel"))
        assertEquals(listOf(1, 3, 4, 5, 6, 7).associateWith { "diurno" }, tiposDe("Yovanka"))
        assertEquals((1..7).associateWith { "diurno" }, tiposDe("Ali"))
        assertEquals((1..7).associateWith { "diurno" }, tiposDe("René"))
        assertEquals((1..7).associateWith { "diurno" }, tiposDe("Gressy"))
        for (nombre in listOf("Yelimar", "Anthony", "Carlos")) {
            assertEquals((1..7).associateWith { "nocturno" }, tiposDe(nombre))
        }
    }

    @Test
    fun `la migracion v1 a v13 conserva cierres y lineas`() {
        crearBaseDatosV1()

        val repo = abrirRepositorio()
        val cierres = repo.cierres()

        assertEquals(15, repo.readableDatabase.version)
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

        assertEquals(15, repo.readableDatabase.version)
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

    @Test
    fun `importarPersonal deja ausentes inactivos sin tocar pseudo ni historial`() {
        val repo = abrirRepositorio()
        val maria = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(maria.id, "María", 9)),
        )

        repo.importarPersonal(
            listOf(PersonalImportado("María", "Mesero", "Activo", "", emptyMap(), emptySet()))
        )

        assertEquals("Activo", repo.personas().first { it.nombre == "María" }.estado)
        assertEquals("Inactivo", repo.personas().first { it.nombre == "Sergio" }.estado)
        val pseudo = repo.personas().first { it.esPseudo }
        assertEquals("Activo", pseudo.estado)
        assertEquals(1, repo.cierres().size)
        assertEquals(9, repo.cierres().single().totalPlatos)
    }

    @Test
    fun `importarPersonal reemplaza turnos y libres exactos`() {
        val repo = abrirRepositorio()
        val sergio = repo.personas().first { it.nombre == "Sergio" }

        repo.importarPersonal(
            listOf(PersonalImportado("Sergio", "Mesero", "Activo", "", mapOf(1 to "diurno"), setOf(2)))
        )

        assertEquals("diurno", repo.turnosDelDia(1)[sergio.id]?.tipo)
        assertFalse(repo.turnosDelDia(2).containsKey(sergio.id))
        assertTrue(repo.turnoSemana()[2].orEmpty().contains(sergio.id))
        assertFalse(repo.turnoSemana()[1].orEmpty().contains(sergio.id))
    }

    @Test
    fun `vistaPreviaPersonal lista altas y bajas sin escribir`() {
        val repo = abrirRepositorio()
        val previa = repo.vistaPreviaPersonal(
            listOf(
                PersonalImportado("María", "Mesero", "Activo", "", emptyMap(), emptySet()),
                PersonalImportado("Persona Nueva", "Cocina", "Activo", "", mapOf(1 to "nocturno"), emptySet()),
            )
        )

        assertTrue(previa.altas.contains("Persona Nueva"))
        assertTrue(previa.bajas.contains("Sergio"))
        assertFalse(repo.personas().any { it.nombre == "Persona Nueva" })
        assertEquals("Activo", repo.personas().first { it.nombre == "Sergio" }.estado)
    }

    @Test
    fun `reimportar el conteo exportado no aplica cambios ni encola`() {
        val repo = abrirRepositorio()
        val maria = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(maria.id, "María", 5)),
        )
        repo.cambiosPendientes().forEach { repo.borrarCambio(it.id) } // como ya sincronizado

        val leidos = ImportadorConteo.leer(ImportadorConteo.exportar(repo.cierres()) { id ->
            repo.personas().firstOrNull { it.id == id }?.uuid
        })
        val previa = repo.vistaPreviaConteo(leidos.cierres)

        assertTrue(previa.errores.isEmpty())
        assertEquals(1, previa.sinCambios)
        assertEquals(0, repo.importarCierres(leidos.cierres))
        assertTrue(repo.cambiosPendientes().isEmpty())
    }

    @Test
    fun `importarConteos reemplaza con auditoria y no borra ausentes`() {
        val repo = abrirRepositorio()
        val maria = repo.personas().first { it.nombre == "María" }
        val beto = repo.personas().first { it.nombre == "Sergio" }
        repo.guardarCierre(
            LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(CierreLinea(maria.id, "María", 5)),
        )
        val otroId = repo.guardarCierre(
            LocalDateTime.of(2026, 11, 21, 18, 30),
            listOf(CierreLinea(beto.id, "Sergio", 3)),
            fechaTurno = LocalDate.of(2026, 11, 21),
        )
        val original = repo.cierres().first { it.fechaEfectiva == LocalDate.of(2026, 11, 22) }
        val corregido = CierreImportado(
            uuid = original.uuid,
            fechaHoraReal = original.fechaHoraReal,
            fechaEfectiva = original.fechaEfectiva,
            encargado = original.encargado,
            estado = "corregido",
            lineas = listOf(LineaImportada("María", 8, maria.uuid)),
        )

        assertEquals(1, repo.importarCierres(listOf(corregido)))

        val actualizado = repo.cierres().first { it.id == original.id }
        assertEquals(8, actualizado.totalPlatos)
        assertEquals("corregido", actualizado.estado)
        assertEquals(5, repo.auditoriaCierre(original.id).single().valorAnterior)
        assertTrue(repo.cierres().any { it.id == otroId })
    }

    @Test
    fun `persona desconocida en el conteo es error en la previa`() {
        val repo = abrirRepositorio()
        val fantasma = CierreImportado(
            uuid = null,
            fechaHoraReal = LocalDateTime.of(2026, 11, 22, 18, 30),
            fechaEfectiva = LocalDate.of(2026, 11, 22),
            encargado = "turno",
            estado = "contado",
            lineas = listOf(LineaImportada("Fantasma", 3, null)),
        )

        val previa = repo.vistaPreviaConteo(listOf(fantasma))

        assertTrue(previa.errores.any { it.contains("Fantasma") })
        assertTrue(runCatching { repo.importarCierres(listOf(fantasma)) }.isFailure)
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
    fun `el pull inserta las personas del servidor`() {
        val repo = abrirRepositorio()

        repo.aplicarPull(
            personas = listOf(
                FilaPersonaRemota("p-remota", "Beto", "Mesero", "Activo", "", false, 3, 5, "2026-12-03T18:00:00.000Z", "disp1", false),
            ),
            cierres = emptyList(),
            lineas = emptyList(),
        )

        val beto = repo.personas().first { it.nombre == "Beto" }
        assertEquals("p-remota", beto.uuid)
        assertEquals(3, beto.rev)
    }

    @Test
    fun `el pull adopta la persona local que tiene el mismo nombre`() {
        val repo = abrirRepositorio()
        val maria = repo.personas().first { it.nombre == "María" }

        repo.aplicarPull(
            personas = listOf(
                FilaPersonaRemota("p-remota", "María", "Mesero", "Activo", "Mari", false, 2, 5, "2026-12-03T18:00:00.000Z", "disp1", false),
            ),
            cierres = emptyList(),
            lineas = emptyList(),
        )

        assertEquals(1, repo.personas().count { it.nombre == "María" })
        assertEquals("p-remota", repo.personas().first { it.nombre == "María" }.uuid)
        assertEquals(2, repo.personas().first { it.nombre == "María" }.rev)
    }

    @Test
    fun `el pull reemplaza las lineas del cierre en bloque`() {
        val repo = abrirRepositorio()
        val ana = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(ana.id, "María", 4), CierreLinea(ana.id, "Otro", 2)))
        val cierreLocal = repo.cierres().single()
        // El cambio local ya se sincronizó: no bloquea al pull.
        repo.borrarCambio(repo.cambiosPendientes().single().id)

        repo.aplicarPull(
            personas = emptyList(),
            cierres = listOf(
                FilaCierreRemota(cierreLocal.uuid, "2026-12-03T18:30", "2026-12-03", 5, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false),
            ),
            lineas = listOf(FilaLineaRemota(cierreLocal.uuid, ana.uuid, "María", 5, "2026-12-03T19:00:00.000Z")),
        )

        val cierre = repo.cierres().single()
        assertEquals(5, cierre.totalPlatos)
        assertEquals(1, cierre.lineas.size)
        assertEquals("María", cierre.lineas.single().nombre)
        assertEquals(2, cierre.rev)
    }

    @Test
    fun `el pull aplica la lapida de un cierre`() {
        val repo = abrirRepositorio()
        val ana = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(ana.id, "María", 4)))
        val uuid = repo.cierres().single().uuid
        repo.borrarCambio(repo.cambiosPendientes().single().id)

        repo.aplicarPull(
            personas = emptyList(),
            cierres = listOf(
                FilaCierreRemota(uuid, "2026-12-03T18:30", "2026-12-03", 4, "turno", "contado", 3, 9, "2026-12-03T19:00:00.000Z", "disp1", true),
            ),
            lineas = emptyList(),
        )

        assertTrue(repo.cierres().isEmpty())
    }

    @Test
    fun `el pull no pisa un cierre con un cambio sin enviar`() {
        val repo = abrirRepositorio()
        val ana = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(ana.id, "María", 4)))
        val local = repo.cierres().single()

        val aplicacion = repo.aplicarPull(
            personas = emptyList(),
            cierres = listOf(
                FilaCierreRemota(local.uuid, "2026-12-03T18:30", "2026-12-03", 99, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false),
            ),
            lineas = emptyList(),
        )

        assertEquals(4, repo.cierres().single().totalPlatos)
        assertEquals(1, aplicacion.omitidos)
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

        assertEquals(15, repo.readableDatabase.version)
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
