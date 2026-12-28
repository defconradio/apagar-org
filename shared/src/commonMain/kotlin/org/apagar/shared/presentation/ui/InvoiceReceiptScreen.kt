package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.DebtInvoice
import org.apagar.shared.presentation.InvoiceSaveState
import org.apagar.shared.presentation.ui.theme.DiscountGreen
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.receipt_check
import org.apagar.shared.resources.receipt_home
import org.apagar.shared.resources.receipt_reload
import org.apagar.shared.resources.receipt_share
import org.apagar.shared.resources.ar
import org.apagar.shared.resources.es
import org.apagar.shared.resources.us
import org.apagar.shared.resources.ve
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Suppress("FunctionNaming")
@Composable
fun InvoiceReceiptScreen(
    invoice: DebtInvoice,
    saveState: InvoiceSaveState,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InvoiceDialog(onDismiss = onDismiss, modifier = modifier, scrollContent = false) {
        Card(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onTap = {}) },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = HeroCream),
            border = BorderStroke(2.dp, HeroInk),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
                val compact = maxHeight < 280.dp
                val outerScroll = Modifier.verticalScroll(rememberScrollState())
                val innerScroll = Modifier.verticalScroll(rememberScrollState())
                Column(Modifier.fillMaxWidth().then(if (compact) outerScroll else Modifier)) {
                    Column(if (compact) Modifier else Modifier.weight(1f, fill = false).then(innerScroll)) {
                        ReceiptHeader(invoice)
                        ReceiptBase(invoice)
                        ReceiptItems(invoice)
                        ReceiptTotal(invoice)
                        ReceiptSaveStatus(saveState)
                    }
                    Spacer(Modifier.height(20.dp))
                    ReceiptPayment(invoice.invoiceId)
                    Spacer(Modifier.height(10.dp))
                    ReceiptActions(invoice, onReset, onDismiss)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptHeader(invoice: DebtInvoice) {
    Text(
        text = "FACTURA OFICIAL DE DEUDA SOBERANA",
        style = MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = when (invoice.country.code) {
                "VE" -> painterResource(Res.drawable.ve)
                "AR" -> painterResource(Res.drawable.ar)
                "US" -> painterResource(Res.drawable.us)
                "ES" -> painterResource(Res.drawable.es)
                else -> painterResource(Res.drawable.ve)
            },
            contentDescription = "Bandera de ${invoice.country.nameEs}",
            modifier = Modifier
                .width(36.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(3.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "N.º ${invoice.invoiceNumber} • ${invoice.country.code} • ${invoice.country.nameEs}",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = InkMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptBase(invoice: DebtInvoice) {
    Spacer(modifier = Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Spacer(modifier = Modifier.height(12.dp))

    // Base quota row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "Cuota base per cápita",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = formatUsd(invoice.basePerCapitaUsd),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }

    Spacer(modifier = Modifier.height(12.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Spacer(modifier = Modifier.height(12.dp))
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptItems(invoice: DebtInvoice) {
    invoice.lineItems.forEach { item ->
        val isSurcharge = item.amountUsd >= 0
        val accentColor = if (isSurcharge) StampRed else DiscountGreen
        val pctLabel = if (item.percentageChange >= 0) {
            "+${item.percentageChange}%"
        } else {
            "${item.percentageChange}%"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(
                    text = item.descriptionEs,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = pctLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
            Text(
                text = formatUsd(item.amountUsd, showSign = true),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptTotal(invoice: DebtInvoice) {
    Spacer(modifier = Modifier.height(12.dp))
    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "TOTAL A PAGAR",
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Left
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "${formatUsd(invoice.totalPayableUsd)} USD",
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineSmall,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.ExtraBold,
        color = StampRed,
        textAlign = TextAlign.End
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = "Plan de financiamiento a 40 años (480 cuotas): " +
            "${formatUsd(invoice.monthlyInstallment40YearsUsd)} USD / mes",
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = InkMuted
    )

    Spacer(modifier = Modifier.height(16.dp))
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptSaveStatus(saveState: InvoiceSaveState) {
    val (label, tint) = when (saveState) {
        InvoiceSaveState.Saving -> "Guardando factura en tu cuenta…" to InkMuted
        InvoiceSaveState.Saved -> "Factura guardada en tu cuenta" to DiscountGreen
        is InvoiceSaveState.Error -> saveState.message to StampRed
        InvoiceSaveState.Idle -> return
    }
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = tint,
        fontWeight = if (saveState == InvoiceSaveState.Saved) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun ReceiptPayment(invoiceId: String) {
    var paymentRequested by remember(invoiceId) { mutableStateOf(false) }
    Button(
        onClick = { paymentRequested = true },
        modifier = Modifier
            .widthIn(max = 540.dp)
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = HeroInk,
            contentColor = HeroCream
        )
    ) {
        Text("Pagar", fontWeight = FontWeight.Bold)
    }

    if (paymentRequested) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Pagos en línea disponibles próximamente.",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private const val COPY_CONFIRMATION_MS = 1800L

@Suppress("FunctionNaming")
@Composable
private fun ReceiptActions(invoice: DebtInvoice, onReset: () -> Unit, onDismiss: () -> Unit) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var copyCount by remember(invoice.invoiceId) { mutableIntStateOf(0) }
    val copied = copyCount > 0
    if (copied) {
        LaunchedEffect(invoice.invoiceId, copyCount) {
            delay(COPY_CONFIRMATION_MS)
            copyCount = 0
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        ReceiptActionIcon(
            label = if (copied) "Copiado" else "Compartir",
            icon = if (copied) Res.drawable.receipt_check else Res.drawable.receipt_share,
        ) {
            clipboardManager.setText(AnnotatedString(buildShareSummary(invoice)))
            copyCount++
        }
        ReceiptActionIcon("Inicio", Res.drawable.receipt_home, onDismiss)
        ReceiptActionIcon("Disputar", Res.drawable.receipt_reload, onReset)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionNaming")
@Composable
private fun ReceiptActionIcon(label: String, icon: DrawableResource, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = rememberTooltipState(),
        tooltip = { PlainTooltip { Text(label) } },
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(24.dp), tint = HeroInk)
        }
    }
}

private fun buildShareSummary(invoice: DebtInvoice): String = buildString {
    appendLine("FACTURA OFICIAL DE DEUDA SOBERANA #${invoice.invoiceNumber}")
    appendLine("${invoice.country.code} • ${invoice.country.nameEs}")
    appendLine("Total a pagar: ${formatUsd(invoice.totalPayableUsd)} USD")
    appendLine("480 cuotas mensuales de ${formatUsd(invoice.monthlyInstallment40YearsUsd)} USD")
    append("Calcula la tuya en apagar.org")
}
