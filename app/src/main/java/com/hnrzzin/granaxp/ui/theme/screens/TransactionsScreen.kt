package com.hnrzzin.granaxp.ui.theme.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hnrzzin.granaxp.model.TransactionModel
import com.hnrzzin.granaxp.model.TransactionType
import com.hnrzzin.granaxp.ui.theme.GranaXPColors
import com.hnrzzin.granaxp.ui.theme.components.AppBottomNavigationBar
import com.hnrzzin.granaxp.ui.theme.components.AppModalBottomSheet
import com.hnrzzin.granaxp.ui.theme.components.AppModalHeader
import com.hnrzzin.granaxp.ui.theme.components.AppTab
import com.hnrzzin.granaxp.ui.theme.components.HomeTopBar
import com.hnrzzin.granaxp.utils.CurrencyVisualTransformation
import com.hnrzzin.granaxp.utils.rawDigitsToAmount
import com.hnrzzin.granaxp.viewmodel.*
import kotlinx.coroutines.launch
import com.hnrzzin.granaxp.utils.amountToRawDigits
import com.hnrzzin.granaxp.utils.filterAmountDigits
import com.hnrzzin.granaxp.utils.formatCurrency
import com.hnrzzin.granaxp.ui.theme.components.RetryableError

enum class FinanceTab(val label: String) {
    HISTORICO("Histórico"), PLANILHA("Planilha"), METAS("Metas"), LEMBRETES("Lembretes")
}

