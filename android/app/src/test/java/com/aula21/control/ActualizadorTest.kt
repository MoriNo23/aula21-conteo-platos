package com.aula21.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ActualizadorTest {
    private fun json(versionCode: Int) =
        """{"app":"x","versionCode":$versionCode,"versionName":"0.11","apkUrl":"https://x/apk","sha256":"abc","tamano":123,"notas":"n"}"""

    @Test
    fun `hay actualizacion solo si el versionCode del servidor es mayor`() {
        assertNull(leerActualizacion(json(10), 10))
        assertNull(leerActualizacion(json(9), 10))
        val nueva = leerActualizacion(json(11), 10)!!
        assertEquals(11, nueva.versionCode)
        assertEquals("0.11", nueva.versionName)
        assertEquals("n", nueva.notas)
        assertEquals(123L, nueva.tamano)
    }

    @Test
    fun `ignora respuestas sin url o sin sha256`() {
        assertNull(leerActualizacion("""{"versionCode":99,"apkUrl":"","sha256":"abc"}""", 1))
        assertNull(leerActualizacion("""{"versionCode":99,"apkUrl":"https://x","sha256":""}""", 1))
    }
}
