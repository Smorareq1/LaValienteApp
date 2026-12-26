package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.phoneLabel
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.properName
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.said
import gt.lavaliente.app.data.db.Employee
import gt.lavaliente.app.data.db.Promotion
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.db.WorkShift
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.bool
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.list
import gt.lavaliente.app.data.net.str
import gt.lavaliente.app.data.net.strings
import gt.lavaliente.app.domain.OVERTIME_RATE
import gt.lavaliente.app.domain.OptionDraft
import gt.lavaliente.app.domain.byPieces
import gt.lavaliente.app.domain.chained
import gt.lavaliente.app.domain.clock
import gt.lavaliente.app.domain.isTiered
import gt.lavaliente.app.domain.isVariable
import gt.lavaliente.app.domain.optionDrafts
import gt.lavaliente.app.domain.plusRange
import gt.lavaliente.app.domain.rangeLabel
import gt.lavaliente.app.domain.rateOn
import gt.lavaliente.app.domain.reach
import gt.lavaliente.app.domain.serviceCodes
import gt.lavaliente.app.domain.wire
import gt.lavaliente.app.domain.withoutRange
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.icons.GarmentIcon
import gt.lavaliente.app.ui.icons.serviceIcon
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.LinkRow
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
import gt.lavaliente.app.ui.kit.Segments
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/*
 * Lo que configura un administrador. Va directo al sistema (hace falta señal) y
 * lo que resultó baja enseguida a este y a los demás teléfonos.
 */

/** Hacer un cambio en el sistema y contar cómo salió. */
@Composable
private fun rememberChange(): (String, suspend Api.() -> Unit) -> Unit {
    val core = LocalCore.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    return { said, block ->
        notices.attempt {
            container.online(core, block)
            notices.say(said)
        }
    }
}

/** `Lavado de tenis` → `lavado_de_tenis`, el código que pide el sistema. */
private fun slug(name: String, taken: Collection<String>): String {
    val base = normalized(name).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "x" }
        .let { if (it.first().isLetter()) it else "s_$it" }.take(44).trim('_')
    return generateSequence(1) { it + 1 }.map { if (it == 1) base else "${base}_$it" }.first { it !in taken }
}

