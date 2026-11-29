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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aula21.control.MainViewModel
import com.aula21.control.data.Persona
import java.time.LocalDate

private val ROLES = listOf("Mesero", "Barra", "Cocina", "Caja", "Gerencia", "Seguridad", "Mantenimiento", "Otro")
private val ESTADOS = listOf("Activo", "Libre", "Inactivo")

@Composable
fun AjustesScreen(vm: MainViewModel) {
    val context = LocalContext.current
    var dialogoAbierto by remember { mutableStateOf(false) }
    var personaEditada by remember { mutableStateOf<Persona?>(null) }
    var confirmarReinicio by remember { mutableStateOf(false) }
    var fechaTurnoTexto by remember { mutableStateOf(vm.fechaTurno.toString()) }
    val fechaTurno = runCatching { LocalDate.parse(fechaTurnoTexto.trim()) }.getOrNull()
    LaunchedEffect(fechaTurno) {
        if (fechaTurno != null) vm.cargarTurno(fechaTurno)
    }
    val selectorImportacion = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.seleccionarArchivoImportacion(it) }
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
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Cargar días libres",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Marcá quién trabaja ese día. Quien no esté marcado está libre.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = fechaTurnoTexto,
                        onValueChange = { fechaTurnoTexto = it },
                        label = { Text("Fecha (AAAA-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (fechaTurno == null) {
                        Text(
                            "Fecha inválida",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        vm.personas.filter { it.nombre != "administración" }.forEach { persona ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = persona.id in vm.turnoIds,
                                    onCheckedChange = { vm.marcarTurno(fechaTurno, persona.id, it) },
                                )
                                Text(persona.nombre, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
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
                        Text(
                            persona.nombre,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            persona.rol + if (persona.alias.isNotBlank()) " · alias: ${persona.alias}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

@Composable
private fun EtiquetaEstado(estado: String) {
    val color = when (estado) {
        "Activo" -> MaterialTheme.colorScheme.tertiaryContainer
        "Libre" -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val texto = when (estado) {
        "Activo" -> MaterialTheme.colorScheme.onTertiaryContainer
        "Libre" -> MaterialTheme.colorScheme.onSecondaryContainer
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
    var rol by remember(inicial) { mutableStateOf(inicial?.rol ?: "Mesero") }
    var estado by remember(inicial) { mutableStateOf(inicial?.estado ?: "Activo") }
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
                        ROLES.forEach { opcion ->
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
                        ESTADOS.forEach { opcion ->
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
