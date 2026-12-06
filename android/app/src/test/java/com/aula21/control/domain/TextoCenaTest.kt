package com.aula21.control.domain

import com.aula21.control.data.CenaSeleccion
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextoCenaTest {
    @Test
    fun `texto cena con total y nombres incluidos coincide con fixture`() {
        val fecha = LocalDate.of(2026, 11, 27)
        val seleccion = listOf(
            CenaSeleccion(fecha, 1, "Ana", incluida = true, registradoEn = LocalDateTime.of(2026, 11, 27, 8, 0)),
            CenaSeleccion(fecha, 2, "Beto", incluida = false, registradoEn = LocalDateTime.of(2026, 11, 27, 8, 0)),
            CenaSeleccion(fecha, 3, "Caro", incluida = true, registradoEn = LocalDateTime.of(2026, 11, 27, 8, 0)),
        )

        val texto = textoCena(fecha, seleccion)

        assertEquals(
            """
            🍽️ CENA DEL TURNO — AULA 21
            🗓️ FECHA: ${formatearFechaTurno(fecha)}
            Total para la cena: 2
            Ana
            Caro
            """.trimIndent(),
            texto,
        )
    }

    @Test
    fun `el texto de la cena no incluye turno diurno`() {
        val fecha = LocalDate.of(2026, 12, 8)
        val seleccion = listOf(
            CenaSeleccion(fecha, 1, "Sergio", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), turno = "diurno"),
            CenaSeleccion(fecha, 2, "Yelimar", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), turno = "nocturno"),
            CenaSeleccion(fecha, 3, "Alexandra", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0)),
        )

        val texto = textoCena(fecha, seleccion)

        assertFalse("Sergio" in texto)
        assertTrue("Yelimar" in texto)
        assertTrue("Alexandra" in texto)
        assertTrue("Total para la cena: 2" in texto)
    }

    @Test
    fun `el texto de la cena a las 5 pm oculta el turno diurno y trae al resto`() {
        val fecha = LocalDate.of(2026, 12, 8)
        val seleccion = listOf(
            CenaSeleccion(fecha, 1, "Sergio", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), turno = "diurno"),
            CenaSeleccion(fecha, 2, "Yelimar", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), turno = "nocturno"),
            CenaSeleccion(fecha, 3, "Carlos", incluida = false, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), libre = true, turno = "nocturno"),
            CenaSeleccion(fecha, 4, "Alexandra", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0)),
            CenaSeleccion(fecha, 5, "María", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0)),
        )

        val texto = textoCena(fecha, seleccion, modoNocturno = true)

        assertTrue("Yelimar" in texto)
        assertTrue("Alexandra" in texto)
        assertTrue("María" in texto)
        assertFalse("Sergio" in texto)
        assertFalse("Carlos" in texto)
        assertTrue("Total para la cena: 3" in texto)
    }

    @Test
    fun `en la noche se ven los nocturnos libres pero no los demas libres`() {
        val fecha = LocalDate.of(2026, 12, 8)
        val seleccion = listOf(
            CenaSeleccion(fecha, 1, "Carlos", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), libre = true, turno = "nocturno"),
            CenaSeleccion(fecha, 2, "Majo", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0), libre = true),
            CenaSeleccion(fecha, 3, "María", incluida = true, registradoEn = LocalDateTime.of(2026, 12, 8, 8, 0)),
        )

        assertEquals(
            listOf("Carlos", "María"),
            visiblesCena(seleccion, modoNocturno = true).map { it.nombre },
        )
    }

    @Test
    fun `texto cena ignora a quien libra`() {
        val fecha = LocalDate.of(2026, 11, 27)
        val seleccion = listOf(
            CenaSeleccion(
                fecha, 1, "Ana", incluida = true, libre = true,
                registradoEn = LocalDateTime.of(2026, 11, 27, 8, 0),
            ),
            CenaSeleccion(
                fecha, 2, "Beto", incluida = true,
                registradoEn = LocalDateTime.of(2026, 11, 27, 8, 0),
            ),
        )

        val texto = textoCena(fecha, seleccion)

        assertTrue("Total para la cena: 1" in texto)
        assertTrue("Beto" in texto)
        assertFalse("Ana" in texto)
    }
}