@Composable
private fun AdminPage(title: String, add: String?, onAdd: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val nav = LocalNav.current
    Page(
        title, { nav.back() },
        bottom = if (add == null) null else ({ BigButton(add, onAdd, icon = R.drawable.ic_add, height = 58.dp) }),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

// -- servicios y precios ---------------------------------------------------------------------

@Composable
fun ServicesScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val catalog by core.catalog.data.live(core.catalog.data.value)
    val book = remember(catalog) { catalog.book(Days.today().toString()) }
    var adding by rememberSaveable { mutableStateOf(false) }
    AdminPage("Servicios y precios", "Agregar un servicio", { adding = true }) {
        Text("Tocá uno para cambiarle el nombre, el precio o las opciones. Las boletas ya hechas no cambian.", style = Type.Body, color = Tone.Gris)
        val (active, off) = catalog.services.partition { it.isActive }
        Panel {
            active.forEachIndexed { index, service ->
                if (index > 0) Rule()
                val prices = if (service.isTiered) book.options(service).mapNotNull { book.price(service, it) } else listOfNotNull(book.price(service, null))
                val value = when {
                    service.isVariable -> null
                    prices.isEmpty() -> "Sin precio"
                    prices.min() == prices.max() -> prices.first().quetzales()
                    else -> "${prices.min().quetzales()} a ${prices.max().quetzales()}"
                }
                LinkRow(serviceIcon(service.code), service.name, { nav.open(ServiceRoute(service.id)) }, if (service.isVariable) "El precio se decide cada vez" else null, value = value)
            }
        }
        if (off.isNotEmpty()) {
            SectionTitle("Ya no se ofrecen")
            Panel {
                off.forEachIndexed { index, service ->
                    if (index > 0) Rule()
                    LinkRow(serviceIcon(service.code), service.name, { nav.open(ServiceRoute(service.id)) })
                }
            }
        }
    }
    if (adding) NewServiceSheet(catalog.services.map { it.code }) { adding = false }
}

private const val NAME = "nombre"
private const val UNIT = "unidad"
private const val PRICE = "precio"
private const val ADD = "nueva"

/**
 * Todo lo que se le puede cambiar a un servicio.
 *
 * Cada cosa se guarda al terminar de cambiarla: no hay un «guardar» final que
 * olvidar. Las opciones viajan todas juntas, porque mover el rango de una mueve
 * dónde empieza la que sigue.
 */
@Composable
fun ServiceScreen(serviceId: String) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val change = rememberChange()
    val catalog by core.catalog.data.live(core.catalog.data.value)
    val service = catalog.services.firstOrNull { it.id == serviceId }
    if (service == null) {
        Page("Servicio", { nav.back() }) { Empty(R.drawable.f_etiqueta, "Este servicio ya no está", "Puede que se haya quitado al ponerse al día con el sistema.") }
        return
    }
    val book = remember(catalog) { catalog.book(Days.today().toString()) }
    val options = remember(catalog, service) { optionDrafts(service, book) }
    val pieces = service.isTiered && byPieces(service, catalog.options.filter { it.serviceTypeId == service.id && it.isActive })
    // Qué se está cambiando: una de las palabras de arriba, o el id de la opción.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var back by remember { mutableStateOf<OptionDraft?>(null) }

    fun offer(list: List<OptionDraft>, said: String) = change(said) {
        put(
            "catalog/service-types/$serviceId/options",
            jsonOf(
                "options" to list.map {
                    jsonOf("id" to it.id, "name" to it.fullName, "min_quantity" to it.min, "max_quantity" to it.max, "price" to it.price?.takeIf { cents -> cents > 0 }?.let(Fixed2::wire))
                },
            ),
        )
    }

    AdminPage(service.name, if (!service.isTiered) null else if (pieces) "Agregar otra cantidad" else "Agregar otra opción", { open = ADD }) {
        if (!service.isActive) {
            Note("Ya no se ofrece: no sale al recibir ropa.", icon = R.drawable.f_info) {
                QuietButton("Ofrecerlo", { change("${service.name} vuelve a aparecer.") { patch("catalog/service-types/$serviceId", jsonOf("is_active" to true)) } }, fill = Tone.Blanco)
            }
        }
        Panel {
            LinkRow(R.drawable.f_lapiz, "Nombre", { open = NAME }, service.name)
            if (!service.isTiered && !service.isVariable) {
                Rule()
                LinkRow(R.drawable.f_etiqueta, "Precio", { open = PRICE }, value = book.price(service, null)?.quetzales() ?: "Sin precio")
                Rule()
                LinkRow(R.drawable.f_peso, "Se cobra por cada", { open = UNIT }, service.unitLabel ?: "Sin decir")
            }
        }
        if (service.isVariable) Text("El precio de este servicio se escribe en cada boleta.", style = Type.Body, color = Tone.Gris)
        if (service.isTiered) {
            SectionTitle(if (pieces) "Según cuántas piezas son" else "Opciones")
            Panel {
                options.forEachIndexed { index, option ->
                    if (index > 0) Rule()
                    LinkRow(
                        serviceIcon(service.code), option.range?.capitalized() ?: option.name, { open = option.id }, option.name.takeIf { option.range != null && it.isNotBlank() },
                        value = option.price?.quetzales() ?: "Sin precio",
                    )
                }
                if (options.isEmpty()) Text("No tiene ninguna. Agregá una para poder cobrarlo.", Modifier.padding(16.dp), style = Type.Body, color = Tone.Gris)
            }
            val retired = if (pieces) emptyList() else catalog.options.filter { it.serviceTypeId == service.id && !it.isActive }
            if (retired.isNotEmpty()) {
                SectionTitle("Opciones que ya no se ofrecen")
                Panel {
                    retired.forEachIndexed { index, option ->
                        if (index > 0) Rule()
                        LinkRow(serviceIcon(service.code), option.name, { back = OptionDraft(option.id, option.name, book.price(service, option)) })
                    }
                }
            }
        }
        if (service.isActive) {
            Place(service, catalog.services.filter { it.isActive }, change)
            QuietButton("Ya no lo ofrecemos", {
                change("${service.name} ya no aparece al recibir ropa.") { patch("catalog/service-types/$serviceId", jsonOf("is_active" to false)) }
            }, Modifier.fillMaxWidth(), Tone.Rojo)
        }
    }

    val close = { open = null }
    when (val what = open) {
        null -> Unit
        NAME -> NameSheet("¿Cómo se llama?", service.name, close, writing = true) { name ->
            close()
            change("Ahora se llama $name.") { patch("catalog/service-types/$serviceId", jsonOf("name" to name)) }
        }
        UNIT -> NameSheet("¿Se cobra por cada qué?", service.unitLabel.orEmpty(), close, extra = {
            Text("Libra, prenda, aplicación… Se lee junto al precio.", style = Type.Small, color = Tone.Gris)
        }, most = 30, raw = true, writing = true) { unit ->
            close()
            change("Guardado.") { patch("catalog/service-types/$serviceId", jsonOf("unit_label" to unit)) }
        }
        PRICE -> PriceSheet(service.name, book.price(service, null) ?: 0, close) { price ->
            close()
            change("${service.name} ahora cuesta ${price.quetzales()}.") {
                post("catalog/service-types/$serviceId/prices", jsonOf("price" to Fixed2.wire(price), "valid_from" to Days.today()))
            }
        }
        else -> {
            val index = options.indexOfFirst { it.id == what }.takeIf { it >= 0 }
            if (index != null || what == ADD) {
                val done = { list: List<OptionDraft>, said: String -> close(); offer(list, said) }
                key(what) { if (pieces) RangeSheet(options, index, close, done) else OptionSheet(options, index, close, done) }
            }
        }
    }
    back?.let { option ->
        if (option.price == null) {
            PriceSheet(option.name, 0, { back = null }) { price -> back = null; offer(options + option.copy(price = price), "${option.name} vuelve a aparecer.") }
        } else {
            Ask(
                "¿Volver a ofrecer «${option.name}»?", "Va a costar ${option.price.quetzales()}, como antes.", "Sí, ofrecerla",
                { offer(options + option, "${option.name} vuelve a aparecer.") }, { back = null }, color = Tone.Magenta, icon = R.drawable.f_etiqueta,
            )
        }
    }
}

/** En qué lugar sale al recibir ropa. Lo que más piden conviene que esté arriba. */
@Composable
private fun Place(service: ServiceType, shown: List<ServiceType>, change: (String, suspend Api.() -> Unit) -> Unit) {
    val at = shown.indexOfFirst { it.id == service.id }
    if (at < 0 || shown.size < 2) return
    fun move(to: Int) {
        val order = shown.toMutableList().apply { add(to, removeAt(at)) }
        change("${service.name} sale en el lugar ${to + 1}.") {
            // Solo los que cambian de lugar: lo normal es que sean dos.
            order.forEachIndexed { index, item -> if (item.sortOrder != index) patch("catalog/service-types/${item.id}", jsonOf("sort_order" to index)) }
        }
    }
    Panel(padding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Lugar en la lista", style = Type.Strong)
                Text("Sale de ${at + 1} entre ${shown.size}", style = Type.Small, color = Tone.Gris)
            }
            if (at > 0) IconAction(R.drawable.ic_arriba, "Subirlo", Tone.Magenta) { move(at - 1) }
            if (at < shown.lastIndex) IconAction(R.drawable.ic_abajo, "Bajarlo", Tone.Magenta) { move(at + 1) }
        }
    }
}

