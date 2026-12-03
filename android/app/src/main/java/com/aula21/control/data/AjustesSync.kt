package com.aula21.control.data

import android.content.Context
import android.os.Build
import java.util.UUID

/**
 * Ajustes de sincronización guardados en `SharedPreferences` (nunca en la base de datos,
 * porque la base se exporta y se comparte por WhatsApp).
 */
class AjustesSync(context: Context) {

    companion object {
        const val URL_POR_DEFECTO = "https://aula21-sync.aula21.workers.dev"
    }

    private val preferencias = context.applicationContext
        .getSharedPreferences("aula21_sync", Context.MODE_PRIVATE)

    var urlServidor: String
        get() = preferencias.getString("url_servidor", URL_POR_DEFECTO) ?: URL_POR_DEFECTO
        set(valor) {
            preferencias.edit().putString("url_servidor", valor.trim()).apply()
        }

    var clave: String
        get() = preferencias.getString("clave", "") ?: ""
        set(valor) {
            preferencias.edit().putString("clave", valor.trim()).apply()
        }

    var nombreDispositivo: String
        get() = preferencias.getString("nombre_dispositivo", "Celular de ${Build.MODEL}") ?: ""
        set(valor) {
            preferencias.edit().putString("nombre_dispositivo", valor.trim()).apply()
        }

    val dispositivoId: String
        get() {
            val guardado = preferencias.getString("dispositivo_id", null)
            if (!guardado.isNullOrBlank()) return guardado
            val nuevo = UUID.randomUUID().toString()
            preferencias.edit().putString("dispositivo_id", nuevo).apply()
            return nuevo
        }

    var cursor: Long
        get() = preferencias.getLong("cursor", 0L)
        set(valor) {
            preferencias.edit().putLong("cursor", valor).apply()
        }

    var ultimoSyncEn: String
        get() = preferencias.getString("ultimo_sync", "") ?: ""
        set(valor) {
            preferencias.edit().putString("ultimo_sync", valor).apply()
        }

    var ultimoError: String
        get() = preferencias.getString("ultimo_error", "") ?: ""
        set(valor) {
            preferencias.edit().putString("ultimo_error", valor).apply()
        }

    fun hayConfiguracion(): Boolean = urlServidor.isNotBlank() && clave.isNotBlank()
}
