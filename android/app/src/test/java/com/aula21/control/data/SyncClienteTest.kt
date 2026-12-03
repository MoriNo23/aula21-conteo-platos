package com.aula21.control.data

import android.os.Looper
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncClienteTest {

    private class TransporteFalso(private val respuesta: RespuestaHttp) : TransporteHttp {
        var ruta: String? = null
        var cuerpo: String? = null
        var cabeceras: Map<String, String> = emptyMap()
        override fun post(ruta: String, cuerpo: String, cabeceras: Map<String, String>): RespuestaHttp {
            this.ruta = ruta
            this.cuerpo = cuerpo
            this.cabeceras = cabeceras
            return respuesta
        }
    }

    @Test
    fun `la llamada de red no se hace en el hilo principal`() = runBlocking {
        var enHiloPrincipal = true
        val transporte = object : TransporteHttp {
            override fun post(ruta: String, cuerpo: String, cabeceras: Map<String, String>): RespuestaHttp {
                enHiloPrincipal = Looper.myLooper() == Looper.getMainLooper()
                return RespuestaHttp(
                    200,
                    """{"ahora":"","cursor":0,"personas":[],"cierres":[],"lineas":[],"propuestas":[]}""",
                )
            }
        }
        val cliente = SyncCliente("https://servidor.test", "clave", "disp1", "Celular", transporte)

        cliente.pull(0)

        assertFalse(enHiloPrincipal)
    }

    @Test
    fun `el pull pide los cambios desde el cursor con los headers de la app`() = runBlocking {
        val transporte = TransporteFalso(
            RespuestaHttp(
                200,
                """
                {"ahora":"2026-12-03T18:30:00.000Z","cursor":9,
                 "personas":[{"uuid":"p1","nombre":"Ana","rol":"Mesero","estado":"Activo","alias":"","es_pseudo":0,"rev":2,"seq":3,"actualizado_en":"2026-12-03T18:00:00.000Z","actualizado_por":"disp1","borrado":0}],
                 "cierres":[{"uuid":"c1","fecha_hora_real":"2026-12-03T18:30","fecha_efectiva":"2026-12-03","total_platos":25,"encargado":"turno","estado":"contado","rev":1,"seq":9,"actualizado_en":"2026-12-03T18:30:00.000Z","actualizado_por":"disp1","borrado":0}],
                 "lineas":[{"cierre_uuid":"c1","persona_uuid":"p1","persona_nombre":"Ana","platos":4,"actualizado_en":"2026-12-03T18:30:00.000Z"}],
                 "propuestas":[]}
                """.trimIndent(),
            ),
        )
        val cliente = SyncCliente("https://servidor.test", "clave", "disp1", "Celular de Ana", transporte)

        val respuesta = cliente.pull(7)

        assertEquals("/v1/pull", transporte.ruta)
        assertEquals(7, JSONObject(transporte.cuerpo!!).getInt("desde"))
        assertEquals("Bearer clave", transporte.cabeceras["Authorization"])
        assertEquals("disp1", transporte.cabeceras["X-Dispositivo"])
        assertEquals("Celular%20de%20Ana", transporte.cabeceras["X-Dispositivo-Nombre"])
        assertEquals(9L, respuesta.cursor)
        assertEquals("Ana", respuesta.personas.single().nombre)
        assertEquals(2, respuesta.personas.single().rev)
        assertEquals(25, respuesta.cierres.single().totalPlatos)
        assertEquals(4, respuesta.lineas.single().platos)
    }

    @Test
    fun `el push con conflictos responde 409 y trae el diff`() = runBlocking {
        val transporte = TransporteFalso(
            RespuestaHttp(
                409,
                """
                {"ahora":"2026-12-03T19:00:00.000Z","aceptados":[],"propuestas":[],
                 "rechazos":[],
                 "conflictos":[{"entidad":"cierre","uuid":"c1","rev":2,
                    "servidor":{"uuid":"c1","total_platos":25,"rev":2},
                    "tuyo":{"total_platos":30}}]}
                """.trimIndent(),
            ),
        )
        val cliente = SyncCliente("https://servidor.test", "clave", "disp1", "Celular", transporte)

        val respuesta = cliente.push(listOf("""{"entidad":"cierre","uuid":"c1","base_rev":1,"borrado":false}"""))

        assertEquals("/v1/push", transporte.ruta)
        val cambios = JSONObject(transporte.cuerpo!!).getJSONArray("cambios")
        assertEquals(1, cambios.length())
        assertEquals("c1", cambios.getJSONObject(0).getString("uuid"))
        val conflicto = respuesta.conflictos.single()
        assertEquals("c1", conflicto.uuid)
        assertEquals(2, conflicto.rev)
        assertTrue(conflicto.servidor.contains("total_platos"))
    }

    @Test
    fun `una clave invalida da un error legible`() {
        val transporte = TransporteFalso(RespuestaHttp(401, """{"error":"clave invalida"}"""))
        val cliente = SyncCliente("https://servidor.test", "mala", "disp1", "Celular", transporte)

        val error = assertThrows(SyncException::class.java) { runBlocking { cliente.pull(0) } }

        assertEquals("clave invalida", error.message)
    }

    @Test
    fun `un cuerpo mal formado devuelve el error del servidor`() {
        val transporte = TransporteFalso(RespuestaHttp(400, """{"error":"cambios debe ser una lista"}"""))
        val cliente = SyncCliente("https://servidor.test", "clave", "disp1", "Celular", transporte)

        val error = assertThrows(SyncException::class.java) { runBlocking { cliente.push(listOf("{}")) } }

        assertEquals("cambios debe ser una lista", error.message)
    }

    @Test
    fun `una respuesta ilegible da un error legible`() {
        val transporte = TransporteFalso(RespuestaHttp(200, "esto no es json"))
        val cliente = SyncCliente("https://servidor.test", "clave", "disp1", "Celular", transporte)

        val error = assertThrows(SyncException::class.java) { runBlocking { cliente.pull(0) } }

        assertEquals("respuesta ilegible del servidor", error.message)
    }
}
