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

    @Test
    fun `exportar y reimportar conserva personal turnos y libres`() {
        val personas = listOf(
            Persona(id = 1, nombre = "administración", rol = "Otro", estado = "Activo", esPseudo = true),
            Persona(id = 2, nombre = "Ana", rol = "Mesero", estado = "Activo", alias = "ani"),
            Persona(id = 3, nombre = "Beto", rol = "Cocina", estado = "Inactivo"),
        )
        val libres = mapOf(1 to setOf(2L), 3 to setOf(2L))
        val turnos = (1..7).associateWith { dia ->
            mapOf(2L to TurnoDelDia(2L, if (dia == 1) "nocturno" else "diurno", false))
        }

        val resultado = ImportadorPersonal.leer(ImportadorPersonal.exportar(personas, libres, turnos))

        assertTrue(resultado.errores.toString(), resultado.errores.isEmpty())
        assertEquals(listOf("Ana", "Beto"), resultado.filas.map { it.nombre })
        val ana = resultado.filas.first { it.nombre == "Ana" }
        assertEquals("ani", ana.alias)
        assertEquals((1..7).toSet(), ana.turnos.keys)
        assertEquals("nocturno", ana.turnos[1])
        assertEquals("diurno", ana.turnos[2])
        assertEquals(setOf(1, 3), ana.libres)
        val beto = resultado.filas.first { it.nombre == "Beto" }
        assertTrue(beto.turnos.isEmpty())
        assertTrue(beto.libres.isEmpty())
    }
}
