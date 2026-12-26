package gt.lavaliente.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import gt.lavaliente.app.Container
import gt.lavaliente.app.Core
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.InventoryMovement
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Product
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.str
import gt.lavaliente.app.domain.ShelfItem
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Pad
import gt.lavaliente.app.ui.kit.PadText
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * Cambios de administración: van directo al sistema, y lo que resultó baja de
 * una vez para que la pantalla ya lo muestre.
 */
suspend fun <T> Container.online(core: Core, block: suspend Api.() -> T): T {
    val result = api.block()
    core.sync.runOnce()
    return result
}

@Composable
fun ProductPicture(product: Product, size: Dp) {
    val api = LocalContainer.current.api
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Tone.Fondo), Alignment.Center) {
        Glyph(R.drawable.f_insumos, Tone.Cielo, size * 0.5f)
        if (product.imagePath != null) {
            // La ruta cambia con cada foto nueva: sirve de llave para el caché.
            val url = remember(product.id, product.imagePath) { api.url("inventory/products/${product.id}/image") + "?v=" + product.imagePath.hashCode() }
            AsyncImage(url, product.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun ShelfScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val shelf = remember { core.till.shelf }.live(null).value
    Page(
        "Insumos", { nav.back() },
        bottom = if (!access.can("inventory.manage")) null else ({
            BigButton("Agregar un producto", { nav.open(ProductRoute()) }, icon = R.drawable.ic_add, height = 58.dp)
        }),
    ) {
        when {
            shelf == null -> Loading()
            shelf.isEmpty() -> Empty(R.drawable.f_insumos, "Todavía no hay productos", "Agregá el jabón, el cloro o lo que se venda y se use aquí.")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shelf.sortedBy { !it.product.isActive }, key = { it.product.id }) { item ->
                    Panel {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { nav.open(ProductRoute(item.product.id)) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProductPicture(item.product, 76.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.product.name, style = Type.Head)
                                Text(leftLabel(item), style = Type.Strong, color = if (item.available < 300) Tone.Ambar else Tone.Tinta)
                                Text(
                                    if (!item.product.isActive) "Ya no se usa" else item.price?.let { "Se vende a ${it.quetzales()}" } ?: "Solo para usar aquí",
                                    style = Type.Small, color = Tone.Gris,
                                )
                            }
                            Glyph(R.drawable.ic_chevron_right, Tone.Gris)
                        }
                    }
                }
            }
        }
    }
}

private enum class ShelfTask { ARRIVED, USED, COUNT, PRICE, EDIT, PHOTO }

@Composable
fun ProductScreen(productId: String?) {
    if (productId == null) return NewProductScreen()
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val shelf = remember { core.till.shelf }.live(null).value
    val movements by remember(productId) { core.db.stock().movements(productId) }.live(emptyList())
    var task by rememberSaveable { mutableStateOf<ShelfTask?>(null) }
    val item = shelf?.firstOrNull { it.product.id == productId }
    val manages = access.can("inventory.manage")
    Page(item?.product?.name ?: "Producto", { nav.back() }) {
        if (item == null) {
            Loading()
            return@Page
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Panel(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = manages, onClickLabel = "Cambiar la foto") { task = ShelfTask.PHOTO }) {
                        ProductPicture(item.product, 104.dp)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(leftLabel(item), style = Type.Title, color = if (item.available < 300) Tone.Ambar else Tone.Tinta)
                        Text(item.price?.let { "Se vende a ${it.quetzales()}" } ?: "Solo para usar aquí", style = Type.Body, color = Tone.Gris)
                    }
                }
            }
            if (manages) BigButton("Llegó más", { task = ShelfTask.ARRIVED }, icon = R.drawable.ic_add)
            if (access.can("inventory.adjust")) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Se usó aquí", { task = ShelfTask.USED }, Modifier.weight(1f), icon = R.drawable.ic_remove, enabled = item.available > 0)
                    QuietButton("Recontar", { task = ShelfTask.COUNT }, Modifier.weight(1f), icon = R.drawable.f_lapiz, enabled = item.lots.isNotEmpty())
                }
            }
            if (manages) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Precio", { task = ShelfTask.PRICE }, Modifier.weight(1f), icon = R.drawable.f_etiqueta, enabled = item.lots.isNotEmpty())
                    QuietButton("Nombre y foto", { task = ShelfTask.EDIT }, Modifier.weight(1f), icon = R.drawable.f_camara)
                }
            }
            if (movements.isNotEmpty()) {
                SectionTitle("Lo que ha pasado")
                Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    movements.forEachIndexed { index, move ->
                        if (index > 0) Rule()
                        Movement(move)
                    }
                }
            }
        }
    }
    if (item != null) when (task) {
        ShelfTask.ARRIVED -> ArrivedSheet(item) { task = null }
        ShelfTask.USED -> CountSheet("¿Cuánto se usó?", item, used = true) { task = null }
        ShelfTask.COUNT -> CountSheet("¿Cuántos hay de verdad?", item, used = false) { task = null }
        ShelfTask.PRICE -> PriceSheet(item) { task = null }
        ShelfTask.EDIT, ShelfTask.PHOTO -> EditProductSheet(item.product) { task = null }
        null -> Unit
    }
}

