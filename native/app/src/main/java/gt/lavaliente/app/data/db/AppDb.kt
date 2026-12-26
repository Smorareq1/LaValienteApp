package gt.lavaliente.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import gt.lavaliente.app.data.Vault
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.security.SecureRandom

@Database(
    version = 1,
    entities = [
        ServiceType::class, ServiceOption::class, ServicePrice::class, GarmentType::class, Promotion::class,
        Customer::class, Order::class, OrderGarment::class, OrderCharge::class, OrderDiscount::class,
        OrderPayment::class, Employee::class, WorkShift::class, PayrollRate::class, Attendance::class,
        ExpenseCategory::class, Expense::class, Product::class, ProductLot::class, SupplySale::class,
        SupplySaleItem::class, InventoryMovement::class, DailyClosure::class,
        Outbox::class, DeferredChange::class, KeyValue::class,
    ],
)
abstract class AppDb : RoomDatabase() {
    abstract fun catalog(): CatalogDao
    abstract fun customers(): CustomerDao
    abstract fun tickets(): TicketDao
    abstract fun cash(): CashDao
    abstract fun stock(): StockDao
    abstract fun staff(): StaffDao
    abstract fun outbox(): OutboxDao

    companion object {
        private const val NAME = "lavaliente.db"
        private const val KEY = "db_key"

        /**
         * Abre la base cifrada, y la abre siempre.
         *
         * La llave vive envuelta por el Keystore del teléfono. Si ese envoltorio
         * se pierde (restaurar un respaldo en otro aparato, un Keystore dañado) el
         * archivo ya no se puede leer; en vez de dejar la app sin arrancar se
         * aparta y se empieza una copia nueva, que el servidor vuelve a llenar.
         *
         * Solo en ese caso. Con el teléfono lleno, o con una versión nueva de la
         * app a la que le falta su migración, la base está sana y puede traer
         * trabajo sin subir: ahí es mejor fallar que apartarla.
         */
        fun open(context: Context, vault: Vault): AppDb {
            System.loadLibrary("sqlcipher")
            val file = context.getDatabasePath(NAME)
            var key = vault.get(KEY)
            if (key == null && file.exists()) setAside(file)
            if (key == null) key = newKey().also { vault.put(KEY, it) }

            val db = build(context, key)
            try {
                db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM outbox").use { it.moveToFirst() }
                return db
            } catch (error: Exception) {
                if (!isUnreadable(error)) throw error
                Log.e("AppDb", "La base no abre con su llave; se aparta y se empieza otra.", error)
                runCatching { db.close() }
                setAside(file)
                vault.put("$KEY.apartada", key)
                val fresh = newKey().also { vault.put(KEY, it) }
                return build(context, fresh)
            }
        }

        private fun isUnreadable(error: Throwable): Boolean = generateSequence(error) { it.cause }.any {
            it is SQLiteDatabaseCorruptException || it.message.orEmpty().let { m -> "not a database" in m || "malformed" in m }
        }

        private fun build(context: Context, key: String): AppDb =
            Room.databaseBuilder(context, AppDb::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(key.toByteArray()))
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()

        /** 256 bits al azar en el formato de llave cruda de SQLCipher, que se
         *  salta la derivación lenta pensada para contraseñas humanas. */
        private fun newKey(): String {
            val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
            return "x'" + bytes.joinToString("") { "%02x".format(it) } + "'"
        }

        private fun setAside(file: File) {
            for (suffix in listOf("", "-wal", "-shm")) {
                val old = File(file.path + suffix)
                if (old.exists()) old.renameTo(File(file.path + ".apartada" + suffix))
            }
        }
    }
}
