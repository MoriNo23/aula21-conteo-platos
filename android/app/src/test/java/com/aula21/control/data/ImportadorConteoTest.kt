package com.aula21.control.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ImportadorConteoTest {

    private fun cierre(id: Long, fecha: LocalDate, uuid: String, vararg lineas: CierreLinea) = Cierre(
        id = id,
        fechaHoraReal = fecha.atTime(18, 30),
        fechaEfectiva = fecha,
        totalPlatos = lineas.sumOf { it.platos },
        lineas = lineas.toList(),
        encargado = "turno",
        estado = "contado",
        uuid = uuid,
    )

    @Test
    fun `exportar genera una fila por linea con BOM y cierre vacio`() {
        val conLineas = cierre(1, LocalDate.of(2026, 12, 1), "cierre-1", CierreLinea(7, "Ana", 5))
        val vacio = cierre(2, LocalDate.of(2026, 11, 30), "cierre-2")
        val texto = ImportadorConteo.exportar(listOf(vacio, conLineas)) { "uuid-$it" }

        assertTrue(texto.startsWith("\uFEFFuuid_cierre;"))
        assertTrue(texto.contains(";Ana;5;5;uuid-7"))
        assertTrue(texto.contains(";;0;0;"))
        assertTrue(texto.indexOf("cierre-1") < texto.indexOf("cierre-2"))
    }

    @Test
    fun `leer agrupa por uuid, acepta fecha con espacio y calcula la efectiva`() {
        val texto = "uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;estado;persona;platos;total_cierre;uuid_persona\n" +
            "c-1;2026-12-02 02:30;;turno;contado;Ana;5;99;u-ana\n" +
            "c-1;2026-12-02 02:30;;turno;contado;Beto;4;99;u-beto\n"
        val resultado = ImportadorConteo.leer(texto)

        assertTrue(resultado.errores.isEmpty())
        val cierre = resultado.cierres.single()
        assertEquals("c-1", cierre.uuid)
        assertEquals(LocalDate.of(2026, 12, 1), cierre.fechaEfectiva)
        assertEquals(listOf("Ana", "Beto"), cierre.lineas.map { it.persona })
        assertTrue(resultado.advertencias.any { it.contains("total", true) })
    }

    @Test
    fun `uuid vacio agrupa por clave natural`() {
        val texto = "uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;estado;persona;platos\n" +
            ";2026-12-01T18:30;2026-12-01;turno;contado;Ana;5\n" +
            ";2026-12-01T18:30;2026-12-01;turno;contado;Beto;2\n"
        val resultado = ImportadorConteo.leer(texto)
        assertTrue(resultado.errores.isEmpty())
        assertEquals(1, resultado.cierres.size)
        assertEquals(null, resultado.cierres.single().uuid)
    }

    @Test
    fun `duplicado, platos invalidos y estado invalido son errores`() {
        val base = "uuid_cierre;fecha_hora_real;fecha_efectiva;encargado;estado;persona;platos\n"
        val duplicado = ImportadorConteo.leer(
            base + "c-1;2026-12-01T18:30;2026-12-01;turno;contado;Ana;5\n" +
                "c-1;2026-12-01T18:30;2026-12-01;turno;contado;Ana;3\n"
        )
        assertTrue(duplicado.errores.any { it.contains("duplic", true) })

        val platos = ImportadorConteo.leer(base + "c-1;2026-12-01T18:30;2026-12-01;turno;contado;Ana;0\n")
        assertTrue(platos.errores.isNotEmpty())

        val estado = ImportadorConteo.leer(base + "c-1;2026-12-01T18:30;2026-12-01;turno;raro;Ana;5\n")
        assertTrue(estado.errores.any { it.contains("estado", true) })
    }
}