@Composable
private fun Movement(move: InventoryMovement) {
    // Una venta anulada vuelve como ajuste, atada a lo que se había vendido.
    val voided = move.movementType == "adjustment" && move.supplySaleItemId != null
    val (label, sign) = when {
        voided -> "Venta anulada" to "+"
        move.movementType == "purchase_in" -> "Llegó" to "+"
        move.movementType == "sale_out" -> "Se vendió" to "-"
        move.movementType == "internal_use" -> "Se usó aquí" to "-"
        else -> "Conteo corregido" to if (move.quantity > 0) "+" else "-"
    }
    val note = move.notes?.takeIf { it.isNotBlank() && !voided }?.let { "\n$it" }.orEmpty()
    Amount(
        "$label, ${Days.of(move.createdAt).friendly()}$note",
        sign + kotlin.math.abs(move.quantity).quantity(), color = if (sign == "+") Tone.Verde else Tone.Tinta,
    )
}

@Composable
private fun ArrivedSheet(item: ShelfItem, onClose: () -> Unit) {
    val core = LocalCore.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    val scope = container.scope
    val lastPrice = item.lots.lastOrNull { it.salePrice != null }?.salePrice
    var step by rememberSaveable { mutableStateOf(0) }
    var count by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf(PadText.of(lastPrice ?: 0)) }
    var forSale by rememberSaveable { mutableStateOf(lastPrice != null || item.lots.isEmpty()) }
    var fromTill by rememberSaveable { mutableStateOf(true) }
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    val quantity = PadText.value(count)
    val total = PadText.value(cost)
    val sale = PadText.value(price)
    // Tres preguntas, una a la vez, cada una con su teclado.
    when (step) {
        0 -> Sheet("¿Cuántos llegaron?", onClose) {
            Text(count.ifEmpty { "0" }, style = Type.Huge, color = if (count.isEmpty()) Tone.Gris else Tone.Tinta)
            Pad(count, { count = it }, maxUnits = 4)
            BigButton("Seguir", { step = 1 }, enabled = quantity > 0)
        }
        1 -> Sheet("¿Cuánto costó todo?", onClose) {
            Text(if (cost.isEmpty()) "Q0" else "Q$cost", style = Type.Huge, color = if (cost.isEmpty()) Tone.Gris else Tone.Tinta)
            if (total > 0) Text("Sale a ${Fixed2.divideHalfUp(total * 100, quantity).quetzales()} cada uno.", style = Type.Body, color = Tone.Gris)
            Pad(cost, { cost = it })
            BigButton(if (total > 0) "Seguir" else "Seguir sin anotar el costo", { step = 2 })
        }
        else -> Sheet("¿Se vende o se usa aquí?", onClose) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Choice("Se vende", forSale, { forSale = true }, Modifier.weight(1f), R.drawable.f_etiqueta)
                Choice("Se usa aquí", !forSale, { forSale = false }, Modifier.weight(1f), R.drawable.f_lavadora)
            }
            if (forSale) {
                Text("Cada uno a ${if (price.isEmpty()) "Q0" else "Q$price"}", style = Type.Big, color = Tone.Tinta)
                Pad(price, { price = it }, key = 50.dp)
            }
            if (total > 0) {
                Choice("Anotar ${total.quetzales()} como gasto de hoy", fromTill, { fromTill = !fromTill }, Modifier.fillMaxWidth(), if (fromTill) R.drawable.f_listo else null)
                if (fromTill) MethodPicker(method, { method = it })
            }
            BigButton("Guardar", {
                onClose()
                notices.attempt {
                    container.online(core) {
                        post(
                            "inventory/products/${item.product.id}/lots",
                            jsonOf(
                                "quantity_received" to Fixed2.wire(quantity),
                                "sale_price" to if (forSale) Fixed2.wire(sale) else null,
                                "unit_cost" to if (total > 0 && !fromTill) Fixed2.wire(Fixed2.divideHalfUp(total * 100, quantity)) else null,
                                "received_at" to Days.today(),
                                "expense" to if (total > 0 && fromTill) jsonOf("total" to Fixed2.wire(total), "method" to method.wire) else null,
                            ),
                        )
                    }
                    notices.say("Entraron ${quantity.quantity()} de ${item.product.name.lowercase()}.")
                }
            }, enabled = !forSale || sale > 0, icon = R.drawable.ic_check)
        }
    }
}

