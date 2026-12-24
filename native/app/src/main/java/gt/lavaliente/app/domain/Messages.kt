package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.firstName
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.DailyClosure
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Sale
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.db.chargeLabel
import gt.lavaliente.app.data.db.name

/*
 * Los mensajes que salen por WhatsApp. Los arma el teléfono con lo que ya sabe,
 * así que funcionan sin señal y dicen siempre lo mismo que la pantalla.
 */

const val BUSINESS = "Lavandería La Valiente"

private fun balanceLine(ticket: Ticket): String = when {
    ticket.balance > 0 && ticket.paid > 0 -> "Total ${ticket.order.total.quetzales()}, ya dejó ${ticket.paid.quetzales()}. *Saldo: ${ticket.balance.quetzales()}*"
    ticket.balance > 0 -> "*Total: ${ticket.order.total.quetzales()}*"
    ticket.balance < 0 && ticket.stage != Stage.DELIVERED -> "Pagado. Le devolvemos ${(-ticket.balance).quetzales()} al recoger."
    else -> "*Ya está pagado.*"
}

/** El comprobante que se manda al recibir la ropa. */
fun receiptMessage(ticket: Ticket, garmentName: (String) -> String): String = buildString {
    appendLine("*$BUSINESS*")
    appendLine("Boleta *${ticket.folio}*")
    appendLine("${ticket.day.long()}, ${Days.timeOf(ticket.order.createdAt).friendly()}")
    appendLine("Cliente: ${ticket.name}")
    if (ticket.garments.isNotEmpty()) {
        appendLine()
        ticket.garments.forEach { appendLine("${it.quantity} ${garmentName(it.garmentTypeId)}") }
        appendLine(if (ticket.pieces == 1) "Es 1 prenda." else "Son ${ticket.pieces} prendas.")
    }
    appendLine()
    ticket.charges.forEach { appendLine("${chargeLabel(it.description, it.quantity)}: ${it.amount.quetzales()}") }
    ticket.discounts.forEach { appendLine("${it.description}: -${it.amount.quetzales()}") }
    appendLine()
    appendLine(balanceLine(ticket))
    val left = ticket.order.deliveredAt
    if (ticket.stage == Stage.DELIVERED && left != null) {
        append("Entregada el ${Days.of(left).long()}. ¡Gracias por su confianza!")
    } else {
        append("Guarde este mensaje para recoger su ropa. ¡Gracias!")
    }
}

/** El aviso de que ya puede pasar. */
fun readyMessage(ticket: Ticket): String = buildString {
    appendLine("Hola ${firstName(ticket.name)}, le saluda $BUSINESS.")
    appendLine("Su ropa ya está lista. Boleta *${ticket.folio}*.")
    appendLine(balanceLine(ticket))
    append("¡Le esperamos!")
}

/** Para la ropa que lleva semanas en el estante. */
fun forgottenMessage(ticket: Ticket): String = buildString {
    appendLine("Hola ${firstName(ticket.name)}, le saluda $BUSINESS.")
    appendLine("Todavía tenemos su ropa de la boleta *${ticket.folio}*, que recibimos el ${ticket.day.long()}.")
    append("¿Cuándo le queda bien pasar por ella?")
}

/** Para cobrar sin incomodar. */
fun debtMessage(tickets: List<Ticket>): String = buildString {
    val total = tickets.sumOf { it.balance }
    appendLine("Hola ${firstName(tickets.first().name)}, le saluda $BUSINESS.")
    if (tickets.size == 1) {
        appendLine("Le quedó pendiente *${total.quetzales()}* de la boleta ${tickets.first().folio}.")
    } else {
        appendLine("Le quedó pendiente *${total.quetzales()}* de las boletas ${tickets.joinToString(", ") { it.folio }}.")
    }
    append("Puede pasar a pagarlo o hacer una transferencia. ¡Gracias!")
}

fun saleMessage(sale: Sale): String = buildString {
    appendLine("*$BUSINESS*")
    appendLine("Venta del ${Days.parse(sale.sale.saleDate).long()}")
    sale.items.forEach { appendLine("${it.quantity.quantity()} × ${it.name}: ${it.amount.quetzales()}") }
    appendLine("*Total: ${sale.sale.total.quetzales()}* (${Method.of(sale.sale.method).label.lowercase()})")
    append("¡Gracias por su compra!")
}

/** El resumen del día, para mandárselo a quien no estuvo. */
fun closureMessage(closure: DailyClosure): String = buildString {
    appendLine("*$BUSINESS*")
    appendLine("Cierre del ${Days.parse(closure.closeDate).long()}")
    appendLine()
    appendLine("Lavandería: ${closure.ordersIncome.quetzales()}")
    if (closure.suppliesIncome > 0) appendLine("Insumos vendidos: ${closure.suppliesIncome.quetzales()}")
    appendLine("Gastos: ${closure.expensesTotal.quetzales()}")
    appendLine("*Quedó: ${closure.netTotal.quetzales()}*")
    appendLine()
    appendLine("Efectivo que quedó: ${(closure.cashIncome - closure.cashExpenses).quetzales()}")
    if (closure.transferIncome > 0) appendLine("Entró por transferencia: ${closure.transferIncome.quetzales()}")
    append("Boletas entregadas: ${closure.ordersDelivered}")
    closure.notes?.takeIf(String::isNotBlank)?.let { append("\n\n$it") }
}
