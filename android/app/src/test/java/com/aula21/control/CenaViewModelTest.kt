package com.aula21.control

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import com.aula21.control.data.Repositorio
import com.aula21.control.domain.fechaEfectiva
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CenaViewModelTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.deleteDatabase("aula21.db")
    }

    @After
    fun tearDown() {
        context.deleteDatabase("aula21.db")
    }

    @Test
    fun `marcar cambia el total y persiste al recargar`() {
        sembrarTurnoHoy()
        val vm = CenaViewModel(context)
        esperar { !vm.cargando }
        val inicial = vm.totalIncluidos
        assertTrue(inicial > 0)
        val personaId = vm.seleccion.first { it.incluida }.personaId

        vm.marcar(personaId = personaId, incluida = false)
        esperar { vm.totalIncluidos == inicial - 1 }
        assertEquals(inicial - 1, vm.totalIncluidos)

        // Recarga desde disco: una nueva instancia de ViewModel.
        val vm2 = CenaViewModel(context)
        esperar { !vm2.cargando }
        assertEquals(inicial - 1, vm2.totalIncluidos)
        assertTrue(vm2.seleccion.single { it.personaId == personaId }.incluida.not())
    }

    @Test
    fun `el viewModel expone el constructor que usa Compose`() {
        CenaViewModel::class.java.getConstructor(android.app.Application::class.java)
    }

    @Test
    fun `cada operacion usa una conexion nueva para ver la base importada`() {
        sembrarTurnoHoy()
        val abiertas = mutableListOf<Repositorio>()
        val vm = CenaViewModel(context, abrirRepositorio = {
            Repositorio(context).also { abiertas += it }
        })

        esperar { !vm.cargando }
        assertEquals(1, abiertas.size)

        val personaId = vm.seleccion.first { it.incluida }.personaId
        vm.marcar(personaId = personaId, incluida = false)
        esperar { vm.seleccion.single { it.personaId == personaId }.incluida.not() }

        // Una para marcar y otra para la recarga que sigue al marcaje.
        assertEquals(3, abiertas.size)
    }

    private fun sembrarTurnoHoy() {
        val dia = fechaEfectiva(LocalDateTime.now())
        Repositorio(context).use { repo ->
            repo.personas().filter { it.nombre != "administración" }.forEach {
                repo.marcarTurno(dia, it.id, true)
            }
        }
    }

    private fun esperar(condicion: () -> Boolean) {
        val limite = System.nanoTime() + 5_000_000_000L
        while (!condicion() && System.nanoTime() < limite) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("La condición no se cumplió a tiempo", condicion())
    }
}