/** Lo usado sale de lo más viejo; un conteo corregido, también. */
@Composable
private fun CountSheet(title: String, item: ShelfItem, used: Boolean, onClose: () -> Unit) {
    val core = LocalCore.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var text by rememberSaveable { mutableStateOf("") }
    val value = PadText.value(text)
    val change = if (used) -value else value - item.available
    val ok = if (used) value in 1..item.available else text.isNotEmpty() && change != 0L
    Sheet(title, onClose) {
        Text("El sistema dice que hay ${item.available.quantity()}.", style = Type.Body, color = Tone.Gris)
        Text(text.ifEmpty { "0" }, style = Type.Huge, color = if (text.isEmpty()) Tone.Gris else Tone.Tinta)
        Pad(text, { text = it }, maxUnits = 4)
        if (!used && text.isNotEmpty() && change != 0L) {
            Text(if (change > 0) "Se agregan ${change.quantity()}." else "Se quitan ${(-change).quantity()}.", style = Type.Strong, color = Tone.Ambar)
        }
        BigButton("Guardar", {
            onClose()
            notices.attempt {
                container.online(core) {
                    val type = if (used) "internal_use" else "adjustment"
                    if (change > 0) {
                        post("inventory/movements", jsonOf("lot_id" to item.lots.last().id, "movement_type" to type, "quantity" to Fixed2.wire(change)))
                    } else {
                        var left = -change
                        for (lot in item.lots.filter { it.quantityAvailable > 0 }) {
                            if (left <= 0) break
                            val part = minOf(left, lot.quantityAvailable)
                            post(
                                "inventory/movements",
                                jsonOf("lot_id" to lot.id, "movement_type" to type, "quantity" to Fixed2.wire(if (used) part else -part)),
                            )
                            left -= part
                        }
                    }
                }
                notices.say(if (used) "Anotado: se usaron ${value.quantity()}." else "Conteo corregido: hay ${value.quantity()}.")
            }
        }, enabled = ok, icon = R.drawable.ic_check)
    }
}

@Composable
private fun PriceSheet(item: ShelfItem, onClose: () -> Unit) {
    val core = LocalCore.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var text by rememberSaveable { mutableStateOf(PadText.of(item.price ?: 0)) }
    val value = PadText.value(text)
    val live = item.lots.filter { it.quantityAvailable > 0 }.ifEmpty { item.lots.takeLast(1) }
    fun save(price: Long?) {
        onClose()
        notices.attempt {
            container.online(core) { live.forEach { patch("inventory/lots/${it.id}", jsonOf("sale_price" to price?.let(Fixed2::wire))) } }
            notices.say(if (price == null) "Ya no se vende: queda para usar aquí." else "${item.product.name} ahora se vende a ${price.quetzales()}.")
        }
    }
    Sheet("¿A cuánto se vende?", onClose) {
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Huge, color = Tone.Tinta)
        Pad(text, { text = it })
        BigButton("Vender a ${value.quetzales()}", { save(value) }, enabled = value > 0)
        if (item.price != null) QuietButton("Ya no venderlo, solo usarlo aquí", { save(null) }, Modifier.fillMaxWidth())
    }
}

// -- nombre y foto ------------------------------------------------------------------------

private val UNITS = listOf("bolsa", "bote", "galón", "libra", "unidad", "caja")