/** Una opción con nombre: el tamaño de la tina, los minutos de la secadora. */
@Composable
private fun OptionSheet(options: List<OptionDraft>, index: Int?, onClose: () -> Unit, onDone: (List<OptionDraft>, String) -> Unit) {
    val option = index?.let(options::get)
    var name by rememberSaveable { mutableStateOf(option?.name.orEmpty()) }
    var price by rememberSaveable { mutableStateOf(PadText.of(option?.price ?: 0)) }
    val value = PadText.value(price)
    val repeated = options.filterIndexed { at, _ -> at != index }.any { normalized(it.name) == normalized(name) }
    fun move(to: Int) = onDone(options.toMutableList().apply { add(to, removeAt(index!!)) }, "${option!!.name} cambió de lugar.")
    Sheet(option?.name ?: "Otra opción", onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Field(name, { name = it.take(100) }, "Nombre", placeholder = "Grande, 40 minutos…", eager = true, error = if (repeated) "Ya hay una que se llama así." else null)
            Field(price, { price = decimal(it) }, "Precio en quetzales", placeholder = "25", keyboard = KeyboardType.Decimal, action = ImeAction.Done)
            if (index != null && options.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Subirla", { move(index - 1) }, Modifier.weight(1f), icon = R.drawable.ic_arriba, enabled = index > 0)
                    QuietButton("Bajarla", { move(index + 1) }, Modifier.weight(1f), icon = R.drawable.ic_abajo, enabled = index < options.lastIndex)
                }
            }
        }
        val changed = option == null || name.trim() != option.name || value != option.price
        val said = name.trim().capitalized()
        BigButton(
            when {
                name.isBlank() -> "Escribí el nombre"
                value <= 0 -> "Escribí el precio"
                changed -> "Guardar"
                else -> "Sin cambios"
            },
            {
                val new = OptionDraft(option?.id, said, value)
                onDone(if (index == null) options + new else options.toMutableList().also { it[index] = new }, "$said: ${value.quetzales()}.")
            },
            enabled = name.isNotBlank() && !repeated && value > 0 && changed,
        )
        if (index != null && options.size > 1) {
            QuietButton("Ya no la ofrecemos", { onDone(options - options[index], "${options[index].name} ya no aparece.") }, Modifier.fillMaxWidth(), Tone.Rojo)
        }
    }
}

/**
 * Una opción que depende de cuántas piezas son. Solo se dice hasta dónde llega: el
 * principio sale de la de antes, y la que sigue se corre sola.
 */
@Composable
private fun RangeSheet(options: List<OptionDraft>, index: Int?, onClose: () -> Unit, onDone: (List<OptionDraft>, String) -> Unit) {
    val option = index?.let(options::get)
    val previous = if (index == null) options.lastOrNull() else null
    // La última no tenía tope: para agregar otra hay que decir dónde se parte.
    val splits = previous != null && previous.max == null
    val last = index == null || index == options.lastIndex
    var from by rememberSaveable { mutableStateOf("") }
    var upTo by rememberSaveable { mutableStateOf(option?.max?.toString().orEmpty()) }
    var endless by rememberSaveable { mutableStateOf(if (option != null) option.max == null else splits) }
    var price by rememberSaveable { mutableStateOf(PadText.of(option?.price ?: 0)) }
    var name by rememberSaveable { mutableStateOf(option?.name.orEmpty()) }
    var removing by rememberSaveable { mutableStateOf(false) }

    val start = option?.min ?: if (splits) from.toIntOrNull() else (previous?.max ?: 0) + 1
    val end = if (endless && last) null else upTo.toIntOrNull()
    val reach = index?.let(options::reach)
    val value = PadText.value(price)
    val wrongStart = if (splits && start != null && start <= (previous?.min ?: 1)) "Tiene que ser más de ${previous?.min ?: 1}." else null
    val wrongEnd = when {
        end == null || start == null -> null
        end < start -> "Esta empieza en $start: no puede terminar antes."
        reach != null && end > reach -> "Lo más es $reach, para que quede algo a la que sigue."
        else -> null
    }
    val result = if (start == null) null else {
        val new = OptionDraft(option?.id, name.trim(), value, start, end)
        if (index == null) options.plusRange(start, new) else options.toMutableList().also { it[index] = new }.chained()
    }
    val said = rangeLabel(start, end)
    val next = index?.let { options.getOrNull(it + 1) }

    if (removing && index != null) {
        val left = options.withoutRange(index)
        val heir = next?.let { left[index] }
        Ask(
            "¿Quitar «${options[index].range}»?",
            if (heir != null) "Esas piezas pasan a la que sigue, que queda de ${heir.range} por ${heir.price?.quetzales() ?: "sin precio"}." else "Al recibir ropa ya no va a salir esa cantidad.",
            "Quitarla", { onDone(left, "${options[index].range!!.capitalized()} ya no aparece.") }, { removing = false },
        )
        return
    }
    Sheet(option?.range?.capitalized() ?: "Otra cantidad", onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (splits) {
                Field(from, { from = it.filter(Char::isDigit).take(4) }, "¿Desde cuántas piezas?", placeholder = "${(previous?.min ?: 1) + 5}", keyboard = KeyboardType.Number, eager = true, error = wrongStart)
            } else {
                val then = if (next != null && end != null && wrongEnd == null) " La que sigue, en ${end + 1}." else ""
                Text("Empieza en ${plural(start ?: 1, "pieza")}.$then", style = Type.Body, color = Tone.Gris)
            }
            // Sin tope el campo se queda en su lugar, vacío: si se fuera, la hoja se encogería justo al tocar.
            val open = endless && last
            Field(
                if (open) "" else upTo, { upTo = it.filter(Char::isDigit).take(4); endless = false }, "¿Hasta cuántas piezas?",
                placeholder = if (open) "Sin tope" else "${(start ?: 1) + 5}", keyboard = KeyboardType.Number, eager = !splits, error = wrongEnd,
            )
            if (last) Choice("Sin tope: de ahí para arriba", endless, { endless = !endless }, Modifier.fillMaxWidth(), minHeight = 52.dp)
            Field(price, { price = decimal(it) }, "Precio en quetzales", placeholder = "10", keyboard = KeyboardType.Decimal)
            Field(name, { name = it.take(80) }, "Nombre, si le dicen de otra forma", placeholder = "Puede quedar vacío", action = ImeAction.Done)
        }
        val changed = option == null || end != option.max || value != option.price || name.trim() != option.name
        BigButton(
            when {
                splits && start == null -> "Escribí desde cuántas piezas"
                end == null && !(endless && last) -> "Escribí hasta cuántas piezas"
                value <= 0 -> "Escribí el precio"
                changed -> "Guardar: $said, ${value.quetzales()}"
                else -> "Sin cambios"
            },
            { onDone(result!!, "${said!!.capitalized()}: ${value.quetzales()}.") },
            enabled = result != null && wrongStart == null && wrongEnd == null && (end != null || (endless && last)) && value > 0 && changed,
        )
        if (index != null && options.size > 1) QuietButton("Quitar esta cantidad", { removing = true }, Modifier.fillMaxWidth(), Tone.Rojo)
    }
}

