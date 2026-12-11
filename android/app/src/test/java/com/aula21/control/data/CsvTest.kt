package com.aula21.control.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {

    @Test
    fun `detecta punto y coma, ignora BOM y conserva comillas`() {
        val texto = "\uFEFFnombre;nota\nAna;\"hola;mundo\""
        val resultado = Csv.leer(texto)
        assertEquals(';', resultado.separador)
        assertEquals(listOf("nombre", "nota"), resultado.filas[0].campos)
        assertEquals(listOf("Ana", "hola;mundo"), resultado.filas[1].campos)
        assertEquals(2, resultado.filas[1].numeroLinea)
    }

    @Test
    fun `detecta coma y tab como separador`() {
        assertEquals(',', Csv.leer("a,b\n1,2").separador)
        assertEquals('\t', Csv.leer("a\tb\n1\t2").separador)
    }

    @Test
    fun `soporta CRLF y comillas escapadas`() {
        val resultado = Csv.leer("a;b\r\n\"x\"\"y\";z\r\n")
        assertEquals(2, resultado.filas.size)
        assertEquals(listOf("x\"y", "z"), resultado.filas[1].campos)
    }

    @Test
    fun `linea escapa solo cuando hace falta`() {
        assertEquals("Ana;5", Csv.linea(listOf("Ana", "5")))
        assertEquals("\"hola;mundo\";5", Csv.linea(listOf("hola;mundo", "5")))
        assertEquals("\"con \"\"comillas\"\"\";5", Csv.linea(listOf("con \"comillas\"", "5")))
    }

    @Test
    fun `normaliza encabezados en minusculas y sin tildes`() {
        assertEquals("miercoles", Csv.normalizarEncabezado("Miércoles "))
        assertEquals("libre_mar", Csv.normalizarEncabezado("Libre Mar"))
    }
}
