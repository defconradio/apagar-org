package org.apagar.shared
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.QuizActivity
import org.apagar.shared.domain.service.addBrowserPopStateListener
import org.apagar.shared.domain.service.pushBrowserHistoryState
import org.apagar.shared.presentation.AuthUiState
import org.apagar.shared.presentation.AuthViewModel
import org.apagar.shared.presentation.DebtQuizViewModel
import org.apagar.shared.presentation.DeletionState
import org.apagar.shared.presentation.InvoiceReceiptViewModel
import org.apagar.shared.presentation.InvoiceSaveState
import org.apagar.shared.presentation.LocalGoogleSignIn
import org.apagar.shared.presentation.LocalInferenceSession
import org.apagar.shared.presentation.LocalInferenceViewModel
import org.apagar.shared.presentation.ModelFileAction
import org.apagar.shared.presentation.QuizScreenStep
import org.apagar.shared.presentation.navigation.AppDestination
import org.apagar.shared.presentation.ui.AccountAvatarButton
import org.apagar.shared.presentation.ui.AccountDeletedDialog
import org.apagar.shared.presentation.ui.DeleteAccountDialog
import org.apagar.shared.presentation.ui.AppDrawerActions
import org.apagar.shared.presentation.ui.AppDrawerSheet
import org.apagar.shared.presentation.ui.AuthScreen
import org.apagar.shared.presentation.ui.AuthActions
import org.apagar.shared.presentation.ui.CalculatingScreen
import org.apagar.shared.presentation.ui.DrawerSelection
import org.apagar.shared.presentation.ui.IntroScreen
import org.apagar.shared.presentation.ui.InvoiceReceiptScreen
import org.apagar.shared.presentation.ui.LocalInferenceActions
import org.apagar.shared.presentation.ui.LocalInferenceScreen
import org.apagar.shared.presentation.ui.QuizStepperScreen
import org.apagar.shared.presentation.ui.theme.AppTheme
import org.apagar.shared.presentation.ui.theme.BabyBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.apagar_logo
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun App(
    modifier: Modifier = Modifier,
    homeLinks: WebHomeActions? = null,
) {
    AppContent(modifier = modifier, homeLinks = homeLinks)
}

