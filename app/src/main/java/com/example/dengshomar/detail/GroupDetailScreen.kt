package com.example.dengshomar.presentation.detail

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dengshomar.data.local.entity.ExpenseEntity
import com.example.dengshomar.data.local.entity.ExpenseItemAssignmentEntity
import com.example.dengshomar.data.local.entity.ExpenseItemEntity
import com.example.dengshomar.data.local.entity.MemberEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.util.UUID
import kotlin.math.abs

// تابع تبدیل اعداد فارسی و عربی به انگلیسی
fun convertToEnglishDigits(str: String): String {
    val persian = listOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    val arabic = listOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    var result = str
    for (i in 0..9) {
        result = result.replace(persian[i], '0' + i)
        result = result.replace(arabic[i], '0' + i)
    }
    return result
}

// تابع فرمت‌دهی مبلغ به صورت ۳ رقم ۳ رقم (مثلاً ۱,۰۰۰,۰۰۰)
fun formatAmount(amount: Double): String {
    val formatter = DecimalFormat("#,###")
    return formatter.format(abs(amount).toLong())
}

// تابع فرمت‌دهی ورودی متن موقع تایپ در فیلد مبلغ
fun formatAmountInput(input: String): String {
    val cleanedDigits = convertToEnglishDigits(input).replace(Regex("[^0-9]"), "")
    if (cleanedDigits.isEmpty()) return ""
    val number = cleanedDigits.toLongOrNull() ?: return cleanedDigits
    return DecimalFormat("#,###").format(number)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    groupId: Long,
    groupName: String,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: GroupDetailViewModel = viewModel(
        factory = GroupDetailViewModelFactory(context.applicationContext as Application, groupId)
    )

    val members by viewModel.members.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val memberBalances by viewModel.memberBalances.collectAsState()
    val settlementTransactions by viewModel.settlementTransactions.collectAsState()
    val allItems by viewModel.allItems.collectAsState()
    val allAssignments by viewModel.allAssignments.collectAsState()

    GroupDetailContent(
        groupName = groupName,
        members = members,
        expenses = expenses,
        allItems = allItems,
        allAssignments = allAssignments,
        memberBalances = memberBalances,
        settlementTransactions = settlementTransactions,
        onBackClick = onBackClick,
        onAddMember = { viewModel.addMember(it) },
        onDeleteMember = { viewModel.deleteMember(it) },
        onAddExpense = { title, amount, payerId, items -> viewModel.addExpense(title, amount, payerId, items) },
        onUpdateExpense = { expenseId, title, amount, payerId, items -> viewModel.updateExpense(expenseId, title, amount, payerId, items) },
        onDeleteExpense = { viewModel.deleteExpense(it) }
    )
}

