package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.CustomerAuthBackendClient
import com.example.auth.CustomerAuthResult
import com.example.auth.CustomerSessionState
import com.example.auth.DraftCheckoutInfo
import com.example.data.CatalogRepository
import com.example.data.CustomerRepository
import com.example.data.PreferencesRepository
import com.example.data.model.CartItem
import com.example.data.payment.PaymentCallbackPayload
import com.example.data.payment.PaymentCurrencyUnit
import com.example.data.payment.PaymentEnvironment
import com.example.data.payment.PaymentFinalizeOutcome
import com.example.data.payment.PaymentRepository
import com.example.data.payment.PendingPaymentSession
import com.example.data.payment.SandboxPaymentGateway
import com.example.ui.AppViewModel
import com.example.ui.i18n.AppLang
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.CartCheckoutScreen
import com.example.ui.screens.CatalogScreen
import com.example.ui.screens.CustomerAuthDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InfoResourceScreen
import com.example.ui.screens.ProductDetailScreen
import com.example.ui.screens.RfqScreen
import com.example.ui.screens.VehicleSearchScreen
import com.example.ui.screens.admin.AdminScreen
import com.example.ui.theme.AutoWireTheme
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlueSoft
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val firebaseConfigured = com.google.firebase.FirebaseApp.getApps(this).isNotEmpty()
        setContent {
            if (firebaseConfigured) {
                AppRoot()
            } else {
                FirebaseConfigurationRequiredScreen()
            }
        }
    }
}

@Composable
private fun FirebaseConfigurationRequiredScreen() {
    MaterialTheme {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("سرویس برنامه هنوز آماده نیست") },
            text = {
                Text(
                    "پیکربندی Firebase در این نسخه موجود نیست و اتصال Backend نیز هنوز کامل نشده است. " +
                        "برای جلوگیری از بسته‌شدن ناگهانی برنامه، اجرای بخش‌های وابسته به سرویس متوقف شده است. " +
                        "اطلاعات ورود یا پرداخت را در این وضعیت وارد نکنید."
                )
            },
            confirmButton = {
                TextButton(onClick = {}) {
                    Text("متوجه شدم")
                }
            }
        )
    }
}

private enum class MainTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    CATALOG(Icons.Filled.GridView, Icons.Outlined.GridView, "nav_catalog"),
    VEHICLES(Icons.Filled.DirectionsCar, Icons.Outlined.DirectionsCar, "nav_vehicles"),
    CART(Icons.Filled.ShoppingCart, Icons.Outlined.ShoppingCart, "nav_cart"),
    ACCOUNT(Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, "nav_account")
}

private sealed interface SubScreen {
    data object None : SubScreen
    data class ProductDetail(val productId: String) : SubScreen
    data class Rfq(val prefill: String = "") : SubScreen
    data class Info(val pageKey: String) : SubScreen
    data object Admin : SubScreen
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var guestCart by remember { mutableStateOf<List<CartItem>>(emptyList()) }
    var draftCheckout by remember { mutableStateOf(DraftCheckoutInfo()) }
    var customerSession by remember { mutableStateOf(CustomerSessionState()) }
    val customerAuthClient = remember(context) {
        CustomerAuthBackendClient(
            baseUrlProvider = { BuildConfig.AUTH_BASE_URL },
            sessionStore = com.example.auth.AndroidKeystoreSessionStore(context)
        )
    }
    var activeTab by remember { mutableStateOf(MainTab.HOME) }
    var showSignInDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    key(user?.uid ?: "guest") {
        val viewModel: AppViewModel = viewModel(
            key = user?.uid ?: "guest",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val dbId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(dbId)
                    AppViewModel(
                        catalogRepo = CatalogRepository(db),
                        customerRepo = CustomerRepository(db),
                        paymentRepo = PaymentRepository(db),
                        prefsRepo = PreferencesRepository(app),
                        currentUserId = user?.uid,
                        currentUserEmail = user?.email,
                        currentUserDisplayName = user?.displayName,
                        isEmailVerified = user?.isEmailVerified == true
                    )
                }
            }
        )
        val lang by viewModel.selectedLanguage.collectAsStateWithLifecycle()
        AutoWireTheme(lang = lang) {
            AuthenticatedStoreApp(
                viewModel = viewModel,
                activeTab = activeTab,
                onTabChange = { activeTab = it },
                guestCart = guestCart,
                onGuestCartChange = { guestCart = it },
                draftCheckout = draftCheckout,
                onDraftCheckoutChange = { draftCheckout = it },
                customerSession = customerSession,
                onCustomerSessionChange = { customerSession = it },
                customerAuthClient = customerAuthClient,
                showSignInDialog = showSignInDialog,
                onShowSignInDialog = { showSignInDialog = it }
            )
        }
    }
}

