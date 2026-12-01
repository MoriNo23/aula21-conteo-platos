package com.aula21.control

import android.content.Context
import com.aula21.control.data.Repositorio
import kotlinx.coroutines.sync.Mutex

class Aula21Container(context: Context) {
    var repositorio: Repositorio = Repositorio(context.applicationContext)
    val mutex: Mutex = Mutex()
}
