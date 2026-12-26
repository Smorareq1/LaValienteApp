package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.data.db.Product
import gt.lavaliente.app.data.db.ProductLot
import gt.lavaliente.app.data.db.SupplySaleItem

/** Lo que sale de un lote para cubrir una venta. */
data class Taken(val lot: ProductLot, val quantity: Long, val amount: Cents)

/** Un producto como está en el estante ahora mismo. */
data class ShelfItem(val product: Product, val lots: List<ProductLot>) {
    private val sellable = lots.filter { it.salePrice != null && it.quantityAvailable > 0 }
    val available: Long = lots.sumOf { it.quantityAvailable.coerceAtLeast(0) }
    val forSale: Long = sellable.sumOf { it.quantityAvailable }

    /** El precio del siguiente que se venda; si se acabó, el del último lote. */
    val price: Cents? = sellable.firstOrNull()?.salePrice ?: lots.lastOrNull { it.salePrice != null }?.salePrice

    /**
     * Se vende del lote más viejo primero, igual que en el servidor. Lo que no
     * alcance se cobra al precio del último: el estante manda sobre la pantalla, y
     * no se deja a un cliente esperando por un conteo atrasado.
     */
    fun take(quantity: Long): List<Taken> {
        var left = quantity
        val taken = ArrayList<Taken>()
        for (lot in sellable) {
            if (left <= 0) break
            val part = minOf(left, lot.quantityAvailable)
            taken += Taken(lot, part, Fixed2.multiply(lot.salePrice!!, part))
            left -= part
        }
        val last = sellable.lastOrNull() ?: lots.lastOrNull { it.salePrice != null }
        if (left > 0 && last != null) taken += Taken(last, left, Fixed2.multiply(last.salePrice!!, left))
        return taken
    }

    fun cost(quantity: Long): Cents = take(quantity).sumOf { it.amount }

    companion object {
        /** Descuenta lo vendido en este teléfono que el servidor aún no sabe. */
        fun of(products: List<Product>, lots: List<ProductLot>, unsynced: List<SupplySaleItem>): List<ShelfItem> {
            val sold = unsynced.groupBy { it.lotId }.mapValues { (_, items) -> items.sumOf { it.quantity } }
            val byProduct = lots
                .map { it.copy(quantityAvailable = it.quantityAvailable - (sold[it.id] ?: 0)) }
                .sortedWith(compareBy({ it.receivedAt }, { it.lotNumber }))
                .groupBy { it.productId }
            return products.map { ShelfItem(it, byProduct[it.id].orEmpty()) }
        }
    }
}
