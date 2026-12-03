package com.aula21.control.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AjustesSyncTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.getSharedPreferences("aula21_sync", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `el id de dispositivo se genera una vez y se conserva`() {
        val ajustes = AjustesSync(context)
        val id = ajustes.dispositivoId

        assertTrue(id.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")))
        assertEquals(id, AjustesSync(context).dispositivoId)
    }

    @Test
    fun `el cursor se guarda como entero y arranca en cero`() {
        val ajustes = AjustesSync(context)
        assertEquals(0L, ajustes.cursor)

        ajustes.cursor = 42L

        assertEquals(42L, AjustesSync(context).cursor)
    }

    @Test
    fun `la clave no aparece en el archivo de la base`() {
        val ajustes = AjustesSync(context)
        ajustes.clave = "clave-secreta-del-dueno"
        val repo = Repositorio(context)
        repo.personas()

        val bytes = context.getDatabasePath("aula21.db").readBytes()
        val texto = String(bytes, Charsets.ISO_8859_1)

        assertFalse(texto.contains("clave-secreta-del-dueno"))
        repo.close()
    }

    @Test
    fun `la url por defecto es el servidor de aula21`() {
        assertEquals("https://aula21-sync.aula21.workers.dev", AjustesSync(context).urlServidor)
    }

    @Test
    fun `sin clave no hay configuracion aunque la url tenga valor`() {
        val ajustes = AjustesSync(context)
        assertFalse(ajustes.hayConfiguracion())

        ajustes.clave = "clave"

        assertTrue(ajustes.hayConfiguracion())
    }
}
