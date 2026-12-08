package com.example.dengshomar.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "expense_item_assignments")
data class ExpenseItemAssignmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val expenseId: Long,
    val itemId: Long,
    val memberId: Long       // عضوی که این آیتم را سهم دارد
)
