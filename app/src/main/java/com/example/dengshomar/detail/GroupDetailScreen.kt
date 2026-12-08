package com.example.dengshomar.presentation.detail

import android.app.Application
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dengshomar.data.local.entity.ExpenseEntity
import com.example.dengshomar.data.local.entity.MemberEntity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.text.DecimalFormat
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

    GroupDetailContent(
        groupName = groupName,
        members = members,
        expenses = expenses,
        memberBalances = memberBalances,
        settlementTransactions = settlementTransactions,
        onBackClick = onBackClick,
        onAddMember = { viewModel.addMember(it) },
        onDeleteMember = { viewModel.deleteMember(it) },
        onAddExpense = { title, amount, payerId, items -> viewModel.addExpense(title, amount, payerId, items) },
        onDeleteExpense = { viewModel.deleteExpense(it) }
    )
}

// مدل کمکی برای فرم افزودن آیتم در دیالوگ
data class ItemFormState(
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
    memberBalances: Map<String, Double>,
    settlementTransactions: List<SettlementTransaction> = emptyList(),
    onBackClick: () -> Unit,
    onAddMember: (String) -> Unit,
    onDeleteMember: (MemberEntity) -> Unit,
    onAddExpense: (String, Double, Long, List<ExpenseItemInput>) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("اعضا (${members.size})", "هزینه‌ها (${expenses.size})", "تسویه حساب")

    var showAddMemberDialog by remember { mutableStateOf(false) }
    var newMemberName by remember { mutableStateOf("") }

    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var expenseTitle by remember { mutableStateOf("") }
    var expenseAmount by remember { mutableStateOf("") }
    var selectedPayerId by remember { mutableStateOf(0L) }

    // حالت‌های جدید برای ثبت اقلامی و تفکیک غذاها
    var isItemizedMode by remember { mutableStateOf(false) }
    var expenseItemsList = remember { mutableStateListOf<ItemFormState>() }

    // راه‌انداز گالری/دوربین برای اسکن رسید (OCR)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selectedUri ->
            try {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, selectedUri))
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, selectedUri)
                }

                val image = InputImage.fromBitmap(bitmap, 0)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        // استخراج خطوط رسید و تلاش برای یافتن نام آیتم و قیمت
                        val allMembersIds = members.map { it.id }.toMutableSet()
                        for (block in visionText.textBlocks) {
                            for (line in block.lines) {
                                val text = line.text
                                // جستجوی اعداد داخل خط به عنوان قیمت
                                val digits = text.replace(Regex("[^0-9]"), "")
                                if (digits.length >= 3) {
                                    val price = digits.toDoubleOrNull() ?: 0.0
                                    val name = text.replace(Regex("[0-9,]+"), "").trim()
                                    if (name.isNotBlank() && price > 0) {
                                        expenseItemsList.add(
                                            ItemFormState(
                                                name = name,
                                                priceStr = price.toLong().toString(),
                                                assignedMemberIds = allMembersIds.toMutableSet()
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        isItemizedMode = true
                    }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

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
                                selectedPayerId = members.first().id
                                expenseItemsList.clear()
                                isItemizedMode = false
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
                                            Text(text = "پرداخت‌کننده: $payerName", style = MaterialTheme.typography.bodySmall)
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

        // دیالوگ پیشرفته ثبت هزینه (ساده، اقلامی و اسکن رسید OCR)
        if (showAddExpenseDialog) {
            LaunchedEffect(members) {
                if (selectedPayerId == 0L && members.isNotEmpty()) {
                    selectedPayerId = members.first().id
                }
            }

            AlertDialog(
                onDismissRequest = {
                    showAddExpenseDialog = false
                    expenseTitle = ""
                    expenseAmount = ""
                    expenseItemsList.clear()
                    isItemizedMode = false
                },
                title = { Text("ثبت هزینه جدید") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 450.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = expenseTitle,
                            onValueChange = { expenseTitle = it },
                            label = { Text("عنوان (مثلاً: رستوران، پیتزا)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
                        )

                        // دکمه‌های انتخاب حالت ثبت
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { isItemizedMode = false },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (!isItemizedMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("ثبت ساده")
                            }
                            Button(
                                onClick = { isItemizedMode = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isItemizedMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("تفکیک اقلام 🍕")
                            }
                        }

                        // دکمه اسکن رسید با دوربین/گالری (OCR)
                        OutlinedButton(
                            onClick = { imagePickerLauncher.launch("image/*") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "اسکن رسید")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("اسکن رسید با عکس (تشخیص خودکار اقلام) 📷")
                        }

                        if (!isItemizedMode) {
                            // حالت ساده
                            OutlinedTextField(
                                value = expenseAmount,
                                onValueChange = { expenseAmount = formatAmountInput(it) },
                                label = { Text("مبلغ کل (تومان)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // حالت تفکیک اقلام
                            Text("لیست اقلام فاکتور:", style = MaterialTheme.typography.titleSmall)
                            
                            // محاسبه جمع کل اقلام
                            val calculatedTotal = expenseItemsList.sumOf { 
                                convertToEnglishDigits(it.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0 
                            }
                            Text(
                                text = "مبلغ کل فاکتور: ${formatAmount(calculatedTotal)} تومان",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(expenseItemsList.indices.toList()) { index ->
                                    val item = expenseItemsList[index]
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = item.name,
                                                    onValueChange = { expenseItemsList[index] = item.copy(name = it) },
                                                    label = { Text("نام آیتم") },
                                                    singleLine = true,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = item.priceStr,
                                                    onValueChange = { expenseItemsList[index] = item.copy(priceStr = formatAmountInput(it)) },
                                                    label = { Text("مبلغ") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.width(100.dp)
                                                )
                                                IconButton(onClick = { expenseItemsList.removeAt(index) }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text("سهم چه کسانی است؟", style = MaterialTheme.typography.labelSmall)
                                            // انتخاب اعضا برای این آیتم
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                }
                            }

                            Button(
                                onClick = {
                                    val allMembersIds = members.map { it.id }.toMutableSet()
                                    expenseItemsList.add(ItemFormState(assignedMemberIds = allMembersIds))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("+ افزودن آیتم جدید به فاکتور")
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text("پرداخت‌کننده:", style = MaterialTheme.typography.bodyMedium)

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                        ) {
                            items(members) { member ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                ) {
                                    RadioButton(
                                        selected = selectedPayerId == member.id,
                                        onClick = { selectedPayerId = member.id }
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(member.name)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (isItemizedMode) {
                            val itemsInput = expenseItemsList.mapNotNull { form ->
                                val cleanedPrice = convertToEnglishDigits(form.priceStr.replace(",", "")).toDoubleOrNull() ?: 0.0
                                if (form.name.isNotBlank() && cleanedPrice > 0) {
                                    ExpenseItemInput(
                                        name = form.name,
                                        price = cleanedPrice,
                                        assignedMemberIds = form.assignedMemberIds.toList()
                                    )
                                } else null
                            }

                            if (expenseTitle.isNotBlank() && itemsInput.isNotEmpty() && selectedPayerId != 0L) {
                                onAddExpense(expenseTitle, 0.0, selectedPayerId, itemsInput)
                                expenseTitle = ""
                                expenseItemsList.clear()
                                showAddExpenseDialog = false
                            }
                        } else {
                            val cleanedText = convertToEnglishDigits(expenseAmount.replace(",", "").trim())
                            val amountVal = cleanedText.toDoubleOrNull() ?: 0.0

                            if (expenseTitle.isNotBlank() && amountVal > 0.0 && selectedPayerId != 0L) {
                                onAddExpense(expenseTitle, amountVal, selectedPayerId, emptyList())
                                expenseTitle = ""
                                expenseAmount = ""
                                showAddExpenseDialog = false
                            }
                        }
                    }) { Text("ثبت هزینه") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAddExpenseDialog = false
                        expenseTitle = ""
                        expenseAmount = ""
                        expenseItemsList.clear()
                        isItemizedMode = false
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
                onDeleteExpense = {}
            )
        }
    }
}