@Composable
fun TransactionsScreen(
    transactionViewModel: TransactionViewModel,
    budgetViewModel: BudgetViewModel,
    goalViewModel: GoalViewModel,
    reminderViewModel: ReminderViewModel,
    userViewModel: UserViewModel,
    dailyMissionViewModel: DailyMissionViewModel,
    onNavigateToHome: () -> Unit,
    onNavigateToLearn: () -> Unit,
    onNavigateToProfile: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { FinanceTab.entries.size })
    val coroutineScope = rememberCoroutineScope()
    val selectedTab = FinanceTab.entries[pagerState.currentPage]
    val userUiState by userViewModel.uiState.collectAsStateWithLifecycle()
    val dailyMissionState by dailyMissionViewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { dailyMissionViewModel.refresh() }

    val budgetExpenses by budgetViewModel.postedExpenses.collectAsStateWithLifecycle()
    val reminderExpenses by reminderViewModel.postedExpenses.collectAsStateWithLifecycle()
    LaunchedEffect(budgetExpenses, reminderExpenses) {
        if (budgetExpenses + reminderExpenses > 0) transactionViewModel.fetchTransactions()
    }

    var showAddTransactionSheet by remember { mutableStateOf(false) }
    var showAddBudgetDialog by remember { mutableStateOf(false) }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var showAddGoalDialog by remember { mutableStateOf(false) }

    val historyListState = rememberLazyListState()
    val fabVisible by remember {
        derivedStateOf {
            val prevIndex = historyListState.firstVisibleItemIndex
            val prevOffset = historyListState.firstVisibleItemScrollOffset
            prevIndex == 0 && prevOffset < 10 || !historyListState.isScrollInProgress || prevOffset < 10
        }
    }

    Scaffold(
        containerColor = GranaXPColors.Background,
        topBar = {
            val level = (userUiState as? UserUiState.Success)?.user?.level ?: 1
            val xp = (userUiState as? UserUiState.Success)?.user?.xp ?: 0
            val nextLevelXp = (userUiState as? UserUiState.Success)?.user?.nextLevelXp ?: 100
            HomeTopBar(
                level = level,
                xp = xp,
                nextLevelXp = nextLevelXp,
                currentStreak = dailyMissionState.headerStreak(),
                onProfileClick = onNavigateToProfile
            )
        },
        bottomBar = {
            AppBottomNavigationBar(
                selectedTab = AppTab.TRANSACTIONS,
                onNavigateToHome = onNavigateToHome,
                onNavigateToTransactions = { /* já está aqui */ },
                onNavigateToLearn = onNavigateToLearn,
                onNavigateToProfile = onNavigateToProfile
            )
        },
        floatingActionButton = {
            // Sem limpar o estado, o sucesso ou o erro anterior fecharia ou sujaria o novo formulário.
            val (fabColor, fabAction, fabText) = when (selectedTab) {
                FinanceTab.HISTORICO -> Triple(GranaXPColors.Primary, { transactionViewModel.resetSaveState(); showAddTransactionSheet = true }, "Nova transação")
                FinanceTab.PLANILHA -> Triple(GranaXPColors.Blue600, { budgetViewModel.resetActionState(); showAddBudgetDialog = true }, "Novo gasto")
                FinanceTab.METAS -> Triple(GranaXPColors.Purple600, { goalViewModel.resetActionState(); showAddGoalDialog = true }, "Nova meta")
                FinanceTab.LEMBRETES -> Triple(GranaXPColors.Rose600, { reminderViewModel.resetActionState(); showAddReminderDialog = true }, "Novo lembrete")
            }

            val shouldShow = selectedTab != FinanceTab.HISTORICO || fabVisible

            AnimatedVisibility(
                visible = shouldShow,
                enter = fadeIn(tween(200)) + scaleIn(tween(200)),
                exit = fadeOut(tween(200)) + scaleOut(tween(200))
            ) {
                ExtendedFloatingActionButton(
                    onClick = fabAction,
                    containerColor = fabColor,
                    contentColor = GranaXPColors.White,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp, pressedElevation = 12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(fabText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            // Header sticky com título + tabs
            Surface(color = GranaXPColors.White, shadowElevation = 2.dp) {
                Column {
                    Text(
                        "Gestão Financeira",
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        color = GranaXPColors.Gray800,
                        modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 16.dp)
                    )

                    TabRow(
                        selectedTabIndex = pagerState.currentPage,
                        containerColor = GranaXPColors.White,
                        contentColor = GranaXPColors.Primary,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                                height = 3.dp,
                                color = GranaXPColors.Primary
                            )
                        }
                    ) {
                        FinanceTab.entries.forEachIndexed { index, tab ->
                            Tab(
                                selected = pagerState.currentPage == index,
                                onClick = {
                                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                                },
                                text = {
                                    Text(
                                        tab.label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (pagerState.currentPage == index) GranaXPColors.Primary else GranaXPColors.Gray500
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // Conteúdo com swipe 1:1
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (FinanceTab.entries[page]) {
                    FinanceTab.HISTORICO -> TransactionHistoryContent(transactionViewModel, historyListState)
                    FinanceTab.PLANILHA -> BudgetContent(budgetViewModel)
                    FinanceTab.METAS -> GoalContent(goalViewModel)
                    FinanceTab.LEMBRETES -> ReminderContent(reminderViewModel)
                }
            }
        }
    }

    if (showAddBudgetDialog) {
        AddBudgetSheet(viewModel = budgetViewModel, onDismiss = { showAddBudgetDialog = false })
    }
    if (showAddReminderDialog) {
        AddReminderDialog(viewModel = reminderViewModel, onDismiss = { showAddReminderDialog = false })
    }
    if (showAddGoalDialog) {
        AddGoalSheet(viewModel = goalViewModel, onDismiss = { showAddGoalDialog = false })
    }
    if (showAddTransactionSheet) {
        AddTransactionSheet(
            viewModel = transactionViewModel,
            onDismiss = { showAddTransactionSheet = false }
        )
    }
}

// ---------- Histórico com Sticky Headers por data ----------

@Composable
private fun TransactionHistoryContent(
    viewModel: TransactionViewModel,
    listState: LazyListState
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var transactionToEdit by remember { mutableStateOf<TransactionModel?>(null) }
    var transactionToDelete by remember { mutableStateOf<TransactionModel?>(null) }

    when (val state = uiState) {
        is TransactionUiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GranaXPColors.Primary)
            }
        }
        is TransactionUiState.Error -> {
            RetryableError(state.message, onRetry = viewModel::fetchTransactions)
        }
        is TransactionUiState.Success -> {
            if (state.transactions.isEmpty()) {
                EmptyStateCard("Nenhuma transação registrada", Modifier.padding(16.dp))
            } else {
                val grouped = remember(state.transactions) {
                    state.transactions.sortedByDescending { it.date }.groupBy { formatDateLabel(it.date) }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().background(GranaXPColors.Background),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    grouped.forEach { (dateLabel, transactions) ->
                        stickyHeader(key = dateLabel) {
                            Surface(color = GranaXPColors.Background, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    dateLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GranaXPColors.Gray500,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                        items(transactions, key = { it.id }) { transaction ->
                            TransactionListItem(
                                transaction = transaction,
                                onEdit = { viewModel.resetSaveState(); transactionToEdit = transaction },
                                onDelete = { transactionToDelete = transaction }
                            )
                        }
                    }
                }
            }
        }
    }

    transactionToEdit?.let { transaction ->
        EditTransactionSheet(
            transaction = transaction,
            viewModel = viewModel,
            onDismiss = { transactionToEdit = null }
        )
    }

    transactionToDelete?.let { transaction ->
        AlertDialog(
            onDismissRequest = { transactionToDelete = null },
            title = { Text("Excluir transação?") },
            text = { Text("Tem certeza que deseja excluir \"${transaction.title}\"? Essa ação não pode ser desfeita.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTransaction(transaction)
                    transactionToDelete = null
                }) {
                    Text("Excluir", color = GranaXPColors.Red600)
                }
            },
            dismissButton = {
                TextButton(onClick = { transactionToDelete = null }) { Text("Cancelar") }
            }
        )
    }
}

// Ajuste conforme o campo real de data em TransactionModel (assumindo com.google.firebase.Timestamp)
private fun formatDateLabel(timestamp: com.google.firebase.Timestamp): String {
    val date = timestamp.toDate()
    val today = java.util.Calendar.getInstance()
    val cal = java.util.Calendar.getInstance().apply { time = date }

    val isThisYear = today.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR)
    val isToday = today.get(java.util.Calendar.DAY_OF_YEAR) == cal.get(java.util.Calendar.DAY_OF_YEAR) &&
            today.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR)

    today.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val isYesterday = today.get(java.util.Calendar.DAY_OF_YEAR) == cal.get(java.util.Calendar.DAY_OF_YEAR) &&
            today.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR)

    return when {
        isToday -> "Hoje"
        isYesterday -> "Ontem"
        else -> {
            val sdf = java.text.SimpleDateFormat(if (isThisYear) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", java.util.Locale("pt", "BR"))
            sdf.format(date)
        }
    }
}

@Composable
fun TransactionListItem(
    transaction: TransactionModel,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = GranaXPColors.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, GranaXPColors.Gray100)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                val isReceita = transaction.type == TransactionType.RECEITA
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            if (isReceita) GranaXPColors.Emerald100 else GranaXPColors.Red100,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isReceita) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        contentDescription = null,
                        tint = if (isReceita) GranaXPColors.Emerald600 else GranaXPColors.Red600,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(transaction.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GranaXPColors.Gray800)
                    Text(transaction.category, fontSize = 12.sp, color = GranaXPColors.Gray500)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${if (transaction.type == TransactionType.RECEITA) "+" else "-"} ${formatCurrency(transaction.amount)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (transaction.type == TransactionType.RECEITA) GranaXPColors.Emerald600 else GranaXPColors.Gray800
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(width = 40.dp, height = 48.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Editar", tint = GranaXPColors.Gray500, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(width = 40.dp, height = 48.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Deletar", tint = GranaXPColors.Red600, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = GranaXPColors.Background),
        border = BorderStroke(1.dp, GranaXPColors.Gray300)
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 14.sp, color = GranaXPColors.Gray500)
        }
    }
}

