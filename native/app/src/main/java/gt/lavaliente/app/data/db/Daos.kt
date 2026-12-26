package gt.lavaliente.app.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

private const val OPEN = "('received', 'in_progress', 'ready')"

@Dao
interface CatalogDao {
    @Query("SELECT * FROM service_type ORDER BY sortOrder, name") fun services(): Flow<List<ServiceType>>
    @Query("SELECT * FROM service_option ORDER BY sortOrder, name") fun options(): Flow<List<ServiceOption>>
    @Query("SELECT * FROM service_price") fun prices(): Flow<List<ServicePrice>>
    @Query("SELECT * FROM garment_type ORDER BY sortOrder, name") fun garments(): Flow<List<GarmentType>>
    @Query("SELECT * FROM promotion ORDER BY name") fun promotions(): Flow<List<Promotion>>

    @Query(
        "SELECT garmentTypeId AS id, COUNT(*) AS uses FROM order_garment g JOIN orders o ON o.id = g.orderId " +
            "WHERE o.createdAt > :since GROUP BY garmentTypeId",
    )
    fun garmentUses(since: Long): Flow<List<UseCount>>
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customer ORDER BY searchKey") fun all(): Flow<List<Customer>>
    @Query("SELECT * FROM customer WHERE id = :id") fun one(id: String): Flow<Customer?>

    @Query(
        "SELECT c.* FROM customer c JOIN (SELECT customerId, MAX(createdAt) AS latest FROM orders GROUP BY customerId) r " +
            "ON r.customerId = c.id WHERE c.isActive = 1 ORDER BY r.latest DESC LIMIT :limit",
    )
    fun recent(limit: Int): Flow<List<Customer>>

    @Query(
        "SELECT COUNT(*) AS tickets, COALESCE(SUM(total), 0) AS amount, MIN(orderDate) AS firstDay, MAX(orderDate) AS lastDay " +
            "FROM orders WHERE customerId = :id AND status != 'cancelled'",
    )
    fun stats(id: String): Flow<CustomerStats>
}

@Dao
interface TicketDao {
    /** Todo lo que todavía está en la tienda, sin importar de qué día es. */
    @Transaction
    @Query("SELECT * FROM orders WHERE status IN $OPEN ORDER BY orderDate, createdAt")
    fun open(): Flow<List<Ticket>>

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :id")
    fun one(id: String): Flow<Ticket?>

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun get(id: String): Ticket?

    @Transaction
    @Query("SELECT * FROM orders WHERE status = 'delivered' ORDER BY deliveredAt DESC LIMIT :limit")
    fun delivered(limit: Int): Flow<List<Ticket>>

    @Transaction
    @Query("SELECT * FROM orders WHERE customerId = :customerId ORDER BY createdAt DESC LIMIT :limit")
    fun ofCustomer(customerId: String, limit: Int = 60): Flow<List<Ticket>>

    @Transaction
    @Query(
        "SELECT * FROM orders WHERE customerId = :customerId AND id != :except AND status != 'cancelled' " +
            "AND EXISTS (SELECT 1 FROM order_charge c WHERE c.orderId = orders.id) ORDER BY createdAt DESC LIMIT 1",
    )
    suspend fun lastOf(customerId: String, except: String): Ticket?

    /** Entregado y sin terminar de pagar. */
    @Transaction
    @Query(
        "SELECT * FROM orders o WHERE status = 'delivered' AND total > " +
            "(SELECT COALESCE(SUM(p.amount), 0) FROM order_payment p WHERE p.orderId = o.id) ORDER BY deliveredAt",
    )
    fun owing(): Flow<List<Ticket>>

    @Transaction
    @Query(
        "SELECT o.* FROM orders o LEFT JOIN customer c ON c.id = o.customerId " +
            "WHERE o.bookletSerial LIKE '%' || :text || '%' OR c.searchKey LIKE '%' || :text || '%' " +
            "OR (:number > 0 AND o.dailyNumber = :number AND o.bookletSerial IS NULL) " +
            "ORDER BY o.createdAt DESC LIMIT 60",
    )
    suspend fun search(text: String, number: Int): List<Ticket>

    /** Con los vacíos incluidos: si la última boleta no llevó número, ya no se usa talonario. */
    @Query("SELECT COALESCE(bookletSerial, '') FROM orders WHERE status != 'cancelled' ORDER BY createdAt DESC LIMIT 12")
    suspend fun recentSerials(): List<String>

    /** El estado de la otra boleta que ya usó ese número, si hay una. Una anulada
     *  también lo gastó: esa hoja del talonario ya no sirve, y el sistema no lo repite. */
    @Query("SELECT status FROM orders WHERE bookletSerial = :serial AND id != :except LIMIT 1")
    suspend fun withSerial(serial: String, except: String): String?

    @Query("SELECT MIN(dailyNumber) FROM orders WHERE dailyNumber < 0")
    suspend fun lowestProvisional(): Int?

    @Transaction
    @Query("SELECT * FROM orders WHERE orderDate BETWEEN :from AND :to")
    fun between(from: String, to: String): Flow<List<Ticket>>
}

@Dao
interface CashDao {
    @Query(
        "SELECT p.*, o.bookletSerial, o.dailyNumber, o.status AS orderStatus, c.fullName AS customerName FROM order_payment p " +
            "LEFT JOIN orders o ON o.id = p.orderId LEFT JOIN customer c ON c.id = o.customerId " +
            "WHERE p.paidAt >= :start AND p.paidAt < :end ORDER BY p.paidAt DESC",
    )
    fun payments(start: Long, end: Long): Flow<List<PaymentLine>>

    @Transaction
    @Query("SELECT * FROM supply_sale WHERE saleDate = :day ORDER BY createdAt DESC")
    fun sales(day: String): Flow<List<Sale>>

