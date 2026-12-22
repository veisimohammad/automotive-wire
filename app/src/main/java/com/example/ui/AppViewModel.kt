package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CatalogRepository
import com.example.data.CustomerRepository
import com.example.data.PreferencesRepository
import com.example.data.UiState
import com.example.data.model.AuditLog
import com.example.data.model.BOOTSTRAPPED_ADMIN_EMAIL
import com.example.data.model.CartItem
import com.example.data.model.Category
import com.example.data.model.CurrencyConfig
import com.example.data.model.CustomerAddress
import com.example.data.model.Manufacturer
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatusHistory
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.QuotationRecord
import com.example.data.model.UserProfile
import com.example.data.model.Vehicle
import com.example.data.model.VehicleCompatibility
import com.example.data.model.WebsiteSettings
import com.example.data.model.WishlistItem
import com.example.data.payment.PaymentEventLog
import com.example.data.payment.PaymentProviderConfig
import com.example.data.payment.PaymentRecord
import com.example.data.payment.PaymentRepository
import com.example.data.payment.RefundRecord
import com.example.ui.i18n.AppLang
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CatalogFilter(
    val query: String = "",
    val categoryId: String? = null,
    val manufacturerId: String? = null,
    val wireGaugeMm2: String? = null,
    val awg: String? = null,
    val voltageRating: String? = null,
    val temperatureRange: String? = null,
    val color: String? = null,
    val conductorMaterial: String? = null,
    val inStockOnly: Boolean = false,
    val fusibleLinkOnly: Boolean = false,
    val vehicleId: String? = null
)

