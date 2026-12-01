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
