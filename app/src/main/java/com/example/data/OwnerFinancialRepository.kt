package com.example.data

import androidx.room.withTransaction
import com.example.data.local.FinancialPeriodSnapshotEntity
import com.example.data.local.OwnerExpenseCategoryEntity
import com.example.data.local.OwnerFinancialTargetEntity
import com.example.data.local.OwnerOperatingExpenseEntity
import com.example.data.local.OwnerOtherFinancialEntryEntity
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Strictly Owner-only financial data access & mutation repository.
 * Every mutation enforces backend-level RBAC (AppRole.OWNER) before touching Room tables.
 */
class OwnerFinancialRepository(
    private val repo: ReShoesRepository
) {
    private val db = repo.db
    private val ownerDao = db.ownerFinancialDao()

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    fun enforceOwnerAccess(actor: PinAccount?) {
        Companion.enforceOwnerAccess(actor)
    }

    companion object {
        fun enforceOwnerAccess(actor: PinAccount?) {
            if (actor == null || actor.appRole != AppRole.OWNER) {
                throw SecurityException("Akses ditolak: Owner Financial Center hanya dapat diakses oleh Owner.")
            }
        }
    }

    // --- Reactive Observers ---
    fun observeExpenseCategories(): Flow<List<OwnerExpenseCategory>> =
        ownerDao.observeExpenseCategories().map { list -> list.map { it.toDomain() } }

    fun observeOperatingExpenses(): Flow<List<OperatingExpense>> =
        ownerDao.observeOperatingExpenses().map { list -> list.map { it.toDomain() } }

    fun observeDefaultTarget(): Flow<OwnerFinancialTarget?> =
        ownerDao.observeDefaultFinancialTarget().map { it?.toDomain() }

    fun observeSnapshots(): Flow<List<FinancialPeriodSnapshot>> =
        ownerDao.observeFinancialSnapshots().map { list -> list.map { it.toDomain() } }

    fun observeOtherFinancialEntries(): Flow<List<OtherFinancialEntry>> =
        ownerDao.observeOtherFinancialEntries().map { list -> list.map { it.toDomain() } }

    // --- Master Metadata Bootstrap (Categories & Default Target Policy ONLY — Zero Dummy Transactions) ---
    suspend fun ensureOwnerFinancialMasterInitialized(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            db.withTransaction {
                if (ownerDao.countExpenseCategories() == 0) {
                    val seeded = OpexCategoryCode.entries.mapIndexed { idx, cat ->
                        OwnerExpenseCategoryEntity(
                            code = cat.code,
                            name = cat.labelId,
                            description = cat.examples,
                            active = true,
                            sortOrder = idx
                        )
                    }
                    ownerDao.upsertExpenseCategories(seeded)
                }
                if (ownerDao.getDefaultFinancialTargetOnce() == null) {
                    ownerDao.upsertFinancialTarget(
                        OwnerFinancialTargetEntity(
                            id = "target_default",
                            periodLabel = "DEFAULT",
                            targetMonthlyRevenueRp = 25_000_000L,
                            targetContributionMarginPct = 55.0,
                            targetOperatingProfitMarginPct = 30.0,
                            maxOpexRatioPct = 25.0,
                            updatedById = "system",
                            updatedAt = now
                        )
                    )
                }
            }
        }
    }

    // --- OPEX CRUD (Owner Only + Full Audit Trail) ---
    suspend fun saveOperatingExpense(
        actor: PinAccount?,
        existingId: String?,
        expenseDateMillis: Long,
        categoryCode: OpexCategoryCode,
        title: String,
        description: String,
        amountRp: Long,
        paymentMethod: String,
        vendorName: String,
        paymentAccount: String,
        receiptImageBase64: String?,
        status: OpexStatus
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            require(title.isNotBlank()) { "Judul pengeluaran wajib diisi." }
            require(amountRp > 0L) { "Nominal pengeluaran harus lebih dari Rp0." }

            val now = System.currentTimeMillis()
            var savedId = ""

            db.withTransaction {
                val existing = existingId?.let { ownerDao.getOperatingExpenseById(it) }
                val id = existing?.id ?: newId("opex")
                savedId = id
                val entity = OwnerOperatingExpenseEntity(
                    id = id,
                    expenseDateMillis = expenseDateMillis,
                    categoryCode = categoryCode.code,
                    categoryName = categoryCode.labelId,
                    title = title.trim(),
                    description = description.trim().ifBlank { null },
                    amountRp = amountRp,
                    paymentMethod = paymentMethod.trim().ifBlank { "Transfer Bank" },
                    vendorName = vendorName.trim().ifBlank { null },
                    paymentAccount = paymentAccount.trim().ifBlank { null },
                    receiptImageBase64 = receiptImageBase64 ?: existing?.receiptImageBase64,
                    status = status.name,
                    createdById = existing?.createdById ?: owner.id,
                    createdByName = existing?.createdByName ?: owner.displayName,
                    approvedById = if (status == OpexStatus.APPROVED) owner.id else existing?.approvedById,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
                ownerDao.upsertOperatingExpense(entity)
                val detailMsg = if (existing == null) {
                    "OPEX baru [${categoryCode.labelId}] ${title.trim()}: ${Formatters.formatRupiah(amountRp)} (${status.labelId})"
                } else {
                    "OPEX diubah [${title.trim()}]: ${Formatters.formatRupiah(existing.amountRp)}→${Formatters.formatRupiah(amountRp)}, status ${existing.status}→${status.name}"
                }
                repo.recordAudit(
                    actor = owner,
                    action = if (existing == null) "OPEX_CREATED" else "OPEX_UPDATED",
                    entityType = "owner_operating_expenses",
                    entityId = id,
                    details = detailMsg
                )
            }
            savedId
        }
    }

    suspend fun updateOperatingExpenseStatus(
        actor: PinAccount?,
        expenseId: String,
        targetStatus: OpexStatus
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            val now = System.currentTimeMillis()
            db.withTransaction {
                val existing = ownerDao.getOperatingExpenseById(expenseId)
                    ?: throw IllegalStateException("Data pengeluaran OPEX tidak ditemukan.")
                ownerDao.upsertOperatingExpense(
                    existing.copy(
                        status = targetStatus.name,
                        approvedById = if (targetStatus == OpexStatus.APPROVED) owner.id else existing.approvedById,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = owner,
                    action = "OPEX_STATUS_${targetStatus.name}",
                    entityType = "owner_operating_expenses",
                    entityId = existing.id,
                    details = "Status OPEX ${existing.title} (${Formatters.formatRupiah(existing.amountRp)}) diubah ${existing.status}→${targetStatus.name}"
                )
            }
        }
    }

    suspend fun deleteOperatingExpense(
        actor: PinAccount?,
        expenseId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            db.withTransaction {
                val existing = ownerDao.getOperatingExpenseById(expenseId)
                    ?: throw IllegalStateException("Data pengeluaran OPEX tidak ditemukan.")
                ownerDao.deleteOperatingExpenseById(expenseId)
                repo.recordAudit(
                    actor = owner,
                    action = "OPEX_DELETED",
                    entityType = "owner_operating_expenses",
                    entityId = existing.id,
                    details = "OPEX dihapus: ${existing.title} [${existing.categoryName}] ${Formatters.formatRupiah(existing.amountRp)}"
                )
            }
        }
    }

    // --- Owner Financial Targets ---
    suspend fun saveFinancialTarget(
        actor: PinAccount?,
        targetMonthlyRevenueRp: Long,
        targetContributionMarginPct: Double,
        targetOperatingProfitMarginPct: Double,
        maxOpexRatioPct: Double
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            require(targetMonthlyRevenueRp > 0L) { "Target pendapatan bulanan harus lebih dari Rp0." }
            require(targetContributionMarginPct in 1.0..99.0) { "Target Contribution Margin harus 1% - 99%." }
            require(targetOperatingProfitMarginPct in 1.0..95.0) { "Target Operating Margin harus 1% - 95%." }
            require(maxOpexRatioPct in 1.0..90.0) { "Batas OPEX Ratio harus 1% - 90%." }

            val now = System.currentTimeMillis()
            db.withTransaction {
                ownerDao.upsertFinancialTarget(
                    OwnerFinancialTargetEntity(
                        id = "target_default",
                        periodLabel = "DEFAULT",
                        targetMonthlyRevenueRp = targetMonthlyRevenueRp,
                        targetContributionMarginPct = targetContributionMarginPct,
                        targetOperatingProfitMarginPct = targetOperatingProfitMarginPct,
                        maxOpexRatioPct = maxOpexRatioPct,
                        updatedById = owner.id,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = owner,
                    action = "FINANCIAL_TARGET_UPDATED",
                    entityType = "owner_financial_targets",
                    entityId = "target_default",
                    details = "Target Owner diperbarui: Rev ${Formatters.formatRupiah(targetMonthlyRevenueRp)}, CM ${targetContributionMarginPct}%, OPM ${targetOperatingProfitMarginPct}%, Max OPEX ${maxOpexRatioPct}%"
                )
            }
        }
    }

    // --- Other Income / Non-Operational Expense / Tax ---
    suspend fun saveOtherFinancialEntry(
        actor: PinAccount?,
        entryDateMillis: Long,
        entryType: OtherFinancialType,
        title: String,
        notes: String,
        amountRp: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            require(title.isNotBlank()) { "Judul pos non-operasional wajib diisi." }
            require(amountRp > 0L) { "Nominal harus lebih dari Rp0." }

            val now = System.currentTimeMillis()
            val id = newId("oth")
            db.withTransaction {
                ownerDao.upsertOtherFinancialEntry(
                    OwnerOtherFinancialEntryEntity(
                        id = id,
                        entryDateMillis = entryDateMillis,
                        entryType = entryType.name,
                        title = title.trim(),
                        notes = notes.trim().ifBlank { null },
                        amountRp = amountRp,
                        createdById = owner.id,
                        createdByName = owner.displayName,
                        createdAt = now
                    )
                )
                repo.recordAudit(
                    actor = owner,
                    action = "OTHER_FINANCIAL_ENTRY_CREATED",
                    entityType = "owner_other_financial_entries",
                    entityId = id,
                    details = "[${entryType.labelId}] ${title.trim()}: ${Formatters.formatRupiah(amountRp)}"
                )
            }
            id
        }
    }

    suspend fun deleteOtherFinancialEntry(
        actor: PinAccount?,
        entryId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            db.withTransaction {
                ownerDao.deleteOtherFinancialEntryById(entryId)
                repo.recordAudit(
                    actor = owner,
                    action = "OTHER_FINANCIAL_ENTRY_DELETED",
                    entityType = "owner_other_financial_entries",
                    entityId = entryId,
                    details = "Pos non-operasional $entryId dihapus oleh Owner"
                )
            }
        }
    }

    // --- Immutable Period Financial Snapshot Lock (Preserved Forever Across Operational Resets) ---
    suspend fun lockPeriodSnapshot(
        actor: PinAccount?,
        snapshot: FinancialPeriodSnapshot
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            enforceOwnerAccess(actor)
            val owner = actor!!
            val now = System.currentTimeMillis()
            val id = newId("snap")
            db.withTransaction {
                ownerDao.insertFinancialSnapshot(
                    FinancialPeriodSnapshotEntity(
                        id = id,
                        periodLabel = snapshot.periodLabel,
                        periodStartMillis = snapshot.periodStartMillis,
                        periodEndMillis = snapshot.periodEndMillis,
                        recognizedRevenueRp = snapshot.recognizedRevenueRp,
                        directMaterialCostRp = snapshot.directMaterialCostRp,
                        approvedTechnicianWagesRp = snapshot.approvedTechnicianWagesRp,
                        contributionProfitRp = snapshot.contributionProfitRp,
                        totalOpexRp = snapshot.totalOpexRp,
                        operatingProfitRp = snapshot.operatingProfitRp,
                        otherIncomeRp = snapshot.otherIncomeRp,
                        otherExpenseRp = snapshot.otherExpenseRp,
                        taxExpenseRp = snapshot.taxExpenseRp,
                        netProfitRp = snapshot.netProfitRp,
                        totalOrdersCount = snapshot.totalOrdersCount,
                        totalPairsCount = snapshot.totalPairsCount,
                        lockedById = owner.id,
                        lockedByName = owner.displayName,
                        lockedAtMillis = now
                    )
                )
                repo.recordAudit(
                    actor = owner,
                    action = "FINANCIAL_SNAPSHOT_LOCKED",
                    entityType = "financial_period_snapshots",
                    entityId = id,
                    details = "Snapshot Laba Rugi [${snapshot.periodLabel}] dikunci permanen: Rev ${Formatters.formatRupiah(snapshot.recognizedRevenueRp)}, Operating Profit ${Formatters.formatRupiah(snapshot.operatingProfitRp)}, Net Profit ${Formatters.formatRupiah(snapshot.netProfitRp)}"
                )
            }
            id
        }
    }
}
