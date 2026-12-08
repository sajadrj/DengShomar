package com.example.dengshomar.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.dengshomar.data.local.entity.ExpenseItemEntity
import com.example.dengshomar.data.local.entity.ExpenseItemAssignmentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseItemDao {

    @Query("SELECT * FROM expense_items WHERE expenseId = :expenseId")
    fun getItemsForExpense(expenseId: Long): Flow<List<ExpenseItemEntity>>

    @Query("SELECT * FROM expense_item_assignments WHERE expenseId = :expenseId")
    fun getAssignmentsForExpense(expenseId: Long): Flow<List<ExpenseItemAssignmentEntity>>

    @Query("SELECT * FROM expense_items WHERE expenseId IN (SELECT id FROM expenses WHERE groupId = :groupId)")
    fun getItemsForGroup(groupId: Long): Flow<List<ExpenseItemEntity>>

    @Query("SELECT * FROM expense_item_assignments WHERE expenseId IN (SELECT id FROM expenses WHERE groupId = :groupId)")
    fun getAssignmentsForGroup(groupId: Long): Flow<List<ExpenseItemAssignmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ExpenseItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssignment(assignment: ExpenseItemAssignmentEntity)

    @Query("DELETE FROM expense_items WHERE expenseId = :expenseId")
    suspend fun deleteItemsForExpense(expenseId: Long)

    @Query("DELETE FROM expense_item_assignments WHERE expenseId = :expenseId")
    suspend fun deleteAssignmentsForExpense(expenseId: Long)
}
