package com.aula21.control.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportadorPersonalTest {

    @Test
    fun `turno base con override ninguno y libre por dia`() {
        val texto = "nombre;rol;estado;alias;turno;turno_lun;turno_mar;libre_lun;libre_mar\n" +
            "Sergio;Mesero;Activo;;diurno;ninguno;;X;\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.errores.isEmpty())
        val sergio = resultado.filas.single()
        assertEquals(setOf(2, 3, 4, 5, 6, 7), sergio.turnos.keys)
        assertEquals(setOf(1), sergio.libres)
    }

    @Test
    fun `duplicado por mayusculas es error y no devuelve filas`() {
        val texto = "nombre;rol;estado\nAna;Mesero;Activo\nANA;Mesero;Activo\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.filas.isEmpty())
        assertTrue(resultado.errores.any { it.contains("duplic", true) })
    }

    @Test
    fun `rol, estado y turno fuera de catalogo son error`() {
        val texto = "nombre;rol;estado;turno\nAna;Cheff;Nope;tarde\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.filas.isEmpty())
        assertTrue(resultado.errores.size >= 3)
    }

    @Test
    fun `no activo con turno o libres es error`() {
        val texto = "nombre;rol;estado;turno\nAna;Mesero;Inactivo;diurno\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.filas.isEmpty())
        assertTrue(resultado.errores.any { it.contains("no activa", true) })
    }

    @Test
    fun `la fila administracion es error`() {
        val texto = "nombre;rol;estado\nadministración;Mesero;Activo\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.filas.isEmpty())
        assertTrue(resultado.errores.any { it.contains("administración", true) })
    }

    @Test
    fun `encabezado sin nombre es error`() {
        val resultado = ImportadorPersonal.leer("rol;estado\nMesero;Activo\n")
        assertTrue(resultado.filas.isEmpty())
        assertTrue(resultado.errores.any { it.contains("nombre", true) })
    }

    @Test
    fun `valores en minusculas se guardan canonicos`() {
        val texto = "nombre;rol;estado;turno\nAna;mesero;activo;DIURNO\n"
        val resultado = ImportadorPersonal.leer(texto)
        assertTrue(resultado.errores.isEmpty())
        assertEquals("Mesero", resultado.filas.single().rol)
        assertEquals("Activo", resultado.filas.single().estado)
        assertEquals("diurno", resultado.filas.single().turnos[1])
    }
}