// مدل کمکی برای فرم افزودن آیتم در دیالوگ به همراه شناسه یکتا جهت جلوگیری از باگ حذف
data class ItemFormState(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "",
    var priceStr: String = "",
    var assignedMemberIds: MutableSet<Long> = mutableSetOf()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailContent(
    groupName: String,
    members: List<MemberEntity>,
    expenses: List<ExpenseEntity>,
    allItems: List<ExpenseItemEntity> = emptyList(),
    allAssignments: List<ExpenseItemAssignmentEntity> = emptyList(),
    memberBalances: Map<String, Double>,
    settlementTransactions: List<SettlementTransaction> = emptyList(),
    onBackClick: () -> Unit,
    onAddMember: (String) -> Unit,
    onDeleteMember: (MemberEntity) -> Unit,
    onAddExpense: (String, Double, Long, List<ExpenseItemInput>) -> Unit,
    onUpdateExpense: (Long, String, Double, Long, List<ExpenseItemInput>) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("اعضا (${members.size})", "هزینه‌ها (${expenses.size})", "تسویه حساب")

    var showAddMemberDialog by remember { mutableStateOf(false) }
    var newMemberName by remember { mutableStateOf("") }

    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var expenseTitle by remember { mutableStateOf("") }
    var expenseAmount by remember { mutableStateOf("") }
    var selectedPayerId by remember { mutableStateOf(0L) }

    var isItemizedMode by remember { mutableStateOf(false) }
    val expenseItemsList = remember { mutableStateListOf<ItemFormState>() }
    var expenseErrorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("گروه: $groupName") },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "بازگشت"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                TabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (selectedTab != 2) {
                FloatingActionButton(
                    onClick = {
                        if (selectedTab == 0) {
                            showAddMemberDialog = true
                        } else {
                            if (members.isNotEmpty()) {
                                editingExpense = null
                                expenseTitle = ""
                                expenseAmount = ""
                                selectedPayerId = members.first().id
                                expenseItemsList.clear()
                                isItemizedMode = false
                                expenseErrorMessage = null
                                showAddExpenseDialog = true
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "افزودن")
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    if (members.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("هنوز عضوی اضافه نشده است. دکمه + را بزنید.")
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(members) { member ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(text = member.name, style = MaterialTheme.typography.titleMedium)
                                        IconButton(onClick = { onDeleteMember(member) }) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "حذف عضو",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (expenses.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("هنوز هزینه‌ای ثبت نشده است.")
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(expenses) { expense ->
                                val payerName = members.find { it.id == expense.paidByMemberId }?.name ?: "نامشخص"
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(text = expense.title, style = MaterialTheme.typography.titleMedium)
                                                Text(text = "${formatAmount(expense.amount)} تومان", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(text = "پرداخت‌کننده کل: $payerName", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                editingExpense = expense
                                                expenseTitle = expense.title
                                                selectedPayerId = expense.paidByMemberId
                                                expenseErrorMessage = null

                                                val existingItems = allItems.filter { it.expenseId == expense.id }
                                                if (existingItems.isNotEmpty()) {
                                                    isItemizedMode = true
                                                    expenseItemsList.clear()
                                                    existingItems.forEach { item ->
                                                        val assignedIds = allAssignments
                                                            .filter { it.itemId == item.id }
                                                            .map { it.memberId }
                                                            .toMutableSet()
                                                        expenseItemsList.add(
                                                            ItemFormState(
                                                                name = item.name,
                                                                priceStr = formatAmount(item.price),
                                                                assignedMemberIds = assignedIds
                                                            )
                                                        )
                                                    }
                                                } else {
                                                    isItemizedMode = false
                                                    expenseAmount = formatAmount(expense.amount)
                                                    expenseItemsList.clear()
                                                }
                                                showAddExpenseDialog = true
                                            }) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = "ویرایش",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(onClick = { onDeleteExpense(expense) }) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "حذف",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    if (members.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("ابتدا اعضا را به گروه اضافه کنید.")
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Text(
                                    text = "نحوه تسویه (پرداخت‌ها):",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }

                            if (settlementTransactions.isEmpty()) {
                                item {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Text(
                                            text = "همه حساب‌ها تسویه هستند! هیچ پرداختی نیاز نیست. 🎉",
                                            modifier = Modifier.padding(16.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            } else {
                                items(settlementTransactions) { transaction ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${transaction.fromMemberName} ⬅️ ${transaction.toMemberName}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = "${transaction.fromMemberName} باید به ${transaction.toMemberName} بدهد",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                                )
                                            }
                                            Text(
                                                text = "${formatAmount(transaction.amount)} تومان",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "تراز مالی کل اعضا:",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }

                            items(memberBalances.entries.toList()) { entry ->
                                val name = entry.key
                                val balance = entry.value
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(text = name, style = MaterialTheme.typography.titleMedium)

                                        val statusText = when {
                                            balance > 0 -> "طلبکار: +${formatAmount(balance)} تومان"
                                            balance < 0 -> "بدهکار: -${formatAmount(balance)} تومان"
                                            else -> "بی‌حساب (تسویه)"
                                        }
                                        val statusColor = if (balance >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = statusColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // دیالوگ افزودن عضو
        if (showAddMemberDialog) {
            AlertDialog(
                onDismissRequest = { showAddMemberDialog = false; newMemberName = "" },
                title = { Text("افزودن عضو جدید") },
                text = {
                    OutlinedTextField(
                        value = newMemberName,
                        onValueChange = { newMemberName = it },
                        label = { Text("نام عضو") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (newMemberName.isNotBlank()) {
                            onAddMember(newMemberName)
                            newMemberName = ""
                            showAddMemberDialog = false
                        }
                    }) { Text("افزودن") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddMemberDialog = false; newMemberName = "" }) { Text("انصراف") }
                }
            )
        }

        // دیالوگ ثبت و ویرایش هزینه (اسکرول‌پذیر و خودکار)
        if (showAddExpenseDialog) {
            val dialogScrollState = rememberScrollState()
            val coroutineScope = rememberCoroutineScope()

            LaunchedEffect(members) {
                if (selectedPayerId == 0L && members.isNotEmpty()) {
                    selectedPayerId = members.first().id
                }
            }

            AlertDialog(
                onDismissRequest = {
                    showAddExpenseDialog = false
                    editingExpense = null
                    expenseTitle = ""
                    expenseAmount = ""
                    expenseItemsList.clear()
                    isItemizedMode = false
                    expenseErrorMessage = null
                },
                title = { Text(if (editingExpense == null) "ثبت هزینه جدید" else "ویرایش هزینه") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 500.dp)
                            .verticalScroll(dialogScrollState),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (expenseErrorMessage != null) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = expenseErrorMessage!!,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = expenseTitle,
                            onValueChange = { expenseTitle = it },
                            label = { Text("عنوان فاکتور (مثلاً: رستوران دورهمی)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
                        )

                        // انتخاب حالت ثبت
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            SegmentedButton(
                                selected = !isItemizedMode,
                                onClick = { isItemizedMode = false },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                            ) {
                                Text("ثبت ساده")
                            }
                            SegmentedButton(
                                selected = isItemizedMode,
                                onClick = {
                                    isItemizedMode = true
                                    if (expenseItemsList.isEmpty()) {
                                        expenseItemsList.add(ItemFormState(assignedMemberIds = mutableSetOf()))
                                    }
                                    coroutineScope.launch {
                                        delay(100)
                                        dialogScrollState.animateScrollTo(dialogScrollState.maxValue)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                            ) {
                                Text("تفکیک اقلام")
                            }
                        }

                        // انتخاب پرداخت‌کننده با FilterChip متناسب و بدون برش
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "پرداخت‌کننده کل فاکتور:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            members.forEach { member ->
                                FilterChip(
                                    selected = selectedPayerId == member.id,
                                    onClick = { selectedPayerId = member.id },
                                    label = { Text(member.name) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        if (!isItemizedMode) {
                            OutlinedTextField(
                                value = expenseAmount,
                                onValueChange = { expenseAmount = formatAmountInput(it) },
                                label = { Text("مبلغ کل فاکتور (تومان)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("اقلام فاکتور:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                val calculatedTotal = expenseItemsList.sumOf {
                                    convertToEnglishDigits(it.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0
                                }
                                Text(
                                    text = "جمع کل: ${formatAmount(calculatedTotal)} تومان",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // لیست اقلام داخل ستون اصلی اسکرول‌پذیر
                            expenseItemsList.forEachIndexed { index, item ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "آیتم شماره ${index + 1}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            IconButton(
                                                onClick = { expenseItemsList.remove(item) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "حذف آیتم",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = item.name,
                                                onValueChange = { expenseItemsList[index] = item.copy(name = it) },
                                                label = { Text("نام آیتم (مثلاً پیتزا)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
                                            )
                                            OutlinedTextField(
                                                value = item.priceStr,
                                                onValueChange = { expenseItemsList[index] = item.copy(priceStr = formatAmountInput(it)) },
                                                label = { Text("مبلغ این آیتم (تومان)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        val itemPriceVal = convertToEnglishDigits(item.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("این آیتم سهم چه کسانی است؟", style = MaterialTheme.typography.labelSmall)
                                            if (item.assignedMemberIds.isEmpty()) {
                                                Text("⚠️ هیچ‌کس انتخاب نشده", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            } else {
                                                val sharePerPerson = itemPriceVal / item.assignedMemberIds.size
                                                Text("سهم هر نفر: ${formatAmount(sharePerPerson)} تومان", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            members.forEach { member ->
                                                val isSelected = item.assignedMemberIds.contains(member.id)
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = {
                                                        val newSet = item.assignedMemberIds.toMutableSet()
                                                        if (isSelected) newSet.remove(member.id) else newSet.add(member.id)
                                                        expenseItemsList[index] = item.copy(assignedMemberIds = newSet)
                                                    },
                                                    label = { Text(member.name) }
                                                )
                                            }
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        expenseItemsList.add(ItemFormState(assignedMemberIds = mutableSetOf()))
                                        coroutineScope.launch {
                                            delay(100)
                                            dialogScrollState.animateScrollTo(dialogScrollState.maxValue)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                ) {
                                    Text("+ افزودن آیتم جدید به فاکتور")
                                }

                                // پیش‌نمایش محاسبه زنده سهم هر نفر
                                val liveMemberShares = remember(expenseItemsList.toList(), members) {
                                    val shares = members.associate { it.id to 0.0 }.toMutableMap()
                                    expenseItemsList.forEach { form ->
                                        val cleanedPrice = convertToEnglishDigits(form.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0
                                        if (form.assignedMemberIds.isNotEmpty() && cleanedPrice > 0) {
                                            val sharePerPerson = cleanedPrice / form.assignedMemberIds.size
                                            form.assignedMemberIds.forEach { memberId ->
                                                shares[memberId] = (shares[memberId] ?: 0.0) + sharePerPerson
                                            }
                                        }
                                    }
                                    shares
                                }

                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("خلاصه محاسبه سهم هر نفر در این فاکتور:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        members.forEach { member ->
                                            val share = liveMemberShares[member.id] ?: 0.0
                                            val isPayer = member.id == selectedPayerId
                                            val payerTag = if (isPayer) " 💳 (پرداخت‌کننده کل)" else ""
                                            Text(
                                                text = "• ${member.name}: ${formatAmount(share)} تومان$payerTag",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (share > 0 || isPayer) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (expenseTitle.isBlank()) {
                            expenseErrorMessage = "لطفاً عنوان هزینه را وارد کنید."
                            coroutineScope.launch {
                                dialogScrollState.animateScrollTo(0)
                            }
                            return@TextButton
                        }
                        if (selectedPayerId == 0L) {
                            expenseErrorMessage = "لطفاً پرداخت‌کننده را انتخاب کنید."
                            return@TextButton
                        }

                        if (isItemizedMode) {
                            if (expenseItemsList.isEmpty()) {
                                expenseErrorMessage = "لطفاً حداقل یک آیتم به فاکتور اضافه کنید."
                                return@TextButton
                            }
                            val itemsInput = expenseItemsList.mapNotNull { form ->
                                val cleanedPrice = convertToEnglishDigits(form.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0
                                if (form.name.isNotBlank() && cleanedPrice > 0 && form.assignedMemberIds.isNotEmpty()) {
                                    ExpenseItemInput(
                                        name = form.name,
                                        price = cleanedPrice,
                                        assignedMemberIds = form.assignedMemberIds.toList()
                                    )
                                } else null
                            }

                            if (itemsInput.isEmpty() || itemsInput.size != expenseItemsList.size) {
                                expenseErrorMessage = "اطلاعات یکی از اقلام ناقص است (نام، مبلغ و انتخاب حداقل یک نفر الزامی است)."
                                return@TextButton
                            }

                            if (editingExpense != null) {
                                onUpdateExpense(editingExpense!!.id, expenseTitle, 0.0, selectedPayerId, itemsInput)
                            } else {
                                onAddExpense(expenseTitle, 0.0, selectedPayerId, itemsInput)
                            }
                            expenseTitle = ""
                            expenseItemsList.clear()
                            editingExpense = null
                            expenseErrorMessage = null
                            showAddExpenseDialog = false
                        } else {
                            val cleanedText = convertToEnglishDigits(expenseAmount.replace(",", "").trim())
                            val amountVal = cleanedText.toDoubleOrNull() ?: 0.0

                            if (amountVal <= 0.0) {
                                expenseErrorMessage = "لطفاً مبلغ معتبری وارد کنید."
                                return@TextButton
                            }

                            if (editingExpense != null) {
                                onUpdateExpense(editingExpense!!.id, expenseTitle, amountVal, selectedPayerId, emptyList())
                            } else {
                                onAddExpense(expenseTitle, amountVal, selectedPayerId, emptyList())
                            }
                            expenseTitle = ""
                            expenseAmount = ""
                            editingExpense = null
                            expenseErrorMessage = null
                            showAddExpenseDialog = false
                        }
                    }) { Text(if (editingExpense == null) "ثبت هزینه" else "بروزرسانی") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAddExpenseDialog = false
                        editingExpense = null
                        expenseTitle = ""
                        expenseAmount = ""
                        expenseItemsList.clear()
                        isItemizedMode = false
                        expenseErrorMessage = null
                    }) { Text("انصراف") }
                }
            )
        }
    }
}

// 3. بخش پریویو (همراه با دیتای تستی)
@Preview(showBackground = true, locale = "fa")
@Composable
fun GroupDetailScreenPreview() {
    MaterialTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            GroupDetailContent(
                groupName = "سفر شمال",
                members = listOf(
                    MemberEntity(id = 1L, groupId = 1L, name = "سجاد"),
                    MemberEntity(id = 2L, groupId = 1L, name = "علی")
                ),
                expenses = listOf(
                    ExpenseEntity(id = 1L, groupId = 1L, title = "شام", amount = 450000.0, paidByMemberId = 1L, date = 0L)
                ),
                memberBalances = mapOf(
                    "سجاد" to 225000.0,
                    "علی" to -225000.0
                ),
                settlementTransactions = listOf(
                    SettlementTransaction(fromMemberName = "علی", toMemberName = "سجاد", amount = 225000.0)
                ),
                onBackClick = {},
                onAddMember = {},
                onDeleteMember = {},
                onAddExpense = { _, _, _, _ -> },
                onUpdateExpense = { _, _, _, _, _ -> },
                onDeleteExpense = {}
            )
        }
    }
}