@Composable
private fun PriceSheet(title: String, initial: Long, onClose: () -> Unit, onDone: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(PadText.of(initial)) }
    val value = PadText.value(text)
    Sheet(title, onClose) {
        if (initial > 0) Text("Hoy cuesta ${initial.quetzales()}.", style = Type.Body, color = Tone.Gris)
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Huge, color = Tone.Magenta)
        Pad(text, { text = it })
        BigButton("Cobrar ${value.quetzales()} desde hoy", { onDone(value) }, enabled = value > 0 && value != initial)
    }
}

@Composable
private fun NewServiceSheet(taken: List<String>, onClose: () -> Unit) {
    val change = rememberChange()
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var price by rememberSaveable { mutableStateOf("") }
    // Nombre y precio de cada opción, en el orden en que se van a ver.
    var options by rememberSaveable { mutableStateOf(listOf("" to "", "" to "")) }
    val filled = options.filter { it.first.isNotBlank() && PadText.value(it.second) > 0 }
    val ok = name.isNotBlank() && when (kind) {
        0 -> PadText.value(price) > 0
        1 -> filled.size >= 2
        else -> true
    }
    Sheet("Servicio nuevo", onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Field(name, { name = it.take(120) }, "¿Cómo se llama?", placeholder = "Planchado, lavado de tenis…", eager = true)
            Text("¿Cómo se cobra?", style = Type.Strong)
            listOf("Siempre cuesta lo mismo", "Tiene varias opciones", "Se decide cada vez").forEachIndexed { index, label ->
                Choice(label, kind == index, { kind = index }, Modifier.fillMaxWidth(), minHeight = 52.dp)
            }
            if (kind == 0) Field(price, { price = decimal(it) }, "Precio en quetzales", placeholder = "25", keyboard = KeyboardType.Decimal, action = ImeAction.Done)
            if (kind == 1) {
                options.forEachIndexed { index, (label, cost) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field(label, { value -> options = options.toMutableList().also { it[index] = value.take(120) to cost } }, "Opción ${index + 1}", Modifier.weight(1.6f), "Grande")
                        Field(cost, { value -> options = options.toMutableList().also { it[index] = label to decimal(value) } }, "Precio", Modifier.weight(1f), "30", KeyboardType.Decimal)
                    }
                }
                BackLink("Agregar otra opción", { options = options + ("" to "") })
            }
        }
        BigButton("Guardar", {
            onClose()
            change("${name.trim()} ya aparece al recibir ropa.") {
                val body = jsonOf(
                    "code" to slug(name, taken), "name" to name.trim().capitalized(), "pricing_mode" to listOf("per_unit", "tiered", "variable")[kind], "sort_order" to 50,
                    "options" to if (kind == 1) filled.mapIndexed { i, (label, _) -> jsonOf("code" to "O${i + 1}", "name" to label.trim(), "sort_order" to i) } else emptyList<JsonObject>(),
                )
                val made = post("catalog/service-types", body) as JsonObject
                val prices = "catalog/service-types/${made.str("id")}/prices"
                if (kind == 0) post(prices, jsonOf("price" to Fixed2.wire(PadText.value(price)), "valid_from" to Days.today()))
                if (kind == 1) made.list("options").forEach { option ->
                    val cost = filled[option.str("code")!!.drop(1).toInt() - 1].second
                    post(prices, jsonOf("price" to Fixed2.wire(PadText.value(cost)), "valid_from" to Days.today(), "service_option_id" to option.str("id")))
                }
            }
        }, enabled = ok)
    }
}

/** Solo dígitos y un punto, con dos decimales: lo que cabe en un precio. */
private fun decimal(text: String): String {
    val clean = text.replace(',', '.').filter { it.isDigit() || it == '.' }
    val units = clean.substringBefore('.').take(5)
    return if ('.' in clean) units + "." + clean.substringAfter('.').filter(Char::isDigit).take(2) else units
}

// -- listas de nombres: prendas y tipos de gasto -----------------------------------------------

private class Named(val id: String, val name: String, val active: Boolean)