@Composable
private fun AppContent(
    modifier: Modifier = Modifier,
    homeLinks: WebHomeActions?,
    viewModel: DebtQuizViewModel = koinViewModel(),
    authViewModel: AuthViewModel = koinViewModel(),
    invoiceViewModel: InvoiceReceiptViewModel = koinViewModel(),
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val accountStore by authViewModel.accountStore.collectAsStateWithLifecycle()
    val inferenceSession = androidx.lifecycle.viewmodel.compose.viewModel {
        LocalInferenceSession()
    }
    val chatOwner = inferenceSession.ownerFor(accountStore.activeUserId)
    val deletion by authViewModel.deletion.collectAsStateWithLifecycle()
    val signedInUser = (authState as? AuthUiState.SignedIn)?.session?.user
    var showDeleteAccount by remember(signedInUser?.id) { mutableStateOf(false) }
    var showDeletedConfirmation by remember { mutableStateOf(false) }
    val hasPersistedAccount = accountStore.activeUserId != null
    var showAuth by remember { mutableStateOf(!hasPersistedAccount) }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val drawerSelection = when {
        backStackEntry?.destination?.hasRoute<AppDestination.AiTest>() == true -> DrawerSelection.AI
        backStackEntry?.destination?.hasRoute<AppDestination.Quiz>() == true ->
            DrawerSelection.CALCULATOR
        else -> DrawerSelection.HOME
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val closeLocalAi: () -> Unit = {
        val onAi = navController.currentDestination
            ?.hasRoute<AppDestination.AiTest>() == true
        if (onAi && navController.popBackStack()) {
            val previous = navController.currentDestination
            val route = when {
                previous?.hasRoute<AppDestination.Quiz>() == true ->
                    AppDestination.Quiz.browserPath()
                previous?.hasRoute<AppDestination.Invoice>() == true ->
                    navController.currentBackStackEntry
                        ?.toRoute<AppDestination.Invoice>()
                        ?.browserPath()
                        .orEmpty()
                else -> ""
            }
            homeLinks?.replaceRoute?.invoke(route)
        }
    }
    val openLocalAi: () -> Unit = {
        scope.launch { drawerState.close() }
        navController.navigate(AppDestination.AiTest) { launchSingleTop = true }
        pushBrowserHistoryState(AppDestination.AiTest.browserPath())
    }
    LaunchedEffect(authState) {
        when (authState) {
            is AuthUiState.SignedIn -> {
                showAuth = false
                invoiceViewModel.loadLatestInvoice(authViewModel.activeAccessToken)
            }
            is AuthUiState.SignedOut -> {
                showAuth = accountStore.activeUserId == null
                invoiceViewModel.clearLatestInvoice()
            }
            is AuthUiState.Error -> {
                showAuth = true
                invoiceViewModel.clearLatestInvoice()
            }
            is AuthUiState.AwaitingEmailConfirmation -> {
                showAuth = true
                invoiceViewModel.clearLatestInvoice()
            }
            is AuthUiState.Connecting, is AuthUiState.Loading -> Unit
        }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestInvoice by invoiceViewModel.latestInvoice.collectAsStateWithLifecycle()
    val isLoadingLatestInvoice by invoiceViewModel.isLoadingLatestInvoice.collectAsStateWithLifecycle()
    val invoiceSaveState by invoiceViewModel.saveState.collectAsStateWithLifecycle()
    var dismissedInvoiceId by remember(signedInUser?.id) { mutableStateOf<String?>(null) }
    val showInvoice = latestInvoice.let { it != null && it.invoiceId != dismissedInvoiceId }
    val returnFromInvoice: () -> Unit = {
        dismissedInvoiceId = (uiState.step as? QuizScreenStep.Result)
            ?.invoice?.invoiceId ?: latestInvoice?.invoiceId
        viewModel.resetQuiz()
        navController.popBackStack<AppDestination.Home>(inclusive = false)
    }
    LaunchedEffect(uiState.step, backStackEntry) {
        val step = uiState.step
        if (step is QuizScreenStep.Result &&
            navController.currentDestination?.hasRoute<AppDestination.Quiz>() == true
        ) {
            val destination = AppDestination.Invoice(step.invoice.invoiceId)
            navController.navigate(destination) {
                popUpTo<AppDestination.Quiz> { inclusive = true }
                launchSingleTop = true
            }
            homeLinks?.replaceRoute?.invoke(destination.browserPath())
                ?: pushBrowserHistoryState(destination.browserPath())
        }
    }
    DisposableEffect(showAuth, uiState.step, navController) {
        val removeListener = addBrowserPopStateListener {
            when {
                showAuth -> showAuth = false
                navController.currentDestination?.hasRoute<AppDestination.Invoice>() == true -> {
                    returnFromInvoice()
                }
                navController.currentDestination?.hasRoute<AppDestination.Quiz>() == true -> {
                    val currentStep = uiState.step
                    if (currentStep is QuizScreenStep.QuestionStep) {
                        if (currentStep.stepIndex > 0) viewModel.previousStep()
                        else {
                            viewModel.resetQuiz()
                            navController.popBackStack()
                        }
                    } else if (currentStep !is QuizScreenStep.Calculating) {
                        viewModel.resetQuiz()
                        navController.popBackStack()
                    }
                }
                navController.currentDestination?.hasRoute<AppDestination.Home>() == true -> Unit
                else -> navController.popBackStack()
            }
        }
        onDispose(removeListener)
    }
    AppTheme {
        // RTL layout direction flips ModalNavigationDrawer's slide-in edge to the right,
        // matching the medicina-vial design. Content is flipped back to LTR immediately.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        AppDrawerSheet(
                            accountStore = accountStore,
                            selection = drawerSelection,
                            actions = AppDrawerActions(
                                onGoHome = {
                                    scope.launch { drawerState.close() }
                                    viewModel.resetQuiz()
                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                },
                                onOpenCalculator = {
                                    scope.launch { drawerState.close() }
                                    viewModel.resetQuiz()
                                    viewModel.startQuiz()
                                    navController.navigate(AppDestination.Quiz) {
                                        launchSingleTop = true
                                    }
                                    pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                },
                                onOpenSignIn = {
                                    scope.launch { drawerState.close() }
                                    showAuth = true
                                },
                                onOpenAiTest = openLocalAi,
                                onSwitchAccount = { userId ->
                                    scope.launch { drawerState.close() }
                                    viewModel.resetQuiz()
                                    invoiceViewModel.clearLatestInvoice()
                                    dismissedInvoiceId = null
                                    navController.popBackStack<AppDestination.Home>(
                                        inclusive = false
                                    )
                                    authViewModel.switchAccount(userId)
                                },
                                onSignOut = {
                                    scope.launch { drawerState.close() }
                                    invoiceViewModel.clearLatestInvoice()
                                    dismissedInvoiceId = null
                                    viewModel.resetQuiz()
                                    authViewModel.dismissEmailConfirmation(signOut = true)
                                    navController.popBackStack<AppDestination.Home>(
                                        inclusive = false
                                    )
                                },
                                onDeleteAccount = {
                                    scope.launch { drawerState.close() }
                                    if (signedInUser != null) showDeleteAccount = true
                                },
                            ),
                        )
                    }
                },
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Scaffold(
                        modifier = modifier,
                        containerColor = BabyBlue
                    ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BabyBlue)
                ) {
                    AppTopBar(
                        accountEmail = accountStore.accounts
                            .find { it.userId == accountStore.activeUserId }
                            ?.email,
                        onLogoClick = {
                            viewModel.resetQuiz()
                            navController.popBackStack<AppDestination.Home>(inclusive = false)
                        },
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                    )
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clickable(
                                enabled = homeLinks != null &&
                                    backStackEntry?.destination
                                        ?.hasRoute<AppDestination.Home>() == true &&
                                    showInvoice,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    dismissedInvoiceId = latestInvoice?.invoiceId
                                }
                            )
                    ) {
                        val contentWidth = minOf(maxWidth, 1680.dp)
                        val horizontalPadding = if (maxWidth < 600.dp) 16.dp else 24.dp
                        if (homeLinks != null && drawerSelection == DrawerSelection.AI) {
                            Box(
                                Modifier.matchParentSize().clickable(
                                    interactionSource = remember {
                                        MutableInteractionSource()
                                    },
                                    indication = null,
                                    onClickLabel = "Volver desde el chat",
                                    onClick = closeLocalAi
                                )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .width(contentWidth)
                                .fillMaxSize()
                                .padding(horizontal = horizontalPadding)
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = AppDestination.Home,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                composable<AppDestination.Home> {
                                    Box(Modifier.fillMaxSize()) {
                                        IntroScreen(
                                            homeLinks = homeLinks?.links,
                                            savedInvoice = latestInvoice,
                                            onOpenSavedInvoice = { invoice ->
                                                dismissedInvoiceId = invoice.invoiceId
                                                viewModel.openSavedInvoice(invoice)
                                                val destination =
                                                    AppDestination.Invoice(invoice.invoiceId)
                                                navController.navigate(destination) {
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(destination.browserPath())
                                            },
                                            onStartQuiz = {
                                                viewModel.startQuiz()
                                                navController.navigate(AppDestination.Quiz) {
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                            },
                                            onDisputeInvoice = {
                                                invoiceViewModel.clearLatestInvoice()
                                                dismissedInvoiceId = null
                                                viewModel.resetQuiz()
                                                viewModel.startQuiz()
                                                navController.navigate(AppDestination.Quiz) {
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                            },
                                            onDismissSavedInvoice = {
                                                dismissedInvoiceId = latestInvoice?.invoiceId
                                            },
                                            showSavedInvoiceCard = showInvoice,
                                            isPrimaryActionLoading = authState is AuthUiState.Loading ||
                                                isLoadingLatestInvoice
                                        )
                                        if (homeLinks != null && !showInvoice) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(bottom = 20.dp)
                                            ) {
                                                homeLinks.launcher(openLocalAi)
                                            }
                                        }
                                    }
                                }
                                composable<AppDestination.Quiz> {
                                    when (val step = uiState.step) {
                                        is QuizScreenStep.QuestionStep -> QuizStepperScreen(
                                            uiState = uiState,
                                            stepIndex = step.stepIndex,
                                            onSelectCountry = viewModel::selectCountry,
                                            onUpdateBirthYear = viewModel::updateBirthYear,
                                            onSelectChildren = viewModel::selectChildren,
                                            onSelectSector = viewModel::selectSector,
                                            onSelectStealthOption = viewModel::selectStealthOption,
                                            onNext = viewModel::nextStep,
                                            onBack = {
                                                if (step.stepIndex > 0) viewModel.previousStep()
                                                else {
                                                    viewModel.resetQuiz()
                                                    navController.popBackStack<AppDestination.Home>(
                                                        inclusive = false
                                                    )
                                                }
                                            }
                                        )
                                        is QuizScreenStep.Calculating -> CalculatingScreen(
                                            statusMessageEs = step.statusMessageEs
                                        )
                                        // The navigation effect above opens the single receipt destination.
                                        is QuizScreenStep.Result,
                                        is QuizScreenStep.Intro -> Unit
                                    }
                                }
                                composable<AppDestination.AiTest> {
                                    DisposableEffect(inferenceSession) {
                                        inferenceSession.enterChat()
                                        onDispose { inferenceSession.leaveChat() }
                                    }
                                    val localInferenceViewModel: LocalInferenceViewModel =
                                        koinViewModel(viewModelStoreOwner = chatOwner)
                                    val aiState by localInferenceViewModel.uiState
                                        .collectAsStateWithLifecycle()
                                    LocalInferenceScreen(
                                        uiState = aiState,
                                        actions = LocalInferenceActions(
                                            onBack = closeLocalAi,
                                            onPromptChange = localInferenceViewModel::updatePrompt,
                                            onRun = { localInferenceViewModel.sendPrompt() },
                                            onSelectStarter = localInferenceViewModel::sendPrompt,
                                            onStop = localInferenceViewModel::stop,
                                            onClear = localInferenceViewModel::clearConversation,
                                            onDownloadModel = {
                                                localInferenceViewModel.manageModelFile(
                                                    ModelFileAction.DOWNLOAD,
                                                )
                                            },
                                            onDeleteModel = {
                                                localInferenceViewModel.manageModelFile(
                                                    ModelFileAction.DELETE,
                                                )
                                            },
                                            onDismissNotice = localInferenceViewModel::dismissNotice,
                                            onSelectModel = localInferenceViewModel::selectModel,
                                            onSaveSettings = localInferenceViewModel::saveSettings,
                                        ),
                                    )
                                }
                                composable<AppDestination.Invoice> {
                                    val result = uiState.step as? QuizScreenStep.Result
                                    val invoice = result?.invoice ?: latestInvoice
                                    if (invoice != null) {
                                        val fromHistory = result == null || result.fromHistory
                                        if (!fromHistory && authState is AuthUiState.SignedIn) {
                                            LaunchedEffect(invoice.invoiceId, authState) {
                                                invoiceViewModel.saveForAuthenticatedUser(
                                                    invoice, authViewModel.activeAccessToken
                                                )
                                            }
                                        }
                                        InvoiceReceiptScreen(
                                            invoice = invoice,
                                            saveState = if (fromHistory) InvoiceSaveState.Saved else invoiceSaveState,
                                            onReset = {
                                                invoiceViewModel.clearLatestInvoice()
                                                dismissedInvoiceId = null
                                                viewModel.resetQuiz()
                                                viewModel.startQuiz()
                                                navController.navigate(AppDestination.Quiz) {
                                                    popUpTo<AppDestination.Invoice> { inclusive = true }
                                                    launchSingleTop = true
                                                }
                                                homeLinks?.replaceRoute
                                                    ?.invoke(AppDestination.Quiz.browserPath())
                                                    ?: pushBrowserHistoryState(
                                                        AppDestination.Quiz.browserPath()
                                                    )
                                            },
                                            onDismiss = homeLinks?.let { web ->
                                                {
                                                    returnFromInvoice()
                                                    web.replaceRoute("")
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .background(HeroInk.copy(alpha = 0.88f))
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val tickerScrollState = rememberScrollState()
                        var tickerCopyWidth by remember { mutableFloatStateOf(0f) }
                        var tickerSnapshotText by remember { mutableStateOf("") }
                        LaunchedEffect(uiState.tickerActivities) {
                            if (tickerSnapshotText.isEmpty() && uiState.tickerActivities.isNotEmpty()) {
                                tickerSnapshotText = uiState.tickerActivities.joinToString("   •   ") { activity ->
                                    "${activity.fullName}(${activity.countryCode}) · $${formatTickerAmount(activity)}"
                                }
                            }
                        }
                        LaunchedEffect(Unit) {
                            while (true) {
                                delay(90_000)
                                tickerScrollState.scrollTo(0)
                                tickerCopyWidth = 0f
                                tickerSnapshotText = uiState.tickerActivities.joinToString("   •   ") { activity ->
                                    "${activity.fullName}(${activity.countryCode}) · $${formatTickerAmount(activity)}"
                                }
                            }
                        }
                        if (uiState.tickerActivities.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(tickerScrollState)
                                    .onGloballyPositioned { coordinates ->
                                        tickerCopyWidth = coordinates.size.width / 2f
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(2) {
                                    Text(
                                        text = tickerSnapshotText,
                                        modifier = Modifier.padding(end = 48.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = HeroCream,
                                        letterSpacing = 1.sp,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        LaunchedEffect(tickerCopyWidth) {
                            while (tickerCopyWidth > 0f) {
                                if (tickerScrollState.value >= tickerCopyWidth.toInt()) {
                                    tickerScrollState.scrollTo(0)
                                } else {
                                    tickerScrollState.scrollBy(0.6f)
                                }
                                delay(16)
                            }
                        }
                    }
                }
                if (showAuth && !showDeletedConfirmation &&
                    deletion != DeletionState.Deleted
                ) {
                    AuthOverlay(
                        authState = authState,
                        viewModel = authViewModel,
                        onClose = { showAuth = false }
                    )
                }
                if ((showDeleteAccount || deletion == DeletionState.Pending) &&
                    signedInUser != null
                ) {
                    DeleteAccountDialog(
                        email = signedInUser.email.orEmpty(),
                        pending = deletion == DeletionState.Pending,
                        failed = deletion == DeletionState.Failed,
                        onConfirm = { authViewModel.deleteAccount(signedInUser.id) },
                        onDismiss = {
                            showDeleteAccount = false
                            authViewModel.resetDeletion()
                        },
                    )
                }
                LaunchedEffect(deletion) {
                    if (deletion == DeletionState.Deleted) {
                        showDeleteAccount = false
                        viewModel.resetQuiz()
                        invoiceViewModel.clearLatestInvoice()
                        dismissedInvoiceId = null
                        navController.popBackStack<AppDestination.Home>(inclusive = false)
                        showDeletedConfirmation = true
                        authViewModel.resetDeletion()
                    }
                }
                if (showDeletedConfirmation) {
                    AccountDeletedDialog(
                        onDismiss = {
                            showDeletedConfirmation = false
                            authViewModel.resetDeletion()
                        },
                    )
                }
            }
        }
    }
}
}
}
}

@Suppress("FunctionNaming")
@Composable
private fun AuthOverlay(
    authState: AuthUiState,
    viewModel: AuthViewModel,
    onClose: () -> Unit,
) {
    val googleSignIn = LocalGoogleSignIn.current
    AuthScreen(
        authState = authState,
        actions = AuthActions(
            onSignIn = viewModel::signIn,
            onSignUp = viewModel::signUp,
            onLaunchOAuth = { viewModel.launchOAuth(it, googleSignIn) },
            onResend = viewModel::resendConfirmationEmail,
            onReturn = { viewModel.dismissEmailConfirmation() },
        ),
        onClose = onClose,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun AppTopBar(
    accountEmail: String?,
    onLogoClick: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TOP_BAR_HEIGHT_DP.dp)
                .background(BabyBlue)
                .padding(start = 16.dp, top = HEADER_TOP_PADDING_DP.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val logoPainter = painterResource(Res.drawable.apagar_logo)
            val logoIntrinsic = logoPainter.intrinsicSize
            val logoAspect = if (logoIntrinsic.height > 0f) {
                logoIntrinsic.width / logoIntrinsic.height
            } else {
                1f
            }
            Image(
                painter = logoPainter,
                contentDescription = "apagar.org",
                modifier = Modifier
                    .height(HEADER_LOGO_HEIGHT_DP.dp)
                    .width((HEADER_LOGO_HEIGHT_DP * logoAspect).dp)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onLogoClick,
                    ),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
            )
            AccountAvatarButton(
                accountEmail = accountEmail,
                onClick = onOpenDrawer,
            )
        }
    }
}

private const val TOP_BAR_HEIGHT_DP = 68
private const val HEADER_TOP_PADDING_DP = 12
private const val HEADER_LOGO_HEIGHT_DP = 48

private fun formatTickerAmount(activity: QuizActivity): String {
    val cents = (activity.debtAmountUsd * 100).toLong()
    val whole = cents / 100
    val fraction = (cents % 100).toString().padStart(2, '0')
    val grouped = whole.toString()
        .reversed()
        .chunked(3)
        .joinToString(".")
        .reversed()
    return "$grouped,$fraction"
}
