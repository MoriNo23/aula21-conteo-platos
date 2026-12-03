package com.aula21.control

import android.content.Context
import com.aula21.control.data.AjustesSync
import com.aula21.control.data.Repositorio
import com.aula21.control.data.Sincronizador
import com.aula21.control.data.SyncApi
import com.aula21.control.data.SyncCliente
import kotlinx.coroutines.sync.Mutex

class Aula21Container(context: Context, val api: SyncApi? = null) {
    var repositorio: Repositorio = Repositorio(context.applicationContext)
    val mutex: Mutex = Mutex()
    val ajustesSync = AjustesSync(context.applicationContext)

    fun sincronizador(): Sincronizador {
        val cliente = api ?: SyncCliente(
            ajustesSync.urlServidor,
            ajustesSync.clave,
            ajustesSync.dispositivoId,
            ajustesSync.nombreDispositivo,
        )
        return Sincronizador(repositorio, cliente, ajustesSync, mutex)
    }
}
