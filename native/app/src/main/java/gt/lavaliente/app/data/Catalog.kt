package gt.lavaliente.app.data

import gt.lavaliente.app.core.Days
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.GarmentType
import gt.lavaliente.app.data.db.Promotion
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServicePrice
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.db.UseCount
import gt.lavaliente.app.domain.PriceBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class CatalogData(
    val services: List<ServiceType> = emptyList(),
    val options: List<ServiceOption> = emptyList(),
    val prices: List<ServicePrice> = emptyList(),
    val promotions: List<Promotion> = emptyList(),
    val garments: List<GarmentType> = emptyList(),
) {
    private val names = garments.associate { it.id to it.name }

    fun book(day: String): PriceBook = PriceBook(services, options, prices, promotions, day)
    fun garmentName(id: String): String = names[id] ?: "Prenda"
}

/**
 * En qué lugar va cada prenda al recibir ropa: primero las que más llegan.
 *
 * El lugar se queda quieto. Quien atiende termina tocando «Camisa» sin buscarla,
 * y eso se pierde si la lista se reacomoda con cada boleta. Se vuelve a calcular
 * una vez por semana, o cuando ya hay más del doble de ropa que la vez anterior:
 * los primeros días no dicen mucho.
 */
data class GarmentOrder(val day: Long, val uses: Int, val ids: List<String>) {
    fun isStale(today: Long, usesNow: Int): Boolean = today - day >= 7 || today < day || usesNow > uses * 2

    override fun toString(): String = "$day|$uses|${ids.joinToString(",")}"

    companion object {
        fun parse(text: String?): GarmentOrder? {
            val parts = text?.split('|') ?: return null
            if (parts.size != 3) return null
            return GarmentOrder(parts[0].toLongOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2].split(',').filter(String::isNotEmpty))
        }

        fun of(garments: List<GarmentType>, uses: List<UseCount>, today: Long): GarmentOrder {
            val rank = uses.associate { it.id to it.uses }
            return GarmentOrder(
                today, uses.sumOf { it.uses },
                garments.sortedWith(compareByDescending<GarmentType> { rank[it.id] ?: 0 }.thenBy { it.sortOrder }).map { it.id },
            )
        }
    }

    /** Una prenda nueva entra al final, donde no mueve a las demás. */
    fun sort(garments: List<GarmentType>): List<GarmentType> {
        val place = ids.withIndex().associate { (index, id) -> id to index }
        return garments.sortedWith(compareBy<GarmentType> { place[it.id] ?: Int.MAX_VALUE }.thenBy { it.sortOrder })
    }
}

/** Servicios, precios, prendas y promociones: en memoria desde que abre la app. */
class Catalog(db: AppDb, prefs: Prefs, scope: CoroutineScope) {
    val data: StateFlow<CatalogData> = combine(
        db.catalog().services(),
        db.catalog().options(),
        db.catalog().prices(),
        db.catalog().promotions(),
        db.catalog().garments(),
    ) { services, options, prices, promotions, garments -> CatalogData(services, options, prices, promotions, garments) }
        .stateIn(scope, SharingStarted.Eagerly, CatalogData())

    /** Las prendas activas, primero las que más llegan a esta lavandería. */
    val garments: StateFlow<List<GarmentType>> = combine(
        db.catalog().garments(),
        db.catalog().garmentUses(System.currentTimeMillis() - 90 * 86_400_000L),
    ) { all, uses ->
        val active = all.filter { it.isActive }
        val today = Days.today().toEpochDay()
        val saved = GarmentOrder.parse(prefs.garmentOrder)
        val order = if (saved != null && !saved.isStale(today, uses.sumOf { it.uses })) {
            saved
        } else {
            GarmentOrder.of(all, uses, today).also { if (all.isNotEmpty()) prefs.garmentOrder = it.toString() }
        }
        order.sort(active)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun garmentName(id: String): String = data.value.garmentName(id)
    fun today(): PriceBook = data.value.book(Days.today().toString())
}