class AppViewModel(
    val catalogRepo: CatalogRepository,
    val customerRepo: CustomerRepository,
    val paymentRepo: PaymentRepository,
    private val prefsRepo: PreferencesRepository,
    val currentUserId: String?,
    val currentUserEmail: String?,
    private val currentUserDisplayName: String?,
    val isEmailVerified: Boolean
) : ViewModel() {

    val isSignedIn: Boolean = !currentUserId.isNullOrBlank()

    val isAdmin: Boolean =
        isSignedIn && isEmailVerified && currentUserEmail?.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true) == true

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _filter = MutableStateFlow(CatalogFilter())
    val filter: StateFlow<CatalogFilter> = _filter.asStateFlow()

    val selectedLanguage: StateFlow<AppLang> = prefsRepo.languageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppLang.FA)

    val selectedCurrencyCode: StateFlow<String> = prefsRepo.currencyCodeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "IRT")

    init {
        if (!currentUserId.isNullOrBlank()) {
            viewModelScope.launch {
                customerRepo.ensureUserProfile(currentUserId, currentUserDisplayName, currentUserEmail)
            }
        }
    }

    private fun <T> Flow<T>.toSafeUiState(tag: String, fallback: T): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(tag, "Stream error: ${root.message}", root)
                emit(UiState.Error(root.message ?: "Failed to load data"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private fun <T> Flow<List<T>>.safeList(tag: String): StateFlow<List<T>> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(tag, "Stream error: ${firestoreError?.message ?: error.message}")
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val settings: StateFlow<WebsiteSettings> = catalogRepo.observeSettings()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Settings error: ${firestoreError?.message ?: error.message}")
            emit(WebsiteSettings())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), WebsiteSettings())

    val categories: StateFlow<List<Category>> = catalogRepo.observeCategories().safeList("Categories")
    val manufacturers: StateFlow<List<Manufacturer>> = catalogRepo.observeManufacturers().safeList("Manufacturers")
    val productsState: StateFlow<UiState<List<Product>>> = catalogRepo.observeProducts().toSafeUiState("Products", emptyList())
    val products: StateFlow<List<Product>> = catalogRepo.observeProducts().safeList("ProductsList")
    val variants: StateFlow<List<ProductVariant>> = catalogRepo.observeVariants().safeList("Variants")
    val vehicles: StateFlow<List<Vehicle>> = catalogRepo.observeVehicles().safeList("Vehicles")
    val compatibility: StateFlow<List<VehicleCompatibility>> = catalogRepo.observeCompatibility().safeList("Compat")
    val currencies: StateFlow<List<CurrencyConfig>> = catalogRepo.observeCurrencies().safeList("Currencies")

    val activeCurrency: StateFlow<CurrencyConfig?> = combine(currencies, selectedCurrencyCode) { list, code ->
        list.firstOrNull { it.code.equals(code, ignoreCase = true) && it.visible }
            ?: list.firstOrNull { it.baseCurrency }
            ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val userProfile: StateFlow<UserProfile?> = (if (currentUserId != null) customerRepo.observeProfile(currentUserId) else flowOf(null))
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Profile error: ${firestoreError?.message ?: error.message}")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val cartItems: StateFlow<List<CartItem>> = (if (currentUserId != null) customerRepo.observeCart(currentUserId) else flowOf(emptyList())).safeList("Cart")
    val addresses: StateFlow<List<CustomerAddress>> = (if (currentUserId != null) customerRepo.observeAddresses(currentUserId) else flowOf(emptyList())).safeList("Addresses")
    val wishlist: StateFlow<List<WishlistItem>> = (if (currentUserId != null) customerRepo.observeWishlist(currentUserId) else flowOf(emptyList())).safeList("Wishlist")
    val userOrders: StateFlow<List<OrderRecord>> = (if (currentUserId != null) customerRepo.observeUserOrders(currentUserId) else flowOf(emptyList())).safeList("UserOrders")
    val userOrderHistory: StateFlow<List<OrderStatusHistory>> = (if (currentUserId != null) customerRepo.observeUserOrderHistory(currentUserId) else flowOf(emptyList())).safeList("UserOrderHistory")
    val userQuotations: StateFlow<List<QuotationRecord>> = (if (currentUserId != null) customerRepo.observeUserQuotations(currentUserId) else flowOf(emptyList())).safeList("UserQuotes")
    val paymentProviders: StateFlow<List<PaymentProviderConfig>> = (if (currentUserId != null) paymentRepo.observeProviders() else flowOf(emptyList())).safeList("PaymentProviders")
    val userPayments: StateFlow<List<PaymentRecord>> = (if (currentUserId != null) paymentRepo.observeUserPayments(currentUserId) else flowOf(emptyList())).safeList("UserPayments")
    val userRefunds: StateFlow<List<RefundRecord>> = (if (currentUserId != null) paymentRepo.observeUserRefunds(currentUserId) else flowOf(emptyList())).safeList("UserRefunds")

    // Admin-only streams (never subscribed by non-admin users to avoid PERMISSION_DENIED)
    val allOrders: StateFlow<List<OrderRecord>> = (if (isAdmin) customerRepo.observeAllOrders() else flowOf(emptyList())).safeList("AllOrders")
    val allOrderHistory: StateFlow<List<OrderStatusHistory>> = (if (isAdmin) customerRepo.observeAllOrderHistory() else flowOf(emptyList())).safeList("AllOrderHistory")
    val allQuotations: StateFlow<List<QuotationRecord>> = (if (isAdmin) customerRepo.observeAllQuotations() else flowOf(emptyList())).safeList("AllQuotes")
    val allCustomers: StateFlow<List<UserProfile>> = (if (isAdmin) customerRepo.observeAllCustomers() else flowOf(emptyList())).safeList("AllCustomers")
    val auditLogs: StateFlow<List<AuditLog>> = (if (isAdmin) catalogRepo.observeAuditLogs() else flowOf(emptyList())).safeList("AuditLogs")
    val allPayments: StateFlow<List<PaymentRecord>> = (if (isAdmin) paymentRepo.observeAllPayments() else flowOf(emptyList())).safeList("AllPayments")
    val allPaymentEvents: StateFlow<List<PaymentEventLog>> = (if (isAdmin) paymentRepo.observeAllEvents() else flowOf(emptyList())).safeList("AllPaymentEvents")
    val allRefunds: StateFlow<List<RefundRecord>> = (if (isAdmin) paymentRepo.observeAllRefunds() else flowOf(emptyList())).safeList("AllRefunds")

    val isWholesaleApproved: StateFlow<Boolean> = userProfile
        .map { it?.accountType == "WHOLESALE" && it.wholesaleStatus == "APPROVED" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val filteredProducts: StateFlow<List<Product>> = combine(
        products,
        variants,
        compatibility,
        _filter
    ) { prodList, varList, compatList, f ->
        val q = f.query.trim().lowercase()
        val compatProductIds = if (!f.vehicleId.isNullOrBlank()) {
            compatList.filter { it.vehicleId == f.vehicleId && it.verified }.map { it.productId }.toSet()
        } else null

        val inStockProductIds = varList.filter { it.active && it.stock > 0L }.map { it.productId }.toSet()

        val matches = prodList.filter { p ->
            if (p.archived) return@filter false
            if (f.categoryId != null && p.categoryId != f.categoryId) return@filter false
            if (f.manufacturerId != null && p.manufacturerId != f.manufacturerId) return@filter false
            if (f.fusibleLinkOnly && !p.fusibleLink) return@filter false
            if (f.inStockOnly && p.id !in inStockProductIds) return@filter false
            if (!f.wireGaugeMm2.isNullOrBlank() && !p.wireGaugeMm2.equals(f.wireGaugeMm2, ignoreCase = true)) return@filter false
            if (!f.awg.isNullOrBlank() && !p.awg.equals(f.awg, ignoreCase = true)) return@filter false
            if (!f.voltageRating.isNullOrBlank() && !p.voltageRating.orEmpty().contains(f.voltageRating, ignoreCase = true)) return@filter false
            if (!f.temperatureRange.isNullOrBlank() && !p.temperatureRange.orEmpty().contains(f.temperatureRange, ignoreCase = true)) return@filter false
            if (!f.color.isNullOrBlank() && !p.color.orEmpty().contains(f.color, ignoreCase = true)) return@filter false
            if (!f.conductorMaterial.isNullOrBlank() && !p.conductorMaterial.orEmpty().contains(f.conductorMaterial, ignoreCase = true)) return@filter false
            if (compatProductIds != null && p.id !in compatProductIds) return@filter false

            if (q.isBlank()) return@filter true
            val prodVars = varList.filter { it.productId == p.id }
            p.sku.lowercase().contains(q) ||
                p.mpn.orEmpty().lowercase().contains(q) ||
                p.nameFa.lowercase().contains(q) ||
                p.nameEn.lowercase().contains(q) ||
                p.manufacturerName.lowercase().contains(q) ||
                p.specs.values.any { it.lowercase().contains(q) } ||
                prodVars.any { it.sku.lowercase().contains(q) || it.mpn.orEmpty().lowercase().contains(q) }
        }

        // Exact SKU / MPN matching takes top priority
        if (q.isNotBlank()) {
            matches.sortedWith(
                compareByDescending<Product> {
                    it.sku.equals(q, ignoreCase = true) || it.mpn.equals(q, ignoreCase = true)
                }.thenByDescending {
                    it.sku.lowercase().startsWith(q) || it.mpn.orEmpty().lowercase().startsWith(q)
                }.thenByDescending { it.featured }
            )
        } else {
            matches
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun notify(message: String) {
        _toastMessage.tryEmit(message)
    }

    fun setLanguage(lang: AppLang) {
        viewModelScope.launch { prefsRepo.setLanguage(lang) }
    }

    fun setCurrencyCode(code: String) {
        viewModelScope.launch { prefsRepo.setCurrencyCode(code) }
    }

    fun updateFilter(transform: (CatalogFilter) -> CatalogFilter) {
        _filter.value = transform(_filter.value)
    }

    fun clearFilters() {
        _filter.value = CatalogFilter()
    }

    private companion object {
        const val TAG = "AppViewModel"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
