package gt.lavaliente.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * El espejo de lo que manda el servidor.
 *
 * Una tabla por entidad del feed y una columna por campo, con el mismo nombre en
 * camelCase. No es estética: `FeedWriter` escribe cualquier entidad leyendo las
 * columnas de su tabla, sin una línea de código por entidad. Agregar un campo es
 * agregarlo aquí.
 *
 * Dinero y cantidades van en centésimas (`Long`), los momentos en milisegundos y
 * los días de negocio como texto `YYYY-MM-DD`. `version = 0` quiere decir "nació
 * en este teléfono y el servidor todavía no la conoce".
 */

@Entity(tableName = "service_type")
data class ServiceType(
    @PrimaryKey val id: String,
    val version: Int,
    val code: String,
    val name: String,
    val pricingMode: String,
    val unitLabel: String?,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "service_option")
data class ServiceOption(
    @PrimaryKey val id: String,
    val version: Int,
    val serviceTypeId: String,
    val code: String,
    val name: String,
    val minQuantity: Int?,
    val maxQuantity: Int?,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "service_price")
data class ServicePrice(
    @PrimaryKey val id: String,
    val version: Int,
    val serviceTypeId: String,
    val serviceOptionId: String?,
    val price: Long,
    val validFrom: String,
    val validTo: String?,
)

@Entity(tableName = "garment_type")
data class GarmentType(
    @PrimaryKey val id: String,
    val version: Int,
    val name: String,
    val notes: String?,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "promotion")
data class Promotion(
    @PrimaryKey val id: String,
    val version: Int,
    val code: String,
    val name: String,
    val description: String?,
    val discountType: String,
    val value: Long,
    /** Lista JSON de códigos, o `null` si aplica a todo. */
    val appliesToServiceCodes: String?,
    val validFrom: String,
    val validTo: String?,
    val isActive: Boolean,
)

@Entity(tableName = "customer", indices = [Index("searchKey")])
data class Customer(
    @PrimaryKey val id: String,
    val version: Int,
    val fullName: String,
    val phone: String?,
    val nit: String?,
    val email: String?,
    val address: String?,
    val notes: String?,
    val isActive: Boolean,
    /** Nombre sin tildes y teléfono en dígitos. Lo calcula `FeedWriter`. */
    val searchKey: String,
)

@Entity(
    tableName = "orders",
    indices = [Index("status"), Index("customerId"), Index("orderDate"), Index("bookletSerial"), Index("deliveredAt")],
)
data class Order(
    @PrimaryKey val id: String,
    val version: Int,
    val orderDate: String,
    /** Negativo mientras el servidor no le asigna el suyo. */
    val dailyNumber: Int,
    val bookletSerial: String?,
    val customerId: String,
    val nit: String?,
    val weightLbs: Long?,
    val totalPieces: Int,
    val observations: String?,
    val status: String,
    val subtotal: Long,
    val discountTotal: Long,
    val total: Long,
    val receivedById: String?,
    val deliveredAt: Long?,
    val deliveredById: String?,
    val cancelledAt: Long?,
    val cancelledById: String?,
    val cancelReason: String?,
    val createdAt: Long,
)

@Entity(tableName = "order_garment", indices = [Index("orderId")])
data class OrderGarment(
    @PrimaryKey val id: String,
    val version: Int,
    val orderId: String,
    val garmentTypeId: String,
    val quantity: Int,
    val quantityDelivered: Int?,
    val notes: String?,
)

@Entity(tableName = "order_charge", indices = [Index("orderId")])
data class OrderCharge(
    @PrimaryKey val id: String,
    val version: Int,
    val orderId: String,
    val serviceTypeId: String,
    val serviceOptionId: String?,
    val description: String,
    val quantity: Long,
    val unitPrice: Long,
    val amount: Long,
)

@Entity(tableName = "order_discount", indices = [Index("orderId")])
data class OrderDiscount(
    @PrimaryKey val id: String,
    val version: Int,
    val orderId: String,
    val promotionId: String?,
    val description: String,
    val amount: Long,
)

@Entity(tableName = "order_payment", indices = [Index("orderId"), Index("paidAt")])
data class OrderPayment(
    @PrimaryKey val id: String,
    val version: Int,
    val orderId: String,
    val amount: Long,
    val method: String,
    val isAdvance: Boolean,
    val reference: String?,
    val receivedById: String?,
    val paidAt: Long,
)

@Entity(tableName = "employee")
data class Employee(
    @PrimaryKey val id: String,
    val version: Int,
    val fullName: String,
    val phone: String?,
    val userId: String?,
    val notes: String?,
    val isActive: Boolean,
)

@Entity(tableName = "work_shift")
data class WorkShift(
    @PrimaryKey val id: String,
    val version: Int,
    val code: String,
    val name: String,
    val startsAt: String,
    val endsAt: String,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "payroll_rate")
data class PayrollRate(
    @PrimaryKey val id: String,
    val version: Int,
    val code: String,
    val amount: Long,
    val validFrom: String,
    val validTo: String?,
)

