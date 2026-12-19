package com.aula21.control.ui

import android.content.ClipData
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aula21.control.Actualizador
import com.aula21.control.Aula21Container
import com.aula21.control.DialogoActualizacion
import com.aula21.control.CenaViewModel
import com.aula21.control.MainViewModel
import com.aula21.control.data.DecisionConflicto
import com.aula21.control.data.Diffs
import java.io.File

private enum class Pantalla(val etiqueta: String, val icono: ImageVector) {
    CIERRE("Cierre", Icons.Filled.Check),
    HISTORIAL("Historial", Icons.AutoMirrored.Filled.List),
    CENA("Cena", Icons.Filled.Person),
    AJUSTES("Ajustes", Icons.Filled.Settings),
}

@Composable
fun Aula21App() {
    val context = LocalContext.current
    val recursos = remember { Aula21Container(context.applicationContext) }
    val actualizador = remember { Actualizador(context.applicationContext, "conteo") }
    val factory = viewModelFactory {
        initializer {
            MainViewModel(this[APPLICATION_KEY] as Application, recursos)
        }
        initializer {
            CenaViewModel(this[APPLICATION_KEY] as Application, recursos)
        }
    }
    val vm: MainViewModel = viewModel(factory = factory)
    val cenaVm: CenaViewModel = viewModel(factory = factory)
    val snackbar = remember { SnackbarHostState() }
    var indice by rememberSaveable { mutableIntStateOf(0) }
    val pantalla = Pantalla.entries[indice]

    LaunchedEffect(pantalla) {
        if (pantalla == Pantalla.CIERRE) vm.refrescarAhora()
    }

    LaunchedEffect(Unit) {
        vm.sincronizar()
    }

    LaunchedEffect(Unit) {
        actualizador.buscar()
    }

    LaunchedEffect(vm.mensaje) {
        vm.mensaje?.let { texto ->
            snackbar.showSnackbar(texto)
            vm.limpiarMensaje()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Pantalla.entries.forEachIndexed { i, item ->
                    NavigationBarItem(
                        selected = i == indice,
                        onClick = { indice = i },
                        icon = { Icon(item.icono, contentDescription = item.etiqueta) },
                        label = { Text(item.etiqueta) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (pantalla) {
                Pantalla.CIERRE -> CierreScreen(vm) { texto ->
                    compartirTexto(context, texto)
                }
                Pantalla.HISTORIAL -> HistorialScreen(
                    vm = vm,
                    alCompartir = { texto -> compartirTexto(context, texto) },
                    alCompartirArchivo = { archivo -> compartirArchivo(context, archivo) },
                )
                Pantalla.CENA -> CenaScreen(
                    vm = cenaVm,
                    personas = vm.personas,
                    onCopiarCena = { texto -> copiarTexto(context, texto) },
                    onCompartirCena = { texto -> compartirTexto(context, texto) },
                    onIrAAjustes = { indice = Pantalla.AJUSTES.ordinal },
                )
                Pantalla.AJUSTES -> AjustesScreen(vm)
            }
        }
    }

    vm.conflicto?.let { conflicto ->
        DialogoConflicto(
            uuid = conflicto.uuid,
            diff = if (conflicto.servidor != null) {
                Diffs.calcular(conflicto.servidor, conflicto.lineas, conflicto.tuyo)
            } else {
                Diffs.calcularPersona(conflicto.personaServidor, conflicto.tuyo)
            },
            onTomarServidor = { vm.resolverConflicto(DecisionConflicto.TOMAR_SERVIDOR) },
            onMantenerMio = { vm.resolverConflicto(DecisionConflicto.MANTENER_MIO) },
            onAhoraNo = { vm.cerrarConflicto() },
        )
    }

    DialogoActualizacion(actualizador)
}

private fun copiarTexto(context: Context, texto: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("Cena", texto))
}

private fun compartirTexto(context: Context, texto: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, texto)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir reporte"))
}

internal fun compartirArchivo(context: Context, archivo: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Respaldo Aula21")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir respaldo"))
}
