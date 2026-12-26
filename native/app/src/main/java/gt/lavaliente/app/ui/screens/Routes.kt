package gt.lavaliente.app.ui.screens

import kotlinx.serialization.Serializable

/** A dónde se puede ir. */
@Serializable data object MainRoute
@Serializable data class FindRoute(val text: String = "")
@Serializable data class ReceiveRoute(val ticketId: String? = null, val customerId: String? = null)
@Serializable data object DeliverRoute
@Serializable data class HandRoute(val ticketId: String)
/** Decir qué se le hace a la ropa que solo se recibió. Con [finish], para marcarla lista. */
@Serializable data class AssignRoute(val ticketId: String, val finish: Boolean = false)
@Serializable data class TicketRoute(val ticketId: String, val pay: Boolean = false)
@Serializable data class ExpenseRoute(val expenseId: String? = null)
@Serializable data object SellRoute
@Serializable data class CloseRoute(val day: String? = null)
@Serializable data object ClosuresRoute
@Serializable data object CustomersRoute
@Serializable data class CustomerRoute(val customerId: String)
@Serializable data class CustomerEditRoute(val customerId: String? = null, val name: String = "")
@Serializable data object DebtsRoute
@Serializable data object ForgottenRoute
@Serializable data object ShelfRoute
@Serializable data class ProductRoute(val productId: String? = null)
@Serializable data object StaffRoute
@Serializable data object StaffAdminRoute
@Serializable data object ReportsRoute
@Serializable data object ServicesRoute
@Serializable data class ServiceRoute(val serviceId: String)
@Serializable data object GarmentsRoute
@Serializable data object PromotionsRoute
@Serializable data object UsersRoute
@Serializable data object DevicesRoute
@Serializable data object CategoriesRoute
@Serializable data object UnpaidRoute
@Serializable data object SettingsRoute
@Serializable data object PendingRoute
