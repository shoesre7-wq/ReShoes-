package com.example.data.localfirst

import androidx.room.withTransaction
import com.example.data.AppRole
import com.example.data.ImageStorageProvider
import com.example.data.InventoryItem
import com.example.data.InventoryMovementType
import com.example.data.MasterServiceItem
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.OtherFinancialType
import com.example.data.OwnerFinancialTarget
import com.example.data.PinAccount
import com.example.data.PrinterReceiptSettings
import com.example.data.ServiceStageConfig
import com.example.data.ServiceTemplate
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WhatsAppTemplate
import com.example.data.local.FinancialPeriodSnapshotEntity
import com.example.data.local.InventoryItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.JsonCodec
import com.example.data.local.OwnerFinancialTargetEntity
import com.example.data.local.OwnerOperatingExpenseEntity
import com.example.data.local.OwnerOtherFinancialEntryEntity
import com.example.data.local.PrinterReceiptSettingsEntity
import com.example.data.local.ReShoesDatabase
import com.example.data.local.ServiceCatalogItemEntity
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.WhatsAppMessageLogEntity
import com.example.data.local.WhatsAppTemplateEntity
import com.example.domain.OwnerFinancialAnalytics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Local-First Catalog, Inventory, Financial, Template, Technician & Settings Repository.
 *
 * All edits save immediately to Room v7 inside an atomic transaction alongside
 * idempotent outbox operations so UI reflects changes in <= 300ms and never waits for cloud.
 */
