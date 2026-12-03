package com.aula21.control.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.aula21.control.data.DiffConflicto

/**
 * El conflicto, campo por campo: qué tiene el servidor y qué tenemos nosotros.
 * "Ahora no" deja el cambio en la cola para otro momento.
 */
@Composable
fun DialogoConflicto(
    uuid: String,
    diff: DiffConflicto,
    onTomarServidor: () -> Unit,
    onMantenerMio: () -> Unit,
    onAhoraNo: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onAhoraNo,
        title = { Text("Conflicto: ${uuid.take(8)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (diff.campos.isEmpty() && diff.lineas.isEmpty()) {
                    Text(
                        "No hay versión del servidor para comparar. Podés mantener lo tuyo para reintentar.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                diff.campos.forEach { campo ->
                    Text(
                        "${campo.etiqueta}: ${campo.antes} → ${campo.despues}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                diff.lineas.forEach { linea ->
                    Text(
                        "${linea.nombre}: ${linea.antes ?: "—"} → ${linea.despues ?: "—"}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onTomarServidor) {
                Text("Tomar el del servidor")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onMantenerMio) {
                    Text("Mantener lo mío")
                }
                TextButton(onClick = onAhoraNo) {
                    Text("Ahora no")
                }
            }
        },
    )
}
