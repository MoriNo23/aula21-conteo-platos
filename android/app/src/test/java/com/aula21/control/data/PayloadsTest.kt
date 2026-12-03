package com.aula21.control.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PayloadsTest {

    @Test
    fun `el payload de cierre tiene la forma que espera el servidor`() {
        val datos = Payloads.datosCierre(
            cierre = Cierre(
                id = 7L,
                fechaHoraReal = LocalDateTime.of(2026, 12, 3, 18, 30),
                fechaEfectiva = LocalDate.of(2026, 12, 3),
                totalPlatos = 9,
                lineas = emptyList(),
                encargado = "turno",
                estado = "contado",
                uuid = "uuid-cierre",
            ),
            lineas = listOf(CierreLinea(3L, "Ana", 4)),
            uuidPersona = { if (it == 3L) "uuid-ana" else null },
        )

        assertEquals("2026-12-03T18:30", datos.getString("fecha_hora_real"))
        assertEquals("2026-12-03", datos.getString("fecha_efectiva"))
        assertEquals(9, datos.getInt("total_platos"))
        assertEquals("turno", datos.getString("encargado"))
        assertEquals("contado", datos.getString("estado"))
        val linea = datos.getJSONArray("lineas").getJSONObject(0)
        assertEquals("uuid-ana", linea.getString("persona_uuid"))
        assertEquals("Ana", linea.getString("persona_nombre"))
        assertEquals(4, linea.getInt("platos"))
    }

    @Test
    fun `una linea sin uuid de persona no viaja en el payload`() {
        val datos = Payloads.datosCierre(
            cierre = Cierre(
                id = 7L,
                fechaHoraReal = LocalDateTime.of(2026, 12, 3, 18, 30),
                fechaEfectiva = LocalDate.of(2026, 12, 3),
                totalPlatos = 4,
                lineas = emptyList(),
            ),
            lineas = listOf(CierreLinea(3L, "Ana", 4)),
            uuidPersona = { null },
        )

        assertEquals(0, datos.getJSONArray("lineas").length())
    }

    @Test
    fun `el cambio nuevo va con base_rev nulo y borrado falso`() {
        val cambio = JSONObject(Payloads.cierre("uuid-cierre", null, false, Payloads.datosCierre(
            cierre = Cierre(
                id = 7L,
                fechaHoraReal = LocalDateTime.of(2026, 12, 3, 18, 30),
                fechaEfectiva = LocalDate.of(2026, 12, 3),
                totalPlatos = 4,
                lineas = emptyList(),
            ),
            lineas = emptyList(),
            uuidPersona = { null },
        )))

        assertEquals("cierre", cambio.getString("entidad"))
        assertEquals("uuid-cierre", cambio.getString("uuid"))
        assertTrue(cambio.isNull("base_rev"))
        assertFalse(cambio.getBoolean("borrado"))
        assertTrue(cambio.has("datos"))
    }

    @Test
    fun `el borrado viaja sin datos y con la revision que tenia`() {
        val cambio = JSONObject(Payloads.cierre("uuid-cierre", 3, true, null))

        assertEquals(3, cambio.getInt("base_rev"))
        assertTrue(cambio.getBoolean("borrado"))
        assertFalse(cambio.has("datos"))
    }

    @Test
    fun `los datos de persona llevan es_pseudo como numero`() {
        val datos = Payloads.datosPersona(
            Persona(id = 1L, nombre = "María", rol = "Mesero", estado = "Activo", alias = "", esPseudo = true),
        )

        assertEquals("María", datos.getString("nombre"))
        assertEquals("Mesero", datos.getString("rol"))
        assertEquals("Activo", datos.getString("estado"))
        assertEquals("", datos.getString("alias"))
        assertEquals(1, datos.getInt("es_pseudo"))
    }
}
