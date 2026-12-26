package gt.lavaliente.app.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.domain.DELIVERY
import gt.lavaliente.app.domain.DRY
import gt.lavaliente.app.domain.HAND_WASH
import gt.lavaliente.app.domain.PICKUP
import gt.lavaliente.app.domain.URGENT
import gt.lavaliente.app.domain.WASH_BY_WEIGHT
import gt.lavaliente.app.domain.WASH_TUB

/**
 * Un dibujo por prenda, para reconocerla sin leer.
 *
 * Se busca por palabras y no por nombre exacto: una prenda nueva del catálogo
 * también encuentra el suyo. El orden importa: "toalla de manos" antes que "toalla".
 */
private val BY_WORD = listOf(
    "mano" to R.drawable.g_toalla_mano, "toalla" to R.drawable.g_toalla, "edredon" to R.drawable.g_edredon,
    "poncho" to R.drawable.g_edredon, "chamarra" to R.drawable.g_edredon, "cobertor" to R.drawable.g_cobertor,
    "colcha" to R.drawable.g_cobertor, "frazada" to R.drawable.g_cobertor, "chumpa" to R.drawable.g_chumpa,
    "chaqueta" to R.drawable.g_chumpa, "abrigo" to R.drawable.g_chumpa, "camiseta" to R.drawable.g_camiseta,
    "camisa" to R.drawable.g_camisa, "blusa" to R.drawable.g_blusa, "falda" to R.drawable.g_falda, "corte" to R.drawable.g_falda,
    "licra" to R.drawable.g_licra, "mixto" to R.drawable.g_mixtos, "media" to R.drawable.g_medias, "calcet" to R.drawable.g_medias,
    "pantalon" to R.drawable.g_pantalon, "jean" to R.drawable.g_pantalon, "pants" to R.drawable.g_pants, "pijama" to R.drawable.g_pants,
    "playera" to R.drawable.g_polo, "polo" to R.drawable.g_polo, "nino" to R.drawable.g_bebe, "bebe" to R.drawable.g_bebe,
    "sabana" to R.drawable.g_sabana, "cortina" to R.drawable.g_toalla, "funda" to R.drawable.g_funda, "almohada" to R.drawable.g_funda,
    "short" to R.drawable.g_short, "sueter" to R.drawable.g_sueter, "vestido" to R.drawable.g_vestido,
)

@DrawableRes
fun garmentPicture(name: String): Int {
    val key = normalized(name)
    return BY_WORD.firstOrNull { it.first in key }?.second ?: R.drawable.g_camiseta
}

@Composable
fun GarmentIcon(name: String, size: Dp = 48.dp, modifier: Modifier = Modifier, on: Boolean = true) =
    Image(painterResource(remember(name) { garmentPicture(name) }), null, modifier.size(size).alpha(if (on) 1f else 0.4f))

@DrawableRes
fun serviceIcon(code: String): Int = when (code) {
    WASH_BY_WEIGHT -> R.drawable.f_peso
    WASH_TUB -> R.drawable.f_tina
    DRY -> R.drawable.f_secado
    HAND_WASH -> R.drawable.f_mano
    "extra_softener" -> R.drawable.f_suavizante
    "extra_spin" -> R.drawable.f_centrifugado
    "extra_dry_time" -> R.drawable.f_reloj
    URGENT -> R.drawable.f_rayo
    PICKUP -> R.drawable.f_entrada
    DELIVERY -> R.drawable.f_moto
    else -> R.drawable.f_jabon
}