@Composable
private fun NamesScreen(title: String, add: String, hint: String, path: String, items: List<Named>, picture: Boolean) {
    val change = rememberChange()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    AdminPage(title, add, { adding = true }) {
        Text(hint, style = Type.Body, color = Tone.Gris)
        listOf(true, false).forEach { active ->
            val shown = items.filter { it.active == active }
            if (shown.isEmpty()) return@forEach
            if (!active) SectionTitle("Ya no se usan")
            Panel {
                shown.forEachIndexed { index, item ->
                    if (index > 0) Rule()
                    if (picture) {
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GarmentIcon(item.name, 42.dp, on = active)
                            Text(item.name, Modifier.weight(1f).padding(horizontal = 14.dp), style = Type.Strong)
                            IconAction(R.drawable.f_lapiz, "Cambiar ${item.name}") { open = item.id }
                        }
                    } else {
                        LinkRow(R.drawable.f_gasto, item.name, { open = item.id })
                    }
                }
            }
        }
    }
    items.firstOrNull { it.id == open }?.let { item ->
        NameSheet(item.name, item.name, { open = null }, {
            QuietButton(if (item.active) "Ya no usar" else "Volver a usar", {
                open = null
                change(if (item.active) "${item.name} ya no aparece." else "${item.name} vuelve a aparecer.") { patch("$path/${item.id}", jsonOf("is_active" to !item.active)) }
            }, Modifier.fillMaxWidth(), if (item.active) Tone.Rojo else Tone.Verde)
        }) { name ->
            open = null
            change("Nombre guardado.") { patch("$path/${item.id}", jsonOf("name" to name)) }
        }
    }
    if (adding) {
        NameSheet(add, "", { adding = false }) { name ->
            adding = false
            change("$name ya aparece.") { post(path, jsonOf("name" to name, "sort_order" to 50)) }
        }
    }
}

@Composable
private fun NameSheet(
    title: String, initial: String, onClose: () -> Unit, extra: @Composable ColumnScope.() -> Unit = {},
    most: Int = 80, raw: Boolean = false, writing: Boolean = false, onDone: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    Sheet(title, onClose) {
        // Quien tocó «Nombre» viene a escribir: el teclado sale solo aunque ya haya uno.
        if (writing) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Field(
            name, { name = it.take(most) }, if (raw) "Se cobra por" else "Nombre", action = ImeAction.Done, eager = true, focus = focus,
            capitalize = if (raw) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
        )
        BigButton(
            if (name.isBlank()) (if (raw) "Escribí por qué se cobra" else "Escribí el nombre") else if (name.trim() == initial) "Sin cambios" else "Guardar",
            { onDone(name.trim().let { if (raw) it else it.capitalized() }) }, enabled = name.isNotBlank() && name.trim() != initial,
        )
        extra()
    }
}

@Composable
fun GarmentsScreen() {
    val catalog by LocalCore.current.let { core -> core.catalog.data.live(core.catalog.data.value) }
    NamesScreen(
        "Prendas", "Agregar una prenda", "Son las que salen al recibir ropa. Las que más llegan se ponen solas de primero.",
        "catalog/garment-types", catalog.garments.map { Named(it.id, it.name, it.isActive) }, picture = true,
    )
}

@Composable
fun CategoriesScreen() {
    val categories by LocalCore.current.let { core -> core.till.categories.live(core.till.categories.value) }
    NamesScreen(
        "Tipos de gasto", "Agregar un tipo", "Sirven para ver después en qué se fue el dinero.",
        "expenses/categories", categories.map { Named(it.id, it.name, it.isActive) }, picture = false,
    )
}

// -- promociones ---------------------------------------------------------------------------------

private fun Promotion.explained(): String = when (discountType) {
    "percentage" -> "${value.quantity()}% menos"
    "special_price" -> "Todo por ${value.quetzales()}"
    else -> "${value.quetzales()} menos"
} + (validTo?.let { ", hasta ${Days.parse(it).said()}" } ?: "")

@Composable
fun PromotionsScreen() {
    val core = LocalCore.current
    val catalog by core.catalog.data.live(core.catalog.data.value)
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val today = LocalToday.current.toString()
    AdminPage("Promociones", "Agregar una promoción", { adding = true }) {
        if (catalog.promotions.isEmpty()) Empty(R.drawable.f_promo, "Todavía no hay promociones", "Las que agregués salen solas al cobrar, si la boleta las puede usar.")
        val (current, old) = catalog.promotions.partition { it.isActive && (it.validTo == null || it.validTo >= today) }
        listOf(current to null, old to "Ya terminaron").forEach { (list, title) ->
            if (list.isEmpty()) return@forEach
            if (title != null) SectionTitle(title)
            Panel {
                list.forEachIndexed { index, promotion ->
                    if (index > 0) Rule()
                    LinkRow(R.drawable.f_promo, promotion.name, { open = promotion.id }, promotion.explained())
                }
            }
        }
    }
    val editing = catalog.promotions.firstOrNull { it.id == open }
    if (editing != null || adding) PromotionSheet(editing, catalog.services.filter { it.isActive }, catalog.promotions.map { it.code }) { open = null; adding = false }
}