@Composable
fun EditTransactionSheet(
    transaction: TransactionModel,
    viewModel: TransactionViewModel,
    onDismiss: () -> Unit
) {
    val saveState by viewModel.saveState.collectAsState()
    var amount by remember { mutableStateOf(amountToRawDigits(transaction.amount)) }
    var title by remember { mutableStateOf(transaction.title) }
    var category by remember { mutableStateOf(transaction.category) }

    val typeColor = if (transaction.type == TransactionType.DESPESA) GranaXPColors.Red500 else GranaXPColors.Primary

    LaunchedEffect(saveState) {
        if (saveState is TransactionSaveState.Success) onDismiss()
    }

    AppModalBottomSheet(onDismiss = onDismiss) {
        AppModalHeader(title = "Editar Transação", onClose = onDismiss)

        Text(
            if (transaction.type == TransactionType.RECEITA) "Receita" else "Despesa",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = typeColor
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Para mudar o tipo, exclua e crie uma nova transação.",
            fontSize = 11.sp,
            color = GranaXPColors.Gray500
        )

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = amount,
            onValueChange = { input -> amount = filterAmountDigits(input) },
            label = { Text("Valor (R$)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            visualTransformation = CurrencyVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = typeColor)
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Título") },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = typeColor)
        )

        Spacer(Modifier.height(12.dp))

        com.hnrzzin.granaxp.ui.theme.components.CategorySelectorField(
            selectedCategory = category,
            onCategoryChange = { category = it },
            focusColor = typeColor,
            modifier = Modifier.fillMaxWidth()
        )

        if (saveState is TransactionSaveState.Error) {
            Spacer(Modifier.height(8.dp))
            Text((saveState as TransactionSaveState.Error).message, color = GranaXPColors.Error, fontSize = 12.sp)
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                viewModel.updateTransaction(
                    transaction.copy(
                        title = title,
                        amount = rawDigitsToAmount(amount),
                        category = category
                    )
                )
            },
            enabled = saveState !is TransactionSaveState.Saving && amount.isNotBlank() && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = typeColor),
            shape = RoundedCornerShape(8.dp)
        ) {
            if (saveState is TransactionSaveState.Saving) {
                CircularProgressIndicator(color = GranaXPColors.White, modifier = Modifier.size(20.dp))
            } else {
                Text("Salvar Alterações", color = GranaXPColors.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
@Composable
fun AddTransactionSheet(
    viewModel: TransactionViewModel,
    onDismiss: () -> Unit
) {
    val saveState by viewModel.saveState.collectAsState()

    var type by remember { mutableStateOf(TransactionType.DESPESA) }
    var amount by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }

    LaunchedEffect(saveState) {
        if (saveState is TransactionSaveState.Success) {
            onDismiss()
        }
    }

    val typeColor = if (type == TransactionType.DESPESA) GranaXPColors.Red500 else GranaXPColors.Primary

    AppModalBottomSheet(onDismiss = onDismiss) {
        AppModalHeader(title = "Nova Transação", onClose = onDismiss)

        SimpleTypeToggle(
            selected = type,
            onSelect = { type = it }
        )

        Spacer(Modifier.height(20.dp))

        OutlinedTextField(
            value = amount,
            onValueChange = { input -> amount = filterAmountDigits(input) },
            label = { Text("Valor (R$)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            visualTransformation = CurrencyVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = typeColor)
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Título") },
            placeholder = { Text("Ex: Compra no supermercado") },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = typeColor)
        )

        Spacer(Modifier.height(12.dp))

        com.hnrzzin.granaxp.ui.theme.components.CategorySelectorField(
            selectedCategory = category,
            onCategoryChange = { category = it },
            focusColor = typeColor,
            modifier = Modifier.fillMaxWidth()
        )

        if (saveState is TransactionSaveState.Error) {
            Spacer(Modifier.height(8.dp))
            Text(
                (saveState as TransactionSaveState.Error).message,
                color = GranaXPColors.Error,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                viewModel.createTransaction(
                    title = title,
                    amount = rawDigitsToAmount(amount),
                    type = type,
                    category = category
                )
            },
            enabled = saveState !is TransactionSaveState.Saving && rawDigitsToAmount(amount) > 0 && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = typeColor),
            shape = RoundedCornerShape(8.dp)
        ) {
            if (saveState is TransactionSaveState.Saving) {
                CircularProgressIndicator(color = GranaXPColors.White, modifier = Modifier.size(20.dp))
            } else {
                Text("Salvar Transação", color = GranaXPColors.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
@Composable
private fun SimpleTypeToggle(
    selected: TransactionType,
    onSelect: (TransactionType) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GranaXPColors.Gray100, RoundedCornerShape(8.dp))
            .padding(4.dp)
    ) {
        listOf(TransactionType.DESPESA to "Despesa", TransactionType.RECEITA to "Receita").forEach { (t, label) ->
            val selectedNow = selected == t
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(6.dp),
                color = if (selectedNow) GranaXPColors.White else androidx.compose.ui.graphics.Color.Transparent,
                tonalElevation = if (selectedNow) 1.dp else 0.dp,
                shadowElevation = if (selectedNow) 1.dp else 0.dp
            ) {
                Box(
                    modifier = Modifier
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) { onSelect(t) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selectedNow) {
                            if (t == TransactionType.DESPESA) GranaXPColors.Red600 else GranaXPColors.Primary
                        } else GranaXPColors.Gray600
                    )
                }
            }
        }
    }
}