class LocalFirstCatalogAndManagementRepository(
    private val db: ReShoesDatabase
) {
    private val dao get() = db.reShoesDao()
    private val invDao get() = db.inventoryAndCatalogDao()
    private val ownerDao get() = db.ownerFinancialDao()
    private val posDao get() = db.posOperationsDao()
    private val pendingDao get() = db.pendingSyncDao()

    private suspend fun enqueueOutbox(
        ops: MutableList<String>,
        idempotencyKey: String,
        moduleName: String,
        tableName: String,
        operationType: String,
        recordLegacyId: String,
        payload: Map<String, Any?>,
        actor: PinAccount,
        expectedVersion: Long? = null,
        nowMillis: Long
    ) {
        val entity = OutboxPayloadMappers.newOutboxOperation(
            idempotencyKey = idempotencyKey,
            moduleName = moduleName,
            tableName = tableName,
            operationType = operationType,
            recordLegacyId = recordLegacyId,
            payload = payload,
            actorUid = actor.id,
            actorRole = actor.appRole.name,
            expectedVersion = expectedVersion,
            nowMillis = nowMillis
        )
        if (pendingDao.insertIfAbsent(entity) != -1L) {
            ops += entity.id
        }
    }

    // --- 1. Master Service Catalog (Price List) — NEVER mutates historical orders/shoes ---

    suspend fun saveCatalogItem(
        item: MasterServiceItem,
        actor: PinAccount,
        expectedVersion: Long? = null
    ): LocalSaveResult<ServiceCatalogItemEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mengubah daftar harga layanan.")
        }
        require(item.catalogCode.isNotBlank() && item.displayName.isNotBlank()) {
            "Kode dan nama layanan wajib diisi."
        }
        require(item.defaultPosPriceRp >= 0L && item.defaultDirectMaterialCostRp >= 0L) {
            "Harga layanan dan biaya material tidak boleh negatif."
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = ServiceCatalogItemEntity(
            catalogCode = item.catalogCode.trim(),
            displayName = item.displayName.trim(),
            groupName = item.groupName.trim().ifBlank { "Layanan Umum" },
            financialCategory = item.financialCategory.name,
            workshopServiceCode = item.workshopServiceCode.name,
            defaultPosPriceRp = item.defaultPosPriceRp,
            defaultDirectMaterialCostRp = item.defaultDirectMaterialCostRp,
            linkedInventoryItemId = item.linkedInventoryItemId?.trim()?.ifBlank { null },
            inventoryUsageQty = item.inventoryUsageQty.coerceAtLeast(0),
            isAddon = item.isAddon,
            active = item.active,
            sortOrder = item.sortOrder,
            updatedAt = now
        )
        db.withTransaction {
            invDao.upsertCatalogItems(listOf(entity))
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "cat_save_${entity.catalogCode}_$now",
                moduleName = "PRICE_LIST",
                tableName = OutboxTables.SERVICE_CATALOG_ITEMS,
                operationType = if (expectedVersion != null) "UPDATE" else "UPSERT",
                recordLegacyId = entity.catalogCode,
                payload = OutboxPayloadMappers.catalogItemPayload(entity),
                actor = actor,
                expectedVersion = expectedVersion,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun deleteCatalogItem(
        catalogCode: String,
        actor: PinAccount
    ): LocalSaveResult<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat menghapus item daftar harga.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        db.withTransaction {
            invDao.deleteCatalogItemsByIds(listOf(catalogCode))
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "cat_del_${catalogCode}_$now",
                moduleName = "PRICE_LIST",
                tableName = OutboxTables.SERVICE_CATALOG_ITEMS,
                operationType = "DELETE",
                recordLegacyId = catalogCode,
                payload = mapOf("catalog_code" to catalogCode),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(catalogCode, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    // --- 2. Inventory & Stock Movements ---

    suspend fun saveInventoryItem(
        item: InventoryItem,
        actor: PinAccount,
        expectedVersion: Long? = null
    ): LocalSaveResult<InventoryItemEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mengubah data inventaris.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val itemId = item.id.ifBlank { "inv_${UUID.randomUUID().toString().replace("-", "").take(14)}" }
        val entity = InventoryItemEntity(
            id = itemId,
            skuCode = item.skuCode.trim().ifBlank { itemId.uppercase() },
            name = item.name.trim(),
            category = item.category.trim().ifBlank { "Umum" },
            unit = item.unit.trim().ifBlank { "pcs" },
            currentStock = item.currentStock.coerceAtLeast(0L),
            reorderLevel = item.reorderLevel.coerceAtLeast(0L),
            reorderTargetQty = item.reorderTargetQty.coerceAtLeast(0L),
            unitCostRp = item.unitCostRp.coerceAtLeast(0L),
            supplierName = item.supplierName?.trim()?.ifBlank { null },
            notes = item.notes?.trim()?.ifBlank { null },
            active = item.active,
            updatedAt = now
        )
        db.withTransaction {
            invDao.upsertInventoryItems(listOf(entity))
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "inv_save_${entity.id}_$now",
                moduleName = "INVENTORY",
                tableName = OutboxTables.INVENTORY_ITEMS,
                operationType = if (expectedVersion != null) "UPDATE" else "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.inventoryItemPayload(entity),
                actor = actor,
                expectedVersion = expectedVersion,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun recordStockMovement(
        item: InventoryItem,
        movementType: InventoryMovementType,
        quantity: Long,
        unitCostRp: Long,
        notes: String?,
        actor: PinAccount,
        requestKey: String = UUID.randomUUID().toString()
    ): LocalSaveResult<InventoryItemEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mencatat mutasi stok.")
        }
        require(quantity > 0L) { "Jumlah mutasi stok harus lebih dari 0." }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        lateinit var updatedItem: InventoryItemEntity

        db.withTransaction {
            val currentItems = invDao.observeInventoryItems().first()
            val existing = currentItems.firstOrNull { it.id == item.id }
                ?: InventoryItemEntity(
                    id = item.id,
                    skuCode = item.skuCode,
                    name = item.name,
                    category = item.category,
                    unit = item.unit,
                    currentStock = item.currentStock,
                    reorderLevel = item.reorderLevel,
                    reorderTargetQty = item.reorderTargetQty,
                    unitCostRp = item.unitCostRp,
                    supplierName = item.supplierName,
                    notes = item.notes,
                    active = item.active,
                    updatedAt = now
                )
            val delta = when (movementType) {
                InventoryMovementType.STOCK_IN,
                InventoryMovementType.REORDER_RECEIVED -> quantity
                InventoryMovementType.STOCK_OUT_MANUAL,
                InventoryMovementType.STOCK_OUT_ORDER -> -quantity
                InventoryMovementType.ADJUSTMENT -> quantity - existing.currentStock
            }
            val afterStock = (existing.currentStock + delta).coerceAtLeast(0L)
            updatedItem = existing.copy(
                currentStock = afterStock,
                unitCostRp = if (unitCostRp > 0L) unitCostRp else existing.unitCostRp,
                updatedAt = now
            )
            invDao.upsertInventoryItems(listOf(updatedItem))

            val mvId = "invmv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val mvEntity = InventoryMovementEntity(
                id = mvId,
                itemId = updatedItem.id,
                itemName = updatedItem.name,
                movementType = movementType.name,
                quantityDelta = delta,
                stockBefore = existing.currentStock,
                stockAfter = afterStock,
                unitCostRp = updatedItem.unitCostRp,
                referenceOrderId = null,
                referenceOrderNumber = null,
                referenceShoeCode = null,
                notes = notes?.trim()?.ifBlank { null },
                actorUid = actor.id,
                actorName = actor.displayName,
                createdAt = now
            )
            invDao.upsertInventoryMovements(listOf(mvEntity))

            enqueueOutbox(
                ops = ops,
                idempotencyKey = "inv_stock_${updatedItem.id}_$requestKey",
                moduleName = "INVENTORY",
                tableName = OutboxTables.INVENTORY_ITEMS,
                operationType = "UPSERT",
                recordLegacyId = updatedItem.id,
                payload = OutboxPayloadMappers.inventoryItemPayload(updatedItem),
                actor = actor,
                nowMillis = now
            )
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "inv_mv_${mvEntity.id}_$requestKey",
                moduleName = "INVENTORY",
                tableName = OutboxTables.INVENTORY_MOVEMENTS,
                operationType = "UPSERT",
                recordLegacyId = mvEntity.id,
                payload = OutboxPayloadMappers.inventoryMovementPayload(mvEntity, "inv_mv_$requestKey"),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(updatedItem, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun deleteInventoryItem(
        itemId: String,
        actor: PinAccount
    ): LocalSaveResult<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat menghapus item inventaris.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        db.withTransaction {
            invDao.deleteInventoryItemsByIds(listOf(itemId))
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "inv_del_${itemId}_$now",
                moduleName = "INVENTORY",
                tableName = OutboxTables.INVENTORY_ITEMS,
                operationType = "DELETE",
                recordLegacyId = itemId,
                payload = mapOf("legacy_id" to itemId),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(itemId, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    // --- 3. Owner Financials (OPEX, Targets, Other Entries, Period Snapshots) ---

    suspend fun saveOperatingExpense(
        expenseId: String?,
        expenseDateMillis: Long,
        category: OpexCategoryCode,
        title: String,
        description: String?,
        amountRp: Long,
        paymentMethod: String,
        vendorName: String?,
        paymentAccount: String?,
        receiptImageBase64: String?,
        status: OpexStatus,
        actor: PinAccount
    ): LocalSaveResult<OwnerOperatingExpenseEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengelola biaya operasional.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val id = expenseId?.takeIf { it.isNotBlank() } ?: "opex_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        lateinit var entity: OwnerOperatingExpenseEntity

        db.withTransaction {
            val existing = ownerDao.getOperatingExpenseById(id)
            entity = OwnerOperatingExpenseEntity(
                id = id,
                expenseDateMillis = expenseDateMillis,
                categoryCode = category.name,
                categoryName = category.labelId,
                title = title.trim(),
                description = description?.trim()?.ifBlank { null },
                amountRp = amountRp.coerceAtLeast(0L),
                paymentMethod = paymentMethod.trim().ifBlank { "CASH" },
                vendorName = vendorName?.trim()?.ifBlank { null },
                paymentAccount = paymentAccount?.trim()?.ifBlank { null },
                receiptImageBase64 = receiptImageBase64,
                status = status.name,
                createdById = existing?.createdById ?: actor.id,
                createdByName = existing?.createdByName ?: actor.displayName,
                approvedById = if (status == OpexStatus.PAID) actor.id else existing?.approvedById,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
            ownerDao.upsertOperatingExpense(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "opex_save_${entity.id}_$now",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_OPERATING_EXPENSES,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.operatingExpensePayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun updateOperatingExpenseStatus(
        expenseId: String,
        newStatus: OpexStatus,
        actor: PinAccount
    ): LocalSaveResult<OwnerOperatingExpenseEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengubah status biaya operasional.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        lateinit var updated: OwnerOperatingExpenseEntity
        db.withTransaction {
            val existing = ownerDao.getOperatingExpenseById(expenseId)
                ?: throw IllegalStateException("Biaya operasional tidak ditemukan.")
            updated = existing.copy(
                status = newStatus.name,
                approvedById = if (newStatus == OpexStatus.PAID) actor.id else existing.approvedById,
                updatedAt = now
            )
            ownerDao.upsertOperatingExpense(updated)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "opex_st_${updated.id}_${newStatus.name}_$now",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_OPERATING_EXPENSES,
                operationType = "UPSERT",
                recordLegacyId = updated.id,
                payload = OutboxPayloadMappers.operatingExpensePayload(updated),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(updated, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun deleteOperatingExpense(
        expenseId: String,
        actor: PinAccount
    ): LocalSaveResult<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat menghapus biaya operasional.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        db.withTransaction {
            ownerDao.deleteOperatingExpenseById(expenseId)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "opex_del_${expenseId}_$now",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_OPERATING_EXPENSES,
                operationType = "DELETE",
                recordLegacyId = expenseId,
                payload = mapOf("legacy_id" to expenseId),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(expenseId, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun saveFinancialTarget(
        target: OwnerFinancialTarget,
        actor: PinAccount
    ): LocalSaveResult<OwnerFinancialTargetEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengubah target finansial.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = OwnerFinancialTargetEntity(
            id = target.id.ifBlank { "target_default" },
            periodLabel = target.periodLabel,
            targetMonthlyRevenueRp = target.targetMonthlyRevenueRp,
            targetContributionMarginPct = target.targetContributionMarginPct,
            targetOperatingProfitMarginPct = target.targetOperatingProfitMarginPct,
            maxOpexRatioPct = target.maxOpexRatioPct,
            updatedById = actor.id,
            updatedAt = now
        )
        db.withTransaction {
            ownerDao.upsertFinancialTarget(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "fin_target_${entity.id}_$now",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_FINANCIAL_TARGETS,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.financialTargetPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun saveOtherFinancialEntry(
        entryDateMillis: Long,
        entryType: OtherFinancialType,
        title: String,
        notes: String?,
        amountRp: Long,
        actor: PinAccount
    ): LocalSaveResult<OwnerOtherFinancialEntryEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mencatat entri finansial lainnya.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = OwnerOtherFinancialEntryEntity(
            id = "fin_${UUID.randomUUID().toString().replace("-", "").take(14)}",
            entryDateMillis = entryDateMillis,
            entryType = entryType.name,
            title = title.trim(),
            notes = notes?.trim()?.ifBlank { null },
            amountRp = amountRp.coerceAtLeast(0L),
            createdById = actor.id,
            createdByName = actor.displayName,
            createdAt = now
        )
        db.withTransaction {
            ownerDao.upsertOtherFinancialEntry(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "fin_other_${entity.id}",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_OTHER_FINANCIAL_ENTRIES,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.otherFinancialEntryPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun deleteOtherFinancialEntry(
        entryId: String,
        actor: PinAccount
    ): LocalSaveResult<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat menghapus entri finansial lainnya.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        db.withTransaction {
            ownerDao.deleteOtherFinancialEntryById(entryId)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "fin_other_del_${entryId}_$now",
                moduleName = "FINANCE",
                tableName = OutboxTables.OWNER_OTHER_FINANCIAL_ENTRIES,
                operationType = "DELETE",
                recordLegacyId = entryId,
                payload = mapOf("legacy_id" to entryId),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entryId, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun lockPeriodSnapshot(
        analytics: OwnerFinancialAnalytics,
        actor: PinAccount
    ): LocalSaveResult<FinancialPeriodSnapshotEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengunci snapshot periode finansial.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = FinancialPeriodSnapshotEntity(
            id = "snap_${UUID.randomUUID().toString().replace("-", "").take(14)}",
            periodLabel = analytics.periodLabel,
            periodStartMillis = analytics.startMillis,
            periodEndMillis = analytics.endMillis,
            recognizedRevenueRp = analytics.recognizedRevenueRp,
            directMaterialCostRp = analytics.directMaterialCostRp,
            approvedTechnicianWagesRp = analytics.approvedTechnicianWagesRp,
            contributionProfitRp = analytics.contributionProfitRp,
            totalOpexRp = analytics.totalOpexRp,
            operatingProfitRp = analytics.operatingProfitRp,
            otherIncomeRp = analytics.otherIncomeRp,
            otherExpenseRp = analytics.otherExpenseRp,
            taxExpenseRp = analytics.taxExpenseRp,
            netProfitRp = analytics.netProfitRp,
            totalOrdersCount = analytics.totalOrdersCount,
            totalPairsCount = analytics.totalPairsCount,
            lockedById = actor.id,
            lockedByName = actor.displayName,
            lockedAtMillis = now
        )
        db.withTransaction {
            ownerDao.insertFinancialSnapshot(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "fin_snap_${entity.id}",
                moduleName = "FINANCE",
                tableName = OutboxTables.FINANCIAL_PERIOD_SNAPSHOTS,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.financialSnapshotPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    // --- 4. Service Templates, Technicians, Settings, Printer, WhatsApp ---

    suspend fun saveServiceTemplateVersion(
        existing: ServiceTemplate?,
        code: String,
        name: String,
        description: String?,
        stages: List<ServiceStageConfig>,
        actor: PinAccount
    ): LocalSaveResult<ServiceTemplateEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengelola template layanan.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = ServiceTemplateEntity(
            id = existing?.id ?: "tpl_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            code = code.trim().uppercase(),
            name = name.trim(),
            description = description?.trim()?.ifBlank { null },
            version = (existing?.version ?: 0L) + 1L,
            active = true,
            stagesJson = JsonCodec.encodeStages(stages),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        db.withTransaction {
            dao.upsertServiceTemplate(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "tpl_${entity.id}_v${entity.version}_$now",
                moduleName = "TEMPLATES",
                tableName = OutboxTables.SERVICE_TEMPLATES,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.serviceTemplatePayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun saveTechnician(
        existingId: String?,
        name: String,
        phone: String?,
        roleTitle: String,
        skills: List<String>,
        active: Boolean,
        maxActiveTasks: Long,
        actor: PinAccount
    ): LocalSaveResult<TechnicianEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang dapat mengelola data teknisi.")
        }
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val id = existingId?.takeIf { it.isNotBlank() } ?: "tech_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        lateinit var entity: TechnicianEntity
        db.withTransaction {
            val prev = dao.getTechnicianById(id)
            entity = TechnicianEntity(
                id = id,
                linkedAccountId = prev?.linkedAccountId,
                name = name.trim(),
                phone = phone?.trim()?.ifBlank { null },
                roleTitle = roleTitle.trim().ifBlank { "Teknisi" },
                skillsJson = JsonCodec.encodeStringList(skills),
                active = active,
                maxActiveTasks = maxActiveTasks.coerceIn(1L, 20L),
                createdAt = prev?.createdAt ?: now,
                updatedAt = now
            )
            dao.upsertTechnician(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "tech_${entity.id}_$now",
                moduleName = "TECHNICIANS",
                tableName = OutboxTables.TECHNICIANS,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.technicianPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun updateSystemSettings(
        shopName: String,
        maxActiveTasks: Long,
        biMonthlyCycleMonths: Long,
        actor: PinAccount
    ): LocalSaveResult<SystemSettingsEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        lateinit var updated: SystemSettingsEntity
        db.withTransaction {
            val prev = dao.getSettingsOnce()
            updated = (prev ?: SystemSettingsEntity(
                id = "settings_default",
                shopName = shopName.trim(),
                maxActiveTasksPerTech = maxActiveTasks,
                orderSequence = 0L,
                biMonthlyCycleMonths = biMonthlyCycleMonths,
                lastArchivePeriod = null,
                nextArchiveSchedule = null,
                createdAt = now,
                updatedAt = now
            )).copy(
                shopName = shopName.trim(),
                maxActiveTasksPerTech = maxActiveTasks.coerceIn(1L, 20L),
                biMonthlyCycleMonths = biMonthlyCycleMonths.coerceIn(1L, 12L),
                updatedAt = now
            )
            dao.upsertSettings(updated)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "sys_settings_$now",
                moduleName = "SETTINGS",
                tableName = OutboxTables.APPLICATION_SETTINGS,
                operationType = "UPSERT",
                recordLegacyId = updated.id,
                payload = OutboxPayloadMappers.systemSettingsPayload(updated),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(updated, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun updateDriveStorageSettings(
        provider: ImageStorageProvider,
        driveWebAppUrl: String?,
        driveRootFolderId: String?,
        actor: PinAccount
    ): LocalSaveResult<SystemSettingsEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        lateinit var updated: SystemSettingsEntity
        db.withTransaction {
            val prev = dao.getSettingsOnce()
            updated = (prev ?: SystemSettingsEntity(
                id = "settings_default",
                shopName = "ReShoes Shoecare",
                maxActiveTasksPerTech = 3L,
                orderSequence = 0L,
                biMonthlyCycleMonths = 2L,
                lastArchivePeriod = null,
                nextArchiveSchedule = null,
                createdAt = now,
                updatedAt = now
            )).copy(
                imageStorageProvider = provider.name,
                driveWebAppUrl = driveWebAppUrl?.trim()?.ifBlank { null },
                driveRootFolderId = driveRootFolderId?.trim()?.ifBlank { null },
                updatedAt = now
            )
            dao.upsertSettings(updated)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "drive_settings_$now",
                moduleName = "SETTINGS",
                tableName = OutboxTables.APPLICATION_SETTINGS,
                operationType = "UPSERT",
                recordLegacyId = updated.id,
                payload = OutboxPayloadMappers.systemSettingsPayload(updated),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(updated, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun savePrinterReceiptSettings(
        settings: PrinterReceiptSettings,
        actor: PinAccount
    ): LocalSaveResult<PrinterReceiptSettingsEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = PrinterReceiptSettingsEntity(
            id = "default_printer_receipt",
            connectionType = settings.connectionType,
            bluetoothDeviceName = settings.bluetoothDeviceName,
            bluetoothDeviceAddress = settings.bluetoothDeviceAddress,
            paperWidthMm = settings.paperWidthMm,
            fontSize = settings.fontSize,
            marginMm = settings.marginMm,
            lineSpacingPx = settings.lineSpacingPx,
            copies = settings.copies,
            businessName = settings.businessName,
            tagline = settings.tagline,
            addressContact = settings.addressContact,
            receiptTitle = settings.receiptTitle,
            policyNotes = settings.policyNotes,
            closingMessage = settings.closingMessage,
            showLogo = settings.showLogo,
            showCustomerPhone = settings.showCustomerPhone,
            showCashierName = settings.showCashierName,
            showDeadlineEstimate = settings.showDeadlineEstimate,
            updatedById = actor.id,
            updatedAt = now
        )
        db.withTransaction {
            posDao.upsertPrinterReceiptSettings(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "printer_settings_$now",
                moduleName = "SETTINGS",
                tableName = OutboxTables.PRINTER_RECEIPT_SETTINGS,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.printerSettingsPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun saveWhatsAppTemplate(
        template: WhatsAppTemplate,
        actor: PinAccount
    ): LocalSaveResult<WhatsAppTemplateEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = WhatsAppTemplateEntity(
            templateKey = template.templateKey,
            title = template.title,
            body = template.body,
            active = template.active,
            requireAdminApproval = template.requireAdminApproval,
            updatedById = actor.id,
            updatedAt = now
        )
        db.withTransaction {
            posDao.upsertWhatsAppTemplate(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "wa_tpl_${entity.templateKey}_$now",
                moduleName = "WHATSAPP",
                tableName = OutboxTables.WHATSAPP_TEMPLATES,
                operationType = "UPSERT",
                recordLegacyId = entity.templateKey,
                payload = OutboxPayloadMappers.whatsAppTemplatePayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }

    suspend fun recordWhatsAppLog(
        eventKey: String,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        stageCode: String?,
        templateKey: String,
        recipientPhone: String,
        messageBody: String,
        attachmentPath: String?,
        status: WhatsAppDeliveryStatus,
        isResend: Boolean,
        errorMessage: String?,
        actor: PinAccount
    ): LocalSaveResult<WhatsAppMessageLogEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val ops = mutableListOf<String>()
        val entity = WhatsAppMessageLogEntity(
            id = "walog_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            eventKey = eventKey,
            orderId = orderId,
            orderNumber = orderNumber,
            shoeId = shoeId,
            stageCode = stageCode,
            templateKey = templateKey,
            recipientPhone = recipientPhone,
            messageBody = messageBody,
            attachmentPath = attachmentPath,
            status = status.name,
            isResend = isResend,
            errorMessage = errorMessage,
            sentById = actor.id,
            sentByName = actor.displayName,
            createdAt = now
        )
        db.withTransaction {
            posDao.insertWhatsAppMessageLog(entity)
            enqueueOutbox(
                ops = ops,
                idempotencyKey = "walog_${entity.id}",
                moduleName = "WHATSAPP",
                tableName = OutboxTables.WHATSAPP_MESSAGE_LOGS,
                operationType = "UPSERT",
                recordLegacyId = entity.id,
                payload = OutboxPayloadMappers.whatsAppLogPayload(entity),
                actor = actor,
                nowMillis = now
            )
        }
        LocalSaveResult(entity, (System.currentTimeMillis() - startedAt).coerceAtLeast(1L), ops)
    }
}
