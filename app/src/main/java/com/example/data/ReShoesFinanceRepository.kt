package com.example.data

import androidx.room.withTransaction
import com.example.data.local.ArchiveBatchEntity
import com.example.data.local.FinancialAdjustmentEntity
import com.example.data.local.JsonCodec
import com.example.data.local.PayrollEntity
import com.example.data.local.PayrollPaymentEntity
import com.example.data.local.PinAccountEntity
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.WorkPhotoEntity
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class ReShoesFinanceRepository(
    private val repo: ReShoesRepository
) {
    private val db = repo.db
    private val dao = repo.dao

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    // --- Master Service Templates (Versioned) ---
    suspend fun saveServiceTemplateVersion(
        actor: PinAccount,
        template: ServiceTemplate,
        name: String,
        description: String,
        stages: List<ServiceStageConfig>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengubah Master Layanan."
            }
            val now = System.currentTimeMillis()
            val nextVersion = template.version + 1L
            db.withTransaction {
                dao.upsertServiceTemplate(
                    ServiceTemplateEntity(
                        id = template.id,
                        code = template.code,
                        name = name.trim(),
                        description = description.trim().ifBlank { null },
                        version = nextVersion,
                        active = template.active,
                        stagesJson = JsonCodec.encodeStages(stages),
                        createdAt = template.createdAt,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "SERVICE_TEMPLATE_UPDATED",
                    entityType = "service_templates",
                    entityId = template.id,
                    details = "Template ${name.trim()} diperbarui ke v$nextVersion (${stages.size} tahap)"
                )
            }
        }
    }

    // --- Technicians CRUD ---
    suspend fun saveTechnician(
        actor: PinAccount,
        existingId: String?,
        name: String,
        phone: String,
        roleTitle: AppRole,
        skills: List<String>,
        maxActiveTasks: Long,
        active: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengelola tim teknisi."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val existing = existingId?.let { dao.getTechnicianById(it) }
                val id = existing?.id ?: newId("tech")
                val linkedAccId = existing?.linkedAccountId ?: if (existing == null && roleTitle == AppRole.TECHNICIAN) {
                    val accId = newId("acc_tech")
                    val allAccs = dao.getAllPinAccountsOnce()
                    val nextNum = allAccs.count { it.role == AppRole.TECHNICIAN.name } + 1
                    val salt = PinCrypto.generateSalt()
                    val defaultPin = String.format("%02d%02d%02d", nextNum.coerceAtMost(99), nextNum.coerceAtMost(99), nextNum.coerceAtMost(99))
                    dao.upsertPinAccount(
                        PinAccountEntity(
                            id = accId,
                            displayName = name.trim(),
                            accountCode = String.format("TEK-%02d", nextNum),
                            role = AppRole.TECHNICIAN.name,
                            linkedTechnicianId = id,
                            pinHash = PinCrypto.hashPin(defaultPin, salt),
                            pinSalt = salt,
                            active = active,
                            isDefaultPin = true,
                            sortOrder = allAccs.size,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    accId
                } else null

                dao.upsertTechnician(
                    TechnicianEntity(
                        id = id,
                        linkedAccountId = linkedAccId,
                        name = name.trim(),
                        phone = phone.trim().ifBlank { null },
                        roleTitle = roleTitle.name,
                        skillsJson = JsonCodec.encodeStringList(skills),
                        active = active,
                        maxActiveTasks = maxActiveTasks,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now
                    )
                )

                // Sync linked PIN account display name & active status
                if (linkedAccId != null) {
                    dao.getPinAccountById(linkedAccId)?.let { acc ->
                        dao.upsertPinAccount(
                            acc.copy(displayName = name.trim(), active = active, updatedAt = now)
                        )
                    }
                }

                repo.recordAudit(
                    actor = actor,
                    action = if (existing == null) "TECHNICIAN_CREATED" else "TECHNICIAN_UPDATED",
                    entityType = "technicians",
                    entityId = id,
                    details = "${if (existing == null) "Menambah" else "Memperbarui"} anggota tim ${name.trim()} (${roleTitle.labelId})"
                )
            }
        }
    }

    // --- System Settings ---
    suspend fun updateSystemSettings(
        actor: PinAccount,
        shopName: String,
        maxActiveTasks: Long,
        cycleMonths: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang dapat mengubah pengaturan sistem workshop."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val cur = dao.getSettingsOnce()
                dao.upsertSettings(
                    SystemSettingsEntity(
                        id = "settings_default",
                        shopName = shopName.trim(),
                        maxActiveTasksPerTech = maxActiveTasks,
                        orderSequence = cur?.orderSequence ?: 0L,
                        biMonthlyCycleMonths = cycleMonths,
                        lastArchivePeriod = cur?.lastArchivePeriod,
                        nextArchiveSchedule = cur?.nextArchiveSchedule ?: Formatters.nextArchiveScheduleLabel(),
                        createdAt = cur?.createdAt ?: now,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "SETTINGS_UPDATED",
                    entityType = "system_settings",
                    entityId = "settings_default",
                    details = "Pengaturan workshop diperbarui ($shopName, maks $maxActiveTasks tugas, siklus $cycleMonths bln)"
                )
            }
        }
    }

    // --- Monthly Payroll Generation ---
    suspend fun generateMonthlyPayroll(
        actor: PinAccount,
        periodMonth: String,
        earnings: List<TechnicianEarning>,
        existingPayrolls: List<Payroll>,
        existingAdjustments: List<FinancialAdjustment>,
        existingPayments: List<PayrollPayment>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat payroll bulanan."
            }
            val periodEarnings = earnings.filter { it.periodMonth == periodMonth }
            require(periodEarnings.isNotEmpty()) {
                "Belum ada upah teknisi yang disetujui QC pada periode $periodMonth."
            }

            val grouped = periodEarnings.groupBy { it.technicianId }
            val now = System.currentTimeMillis()

            db.withTransaction {
                grouped.forEach { (techId, techEarnings) ->
                    val techName = techEarnings.first().technicianName
                    val payrollId = "pay_${periodMonth.replace("-", "")}_$techId"
                    val existing = existingPayrolls.firstOrNull { it.id == payrollId }
                    val gross = techEarnings.sumOf { it.amountRp }
                    val adjTotal = existingAdjustments.filter { it.payrollId == payrollId }.sumOf { it.amountRp }
                    val paidTotal = existingPayments.filter { it.payrollId == payrollId }.sumOf { it.amountRp }
                    val netTotal = (gross + adjTotal).coerceAtLeast(0L)
                    val outstanding = (netTotal - paidTotal).coerceAtLeast(0L)
                    val computedStatus = when {
                        outstanding == 0L && netTotal > 0L -> PayrollStatus.PAID.name
                        paidTotal > 0L -> PayrollStatus.PARTIALLY_PAID.name
                        existing != null -> existing.status
                        else -> PayrollStatus.DRAFT.name
                    }

                    dao.upsertPayroll(
                        PayrollEntity(
                            id = payrollId,
                            technicianId = techId,
                            technicianName = techName,
                            periodMonth = periodMonth,
                            stageCount = techEarnings.size.toLong(),
                            grossEarningsRp = gross,
                            adjustmentTotalRp = adjTotal,
                            totalPaidRp = paidTotal,
                            outstandingRp = outstanding,
                            status = computedStatus,
                            approvedById = existing?.approvedById,
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now
                        )
                    )
                }

                repo.recordAudit(
                    actor = actor,
                    action = "PAYROLL_GENERATED",
                    entityType = "payrolls",
                    entityId = periodMonth,
                    details = "Generate payroll periode $periodMonth untuk ${grouped.size} teknisi"
                )
            }
            grouped.size
        }
    }

    suspend fun advancePayrollStatus(
        actor: PinAccount,
        payroll: Payroll,
        targetStatus: PayrollStatus
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (targetStatus == PayrollStatus.APPROVED && actor.appRole != AppRole.OWNER) {
                throw SecurityException("Hanya Owner yang berwenang menyetujui (Approve) payroll.")
            }
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Anda tidak memiliki izin mengubah status payroll."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                val fresh = dao.getPayrollById(payroll.id)
                    ?: throw IllegalStateException("Payroll tidak ditemukan.")
                dao.upsertPayroll(
                    fresh.copy(
                        status = targetStatus.name,
                        approvedById = if (targetStatus == PayrollStatus.APPROVED) actor.id else fresh.approvedById,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "PAYROLL_STATUS_${targetStatus.name}",
                    entityType = "payrolls",
                    entityId = fresh.id,
                    details = "Status payroll ${fresh.technicianName} (${fresh.periodMonth}) diubah ke ${targetStatus.labelId}"
                )
            }
        }
    }

    suspend fun addFinancialAdjustment(
        actor: PinAccount,
        payroll: Payroll,
        amountRp: Long,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang berwenang menambahkan bonus/koreksi payroll."
            }
            require(amountRp != 0L) { "Nominal adjustment tidak boleh 0." }
            require(reason.isNotBlank()) { "Alasan adjustment wajib diisi." }
            val now = System.currentTimeMillis()
            val adjId = newId("adj")

            db.withTransaction {
                val fresh = dao.getPayrollById(payroll.id)
                    ?: throw IllegalStateException("Payroll tidak ditemukan.")
                dao.insertFinancialAdjustment(
                    FinancialAdjustmentEntity(
                        id = adjId,
                        payrollId = fresh.id,
                        technicianId = fresh.technicianId,
                        technicianName = fresh.technicianName,
                        periodMonth = fresh.periodMonth,
                        amountRp = amountRp,
                        reason = reason.trim(),
                        createdById = actor.id,
                        createdByName = actor.displayName,
                        createdAt = now
                    )
                )
                val newAdjTotal = fresh.adjustmentTotalRp + amountRp
                val newNet = (fresh.grossEarningsRp + newAdjTotal).coerceAtLeast(0L)
                val newOutstanding = (newNet - fresh.totalPaidRp).coerceAtLeast(0L)
                dao.upsertPayroll(
                    fresh.copy(
                        adjustmentTotalRp = newAdjTotal,
                        outstandingRp = newOutstanding,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "ADJUSTMENT_CREATED",
                    entityType = "financial_adjustments",
                    entityId = adjId,
                    details = "Adjustment ${Formatters.formatRupiah(amountRp)} untuk ${fresh.technicianName}: ${reason.trim()}"
                )
            }
        }
    }

    suspend fun recordPayrollPayment(
        actor: PinAccount,
        payroll: Payroll,
        amountRp: Long,
        method: String,
        referenceNote: String,
        receiptBase64: String?,
        allEarnings: List<TechnicianEarning>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang berwenang mencatat pembayaran payroll."
            }
            require(amountRp > 0L) { "Nominal pembayaran harus lebih dari Rp0." }
            val now = System.currentTimeMillis()
            val payId = newId("pmt")

            db.withTransaction {
                val fresh = dao.getPayrollById(payroll.id)
                    ?: throw IllegalStateException("Payroll tidak ditemukan.")
                require(amountRp <= fresh.outstandingRp) {
                    "Nominal pembayaran melebihi sisa outstanding (${Formatters.formatRupiah(fresh.outstandingRp)})."
                }

                var receiptPhotoId: String? = null
                if (!receiptBase64.isNullOrBlank()) {
                    receiptPhotoId = newId("rcpt")
                    dao.insertWorkPhoto(
                        WorkPhotoEntity(
                            id = receiptPhotoId,
                            assignmentId = fresh.id,
                            shoeId = null,
                            shoeCode = fresh.periodMonth,
                            photoType = PhotoType.PAYROLL_RECEIPT.name,
                            imageBase64 = receiptBase64,
                            caption = "Bukti transfer ${fresh.technicianName} (${Formatters.formatRupiah(amountRp)})",
                            uploadedById = actor.id,
                            uploadedByName = actor.displayName,
                            createdAt = now
                        )
                    )
                }

                dao.insertPayrollPayment(
                    PayrollPaymentEntity(
                        id = payId,
                        payrollId = fresh.id,
                        technicianId = fresh.technicianId,
                        technicianName = fresh.technicianName,
                        periodMonth = fresh.periodMonth,
                        amountRp = amountRp,
                        method = method,
                        referenceNote = referenceNote.trim().ifBlank { null },
                        receiptPhotoId = receiptPhotoId,
                        recordedById = actor.id,
                        recordedByName = actor.displayName,
                        createdAt = now
                    )
                )

                val newPaidTotal = fresh.totalPaidRp + amountRp
                val netTotal = (fresh.grossEarningsRp + fresh.adjustmentTotalRp).coerceAtLeast(0L)
                val newOutstanding = (netTotal - newPaidTotal).coerceAtLeast(0L)
                val newStatus = if (newOutstanding == 0L) PayrollStatus.PAID.name else PayrollStatus.PARTIALLY_PAID.name

                dao.upsertPayroll(
                    fresh.copy(
                        totalPaidRp = newPaidTotal,
                        outstandingRp = newOutstanding,
                        status = newStatus,
                        updatedAt = now
                    )
                )

                // Sync earnings paidStatus for this technician & period
                val targetPaidStatus = if (newOutstanding == 0L) PaidStatus.PAID.name else PaidStatus.PARTIALLY_PAID.name
                val matchingEarnings = allEarnings.filter {
                    it.technicianId == fresh.technicianId && it.periodMonth == fresh.periodMonth
                }
                dao.upsertEarnings(
                    matchingEarnings.map { e ->
                        com.example.data.local.TechnicianEarningEntity(
                            id = e.id,
                            technicianId = e.technicianId,
                            technicianName = e.technicianName,
                            assignmentId = e.assignmentId,
                            shoeId = e.shoeId,
                            shoeCode = e.shoeCode,
                            serviceName = e.serviceName,
                            stageName = e.stageName,
                            amountRp = e.amountRp,
                            periodMonth = e.periodMonth,
                            payrollId = fresh.id,
                            paidStatus = targetPaidStatus,
                            earnedAtMillis = e.earnedAtMillis,
                            createdAt = e.createdAt
                        )
                    }
                )

                repo.recordAudit(
                    actor = actor,
                    action = "PAYMENT_RECORDED",
                    entityType = "payroll_payments",
                    entityId = payId,
                    details = "Pembayaran ${Formatters.formatRupiah(amountRp)} ($method) untuk ${fresh.technicianName} (${fresh.periodMonth})"
                )
            }
        }
    }

    // --- Bi-Monthly Archive & Safe Operational Reset ---
    fun evaluateDryRunReset(
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        payrolls: List<Payroll>
    ): DryRunResetSummary {
        val activeOrders = orders.filter { !it.archived }
        val activeShoes = shoes.filter { !it.archived }
        val activeAsg = assignments.filter { !it.archived }

        val eligibleOrders = activeOrders.filter { it.status == OrderStatus.COMPLETED.name }
        val eligibleOrderIds = eligibleOrders.map { it.id }.toSet()
        val eligibleShoes = activeShoes.filter { it.orderId in eligibleOrderIds }
        val eligibleAsg = activeAsg.filter { it.orderId in eligibleOrderIds }

        val blockedQc = activeAsg.count { it.status == AssignmentStatus.PENDING_QC.name }
        val blockedRework = activeAsg.count { it.status == AssignmentStatus.REWORK.name }
        val blockedPayroll = payrolls.count { it.status != PayrollStatus.PAID.name && it.outstandingRp > 0L }

        return DryRunResetSummary(
            eligibleOrders = eligibleOrders.size,
            eligibleShoes = eligibleShoes.size,
            eligibleAssignments = eligibleAsg.size,
            blockedPendingQc = blockedQc,
            blockedRework = blockedRework,
            blockedUnpaidPayrolls = blockedPayroll
        )
    }

    suspend fun generateArchiveBatch(
        actor: PinAccount,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        photos: List<WorkPhoto>,
        earnings: List<TechnicianEarning>,
        payrolls: List<Payroll>
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat arsip dua bulanan."
            }
            val (periodLabel, startMonth, endMonth) = Formatters.currentBiMonthlyWindow()
            val dryRun = evaluateDryRunReset(orders, shoes, assignments, payrolls)
            val totalEarn = earnings.sumOf { it.amountRp }
            val totalPaid = payrolls.sumOf { it.totalPaidRp }
            val hashInput = "$periodLabel|${dryRun.eligibleOrders}|${dryRun.eligibleShoes}|${dryRun.eligibleAssignments}|$totalEarn|$totalPaid"
            val hash = Formatters.sha256Short(hashInput)
            val batchId = newId("arc")
            val now = System.currentTimeMillis()

            db.withTransaction {
                dao.upsertArchiveBatch(
                    ArchiveBatchEntity(
                        id = batchId,
                        periodLabel = periodLabel,
                        startMonth = startMonth,
                        endMonth = endMonth,
                        orderCount = dryRun.eligibleOrders.toLong(),
                        shoeCount = dryRun.eligibleShoes.toLong(),
                        assignmentCount = dryRun.eligibleAssignments.toLong(),
                        photoCount = photos.size.toLong(),
                        totalEarningsRp = totalEarn,
                        totalPaidRp = totalPaid,
                        payrollClear = dryRun.blockedUnpaidPayrolls == 0,
                        qcClear = dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0,
                        integrityHash = hash,
                        status = ArchiveStatus.GENERATED.name,
                        approvedById = null,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "ARCHIVE_GENERATED",
                    entityType = "archive_batches",
                    entityId = batchId,
                    details = "Batch arsip $periodLabel dibuat (hash: $hash)"
                )
            }
            batchId
        }
    }

    suspend fun verifyArchiveBatch(
        actor: PinAccount,
        batch: ArchiveBatch,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        payrolls: List<Payroll>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memverifikasi arsip."
            }
            val dryRun = evaluateDryRunReset(orders, shoes, assignments, payrolls)
            require(dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0) {
                "Verifikasi gagal: masih ada ${dryRun.blockedPendingQc} pending QC dan ${dryRun.blockedRework} rework aktif."
            }
            require(dryRun.blockedUnpaidPayrolls == 0) {
                "Verifikasi gagal: masih ada ${dryRun.blockedUnpaidPayrolls} payroll yang belum lunas."
            }
            val now = System.currentTimeMillis()
            db.withTransaction {
                dao.upsertArchiveBatch(
                    ArchiveBatchEntity(
                        id = batch.id,
                        periodLabel = batch.periodLabel,
                        startMonth = batch.startMonth,
                        endMonth = batch.endMonth,
                        orderCount = dryRun.eligibleOrders.toLong(),
                        shoeCount = dryRun.eligibleShoes.toLong(),
                        assignmentCount = dryRun.eligibleAssignments.toLong(),
                        photoCount = batch.photoCount,
                        totalEarningsRp = batch.totalEarningsRp,
                        totalPaidRp = batch.totalPaidRp,
                        payrollClear = true,
                        qcClear = true,
                        integrityHash = batch.integrityHash,
                        status = ArchiveStatus.VERIFIED.name,
                        approvedById = batch.approvedById,
                        createdAt = batch.createdAt,
                        updatedAt = now
                    )
                )
                repo.recordAudit(
                    actor = actor,
                    action = "ARCHIVE_VERIFIED",
                    entityType = "archive_batches",
                    entityId = batch.id,
                    details = "Arsip periode ${batch.periodLabel} lulus verifikasi integritas"
                )
            }
        }
    }

    suspend fun approveArchiveReset(actor: PinAccount, batch: ArchiveBatch): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(actor.appRole == AppRole.OWNER) {
                    "Hanya Owner yang dapat menyetujui (Approve) reset operasional."
                }
                require(batch.status == ArchiveStatus.VERIFIED.name) {
                    "Arsip harus diverifikasi terlebih dahulu sebelum disetujui Owner."
                }
                val now = System.currentTimeMillis()
                db.withTransaction {
                    dao.upsertArchiveBatch(
                        ArchiveBatchEntity(
                            id = batch.id,
                            periodLabel = batch.periodLabel,
                            startMonth = batch.startMonth,
                            endMonth = batch.endMonth,
                            orderCount = batch.orderCount,
                            shoeCount = batch.shoeCount,
                            assignmentCount = batch.assignmentCount,
                            photoCount = batch.photoCount,
                            totalEarningsRp = batch.totalEarningsRp,
                            totalPaidRp = batch.totalPaidRp,
                            payrollClear = batch.payrollClear,
                            qcClear = batch.qcClear,
                            integrityHash = batch.integrityHash,
                            status = ArchiveStatus.APPROVED.name,
                            approvedById = actor.id,
                            createdAt = batch.createdAt,
                            updatedAt = now
                        )
                    )
                    repo.recordAudit(
                        actor = actor,
                        action = "ARCHIVE_RESET_APPROVED",
                        entityType = "archive_batches",
                        entityId = batch.id,
                        details = "Owner menyetujui reset operasional untuk periode ${batch.periodLabel}"
                    )
                }
            }
        }

    suspend fun executeSafeOperationalReset(
        actor: PinAccount,
        batch: ArchiveBatch,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        payrolls: List<Payroll>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang berwenang mengeksekusi reset operasional."
            }
            require(batch.status == ArchiveStatus.APPROVED.name) {
                "Reset harus disetujui Owner terlebih dahulu."
            }
            val dryRun = evaluateDryRunReset(orders, shoes, assignments, payrolls)
            require(dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0 && dryRun.blockedUnpaidPayrolls == 0) {
                "Reset dibatalkan demi keamanan: masih ada QC/Rework/Payroll yang belum selesai."
            }

            val eligibleOrders = orders.filter { !it.archived && it.status == OrderStatus.COMPLETED.name }
            val eligibleOrderIds = eligibleOrders.map { it.id }.toSet()
            val eligibleShoes = shoes.filter { !it.archived && it.orderId in eligibleOrderIds }
            val eligibleAsg = assignments.filter { !it.archived && it.orderId in eligibleOrderIds }
            val now = System.currentTimeMillis()

            db.withTransaction {
                dao.upsertOrders(
                    eligibleOrders.map { o ->
                        com.example.data.local.OrderEntity(
                            id = o.id,
                            orderNumber = o.orderNumber,
                            customerName = o.customerName,
                            customerPhone = o.customerPhone,
                            notes = o.notes,
                            status = OrderStatus.ARCHIVED.name,
                            totalShoes = o.totalShoes,
                            archived = true,
                            archiveBatchId = batch.id,
                            deadlineMillis = o.deadlineMillis,
                            createdAt = o.createdAt,
                            updatedAt = now,
                            posSubtotalRp = o.posSubtotalRp,
                            expressFeeRp = o.expressFeeRp,
                            deliveryFeeRp = o.deliveryFeeRp,
                            discountRp = o.discountRp,
                            totalBillRp = o.totalBillRp,
                            downPaymentRp = o.downPaymentRp,
                            amountPaidRp = o.amountPaidRp,
                            paymentStatus = o.paymentStatus,
                            paymentMethod = o.paymentMethod,
                            orderSource = o.orderSource,
                            recognizedAtMillis = o.recognizedAtMillis
                        )
                    }
                )
                dao.upsertShoes(
                    eligibleShoes.map { s ->
                        com.example.data.local.ShoeEntity(
                            id = s.id,
                            orderId = s.orderId,
                            orderNumber = s.orderNumber,
                            shoeCode = s.shoeCode,
                            customerName = s.customerName,
                            brand = s.brand,
                            model = s.model,
                            color = s.color,
                            material = s.material,
                            serviceCode = s.serviceCode,
                            serviceName = s.serviceName,
                            templateId = s.templateId,
                            templateVersion = s.templateVersion,
                            initialConditionNotes = s.initialConditionNotes,
                            qrPayload = s.qrPayload,
                            status = ShoeStatus.ARCHIVED.name,
                            currentStageIndex = s.currentStageIndex,
                            totalStages = s.totalStages,
                            archived = true,
                            archiveBatchId = batch.id,
                            deadlineMillis = s.deadlineMillis,
                            createdAt = s.createdAt,
                            updatedAt = now,
                            serviceCatalogCode = s.serviceCatalogCode,
                            financialCategory = s.financialCategory,
                            posPriceRp = s.posPriceRp,
                            directMaterialCostRp = s.directMaterialCostRp,
                            recognizedRevenueAtMillis = s.recognizedRevenueAtMillis
                        )
                    }
                )
                dao.upsertAssignments(
                    eligibleAsg.map { a ->
                        com.example.data.local.WorkAssignmentEntity(
                            id = a.id,
                            orderId = a.orderId,
                            orderNumber = a.orderNumber,
                            shoeId = a.shoeId,
                            shoeCode = a.shoeCode,
                            shoeSummary = a.shoeSummary,
                            serviceCode = a.serviceCode,
                            serviceName = a.serviceName,
                            stageCode = a.stageCode,
                            stageName = a.stageName,
                            stageOrder = a.stageOrder,
                            requiredSkill = a.requiredSkill,
                            estimatedMinutes = a.estimatedMinutes,
                            wageSnapshotRp = a.wageSnapshotRp,
                            requireQc = a.requireQc,
                            requirePhotoBefore = a.requirePhotoBefore,
                            requirePhotoProcess = a.requirePhotoProcess,
                            requirePhotoAfter = a.requirePhotoAfter,
                            status = AssignmentStatus.ARCHIVED.name,
                            technicianId = a.technicianId,
                            technicianName = a.technicianName,
                            assignedToAccountId = a.assignedToAccountId,
                            workNotes = a.workNotes,
                            qcRejectionReason = a.qcRejectionReason,
                            reworkCount = a.reworkCount,
                            photoCount = a.photoCount,
                            archived = true,
                            archiveBatchId = batch.id,
                            deadlineMillis = a.deadlineMillis,
                            startedAtMillis = a.startedAtMillis,
                            completedAtMillis = a.completedAtMillis,
                            createdAt = a.createdAt,
                            updatedAt = now
                        )
                    }
                )

                dao.upsertArchiveBatch(
                    ArchiveBatchEntity(
                        id = batch.id,
                        periodLabel = batch.periodLabel,
                        startMonth = batch.startMonth,
                        endMonth = batch.endMonth,
                        orderCount = eligibleOrders.size.toLong(),
                        shoeCount = eligibleShoes.size.toLong(),
                        assignmentCount = eligibleAsg.size.toLong(),
                        photoCount = batch.photoCount,
                        totalEarningsRp = batch.totalEarningsRp,
                        totalPaidRp = batch.totalPaidRp,
                        payrollClear = true,
                        qcClear = true,
                        integrityHash = batch.integrityHash,
                        status = ArchiveStatus.RESET_EXECUTED.name,
                        approvedById = batch.approvedById,
                        createdAt = batch.createdAt,
                        updatedAt = now
                    )
                )

                dao.getSettingsOnce()?.let { cur ->
                    dao.upsertSettings(
                        cur.copy(
                            lastArchivePeriod = batch.periodLabel,
                            nextArchiveSchedule = Formatters.nextArchiveScheduleLabel(),
                            updatedAt = now
                        )
                    )
                }

                repo.recordAudit(
                    actor = actor,
                    action = "OPERATIONAL_RESET_EXECUTED",
                    entityType = "archive_batches",
                    entityId = batch.id,
                    details = "Reset operasional periode ${batch.periodLabel} selesai (${eligibleOrders.size} order diarsipkan). Data keuangan & audit tetap utuh."
                )
            }
            eligibleOrders.size
        }
    }
}
