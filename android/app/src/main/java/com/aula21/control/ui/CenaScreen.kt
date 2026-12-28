package com.aula21.control.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aula21.control.CenaViewModel
import com.aula21.control.data.Persona
import com.aula21.control.domain.formatearFechaTurno

@Composable
fun CenaScreen(
    vm: CenaViewModel,
    personas: List<Persona>,
    onCopiarCena: (String) -> Unit,
    onCompartirCena: (String) -> Unit,
    onIrAAjustes: () -> Unit,
) {
    LaunchedEffect(vm.fecha) {
        vm.recargar()
    }

    var dialogoInvitado by remember { mutableStateOf(false) }
    var nombreInvitado by remember { mutableStateOf("") }

    val visibles = vm.visibles
    val total = vm.totalIncluidos
    val trabajan = visibles.count { it.incluida }
    val libres = vm.seleccion.count { it.libre }
    val diurnos = vm.seleccion.count { it.turno == "diurno" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Cena del turno",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        formatearFechaTurno(vm.fecha),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "$total personas",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (vm.modoNocturno) {
                            "Cena de la noche: ${visibles.size}"
                        } else {
                            "$trabajan trabajan · $libres libres · $diurnos turno diurno"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        if (visibles.isEmpty() && !vm.cargando) {
            item {
                Card {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Cargá los días libres en Ajustes.")
                        Button(onClick = onIrAAjustes) {
                            Text("Ir a Ajustes")
                        }
                    }
                }
            }
        }

        items(visibles, key = { it.personaId }) { persona ->
            Card {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            persona.nombre,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        rolDe(personas, personaId = persona.personaId)?.let { EtiquetaRol(it) }
                    }
                    Checkbox(
                        checked = persona.incluida,
                        onCheckedChange = { vm.marcar(persona.personaId, it) },
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    nombreInvitado = ""
                    dialogoInvitado = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Agregar persona para esta cena")
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { onCopiarCena(vm.textoCena()) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text("Copiar cena")
                }
                Button(
                    onClick = { onCompartirCena(vm.textoCena()) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text("Compartir cena")
                }
            }
        }
    }

    if (dialogoInvitado) {
        AlertDialog(
            onDismissRequest = { dialogoInvitado = false },
            title = { Text("Agregar persona para esta cena") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = nombreInvitado,
                        onValueChange = { nombreInvitado = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("O elegí de la lista:", style = MaterialTheme.typography.labelMedium)
                    personas.filterNot { it.esPseudo }.forEach { persona ->
                        TextButton(
                            onClick = { nombreInvitado = persona.nombre },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(persona.nombre)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.agregarInvitado(nombreInvitado)
                        dialogoInvitado = false
                    },
                ) {
                    Text("Agregar")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogoInvitado = false }) {
                    Text("Cancelar")
                }
            },
        )
    }
}
