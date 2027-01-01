package com.u1.slicer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Use the slicer's own density-aware estimates, including the tower. A total
 * can only identify a particular spool when exactly one filament is in use.
 */
internal fun filamentNeeds(
    lengths: List<Float>,
    grams: List<Float>,
    totalGrams: Float,
): Map<Int, BigDecimal> {
    if (lengths.any { !it.isFinite() || it < 0f }) return emptyMap()
    val used = lengths.indices.filter { lengths[it] > 0f }
    val masses = when {
        grams.size == lengths.size && grams.indices.all {
            grams[it].isFinite() && grams[it] >= 0f && (grams[it] > 0f) == (lengths[it] > 0f)
        } -> used.associateWith { grams[it] }
        grams.isEmpty() && used.size == 1 && totalGrams.isFinite() && totalGrams > 0f ->
            mapOf(used.single() to totalGrams)
        else -> return emptyMap()
    }
    return masses.mapValues { (_, value) -> value.toBigDecimal().setScale(2, RoundingMode.CEILING) }
}

private val amountPattern = Regex("""(?:[0-9]{1,7}(?:[.,][0-9]{1,2})?|[.,][0-9]{1,2})""")

private fun parseAmount(input: String): BigDecimal? =
    input.trim().takeIf { amountPattern.matches(it) }?.replace(',', '.')?.toBigDecimal()

/** Compare decimal grams without float rounding at the exact-equality boundary. */
internal fun filamentMargin(available: String, needed: BigDecimal): BigDecimal? =
    parseAmount(available)?.minus(needed)

/** Keep exact per-row values for the sum, even for very small purge amounts. */
internal fun filamentCosts(needs: Map<Int, BigDecimal>, pricesPerKg: Map<Int, String>): Map<Int, BigDecimal> =
    needs.mapNotNull { (index, grams) ->
        val price = parseAmount(pricesPerKg[index].orEmpty()) ?: return@mapNotNull null
        index to (price * grams).movePointLeft(3)
    }.toMap()

internal fun displayFilamentCost(amount: BigDecimal): String {
    val rounded = amount.setScale(2, RoundingMode.HALF_UP)
    return if (amount.signum() > 0 && rounded.signum() == 0) "<0.01" else rounded.toPlainString()
}

internal fun filamentCostSummary(costs: Map<Int, BigDecimal>, rowCount: Int): String? {
    if (costs.isEmpty()) return null
    val amount = displayFilamentCost(costs.values.fold(BigDecimal.ZERO, BigDecimal::add))
    return if (costs.size == rowCount) "Estimated filament cost $amount"
    else "Partial filament cost $amount · ${costs.size} of $rowCount priced"
}

internal data class FilamentSupplySummary(val text: String, val warning: Boolean)

internal fun filamentSupplySummary(needs: Map<Int, BigDecimal>, available: Map<Int, String>): FilamentSupplySummary? {
    var invalid = 0
    var short = 0
    var exact = 0
    var checked = 0
    for ((index, grams) in needs) {
        val input = available[index]
        if (input.isNullOrBlank()) continue
        when (filamentMargin(input, grams)?.signum()) {
            null -> { invalid++; continue }
            -1 -> short++
            0 -> exact++
        }
        checked++
    }
    if (checked + invalid == 0) return null
    val text = buildString {
        append("$checked of ${needs.size} checked")
        if (invalid == 0 || short > 0) append(" · $short short")
        if (exact > 0) append(" · $exact with no margin")
        if (invalid > 0) append(" · $invalid invalid")
    }
    return FilamentSupplySummary(text, short + exact + invalid > 0)
}

@Composable
internal fun FilamentSupplyCheck(
    artifactId: Int,
    needs: Map<Int, BigDecimal>,
    physicalTools: Boolean,
) {
    if (needs.isEmpty()) return
    key(artifactId, needs, physicalTools) {
        var show by remember { mutableStateOf(false) }
        var priceMode by remember { mutableStateOf(false) }
        val prices = remember { mutableStateMapOf<Int, String>() }
        val costs = filamentCosts(needs, prices)
        val summary = filamentCostSummary(costs, needs.size)
        val available = remember { mutableStateMapOf<Int, String>() }
        val checked = filamentSupplySummary(needs, available)
        TextButton(onClick = { show = true }) {
            Text("Check remaining filament", color = Color(0xFFB9F6CA))
        }
        if (checked != null) {
            Text(
                checked.text,
                style = MaterialTheme.typography.bodySmall,
                color = if (checked.warning) Color(0xFFFFB74D) else Color.White,
            )
        }
        if (!show && prices.size > costs.size) {
            Text("Check invalid prices", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB74D))
        }
        if (!show && summary != null) {
            Text(summary, style = MaterialTheme.typography.bodySmall, color = Color.White)
        }
        if (show) AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("Remaining filament") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Enter net filament weight in grams, without the empty spool. Allow extra for print variation. Entries stay in this preview only.")
                    if (needs.size > 1) {
                        Text("If one spool supplies multiple rows, divide its available weight between them.")
                    }
                    if (priceMode) {
                        Text("Use the same currency for all prices per kg. Cost uses the estimated weight for this print.")
                    } else {
                        TextButton(onClick = { priceMode = true }) { Text("Estimate filament cost") }
                    }
                    needs.forEach { (index, needed) ->
                        val label = if (physicalTools) "E${index + 1}" else "Filament ${index + 1}"
                        val input = available[index].orEmpty()
                        val margin = filamentMargin(input, needed)
                        Text("$label · Estimated $needed g", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = input,
                            onValueChange = { if (it.isBlank()) available.remove(index) else available[index] = it },
                            label = { Text("$label available (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            isError = input.isNotBlank() && margin == null,
                            modifier = Modifier.fillMaxWidth(),
                            supportingText = {
                                when {
                                    input.isBlank() -> Text("Unchecked")
                                    margin == null -> Text("Enter 0 to 9999999.99 g with up to two decimals")
                                    margin.signum() < 0 -> Text("Short by ${margin.abs()} g", color = MaterialTheme.colorScheme.error)
                                    margin.signum() == 0 -> Text("No margin")
                                    else -> Text("Estimated surplus $margin g")
                                }
                            },
                        )
                        if (priceMode) {
                            val price = prices[index].orEmpty()
                            val cost = costs[index]
                            val invalid = price.isNotBlank() && cost == null
                            OutlinedTextField(
                                value = price,
                                onValueChange = { if (it.isBlank()) prices.remove(index) else prices[index] = it },
                                label = { Text("$label price per kg") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                isError = invalid,
                                modifier = Modifier.fillMaxWidth(),
                                supportingText = {
                                    when {
                                        invalid -> Text("Enter 0 to 9999999.99 with up to two decimals")
                                        cost != null -> Text("$label cost ${displayFilamentCost(cost)}")
                                        else -> Text("Unpriced")
                                    }
                                },
                            )
                        }
                    }
                    if (summary != null) Text(summary, style = MaterialTheme.typography.titleSmall)
                }
            },
            dismissButton = {
                TextButton(onClick = { available.clear(); prices.clear(); priceMode = false }) { Text("Clear") }
            },
            confirmButton = { TextButton(onClick = { show = false }) { Text("Done") } },
        )
    }
}
