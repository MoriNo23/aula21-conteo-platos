package com.aula21.control

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import com.aula21.control.data.ConflictoPendiente
import com.aula21.control.data.DecisionConflicto
import com.aula21.control.data.FilaCierreRemota
import com.aula21.control.data.FilaLineaRemota
import com.aula21.control.data.FilaPersonaRemota
import com.aula21.control.data.Conflicto
import com.aula21.control.data.RespuestaPull
import com.aula21.control.data.RespuestaPush
import com.aula21.control.data.SyncApi
import com.aula21.control.data.SyncException
import com.aula21.control.data.EstadoSync
import com.aula21.control.domain.LineaConteo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelTest {

    private val context = RuntimeEnvironment.getApplication()

    private class ApiFalso(
        var respuestaPull: () -> RespuestaPull,
        var respuestaPush: (List<String>) -> RespuestaPush,
    ) : SyncApi {
        var llamadasPull = 0
        var pushes: List<List<String>> = emptyList()
        override suspend fun pull(desde: Long): RespuestaPull {
            llamadasPull++
            return respuestaPull()
        }

        override suspend fun push(cambios: List<String>): RespuestaPush {
            pushes = pushes + listOf(cambios)
            return respuestaPush(cambios)
        }
    }

    @Before
    fun setUp() {
        context.deleteDatabase("aula21.db")
        context.getSharedPreferences("aula21_sync", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.bak").delete()
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.old").delete()
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.tmp").delete()
    }

    @Test
    fun `la importacion recarga personas y cierres y bloquea una segunda operacion`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        vm.cargarTurnoSemana()
        esperar { vm.turnoPorDia.isNotEmpty() }
        val origen = crearRespaldoV2()
        val uri = Uri.parse("content://aula21.test/respaldo-v2.db")
        shadowOf(context.contentResolver).registerInputStream(uri, origen.inputStream())

        vm.seleccionarArchivoImportacion(uri)
        esperar { vm.importacionPendiente != null }
        assertTrue(vm.confirmarImportacion())
        assertFalse(vm.confirmarImportacion())
        esperar { !vm.importacionEnCurso }

        assertEquals("Ana importada", vm.personas.single().nombre)
        assertEquals(9, vm.cierres.single().totalPlatos)
        assertEquals("Base de datos importada", vm.mensaje)
        assertTrue(vm.turnoPorDia.isEmpty())
    }

    @Test
    fun `un archivo invalido muestra el error y conserva los datos actuales`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val invalido = File(context.cacheDir, "invalido.db").apply { writeText("no soy SQLite") }
        val uri = Uri.parse("content://aula21.test/invalido.db")
        shadowOf(context.contentResolver).registerInputStream(uri, invalido.inputStream())

        vm.seleccionarArchivoImportacion(uri)
        esperar { vm.importacionPendiente != null }
        assertTrue(vm.confirmarImportacion())
        esperar { !vm.importacionEnCurso }

        assertTrue(vm.mensaje.orEmpty().contains("No se pudo importar"))
        assertTrue(vm.personas.isNotEmpty())
        assertTrue(vm.cierres.isEmpty())
    }

    @Test
    fun `preview de personal lista bajas antes de confirmar`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val csv = File(context.cacheDir, "personal.csv").apply {
            writeText("nombre;rol;estado\nMaría;Mesero;Activo\n")
        }
        val uri = Uri.parse("content://aula21.test/personal.csv")
        shadowOf(context.contentResolver).registerInputStream(uri, csv.inputStream())

        vm.seleccionarPersonalCsv(uri)
        esperar { vm.vistaPersonal != null }

        assertTrue(vm.vistaPersonal!!.bajas.contains("Sergio"))
        assertEquals("Activo", vm.personas.first { it.nombre == "Sergio" }.estado)

        vm.confirmarImportacionPersonal()
        esperar { vm.vistaPersonal == null && !vm.importacionPersonalEnCurso }

        assertEquals("Inactivo", vm.personas.first { it.nombre == "Sergio" }.estado)
        assertEquals("Personal importado", vm.mensaje)
    }

    @Test
    fun `exportar conteo crea el CSV y la previa muestra el reemplazo`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val maria = vm.personas.first { it.nombre == "María" }
        vm.recursos.repositorio.guardarCierre(
            java.time.LocalDateTime.of(2026, 11, 22, 18, 30),
            listOf(com.aula21.control.data.CierreLinea(maria.id, "María", 5)),
        )
        val original = vm.recursos.repositorio.cierres().single()

        var exportado: File? = null
        vm.exportarConteoCsv { exportado = it }
        esperar { exportado != null }
        assertTrue(exportado!!.readText().startsWith("\uFEFFuuid_cierre;"))
        assertTrue(exportado!!.readText().contains(";María;5;5;"))

        val csv = File(context.cacheDir, "conteo.csv").apply {
            writeText(
                "uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;estado;persona;platos;total_cierre;uuid_persona\n" +
                    "${original.uuid};2026-11-22T18:30;2026-11-22;turno;corregido;María;8;8;${maria.uuid}\n"
            )
        }
        val uri = Uri.parse("content://aula21.test/conteo.csv")
        shadowOf(context.contentResolver).registerInputStream(uri, csv.inputStream())

        vm.seleccionarConteoCsv(uri)
        esperar { vm.vistaConteo != null }
        assertEquals(1, vm.vistaConteo!!.reemplazos.size)

        vm.confirmarImportacionConteo()
        esperar { vm.vistaConteo == null && !vm.importacionConteoEnCurso }

        esperar { vm.cierres.singleOrNull()?.totalPlatos == 8 }
        assertEquals("Conteo importado", vm.mensaje)
    }

    @Test
    fun `marcar turno semanal persiste y recarga`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val id = vm.personas.first().id

        vm.marcarTurnoSemana(1, id, true)
        esperar { id in vm.turnoPorDia[1].orEmpty() }
        val vm2 = MainViewModel(context)
        vm2.cargarTurnoSemana()
        esperar { id in vm2.turnoPorDia[1].orEmpty() }
    }

    @Test
    fun `marcar libre refresca el turno efectivo de gressy`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        vm.cargarTurnos()
        val majo = vm.personas.first { it.nombre == "Majo" }.id
        val gressy = vm.personas.first { it.nombre == "Gressy" }.id
        esperar { vm.turnosPorDia[4]?.get(gressy)?.tipo == "diurno" }

        vm.marcarTurnoSemana(4, majo, true)

        esperar { vm.turnosPorDia[4]?.get(gressy)?.tipo == "nocturno" }
    }

    @Test
    fun `marcarTurno persiste el tipo y se recarga`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val gressy = vm.personas.first { it.nombre == "Gressy" }.id

        vm.marcarTurno(2, gressy, "diurno")
        esperar { vm.turnosPorDia[2]?.get(gressy)?.manual == true }

        assertEquals("diurno", vm.turnosPorDia[2]?.get(gressy)?.tipo)
    }

    @Test
    fun `la sincronizacion no corre en el hilo principal`() {
        var enHiloPrincipal = true
        val api = object : SyncApi {
            override suspend fun pull(desde: Long): RespuestaPull {
                enHiloPrincipal = Looper.myLooper() == Looper.getMainLooper()
                return RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList())
            }

            override suspend fun push(cambios: List<String>): RespuestaPush =
                RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList())
        }
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)

        vm.sincronizar()
        esperar { vm.estadoSync != EstadoSync.NADA }

        assertFalse(enHiloPrincipal)
    }

    @Test
    fun `el estado de sync pasa por SIN_CONEXION cuando el servidor no responde`() {
        val api = object : SyncApi {
            override suspend fun pull(desde: Long): RespuestaPull = throw SyncException("no hay conexión con el servidor")
            override suspend fun push(cambios: List<String>): RespuestaPush = RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList())
        }
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)

        vm.sincronizar()
        esperar { vm.estadoSync == EstadoSync.SIN_CONEXION }

        assertEquals(EstadoSync.SIN_CONEXION, vm.estadoSync)
    }

    @Test
    fun `guardar un cierre encola el cambio y dispara el sync`() {
        val api = ApiFalso(
            { RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)
        esperar { !vm.cargando }
        val persona = vm.personas.first { it.nombre == "María" }

        vm.guardarCierre(listOf(LineaConteo(personaId = persona.id, nombre = persona.nombre, platos = 4))) { }
        esperar { api.llamadasPull == 1 && api.pushes.size == 1 }

        assertEquals(1, api.llamadasPull)
        assertEquals(1, api.pushes.size)
        assertTrue(api.pushes.first().single().contains("\"entidad\":\"cierre\""))
    }

    @Test
    fun `un conflicto del servidor deja el dialogo abierto para decidir`() {
        val api = ApiFalso(
            { RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList()) },
            { cambios ->
                val uuid = JSONObject(cambios.first()).getString("uuid")
                RespuestaPush(
                    "",
                    emptyList(),
                    listOf(Conflicto("cierre", uuid, 2, """{"total_platos":25}""", """{"total_platos":30}""")),
                    emptyList(),
                    emptyList(),
                )
            },
        )
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)
        esperar { !vm.cargando }
        val persona = vm.personas.first { it.nombre == "María" }

        vm.guardarCierre(listOf(LineaConteo(personaId = persona.id, nombre = persona.nombre, platos = 4))) { }
        esperar { vm.conflicto != null }

        assertEquals("cierre", vm.conflicto?.entidad)
        assertEquals(2, vm.conflicto?.rev)
        // El diff se arma contra nuestra versión local (la que está en la cola).
        assertEquals(4, vm.conflicto?.tuyo?.optInt("total_platos"))
    }

    @Test
    fun `tomar el servidor escribe la version del servidor y saca el cambio de la cola`() {
        val escenario = escenarioConConflicto()
        val contenedor = escenario.contenedor
        val vm = escenario.vm

        vm.conflicto = ConflictoPendiente(
            "cierre", escenario.uuid, 2,
            FilaCierreRemota(escenario.uuid, "2026-12-03T18:30", "2026-12-03", 25, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false),
            listOf(FilaLineaRemota(escenario.uuid, escenario.personaUuid, "María", 25, "")),
            JSONObject().put("total_platos", 30),
        )

        vm.resolverConflicto(DecisionConflicto.TOMAR_SERVIDOR)
        esperar { contenedor.repositorio.contarCambiosPendientes() == 0 }

        assertEquals(25, contenedor.repositorio.cierres().single().totalPlatos)
        assertEquals(2, contenedor.repositorio.cierres().single().rev)
    }

    @Test
    fun `mantener lo mio actualiza la base_rev y deja el cambio en la cola`() {
        val escenario = escenarioConConflicto()
        val contenedor = escenario.contenedor
        val vm = escenario.vm

        vm.conflicto = ConflictoPendiente(
            "cierre", escenario.uuid, 2,
            FilaCierreRemota(escenario.uuid, "2026-12-03T18:30", "2026-12-03", 25, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false),
            listOf(FilaLineaRemota(escenario.uuid, escenario.personaUuid, "María", 25, "")),
            JSONObject().put("total_platos", 30),
        )

        vm.resolverConflicto(DecisionConflicto.MANTENER_MIO)
        esperar {
            val pendiente = contenedor.repositorio.cambiosPendientes().firstOrNull()
            pendiente != null && JSONObject(pendiente.payload).optInt("base_rev", -1) == 2
        }

        val pendiente = contenedor.repositorio.cambiosPendientes().single()
        assertEquals(2, JSONObject(pendiente.payload).getInt("base_rev"))
        assertEquals(30, contenedor.repositorio.cierres().single().totalPlatos)
        // La rev local queda al día: si no, la siguiente edición vuelve a chocar.
        assertEquals(2, contenedor.repositorio.cierres().single().rev)
    }

    @Test
    fun `tomar el servidor en un conflicto de persona deja la version del servidor`() {
        val api = ApiFalso(
            { RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)
        esperar { !vm.cargando }
        val maria = vm.personas.first { it.nombre == "María" }
        vm.guardarPersona(maria.copy(alias = "Mari"))
        esperar { contenedor.repositorio.contarCambiosPendientes() == 1 }
        val uuid = contenedor.repositorio.personas().first { it.nombre == "María" }.uuid

        vm.conflicto = ConflictoPendiente(
            "persona", uuid, 2,
            null,
            emptyList(),
            JSONObject().put("nombre", "María").put("rol", "Mesero").put("estado", "Activo").put("alias", "Mari"),
            FilaPersonaRemota(uuid, "María", "Mesero", "Activo", "Mar", false, 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false),
        )

        vm.resolverConflicto(DecisionConflicto.TOMAR_SERVIDOR)
        esperar { contenedor.repositorio.contarCambiosPendientes() == 0 }

        val persona = contenedor.repositorio.personas().first { it.nombre == "María" }
        assertEquals("Mar", persona.alias)
        assertEquals(2, persona.rev)
    }

    /** Un cierre local de 30 platos con un cambio en la cola: la fila que el servidor quiere pisar. */
    private fun escenarioConConflicto(): Escenario {
        val api = ApiFalso(
            { RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val contenedor = Aula21Container(context, api)
        contenedor.ajustesSync.clave = "clave"
        val vm = MainViewModel(context, contenedor)
        esperar { !vm.cargando }
        val persona = vm.personas.first { it.nombre == "María" }
        vm.guardarCierre(listOf(LineaConteo(personaId = persona.id, nombre = persona.nombre, platos = 30))) { }
        esperar { contenedor.repositorio.contarCambiosPendientes() == 1 }
        val uuid = contenedor.repositorio.cierres().single().uuid
        return Escenario(contenedor, vm, uuid, persona.uuid)
    }

    private data class Escenario(
        val contenedor: Aula21Container,
        val vm: MainViewModel,
        val uuid: String,
        val personaUuid: String,
    )

    private fun esperar(condicion: () -> Boolean) {
        val limite = System.nanoTime() + 5_000_000_000L
        while (!condicion() && System.nanoTime() < limite) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("La condición no se cumplió a tiempo", condicion())
    }

    private fun crearRespaldoV2(): File {
        val archivo = File(context.cacheDir, "respaldo-v2.db")
        archivo.delete()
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
            db.version = 2
        } finally {
            db.close()
        }
        return archivo
    }
}
