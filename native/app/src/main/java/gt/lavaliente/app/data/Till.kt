package gt.lavaliente.app.data

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.ONE
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.DailyClosure
import gt.lavaliente.app.data.db.Expense
import gt.lavaliente.app.data.db.ExpenseCategory
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.PaymentLine
import gt.lavaliente.app.data.db.Sale
import gt.lavaliente.app.data.net.Problem
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.sync.Store
import gt.lavaliente.app.data.sync.Written
import gt.lavaliente.app.data.sync.newId
import gt.lavaliente.app.domain.DayTotals
import gt.lavaliente.app.domain.ShelfItem
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

data class ExpenseDraft(
    val concept: String,
    val amount: Cents,
    val day: String,
    val method: Method = Method.CASH,
    val paid: Boolean = true,
    val categoryId: String? = null,
    val notes: String? = null,
    val employeeId: String? = null,
    val attendanceId: String? = null,
)

/** Todo el dinero de un día, junto. */
data class CashDay(
    val day: LocalDate,
    val payments: List<PaymentLine>,
    val sales: List<Sale>,
    private val moved: List<Expense>,
    val closure: DailyClosure?,
) {
    /** Los gastos de ese día, pagados o no. */
    val expenses: List<Expense> = moved.filter { it.expenseDate == day.toString() }

    /** Gastos de otros días que se pagaron con el dinero de este. */
    val settled: List<Expense> = moved - expenses.toSet()
    val totals: DayTotals = DayTotals.of(payments.map { it.payment }, sales.map { it.sale }, moved, day.toString())
    val isEmpty: Boolean get() = payments.isEmpty() && sales.isEmpty() && moved.isEmpty()
}

/** La caja: lo que entra por ventas de mostrador y lo que sale en gastos. */
class Till(private val db: AppDb, private val store: Store, private val sessions: Sessions, scope: CoroutineScope) {
    val categories: StateFlow<List<ExpenseCategory>> =
        db.cash().categories().stateIn(scope, SharingStarted.Eagerly, emptyList())

    val shelf: Flow<List<ShelfItem>> =
        combine(db.stock().products(), db.stock().lots(), db.stock().unsyncedItems(), ShelfItem::of)

    /** Lo último que se vio de la caja de hoy: Inicio y Caja abren con esto en vez de abrir vacíos. */
    @Volatile var latest: CashDay? = null
        private set

    @Volatile var latestForgotten: LocalDate? = null
        private set

    val warm = MutableStateFlow(false)

    /** Deja lista la primera pantalla mientras todavía se ve la portada. */
    suspend fun warmUp() {
        try {
            day(Days.today()).first()
            forgottenDay().first()
        } finally {
            warm.value = true
        }
    }

    fun day(day: LocalDate): Flow<CashDay> {
        val iso = day.toString()
        return combine(
            db.cash().payments(Days.startOf(day), Days.startOf(day.plusDays(1))),
            db.cash().sales(iso),
            db.cash().expenses(iso),
            db.cash().closure(iso),
        ) { payments, sales, expenses, closure -> CashDay(day, payments, sales, expenses, closure) }
            .onEach { if (it.day == Days.today()) latest = it }
    }

    /** El último día con dinero anotado que nadie cerró, buscando una semana atrás. */
    fun forgottenDay(): Flow<LocalDate?> {
        val today = Days.today()
        val since = today.minusDays(7)
        return combine(
            db.cash().paid(Days.startOf(since), Days.startOf(today)),
            db.cash().closures(30),
        ) { paid, closures ->
            // Si nunca se ha cerrado un día, no se está usando el cierre: no hay
            // que reclamarlo.
            if (closures.isEmpty()) return@combine null
            val closed = closures.mapTo(HashSet()) { it.closeDate }
            paid.map { Days.of(it.paidAt) }.distinct().sortedDescending().firstOrNull { it.toString() !in closed }
        }.onEach { latestForgotten = it }
    }

    fun closures(): Flow<List<DailyClosure>> = db.cash().closures()
    fun pendingExpenses(): Flow<List<Expense>> = db.cash().pendingExpenses()
    fun frequentExpenses(): Flow<List<Expense>> =
        db.cash().frequentExpenses().map { list -> list.filterNot { it.concept.startsWith("Vuelto") || it.concept.startsWith("Devolución") } }

    suspend fun expense(id: String): Expense? = db.cash().expense(id)

    /** ¿Ese día ya se cerró? Lo que quedó anotado ahí no se mueve. */
    suspend fun isClosed(day: String?): Boolean = day != null && db.cash().closure(day).first() != null
    suspend fun sale(id: String): Sale? = db.cash().sale(id)

    /** La categoría para lo que nadie clasificó. */
    internal fun defaultCategory(): String {
        val all = categories.value.filter { it.isActive }
        return (all.firstOrNull { it.name.equals("Otros", ignoreCase = true) } ?: all.lastOrNull())?.id
            ?: throw Problem("Todavía no hay categorías de gasto. Esperá a que se conecte y probá otra vez.")
    }

