package com.aula21.control.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiffConflictoTest {

    @Test
    fun `el diff muestra los campos que cambiaron`() {
        val servidor = FilaCierreRemota("c1", "2026-12-03T18:30", "2026-12-03", 25, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false)
        val tuyo = JSONObject().put("total_platos", 30).put("fecha_efectiva", "2026-12-03")
            .put("encargado", "turno").put("estado", "contado")

        val diff = Diffs.calcular(servidor, emptyList(), tuyo)

        assertEquals(1, diff.campos.size)
        assertEquals("Platos", diff.campos.single().etiqueta)
        assertEquals("25", diff.campos.single().antes)
        assertEquals("30", diff.campos.single().despues)
    }

    @Test
    fun `el diff de un borrado no inventa numeros`() {
        val servidor = FilaCierreRemota("c1", "2026-12-03T18:30", "2026-12-03", 4, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false)
        // Un borrado no tiene datos: el payload llega vacío.
        val diff = Diffs.calcular(servidor, emptyList(), JSONObject())

        val platos = diff.campos.first { it.etiqueta == "Platos" }
        assertEquals("4", platos.antes)
        assertEquals("—", platos.despues)
    }

    @Test
    fun `el diff muestra las lineas por persona`() {
        val servidor = FilaCierreRemota("c1", "2026-12-03T18:30", "2026-12-03", 6, "turno", "contado", 2, 9, "2026-12-03T19:00:00.000Z", "disp1", false)
        val lineasServidor = listOf(FilaLineaRemota("c1", "p1", "Ana", 4, ""))
        val tuyo = JSONObject().put("total_platos", 7).put("lineas", JSONArray()
            .put(JSONObject().put("persona_uuid", "p1").put("persona_nombre", "Ana").put("platos", 5))
            .put(JSONObject().put("persona_uuid", "p2").put("persona_nombre", "Beto").put("platos", 2)))

        val diff = Diffs.calcular(servidor, lineasServidor, tuyo)

        assertEquals(2, diff.lineas.size)
        assertEquals("Ana", diff.lineas[0].nombre)
        assertEquals(4, diff.lineas[0].antes)
        assertEquals(5, diff.lineas[0].despues)
        assertEquals("Beto", diff.lineas[1].nombre)
        assertNull(diff.lineas[1].antes)
        assertEquals(2, diff.lineas[1].despues)
    }
}