@Composable
private fun PromotionSheet(promotion: Promotion?, services: List<ServiceType>, taken: List<String>, onClose: () -> Unit) {
    val change = rememberChange()
    val today = LocalToday.current
    var name by rememberSaveable { mutableStateOf(promotion?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(promotion?.discountType ?: "fixed_amount") }
    var value by rememberSaveable { mutableStateOf(PadText.of(promotion?.value ?: 0)) }
    var codes by rememberSaveable { mutableStateOf(promotion?.serviceCodes().orEmpty()) }
    var until by rememberSaveable { mutableStateOf(promotion?.validTo) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val amount = PadText.value(value)
    val ok = name.isNotBlank() && amount > 0 && (type != "percentage" || amount <= 10_000)
    if (calendar) {
        CalendarSheet(until?.let(LocalDate::parse) ?: today, { calendar = false }, future = true) { until = it.toString() }
        return
    }
    Sheet(if (promotion == null) "Promoción nueva" else "Cambiar promoción", onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Field(name, { name = it.take(120) }, "¿Cómo se llama?", placeholder = "Martes de edredones", eager = true)
            Segments(
                listOf("fixed_amount", "percentage", "special_price"), type,
                { if (it == "percentage") "Porcentaje" else if (it == "fixed_amount") "Quetzales menos" else "Precio fijo" }, { type = it },
            )
            Field(
                value, { value = decimal(it) }, if (type == "percentage") "¿Cuánto por ciento menos?" else if (type == "fixed_amount") "¿Cuántos quetzales menos?" else "¿Cuánto va a costar?",
                keyboard = KeyboardType.Decimal, action = ImeAction.Done, error = if (type == "percentage" && amount > 10_000) "No puede pasar de 100." else null,
            )
            Text("¿A qué se le aplica?", style = Type.Strong)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("A todo", codes.isEmpty(), { codes = emptyList() }, minHeight = 48.dp)
                services.forEach { service ->
                    val on = service.code in codes
                    Choice(service.name.substringBefore(" ("), on, { codes = if (on) codes - service.code else codes + service.code }, minHeight = 48.dp)
                }
            }
            Text("¿Hasta cuándo?", style = Type.Strong)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Siempre", until == null, { until = null }, Modifier.weight(1f), minHeight = 52.dp)
                Choice(until?.let { "Hasta ${Days.parse(it).said()}" } ?: "Elegir fecha", until != null, { calendar = true }, Modifier.weight(1f), minHeight = 52.dp)
            }
        }
        BigButton("Guardar", {
            onClose()
            val body = arrayOf<Pair<String, Any?>>(
                "name" to name.trim(), "discount_type" to type, "value" to Fixed2.wire(amount), "applies_to_service_codes" to codes.ifEmpty { null }, "valid_to" to until,
            )
            change("Promoción guardada.") {
                if (promotion == null) {
                    post("promotions", jsonOf(*body, "code" to slug(name, taken), "valid_from" to today))
                } else {
                    patch("promotions/${promotion.id}", jsonOf(*body))
                }
            }
        }, enabled = ok)
        if (promotion != null) {
            QuietButton(if (promotion.isActive) "Terminar esta promoción" else "Volver a usarla", {
                onClose()
                change(if (promotion.isActive) "La promoción terminó." else "La promoción está activa.") { patch("promotions/${promotion.id}", jsonOf("is_active" to !promotion.isActive)) }
            }, Modifier.fillMaxWidth(), if (promotion.isActive) Tone.Rojo else Tone.Verde)
        }
    }
}

// -- empleados, turnos y pago ---------------------------------------------------------------------

@Composable
fun StaffAdminScreen() {
    val core = LocalCore.current
    val change = rememberChange()
    val employees by core.staff.employees.live(core.staff.employees.value)
    val shifts by core.staff.shifts.live(core.staff.shifts.value)
    val rates by core.staff.rates.live(core.staff.rates.value)
    var person by remember { mutableStateOf<Employee?>(null) }
    var shift by remember { mutableStateOf<WorkShift?>(null) }
    var addingPerson by rememberSaveable { mutableStateOf(false) }
    var addingShift by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf(false) }
    val rate = rateOn(rates, Days.today().toString())
    AdminPage("Empleados y turnos", "Agregar a alguien", { addingPerson = true }) {
        Panel {
            if (employees.isEmpty()) Text("Todavía no hay nadie.", Modifier.padding(16.dp), style = Type.Body, color = Tone.Gris)
            employees.sortedBy { !it.isActive }.forEachIndexed { index, item ->
                if (index > 0) Rule()
                LinkRow(R.drawable.f_cliente, item.fullName, { person = item }, if (item.isActive) item.phone?.let(::phoneLabel) else "Ya no trabaja aquí")
            }
        }
        SectionTitle("Turnos")
        Panel {
            shifts.sortedBy { !it.isActive }.forEachIndexed { index, item ->
                if (index > 0) Rule()
                LinkRow(R.drawable.f_reloj, item.name, { shift = item }, "De ${clock(item.startsAt).friendly()} a ${clock(item.endsAt).friendly()}" + if (item.isActive) "" else ", ya no se usa")
            }
        }
        BackLink("Agregar un turno", { addingShift = true })
        SectionTitle("Horas extra")
        Panel { LinkRow(R.drawable.f_billete, "La hora extra se paga a", { pricing = true }, value = rate?.quetzales() ?: "Sin precio") }
    }
    if (addingPerson || person != null) EmployeeSheet(person, { addingPerson = false; person = null }, change)
    if (addingShift || shift != null) ShiftSheet(shift, shifts.map { it.code }, { addingShift = false; shift = null }, change)
    if (pricing) {
        PriceSheet("La hora extra", rate ?: 0, { pricing = false }) { value ->
            pricing = false
            change("La hora extra se paga a ${value.quetzales()}.") {
                post("staff/rates", jsonOf("code" to OVERTIME_RATE, "amount" to Fixed2.wire(value), "valid_from" to Days.today()))
            }
        }
    }
}

