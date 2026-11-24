package com.aula21.control.ui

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aula21.control.MainViewModel
import com.aula21.control.data.Cierre
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.formatearFechaCorta
import com.aula21.control.domain.medalla
import com.aula21.control.domain.ranking
import com.aula21.control.domain.textoCierre
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

@Composable
fun HistorialScreen(vm: MainViewModel, alCompartir: (String) -> Unit) {
    if (vm.cargando && vm.cierres.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val hoy = LocalDate.now()
    val mesActual = YearMonth.from(hoy)
    val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val domingo = lunes.plusDays(6)

    val delMes = vm.cierres.filter { YearMonth.from(it.fechaEfectiva) == mesActual }
    val totalMes = delMes.sumOf { it.totalPlatos }
    val totalSemana = vm.cierres
        .filter { !it.fechaEfectiva.isBefore(lunes) && !it.fechaEfectiva.isAfter(domingo) }
        .sumOf { it.totalPlatos }
    val diasRegistrados = delMes.map { it.fechaEfectiva }.distinct().size
    val mejorMesero = delMes
        .flatMap { it.lineas }
        .groupBy { it.nombre }
        .mapValues { (_, lineas) -> lineas.sumOf { it.platos } }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key.lowercase() },
        )
        .firstOrNull()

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
                ResumenCard("Mes actual", "$totalMes platos", Modifier.weight(1f))
                ResumenCard("Semana", "$totalSemana platos", Modifier.weight(1f))
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ResumenCard("Días del mes", "$diasRegistrados", Modifier.weight(1f))
                ResumenCard(
                    "Mejor del mes",
                    mejorMesero?.let { "${it.key} (${it.value})" } ?: "sin datos",
                    Modifier.weight(1f),
                )
            }
        }

        if (vm.cierres.isEmpty()) {
            item {
                Card {
                    Text(
                        "Todavía no hay cierres guardados. El primero aparecerá aquí al guardarlo en la pestaña Cierre.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        items(vm.cierres, key = { it.id }) { cierre ->
            TarjetaCierre(cierre, alCompartir)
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
private fun TarjetaCierre(cierre: Cierre, alCompartir: (String) -> Unit) {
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
                Text(
                    "${medalla(linea.puesto)} ${linea.nombre} : ${linea.platos} " +
                        if (linea.platos == 1) "plato" else "platos",
                    style = MaterialTheme.typography.bodyMedium,
                )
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
