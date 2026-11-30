package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AuditLogEntity
import com.example.data.local.JsonCodec
import com.example.data.local.OrderEntity
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.PinAccountEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ReShoesDatabase
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.ShoeEntity
import com.example.data.local.StageProgressHistoryEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEarningEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.WorkAssignmentEntity
import com.example.data.local.WorkPhotoEntity
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

class ReShoesRepository(
    val db: ReShoesDatabase
) {
    internal val dao = db.dao()

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    // --- Reactive Observers (Room Flows) ---
    fun observePinAccounts(): Flow<List<PinAccount>> =
        dao.observePinAccounts().map { list -> list.map { it.toDomain() } }

    fun observeSystemSettings(): Flow<SystemSettings?> =
        dao.observeSettings().map { it?.toDomain() }

    fun observeTechnicians(): Flow<List<Technician>> =
        dao.observeTechnicians().map { list -> list.map { it.toDomain() } }

    fun observeServiceTemplates(): Flow<List<ServiceTemplate>> =
        dao.observeServiceTemplates().map { list -> list.map { it.toDomain() } }

    fun observeOrders(): Flow<List<Order>> =
        dao.observeOrders().map { list -> list.map { it.toDomain() } }

    fun observeShoes(): Flow<List<Shoe>> =
        dao.observeShoes().map { list -> list.map { it.toDomain() } }

    fun observeAssignments(): Flow<List<WorkAssignment>> =
        dao.observeAssignments().map { list -> list.map { it.toDomain() } }

    fun observeWorkPhotos(): Flow<List<WorkPhoto>> =
        dao.observeWorkPhotos().map { list -> list.map { it.toDomain() } }

    fun observeQcInspections(): Flow<List<QcInspection>> =
        dao.observeQcInspections().map { list -> list.map { it.toDomain() } }

    fun observeEarnings(): Flow<List<TechnicianEarning>> =
        dao.observeEarnings().map { list -> list.map { it.toDomain() } }

    fun observePayrolls(): Flow<List<Payroll>> =
        dao.observePayrolls().map { list -> list.map { it.toDomain() } }

    fun observePayrollPayments(): Flow<List<PayrollPayment>> =
        dao.observePayrollPayments().map { list -> list.map { it.toDomain() } }

    fun observeFinancialAdjustments(): Flow<List<FinancialAdjustment>> =
        dao.observeFinancialAdjustments().map { list -> list.map { it.toDomain() } }

    fun observeArchiveBatches(): Flow<List<ArchiveBatch>> =
        dao.observeArchiveBatches().map { list -> list.map { it.toDomain() } }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        dao.observeAuditLogs().map { list -> list.map { it.toDomain() } }

    // --- Initial Workshop Bootstrap (8 PIN Accounts + 6 Technicians + 5 Service Templates) ---
    suspend fun ensureWorkshopInitialized(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            db.withTransaction {
                if (dao.getSettingsOnce() == null) {
                    dao.upsertSettings(
                        SystemSettingsEntity(
                            id = "settings_default",
                            shopName = "ReShoes Shoecare",
                            maxActiveTasksPerTech = 3L,
                            orderSequence = 0L,
                            biMonthlyCycleMonths = 2L,
                            lastArchivePeriod = null,
                            nextArchiveSchedule = Formatters.nextArchiveScheduleLabel(),
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }

                if (dao.countServiceTemplates() == 0) {
                    val templates = DefaultMasterData.defaultServiceTemplates().map { (code, pair) ->
                        val (desc, stages) = pair
                        ServiceTemplateEntity(
                            id = "tpl_${code.name.lowercase(Locale.US)}",
                            code = code.name,
                            name = code.displayName,
                            description = desc,
                            version = 1L,
                            active = true,
                            stagesJson = JsonCodec.encodeStages(stages),
                            createdAt = now,
                            updatedAt = now
                        )
                    }
                    dao.upsertServiceTemplates(templates)
                }

                if (dao.getAllPinAccountsOnce().isEmpty()) {
                    fun buildPinAccount(
                        id: String,
                        displayName: String,
                        accountCode: String,
                        role: AppRole,
                        linkedTechId: String?,
                        initialPin: String,
                        sortOrder: Int
                    ): PinAccountEntity {
                        val salt = PinCrypto.generateSalt()
                        val hash = PinCrypto.hashPin(initialPin, salt)
                        return PinAccountEntity(
                            id = id,
                            displayName = displayName,
                            accountCode = accountCode,
                            role = role.name,
                            linkedTechnicianId = linkedTechId,
                            pinHash = hash,
                            pinSalt = salt,
                            active = true,
                            isDefaultPin = true,
                            sortOrder = sortOrder,
                            createdAt = now,
                            updatedAt = now
                        )
                    }

                    val initialAccounts = listOf(
                        buildPinAccount("acc_owner", "Owner ReShoes", "OWNER", AppRole.OWNER, null, "112233", 0),
                        buildPinAccount("acc_admin", "Admin Workshop", "ADMIN", AppRole.ADMIN, null, "223344", 1),
                        buildPinAccount("acc_tech_1", "Andi", "TEK-01", AppRole.TECHNICIAN, "tech_01", "101010", 2),
                        buildPinAccount("acc_tech_2", "Budi", "TEK-02", AppRole.TECHNICIAN, "tech_02", "202020", 3),
                        buildPinAccount("acc_tech_3", "Citra", "TEK-03", AppRole.TECHNICIAN, "tech_03", "303030", 4),
                        buildPinAccount("acc_tech_4", "Dimas", "TEK-04", AppRole.TECHNICIAN, "tech_04", "404040", 5),
                        buildPinAccount("acc_tech_5", "Eko", "TEK-05", AppRole.TECHNICIAN, "tech_05", "505050", 6),
                        buildPinAccount("acc_tech_6", "Fajar", "TEK-06", AppRole.TECHNICIAN, "tech_06", "606060", 7)
                    )
                    dao.upsertPinAccounts(initialAccounts)

                    val allSkills = ServiceCode.entries.map { it.name }
                    val initialTechs = listOf(
                        TechnicianEntity(
                            id = "tech_01",
                            linkedAccountId = "acc_tech_1",
                            name = "Andi",
                            phone = "0812-0001-0001",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(
                                listOf(ServiceCode.REGLUE.name, ServiceCode.DEEP_CLEAN.name, ServiceCode.SWAP_SOLE.name)
                            ),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        ),
                        TechnicianEntity(
                            id = "tech_02",
                            linkedAccountId = "acc_tech_2",
                            name = "Budi",
                            phone = "0812-0002-0002",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(
                                listOf(ServiceCode.DEEP_CLEAN.name, ServiceCode.UNYELLOWING.name, ServiceCode.REGLUE.name)
                            ),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        ),
                        TechnicianEntity(
                            id = "tech_03",
                            linkedAccountId = "acc_tech_3",
                            name = "Citra",
                            phone = "0812-0003-0003",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(
                                listOf(ServiceCode.REPAINT.name, ServiceCode.DEEP_CLEAN.name, ServiceCode.UNYELLOWING.name)
                            ),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        ),
                        TechnicianEntity(
                            id = "tech_04",
                            linkedAccountId = "acc_tech_4",
                            name = "Dimas",
                            phone = "0812-0004-0004",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(
                                listOf(ServiceCode.REGLUE.name, ServiceCode.SWAP_SOLE.name, ServiceCode.REPAINT.name)
                            ),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        ),
                        TechnicianEntity(
                            id = "tech_05",
                            linkedAccountId = "acc_tech_5",
                            name = "Eko",
                            phone = "0812-0005-0005",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(
                                listOf(ServiceCode.DEEP_CLEAN.name, ServiceCode.UNYELLOWING.name, ServiceCode.REPAINT.name)
                            ),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        ),
                        TechnicianEntity(
                            id = "tech_06",
                            linkedAccountId = "acc_tech_6",
                            name = "Fajar",
                            phone = "0812-0006-0006",
                            roleTitle = AppRole.TECHNICIAN.name,
                            skillsJson = JsonCodec.encodeStringList(allSkills),
                            active = true,
                            maxActiveTasks = 3L,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    dao.upsertTechnicians(initialTechs)
                }
            }
        }
    }

    // --- PIN Verification & Management ---
    suspend fun verifyAccountPin(accountId: String, rawPin: String): Result<PinAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(PinCrypto.isValidPinFormat(rawPin)) { "PIN harus berupa 6 digit angka." }
                val entity = dao.getPinAccountById(accountId)
                    ?: throw IllegalArgumentException("Akun tidak ditemukan.")
                require(entity.active) { "Akun ini sedang dinonaktifkan oleh Owner." }
                val ok = PinCrypto.verifyPin(rawPin, entity.pinHash, entity.pinSalt)
                if (!ok) {
                    throw SecurityException("PIN salah. Silakan coba lagi.")
                }
                val domain = entity.toDomain()
                recordAudit(
                    actor = domain,
                    action = "PIN_LOGIN",
                    entityType = "pin_accounts",
                    entityId = domain.id,
                    details = "${domain.displayName} (${domain.appRole.labelId}) masuk menggunakan PIN"
                )
                domain
            }
        }

    suspend fun changeAccountPin(
        actor: PinAccount,
        targetAccountId: String,
        currentPinForSelf: String?,
        newPin: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(PinCrypto.isValidPinFormat(newPin)) { "PIN baru wajib terdiri dari 6 digit angka." }
            val target = dao.getPinAccountById(targetAccountId)
                ?: throw IllegalArgumentException("Akun target tidak ditemukan.")
            val isSelf = actor.id == target.id

            if (isSelf) {
                require(!currentPinForSelf.isNullOrBlank()) { "Masukkan PIN lama Anda terlebih dahulu." }
                val validOld = PinCrypto.verifyPin(currentPinForSelf, target.pinHash, target.pinSalt)
                if (!validOld) throw SecurityException("PIN lama tidak sesuai.")
            } else {
                when (actor.appRole) {
                    AppRole.OWNER -> { /* Owner may reset Admin or Technician PINs */ }
                    AppRole.ADMIN -> {
                        require(AppRole.safeFrom(target.role) == AppRole.TECHNICIAN) {
                            "Admin hanya dapat mengatur ulang PIN akun Teknisi."
                        }
                    }
                    else -> throw SecurityException("Anda tidak memiliki izin mengubah PIN akun lain.")
                }
            }

            val newSalt = PinCrypto.generateSalt()
            val newHash = PinCrypto.hashPin(newPin, newSalt)
            val now = System.currentTimeMillis()
            dao.upsertPinAccount(
                target.copy(
                    pinHash = newHash,
                    pinSalt = newSalt,
                    isDefaultPin = false,
                    updatedAt = now
                )
            )
            recordAudit(
                actor = actor,
                action = "PIN_UPDATED",
                entityType = "pin_accounts",
                entityId = target.id,
                details = if (isSelf) "${actor.displayName} memperbarui PIN pribadinya"
                else "${actor.displayName} (${actor.appRole.labelId}) mengatur ulang PIN untuk ${target.displayName}"
            )
        }
    }

    internal suspend fun recordAudit(
        actor: PinAccount,
        action: String,
        entityType: String,
        entityId: String,
        details: String
    ) {
        dao.insertAuditLog(
            AuditLogEntity(
                id = newId("log"),
                actorId = actor.id,
                actorName = actor.displayName,
                actorRole = actor.role,
                action = action,
                entityType = entityType,
                entityId = entityId,
                details = details,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    // --- Orders & Shoes Creation (POS Integrated + Atomic Mandatory Shoe Photos) ---
    suspend fun createOrderWithShoes(
        actor: PinAccount,
        customerName: String,
        customerPhone: String,
        notes: String,
        deadlineMillis: Long,
        shoeInputs: List<NewShoeInput>,
        activeTemplates: List<ServiceTemplate>,
        billing: PosOrderBillingInput = PosOrderBillingInput(),
        appContext: Context? = null,
        initialPhotos: List<PendingOrderPhoto> = emptyList(),
        requireInitialPhoto: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat order baru."
            }
            require(customerName.isNotBlank()) { "Nama pelanggan wajib diisi." }
            require(shoeInputs.isNotEmpty()) { "Minimal 1 pasang sepatu wajib ditambahkan." }
            if (requireInitialPhoto) {
                require(initialPhotos.isNotEmpty()) {
                    "Minimal 1 foto kondisi awal sepatu wajib dilampirkan sebelum menyimpan order."
                }
                require(appContext != null) {
                    "Penyimpanan foto perangkat tidak tersedia untuk memproses foto order."
                }
            }

            val now = System.currentTimeMillis()
            var createdOrderNumber = ""

            val posSubtotalRp = shoeInputs.sumOf { it.posPriceRp.coerceAtLeast(0L) }
            val expressFeeRp = billing.expressFeeRp.coerceAtLeast(0L)
            val deliveryFeeRp = billing.deliveryFeeRp.coerceAtLeast(0L)
            val discountRp = billing.discountRp.coerceAtLeast(0L)
            val totalBillRp = (posSubtotalRp + expressFeeRp + deliveryFeeRp - discountRp).coerceAtLeast(0L)
            val paidNowRp = billing.amountPaidRp.coerceIn(0L, totalBillRp)
            val payStatus = when {
                totalBillRp > 0L && paidNowRp >= totalBillRp -> OrderPaymentStatus.PAID.name
                paidNowRp > 0L -> OrderPaymentStatus.DP.name
                else -> OrderPaymentStatus.UNPAID.name
            }

            db.withTransaction {
                val settings = dao.getSettingsOnce() ?: SystemSettingsEntity(
                    id = "settings_default",
                    shopName = "ReShoes Shoecare",
                    maxActiveTasksPerTech = 3L,
                    orderSequence = 0L,
                    biMonthlyCycleMonths = 2L,
                    lastArchivePeriod = null,
                    nextArchiveSchedule = Formatters.nextArchiveScheduleLabel(),
                    createdAt = now,
                    updatedAt = now
                )
                val nextSeq = settings.orderSequence + 1L
                val orderNumber = String.format(Locale.US, "ORD-%04d", nextSeq)
                createdOrderNumber = orderNumber
                val orderId = newId("ord")

                dao.upsertSettings(settings.copy(orderSequence = nextSeq, updatedAt = now))
                dao.upsertOrder(
                    OrderEntity(
                        id = orderId,
                        orderNumber = orderNumber,
                        customerName = customerName.trim(),
                        customerPhone = customerPhone.trim().ifBlank { null },
                        notes = notes.trim().ifBlank { null },
                        status = OrderStatus.OPEN.name,
                        totalShoes = shoeInputs.size.toLong(),
                        archived = false,
                        archiveBatchId = null,
                        deadlineMillis = deadlineMillis,
                        createdAt = now,
                        updatedAt = now,
                        posSubtotalRp = posSubtotalRp,
                        expressFeeRp = expressFeeRp,
                        deliveryFeeRp = deliveryFeeRp,
                        discountRp = discountRp,
                        totalBillRp = totalBillRp,
                        downPaymentRp = paidNowRp,
                        amountPaidRp = paidNowRp,
                        paymentStatus = payStatus,
                        paymentMethod = billing.paymentMethod.trim().ifBlank { null },
                        orderSource = billing.orderSource.name,
                        recognizedAtMillis = null
                    )
                )

                val shoeEntities = mutableListOf<ShoeEntity>()
                val assignmentEntities = mutableListOf<WorkAssignmentEntity>()

                shoeInputs.forEachIndexed { idx, input ->
                    val shoeId = newId("sh")
                    val shoeCode = String.format(Locale.US, "RS-%04d-%02d", nextSeq, idx + 1)
                    val template = activeTemplates.firstOrNull { it.code == input.serviceCode.name }
                    val stages = template?.parsedStages()?.filter { it.active }
                        ?: DefaultMasterData.defaultServiceTemplates()
                            .first { it.first == input.serviceCode }.second.second
                    val qrPayload = "RESHOES|$orderNumber|$shoeCode|${input.serviceCode.name}"
                    val displayServiceName = input.catalogDisplayName.ifBlank {
                        template?.name ?: input.serviceCode.displayName
                    }

                    shoeEntities.add(
                        ShoeEntity(
                            id = shoeId,
                            orderId = orderId,
                            orderNumber = orderNumber,
                            shoeCode = shoeCode,
                            customerName = customerName.trim(),
                            brand = input.brand.trim(),
                            model = input.model.trim().ifBlank { null },
                            color = input.color.trim().ifBlank { null },
                            material = input.material.trim().ifBlank { null },
                            serviceCode = input.serviceCode.name,
                            serviceName = displayServiceName,
                            templateId = template?.id ?: "tpl_${input.serviceCode.name.lowercase(Locale.US)}",
                            templateVersion = template?.version ?: 1L,
                            initialConditionNotes = input.initialConditionNotes.trim().ifBlank { null },
                            qrPayload = qrPayload,
                            status = ShoeStatus.WAITING.name,
                            currentStageIndex = 0L,
                            totalStages = stages.size.toLong(),
                            archived = false,
                            archiveBatchId = null,
                            deadlineMillis = deadlineMillis,
                            createdAt = now,
                            updatedAt = now,
                            serviceCatalogCode = input.serviceCatalogCode,
                            financialCategory = input.financialCategory.name,
                            posPriceRp = input.posPriceRp.coerceAtLeast(0L),
                            directMaterialCostRp = input.directMaterialCostRp.coerceAtLeast(0L),
                            recognizedRevenueAtMillis = null
                        )
                    )

                    val summaryText = listOfNotNull(
                        input.brand.trim().takeIf { it.isNotBlank() },
                        input.model.trim().takeIf { it.isNotBlank() },
                        input.color.trim().takeIf { it.isNotBlank() }
                    ).joinToString(" • ")

                    stages.forEachIndexed { stageIdx, st ->
                        assignmentEntities.add(
                            WorkAssignmentEntity(
                                id = newId("asg"),
                                orderId = orderId,
                                orderNumber = orderNumber,
                                shoeId = shoeId,
                                shoeCode = shoeCode,
                                shoeSummary = summaryText,
                                serviceCode = input.serviceCode.name,
                                serviceName = displayServiceName,
                                stageCode = st.stageCode,
                                stageName = st.name,
                                stageOrder = stageIdx.toLong(),
                                requiredSkill = st.requiredSkill,
                                estimatedMinutes = st.estimatedMinutes,
                                wageSnapshotRp = st.tariffRp,
                                requireQc = st.requireQc,
                                requirePhotoBefore = st.requirePhotoBefore,
                                requirePhotoProcess = st.requirePhotoProcess,
                                requirePhotoAfter = st.requirePhotoAfter,
                                status = if (stageIdx == 0) AssignmentStatus.WAITING.name else AssignmentStatus.LOCKED.name,
                                technicianId = null,
                                technicianName = null,
                                assignedToAccountId = null,
                                workNotes = null,
                                qcRejectionReason = null,
                                reworkCount = 0L,
                                photoCount = 0L,
                                archived = false,
                                archiveBatchId = null,
                                deadlineMillis = deadlineMillis,
                                startedAtMillis = null,
                                completedAtMillis = null,
                                createdAt = now,
                                updatedAt = now
                            )
                        )
                    }
                }

                dao.upsertShoes(shoeEntities)
                dao.upsertAssignments(assignmentEntities)

                // Atomically persist validated shoe photos to private app storage and link metadata in Room.
                // Any storage error throws inside withTransaction so Room rolls back and prevents orphan orders.
                if (initialPhotos.isNotEmpty() && appContext != null) {
                    val writtenFiles = mutableListOf<File>()
                    try {
                        val hasExplicitPrimary = initialPhotos.any { it.isPrimary }
                        val photoEntities = initialPhotos.mapIndexed { photoIdx, pending ->
                            val photoId = newId("oph")
                            val savedPath = OrderPhotoStorage.persistToPrivateStorage(
                                context = appContext,
                                orderId = orderId,
                                photoId = photoId,
                                jpegBytes = pending.jpegBytes
                            )
                            writtenFiles.add(File(savedPath))
                            val targetShoeId = pending.targetShoeIndex
                                ?.let { shoeEntities.getOrNull(it)?.id }
                                ?: shoeEntities.firstOrNull()?.id
                            OrderPhotoEntity(
                                id = photoId,
                                orderId = orderId,
                                shoeId = targetShoeId,
                                filePath = savedPath,
                                thumbnailBase64 = pending.thumbnailBase64,
                                mimeType = pending.mimeType,
                                fileSizeBytes = pending.fileSizeBytes,
                                docType = OrderPhotoDocType.INITIAL_CONDITION.name,
                                isPrimary = if (hasExplicitPrimary) pending.isPrimary else (photoIdx == 0),
                                caption = pending.caption.ifBlank { "Kondisi Awal $orderNumber" },
                                uploadedById = actor.id,
                                uploadedByName = actor.displayName,
                                createdAt = now + photoIdx
                            )
                        }
                        db.posOperationsDao().insertOrderPhotos(photoEntities)
                    } catch (e: Exception) {
                        writtenFiles.forEach { runCatching { it.delete() } }
                        throw IllegalStateException(
                            "Penyimpanan foto wajib gagal (${e.localizedMessage ?: "error storage"}). Order dibatalkan agar tidak ada transaksi tanpa foto."
                        )
                    }
                }

                recordAudit(
                    actor = actor,
                    action = "ORDER_CREATED",
                    entityType = "orders",
                    entityId = orderId,
                    details = "Order POS $orderNumber untuk ${customerName.trim()} (${shoeInputs.size} sepatu, ${initialPhotos.size} foto, Tagihan ${Formatters.formatRupiah(totalBillRp)}, Bayar ${Formatters.formatRupiah(paidNowRp)} [$payStatus]) dibuat"
                )
            }
            createdOrderNumber
        }
    }

    // --- POS Payment Settlement (Separated from Accrual Revenue Recognition) ---
    suspend fun recordOrderPosPayment(
        actor: PinAccount,
        order: Order,
        additionalAmountRp: Long,
        paymentMethod: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mencatat pembayaran order POS."
            }
            require(additionalAmountRp > 0L) { "Nominal pembayaran harus lebih dari Rp0." }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val fresh = dao.getOrderById(order.id)
                    ?: throw IllegalStateException("Order tidak ditemukan.")
                val remaining = (fresh.totalBillRp - fresh.amountPaidRp).coerceAtLeast(0L)
                require(additionalAmountRp <= remaining) {
                    "Nominal melebihi sisa tagihan (${Formatters.formatRupiah(remaining)})."
                }
                val newPaid = fresh.amountPaidRp + additionalAmountRp
                val newStatus = if (newPaid >= fresh.totalBillRp && fresh.totalBillRp > 0L) {
                    OrderPaymentStatus.PAID.name
                } else {
                    OrderPaymentStatus.DP.name
                }
                dao.upsertOrder(
                    fresh.copy(
                        amountPaidRp = newPaid,
                        paymentStatus = newStatus,
                        paymentMethod = paymentMethod.trim().ifBlank { fresh.paymentMethod },
                        updatedAt = now
                    )
                )
                recordAudit(
                    actor = actor,
                    action = "POS_ORDER_PAID",
                    entityType = "orders",
                    entityId = fresh.id,
                    details = "Pembayaran POS ${fresh.orderNumber}: +${Formatters.formatRupiah(additionalAmountRp)} ($paymentMethod) • Total bayar ${Formatters.formatRupiah(newPaid)}/${Formatters.formatRupiah(fresh.totalBillRp)} [$newStatus]"
                )
            }
        }
    }

    // --- Direct Material Cost & Price Adjustment per Shoe (Connected to P&L COGS) ---
    suspend fun updateShoeFinancials(
        actor: PinAccount,
        shoe: Shoe,
        posPriceRp: Long,
        directMaterialCostRp: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memperbarui harga/biaya bahan sepatu."
            }
            require(posPriceRp >= 0L && directMaterialCostRp >= 0L) {
                "Harga layanan dan biaya bahan langsung tidak boleh negatif."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val freshShoe = dao.getShoeById(shoe.id)
                    ?: throw IllegalStateException("Data sepatu tidak ditemukan.")
                val oldPrice = freshShoe.posPriceRp
                val oldMaterial = freshShoe.directMaterialCostRp
                dao.upsertShoe(
                    freshShoe.copy(
                        posPriceRp = posPriceRp,
                        directMaterialCostRp = directMaterialCostRp,
                        updatedAt = now
                    )
                )
                // Keep parent order POS subtotal & totalBill synchronized when shoe price changes
                if (oldPrice != posPriceRp) {
                    dao.getOrderById(freshShoe.orderId)?.let { parentOrder ->
                        val delta = posPriceRp - oldPrice
                        val newSub = (parentOrder.posSubtotalRp + delta).coerceAtLeast(0L)
                        val newTotal = (newSub + parentOrder.expressFeeRp + parentOrder.deliveryFeeRp - parentOrder.discountRp).coerceAtLeast(0L)
                        val newPayStatus = when {
                            newTotal > 0L && parentOrder.amountPaidRp >= newTotal -> OrderPaymentStatus.PAID.name
                            parentOrder.amountPaidRp > 0L -> OrderPaymentStatus.DP.name
                            else -> OrderPaymentStatus.UNPAID.name
                        }
                        dao.upsertOrder(
                            parentOrder.copy(
                                posSubtotalRp = newSub,
                                totalBillRp = newTotal,
                                paymentStatus = newPayStatus,
                                updatedAt = now
                            )
                        )
                    }
                }
                recordAudit(
                    actor = actor,
                    action = "SHOE_FINANCIALS_UPDATED",
                    entityType = "shoes",
                    entityId = freshShoe.id,
                    details = "${freshShoe.shoeCode}: Harga ${Formatters.formatRupiah(oldPrice)}→${Formatters.formatRupiah(posPriceRp)}, Bahan ${Formatters.formatRupiah(oldMaterial)}→${Formatters.formatRupiah(directMaterialCostRp)}"
                )
            }
        }
    }

    // --- Atomic Claim Task ---
    suspend fun claimAssignment(
        actor: PinAccount,
        assignment: WorkAssignment,
        technician: Technician,
        activeCountForTech: Int,
        globalMaxTasks: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != technician.id) {
                throw SecurityException("Teknisi hanya dapat mengambil tugas untuk akunnya sendiri.")
            }
            require(technician.active) { "Teknisi ${technician.name} tidak aktif." }
            val limit = minOf(technician.maxActiveTasks, globalMaxTasks)
            require(activeCountForTech < limit) {
                "${technician.name} sudah mencapai batas maksimal $limit tugas aktif bersamaan."
            }
            if (technician.skills.isNotEmpty() && assignment.requiredSkill !in technician.skills) {
                throw IllegalStateException(
                    "${technician.name} belum memiliki keahlian ${ServiceCode.safeFrom(assignment.requiredSkill).displayName}."
                )
            }

            val now = System.currentTimeMillis()
            db.withTransaction {
                val fresh = dao.getAssignmentById(assignment.id)
                    ?: throw IllegalStateException("Tugas tidak ditemukan.")
                require(fresh.status == AssignmentStatus.WAITING.name) {
                    "Tugas ini sudah diambil oleh teknisi lain."
                }
                dao.upsertAssignment(
                    fresh.copy(
                        status = AssignmentStatus.CLAIMED.name,
                        technicianId = technician.id,
                        technicianName = technician.name,
                        assignedToAccountId = technician.linkedAccountId ?: actor.id,
                        updatedAt = now
                    )
                )
                dao.getShoeById(fresh.shoeId)?.let { shoe ->
                    dao.upsertShoe(shoe.copy(status = ShoeStatus.IN_PROGRESS.name, updatedAt = now))
                }
                dao.getOrderById(fresh.orderId)?.let { order ->
                    if (order.status == OrderStatus.OPEN.name) {
                        dao.upsertOrder(order.copy(status = OrderStatus.IN_PROGRESS.name, updatedAt = now))
                    }
                }
                recordAudit(
                    actor = actor,
                    action = "TASK_CLAIMED",
                    entityType = "work_assignments",
                    entityId = fresh.id,
                    details = "${fresh.shoeCode} - ${fresh.stageName} diambil oleh ${technician.name}"
                )
            }
        }
    }

    suspend fun startAssignment(actor: PinAccount, assignment: WorkAssignment): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != assignment.technicianId) {
                    throw SecurityException("Anda hanya dapat memulai tugas milik Anda sendiri.")
                }
                val now = System.currentTimeMillis()
                db.withTransaction {
                    val fresh = dao.getAssignmentById(assignment.id)
                        ?: throw IllegalStateException("Tugas tidak ditemukan.")
                    dao.upsertAssignment(
                        fresh.copy(
                            status = AssignmentStatus.IN_PROGRESS.name,
                            startedAtMillis = fresh.startedAtMillis ?: now,
                            updatedAt = now
                        )
                    )
                    dao.getShoeById(fresh.shoeId)?.let { shoe ->
                        dao.upsertShoe(shoe.copy(status = ShoeStatus.IN_PROGRESS.name, updatedAt = now))
                    }
                    db.posOperationsDao().insertStageProgressHistory(
                        StageProgressHistoryEntity(
                            id = newId("sthist"),
                            orderId = fresh.orderId,
                            orderNumber = fresh.orderNumber,
                            shoeId = fresh.shoeId,
                            shoeCode = fresh.shoeCode,
                            assignmentId = fresh.id,
                            stageCode = fresh.stageCode,
                            stageName = fresh.stageName,
                            previousStatus = fresh.status,
                            newStatus = AssignmentStatus.IN_PROGRESS.name,
                            actorId = actor.id,
                            actorName = actor.displayName,
                            notes = "Teknisi memulai pengerjaan tahap ${fresh.stageName}",
                            whatsappEventKey = null,
                            createdAt = now
                        )
                    )
                    recordAudit(
                        actor = actor,
                        action = "TASK_STARTED",
                        entityType = "work_assignments",
                        entityId = fresh.id,
                        details = "Pengerjaan ${fresh.shoeCode} - ${fresh.stageName} dimulai"
                    )
                }
            }
        }

    suspend fun uploadWorkPhoto(
        actor: PinAccount,
        assignment: WorkAssignment,
        photoType: PhotoType,
        imageBase64: String,
        caption: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageBase64.isNotBlank()) { "Data foto tidak valid." }
            val photoId = newId("pho")
            val now = System.currentTimeMillis()
            db.withTransaction {
                dao.insertWorkPhoto(
                    WorkPhotoEntity(
                        id = photoId,
                        assignmentId = assignment.id,
                        shoeId = assignment.shoeId,
                        shoeCode = assignment.shoeCode,
                        photoType = photoType.name,
                        imageBase64 = imageBase64,
                        caption = caption.trim().ifBlank { null },
                        uploadedById = actor.id,
                        uploadedByName = actor.displayName,
                        createdAt = now
                    )
                )
                dao.getAssignmentById(assignment.id)?.let { fresh ->
                    dao.upsertAssignment(fresh.copy(photoCount = fresh.photoCount + 1L, updatedAt = now))
                }
            }
            photoId
        }
    }

    suspend fun submitAssignmentToQc(
        actor: PinAccount,
        assignment: WorkAssignment,
        workNotes: String,
        photosForAssignment: List<WorkPhoto>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != assignment.technicianId) {
                throw SecurityException("Anda hanya dapat mengirim tugas milik Anda sendiri ke QC.")
            }
            // Documentation photos are optional; allow QC submission with or without photos.

            val now = System.currentTimeMillis()
            db.withTransaction {
                val fresh = dao.getAssignmentById(assignment.id)
                    ?: throw IllegalStateException("Tugas tidak ditemukan.")
                dao.upsertAssignment(
                    fresh.copy(
                        status = AssignmentStatus.PENDING_QC.name,
                        workNotes = workNotes.trim().ifBlank { fresh.workNotes },
                        completedAtMillis = now,
                        updatedAt = now
                    )
                )
                dao.getShoeById(fresh.shoeId)?.let { shoe ->
                    dao.upsertShoe(shoe.copy(status = ShoeStatus.PENDING_QC.name, updatedAt = now))
                }
                db.posOperationsDao().insertStageProgressHistory(
                    StageProgressHistoryEntity(
                        id = newId("sthist"),
                        orderId = fresh.orderId,
                        orderNumber = fresh.orderNumber,
                        shoeId = fresh.shoeId,
                        shoeCode = fresh.shoeCode,
                        assignmentId = fresh.id,
                        stageCode = fresh.stageCode,
                        stageName = fresh.stageName,
                        previousStatus = fresh.status,
                        newStatus = AssignmentStatus.PENDING_QC.name,
                        actorId = actor.id,
                        actorName = actor.displayName,
                        notes = workNotes.trim().ifBlank { "Tahap ${fresh.stageName} selesai & dikirim ke QC" },
                        whatsappEventKey = null,
                        createdAt = now
                    )
                )
                recordAudit(
                    actor = actor,
                    action = "TASK_SUBMITTED_QC",
                    entityType = "work_assignments",
                    entityId = fresh.id,
                    details = "${fresh.shoeCode} - ${fresh.stageName} dikirim ke antrean Quality Control"
                )
            }
        }
    }

    suspend fun reassignAssignment(
        actor: PinAccount,
        assignment: WorkAssignment,
        newTech: Technician,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memindahkan tugas teknisi."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val fresh = dao.getAssignmentById(assignment.id)
                    ?: throw IllegalStateException("Tugas tidak ditemukan.")
                dao.upsertAssignment(
                    fresh.copy(
                        technicianId = newTech.id,
                        technicianName = newTech.name,
                        assignedToAccountId = newTech.linkedAccountId,
                        updatedAt = now
                    )
                )
                recordAudit(
                    actor = actor,
                    action = "TASK_REASSIGNED",
                    entityType = "work_assignments",
                    entityId = fresh.id,
                    details = "${fresh.shoeCode} - ${fresh.stageName} dipindah ke ${newTech.name}. Alasan: ${reason.ifBlank { "-" }}"
                )
            }
        }
    }

    // --- Quality Control Inspection (Anti-Self-Approval + Piece-Rate Wage Recognition) ---
    suspend fun processQcInspection(
        actor: PinAccount,
        assignment: WorkAssignment,
        inspectorId: String,
        inspectorName: String,
        approved: Boolean,
        notes: String,
        rejectionReason: String,
        evidencePhotoId: String?,
        siblingShoesInOrder: List<Shoe>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN, AppRole.QC_INSPECTOR)) {
                "Hanya Owner, Admin, atau QC Inspector yang berwenang melakukan inspeksi QC."
            }
            val techId = assignment.technicianId
                ?: throw IllegalStateException("Tugas ini tidak memiliki teknisi yang ditugaskan.")
            if (inspectorId == techId || actor.linkedTechnicianId == techId) {
                throw SecurityException("Anti Self-Approval: Pemeriksa QC tidak boleh menyetujui pekerjaan sendiri.")
            }
            if (!approved && rejectionReason.isBlank()) {
                throw IllegalArgumentException("Alasan penolakan QC wajib diisi untuk status Rework.")
            }

            val now = System.currentTimeMillis()
            val qcId = newId("qc")

            db.withTransaction {
                val fresh = dao.getAssignmentById(assignment.id)
                    ?: throw IllegalStateException("Tugas tidak ditemukan.")
                require(fresh.status == AssignmentStatus.PENDING_QC.name) {
                    "Tugas ini tidak lagi berada di antrean QC."
                }

                dao.insertQcInspection(
                    QcInspectionEntity(
                        id = qcId,
                        assignmentId = fresh.id,
                        shoeId = fresh.shoeId,
                        shoeCode = fresh.shoeCode,
                        serviceName = fresh.serviceName,
                        stageName = fresh.stageName,
                        technicianId = techId,
                        technicianName = fresh.technicianName ?: "Teknisi",
                        inspectorId = inspectorId,
                        inspectorName = inspectorName,
                        result = if (approved) "APPROVED" else "REJECTED",
                        notes = notes.trim().ifBlank { null },
                        rejectionReason = if (approved) null else rejectionReason.trim(),
                        evidencePhotoId = evidencePhotoId,
                        createdAt = now
                    )
                )

                db.posOperationsDao().insertStageProgressHistory(
                    StageProgressHistoryEntity(
                        id = newId("sthist"),
                        orderId = fresh.orderId,
                        orderNumber = fresh.orderNumber,
                        shoeId = fresh.shoeId,
                        shoeCode = fresh.shoeCode,
                        assignmentId = fresh.id,
                        stageCode = fresh.stageCode,
                        stageName = fresh.stageName,
                        previousStatus = fresh.status,
                        newStatus = if (approved) AssignmentStatus.APPROVED.name else AssignmentStatus.REWORK.name,
                        actorId = actor.id,
                        actorName = inspectorName,
                        notes = if (approved) notes.trim().ifBlank { "QC Disetujui" } else "Rework: ${rejectionReason.trim()}",
                        whatsappEventKey = null,
                        createdAt = now
                    )
                )

                if (approved) {
                    dao.upsertAssignment(
                        fresh.copy(
                            status = AssignmentStatus.APPROVED.name,
                            qcRejectionReason = null,
                            updatedAt = now
                        )
                    )

                    // Recognize piece-rate earning ONLY upon QC Approval
                    val earningId = newId("earn")
                    dao.upsertEarning(
                        TechnicianEarningEntity(
                            id = earningId,
                            technicianId = techId,
                            technicianName = fresh.technicianName ?: "Teknisi",
                            assignmentId = fresh.id,
                            shoeId = fresh.shoeId,
                            shoeCode = fresh.shoeCode,
                            serviceName = fresh.serviceName,
                            stageName = fresh.stageName,
                            amountRp = fresh.wageSnapshotRp,
                            periodMonth = Formatters.currentPeriodMonth(),
                            payrollId = null,
                            paidStatus = PaidStatus.UNPAID.name,
                            earnedAtMillis = now,
                            createdAt = now
                        )
                    )

                    // Unlock next stage or complete shoe + order
                    val siblings = dao.getAssignmentsForShoe(fresh.shoeId)
                    val nextStage = siblings.firstOrNull {
                        it.stageOrder > fresh.stageOrder && it.status == AssignmentStatus.LOCKED.name
                    }
                    val shoe = dao.getShoeById(fresh.shoeId)
                    if (nextStage != null) {
                        dao.upsertAssignment(
                            nextStage.copy(status = AssignmentStatus.WAITING.name, updatedAt = now)
                        )
                        if (shoe != null) {
                            dao.upsertShoe(
                                shoe.copy(
                                    status = ShoeStatus.WAITING.name,
                                    currentStageIndex = fresh.stageOrder + 1L,
                                    updatedAt = now
                                )
                            )
                        }
                    } else {
                        if (shoe != null) {
                            // Accrual Revenue Recognition: recognize revenue ONLY when shoe completes final QC
                            dao.upsertShoe(
                                shoe.copy(
                                    status = ShoeStatus.COMPLETED.name,
                                    currentStageIndex = shoe.totalStages,
                                    recognizedRevenueAtMillis = shoe.recognizedRevenueAtMillis ?: now,
                                    updatedAt = now
                                )
                            )
                        }
                        val allShoesDone = siblingShoesInOrder.all {
                            it.id == fresh.shoeId || it.status == ShoeStatus.COMPLETED.name
                        }
                        if (allShoesDone) {
                            dao.getOrderById(fresh.orderId)?.let { order ->
                                dao.upsertOrder(
                                    order.copy(
                                        status = OrderStatus.COMPLETED.name,
                                        recognizedAtMillis = order.recognizedAtMillis ?: now,
                                        updatedAt = now
                                    )
                                )
                            }
                        }
                    }

                    recordAudit(
                        actor = actor,
                        action = "QC_APPROVED",
                        entityType = "qc_inspections",
                        entityId = qcId,
                        details = "QC Disetujui untuk ${fresh.shoeCode} - ${fresh.stageName} (${fresh.technicianName}). Upah ${Formatters.formatRupiah(fresh.wageSnapshotRp)} dicatat."
                    )
                } else {
                    dao.upsertAssignment(
                        fresh.copy(
                            status = AssignmentStatus.REWORK.name,
                            qcRejectionReason = rejectionReason.trim(),
                            reworkCount = fresh.reworkCount + 1L,
                            updatedAt = now
                        )
                    )
                    dao.getShoeById(fresh.shoeId)?.let { shoe ->
                        dao.upsertShoe(shoe.copy(status = ShoeStatus.REWORK.name, updatedAt = now))
                    }
                    recordAudit(
                        actor = actor,
                        action = "QC_REJECTED",
                        entityType = "qc_inspections",
                        entityId = qcId,
                        details = "QC Ditolak (Rework) untuk ${fresh.shoeCode} - ${fresh.stageName}. Alasan: ${rejectionReason.trim()}"
                    )
                }
            }
        }
    }
}
