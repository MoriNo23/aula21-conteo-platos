package com.aula21.control.domain

import com.aula21.control.data.CenaSeleccion
import com.aula21.control.data.Cierre
import com.aula21.control.data.CierreLinea
import com.aula21.control.data.Persona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class CalculosTest {

    @Test
    fun `fechaDeMillis conserva la fecha elegida en UTC`() {
        val fecha = LocalDate.of(2026, 12, 23)
        assertEquals(fecha, fechaDeMillis(millisDeFecha(fecha)))
    }

    @Test
    fun `el modo nocturno empieza a las 5 pm y dura hasta las 5 am`() {
        assertFalse(esModoNocturno(LocalDateTime.of(2026, 12, 8, 16, 59)))
        assertTrue(esModoNocturno(LocalDateTime.of(2026, 12, 8, 17, 0)))
        assertTrue(esModoNocturno(LocalDateTime.of(2026, 12, 9, 4, 59)))
        assertFalse(esModoNocturno(LocalDateTime.of(2026, 12, 9, 5, 0)))
    }

    @Test
    fun `madrugada pertenece al dia anterior`() {
        val cierre = LocalDateTime.of(2026, 11, 23, 2, 30)
        assertEquals(LocalDate.of(2026, 11, 22), fechaEfectiva(cierre))
    }

    @Test
    fun `las 5 de la manana ya son el mismo dia`() {
        val cierre = LocalDateTime.of(2026, 11, 23, 5, 0)
        assertEquals(LocalDate.of(2026, 11, 23), fechaEfectiva(cierre))
    }

    @Test
    fun `ordena por platos y desempata por nombre`() {
        val lineas = listOf(
            LineaConteo(1, "beto", 5),
            LineaConteo(2, "Ana", 5),
            LineaConteo(3, "Carlos", 7),
            LineaConteo(4, "Zoe", 0),
        )

        val resultado = ranking(lineas)

        assertEquals(listOf("Carlos", "Ana", "beto"), resultado.map { it.nombre })
        assertEquals(listOf(1, 2, 2), resultado.map { it.puesto })
    }

    @Test
    fun `empate comparte puesto y el siguiente no salta`() {
        val resultado = ranking(listOf(
            LineaConteo(1, "Ana", 7),
            LineaConteo(2, "beto", 5),
            LineaConteo(3, "Carlos", 7),
            LineaConteo(4, "Zoe", 0),
        ))
        assertEquals(listOf("Ana", "Carlos", "beto"), resultado.map { it.nombre })
        assertEquals(listOf(1, 1, 2), resultado.map { it.puesto })
    }

    @Test
    fun `tres empatados en primer lugar reciben oro`() {
        val resultado = ranking(listOf(
            LineaConteo(1, "Ana", 7),
            LineaConteo(2, "beto", 7),
            LineaConteo(3, "Carlos", 7),
            LineaConteo(4, "Zoe", 3),
        ))
        assertEquals(listOf("🥇", "🥇", "🥇", "🥈"), resultado.map { medalla(it.puesto) })
    }

    @Test
    fun `texto de cierre conserva formato y medallas`() {
        val lineas = listOf(
            LineaConteo(1, "María", 11),
            LineaConteo(2, "lyceth", 9),
            LineaConteo(3, "Sergio", 6),
            LineaConteo(4, "Kelly", 1),
        )

        val texto = textoCierre(LocalDate.of(2026, 11, 22), lineas)

        assertTrue(texto.startsWith("📊 REPORTE DE CIERRE — AULA 21"))
        assertTrue(texto.contains("🗓️ FECHA: domingo 22, de noviembre de 2026"))
        assertTrue(texto.contains("Venta total del día: 27 platos 👥"))
        assertTrue(texto.contains("🥇 María : 11 platos"))
        assertTrue(texto.contains("🥈 lyceth : 9 platos"))
        assertTrue(texto.contains("🥉 Sergio : 6 platos"))
        assertTrue(texto.contains("🏅 Kelly : 1 plato"))
        assertFalse(texto.contains("Kelly : 1 platos"))
    }

    @Test
    fun `medalla de bronce es tercero y trofeo desde cuarto`() {
        assertEquals("🥉", medalla(3))
        assertEquals("🏅", medalla(4))
    }

    @Test
    fun `ignora conteos en cero`() {
        val lineas = listOf(
            LineaConteo(1, "María", 0),
            LineaConteo(2, "Sergio", 3),
        )

        val texto = textoCierre(LocalDate.of(2026, 11, 22), lineas)

        assertFalse(texto.contains("María"))
        assertTrue(texto.contains("Sergio : 3 platos"))
    }

    @Test
    fun `resumen de cena separa trabajan y libres`() {
        val dia = LocalDate.of(2026, 11, 29)
        val seleccion = listOf(
            CenaSeleccion(dia, 1, "Uno", true, LocalDateTime.of(2026, 11, 29, 18, 0)),
            CenaSeleccion(dia, 2, "Dos", true, LocalDateTime.of(2026, 11, 29, 18, 0)),
            CenaSeleccion(dia, 3, "Tres", false, LocalDateTime.of(2026, 11, 29, 18, 0)),
        )

        val resumen = resumenCena(seleccion)

        assertEquals(2, resumen.trabajan)
        assertEquals(1, resumen.libres)
    }

    private fun cierre(id: Long, fecha: LocalDate, lineas: List<CierreLinea>) = Cierre(
        id = id,
        fechaHoraReal = fecha.atTime(18, 30),
        fechaEfectiva = fecha,
        totalPlatos = lineas.sumOf { it.platos },
        lineas = lineas,
    )

    @Test
    fun `el total del mes incluye el cierre de la semana que cruza de mes`() {
        val hoy = LocalDate.of(2026, 12, 1)
        val cierres = listOf(
            cierre(1, LocalDate.of(2026, 11, 30), listOf(CierreLinea(1, "Ana", 15))),
        )

        val resumen = resumenHistorial(cierres, hoy)

        assertEquals(15, resumen.totalMes)
        assertEquals(15, resumen.totalSemana)
        assertEquals(1, resumen.diasRegistrados)
    }

    @Test
    fun `con dias registrados pero sin platos no dice sin datos`() {
        val hoy = LocalDate.of(2026, 12, 1)
        val cierres = listOf(cierre(1, hoy, emptyList()))

        val resumen = resumenHistorial(cierres, hoy)

        assertEquals(1, resumen.diasRegistrados)
        assertTrue(resumen.sinPlatos)
        assertEquals(null, resumen.mejorDelMes)
    }

    @Test
    fun `mejor del mes suma los platos de todos los dias`() {
        val hoy = LocalDate.of(2026, 12, 10)
        val cierres = listOf(
            cierre(1, hoy, listOf(CierreLinea(1, "Ana", 3), CierreLinea(2, "Beto", 4))),
            cierre(2, hoy.minusDays(1), listOf(CierreLinea(1, "Ana", 6))),
        )

        val resumen = resumenHistorial(cierres, hoy)

        assertEquals("Ana" to 9, resumen.mejorDelMes)
        assertFalse(resumen.sinPlatos)
    }

    @Test
    fun `corregir conserva lineas de personas que ya no estan activas`() {
        val fecha = LocalDate.of(2026, 11, 22)
        val activos = listOf(Persona(id = 1, nombre = "Ana", rol = "Mesero", estado = "Activo"))
        val lineasOriginales = listOf(
            CierreLinea(1, "Ana", 5),
            CierreLinea(2, "Beto", 4),
        )
        val conteos = mapOf(1L to "8")

        val resultado = lineasParaCorregir(activos, lineasOriginales, conteos)

        assertEquals(
            listOf(LineaConteo(1, "Ana", 8), LineaConteo(2, "Beto", 4)),
            resultado.sortedBy { it.personaId },
        )
    }

    @Test
    fun `filtra cierres por texto fecha y persona`() {
        val cierres = listOf(
            cierre(1, LocalDate.of(2026, 11, 20), listOf(CierreLinea(1, "Ana", 5))),
            cierre(2, LocalDate.of(2026, 12, 1), listOf(CierreLinea(2, "Beto", 7))),
        )

        assertEquals(listOf(1L), filtrarCierres(cierres, "ana", null, null, null).map { it.id })
        assertEquals(
            listOf(2L),
            filtrarCierres(cierres, "", LocalDate.of(2026, 12, 1), null, null).map { it.id },
        )
        assertEquals(
            listOf(1L),
            filtrarCierres(cierres, "", null, LocalDate.of(2026, 11, 30), null).map { it.id },
        )
        assertEquals(
            listOf(2L),
            filtrarCierres(cierres, "", null, null, "Beto").map { it.id },
        )
    }
}
