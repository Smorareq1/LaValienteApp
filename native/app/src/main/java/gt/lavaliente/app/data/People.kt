package gt.lavaliente.app.data

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.properName
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.Attendance
import gt.lavaliente.app.data.db.Customer
import gt.lavaliente.app.data.db.CustomerStats
import gt.lavaliente.app.data.db.Employee
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.PayrollRate
import gt.lavaliente.app.data.db.WorkShift
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.sync.FeedWriter
import gt.lavaliente.app.data.sync.Store
import gt.lavaliente.app.data.sync.Written
import gt.lavaliente.app.data.sync.newId
import gt.lavaliente.app.domain.OVERTIME_CATEGORY
import gt.lavaliente.app.domain.wire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.time.LocalTime

data class CustomerDraft(
    val name: String,
    val phone: String?,
    val nit: String? = null,
    val address: String? = null,
    val notes: String? = null,
)

class Customers(private val db: AppDb, private val store: Store, scope: CoroutineScope) {
    /** Todos en memoria: así la búsqueda responde a cada letra. */
    val all: StateFlow<List<Customer>> = db.customers().all().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val recent: StateFlow<List<Customer>> = db.customers().recent(12).stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun one(id: String): Flow<Customer?> = db.customers().one(id)
    fun stats(id: String): Flow<CustomerStats> = db.customers().stats(id)

    suspend fun create(draft: CustomerDraft): Written<String> = store.write {
        val id = newId()
        createCustomer(id, draft.name, draft.phone, draft.nit, draft.address, draft.notes)
        id
    }

    suspend fun update(customer: Customer, draft: CustomerDraft): Written<Unit> = store.write {
        val name = properName(draft.name)
        put(
            "customer", customer.id,
            "fullName" to name, "phone" to draft.phone, "nit" to draft.nit, "address" to draft.address, "notes" to draft.notes,
            "searchKey" to FeedWriter.searchKey(name, draft.phone),
        )
        val body = jsonOf(
            "full_name" to name, "phone" to draft.phone, "nit" to draft.nit, "address" to draft.address, "notes" to draft.notes,
        )
        val rejected = stuckOp("customer", customer.id, "create", "update")
        if (rejected != null) rewriteOp(rejected, body) else op("customer", "update", customer.id, body, "Corregir a $name", versioned = true)
    }

    suspend fun archive(customer: Customer): Written<Unit> = store.write(undoable = true) {
        put("customer", customer.id, "isActive" to false)
        op("customer", "archive", customer.id, jsonOf(), "Archivar a ${customer.fullName}")
    }

    companion object {
        /** Quien ya está registrado con ese mismo nombre, escrito como sea. */
        fun namesake(everyone: List<Customer>, name: String): Customer? {
            val key = normalized(name)
            return if (key.length < 2) null else everyone.firstOrNull { it.isActive && normalized(it.fullName) == key }
        }

        /** Cada palabra tecleada tiene que estar: "mar gon" encuentra a Marta González. Los archivados ya no salen. */
        fun filter(everyone: List<Customer>, normalizedText: String): List<Customer> {
            val all = everyone.filter { it.isActive }
            val words = normalizedText.split(' ').filter(String::isNotEmpty)
            if (words.isEmpty()) return all
            val joined = words.joinToString("")
            return all.filter { c -> words.all { it in c.searchKey } || (joined.all(Char::isDigit) && joined in c.searchKey) }
                .sortedByDescending { it.searchKey.startsWith(words.first()) }
        }
    }
}

class Staff(private val db: AppDb, private val store: Store, private val till: Till, scope: CoroutineScope) {
    val employees: StateFlow<List<Employee>> = db.staff().employees().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val shifts: StateFlow<List<WorkShift>> = db.staff().shifts().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val rates: StateFlow<List<PayrollRate>> = db.staff().rates().stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun on(day: String): Flow<List<Attendance>> = db.staff().attendance(day)
    fun between(from: String, to: String): Flow<List<Attendance>> = db.staff().attendanceBetween(from, to)
    fun overtimePaid(from: String, to: String) = db.staff().overtimeExpenses(from, to)

    suspend fun arrive(employee: Employee, shift: WorkShift?, at: LocalTime, day: String = Days.today().toString()): Written<String> =
        store.write(undoable = true) {
            val id = newId()
            put(
                "attendance_record", id,
                "employeeId" to employee.id, "workDate" to day, "shiftId" to shift?.id, "clockIn" to at.wire(),
                "clockOut" to null, "overtimeMinutes" to 0,
            )
            op(
                "attendance_record", "create", id,
                jsonOf("employee_id" to employee.id, "work_date" to day, "shift_id" to shift?.id, "clock_in" to at.wire(), "overtime_minutes" to 0),
                title = "Entrada de ${employee.fullName}",
            )
            id
        }

    suspend fun leave(record: Attendance, employee: Employee, at: LocalTime, overtimeMinutes: Int): Written<Unit> =
        store.write(undoable = true) {
            put("attendance_record", record.id, "clockOut" to at.wire(), "overtimeMinutes" to overtimeMinutes)
            op(
                "attendance_record", "update", record.id,
                jsonOf("clock_out" to at.wire(), "overtime_minutes" to overtimeMinutes),
                title = "Salida de ${employee.fullName}",
                versioned = true,
            )
        }

    suspend fun fix(record: Attendance, employee: Employee, clockIn: LocalTime, clockOut: LocalTime?, shift: WorkShift?, overtime: Int): Written<Unit> =
        store.write(undoable = true) {
            put(
                "attendance_record", record.id,
                "clockIn" to clockIn.wire(), "clockOut" to clockOut?.wire(), "shiftId" to shift?.id, "overtimeMinutes" to overtime,
            )
            op(
                "attendance_record", "update", record.id,
                jsonOf(
                    "clock_in" to clockIn.wire(), "clock_out" to clockOut?.wire(), "shift_id" to shift?.id, "overtime_minutes" to overtime,
                ),
                title = "Corregir la hora de ${employee.fullName}",
                versioned = true,
            )
        }

    /** Las horas extra se pagan como un gasto del día, ligado a la jornada. */
    suspend fun payOvertime(record: Attendance, employee: Employee, amount: Cents, method: Method): Written<Unit> {
        val category = till.categories.value.firstOrNull { it.isActive && it.name.equals(OVERTIME_CATEGORY, ignoreCase = true) }?.id
            ?: till.defaultCategory()
        return store.write(undoable = true) {
            with(till) {
                addExpense(
                    newId(),
                    ExpenseDraft(
                        concept = "Horas extra de ${employee.fullName}", amount = amount, day = Days.today(now).toString(), method = method,
                        employeeId = employee.id, attendanceId = record.id,
                    ),
                    category,
                    dependsOn = record.id,
                )
            }
        }
    }
}