@Composable
private fun UnitPicker(unit: String, onUnit: (String) -> Unit) {
    Text("¿Cómo se cuenta?", style = Type.Strong)
    (UNITS + unit).filter(String::isNotBlank).distinct().chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { Choice(it.capitalized(), unit == it, { onUnit(it) }, Modifier.weight(1f), minHeight = 52.dp) }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Tomar o elegir una foto; la achica antes de subirla. */
@Composable
private fun PhotoPicker(onPhoto: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val notices = LocalNotices.current
    val file = remember { File(context.cacheDir, "fotos/producto.jpg").apply { parentFile?.mkdirs() } }
    val uri = remember { FileProvider.getUriForFile(context, "${context.packageName}.archivos", file) }
    fun use(source: Uri) = notices.attempt { onPhoto(shrink(context, source)) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) use(uri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) use(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietButton("Tomar foto", {
            try {
                camera.launch(uri)
            } catch (_: android.content.ActivityNotFoundException) {
                notices.fail("Este teléfono no tiene cámara. Elegí una foto guardada.")
            }
        }, Modifier.weight(1f), icon = R.drawable.f_camara)
        QuietButton("Elegir una", { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f))
    }
}

private suspend fun shrink(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > 1000) decoder.setTargetSize(info.size.width * 1000 / largest, info.size.height * 1000 / largest)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val full = context.contentResolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it) }
            ?: throw gt.lavaliente.app.data.net.Problem("Esa foto no se pudo abrir. Probá con otra.")
        val largest = maxOf(full.width, full.height)
        if (largest > 1000) Bitmap.createScaledBitmap(full, full.width * 1000 / largest, full.height * 1000 / largest, true) else full
    }
    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

@Composable
private fun EditProductSheet(product: Product, onClose: () -> Unit) {
    val core = LocalCore.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var name by rememberSaveable { mutableStateOf(product.name) }
    var unit by rememberSaveable { mutableStateOf(product.unit) }
    Sheet("Nombre y foto", onClose) {
        PhotoPicker { bytes ->
            onClose()
            notices.attempt {
                container.online(core) { putImage("inventory/products/${product.id}/image", bytes) }
                notices.say("Foto guardada.")
            }
        }
        Field(name, { name = it.take(120) }, "Nombre", action = ImeAction.Done)
        UnitPicker(unit) { unit = it }
        BigButton("Guardar", {
            onClose()
            notices.attempt {
                container.online(core) { patch("inventory/products/${product.id}", jsonOf("name" to name.trim(), "unit" to unit)) }
                notices.say("Producto corregido.")
            }
        }, enabled = name.isNotBlank())
        QuietButton(if (product.isActive) "Ya no usamos este producto" else "Volver a usar este producto", {
            onClose()
            notices.attempt {
                container.online(core) { patch("inventory/products/${product.id}", jsonOf("is_active" to !product.isActive)) }
                notices.say(if (product.isActive) "Listo, ya no aparece para vender." else "Listo, vuelve a aparecer.")
            }
        }, Modifier.fillMaxWidth(), if (product.isActive) Tone.Rojo else Tone.Verde)
    }
}

@Composable
private fun NewProductScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var name by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("unidad") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shelf = remember { core.till.shelf }.live(emptyList()).value
    val same = shelf.firstOrNull { normalized(it.product.name) == normalized(name) && name.isNotBlank() }
    Page(
        "Producto nuevo", { nav.back() },
        bottom = {
            BigButton("Guardar", {
                busy = true
                notices.attempt({ busy = false }) {
                    val made = container.online(core) {
                        val product = post("inventory/products", jsonOf("name" to name.trim().capitalized(), "unit" to unit)) as JsonObject
                        photo?.let { putImage("inventory/products/${product.str("id")}/image", it) }
                        product
                    }
                    nav.replace(ProductRoute(made.str("id")))
                    notices.say("Producto guardado. Ahora tocá «Llegó más» para anotar cuántos hay.")
                }
            }, enabled = name.isNotBlank() && same == null, busy = busy, icon = R.drawable.ic_check)
        },
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Field(name, { name = it.take(120) }, "¿Qué es?", eager = true, placeholder = "Jabón, cloro, suavizante…", action = ImeAction.Done, error = same?.let { "Ya existe ${it.product.name}." })
            UnitPicker(unit) { unit = it }
            Text("Foto", style = Type.Strong)
            PhotoPicker { photo = it }
            if (photo != null) Note("La foto está lista.", icon = R.drawable.f_listo, color = Tone.Verde, soft = Tone.VerdeSoft)
        }
    }
}
