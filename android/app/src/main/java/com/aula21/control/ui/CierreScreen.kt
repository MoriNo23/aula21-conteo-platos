package com.aula21.control.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aula21.control.MainViewModel
import com.aula21.control.data.Persona
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.formatearFechaTurno
import com.aula21.control.domain.textoCierre
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun CierreScreen(vm: MainViewModel, alCompartir: (String) -> Unit) {
    val activos = remember(vm.personas) {
        vm.personas.filter { it.rol == ReglasCierre.ROL_MESERO && it.estado == ReglasCierre.ESTADO_ACTIVO }
    }
    val fecha = fechaEfectiva(vm.ahora)
    val lineas = activos.map { persona ->
        LineaConteo(
            personaId = persona.id,
            nombre = persona.nombre,
            platos = vm.conteos[persona.id]?.toIntOrNull() ?: 0,
        )
    }
    val total = lineas.sumOf { it.platos }
    val texto = textoCierre(fecha, lineas)
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            EncabezadoCierre(vm.ahora, fecha, total)
        }

        if (activos.isEmpty()) {
            item {
                Card {
                    Text(
                        "No hay meseros activos. Agrega o activa personal en Ajustes.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        items(activos, key = { it.id }) { persona ->
            FilaConteo(
                persona = persona,
                valor = vm.conteos[persona.id] ?: "",
                onCambio = { nuevo ->
                    vm.conteos[persona.id] = nuevo.filter { it.isDigit() }.take(3)
                    error = null
                },
            )
        }

        item {
            Text(
                "Vista previa WhatsApp",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        item {
            Card {
                SelectionContainer {
                    Text(
                        text = texto,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        error?.let { mensaje ->
            item {
                Text(mensaje, color = MaterialTheme.colorScheme.error)
            }
        }

        item {
            Button(
                onClick = {
                    if (total <= 0) {
                        error = "Ingresa al menos un plato"
                        return@Button
                    }
                    val elegidas = activos.mapNotNull { persona ->
                        val platos = vm.conteos[persona.id]?.toIntOrNull() ?: 0
                        if (platos > 0) LineaConteo(persona.id, persona.nombre, platos) else null
                    }
                    vm.guardarCierre(elegidas, alCompartir)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Guardar y compartir")
            }
        }

        item {
            Text(
                "La fecha se ajusta sola: un cierre antes de las 5:00 a. m. pertenece al turno del día anterior.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EncabezadoCierre(ahora: LocalDateTime, fecha: java.time.LocalDate, total: Int) {
    val madrugada = fecha != ahora.toLocalDate()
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
                "Cierre de platos",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                formatearFechaTurno(fecha),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "Guardado a las " + ahora.format(DateTimeFormatter.ofPattern("HH:mm")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (madrugada) {
                Text(
                    "Madrugada: corresponde al turno de ayer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "$total platos",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun FilaConteo(persona: Persona, valor: String, onCambio: (String) -> Unit) {
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            OutlinedTextField(
                value = valor,
                onValueChange = onCambio,
                modifier = Modifier.width(96.dp),
                singleLine = true,
                placeholder = { Text("0") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
}