@Composable
private fun EmployeeSheet(person: Employee?, onClose: () -> Unit, change: (String, suspend Api.() -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf(person?.fullName.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(person?.phone.orEmpty()) }
    Sheet(person?.fullName ?: "¿Quién empieza a trabajar?", onClose) {
        Field(name, { name = it.take(120) }, "Nombre", capitalize = KeyboardCapitalization.Words, eager = true)
        Field(phone, { phone = it.take(20) }, "Teléfono", keyboard = KeyboardType.Phone, action = ImeAction.Done, error = phoneProblem(phone).takeIf { phone.length > 5 })
        BigButton("Guardar", {
            onClose()
            val body = jsonOf("full_name" to properName(name), "phone" to phone.trim().ifEmpty { null })
            change("Guardado.") { if (person == null) post("staff/employees", body) else patch("staff/employees/${person.id}", body) }
        }, enabled = name.trim().length >= 2 && phoneProblem(phone) == null)
        if (person != null) {
            QuietButton(if (person.isActive) "Ya no trabaja aquí" else "Volvió a trabajar", {
                onClose()
                change(if (person.isActive) "${person.fullName} ya no aparece en Personal." else "${person.fullName} vuelve a aparecer.") {
                    patch("staff/employees/${person.id}", jsonOf("is_active" to !person.isActive))
                }
            }, Modifier.fillMaxWidth(), if (person.isActive) Tone.Rojo else Tone.Verde)
        }
    }
}

@Composable
private fun ShiftSheet(shift: WorkShift?, taken: List<String>, onClose: () -> Unit, change: (String, suspend Api.() -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf(shift?.name.orEmpty()) }
    var from by remember { mutableStateOf(shift?.startsAt?.let(::clock) ?: LocalTime.of(7, 0)) }
    var to by remember { mutableStateOf(shift?.endsAt?.let(::clock) ?: LocalTime.of(16, 0)) }
    var picking by rememberSaveable { mutableIntStateOf(0) }
    if (picking > 0) {
        TimeSheet(if (picking == 1) "¿A qué hora empieza?" else "¿A qué hora termina?", if (picking == 1) from else to, { picking = 0 }) { if (picking == 1) from = it else to = it }
        return
    }
    Sheet(shift?.name ?: "Turno nuevo", onClose) {
        Field(name, { name = it.take(80) }, "Nombre", placeholder = "Mañana, tarde…", action = ImeAction.Done, eager = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Empieza\n${from.friendly()}", { picking = 1 }, Modifier.weight(1f), Tone.Tinta)
            QuietButton("Termina\n${to.friendly()}", { picking = 2 }, Modifier.weight(1f), Tone.Tinta)
        }
        if (to <= from) Text("Tiene que terminar después de empezar, el mismo día.", style = Type.Small, color = Tone.Rojo)
        BigButton("Guardar", {
            onClose()
            val body = arrayOf<Pair<String, Any?>>("name" to name.trim().capitalized(), "starts_at" to from.wire(), "ends_at" to to.wire())
            change("Turno guardado.") {
                if (shift == null) post("staff/shifts", jsonOf(*body, "code" to slug(name, taken).take(20))) else patch("staff/shifts/${shift.id}", jsonOf(*body))
            }
        }, enabled = name.isNotBlank() && to > from)
        if (shift != null) {
            QuietButton(if (shift.isActive) "Ya no usar este turno" else "Volver a usarlo", {
                onClose()
                change("Turno guardado.") { patch("staff/shifts/${shift.id}", jsonOf("is_active" to !shift.isActive)) }
            }, Modifier.fillMaxWidth(), if (shift.isActive) Tone.Rojo else Tone.Verde)
        }
    }
}

// -- usuarios y teléfonos: solo existen en el sistema ------------------------------------------------

/** Algo que hay que ir a traer: esperando, listo o con un problema y cómo reintentar. */
@Composable
private fun <T> ColumnScope.Fetched(key: Any?, load: suspend Api.() -> T, content: @Composable ColumnScope.(T) -> Unit) {
    val api = LocalContainer.current.api
    var value by remember { mutableStateOf<T?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(key, attempt) {
        failure = null
        try {
            value = api.load()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure = error
        }
    }
    val error = failure
    val ready = value
    when {
        error != null -> Empty(R.drawable.f_nube_off, "No se pudo cargar", error.friendly()) { QuietButton("Reintentar", { attempt++ }) }
        ready == null -> Loading()
        else -> content(ready)
    }
}

private fun roleName(code: String): String = when (code) {
    "admin", "system_admin" -> "Administrador"
    "collaborator" -> "Colaborador"
    else -> code.replace('_', ' ').capitalized()
}

@Composable
fun UsersScreen() {
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var version by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<JsonObject?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var taken by remember { mutableStateOf<List<String>>(emptyList()) }
    fun change(said: String, block: suspend Api.() -> Unit) = notices.attempt {
        container.api.block()
        version++
        notices.say(said)
    }
    AdminPage("Usuarios", "Agregar un usuario", { adding = true }) {
        Fetched(version, { getList("authorization/users") }) { users ->
            LaunchedEffect(users) { taken = users.mapNotNull { it.str("username") } }
            Panel {
                users.sortedBy { !it.bool("is_active") }.forEachIndexed { index, user ->
                    if (index > 0) Rule()
                    val active = user.bool("is_active")
                    LinkRow(
                        if (active) R.drawable.f_cliente else R.drawable.f_candado, user.str("full_name") ?: user.str("username").orEmpty(), { open = user },
                        "${user.str("username")}, " + if (active) user.strings("roles").joinToString(" y ") { roleName(it) }.ifEmpty { "sin permisos" }.lowercase() else "no puede entrar",
                    )
                }
            }
        }
    }
    open?.let { UserSheet(it, { open = null }, ::change) }
    if (adding) NewUserSheet(taken, { adding = false }, ::change)
}

/** Las dos clases de usuario que existen aquí, dichas por lo que pueden hacer. */
@Composable
private fun RolePicker(role: String, onRole: (String) -> Unit) {
    Choice("Colaborador", role == "collaborator", { onRole("collaborator") }, Modifier.fillMaxWidth(), detail = "Recibe, entrega, cobra y anota gastos")
    Choice("Administrador", role == "admin", { onRole("admin") }, Modifier.fillMaxWidth(), detail = "Además cambia precios, cierra el día y ve usuarios")
}

private suspend fun Api.assign(userId: String, role: String) {
    val id = getList("authorization/roles").first { it.str("code") == role }.str("id")
    put("authorization/users/$userId/roles", jsonOf("role_ids" to listOf(id)))
}

@Composable
private fun UserSheet(user: JsonObject, onClose: () -> Unit, change: (String, suspend Api.() -> Unit) -> Unit) {
    val me = LocalContainer.current.sessions.profile?.id
    val id = user.str("id")!!
    val name = user.str("full_name") ?: user.str("username").orEmpty()
    val active = user.bool("is_active")
    val current = if ("collaborator" in user.strings("roles")) "collaborator" else if ("admin" in user.strings("roles")) "admin" else ""
    var role by rememberSaveable { mutableStateOf(current) }
    var password by rememberSaveable { mutableStateOf("") }
    var changing by rememberSaveable { mutableStateOf(false) }
    if (changing) {
        Sheet("Contraseña nueva para $name", { changing = false }) {
            Text("La anterior deja de servir y tiene que entrar otra vez en todos sus teléfonos.", style = Type.Body, color = Tone.Gris)
            Field(password, { password = it.take(128) }, "Contraseña nueva", eager = true, placeholder = "Por lo menos 8 letras o números", keyboard = KeyboardType.Password, capitalize = KeyboardCapitalization.None, action = ImeAction.Done)
            BigButton("Cambiar la contraseña", {
                onClose()
                change("Contraseña cambiada. Decísela a $name.") { put("authorization/users/$id/password", jsonOf("new_password" to password)) }
            }, enabled = password.length >= 8)
        }
        return
    }
    Sheet(name, onClose) {
        Text("Entra como «${user.str("username")}».", style = Type.Body, color = Tone.Gris)
        if ("system_admin" in user.strings("roles")) {
            Note("Es la cuenta dueña del sistema. Sus permisos no se cambian desde aquí.", icon = R.drawable.f_info)
        } else if (id != me) {
            RolePicker(role) { role = it }
            if (role != current && role.isNotEmpty()) BigButton("Guardar", { onClose(); change("Listo. El cambio se nota la próxima vez que abra la app.") { assign(id, role) } })
        }
        QuietButton("Ponerle otra contraseña", { changing = true }, Modifier.fillMaxWidth(), icon = R.drawable.f_llave)
        if (id != me) {
            QuietButton(if (active) "Que ya no pueda entrar" else "Que pueda entrar otra vez", {
                onClose()
                change(if (active) "$name ya no puede entrar." else "$name puede entrar otra vez.") { patch("authorization/users/$id", jsonOf("is_active" to !active)) }
            }, Modifier.fillMaxWidth(), if (active) Tone.Rojo else Tone.Verde)
        }
    }
}

private val USERNAME = Regex("^[a-z][a-z0-9_.]{2,49}$")

@Composable
private fun NewUserSheet(taken: List<String>, onClose: () -> Unit, change: (String, suspend Api.() -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    var password by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("collaborator") }
    // El usuario se propone solo a partir del nombre: `Ana López` → `ana.lopez`.
    val proposed = normalized(name).split(' ').filter(String::isNotEmpty).let { words -> listOfNotNull(words.firstOrNull(), words.getOrNull(1)) }
        .joinToString(".") { word -> word.filter { it in 'a'..'z' || it in '0'..'9' } }
        .let { base -> if (base in taken) generateSequence(2) { it + 1 }.map { "$base$it" }.first { it !in taken } else base }
    val username = typed ?: proposed
    val problem = when {
        username.isEmpty() -> null
        username in taken -> "Ya hay alguien con ese usuario."
        !USERNAME.matches(username) -> "Usá solo letras minúsculas, números y puntos. Tiene que empezar con una letra."
        else -> null
    }
    Sheet("Usuario nuevo", onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Field(name, { name = it.take(120) }, "Nombre", capitalize = KeyboardCapitalization.Words, eager = true)
            Field(username, { typed = it.trim().lowercase().take(50) }, "Usuario para entrar", capitalize = KeyboardCapitalization.None, error = problem)
            Field(password, { password = it.take(128) }, "Contraseña", placeholder = "Por lo menos 8 letras o números", keyboard = KeyboardType.Password, capitalize = KeyboardCapitalization.None, action = ImeAction.Done)
            RolePicker(role) { role = it }
        }
        BigButton("Guardar", {
            onClose()
            change("Listo. ${properName(name)} entra como «$username».") {
                val made = post("auth/register", jsonOf("username" to username, "password" to password, "full_name" to properName(name))) as JsonObject
                assign(made.str("id")!!, role)
            }
        }, enabled = name.trim().length >= 2 && problem == null && username.isNotEmpty() && password.length >= 8)
    }
}

@Composable
fun DevicesScreen() {
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var version by remember { mutableIntStateOf(0) }
    var revoking by remember { mutableStateOf<JsonObject?>(null) }
    AdminPage("Teléfonos", null, {}) {
        Text("Los que han usado la app. Si uno se pierde, dale de baja: se borra todo lo que tiene la próxima vez que se conecte.", style = Type.Body, color = Tone.Gris)
        Fetched(version, { getList("sync/devices") }) { devices ->
            devices.sortedWith(compareBy<JsonObject> { it.str("revoked_at") != null }.thenByDescending { it.str("last_seen_at") }).forEach { device ->
                val mine = device.str("id") == container.prefs.deviceId
                val gone = device.str("revoked_at") != null
                Panel(padding = PaddingValues(16.dp)) {
                    Amount(device.str("name") ?: "Teléfono", if (mine) "Es este" else if (gone) "De baja" else "", strong = true, color = if (gone) Tone.Rojo else Tone.Verde)
                    device.str("last_seen_at")?.let { seen ->
                        val at = Days.parseInstant(seen)
                        Text("Se conectó ${Days.of(at).friendly()}, ${Days.timeOf(at).friendly()}", style = Type.Small, color = Tone.Gris)
                    }
                    if (!mine && !gone) QuietButton("Dar de baja", { revoking = device }, Modifier.fillMaxWidth().padding(top = 10.dp), Tone.Rojo)
                }
            }
        }
    }
    revoking?.let { device ->
        Ask("¿Dar de baja «${device.str("name")}»?", "Ese teléfono deja de funcionar con la app y se borra lo que tenga guardado, también lo que no haya subido.", "Dar de baja", {
            notices.attempt {
                container.api.post("sync/devices/${device.str("id")}/revoke")
                version++
                notices.say("Teléfono dado de baja.")
            }
        }, { revoking = null }, icon = R.drawable.f_celular)
    }
}
