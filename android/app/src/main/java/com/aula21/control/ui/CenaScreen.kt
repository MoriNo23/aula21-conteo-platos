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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aula21.control.CenaViewModel
import com.aula21.control.domain.formatearFechaTurno
import com.aula21.control.domain.resumenCena

@Composable
fun CenaScreen(
    vm: CenaViewModel,
    onCopiarCena: (String) -> Unit,
    onCompartirCena: (String) -> Unit,
    onIrAAjustes: () -> Unit,
) {
    LaunchedEffect(vm.fecha) {
        vm.recargar()
    }

    val total = vm.totalIncluidos
    val resumen = resumenCena(vm.seleccion)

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
                        "${resumen.trabajan} trabajan · ${resumen.libres} libres",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        if (vm.seleccion.isEmpty() && !vm.cargando) {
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

        items(vm.seleccion, key = { it.personaId }) { persona ->
            Card {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        persona.nombre,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Checkbox(
                        checked = persona.incluida,
                        onCheckedChange = { vm.marcar(persona.personaId, it) },
                    )
                }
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
}