    @Transaction
    @Query("SELECT * FROM supply_sale WHERE id = :id")
    suspend fun sale(id: String): Sale?

    @Query("SELECT * FROM expense WHERE expenseDate = :day OR paidOn = :day ORDER BY rowid DESC")
    fun expenses(day: String): Flow<List<Expense>>

    @Query("SELECT * FROM expense WHERE id = :id")
    suspend fun expense(id: String): Expense?

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expense WHERE concept = :concept")
    fun spentOn(concept: String): Flow<Long>

    @Query("SELECT * FROM expense WHERE status = 'pending' ORDER BY expenseDate")
    fun pendingExpenses(): Flow<List<Expense>>

    @Query("SELECT * FROM expense_category ORDER BY sortOrder, name")
    fun categories(): Flow<List<ExpenseCategory>>

    /** Los conceptos que más se repiten: son los botones del gasto rápido. */
    @Query(
        "SELECT * FROM expense WHERE employeeId IS NULL AND productLotId IS NULL AND rowid IN " +
            "(SELECT MAX(rowid) FROM expense GROUP BY LOWER(concept)) ORDER BY expenseDate DESC LIMIT 8",
    )
    fun frequentExpenses(): Flow<List<Expense>>

    @Query("SELECT * FROM daily_closure ORDER BY closeDate DESC LIMIT :limit")
    fun closures(limit: Int = 120): Flow<List<DailyClosure>>

    @Query("SELECT * FROM daily_closure WHERE closeDate = :day LIMIT 1")
    fun closure(day: String): Flow<DailyClosure?>

    // -- para los reportes ------------------------------------------------

    @Query("SELECT amount, method, paidAt FROM order_payment WHERE paidAt >= :start AND paidAt < :end")
    fun paid(start: Long, end: Long): Flow<List<PaidRow>>

    @Query("SELECT * FROM supply_sale WHERE saleDate BETWEEN :from AND :to AND cancelledAt IS NULL")
    fun salesBetween(from: String, to: String): Flow<List<SupplySale>>

    @Query("SELECT * FROM expense WHERE expenseDate BETWEEN :from AND :to")
    fun expensesBetween(from: String, to: String): Flow<List<Expense>>

    @Query(
        "SELECT s.name AS description, SUM(c.amount) AS amount, SUM(c.quantity) AS quantity FROM order_charge c " +
            "JOIN orders o ON o.id = c.orderId JOIN service_type s ON s.id = c.serviceTypeId " +
            "WHERE o.orderDate BETWEEN :from AND :to AND o.status != 'cancelled' GROUP BY s.name ORDER BY amount DESC",
    )
    fun byService(from: String, to: String): Flow<List<ServiceIncome>>

    @Query(
        "SELECT c.id, c.fullName, COUNT(*) AS tickets, SUM(o.total) AS amount FROM orders o " +
            "JOIN customer c ON c.id = o.customerId WHERE o.orderDate BETWEEN :from AND :to AND o.status != 'cancelled' " +
            "GROUP BY c.id ORDER BY amount DESC LIMIT 5",
    )
    fun topCustomers(from: String, to: String): Flow<List<TopCustomer>>
}

@Dao
interface StockDao {
    @Query("SELECT * FROM product ORDER BY sortOrder, name") fun products(): Flow<List<Product>>
    @Query("SELECT * FROM product_lot ORDER BY receivedAt, lotNumber") fun lots(): Flow<List<ProductLot>>

    /** Vendido aquí y todavía sin subir: el estante ya no lo tiene. */
    @Query(
        "SELECT i.* FROM supply_sale_item i JOIN supply_sale s ON s.id = i.saleId " +
            "WHERE i.version = 0 AND s.cancelledAt IS NULL",
    )
    fun unsyncedItems(): Flow<List<SupplySaleItem>>

    @Query(
        "SELECT m.* FROM inventory_movement m JOIN product_lot l ON l.id = m.lotId " +
            "WHERE l.productId = :productId ORDER BY m.createdAt DESC LIMIT 40",
    )
    fun movements(productId: String): Flow<List<InventoryMovement>>
}

@Dao
interface StaffDao {
    @Query("SELECT * FROM employee ORDER BY fullName") fun employees(): Flow<List<Employee>>
    @Query("SELECT * FROM work_shift ORDER BY sortOrder, startsAt") fun shifts(): Flow<List<WorkShift>>
    @Query("SELECT * FROM payroll_rate") fun rates(): Flow<List<PayrollRate>>

    @Query("SELECT * FROM attendance_record WHERE workDate = :day ORDER BY clockIn")
    fun attendance(day: String): Flow<List<Attendance>>

    @Query("SELECT * FROM attendance_record WHERE workDate BETWEEN :from AND :to ORDER BY workDate DESC, clockIn")
    fun attendanceBetween(from: String, to: String): Flow<List<Attendance>>

    @Query("SELECT * FROM expense WHERE attendanceRecordId IS NOT NULL AND expenseDate BETWEEN :from AND :to")
    fun overtimeExpenses(from: String, to: String): Flow<List<Expense>>
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY seq") fun all(): Flow<List<Outbox>>
    @Query("SELECT * FROM outbox ORDER BY seq") suspend fun list(): List<Outbox>
    @Query("SELECT COUNT(*) FROM outbox") suspend fun count(): Int
    @Query("SELECT value FROM kv WHERE `key` = :key") suspend fun value(key: String): String?
    @Query("INSERT OR REPLACE INTO kv(`key`, value) VALUES(:key, :value)") suspend fun put(key: String, value: String)
    @Query("DELETE FROM kv WHERE `key` = :key") suspend fun forget(key: String)
}
