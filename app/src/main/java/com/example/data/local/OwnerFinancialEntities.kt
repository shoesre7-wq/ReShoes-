package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.FinancialPeriodSnapshot
import com.example.data.OperatingExpense
import com.example.data.OtherFinancialEntry
import com.example.data.OwnerExpenseCategory
import com.example.data.OwnerFinancialTarget
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "owner_expense_categories")
data class OwnerExpenseCategoryEntity(
    @PrimaryKey val code: String,
    val name: String,
    val description: String,
    val active: Boolean,
    val sortOrder: Int
) {
    fun toDomain(): OwnerExpenseCategory = OwnerExpenseCategory(
        code = code,
        name = name,
        description = description,
        active = active,
        sortOrder = sortOrder
    )
}

@Entity(
    tableName = "owner_operating_expenses",
    indices = [
        Index(value = ["expenseDateMillis"]),
        Index(value = ["categoryCode"]),
        Index(value = ["status"])
    ]
)
data class OwnerOperatingExpenseEntity(
    @PrimaryKey val id: String,
    val expenseDateMillis: Long,
    val categoryCode: String,
    val categoryName: String,
    val title: String,
    val description: String?,
    val amountRp: Long,
    val paymentMethod: String,
    val vendorName: String?,
    val paymentAccount: String?,
    val receiptImageBase64: String?,
    val status: String,
    val createdById: String,
    val createdByName: String,
    val approvedById: String?,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): OperatingExpense = OperatingExpense(
        id = id,
        expenseDateMillis = expenseDateMillis,
        categoryCode = categoryCode,
        categoryName = categoryName,
        title = title,
        description = description,
        amountRp = amountRp,
        paymentMethod = paymentMethod,
        vendorName = vendorName,
        paymentAccount = paymentAccount,
        receiptImageBase64 = receiptImageBase64,
        status = status,
        createdById = createdById,
        createdByName = createdByName,
        approvedById = approvedById,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "owner_financial_targets")
data class OwnerFinancialTargetEntity(
    @PrimaryKey val id: String,
    val periodLabel: String,
    val targetMonthlyRevenueRp: Long,
    val targetContributionMarginPct: Double,
    val targetOperatingProfitMarginPct: Double,
    val maxOpexRatioPct: Double,
    val updatedById: String,
    val updatedAt: Long
) {
    fun toDomain(): OwnerFinancialTarget = OwnerFinancialTarget(
        id = id,
        periodLabel = periodLabel,
        targetMonthlyRevenueRp = targetMonthlyRevenueRp,
        targetContributionMarginPct = targetContributionMarginPct,
        targetOperatingProfitMarginPct = targetOperatingProfitMarginPct,
        maxOpexRatioPct = maxOpexRatioPct,
        updatedById = updatedById,
        updatedAt = updatedAt
    )
}

@Entity(
    tableName = "financial_period_snapshots",
    indices = [
        Index(value = ["periodStartMillis"]),
        Index(value = ["periodEndMillis"])
    ]
)
data class FinancialPeriodSnapshotEntity(
    @PrimaryKey val id: String,
    val periodLabel: String,
    val periodStartMillis: Long,
    val periodEndMillis: Long,
    val recognizedRevenueRp: Long,
    val directMaterialCostRp: Long,
    val approvedTechnicianWagesRp: Long,
    val contributionProfitRp: Long,
    val totalOpexRp: Long,
    val operatingProfitRp: Long,
    val otherIncomeRp: Long,
    val otherExpenseRp: Long,
    val taxExpenseRp: Long,
    val netProfitRp: Long,
    val totalOrdersCount: Int,
    val totalPairsCount: Int,
    val lockedById: String,
    val lockedByName: String,
    val lockedAtMillis: Long
) {
    fun toDomain(): FinancialPeriodSnapshot = FinancialPeriodSnapshot(
        id = id,
        periodLabel = periodLabel,
        periodStartMillis = periodStartMillis,
        periodEndMillis = periodEndMillis,
        recognizedRevenueRp = recognizedRevenueRp,
        directMaterialCostRp = directMaterialCostRp,
        approvedTechnicianWagesRp = approvedTechnicianWagesRp,
        contributionProfitRp = contributionProfitRp,
        totalOpexRp = totalOpexRp,
        operatingProfitRp = operatingProfitRp,
        otherIncomeRp = otherIncomeRp,
        otherExpenseRp = otherExpenseRp,
        taxExpenseRp = taxExpenseRp,
        netProfitRp = netProfitRp,
        totalOrdersCount = totalOrdersCount,
        totalPairsCount = totalPairsCount,
        lockedById = lockedById,
        lockedByName = lockedByName,
        lockedAtMillis = lockedAtMillis
    )
}

