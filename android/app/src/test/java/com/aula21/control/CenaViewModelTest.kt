package com.aula21.control

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
        val vm = vmDeManana()
        esperar { !vm.cargando }
        val inicial = vm.totalIncluidos
        assertTrue(inicial > 0)
        val personaId = vm.seleccion.first { it.incluida }.personaId

        vm.marcar(personaId = personaId, incluida = false)
        esperar { vm.totalIncluidos == inicial - 1 }
        assertEquals(inicial - 1, vm.totalIncluidos)

        // Recarga desde disco: una nueva instancia de ViewModel.
        val vm2 = vmDeManana()
        esperar { !vm2.cargando }
        assertEquals(inicial - 1, vm2.totalIncluidos)
        assertTrue(vm2.seleccion.single { it.personaId == personaId }.incluida.not())
    }

    @Test
    fun `el viewModel expone el constructor que usa Compose`() {
        CenaViewModel::class.java.getConstructor(android.app.Application::class.java)
    }

    @Test
    fun `dos viewmodels comparten el repositorio y el mutex del contenedor`() {
        val recursos = Aula21Container(context)
        val main = MainViewModel(context, recursos)
        val cena = CenaViewModel(context, recursos)

        assertSame(recursos, main.recursos)
        assertSame(recursos, cena.recursos)
        assertSame(recursos.repositorio,(main.recursos.repositorio))
    }

    @Test
    fun `agregar invitado suma al total y al copy sin persistirlo`() {
        val vm = vmDeManana()
        esperar { !vm.cargando }
        val antes = vm.totalIncluidos

        vm.agregarInvitado("Invitado")

        assertEquals(antes + 1, vm.totalIncluidos)
        assertTrue("Invitado" in vm.textoCena())
        Repositorio(context).use { repo ->
            assertFalse(repo.cenaSeleccion(vm.fecha).any { it.nombre == "Invitado" })
        }
    }

    @Test
    fun `un invitado sigue en el total y el copy despues de marcar otra persona`() {
        val vm = vmDeManana()
        esperar { !vm.cargando }
        val antes = vm.totalIncluidos

        vm.agregarInvitado("Invitado")
        val personaId = vm.seleccion.first { it.personaId > 0 && it.incluida }.personaId
        vm.marcar(personaId, false)
        esperar { vm.seleccion.none { it.personaId == personaId && it.incluida } }

        assertEquals(antes, vm.totalIncluidos)
        assertTrue("Invitado" in vm.textoCena())
    }

    @Test
    fun `un invitado sigue visible en modo nocturno`() {
        val martesNoche = LocalDateTime.of(2026, 12, 8, 18, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { martesNoche }
        esperar { !vm.cargando }
        val antes = vm.totalIncluidos

        vm.agregarInvitado("Invitado")

        assertTrue(vm.visibles.any { it.nombre == "Invitado" })
        assertEquals(antes + 1, vm.totalIncluidos)
        assertTrue("Invitado" in vm.textoCena())
    }

    @Test
    fun `recargar toma la fecha y el modo del reloj actual`() {
        var ahora = LocalDateTime.of(2026, 12, 8, 10, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { ahora }
        esperar { !vm.cargando }
        assertEquals(java.time.LocalDate.of(2026, 12, 8), vm.fecha)

        ahora = LocalDateTime.of(2026, 12, 9, 18, 0)
        vm.recargar()

        esperar { vm.fecha == java.time.LocalDate.of(2026, 12, 9) && vm.modoNocturno }
    }

    @Test
    fun `el total de la cena excluye el turno diurno y cuenta a Alexandra`() {
        val martes = LocalDateTime.of(2026, 12, 8, 10, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { martes }
        esperar { !vm.cargando }

        assertFalse(vm.modoNocturno)
        assertFalse(vm.visibles.any { it.nombre == "Sergio" })
        assertTrue(vm.visibles.any { it.nombre == "administración" })
        assertEquals(11, vm.totalIncluidos)
    }

    @Test
    fun `despues de las 5 pm la cena oculta el turno diurno y muestra al resto`() {
        val martesNoche = LocalDateTime.of(2026, 12, 8, 18, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { martesNoche }
        esperar { !vm.cargando }

        assertTrue(vm.modoNocturno)
        assertEquals(
            setOf(
                "María", "lyceth", "administración", "Kelly", "Jeremías", "Ender",
                "Allan", "Carlos", "Anthony", "Gressy", "Margarito", "Yelimar",
            ),
            vm.visibles.map { it.nombre }.toSet(),
        )
        assertEquals(11, vm.totalIncluidos)
    }

    @Test
    fun `en la noche la cena incluye mesoneros y caja sin turno`() {
        val juevesNoche = LocalDateTime.of(2026, 12, 10, 18, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { juevesNoche }
        esperar { !vm.cargando }

        assertTrue(vm.visibles.any { it.nombre == "María" })
        assertTrue(vm.visibles.any { it.nombre == "Kelly" })
        assertTrue(vm.visibles.any { it.nombre == "Majo" })
        assertFalse(vm.visibles.any { it.nombre == "Sergio" })
        assertFalse(vm.visibles.any { it.nombre == "Gressy" })
        assertFalse(vm.visibles.any { it.nombre == "Yovanka" })
        assertEquals(15, vm.totalIncluidos)
    }

    @Test
    fun `antes de las 5 pm la cena muestra la lista normal`() {
        val martesManana = LocalDateTime.of(2026, 12, 8, 10, 0)
        val vm = CenaViewModel(context, Aula21Container(context)) { martesManana }
        esperar { !vm.cargando }

        assertFalse(vm.modoNocturno)
        assertTrue(vm.visibles.any { it.nombre == "Yelimar" })
        assertTrue(vm.visibles.any { it.nombre == "administración" })
        assertFalse(vm.visibles.any { it.nombre == "Majo" })
    }

    private fun vmDeManana(): CenaViewModel =
        CenaViewModel(context, Aula21Container(context)) {
            LocalDateTime.of(2026, 12, 8, 10, 0)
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
