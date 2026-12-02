package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ReShoesDao {
    // --- PIN Accounts ---
    @Query("SELECT * FROM pin_accounts ORDER BY sortOrder ASC")
    fun observePinAccounts(): Flow<List<PinAccountEntity>>

    @Query("SELECT * FROM pin_accounts ORDER BY sortOrder ASC")
    suspend fun getAllPinAccountsOnce(): List<PinAccountEntity>

    @Query("SELECT * FROM pin_accounts WHERE id = :accountId LIMIT 1")
    suspend fun getPinAccountById(accountId: String): PinAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinAccounts(accounts: List<PinAccountEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinAccount(account: PinAccountEntity)

    // --- System Settings ---
    @Query("SELECT * FROM system_settings WHERE id = 'settings_default' LIMIT 1")
    fun observeSettings(): Flow<SystemSettingsEntity?>

    @Query("SELECT * FROM system_settings WHERE id = 'settings_default' LIMIT 1")
    suspend fun getSettingsOnce(): SystemSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: SystemSettingsEntity)

    // --- Technicians ---
    @Query("SELECT * FROM technicians ORDER BY id ASC")
    fun observeTechnicians(): Flow<List<TechnicianEntity>>

    @Query("SELECT * FROM technicians WHERE id = :id LIMIT 1")
    suspend fun getTechnicianById(id: String): TechnicianEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTechnicians(items: List<TechnicianEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTechnician(item: TechnicianEntity)

    // --- Service Templates ---
    @Query("SELECT * FROM service_templates ORDER BY code ASC")
    fun observeServiceTemplates(): Flow<List<ServiceTemplateEntity>>

    @Query("SELECT COUNT(*) FROM service_templates")
    suspend fun countServiceTemplates(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServiceTemplates(items: List<ServiceTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServiceTemplate(item: ServiceTemplateEntity)

    // --- Orders ---
    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    fun observeOrders(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE id = :id LIMIT 1")
    suspend fun getOrderById(id: String): OrderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrder(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrders(orders: List<OrderEntity>)

    // --- Shoes ---
    @Query("SELECT * FROM shoes ORDER BY createdAt DESC")
    fun observeShoes(): Flow<List<ShoeEntity>>

    @Query("SELECT * FROM shoes WHERE id = :id LIMIT 1")
    suspend fun getShoeById(id: String): ShoeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoes(shoes: List<ShoeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoe(shoe: ShoeEntity)

    // --- Work Assignments ---
    @Query("SELECT * FROM work_assignments ORDER BY deadlineMillis ASC, stageOrder ASC")
    fun observeAssignments(): Flow<List<WorkAssignmentEntity>>

    @Query("SELECT * FROM work_assignments WHERE id = :id LIMIT 1")
    suspend fun getAssignmentById(id: String): WorkAssignmentEntity?

    @Query("SELECT * FROM work_assignments WHERE shoeId = :shoeId ORDER BY stageOrder ASC")
    suspend fun getAssignmentsForShoe(shoeId: String): List<WorkAssignmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignments(items: List<WorkAssignmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignment(item: WorkAssignmentEntity)

    // --- Work Photos ---
    @Query("SELECT * FROM work_photos ORDER BY createdAt DESC")
    fun observeWorkPhotos(): Flow<List<WorkPhotoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkPhoto(photo: WorkPhotoEntity)

    // --- QC Inspections (append-only) ---
    @Query("SELECT * FROM qc_inspections ORDER BY createdAt DESC")
    fun observeQcInspections(): Flow<List<QcInspectionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertQcInspection(item: QcInspectionEntity)

    // --- Technician Earnings ---
    @Query("SELECT * FROM technician_earnings ORDER BY earnedAtMillis DESC")
    fun observeEarnings(): Flow<List<TechnicianEarningEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEarning(item: TechnicianEarningEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEarnings(items: List<TechnicianEarningEntity>)

    // --- Payrolls ---
    @Query("SELECT * FROM payrolls ORDER BY periodMonth DESC, technicianName ASC")
    fun observePayrolls(): Flow<List<PayrollEntity>>

    @Query("SELECT * FROM payrolls WHERE id = :id LIMIT 1")
    suspend fun getPayrollById(id: String): PayrollEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayroll(item: PayrollEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayrolls(items: List<PayrollEntity>)

    // --- Payroll Payments (append-only) ---
    @Query("SELECT * FROM payroll_payments ORDER BY createdAt DESC")
    fun observePayrollPayments(): Flow<List<PayrollPaymentEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayrollPayment(item: PayrollPaymentEntity)

    // --- Financial Adjustments (append-only) ---
    @Query("SELECT * FROM financial_adjustments ORDER BY createdAt DESC")
    fun observeFinancialAdjustments(): Flow<List<FinancialAdjustmentEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFinancialAdjustment(item: FinancialAdjustmentEntity)

    // --- Archive Batches ---
    @Query("SELECT * FROM archive_batches ORDER BY createdAt DESC")
    fun observeArchiveBatches(): Flow<List<ArchiveBatchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArchiveBatch(item: ArchiveBatchEntity)

    // --- Audit Logs (append-only) ---
    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(item: AuditLogEntity)

    // --- Cloud Mirror Sync Upserts (idempotent REPLACE for real-time Firestore listeners) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkPhotos(items: List<WorkPhotoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQcInspections(items: List<QcInspectionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayrollPayments(items: List<PayrollPaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFinancialAdjustments(items: List<FinancialAdjustmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArchiveBatches(items: List<ArchiveBatchEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLogs(items: List<AuditLogEntity>)

    @Query("DELETE FROM technician_earnings")
    suspend fun clearEarningsCache()

    @Query("DELETE FROM payrolls")
    suspend fun clearPayrollsCache()

    @Query("DELETE FROM payroll_payments")
    suspend fun clearPayrollPaymentsCache()

    @Query("DELETE FROM financial_adjustments")
    suspend fun clearFinancialAdjustmentsCache()

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogsCache()

    @Query("DELETE FROM archive_batches")
    suspend fun clearArchiveBatchesCache()

    @Query("SELECT * FROM work_photos WHERE id = :id LIMIT 1")
    suspend fun getWorkPhotoById(id: String): WorkPhotoEntity?

    @Query(
        "UPDATE work_photos SET storageProvider = :storageProvider, driveFileId = :driveFileId, " +
            "driveThumbFileId = :driveThumbFileId, driveFolderId = :driveFolderId, " +
            "driveFileName = :driveFileName, driveCategory = :driveCategory, " +
            "storagePath = :storagePath, downloadUrl = :downloadUrl, " +
            "thumbnailPath = :thumbnailPath, thumbnailUrl = :thumbnailUrl, " +
            "uploadStatus = :uploadStatus, uploadError = :uploadError, retryCount = :retryCount WHERE id = :id"
    )
    suspend fun updateWorkPhotoUploadState(
        id: String,
        storageProvider: String?,
        driveFileId: String?,
        driveThumbFileId: String?,
        driveFolderId: String?,
        driveFileName: String?,
        driveCategory: String?,
        storagePath: String?,
        downloadUrl: String?,
        thumbnailPath: String?,
        thumbnailUrl: String?,
        uploadStatus: String,
        uploadError: String?,
        retryCount: Int
    )

    @Query("DELETE FROM technicians WHERE id IN (:ids)")
    suspend fun deleteTechniciansByIds(ids: List<String>)

    @Query("DELETE FROM service_templates WHERE id IN (:ids)")
    suspend fun deleteServiceTemplatesByIds(ids: List<String>)

    @Query("DELETE FROM orders WHERE id IN (:ids)")
    suspend fun deleteOrdersByIds(ids: List<String>)

    @Query("DELETE FROM shoes WHERE id IN (:ids)")
    suspend fun deleteShoesByIds(ids: List<String>)

    @Query("DELETE FROM work_assignments WHERE id IN (:ids)")
    suspend fun deleteAssignmentsByIds(ids: List<String>)

    @Query("DELETE FROM work_photos WHERE id IN (:ids)")
    suspend fun deleteWorkPhotosByIds(ids: List<String>)

    @Query("DELETE FROM qc_inspections WHERE id IN (:ids)")
    suspend fun deleteQcInspectionsByIds(ids: List<String>)

    @Query("DELETE FROM technician_earnings WHERE id IN (:ids)")
    suspend fun deleteEarningsByIds(ids: List<String>)

    @Query("DELETE FROM payrolls WHERE id IN (:ids)")
    suspend fun deletePayrollsByIds(ids: List<String>)

    @Query("DELETE FROM payroll_payments WHERE id IN (:ids)")
    suspend fun deletePayrollPaymentsByIds(ids: List<String>)

    @Query("DELETE FROM financial_adjustments WHERE id IN (:ids)")
    suspend fun deleteFinancialAdjustmentsByIds(ids: List<String>)

    @Query("DELETE FROM archive_batches WHERE id IN (:ids)")
    suspend fun deleteArchiveBatchesByIds(ids: List<String>)

    @Query("DELETE FROM audit_logs WHERE id IN (:ids)")
    suspend fun deleteAuditLogsByIds(ids: List<String>)
}

@Database(
    entities = [
        PinAccountEntity::class,
        TechnicianEntity::class,
        ServiceTemplateEntity::class,
        OrderEntity::class,
        ShoeEntity::class,
        WorkAssignmentEntity::class,
        WorkPhotoEntity::class,
        QcInspectionEntity::class,
        TechnicianEarningEntity::class,
        PayrollEntity::class,
        PayrollPaymentEntity::class,
        FinancialAdjustmentEntity::class,
        ArchiveBatchEntity::class,
        AuditLogEntity::class,
        SystemSettingsEntity::class,
        OwnerExpenseCategoryEntity::class,
        OwnerOperatingExpenseEntity::class,
        OwnerFinancialTargetEntity::class,
        FinancialPeriodSnapshotEntity::class,
        OwnerOtherFinancialEntryEntity::class,
        OrderPhotoEntity::class,
        PrinterReceiptSettingsEntity::class,
        WhatsAppTemplateEntity::class,
        WhatsAppMessageLogEntity::class,
        StageProgressHistoryEntity::class,
        ServiceCatalogItemEntity::class,
        InventoryItemEntity::class,
        InventoryMovementEntity::class,
        PendingSyncOperationEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class ReShoesDatabase : RoomDatabase() {
    abstract fun dao(): ReShoesDao
    abstract fun ownerFinancialDao(): OwnerFinancialDao
    abstract fun posOperationsDao(): PosOperationsDao
    abstract fun inventoryAndCatalogDao(): InventoryAndCatalogDao
    abstract fun pendingSyncDao(): PendingSyncDao

    companion object {
        @Volatile
        private var INSTANCE: ReShoesDatabase? = null

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // 1. Additive POS & revenue recognition columns on orders (zero destructive changes)
                db.execSQL("ALTER TABLE orders ADD COLUMN posSubtotalRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN expressFeeRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN deliveryFeeRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN discountRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN totalBillRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN downPaymentRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN amountPaidRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE orders ADD COLUMN paymentStatus TEXT NOT NULL DEFAULT 'UNPAID'")
                db.execSQL("ALTER TABLE orders ADD COLUMN paymentMethod TEXT")
                db.execSQL("ALTER TABLE orders ADD COLUMN orderSource TEXT NOT NULL DEFAULT 'POS_COUNTER'")
                db.execSQL("ALTER TABLE orders ADD COLUMN recognizedAtMillis INTEGER")

                // 2. Additive POS & direct material cost columns on shoes
                db.execSQL("ALTER TABLE shoes ADD COLUMN serviceCatalogCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE shoes ADD COLUMN financialCategory TEXT NOT NULL DEFAULT 'DEEP_CLEANING'")
                db.execSQL("ALTER TABLE shoes ADD COLUMN posPriceRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shoes ADD COLUMN directMaterialCostRp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shoes ADD COLUMN recognizedRevenueAtMillis INTEGER")

                // 3. New Owner Financial Intelligence tables
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS owner_expense_categories (
                        code TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        active INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS owner_operating_expenses (
                        id TEXT NOT NULL PRIMARY KEY,
                        expenseDateMillis INTEGER NOT NULL,
                        categoryCode TEXT NOT NULL,
                        categoryName TEXT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT,
                        amountRp INTEGER NOT NULL,
                        paymentMethod TEXT NOT NULL,
                        vendorName TEXT,
                        paymentAccount TEXT,
                        receiptImageBase64 TEXT,
                        status TEXT NOT NULL,
                        createdById TEXT NOT NULL,
                        createdByName TEXT NOT NULL,
                        approvedById TEXT,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_owner_operating_expenses_expenseDateMillis ON owner_operating_expenses(expenseDateMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_owner_operating_expenses_categoryCode ON owner_operating_expenses(categoryCode)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_owner_operating_expenses_status ON owner_operating_expenses(status)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS owner_financial_targets (
                        id TEXT NOT NULL PRIMARY KEY,
                        periodLabel TEXT NOT NULL,
                        targetMonthlyRevenueRp INTEGER NOT NULL,
                        targetContributionMarginPct REAL NOT NULL,
                        targetOperatingProfitMarginPct REAL NOT NULL,
                        maxOpexRatioPct REAL NOT NULL,
                        updatedById TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS financial_period_snapshots (
                        id TEXT NOT NULL PRIMARY KEY,
                        periodLabel TEXT NOT NULL,
                        periodStartMillis INTEGER NOT NULL,
                        periodEndMillis INTEGER NOT NULL,
                        recognizedRevenueRp INTEGER NOT NULL,
                        directMaterialCostRp INTEGER NOT NULL,
                        approvedTechnicianWagesRp INTEGER NOT NULL,
                        contributionProfitRp INTEGER NOT NULL,
                        totalOpexRp INTEGER NOT NULL,
                        operatingProfitRp INTEGER NOT NULL,
                        otherIncomeRp INTEGER NOT NULL,
                        otherExpenseRp INTEGER NOT NULL,
                        taxExpenseRp INTEGER NOT NULL,
                        netProfitRp INTEGER NOT NULL,
                        totalOrdersCount INTEGER NOT NULL,
                        totalPairsCount INTEGER NOT NULL,
                        lockedById TEXT NOT NULL,
                        lockedByName TEXT NOT NULL,
                        lockedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_period_snapshots_periodStartMillis ON financial_period_snapshots(periodStartMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_financial_period_snapshots_periodEndMillis ON financial_period_snapshots(periodEndMillis)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS owner_other_financial_entries (
                        id TEXT NOT NULL PRIMARY KEY,
                        entryDateMillis INTEGER NOT NULL,
                        entryType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        notes TEXT,
                        amountRp INTEGER NOT NULL,
                        createdById TEXT NOT NULL,
                        createdByName TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_owner_other_financial_entries_entryDateMillis ON owner_other_financial_entries(entryDateMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_owner_other_financial_entries_entryType ON owner_other_financial_entries(entryType)")
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS order_photos (
                        id TEXT NOT NULL PRIMARY KEY,
                        orderId TEXT NOT NULL,
                        shoeId TEXT,
                        filePath TEXT NOT NULL,
                        thumbnailBase64 TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        docType TEXT NOT NULL,
                        isPrimary INTEGER NOT NULL,
                        caption TEXT,
                        uploadedById TEXT NOT NULL,
                        uploadedByName TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_order_photos_orderId ON order_photos(orderId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_order_photos_shoeId ON order_photos(shoeId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS printer_receipt_settings (
                        id TEXT NOT NULL PRIMARY KEY,
                        connectionType TEXT NOT NULL,
                        bluetoothDeviceName TEXT NOT NULL,
                        bluetoothDeviceAddress TEXT NOT NULL,
                        paperWidthMm INTEGER NOT NULL,
                        fontSize TEXT NOT NULL,
                        marginMm INTEGER NOT NULL,
                        lineSpacingPx INTEGER NOT NULL,
                        copies INTEGER NOT NULL,
                        businessName TEXT NOT NULL,
                        tagline TEXT NOT NULL,
                        addressContact TEXT NOT NULL,
                        receiptTitle TEXT NOT NULL,
                        policyNotes TEXT NOT NULL,
                        closingMessage TEXT NOT NULL,
                        showLogo INTEGER NOT NULL,
                        showCustomerPhone INTEGER NOT NULL,
                        showCashierName INTEGER NOT NULL,
                        showDeadlineEstimate INTEGER NOT NULL,
                        updatedById TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS whatsapp_templates (
                        templateKey TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        body TEXT NOT NULL,
                        active INTEGER NOT NULL,
                        requireAdminApproval INTEGER NOT NULL,
                        updatedById TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS whatsapp_message_logs (
                        id TEXT NOT NULL PRIMARY KEY,
                        eventKey TEXT NOT NULL,
                        orderId TEXT NOT NULL,
                        orderNumber TEXT NOT NULL,
                        shoeId TEXT,
                        stageCode TEXT,
                        templateKey TEXT NOT NULL,
                        recipientPhone TEXT NOT NULL,
                        messageBody TEXT NOT NULL,
                        attachmentPath TEXT,
                        status TEXT NOT NULL,
                        isResend INTEGER NOT NULL,
                        errorMessage TEXT,
                        sentById TEXT NOT NULL,
                        sentByName TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_whatsapp_message_logs_orderId ON whatsapp_message_logs(orderId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_whatsapp_message_logs_eventKey ON whatsapp_message_logs(eventKey)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stage_progress_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        orderId TEXT NOT NULL,
                        orderNumber TEXT NOT NULL,
                        shoeId TEXT NOT NULL,
                        shoeCode TEXT NOT NULL,
                        assignmentId TEXT NOT NULL,
                        stageCode TEXT NOT NULL,
                        stageName TEXT NOT NULL,
                        previousStatus TEXT NOT NULL,
                        newStatus TEXT NOT NULL,
                        actorId TEXT NOT NULL,
                        actorName TEXT NOT NULL,
                        notes TEXT,
                        whatsappEventKey TEXT,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stage_progress_history_orderId ON stage_progress_history(orderId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stage_progress_history_shoeId ON stage_progress_history(shoeId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stage_progress_history_assignmentId ON stage_progress_history(assignmentId)")
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Non-destructive additive Firebase Storage & async upload metadata columns
                // Legacy rows default to uploadStatus='UPLOADED' so historical Base64 photos stay visible
                db.execSQL("ALTER TABLE order_photos ADD COLUMN storagePath TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN downloadUrl TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN thumbnailPath TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN thumbnailUrl TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN uploadStatus TEXT NOT NULL DEFAULT 'UPLOADED'")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN uploadError TEXT")

                db.execSQL("ALTER TABLE work_photos ADD COLUMN storagePath TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN downloadUrl TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN thumbnailPath TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN thumbnailUrl TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN localFilePath TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN mimeType TEXT NOT NULL DEFAULT 'image/jpeg'")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN uploadStatus TEXT NOT NULL DEFAULT 'UPLOADED'")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN uploadError TEXT")
            }
        }

        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Non-destructive additive Google Drive Owner centralized storage columns
                db.execSQL("ALTER TABLE order_photos ADD COLUMN storageProvider TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN driveFileId TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN driveThumbFileId TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN driveFolderId TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN driveFileName TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN driveCategory TEXT")
                db.execSQL("ALTER TABLE order_photos ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE work_photos ADD COLUMN transactionId TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN storageProvider TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN driveFileId TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN driveThumbFileId TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN driveFolderId TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN driveFileName TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN driveCategory TEXT")
                db.execSQL("ALTER TABLE work_photos ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE system_settings ADD COLUMN imageStorageProvider TEXT NOT NULL DEFAULT 'GOOGLE_DRIVE'")
                db.execSQL("ALTER TABLE system_settings ADD COLUMN driveWebAppUrl TEXT")
                db.execSQL("ALTER TABLE system_settings ADD COLUMN driveRootFolderId TEXT")
            }
        }

        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS service_catalog_items (
                        catalogCode TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        groupName TEXT NOT NULL,
                        financialCategory TEXT NOT NULL,
                        workshopServiceCode TEXT NOT NULL,
                        defaultPosPriceRp INTEGER NOT NULL,
                        defaultDirectMaterialCostRp INTEGER NOT NULL,
                        linkedInventoryItemId TEXT,
                        inventoryUsageQty INTEGER NOT NULL,
                        isAddon INTEGER NOT NULL,
                        active INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_catalog_items_groupName ON service_catalog_items(groupName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_catalog_items_active ON service_catalog_items(active)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS inventory_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        skuCode TEXT NOT NULL,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        unit TEXT NOT NULL,
                        currentStock INTEGER NOT NULL,
                        reorderLevel INTEGER NOT NULL,
                        reorderTargetQty INTEGER NOT NULL,
                        unitCostRp INTEGER NOT NULL,
                        supplierName TEXT,
                        notes TEXT,
                        active INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_items_category ON inventory_items(category)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_items_active ON inventory_items(active)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS inventory_movements (
                        id TEXT NOT NULL PRIMARY KEY,
                        itemId TEXT NOT NULL,
                        itemName TEXT NOT NULL,
                        movementType TEXT NOT NULL,
                        quantityDelta INTEGER NOT NULL,
                        stockBefore INTEGER NOT NULL,
                        stockAfter INTEGER NOT NULL,
                        unitCostRp INTEGER NOT NULL,
                        referenceOrderId TEXT,
                        referenceOrderNumber TEXT,
                        referenceShoeCode TEXT,
                        notes TEXT,
                        actorUid TEXT NOT NULL,
                        actorName TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_movements_itemId ON inventory_movements(itemId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_movements_createdAt ON inventory_movements(createdAt)")
            }
        }

        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_sync_operations (
                        id TEXT NOT NULL PRIMARY KEY,
                        idempotencyKey TEXT NOT NULL,
                        moduleName TEXT NOT NULL,
                        tableName TEXT NOT NULL,
                        operationType TEXT NOT NULL,
                        recordLegacyId TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        expectedVersion INTEGER,
                        actorUid TEXT NOT NULL,
                        actorRole TEXT NOT NULL,
                        syncStatus TEXT NOT NULL,
                        retryCount INTEGER NOT NULL,
                        lastHttpStatus INTEGER,
                        lastError TEXT,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_pending_sync_operations_idempotencyKey ON pending_sync_operations(idempotencyKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pending_sync_operations_syncStatus_createdAt ON pending_sync_operations(syncStatus, createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pending_sync_operations_moduleName ON pending_sync_operations(moduleName)")
            }
        }

        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE work_assignments ADD COLUMN stageQueueNumber INTEGER")
                db.execSQL("ALTER TABLE work_assignments ADD COLUMN queueEligibleAtMillis INTEGER")
                db.execSQL("ALTER TABLE work_assignments ADD COLUMN queueBlocksFollowing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE work_assignments ADD COLUMN claimedAtMillis INTEGER")
                db.execSQL("ALTER TABLE work_assignments ADD COLUMN workResult TEXT")
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN globalQueueNumber INTEGER")
                db.execSQL("ALTER TABLE orders ADD COLUMN queueReceivedAtMillis INTEGER")
            }
        }

        fun getInstance(context: Context): ReShoesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ReShoesDatabase::class.java,
                    "reshoes_technician_local.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