@Entity(
    tableName = "owner_other_financial_entries",
    indices = [
        Index(value = ["entryDateMillis"]),
        Index(value = ["entryType"])
    ]
)
data class OwnerOtherFinancialEntryEntity(
    @PrimaryKey val id: String,
    val entryDateMillis: Long,
    val entryType: String,
    val title: String,
    val notes: String?,
    val amountRp: Long,
    val createdById: String,
    val createdByName: String,
    val createdAt: Long
) {
    fun toDomain(): OtherFinancialEntry = OtherFinancialEntry(
        id = id,
        entryDateMillis = entryDateMillis,
        entryType = entryType,
        title = title,
        notes = notes,
        amountRp = amountRp,
        createdById = createdById,
        createdByName = createdByName,
        createdAt = createdAt
    )
}

@Dao
interface OwnerFinancialDao {
    // --- OPEX Categories ---
    @Query("SELECT * FROM owner_expense_categories ORDER BY sortOrder ASC")
    fun observeExpenseCategories(): Flow<List<OwnerExpenseCategoryEntity>>

    @Query("SELECT COUNT(*) FROM owner_expense_categories")
    suspend fun countExpenseCategories(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenseCategories(items: List<OwnerExpenseCategoryEntity>)

    // --- Operating Expenses (OPEX) ---
    @Query("SELECT * FROM owner_operating_expenses ORDER BY expenseDateMillis DESC, createdAt DESC")
    fun observeOperatingExpenses(): Flow<List<OwnerOperatingExpenseEntity>>

    @Query("SELECT * FROM owner_operating_expenses WHERE id = :id LIMIT 1")
    suspend fun getOperatingExpenseById(id: String): OwnerOperatingExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperatingExpense(item: OwnerOperatingExpenseEntity)

    @Query("DELETE FROM owner_operating_expenses WHERE id = :id")
    suspend fun deleteOperatingExpenseById(id: String)

    // --- Financial Targets ---
    @Query("SELECT * FROM owner_financial_targets WHERE id = 'target_default' LIMIT 1")
    fun observeDefaultFinancialTarget(): Flow<OwnerFinancialTargetEntity?>

    @Query("SELECT * FROM owner_financial_targets WHERE id = 'target_default' LIMIT 1")
    suspend fun getDefaultFinancialTargetOnce(): OwnerFinancialTargetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFinancialTarget(item: OwnerFinancialTargetEntity)

    // --- Immutable Period Snapshots ---
    @Query("SELECT * FROM financial_period_snapshots ORDER BY lockedAtMillis DESC")
    fun observeFinancialSnapshots(): Flow<List<FinancialPeriodSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFinancialSnapshot(item: FinancialPeriodSnapshotEntity)

    // --- Other Income / Non-Operational Expense / Tax ---
    @Query("SELECT * FROM owner_other_financial_entries ORDER BY entryDateMillis DESC, createdAt DESC")
    fun observeOtherFinancialEntries(): Flow<List<OwnerOtherFinancialEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOtherFinancialEntry(item: OwnerOtherFinancialEntryEntity)

    @Query("DELETE FROM owner_other_financial_entries WHERE id = :id")
    suspend fun deleteOtherFinancialEntryById(id: String)

    // --- Cloud Mirror Sync Helpers (Owner-only collections) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperatingExpenses(items: List<OwnerOperatingExpenseEntity>)

    @Query("DELETE FROM owner_operating_expenses")
    suspend fun clearOperatingExpensesCache()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFinancialSnapshots(items: List<FinancialPeriodSnapshotEntity>)

    @Query("DELETE FROM financial_period_snapshots")
    suspend fun clearFinancialSnapshotsCache()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOtherFinancialEntries(items: List<OwnerOtherFinancialEntryEntity>)

    @Query("DELETE FROM owner_other_financial_entries")
    suspend fun clearOtherFinancialEntriesCache()

    @Query("DELETE FROM owner_expense_categories WHERE code IN (:codes)")
    suspend fun deleteExpenseCategoriesByCodes(codes: List<String>)

    @Query("DELETE FROM owner_operating_expenses WHERE id IN (:ids)")
    suspend fun deleteOperatingExpensesByIds(ids: List<String>)

    @Query("DELETE FROM financial_period_snapshots WHERE id IN (:ids)")
    suspend fun deleteFinancialSnapshotsByIds(ids: List<String>)

    @Query("DELETE FROM owner_other_financial_entries WHERE id IN (:ids)")
    suspend fun deleteOtherFinancialEntriesByIds(ids: List<String>)
}
