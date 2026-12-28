package com.aula21.control.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aula21.control.MainViewModel
import com.aula21.control.data.Cierre
import com.aula21.control.data.Persona
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.filtrarCierres
import com.aula21.control.domain.lineasParaCorregir
import com.aula21.control.domain.formatearFechaCorta
import com.aula21.control.domain.fechaDeMillis
import com.aula21.control.domain.formatearFechaTurno
import com.aula21.control.domain.millisDeFecha
import com.aula21.control.domain.medalla
import com.aula21.control.domain.ranking
import com.aula21.control.domain.resumenHistorial
import com.aula21.control.domain.textoCierre
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HistorialScreen(
    vm: MainViewModel,
    alCompartir: (String) -> Unit,
    alCompartirArchivo: (java.io.File) -> Unit,
) {
    var dialogo by remember { mutableStateOf(false) }
    var fechaTurno by remember { mutableStateOf<LocalDate?>(null) }
    var fechaCorreccion by remember { mutableStateOf<LocalDate?>(null) }
    val conteosManuales = remember { mutableStateMapOf<Long, String>() }
    var sinCopy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busqueda by remember { mutableStateOf("") }
    var desde by remember { mutableStateOf<LocalDate?>(null) }
    var hasta by remember { mutableStateOf<LocalDate?>(null) }
    var personaFiltro by remember { mutableStateOf<String?>(null) }
    var menuPersonas by remember { mutableStateOf(false) }
    var cierreEnCorreccion by remember { mutableStateOf<Cierre?>(null) }
    val conteosCorreccion = remember { mutableStateMapOf<Long, String>() }
    val selectorConteoCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { vm.seleccionarConteoCsv(it) }
    }
    val activos = vm.personas.filter { it.rol == ReglasCierre.ROL_MESERO && it.estado == ReglasCierre.ESTADO_ACTIVO }
    val lineas = activos.mapNotNull { persona ->
        val platos = conteosManuales[persona.id]?.toIntOrNull() ?: 0
        if (platos > 0) LineaConteo(persona.id, persona.nombre, platos) else null
    }

    if (vm.cargando && vm.cierres.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val resumen = resumenHistorial(vm.cierres, vm.ahora.toLocalDate())
    val cierresFiltrados = filtrarCierres(vm.cierres, busqueda, desde, hasta, personaFiltro)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Historial",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ResumenCard("Mes actual", "${resumen.totalMes} platos", Modifier.weight(1f))
                ResumenCard("Semana", "${resumen.totalSemana} platos", Modifier.weight(1f))
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ResumenCard("Días del mes", "${resumen.diasRegistrados}", Modifier.weight(1f))
                ResumenCard(
                    "Mejor del mes",
                    resumen.mejorDelMes?.let { "${it.first} (${it.second})" }
                        ?: if (resumen.sinPlatos) "sin platos" else "sin datos",
                    Modifier.weight(1f),
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.exportarConteoCsv(alCompartirArchivo) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Exportar conteo CSV")
                }
                OutlinedButton(
                    onClick = {
                        selectorConteoCsv.launch(arrayOf("text/csv", "text/plain", "*/*"))
                    },
                    enabled = !vm.importacionConteoEnCurso && vm.vistaConteo == null && vm.erroresConteo.isEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (vm.importacionConteoEnCurso) "Leyendo conteo…" else "Importar conteo CSV"
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    label = { Text("Buscar por nombre o fecha") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoFecha(
                        fecha = desde,
                        etiqueta = "Desde",
                        alElegir = { desde = it },
                        modifier = Modifier.weight(1f),
                        corta = true,
                    )
                    CampoFecha(
                        fecha = hasta,
                        etiqueta = "Hasta",
                        alElegir = { hasta = it },
                        modifier = Modifier.weight(1f),
                        corta = true,
                    )
                }
                if (desde != null || hasta != null) {
                    TextButton(onClick = { desde = null; hasta = null }) {
                        Text("Quitar fechas")
                    }
                }
                Box {
                    OutlinedButton(
                        onClick = { menuPersonas = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Persona: ${personaFiltro ?: "todas"}")
                    }
                    DropdownMenu(
                        expanded = menuPersonas,
                        onDismissRequest = { menuPersonas = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("todas") },
                            onClick = { personaFiltro = null; menuPersonas = false },
                        )
                        vm.cierres.flatMap { it.lineas }.map { it.nombre }.distinct().sorted().forEach { nombre ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(nombre)
                                        rolDe(vm.personas, nombre = nombre)?.let { EtiquetaRol(it) }
                                    }
                                },
                                onClick = { personaFiltro = nombre; menuPersonas = false },
                            )
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    fechaTurno = null
                    conteosManuales.clear()
                    sinCopy = false
                    error = null
                    dialogo = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Registrar cierre manual")
            }
        }

        if (cierresFiltrados.isEmpty()) {
            item {
                Card {
                    Text(
                        "Todavía no hay cierres guardados. El primero aparecerá aquí al guardarlo en la pestaña Cierre.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        items(cierresFiltrados, key = { it.id }) { cierre ->
            TarjetaCierre(
                cierre = cierre,
                personas = vm.personas,
                alCompartir = alCompartir,
                onCorregir = {
                    cierreEnCorreccion = cierre
                    fechaCorreccion = cierre.fechaEfectiva
                    conteosCorreccion.clear()
                    cierre.lineas.forEach { linea ->
                        conteosCorreccion[linea.personaId] = linea.platos.toString()
                    }
                    error = null
                },
            )
        }
    }

    if (dialogo) {
        AlertDialog(
            onDismissRequest = { dialogo = false },
            title = { Text("Agregar cierre de descanso") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CampoFecha(
                        fecha = fechaTurno,
                        etiqueta = "Fecha del turno",
                        alElegir = {
                            fechaTurno = it
                            error = null
                        },
                    )

                    error?.let { mensaje ->
                        Text(mensaje, color = MaterialTheme.colorScheme.error)
                    }

                    for (persona in activos) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    persona.nombre,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                EtiquetaRol(persona.rol)
                            }
                            OutlinedTextField(
                                value = conteosManuales[persona.id] ?: "",
                                onValueChange = { valor ->
                                    conteosManuales[persona.id] =
                                        valor.filter { it.isDigit() }.take(3)
                                    error = null
                                },
                                modifier = Modifier.width(96.dp),
                                singleLine = true,
                                placeholder = { Text("0") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = sinCopy,
                            onCheckedChange = { sinCopy = it },
                        )
                        Text("No generar copy (ya lo envié a WhatsApp)")
                    }

                    if (!sinCopy) {
                        fechaTurno?.let {
                            SelectionContainer {
                                Text(
                                    textoCierre(it, lineas),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val fecha = fechaTurno
                        when {
                            fecha == null -> error = "Elige la fecha del turno"
                            lineas.isEmpty() -> error = "Ingresa al menos un plato"
                            else -> {
                                vm.guardarCierreManual(
                                    fecha,
                                    lineas,
                                    if (sinCopy) null else alCompartir,
                                )
                                dialogo = false
                            }
                        }
                    },
                ) {
                    Text(if (sinCopy) "Solo guardar" else "Guardar y compartir")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogo = false }) {
                    Text("Cancelar")
                }
            },
        )
    }

    cierreEnCorreccion?.let { cierre ->
        val lineasCorregidas = lineasParaCorregir(activos, cierre.lineas, conteosCorreccion)
        AlertDialog(
            onDismissRequest = { cierreEnCorreccion = null },
            title = { Text("Corregir cierre") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Se guardará el valor anterior en auditoría. La fila original no se borra.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    CampoFecha(
                        fecha = fechaCorreccion,
                        etiqueta = "Fecha del cierre",
                        alElegir = {
                            fechaCorreccion = it
                            error = null
                        },
                    )
                    error?.let { mensaje ->
                        Text(mensaje, color = MaterialTheme.colorScheme.error)
                    }
                    for (persona in activos) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    persona.nombre,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                EtiquetaRol(persona.rol)
                            }
                            OutlinedTextField(
                                value = conteosCorreccion[persona.id] ?: "",
                                onValueChange = { valor ->
                                    conteosCorreccion[persona.id] = valor.filter { it.isDigit() }.take(3)
                                    error = null
                                },
                                modifier = Modifier.width(96.dp),
                                singleLine = true,
                                placeholder = { Text("0") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (lineasCorregidas.isEmpty()) {
                            error = "Ingresa al menos un plato"
                        } else {
                            vm.corregirCierre(cierre.id, fechaCorreccion ?: cierre.fechaEfectiva, lineasCorregidas)
                            cierreEnCorreccion = null
                        }
                    },
                ) {
                    Text("Guardar corrección")
                }
            },
            dismissButton = {
                TextButton(onClick = { cierreEnCorreccion = null }) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (vm.vistaConteo != null || vm.erroresConteo.isNotEmpty()) {
        val previa = vm.vistaConteo
        AlertDialog(
            onDismissRequest = {
                if (!vm.importacionConteoEnCurso) vm.cancelarImportacionConteo()
            },
            title = { Text("Importar conteo CSV") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (vm.erroresConteo.isNotEmpty()) {
                        Text("Errores en el archivo:", fontWeight = FontWeight.Bold)
                        vm.erroresConteo.forEach { Text("• $it") }
                    } else if (previa != null) {
                        Text("Sin cambios: ${previa.sinCambios}. Los cierres que no vienen en el archivo no se tocan.")
                        if (previa.nuevos.isNotEmpty()) {
                            Text("\nNuevos:", fontWeight = FontWeight.Bold)
                            previa.nuevos.forEach { Text("• $it") }
                        }
                        if (previa.reemplazos.isNotEmpty()) {
                            Text("\nA reemplazar:", fontWeight = FontWeight.Bold)
                            previa.reemplazos.forEach { Text("• $it") }
                        }
                        if (previa.errores.isNotEmpty()) {
                            Text("\nErrores:", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                            previa.errores.forEach { Text("• $it") }
                        }
                        if (previa.advertencias.isNotEmpty()) {
                            Text("\nAdvertencias:", fontWeight = FontWeight.Bold)
                            previa.advertencias.forEach { Text("• $it") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmarImportacionConteo() },
                    enabled = !vm.importacionConteoEnCurso && vm.erroresConteo.isEmpty() &&
                        previa?.errores?.isEmpty() == true,
                ) {
                    Text(if (vm.importacionConteoEnCurso) "Importando…" else "Importar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.cancelarImportacionConteo() },
                    enabled = !vm.importacionConteoEnCurso,
                ) {
                    Text("Cancelar")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampoFecha(
    fecha: LocalDate?,
    etiqueta: String,
    alElegir: (LocalDate) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    corta: Boolean = false,
) {
    var abierto by remember { mutableStateOf(false) }
    val estado = rememberDatePickerState(
        initialSelectedDateMillis = fecha?.let(::millisDeFecha),
    )
    OutlinedButton(
        onClick = { abierto = true },
        modifier = modifier,
    ) {
        Text(
            fecha?.let {
                "$etiqueta: ${if (corta) formatearFechaCorta(it) else formatearFechaTurno(it)}"
            } ?: "Elegir ${etiqueta.lowercase()}",
        )
    }
    if (abierto) {
        DatePickerDialog(
            onDismissRequest = { abierto = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        estado.selectedDateMillis?.let { millis ->
                            alElegir(fechaDeMillis(millis))
                        }
                        abierto = false
                    },
                    enabled = estado.selectedDateMillis != null,
                ) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { abierto = false }) {
                    Text("Cancelar")
                }
            },
        ) {
            DatePicker(state = estado, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

@Composable
private fun ResumenCard(titulo: String, valor: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                titulo,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                valor,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun TarjetaCierre(
    cierre: Cierre,
    personas: List<Persona>,
    alCompartir: (String) -> Unit,
    onCorregir: () -> Unit,
) {
    val lineas = ranking(
        cierre.lineas.map { LineaConteo(it.personaId, it.nombre, it.platos) },
    )

    Card {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "${formatearFechaCorta(cierre.fechaEfectiva)} ${cierre.fechaEfectiva.year}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Guardado " + cierre.fechaHoraReal.format(DateTimeFormatter.ofPattern("HH:mm")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${cierre.totalPlatos} platos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            for (linea in lineas) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "${medalla(linea.puesto)} ${linea.nombre} : ${linea.platos} " +
                            if (linea.platos == 1) "plato" else "platos",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    rolDe(personas, nombre = linea.nombre)?.let { EtiquetaRol(it) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCorregir) {
                    Text("Corregir")
                }
                TextButton(
                    onClick = {
                        alCompartir(
                            textoCierre(
                                cierre.fechaEfectiva,
                                cierre.lineas.map {
                                    LineaConteo(it.personaId, it.nombre, it.platos)
                                },
                            ),
                        )
                    },
                ) {
                    Text("Compartir de nuevo")
                }
            }
        }
    }
}