@Composable
private fun AuthenticatedStoreApp(
    viewModel: AppViewModel,
    activeTab: MainTab,
    onTabChange: (MainTab) -> Unit,
    guestCart: List<CartItem>,
    onGuestCartChange: (List<CartItem>) -> Unit,
    draftCheckout: DraftCheckoutInfo,
    onDraftCheckoutChange: (DraftCheckoutInfo) -> Unit,
    customerSession: CustomerSessionState,
    onCustomerSessionChange: (CustomerSessionState) -> Unit,
    customerAuthClient: CustomerAuthBackendClient,
    showSignInDialog: Boolean,
    onShowSignInDialog: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val lang = LocalAppLang.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val manufacturers by viewModel.manufacturers.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val filteredProducts by viewModel.filteredProducts.collectAsStateWithLifecycle()
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val vehicles by viewModel.vehicles.collectAsStateWithLifecycle()
    val compatibility by viewModel.compatibility.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val activeCurrency by viewModel.activeCurrency.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val remoteCartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val addresses by viewModel.addresses.collectAsStateWithLifecycle()
    val wishlist by viewModel.wishlist.collectAsStateWithLifecycle()
    val userOrders by viewModel.userOrders.collectAsStateWithLifecycle()
    val userOrderHistory by viewModel.userOrderHistory.collectAsStateWithLifecycle()
    val userQuotations by viewModel.userQuotations.collectAsStateWithLifecycle()
    val isWholesale by viewModel.isWholesaleApproved.collectAsStateWithLifecycle()
    val allOrders by viewModel.allOrders.collectAsStateWithLifecycle()
    val allQuotations by viewModel.allQuotations.collectAsStateWithLifecycle()
    val allCustomers by viewModel.allCustomers.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val paymentProviders by viewModel.paymentProviders.collectAsStateWithLifecycle()
    val userPayments by viewModel.userPayments.collectAsStateWithLifecycle()
    val userRefunds by viewModel.userRefunds.collectAsStateWithLifecycle()
    val allPayments by viewModel.allPayments.collectAsStateWithLifecycle()
    val allPaymentEvents by viewModel.allPaymentEvents.collectAsStateWithLifecycle()
    val allRefunds by viewModel.allRefunds.collectAsStateWithLifecycle()

    val cartItems = if (viewModel.isSignedIn) remoteCartItems else guestCart

    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var isSubmittingOrder by remember { mutableStateOf(false) }
    var isSubmittingRfq by remember { mutableStateOf(false) }
    var activePaymentSession by remember { mutableStateOf<PendingPaymentSession?>(null) }

    val activeSandboxProvider = remember(paymentProviders) {
        paymentProviders.firstOrNull {
            it.enabled && it.environment.equals(PaymentEnvironment.SANDBOX.name, ignoreCase = true)
        }
    }

    // Automatically merge any guest cart items into Firestore right after sign-in
    LaunchedEffect(viewModel.currentUserId, products, variants) {
        val uid = viewModel.currentUserId ?: return@LaunchedEffect
        if (guestCart.isNotEmpty() && products.isNotEmpty() && variants.isNotEmpty()) {
            val prodMap = products.associateBy { it.id }
            val varMap = variants.associateBy { it.id }
            val snapshot = guestCart
            onGuestCartChange(emptyList())
            snapshot.forEach { item ->
                val p = prodMap[item.productId]
                val v = varMap[item.variantId]
                if (p != null && v != null) {
                    viewModel.customerRepo.addToCart(uid, p, v, item.quantity, isWholesale)
                }
            }
            viewModel.notify(strings.cartSyncedAfterSignIn)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val tabLabel: (MainTab) -> String = { tab ->
        when (tab) {
            MainTab.HOME -> strings.navHome
            MainTab.CATALOG -> strings.navCatalog
            MainTab.VEHICLES -> strings.navVehicles
            MainTab.CART -> strings.navCart
            MainTab.ACCOUNT -> strings.navAccount
        }
    }

    when (val s = subScreen) {
        is SubScreen.ProductDetail -> {
            val product = products.firstOrNull { it.id == s.productId }
            if (product != null) {
                val prodVars = variants.filter { it.productId == product.id }
                val related = products.filter { it.id != product.id && it.categoryId == product.categoryId && !it.archived }.take(6)
                val isSaved = wishlist.any { it.productId == product.id }
                Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    ProductDetailScreen(
                        product = product,
                        variants = prodVars,
                        compatibility = compatibility,
                        relatedProducts = related,
                        allVariants = variants,
                        activeCurrency = activeCurrency,
                        isWholesaleApproved = isWholesale,
                        isWishlisted = isSaved,
                        onBack = { subScreen = SubScreen.None },
                        onAddToCart = { p, v, qty ->
                            val uid = viewModel.currentUserId
                            if (uid == null) {
                                val safeQty = qty.coerceAtLeast(v.moq.coerceAtLeast(1L))
                                val existingIdx = guestCart.indexOfFirst { it.variantId == v.id }
                                val updated = if (existingIdx >= 0) {
                                    guestCart.toMutableList().apply {
                                        val prev = this[existingIdx]
                                        this[existingIdx] = prev.copy(quantity = (prev.quantity + safeQty).coerceAtMost(100000L))
                                    }
                                } else {
                                    guestCart + CartItem(
                                        id = v.id,
                                        variantId = v.id,
                                        productId = p.id,
                                        productNameFa = p.nameFa,
                                        productNameEn = p.nameEn,
                                        sku = v.sku,
                                        mpn = v.mpn ?: p.mpn,
                                        unitOfSale = v.unitOfSale,
                                        quantity = safeQty,
                                        unitPriceIrt = v.priceIrt,
                                        moq = v.moq.coerceAtLeast(1L),
                                        imageKey = p.imageKey,
                                        imageUrl = p.imageUrl
                                    )
                                }
                                onGuestCartChange(updated)
                                viewModel.notify(strings.addedToCart)
                            } else {
                                scope.launch {
                                    viewModel.customerRepo.addToCart(uid, p, v, qty, isWholesale)
                                        .onSuccess { viewModel.notify(strings.addedToCart) }
                                        .onFailure { viewModel.notify(it.message ?: "Error") }
                                }
                            }
                        },
                        onToggleWishlist = { p, saved ->
                            val uid = viewModel.currentUserId
                            if (uid == null) {
                                onShowSignInDialog(true)
                            } else {
                                scope.launch {
                                    viewModel.customerRepo.toggleWishlist(uid, p, saved)
                                }
                            }
                        },
                        onRequestQuote = { summary -> subScreen = SubScreen.Rfq(summary) },
                        onSelectRelated = { id -> subScreen = SubScreen.ProductDetail(id) }
                    )
                }
            } else {
                subScreen = SubScreen.None
            }
        }

        is SubScreen.Rfq -> {
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                RfqScreen(
                    prefilledSummary = s.prefill,
                    defaultName = profile?.displayName.orEmpty(),
                    defaultEmail = profile?.email ?: viewModel.currentUserEmail.orEmpty(),
                    defaultCompany = profile?.companyName.orEmpty(),
                    defaultPhone = profile?.phone.orEmpty(),
                    isSubmitting = isSubmittingRfq,
                    onBack = { subScreen = SubScreen.None },
                    onSubmit = { company, name, email, phone, summary, qty, note ->
                        val uid = viewModel.currentUserId
                        if (uid == null) {
                            onShowSignInDialog(true)
                        } else {
                            isSubmittingRfq = true
                            scope.launch {
                                viewModel.customerRepo.submitQuotation(
                                    userId = uid,
                                    companyName = company,
                                    contactName = name,
                                    contactEmail = email,
                                    contactPhone = phone,
                                    productSummary = summary,
                                    requestedQty = qty,
                                    customLengthNote = note
                                ).onSuccess { num ->
                                    viewModel.notify("${strings.rfqSubmitted} ($num)")
                                    subScreen = SubScreen.None
                                    onTabChange(MainTab.ACCOUNT)
                                }.onFailure {
                                    viewModel.notify(it.message ?: "Error")
                                }
                                isSubmittingRfq = false
                            }
                        }
                    }
                )
            }
        }

        is SubScreen.Info -> {
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                InfoResourceScreen(
                    pageKey = s.pageKey,
                    settings = settings,
                    products = products,
                    onBack = { subScreen = SubScreen.None }
                )
            }
        }

        SubScreen.Admin -> {
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                AdminScreen(
                    viewModel = viewModel,
                    settings = settings,
                    categories = categories,
                    manufacturers = manufacturers,
                    products = products,
                    variants = variants,
                    vehicles = vehicles,
                    compatibility = compatibility,
                    orders = allOrders,
                    quotations = allQuotations,
                    customers = allCustomers,
                    currencies = currencies,
                    auditLogs = auditLogs,
                    paymentProviders = paymentProviders,
                    payments = allPayments,
                    paymentEvents = allPaymentEvents,
                    refunds = allRefunds,
                    onBack = { subScreen = SubScreen.None }
                )
            }
        }

        SubScreen.None -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { onTabChange(tab) },
                                        icon = {
                                            if (tab == MainTab.CART && cartItems.isNotEmpty()) {
                                                BadgedBox(badge = { Badge { Text(cartItems.size.toString()) } }) {
                                                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel(tab))
                                                }
                                            } else {
                                                Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel(tab))
                                            }
                                        },
                                        label = { Text(tabLabel(tab), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = DeepNavy,
                                            selectedTextColor = DeepNavy,
                                            indicatorColor = IndustrialBlueSoft
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { padding ->
                    Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                        if (useRail) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                                MainTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { onTabChange(tab) },
                                        icon = {
                                            if (tab == MainTab.CART && cartItems.isNotEmpty()) {
                                                BadgedBox(badge = { Badge { Text(cartItems.size.toString()) } }) {
                                                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel(tab))
                                                }
                                            } else {
                                                Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel(tab))
                                            }
                                        },
                                        label = { Text(tabLabel(tab), maxLines = 1) }
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            when (activeTab) {
                                MainTab.HOME -> HomeScreen(
                                    settings = settings,
                                    categories = categories,
                                    manufacturers = manufacturers,
                                    products = products,
                                    variants = variants,
                                    currencies = currencies,
                                    activeCurrency = activeCurrency,
                                    isAdmin = viewModel.isAdmin,
                                    onSelectLanguage = viewModel::setLanguage,
                                    onSelectCurrency = viewModel::setCurrencyCode,
                                    onSearchSubmit = { q ->
                                        viewModel.updateFilter { it.copy(query = q) }
                                        onTabChange(MainTab.CATALOG)
                                    },
                                    onBrowseCatalog = {
                                        viewModel.clearFilters()
                                        onTabChange(MainTab.CATALOG)
                                    },
                                    onSelectCategory = { catId ->
                                        viewModel.updateFilter { it.copy(categoryId = catId) }
                                        onTabChange(MainTab.CATALOG)
                                    },
                                    onSelectManufacturer = { mfgId ->
                                        viewModel.updateFilter { it.copy(manufacturerId = mfgId) }
                                        onTabChange(MainTab.CATALOG)
                                    },
                                    onSelectProduct = { id -> subScreen = SubScreen.ProductDetail(id) },
                                    onOpenRfq = { subScreen = SubScreen.Rfq() },
                                    onOpenWholesale = { onTabChange(MainTab.ACCOUNT) },
                                    onOpenAdmin = { if (viewModel.isAdmin) subScreen = SubScreen.Admin },
                                    onOpenInfoPage = { key -> subScreen = SubScreen.Info(key) }
                                )

                                MainTab.CATALOG -> CatalogScreen(
                                    products = filteredProducts,
                                    variants = variants,
                                    categories = categories,
                                    manufacturers = manufacturers,
                                    activeCurrency = activeCurrency,
                                    filter = filter,
                                    isAdmin = viewModel.isAdmin,
                                    onUpdateFilter = viewModel::updateFilter,
                                    onClearFilters = viewModel::clearFilters,
                                    onSelectProduct = { id -> subScreen = SubScreen.ProductDetail(id) },
                                    onOpenAdmin = { if (viewModel.isAdmin) subScreen = SubScreen.Admin }
                                )

                                MainTab.VEHICLES -> VehicleSearchScreen(
                                    vehicles = vehicles,
                                    compatibility = compatibility,
                                    products = products,
                                    variants = variants,
                                    activeCurrency = activeCurrency,
                                    isAdmin = viewModel.isAdmin,
                                    onSelectProduct = { id -> subScreen = SubScreen.ProductDetail(id) },
                                    onOpenAdmin = { if (viewModel.isAdmin) subScreen = SubScreen.Admin }
                                )

                                MainTab.CART -> CartCheckoutScreen(
                                    cartItems = cartItems,
                                    variants = variants,
                                    addresses = addresses,
                                    settings = settings,
                                    activeCurrency = activeCurrency,
                                    activeSandboxProvider = activeSandboxProvider,
                                    activePaymentSession = activePaymentSession,
                                    isSignedIn = viewModel.isSignedIn || customerSession.isAuthenticated,
                                    isWholesaleApproved = isWholesale,
                                    isSubmitting = isSubmittingOrder,
                                    draftCheckout = draftCheckout,
                                    onDraftCheckoutChange = onDraftCheckoutChange,
                                    onUpdateQty = { item, qty, price ->
                                        val uid = viewModel.currentUserId
                                        if (uid == null) {
                                            onGuestCartChange(
                                                guestCart.map {
                                                    if (it.variantId == item.variantId) it.copy(quantity = qty, unitPriceIrt = price) else it
                                                }
                                            )
                                        } else {
                                            scope.launch {
                                                viewModel.customerRepo.updateCartQty(uid, item.variantId, qty, price)
                                            }
                                        }
                                    },
                                    onRemoveItem = { item ->
                                        val uid = viewModel.currentUserId
                                        if (uid == null) {
                                            onGuestCartChange(guestCart.filterNot { it.variantId == item.variantId })
                                        } else {
                                            scope.launch {
                                                viewModel.customerRepo.removeCartItem(uid, item.variantId)
                                            }
                                        }
                                    },
                                    onSubmitOrder = { addr, note ->
                                        val uid = viewModel.currentUserId
                                        if (uid == null) {
                                            onShowSignInDialog(true)
                                        } else {
                                            isSubmittingOrder = true
                                            scope.launch {
                                                viewModel.customerRepo.placeOrderTransactionally(
                                                    userId = uid,
                                                    cartItems = cartItems,
                                                    shippingAddress = addr,
                                                    customerNotes = note,
                                                    currencyCode = activeCurrency?.code ?: "IRT",
                                                    settings = settings,
                                                    isWholesaleApproved = isWholesale
                                                ).onSuccess { ordNum ->
                                                    viewModel.notify("${strings.orderCreatedSuccess} ($ordNum)")
                                                    onTabChange(MainTab.ACCOUNT)
                                                }.onFailure {
                                                    viewModel.notify(it.message ?: "Order failed")
                                                }
                                                isSubmittingOrder = false
                                            }
                                        }
                                    },
                                    onStartSandboxPayment = { addr, note, provider ->
                                        val uid = viewModel.currentUserId
                                        if (uid == null) {
                                            onShowSignInDialog(true)
                                        } else {
                                            isSubmittingOrder = true
                                            val unit = runCatching { PaymentCurrencyUnit.valueOf(provider.currencyUnit) }
                                                .getOrDefault(PaymentCurrencyUnit.IRT)
                                            val gateway = SandboxPaymentGateway(
                                                providerKey = provider.providerKey,
                                                currencyUnit = unit,
                                                irtMultiplier = provider.irtMultiplier
                                            )
                                            scope.launch {
                                                viewModel.paymentRepo.createPendingOrderAndInitiateSession(
                                                    userId = uid,
                                                    cartItems = cartItems,
                                                    shippingAddress = addr,
                                                    customerNotes = note,
                                                    displayCurrencyCode = activeCurrency?.code ?: "IRT",
                                                    settings = settings,
                                                    provider = provider,
                                                    gateway = gateway,
                                                    isWholesaleApproved = isWholesale
                                                ).onSuccess { session ->
                                                    activePaymentSession = session
                                                }.onFailure {
                                                    viewModel.notify(it.message ?: "Payment session failed")
                                                }
                                                isSubmittingOrder = false
                                            }
                                        }
                                    },
                                    onSimulateSandboxCallback = { session, outcome ->
                                        val gateway = SandboxPaymentGateway(
                                            providerKey = session.providerKey,
                                            currencyUnit = session.currencyUnit
                                        )
                                        val statusParam = if (outcome == "DUPLICATE_TEST") "SUCCESS" else outcome
                                        val callback = PaymentCallbackPayload(
                                            transactionId = session.transactionId,
                                            orderId = session.orderId,
                                            authority = session.sessionAuthority,
                                            statusParam = statusParam,
                                            reportedAmount = if (outcome == "AMOUNT_MISMATCH") (session.providerAmount - 100L).coerceAtLeast(1L) else session.providerAmount,
                                            reportedCurrencyUnit = session.currencyUnit.name,
                                            rawParams = mapOf("mode" to "SANDBOX", "outcome" to outcome)
                                        )
                                        scope.launch {
                                            val firstResult = viewModel.paymentRepo.verifyAndFinalizePayment(
                                                paymentId = session.paymentId,
                                                callback = callback,
                                                gateway = gateway
                                            )
                                            if (outcome == "DUPLICATE_TEST" && firstResult.isSuccess) {
                                                viewModel.paymentRepo.verifyAndFinalizePayment(
                                                    paymentId = session.paymentId,
                                                    callback = callback,
                                                    gateway = gateway
                                                ).onSuccess { dup ->
                                                    when (dup) {
                                                        is PaymentFinalizeOutcome.DuplicateIgnored ->
                                                            viewModel.notify("${strings.paymentDuplicateIgnored} (${dup.orderNumber})")
                                                        is PaymentFinalizeOutcome.Verified ->
                                                            viewModel.notify("${strings.paymentVerifiedSuccess} (${dup.orderNumber})")
                                                        is PaymentFinalizeOutcome.NonPaid ->
                                                            viewModel.notify("${dup.status}: ${dup.message}")
                                                    }
                                                    activePaymentSession = null
                                                    onTabChange(MainTab.ACCOUNT)
                                                }.onFailure {
                                                    viewModel.notify(it.message ?: "Duplicate check failed")
                                                }
                                            } else {
                                                firstResult.onSuccess { res ->
                                                    when (res) {
                                                        is PaymentFinalizeOutcome.Verified -> {
                                                            viewModel.notify("${strings.paymentVerifiedSuccess} (${res.orderNumber})")
                                                            activePaymentSession = null
                                                            onTabChange(MainTab.ACCOUNT)
                                                        }
                                                        is PaymentFinalizeOutcome.DuplicateIgnored -> {
                                                            viewModel.notify("${strings.paymentDuplicateIgnored} (${res.orderNumber})")
                                                            activePaymentSession = null
                                                        }
                                                        is PaymentFinalizeOutcome.NonPaid -> {
                                                            viewModel.notify("${res.status}: ${res.message}")
                                                            activePaymentSession = null
                                                            onTabChange(MainTab.ACCOUNT)
                                                        }
                                                    }
                                                }.onFailure {
                                                    viewModel.notify(it.message ?: "Verification failed")
                                                }
                                            }
                                        }
                                    },
                                    onDismissSandboxSession = { activePaymentSession = null },
                                    onRequireSignIn = { onShowSignInDialog(true) },
                                    onBrowseCatalog = { onTabChange(MainTab.CATALOG) }
                                )

                                MainTab.ACCOUNT -> AccountScreen(
                                    profile = profile,
                                    userEmail = customerSession.customer?.mobile ?: viewModel.currentUserEmail,
                                    isSignedIn = viewModel.isSignedIn || customerSession.isAuthenticated,
                                    isAdmin = viewModel.isAdmin,
                                    orders = userOrders,
                                    orderHistory = userOrderHistory,
                                    payments = userPayments,
                                    refunds = userRefunds,
                                    quotations = userQuotations,
                                    addresses = addresses,
                                    wishlist = wishlist,
                                    currencies = currencies,
                                    activeCurrency = activeCurrency,
                                    onSelectLanguage = viewModel::setLanguage,
                                    onSelectCurrency = viewModel::setCurrencyCode,
                                    onUpdateProfile = { displayName, phone, company ->
                                        val uid = viewModel.currentUserId ?: return@AccountScreen onShowSignInDialog(true)
                                        scope.launch {
                                            viewModel.customerRepo.updateProfile(
                                                userId = uid,
                                                displayName = displayName,
                                                phone = phone,
                                                companyName = company,
                                                taxId = profile?.taxId,
                                                preferredLang = lang.code,
                                                preferredCurrency = activeCurrency?.code ?: "IRT"
                                            ).onSuccess { viewModel.notify("Profile updated") }
                                                .onFailure { viewModel.notify(it.message ?: "Error") }
                                        }
                                    },
                                    onChangePassword = { currentPwd, newPwd ->
                                        scope.launch {
                                            when (val r = customerAuthClient.changePassword(currentPwd, newPwd)) {
                                                is CustomerAuthResult.Success -> {
                                                    onCustomerSessionChange(CustomerSessionState())
                                                    viewModel.notify(strings.passwordResetSuccess)
                                                }
                                                is CustomerAuthResult.Failure -> viewModel.notify(r.message)
                                            }
                                        }
                                    },
                                    onApplyWholesale = { company, taxId, phone ->
                                        val uid = viewModel.currentUserId ?: return@AccountScreen onShowSignInDialog(true)
                                        scope.launch {
                                            viewModel.customerRepo.applyForWholesale(uid, company, taxId, phone)
                                                .onSuccess { viewModel.notify(strings.wholesalePending) }
                                                .onFailure { viewModel.notify(it.message ?: "Error") }
                                        }
                                    },
                                    onSaveAddress = { addr ->
                                        val uid = viewModel.currentUserId ?: return@AccountScreen onShowSignInDialog(true)
                                        scope.launch {
                                            viewModel.customerRepo.saveAddress(uid, addr)
                                                .onSuccess { viewModel.notify("Address saved") }
                                        }
                                    },
                                    onDeleteAddress = { id ->
                                        val uid = viewModel.currentUserId ?: return@AccountScreen onShowSignInDialog(true)
                                        scope.launch {
                                            viewModel.customerRepo.deleteAddress(uid, id)
                                        }
                                    },
                                    onCancelOrder = { id ->
                                        scope.launch {
                                            viewModel.customerRepo.cancelOrderByCustomer(id)
                                                .onSuccess { viewModel.notify("Order cancelled") }
                                        }
                                    },
                                    onRequestRefund = { ord, amountIrt, reason ->
                                        scope.launch {
                                            viewModel.paymentRepo.requestRefund(ord, amountIrt, reason)
                                                .onSuccess { viewModel.notify(strings.refundSubmitted) }
                                                .onFailure { viewModel.notify(it.message ?: "Refund failed") }
                                        }
                                    },
                                    onRequireSignIn = { onShowSignInDialog(true) },
                                    onOpenProduct = { id -> subScreen = SubScreen.ProductDetail(id) },
                                    onOpenRfq = { subScreen = SubScreen.Rfq() },
                                    onOpenInfoPage = { key -> subScreen = SubScreen.Info(key) },
                                    onOpenAdmin = { if (viewModel.isAdmin) subScreen = SubScreen.Admin },
                                    onSignOut = {
                                        scope.launch { customerAuthClient.logout() }
                                        onCustomerSessionChange(CustomerSessionState())
                                        Firebase.auth.signOut()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSignInDialog) {
        CustomerAuthDialog(
            authClient = customerAuthClient,
            onAuthenticated = { session ->
                onCustomerSessionChange(session)
                onShowSignInDialog(false)
                viewModel.notify(strings.cartSyncedAfterSignIn)
            },
            onDismiss = { onShowSignInDialog(false) }
        )
    }
}
