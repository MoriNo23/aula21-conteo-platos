package com.aula21.control.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aula21.control.MainViewModel
import com.aula21.control.data.EstadoSync
import com.aula21.control.data.Persona
import com.aula21.control.domain.ReglasCierre

private val DIAS_SEMANA = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

@Composable
fun AjustesScreen(vm: MainViewModel) {
    val context = LocalContext.current
    var dialogoAbierto by remember { mutableStateOf(false) }
    var personaEditada by remember { mutableStateOf<Persona?>(null) }
    var confirmarReinicio by remember { mutableStateOf(false) }
    var diaExpandido by rememberSaveable { mutableStateOf<Int?>(null) }
    var url by remember { mutableStateOf(vm.urlServidor) }
    var clave by remember { mutableStateOf(vm.clave) }
    var nombre by remember { mutableStateOf(vm.nombreDispositivo) }
    LaunchedEffect(Unit) {
        vm.cargarTurnoSemana()
        vm.cargarTurnos()
    }
    val selectorImportacion = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.seleccionarArchivoImportacion(it) }
    }
    val selectorPersonalCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.seleccionarPersonalCsv(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Ajustes de personal",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            Text(
                "Solo los meseros con estado Activo aparecen en el cierre. Libre e Inactivo los saca del conteo sin borrar su historial.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            Button(
                onClick = {
                    personaEditada = null
                    dialogoAbierto = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Agregar persona")
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        vm.exportarPersonalCsv { archivo -> compartirArchivo(context, archivo) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Exportar personal CSV")
                }
                OutlinedButton(
                    onClick = {
                        selectorPersonalCsv.launch(arrayOf("text/csv", "text/plain", "*/*"))
                    },
                    enabled = !vm.importacionPersonalEnCurso && vm.vistaPersonal == null && vm.erroresPersonal.isEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (vm.importacionPersonalEnCurso) "Leyendo personal…" else "Importar personal CSV"
                    )
                }
            }
        }

        item {
            Text(
                "Cargar días libres",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            Text(
                "Marcá quién descansa (libre) cada día. Quien no esté marcado trabaja. " +
                    "El patrón se repite todas las semanas. Tocá D/N para cambiar el turno.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        for (dia in 1..7) {
            item(key = "turno-$dia") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                diaExpandido = if (diaExpandido == dia) null else dia
                            }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${DIAS_SEMANA[dia - 1]} · ${vm.turnoPorDia[dia].orEmpty().size} libres",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(if (diaExpandido == dia) "▴" else "▾")
                        }
                        if (diaExpandido == dia) {
                            vm.personas.filterNot { it.esPseudo }.forEach { persona ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = persona.id in vm.turnoPorDia[dia].orEmpty(),
                                        onCheckedChange = { vm.marcarTurnoSemana(dia, persona.id, it) },
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            persona.nombre,
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        EtiquetaRol(persona.rol)
                                    }
                                    val turno = vm.turnosPorDia[dia]?.get(persona.id)?.tipo
                                    TextButton(
                                        onClick = {
                                            vm.marcarTurno(
                                                dia,
                                                persona.id,
                                                when (turno) {
                                                    null -> "diurno"
                                                    "diurno" -> "nocturno"
                                                    else -> null
                                                },
                                            )
                                        },
                                    ) {
                                        Text(
                                            when (turno) {
                                                "diurno" -> "D"
                                                "nocturno" -> "N"
                                                else -> "—"
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Sincronización",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL del servidor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = clave,
                        onValueChange = { clave = it },
                        label = { Text("Clave") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = { nombre = it },
                        label = { Text("Nombre de este dispositivo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { vm.guardarConfiguracionSync(url, clave, nombre) },
                        enabled = !vm.sincronizando,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (vm.sincronizando) "Sincronizando…" else "Sincronizar ahora")
                    }
                    Text(
                        lineaDeEstado(vm),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { vm.exportarBaseDatos { archivo -> compartirArchivo(context, archivo) } },
                enabled = !vm.importacionEnCurso && vm.importacionPendiente == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Exportar base de datos")
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    selectorImportacion.launch(
                        arrayOf("application/octet-stream", "application/x-sqlite3", "*/*"),
                    )
                },
                enabled = !vm.importacionEnCurso && vm.importacionPendiente == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (vm.importacionEnCurso) "Procesando importación…" else "Importar base de datos",
                )
            }
        }

        item {
            Button(
                onClick = { confirmarReinicio = true },
                enabled = !vm.importacionEnCurso && vm.importacionPendiente == null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text("Reiniciar cierres")
            }
        }

        items(vm.personas, key = { it.id }) { persona ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        personaEditada = persona
                        dialogoAbierto = true
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                persona.nombre,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            EtiquetaRol(persona.rol)
                        }
                        if (persona.alias.isNotBlank()) {
                            Text(
                                "alias: ${persona.alias}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    EtiquetaEstado(persona.estado)
                }
            }
        }
    }

    if (dialogoAbierto) {
        DialogoPersona(
            inicial = personaEditada,
            onDismiss = { dialogoAbierto = false },
            onGuardar = { persona ->
                vm.guardarPersona(persona)
                dialogoAbierto = false
            },
        )
    }

    if (vm.vistaPersonal != null || vm.erroresPersonal.isNotEmpty()) {
        val previa = vm.vistaPersonal
        AlertDialog(
            onDismissRequest = {
                if (!vm.importacionPersonalEnCurso) vm.cancelarImportacionPersonal()
            },
            title = { Text("Importar personal CSV") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (vm.erroresPersonal.isNotEmpty()) {
                        Text("Errores en el archivo:", fontWeight = FontWeight.Bold)
                        vm.erroresPersonal.forEach { Text("• $it") }
                    } else if (previa != null) {
                        Text(
                            "Sin cambios: ${previa.sinCambios}. Quien no esté en el archivo quedará Inactivo " +
                                "y sin turnos ni días libres (su historial se conserva).",
                        )
                        if (previa.altas.isNotEmpty()) {
                            Text("\nAltas:", fontWeight = FontWeight.Bold)
                            previa.altas.forEach { Text("• $it") }
                        }
                        if (previa.cambios.isNotEmpty()) {
                            Text("\nCambios:", fontWeight = FontWeight.Bold)
                            previa.cambios.forEach { Text("• $it") }
                        }
                        if (previa.bajas.isNotEmpty()) {
                            Text("\nBajas por ausencia:", fontWeight = FontWeight.Bold)
                            previa.bajas.forEach { Text("• $it") }
                        }
                        if (previa.detalleTurnos.isNotEmpty()) {
                            Text("\nTurnos:", fontWeight = FontWeight.Bold)
                            previa.detalleTurnos.forEach { Text("• $it") }
                        }
                        if (previa.detalleLibres.isNotEmpty()) {
                            Text("\nDías libres:", fontWeight = FontWeight.Bold)
                            previa.detalleLibres.forEach { Text("• $it") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmarImportacionPersonal() },
                    enabled = !vm.importacionPersonalEnCurso && vm.erroresPersonal.isEmpty() && previa != null,
                ) {
                    Text(if (vm.importacionPersonalEnCurso) "Importando…" else "Importar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.cancelarImportacionPersonal() },
                    enabled = !vm.importacionPersonalEnCurso,
                ) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (vm.importacionPendiente != null) {
        AlertDialog(
            onDismissRequest = {
                if (!vm.importacionEnCurso) vm.cancelarImportacion()
            },
            title = { Text("¿Importar base de datos?") },
            text = {
                Text(
                    "Se reemplazarán todos los cierres y el personal actuales por los del archivo " +
                        "seleccionado. No se fusionan las bases. Antes de importarla se guardará un " +
                        "respaldo local de la base actual.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmarImportacion() },
                    enabled = !vm.importacionEnCurso,
                ) {
                    Text(if (vm.importacionEnCurso) "Importando…" else "Importar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.cancelarImportacion() },
                    enabled = !vm.importacionEnCurso,
                ) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (confirmarReinicio) {
        AlertDialog(
            onDismissRequest = { confirmarReinicio = false },
            title = { Text("¿Borrar todos los cierres?") },
            text = {
                val total = vm.cierres.size
                Text(
                    "Se eliminará${if (total == 1) "" else "n"} $total " +
                        "cierre${if (total == 1) "" else "s"} y sus líneas. " +
                        "El personal se conserva. Esta acción no se puede deshacer: " +
                        "exporta primero si quieres un respaldo.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.reiniciarCierres()
                        confirmarReinicio = false
                    },
                ) {
                    Text("Borrar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmarReinicio = false }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

/** La línea de estado de la sincronización: último sync, cola y último error. */
private fun lineaDeEstado(vm: MainViewModel): String {
    val partes = mutableListOf<String>()
    vm.ultimoSync?.takeIf { it.isNotBlank() }?.let {
        partes += "Último sync: ${it.replace('T', ' ').take(16)}"
    }
    if (vm.pendientesSync > 0) partes += "${vm.pendientesSync} cambios en cola"
    when (vm.estadoSync) {
        EstadoSync.SIN_CONFIGURAR -> partes += "Falta configurar el servidor"
        EstadoSync.SIN_CONEXION -> partes += "Sin conexión: ${vm.ultimoErrorSync}"
        EstadoSync.ERROR -> partes += "El servidor rechazó: ${vm.ultimoErrorSync}"
        EstadoSync.CONFLICTO -> partes += "Hay conflictos por resolver"
        else -> {}
    }
    return partes.joinToString(" · ")
}

@Composable
private fun EtiquetaEstado(estado: String) {
    val color = when (estado) {
        ReglasCierre.ESTADO_ACTIVO -> MaterialTheme.colorScheme.tertiaryContainer
        ReglasCierre.ESTADO_LIBRE -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val texto = when (estado) {
        ReglasCierre.ESTADO_ACTIVO -> MaterialTheme.colorScheme.onTertiaryContainer
        ReglasCierre.ESTADO_LIBRE -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = color, shape = RoundedCornerShape(50)) {
        Text(
            estado,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = texto,
        )
    }
}

@Composable
private fun DialogoPersona(
    inicial: Persona?,
    onDismiss: () -> Unit,
    onGuardar: (Persona) -> Unit,
) {
    var nombre by remember(inicial) { mutableStateOf(inicial?.nombre ?: "") }
    var alias by remember(inicial) { mutableStateOf(inicial?.alias ?: "") }
    var rol by remember(inicial) { mutableStateOf(inicial?.rol ?: ReglasCierre.ROL_MESERO) }
    var estado by remember(inicial) { mutableStateOf(inicial?.estado ?: ReglasCierre.ESTADO_ACTIVO) }
    var menuRol by remember { mutableStateOf(false) }
    var menuEstado by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (inicial == null) "Agregar persona" else "Editar persona")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = {
                        nombre = it
                        error = null
                    },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("Alias (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Box {
                    OutlinedButton(
                        onClick = { menuRol = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Rol: $rol")
                    }
                    DropdownMenu(
                        expanded = menuRol,
                        onDismissRequest = { menuRol = false },
                    ) {
                        ReglasCierre.ROLES.forEach { opcion ->
                            DropdownMenuItem(
                                text = { Text(opcion) },
                                onClick = {
                                    rol = opcion
                                    menuRol = false
                                },
                            )
                        }
                    }
                }

                Box {
                    OutlinedButton(
                        onClick = { menuEstado = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Estado: $estado")
                    }
                    DropdownMenu(
                        expanded = menuEstado,
                        onDismissRequest = { menuEstado = false },
                    ) {
                        ReglasCierre.ESTADOS.forEach { opcion ->
                            DropdownMenuItem(
                                text = { Text(opcion) },
                                onClick = {
                                    estado = opcion
                                    menuEstado = false
                                },
                            )
                        }
                    }
                }

                error?.let { mensaje ->
                    Text(mensaje, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (nombre.isBlank()) {
                        error = "Escribe un nombre"
                    } else {
                        onGuardar(
                            Persona(
                                id = inicial?.id ?: 0,
                                nombre = nombre.trim(),
                                rol = rol,
                                estado = estado,
                                alias = alias.trim(),
                                esPseudo = inicial?.esPseudo ?: false,
                            ),
                        )
                    }
                },
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}