    internal fun Store.Tx.addExpense(id: String, draft: ExpenseDraft, categoryId: String, dependsOn: String? = null) {
        put(
            "expense", id,
            "expenseDate" to draft.day, "categoryId" to categoryId, "concept" to draft.concept, "amount" to draft.amount,
            "method" to draft.method.wire, "status" to if (draft.paid) "paid" else "pending",
            "employeeId" to draft.employeeId, "attendanceRecordId" to draft.attendanceId, "observations" to draft.notes,
            "createdById" to sessions.profile?.id,
        )
        op(
            "expense", "create", id,
            jsonOf(
                "expense_date" to draft.day, "category_id" to categoryId, "concept" to draft.concept,
                "amount" to Fixed2.wire(draft.amount), "method" to draft.method.wire, "status" to if (draft.paid) "paid" else "pending",
                "observations" to draft.notes, "employee_id" to draft.employeeId, "attendance_record_id" to draft.attendanceId,
            ),
            title = "Anotar gasto: ${draft.concept} ${draft.amount.quetzales()}",
            dependsOn = dependsOn,
        )
    }

    suspend fun spend(draft: ExpenseDraft): Written<String> {
        val category = draft.categoryId ?: defaultCategory()
        return store.write(undoable = true) {
            val id = newId()
            addExpense(id, draft, category)
            id
        }
    }

    /** Si se está pagando ahora, el dinero sale de la caja de hoy aunque el gasto sea de otro día. */
    suspend fun correct(expense: Expense, draft: ExpenseDraft): Written<Unit> = store.write(undoable = true) {
        val category = draft.categoryId ?: expense.categoryId
        val paidOn = when {
            !draft.paid -> null
            expense.isPaid -> expense.paidOn ?: draft.day
            else -> Days.today(now).toString()
        }
        put(
            "expense", expense.id,
            "expenseDate" to draft.day, "categoryId" to category, "concept" to draft.concept, "amount" to draft.amount,
            "method" to draft.method.wire, "status" to if (draft.paid) "paid" else "pending", "observations" to draft.notes,
            "paidOn" to paidOn?.takeIf { it != draft.day },
        )
        op(
            "expense", "update", expense.id,
            jsonOf(
                "expense_date" to draft.day, "category_id" to category, "concept" to draft.concept,
                "amount" to Fixed2.wire(draft.amount), "method" to draft.method.wire, "status" to if (draft.paid) "paid" else "pending",
                "observations" to draft.notes, "paid_on" to paidOn,
            ),
            title = if (draft.paid && !expense.isPaid) "Pagar gasto: ${draft.concept}" else "Corregir gasto: ${draft.concept}",
            versioned = true,
        )
    }

    suspend fun markPaid(expense: Expense, method: Method): Written<Unit> = correct(
        expense,
        ExpenseDraft(expense.concept, expense.amount, expense.expenseDate, method, true, expense.categoryId, expense.observations),
    )

    // -- ventas de mostrador ---------------------------------------------------

    /** [cart]: producto → unidades. */
    suspend fun sell(cart: List<Pair<ShelfItem, Int>>, method: Method, reference: String?, customerId: String?): Written<String> =
        store.write(undoable = true) {
            val id = newId()
            val taken = cart.flatMap { (item, count) -> item.take(count * ONE).map { item.product to it } }
            val total = taken.sumOf { it.second.amount }
            val day = Days.today(now).toString()
            put(
                "supply_sale", id,
                "saleDate" to day, "customerId" to customerId, "method" to method.wire, "reference" to reference,
                "total" to total, "soldById" to sessions.profile?.id, "createdAt" to now,
            )
            taken.forEach { (product, part) ->
                put(
                    "supply_sale_item", newId(),
                    "saleId" to id, "lotId" to part.lot.id, "description" to product.name,
                    "quantity" to part.quantity, "unitPrice" to part.lot.salePrice, "amount" to part.amount,
                )
            }
            op(
                "supply_sale", "create", id,
                jsonOf(
                    "sale_date" to day, "customer_id" to customerId, "method" to method.wire, "reference" to reference,
                    "lines" to cart.map { (item, count) -> jsonOf("product_id" to item.product.id, "quantity" to "$count") },
                ),
                title = "Vender ${cart.joinToString(", ") { (item, count) -> "$count ${item.product.name.lowercase()}" }}",
                dependsOn = customerId?.takeIf { row("customer", it)?.get("version") == 0L },
            )
            id
        }

    suspend fun cancelSale(sale: Sale, reason: String): Written<Unit> = store.write(undoable = true) {
        put(
            "supply_sale", sale.sale.id,
            "cancelledAt" to now, "cancelledById" to sessions.profile?.id, "cancelReason" to reason,
        )
        op("supply_sale", "cancel", sale.sale.id, jsonOf("reason" to reason), "Anular la venta de ${sale.sale.total.quetzales()}")
    }
}
