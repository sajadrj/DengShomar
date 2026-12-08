package com.example.dengshomar.presentation.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dengshomar.data.local.AppDatabase
import com.example.dengshomar.data.local.entity.ExpenseEntity
import com.example.dengshomar.data.local.entity.ExpenseItemAssignmentEntity
import com.example.dengshomar.data.local.entity.ExpenseItemEntity
import com.example.dengshomar.data.local.entity.MemberEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettlementTransaction(
    val fromMemberName: String, // بدهکار
    val toMemberName: String,   // طلبکار
    val amount: Double          // مبلغ پرداختی
)

data class ExpenseItemInput(
    val name: String,
    val price: Double,
    val assignedMemberIds: List<Long>
)

class GroupDetailViewModel(
    application: Application,
    val groupId: Long
) : AndroidViewModel(application) {

    private val memberDao = AppDatabase.getDatabase(application).memberDao()
    private val expenseDao = AppDatabase.getDatabase(application).expenseDao()
    private val expenseItemDao = AppDatabase.getDatabase(application).expenseItemDao()

    val members: StateFlow<List<MemberEntity>> = memberDao.getMembersForGroup(groupId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun addMember(name: String) {
        if (name.isNotBlank()) {
            viewModelScope.launch {
                val newMember = MemberEntity(
                    name = name,
                    groupId = groupId
                )
                memberDao.insertMember(newMember)
            }
        }
    }

    val expenses: StateFlow<List<ExpenseEntity>> = expenseDao.getExpensesForGroup(groupId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allItems: StateFlow<List<ExpenseItemEntity>> = expenseItemDao.getItemsForGroup(groupId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allAssignments: StateFlow<List<ExpenseItemAssignmentEntity>> = expenseItemDao.getAssignmentsForGroup(groupId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // ثبت هزینه جدید
    fun addExpense(
        title: String,
        amount: Double,
        paidByMemberId: Long,
        items: List<ExpenseItemInput> = emptyList()
    ) {
        if (title.isNotBlank() && (amount > 0 || items.isNotEmpty())) {
            viewModelScope.launch {
                val totalAmount = if (items.isNotEmpty()) items.sumOf { it.price } else amount
                val newExpense = ExpenseEntity(
                    groupId = groupId,
                    title = title,
                    amount = totalAmount,
                    paidByMemberId = paidByMemberId,
                    date = System.currentTimeMillis()
                )
                val expenseId = expenseDao.insertExpense(newExpense)

                if (items.isNotEmpty()) {
                    items.forEach { itemInput ->
                        val itemEntity = ExpenseItemEntity(
                            expenseId = expenseId,
                            name = itemInput.name,
                            price = itemInput.price
                        )
                        val itemId = expenseItemDao.insertItem(itemEntity)
                        itemInput.assignedMemberIds.forEach { memberId ->
                            val assignment = ExpenseItemAssignmentEntity(
                                expenseId = expenseId,
                                itemId = itemId,
                                memberId = memberId
                            )
                            expenseItemDao.insertAssignment(assignment)
                        }
                    }
                }
            }
        }
    }

    // ویرایش هزینه موجود
    fun updateExpense(
        expenseId: Long,
        title: String,
        amount: Double,
        paidByMemberId: Long,
        items: List<ExpenseItemInput> = emptyList()
    ) {
        if (title.isNotBlank() && (amount > 0 || items.isNotEmpty())) {
            viewModelScope.launch {
                val totalAmount = if (items.isNotEmpty()) items.sumOf { it.price } else amount
                val updatedExpense = ExpenseEntity(
                    id = expenseId,
                    groupId = groupId,
                    title = title,
                    amount = totalAmount,
                    paidByMemberId = paidByMemberId,
                    date = System.currentTimeMillis()
                )
                expenseDao.updateExpense(updatedExpense)

                expenseItemDao.deleteItemsForExpense(expenseId)
                expenseItemDao.deleteAssignmentsForExpense(expenseId)

                if (items.isNotEmpty()) {
                    items.forEach { itemInput ->
                        val itemEntity = ExpenseItemEntity(
                            expenseId = expenseId,
                            name = itemInput.name,
                            price = itemInput.price
                        )
                        val itemId = expenseItemDao.insertItem(itemEntity)
                        itemInput.assignedMemberIds.forEach { memberId ->
                            val assignment = ExpenseItemAssignmentEntity(
                                expenseId = expenseId,
                                itemId = itemId,
                                memberId = memberId
                            )
                            expenseItemDao.insertAssignment(assignment)
                        }
                    }
                }
            }
        }
    }

    // محاسبه بدهی و طلب (تراز مالی) هر شخص به صورت زنده
    val memberBalances: StateFlow<Map<String, Double>> = combine(
        members,
        expenses,
        allItems,
        allAssignments
    ) { memberList, expenseList, itemList, assignmentList ->
        val memberCount = memberList.size
        if (memberCount == 0) return@combine emptyMap<String, Double>()

        val paidMap = mutableMapOf<Long, Double>()
        val shareMap = mutableMapOf<Long, Double>()
        memberList.forEach {
            paidMap[it.id] = 0.0
            shareMap[it.id] = 0.0
        }

        val itemsByExpense = itemList.groupBy { it.expenseId }
        val assignmentsByItem = assignmentList.groupBy { it.itemId }

        expenseList.forEach { expense ->
            val paid = paidMap[expense.paidByMemberId] ?: 0.0
            paidMap[expense.paidByMemberId] = paid + expense.amount

            val expenseItems = itemsByExpense[expense.id] ?: emptyList()
            if (expenseItems.isNotEmpty()) {
                expenseItems.forEach { item ->
                    val itemAssignments = assignmentsByItem[item.id] ?: emptyList()
                    if (itemAssignments.isNotEmpty()) {
                        val sharePerMember = item.price / itemAssignments.size
                        itemAssignments.forEach { assignment ->
                            val currentShare = shareMap[assignment.memberId] ?: 0.0
                            shareMap[assignment.memberId] = currentShare + sharePerMember
                        }
                    } else {
                        val sharePerMember = item.price / memberCount
                        memberList.forEach { member ->
                            val currentShare = shareMap[member.id] ?: 0.0
                            shareMap[member.id] = currentShare + sharePerMember
                        }
                    }
                }
            } else {
                val sharePerMember = expense.amount / memberCount
                memberList.forEach { member ->
                    val currentShare = shareMap[member.id] ?: 0.0
                    shareMap[member.id] = currentShare + sharePerMember
                }
            }
        }

        val balanceMap = mutableMapOf<String, Double>()
        memberList.forEach { member ->
            val paid = paidMap[member.id] ?: 0.0
            val share = shareMap[member.id] ?: 0.0
            balanceMap[member.name] = paid - share
        }

        balanceMap
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap()
    )

    // محاسبه تراکنش‌های پیشنهادی برای تسویه حساب
    val settlementTransactions: StateFlow<List<SettlementTransaction>> = combine(
        members,
        memberBalances
    ) { memberList, balances ->
        if (memberList.isEmpty()) return@combine emptyList<SettlementTransaction>()

        class PersonBalance(val name: String, var netBalance: Double)

        val debtors = mutableListOf<PersonBalance>()
        val creditors = mutableListOf<PersonBalance>()

        balances.forEach { (name, balance) ->
            if (balance < -0.01) {
                debtors.add(PersonBalance(name, -balance))
            } else if (balance > 0.01) {
                creditors.add(PersonBalance(name, balance))
            }
        }

        val transactions = mutableListOf<SettlementTransaction>()
        var debtorIndex = 0
        var creditorIndex = 0

        while (debtorIndex < debtors.size && creditorIndex < creditors.size) {
            val debtor = debtors[debtorIndex]
            val creditor = creditors[creditorIndex]

            val amount = minOf(debtor.netBalance, creditor.netBalance)
            if (amount > 0.01) {
                transactions.add(
                    SettlementTransaction(
                        fromMemberName = debtor.name,
                        toMemberName = creditor.name,
                        amount = amount
                    )
                )
            }

            debtor.netBalance -= amount
            creditor.netBalance -= amount

            if (debtor.netBalance < 0.01) debtorIndex++
            if (creditor.netBalance < 0.01) creditorIndex++
        }

        transactions
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            expenseItemDao.deleteItemsForExpense(expense.id)
            expenseItemDao.deleteAssignmentsForExpense(expense.id)
            expenseDao.deleteExpense(expense)
        }
    }

    fun deleteMember(member: MemberEntity) {
        viewModelScope.launch {
            memberDao.deleteMember(member)
        }
    }
}