@Entity(tableName = "attendance_record", indices = [Index("workDate"), Index("employeeId")])
data class Attendance(
    @PrimaryKey val id: String,
    val version: Int,
    val employeeId: String,
    val workDate: String,
    val shiftId: String?,
    val clockIn: String,
    val clockOut: String?,
    val overtimeMinutes: Int,
    val notes: String?,
)

@Entity(tableName = "expense_category")
data class ExpenseCategory(
    @PrimaryKey val id: String,
    val version: Int,
    val name: String,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "expense", indices = [Index("expenseDate"), Index("paidOn"), Index("attendanceRecordId")])
data class Expense(
    @PrimaryKey val id: String,
    val version: Int,
    val expenseDate: String,
    val categoryId: String,
    val concept: String,
    val amount: Long,
    val method: String,
    val status: String,
    /** Solo si se pagó otro día: el costo es de `expenseDate` y el efectivo, de este. */
    val paidOn: String?,
    val employeeId: String?,
    val attendanceRecordId: String?,
    val productLotId: String?,
    val observations: String?,
    val createdById: String?,
    val voidReason: String?,
) {
    val isPaid: Boolean get() = status == "paid"

    /** De la caja de qué día salió el dinero, si ya salió. */
    val drawerDay: String? get() = if (isPaid) paidOn ?: expenseDate else null
}

@Entity(tableName = "product")
data class Product(
    @PrimaryKey val id: String,
    val version: Int,
    val name: String,
    val unit: String,
    val description: String?,
    val imagePath: String?,
    val isActive: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "product_lot", indices = [Index("productId")])
data class ProductLot(
    @PrimaryKey val id: String,
    val version: Int,
    val productId: String,
    val lotNumber: Int,
    val quantityReceived: Long,
    val quantityAvailable: Long,
    val salePrice: Long?,
    val receivedAt: String,
)

@Entity(tableName = "supply_sale", indices = [Index("saleDate"), Index("customerId")])
data class SupplySale(
    @PrimaryKey val id: String,
    val version: Int,
    val saleDate: String,
    val customerId: String?,
    val nit: String?,
    val method: String,
    val reference: String?,
    val total: Long,
    val soldById: String?,
    val cancelledAt: Long?,
    val cancelledById: String?,
    val cancelReason: String?,
    val createdAt: Long,
)

@Entity(tableName = "supply_sale_item", indices = [Index("saleId"), Index("lotId")])
data class SupplySaleItem(
    @PrimaryKey val id: String,
    val version: Int,
    val saleId: String,
    val lotId: String?,
    val description: String,
    val quantity: Long,
    val unitPrice: Long,
    val amount: Long,
)

@Entity(tableName = "inventory_movement", indices = [Index("lotId")])
data class InventoryMovement(
    @PrimaryKey val id: String,
    val version: Int,
    val lotId: String,
    val movementType: String,
    val quantity: Long,
    val unitPrice: Long?,
    val supplySaleItemId: String?,
    val notes: String?,
    val createdById: String?,
    val createdAt: Long,
)

@Entity(tableName = "daily_closure", indices = [Index("closeDate")])
data class DailyClosure(
    @PrimaryKey val id: String,
    val version: Int,
    val closeDate: String,
    val ordersIncome: Long,
    val suppliesIncome: Long,
    val expensesTotal: Long,
    val netTotal: Long,
    val cashIncome: Long,
    val transferIncome: Long,
    val cashExpenses: Long,
    val transferExpenses: Long,
    val ordersDelivered: Int,
    val notes: String?,
    val closedById: String?,
    val closedAt: Long?,
    val reopenedById: String?,
    val reopenReason: String?,
)

// -- lo que solo existe en el teléfono ------------------------------------

/** Un cambio hecho aquí que el servidor todavía no confirma. */
@Entity(tableName = "outbox", indices = [Index("rootId"), Index("entityId")])
data class Outbox(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val opId: String,
    val entity: String,
    val opType: String,
    val entityId: String,
    /** La boleta (o el cliente, o la venta) a la que pertenece: el orden se
     *  respeta dentro de una misma raíz. */
    val rootId: String,
    /** Otra raíz que tiene que subir antes: el cliente nuevo de una boleta. */
    val dependsOn: String?,
    val baseVersion: Int?,
    val payload: String,
    val clientTs: Long,
    /** No se envía antes de este momento: es la ventana del botón Deshacer. */
    val notBefore: Long,
    /** `queued` o `stuck` (el servidor dijo que no y una persona decide). */
    val state: String,
    val conflict: Boolean = false,
    val reason: String? = null,
    /** Lo que se hizo, dicho en español, para la pantalla de pendientes. */
    val title: String,
)

/** Un cambio que bajó mientras aquí había algo sin subir de la misma boleta. */
@Entity(tableName = "deferred_change", primaryKeys = ["entity", "id"], indices = [Index("rootId")])
data class DeferredChange(
    val entity: String,
    val id: String,
    val rootId: String,
    val version: Int,
    val deleted: Boolean,
    val data: String,
)

@Entity(tableName = "kv")
data class KeyValue(@PrimaryKey val key: String, val value: String)
