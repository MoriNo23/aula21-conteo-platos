package com.aula21.control.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TurnosTest {

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repo: Repositorio

    @Before
    fun setUp() {
        context.deleteDatabase("aula21.db")
        repo = Repositorio(context)
    }

    @After
    fun tearDown() {
        repo.close()
        context.deleteDatabase("aula21.db")
    }

    @Test
    fun `gressy pasa a nocturno el dia que majo esta libre`() {
        val majo = repo.personas().first { it.nombre == "Majo" }.id
        val gressy = repo.personas().first { it.nombre == "Gressy" }.id

        repo.marcarTurnoSemana(2, majo, true)

        val turno = repo.turnosDelDia(2)[gressy]
        assertEquals("nocturno", turno?.tipo)
        assertFalse(turno?.manual ?: true)
    }

    @Test
    fun `al desmarcar a majo gressy vuelve a diurno`() {
        val majo = repo.personas().first { it.nombre == "Majo" }.id
        val gressy = repo.personas().first { it.nombre == "Gressy" }.id
        repo.marcarTurnoSemana(2, majo, true)
        assertEquals("nocturno", repo.turnosDelDia(2)[gressy]?.tipo)

        repo.marcarTurnoSemana(2, majo, false)

        assertEquals("diurno", repo.turnosDelDia(2)[gressy]?.tipo)
    }

    @Test
    fun `un turno marcado a mano gana sobre la regla`() {
        val majo = repo.personas().first { it.nombre == "Majo" }.id
        val gressy = repo.personas().first { it.nombre == "Gressy" }.id
        repo.marcarTurnoSemana(2, majo, true)

        repo.marcarTurno(2, gressy, "diurno")

        val turno = repo.turnosDelDia(2)[gressy]
        assertEquals("diurno", turno?.tipo)
        assertEquals(true, turno?.manual)
    }

    @Test
    fun `alexandra libre tambien cambia el turno de gressy`() {
        val alexandra = repo.personas().first { it.nombre == "administración" }.id
        val gressy = repo.personas().first { it.nombre == "Gressy" }.id

        repo.marcarTurnoSemana(4, alexandra, true)

        assertEquals("nocturno", repo.turnosDelDia(4)[gressy]?.tipo)
    }

    @Test
    fun `marcarTurno con null quita el turno`() {
        val gressy = repo.personas().first { it.nombre == "Gressy" }.id
        assertEquals("diurno", repo.turnosDelDia(1)[gressy]?.tipo)

        repo.marcarTurno(1, gressy, null)

        assertEquals(null, repo.turnosDelDia(1)[gressy])
    }
}
