package com.aula21.control.data

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SincronizadorTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repo: Repositorio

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
        repo = Repositorio(context)
    }

    @After
    fun tearDown() {
        repo.close()
        context.deleteDatabase("aula21.db")
    }

    private fun ajustesConClave(): AjustesSync {
        val ajustes = AjustesSync(context)
        ajustes.clave = "clave"
        return ajustes
    }

    private fun guardarCierreDePrueba(): String {
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(1L, "Ana", 4)))
        return repo.cierres().single().uuid
    }

    @Test
    fun `sin url ni clave no se toca el servidor`() = runBlocking {
        val api = ApiFalso(
            { RespuestaPull("", 0, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val ajustes = AjustesSync(context)
        ajustes.urlServidor = ""
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.SIN_CONFIGURAR, resultado.estado)
        assertEquals(0, api.llamadasPull)
    }

    @Test
    fun `si el pull falla no se manda nada`() = runBlocking {
        val api = ApiFalso(
            { throw SyncException("no hay conexión con el servidor") },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val ajustes = ajustesConClave()
        guardarCierreDePrueba()
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.SIN_CONEXION, resultado.estado)
        assertTrue(api.pushes.isEmpty())
        assertEquals(1, repo.contarCambiosPendientes())
    }

    @Test
    fun `el pull guarda el cursor y el push manda los cambios pendientes`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuidDelCierre = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("2026-12-03T19:00:00.000Z", 12, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", listOf(Aceptado("cierre", uuidDelCierre, 1)), emptyList(), emptyList(), emptyList()) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.OK, resultado.estado)
        assertEquals(12L, ajustes.cursor)
        assertEquals(1, api.pushes.size)
        assertEquals(0, repo.contarCambiosPendientes())
        assertEquals(1, repo.cierres().single().rev)
    }

    @Test
    fun `un rechazo del servidor se muestra y no reintenta`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), listOf(Rechazo(uuid, "solo el dueño puede cambiar personas")), emptyList()) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.ERROR, resultado.estado)
        assertEquals("solo el dueño puede cambiar personas", resultado.rechazos.single().motivo)
        assertEquals(0, repo.contarCambiosPendientes())
        assertEquals(1, api.pushes.size)
    }

    @Test
    fun `un conflicto deja el cambio en la cola`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), emptyList()) },
            {
                RespuestaPush(
                    "",
                    emptyList(),
                    listOf(Conflicto("cierre", uuid, 2, """{"total_platos":25}""", """{"total_platos":30}""")),
                    emptyList(),
                    emptyList(),
                )
            },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.CONFLICTO, resultado.estado)
        assertEquals(1, repo.contarCambiosPendientes())
        assertEquals(uuid, resultado.conflictos.single().uuid)
        assertEquals(2, resultado.conflictos.single().rev)
    }

    @Test
    fun `la propuesta del equipo queda esperando al dueño`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), listOf(PropuestaCreada(7, "cierre", uuid, "pendiente"))) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(1, resultado.propuestas)
        val item = repo.cambiosBloqueantes().single()
        assertEquals("propuesta", item.estado)
        assertEquals(7L, item.propuestaId)
        assertEquals(0, repo.contarCambiosPendientes())
    }

    @Test
    fun `una propuesta que el dueño ya resolvio se marca como resuelta`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), listOf(PropuestaCreada(7, "cierre", uuid, "pendiente"))) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        sincronizador.sincronizar()
        val segunda = sincronizador.sincronizar()

        assertTrue(repo.cambiosBloqueantes().isEmpty())
        assertTrue(segunda.mensaje.contains("resolvió"))
    }

    @Test
    fun `una clave invalida es un error del servidor y no una falta de conexion`() = runBlocking {
        val api = ApiFalso(
            { throw SyncException("clave invalida", 401) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val ajustes = ajustesConClave()
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(EstadoSync.ERROR, resultado.estado)
        assertEquals("clave invalida", resultado.mensaje)
    }

    @Test
    fun `el pull aplica lo que llega del servidor antes de mandar lo pendiente`() = runBlocking {
        val ajustes = ajustesConClave()
        guardarCierreDePrueba()
        val api = ApiFalso(
            {
                RespuestaPull(
                    "", 4,
                    listOf(FilaPersonaRemota("p-remota", "Beto", "Mesero", "Activo", "", false, 3, 5, "2026-12-03T18:00:00.000Z", "disp1", false)),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                )
            },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        sincronizador.sincronizar()

        assertEquals("p-remota", repo.personas().first { it.nombre == "Beto" }.uuid)
        assertEquals(4L, ajustes.cursor)
    }

    @Test
    fun `cuando el dueno acepta la propuesta el cierre local queda como el del servidor`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        var pendientes = listOf(FilaPropuestaRemota(7, "cierre", uuid, "{}", 0, "pendiente", "2026-12-03T18:00:00.000Z"))
        val api = ApiFalso(
            {
                RespuestaPull(
                    "", 3,
                    emptyList(),
                    if (pendientes.isEmpty()) {
                        listOf(
                            FilaCierreRemota(
                                uuid, "2026-12-03T18:30", "2026-12-03", 30, "turno", "contado",
                                2, 9, "2026-12-03T18:40:00.000Z", "dueno", false,
                            ),
                        )
                    } else {
                        emptyList()
                    },
                    emptyList(),
                    pendientes,
                )
            },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), listOf(PropuestaCreada(7, "cierre", uuid, "pendiente"))) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        sincronizador.sincronizar()
        assertEquals("propuesta", repo.cambiosBloqueantes().single().estado)

        // El dueño la consolidó: ya no está entre las propuestas pendientes.
        pendientes = emptyList()
        sincronizador.sincronizar()

        val cierre = repo.cierres().single()
        assertEquals(30, cierre.totalPlatos)
        assertEquals(2, cierre.rev)
        assertTrue(repo.cambiosBloqueantes().isEmpty())
    }

    @Test
    fun `cuando el dueno rechaza la propuesta el cierre local se descarta`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        var pendientes = listOf(FilaPropuestaRemota(7, "cierre", uuid, "{}", 0, "pendiente", "2026-12-03T18:00:00.000Z"))
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), pendientes) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), listOf(PropuestaCreada(7, "cierre", uuid, "pendiente"))) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        sincronizador.sincronizar()
        pendientes = emptyList()
        sincronizador.sincronizar()

        assertTrue(repo.cierres().isEmpty())
        assertTrue(repo.cambiosBloqueantes().isEmpty())
    }

    @Test
    fun `editar un cierre con propuesta pendiente no crea otra propuesta`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            { RespuestaPull("", 3, emptyList(), emptyList(), emptyList(), emptyList()) },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), listOf(PropuestaCreada(7, "cierre", uuid, "pendiente"))) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        sincronizador.sincronizar()
        assertEquals("propuesta", repo.cambiosBloqueantes().single().estado)

        // El usuario edita el cierre otra vez.
        repo.guardarCierre(
            LocalDateTime.of(2026, 12, 3, 19, 0),
            listOf(CierreLinea(1L, "Ana", 9)),
            cierreId = repo.cierres().single().id,
        )

        val bloqueantes = repo.cambiosBloqueantes()
        assertEquals(1, bloqueantes.size)
        assertEquals("pendiente", bloqueantes.single().estado)
        assertTrue(bloqueantes.single().propuestaId == null)
    }

    @Test
    fun `el push manda el uuid nuevo de una persona que el pull adopto por nombre`() = runBlocking {
        val ajustes = ajustesConClave()
        val maria = repo.personas().first { it.nombre == "María" }
        repo.guardarCierre(LocalDateTime.of(2026, 12, 3, 18, 30), listOf(CierreLinea(maria.id, "María", 4)))
        val uuid = repo.cierres().single().uuid
        val api = ApiFalso(
            {
                RespuestaPull(
                    "", 4,
                    listOf(
                        FilaPersonaRemota(
                            "p-servidor", "María", "Mesero", "Activo", "", false, 3, 5,
                            "2026-12-03T18:00:00.000Z", "disp1", false,
                        ),
                    ),
                    emptyList(),
                    emptyList(),
                    emptyList(),
                )
            },
            { RespuestaPush("", listOf(Aceptado("cierre", uuid, 1)), emptyList(), emptyList(), emptyList()) },
        )
        val sincronizador = Sincronizador(repo, api, ajustesConClave())
        sincronizador.sincronizar()

        assertEquals("p-servidor", repo.personas().first { it.nombre == "María" }.uuid)
        assertTrue(api.pushes.first().single().contains("\"persona_uuid\":\"p-servidor\""))
    }

    @Test
    fun `los cambios del servidor que no se aplican por un cambio local se avisan`() = runBlocking {
        val ajustes = ajustesConClave()
        val uuid = guardarCierreDePrueba()
        val api = ApiFalso(
            {
                RespuestaPull(
                    "", 4,
                    emptyList(),
                    listOf(
                        FilaCierreRemota(
                            uuid, "2026-12-03T18:30", "2026-12-03", 30, "turno", "contado",
                            2, 9, "2026-12-03T18:40:00.000Z", "dueno", false,
                        ),
                    ),
                    emptyList(),
                    emptyList(),
                )
            },
            { RespuestaPush("", emptyList(), emptyList(), emptyList(), emptyList()) },
        )
        val sincronizador = Sincronizador(repo, api, ajustes)

        val resultado = sincronizador.sincronizar()

        assertEquals(1, resultado.omitidos)
        assertEquals(4, repo.cierres().single().totalPlatos)
        assertTrue(resultado.mensaje.contains("pendiente"))
    }
}
