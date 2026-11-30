package com.example.data

enum class FinancialCategory(val labelId: String, val shortLabel: String) {
    BASIC_CLEANING("Cleaning Dasar", "Basic Clean"),
    DEEP_CLEANING("Deep Cleaning & Khusus", "Deep Clean"),
    SPECIALTY_MATERIAL_CARE("Perawatan Material Khusus", "Material Care"),
    RESTORATION_RECOLORING("Restorasi & Recoloring", "Restorasi"),
    REPAIR_STRUCTURAL("Perbaikan & Struktural", "Repair"),
    CUSTOM_ARTWORK("Custom & Artwork", "Custom Art"),
    ADDON_TREATMENTS("Add-on & Proteksi", "Add-on"),
    EXPRESS_PRIORITY_FEES("Biaya Express & Prioritas", "Express"),
    PICKUP_DELIVERY_FEES("Biaya Antar-Jemput", "Antar-Jemput"),
    OTHER_OPERATIONAL_REVENUE("Pendapatan Operasional Lainnya", "Lainnya");

    companion object {
        fun safeFrom(raw: String?): FinancialCategory =
            entries.firstOrNull { it.name == raw } ?: DEEP_CLEANING
    }
}

enum class OrderPaymentStatus(val labelId: String) {
    UNPAID("Belum Bayar"),
    DP("DP / Sebagian"),
    PAID("Lunas");

    companion object {
        fun safeFrom(raw: String?): OrderPaymentStatus =
            entries.firstOrNull { it.name == raw } ?: UNPAID
    }
}

enum class OrderSource(val labelId: String) {
    POS_COUNTER("POS Counter"),
    WHATSAPP("WhatsApp / Online"),
    B2B("B2B / Korporat"),
    RESELLER("Reseller / Partner");

    companion object {
        fun safeFrom(raw: String?): OrderSource =
            entries.firstOrNull { it.name == raw } ?: POS_COUNTER
    }
}

enum class OpexStatus(val labelId: String) {
    DRAFT("Draft"),
    APPROVED("Disetujui"),
    REJECTED("Ditolak");

    companion object {
        fun safeFrom(raw: String?): OpexStatus =
            entries.firstOrNull { it.name == raw } ?: APPROVED
    }
}

enum class OtherFinancialType(val labelId: String) {
    OTHER_INCOME("Pendapatan Lainnya"),
    OTHER_EXPENSE("Beban Lainnya (Bank/Bunga)"),
    TAX_EXPENSE("Pajak Penghasilan");

    companion object {
        fun safeFrom(raw: String?): OtherFinancialType =
            entries.firstOrNull { it.name == raw } ?: OTHER_EXPENSE
    }
}

enum class OpexCategoryCode(val code: String, val labelId: String, val examples: String) {
    RENT_UTILITIES("RENT_UTILITIES", "Sewa & Utilitas", "Sewa ruko, listrik, air, internet, keamanan, sampah"),
    NON_TECH_PAYROLL("NON_TECH_PAYROLL", "Gaji & Tunjangan Non-Teknisi", "Gaji kasir, admin, CS, kurir, supervisor non-piece-rate"),
    MARKETING_PROMO("MARKETING_PROMO", "Marketing & Promosi", "Meta/TikTok/Google Ads, KOL, voucher, brosur"),
    ADMIN_OFFICE("ADMIN_OFFICE", "Administrasi & Kantor", "ATK, cetak nota, biaya bank/QRIS, legal, akuntansi"),
    EQUIPMENT_MAINTENANCE("EQUIPMENT_MAINTENANCE", "Pemeliharaan Peralatan", "Servis UV box, pengering, kompresor, airbrush"),
    PACKAGING_CONSUMABLES("PACKAGING_CONSUMABLES", "Packaging & Perlengkapan", "Paper bag, box, tag sepatu, silica gel, lakban"),
    DELIVERY_TRANSPORT("DELIVERY_TRANSPORT", "Transportasi & Antar-Jemput", "BBM, parkir, kurir pihak ketiga, tol"),
    SOFTWARE_TECH("SOFTWARE_TECH", "Software & Teknologi", "Langganan POS, cloud, domain, WA bisnis"),
    MISCELLANEOUS_OPEX("MISCELLANEOUS_OPEX", "Operasional Lainnya", "Konsumsi tim, kebersihan toko, perlengkapan darurat"),
    DEPRECIATION_AMORTIZATION("DEPRECIATION_AMORTIZATION", "Depresiasi & Amortisasi", "Penyusutan mesin, renovasi & aset tetap");

    companion object {
        fun safeFrom(raw: String?): OpexCategoryCode =
            entries.firstOrNull { it.code == raw || it.name == raw } ?: MISCELLANEOUS_OPEX
    }
}

enum class FinancialPeriodFilter(val labelId: String) {
    TODAY("Hari Ini"),
    YESTERDAY("Kemarin"),
    THIS_WEEK("Minggu Ini"),
    THIS_MONTH("Bulan Ini"),
    LAST_MONTH("Bulan Lalu"),
    THIS_QUARTER("Kuartal Ini"),
    THIS_YEAR("Tahun Ini"),
    CUSTOM("Kustom")
}

enum class OwnerFinancialReportType(val titleId: String, val subtitleId: String) {
    PNL_MONTHLY("Laporan Laba Rugi (Bulanan / Periode)", "Pendapatan diakui, biaya bahan, upah teknisi, OPEX & laba bersih"),
    PNL_ANNUAL("Laporan Laba Rugi Tahunan", "Rekapitulasi performa keuangan tahun berjalan vs periode sebelumnya"),
    DAILY_OPERATION("Laporan Operasional Harian", "Order baru, pasang sepatu, pendapatan diakui & kontribusi harian"),
    OPEX_DETAIL("Laporan Pengeluaran Operasional (OPEX)", "Rincian biaya operasional per kategori, status & rasio OPEX"),
    SERVICE_PROFITABILITY("Laporan Profitabilitas Layanan", "Kontribusi margin per layanan, kuadran performa & rekomendasi harga"),
    FINANCIAL_PERFORMANCE("Laporan Kinerja & Target Keuangan", "Pencapaian terhadap target Owner, efisiensi unit & kesehatan margin"),
    OWNER_EXECUTIVE_SUMMARY("Ringkasan Eksekutif Owner & Analisis AI", "KPI inti, narasi eksekutif, risiko bisnis & rencana aksi prioritas")
}

data class MasterServiceItem(
    val catalogCode: String,
    val displayName: String,
    val groupName: String,
    val financialCategory: FinancialCategory,
    val workshopServiceCode: ServiceCode,
    val defaultPosPriceRp: Long,
    val defaultDirectMaterialCostRp: Long,
    val isAddon: Boolean = false,
    val linkedInventoryItemId: String? = null,
    val inventoryUsageQty: Int = if (linkedInventoryItemId != null) 1 else 0,
    val active: Boolean = true,
    val sortOrder: Int = 0
)

object ReShoesMasterCatalog {
    val catalogGroupNames: List<String> = listOf(
        "Deep Clean & Care",
        "Reglue & Repair",
        "Custom Sole & Kulit",
        "Paket, Add-On & B2B"
    )

    val items: List<MasterServiceItem> = listOf(
        // 1. Deep Clean & Care
        MasterServiceItem("DEEP_CLEAN_WARNA_REDUP", "Deep Clean - Sepatu Warna Redup", "Deep Clean & Care", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 65_000L, 10_000L, sortOrder = 1),
        MasterServiceItem("DEEP_CLEAN_COLOURFUL", "Deep Clean - Colourful", "Deep Clean & Care", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 70_000L, 11_000L, sortOrder = 2),
        MasterServiceItem("DEEP_CLEAN_WHITE_MESH", "Deep Clean - White Mesh", "Deep Clean & Care", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 80_000L, 14_000L, sortOrder = 3),
        MasterServiceItem("DEEP_CLEAN_WHITE_CANVAS", "Deep Clean - White Canvas", "Deep Clean & Care", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 80_000L, 14_000L, sortOrder = 4),
        MasterServiceItem("DEEP_CLEAN_WHITE_LEATHER", "Deep Clean - White Leather", "Deep Clean & Care", FinancialCategory.SPECIALTY_MATERIAL_CARE, ServiceCode.DEEP_CLEAN, 85_000L, 16_000L, sortOrder = 5),
        MasterServiceItem("DEEP_CLEAN_BOOTS", "Deep Clean - Boots", "Deep Clean & Care", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 95_000L, 16_000L, sortOrder = 6),
        MasterServiceItem("UNYELLOWING", "Unyellowing", "Deep Clean & Care", FinancialCategory.RESTORATION_RECOLORING, ServiceCode.UNYELLOWING, 90_000L, 22_000L, sortOrder = 7),
        MasterServiceItem("REPAINT", "Repaint", "Deep Clean & Care", FinancialCategory.RESTORATION_RECOLORING, ServiceCode.REPAINT, 150_000L, 35_000L, sortOrder = 8),

        // 2. Reglue & Repair
        MasterServiceItem("REGLUE_TOTAL", "Reglue Total", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 125_000L, 26_000L, sortOrder = 9),
        MasterServiceItem("REGLUE_MINOR", "Reglue Minor", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 65_000L, 12_000L, sortOrder = 10),
        MasterServiceItem("REGLUE_VULCANIZED", "Reglue Vulcanized", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 110_000L, 22_000L, sortOrder = 11),
        MasterServiceItem("REGLUE_TAPAK", "Reglue Tapak", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 85_000L, 18_000L, sortOrder = 12),
        MasterServiceItem("REGLUE_2_LAYER", "Reglue 2 Layer", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 100_000L, 20_000L, sortOrder = 13),
        MasterServiceItem("REGLUE_3_LAYER", "Reglue 3 Layer", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 120_000L, 25_000L, sortOrder = 14),
        MasterServiceItem("REGLUE_4_LAYER", "Reglue 4 Layer", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 145_000L, 32_000L, sortOrder = 15),
        MasterServiceItem("REGLUE_TAPAK_SENDAL", "Reglue Tapak Sendal", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.REGLUE, 60_000L, 12_000L, sortOrder = 16),
        MasterServiceItem("SWAP_SOLE", "Swap Sole", "Reglue & Repair", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 250_000L, 85_000L, sortOrder = 17),

        // 3. Custom Sole & Kulit (Auto-linked to Inventory SKUs)
        MasterServiceItem("CUSTOM_SOLE_MUCKBOOTS", "Custom Sole - Muckboots", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 320_000L, 130_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_MUCKBOOTS, inventoryUsageQty = 1, sortOrder = 18),
        MasterServiceItem("CUSTOM_SOLE_VIBRAM", "Custom Sole - Vibram", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 450_000L, 210_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_VIBRAM, inventoryUsageQty = 1, sortOrder = 19),
        MasterServiceItem("CUSTOM_SOLE_DREAMSTRIKE", "Custom Sole - Dreamstrike", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 340_000L, 145_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_DREAMSTRIKE, inventoryUsageQty = 1, sortOrder = 20),
        MasterServiceItem("CUSTOM_SOLE_AMPLIFOAM", "Custom Sole - Amplifoam", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 310_000L, 125_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_AMPLIFOAM, inventoryUsageQty = 1, sortOrder = 21),
        MasterServiceItem("CUSTOM_SOLE_ORTUSEIGHT", "Custom Sole - Ortuseight", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 280_000L, 110_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_ORTUSEIGHT, inventoryUsageQty = 1, sortOrder = 22),
        MasterServiceItem("CUSTOM_SOLE_CLOUDFOAM", "Custom Sole - Cloudfoam", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 300_000L, 120_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_CLOUDFOAM, inventoryUsageQty = 1, sortOrder = 23),
        MasterServiceItem("CUSTOM_SOLE_LOKAL", "Custom Sole - Lokal", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 220_000L, 80_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_SOLE_LOKAL, inventoryUsageQty = 1, sortOrder = 24),
        MasterServiceItem("CUSTOM_TAPAK", "Custom Tapak", "Custom Sole & Kulit", FinancialCategory.REPAIR_STRUCTURAL, ServiceCode.SWAP_SOLE, 185_000L, 65_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_TAPAK, inventoryUsageQty = 1, sortOrder = 25),
        MasterServiceItem("CUSTOM_KULIT_SAPI", "Custom Kulit - Sapi", "Custom Sole & Kulit", FinancialCategory.CUSTOM_ARTWORK, ServiceCode.REGLUE, 260_000L, 95_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_KULIT_SAPI, inventoryUsageQty = 1, sortOrder = 26),
        MasterServiceItem("CUSTOM_KULIT_DOMBA", "Custom Kulit - Domba", "Custom Sole & Kulit", FinancialCategory.CUSTOM_ARTWORK, ServiceCode.REGLUE, 290_000L, 110_000L, linkedInventoryItemId = DefaultInventoryCatalog.INV_CUSTOM_KULIT_DOMBA, inventoryUsageQty = 1, sortOrder = 27),

        // 4. Paket, Add-On & B2B
        MasterServiceItem("PICKUP_DELIVERY", "Pickup and Delivery", "Paket, Add-On & B2B", FinancialCategory.PICKUP_DELIVERY_FEES, ServiceCode.DEEP_CLEAN, 25_000L, 0L, isAddon = true, sortOrder = 28),
        MasterServiceItem("EXPRESS_SURCHARGE", "Express Surcharge", "Paket, Add-On & B2B", FinancialCategory.EXPRESS_PRIORITY_FEES, ServiceCode.DEEP_CLEAN, 35_000L, 0L, isAddon = true, sortOrder = 29),
        MasterServiceItem("CLEANING_MEMBERSHIP_4X", "Cleaning Membership (4 kunjungan/bulan)", "Paket, Add-On & B2B", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 220_000L, 40_000L, sortOrder = 30),
        MasterServiceItem("MULTI_PAIR_PACKAGE_3X", "Multi-Pair Package (3 pasang)", "Paket, Add-On & B2B", FinancialCategory.DEEP_CLEANING, ServiceCode.DEEP_CLEAN, 180_000L, 32_000L, sortOrder = 31),
        MasterServiceItem("PERIODIC_MAINTENANCE", "Periodic Maintenance", "Paket, Add-On & B2B", FinancialCategory.SPECIALTY_MATERIAL_CARE, ServiceCode.DEEP_CLEAN, 95_000L, 18_000L, sortOrder = 32),
        MasterServiceItem("B2B_SHOE_CARE", "B2B Shoe Care (kontrak)", "Paket, Add-On & B2B", FinancialCategory.OTHER_OPERATIONAL_REVENUE, ServiceCode.DEEP_CLEAN, 500_000L, 90_000L, sortOrder = 33),
        MasterServiceItem("RESELLER_KEMITRAAN", "Reseller / Kemitraan Komunitas", "Paket, Add-On & B2B", FinancialCategory.OTHER_OPERATIONAL_REVENUE, ServiceCode.DEEP_CLEAN, 150_000L, 25_000L, sortOrder = 34),
        MasterServiceItem("SALE_SHOE_CARE_KIT", "Sale of Shoe Care Product (Kit)", "Paket, Add-On & B2B", FinancialCategory.ADDON_TREATMENTS, ServiceCode.DEEP_CLEAN, 125_000L, 55_000L, isAddon = true, sortOrder = 35)
    )

    fun findByCode(code: String?): MasterServiceItem? =
        if (code.isNullOrBlank()) null else items.firstOrNull { it.catalogCode == code }

    fun defaultForServiceCode(serviceCode: ServiceCode): MasterServiceItem = when (serviceCode) {
        ServiceCode.DEEP_CLEAN -> findByCode("DEEP_CLEAN_WARNA_REDUP") ?: items.first()
        ServiceCode.REGLUE -> findByCode("REGLUE_TOTAL") ?: items.first()
        ServiceCode.REPAINT -> findByCode("REPAINT") ?: items.first()
        ServiceCode.UNYELLOWING -> findByCode("UNYELLOWING") ?: items.first()
        ServiceCode.SWAP_SOLE -> findByCode("SWAP_SOLE") ?: items.first()
    }
}

data class OwnerExpenseCategory(
    val code: String,
    val name: String,
    val description: String,
    val active: Boolean = true,
    val sortOrder: Int = 0
)

data class OperatingExpense(
    val id: String = "",
    val expenseDateMillis: Long = System.currentTimeMillis(),
    val categoryCode: String = OpexCategoryCode.RENT_UTILITIES.code,
    val categoryName: String = OpexCategoryCode.RENT_UTILITIES.labelId,
    val title: String = "",
    val description: String? = null,
    val amountRp: Long = 0L,
    val paymentMethod: String = "Transfer Bank",
    val vendorName: String? = null,
    val paymentAccount: String? = null,
    val receiptImageBase64: String? = null,
    val status: String = OpexStatus.APPROVED.name,
    val createdById: String = "",
    val createdByName: String = "",
    val approvedById: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val opexStatus: OpexStatus get() = OpexStatus.safeFrom(status)
}

data class OwnerFinancialTarget(
    val id: String = "target_default",
    val periodLabel: String = "DEFAULT",
    val targetMonthlyRevenueRp: Long = 25_000_000L,
    val targetContributionMarginPct: Double = 55.0,
    val targetOperatingProfitMarginPct: Double = 30.0,
    val maxOpexRatioPct: Double = 25.0,
    val updatedById: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class FinancialPeriodSnapshot(
    val id: String = "",
    val periodLabel: String = "",
    val periodStartMillis: Long = 0L,
    val periodEndMillis: Long = 0L,
    val recognizedRevenueRp: Long = 0L,
    val directMaterialCostRp: Long = 0L,
    val approvedTechnicianWagesRp: Long = 0L,
    val contributionProfitRp: Long = 0L,
    val totalOpexRp: Long = 0L,
    val operatingProfitRp: Long = 0L,
    val otherIncomeRp: Long = 0L,
    val otherExpenseRp: Long = 0L,
    val taxExpenseRp: Long = 0L,
    val netProfitRp: Long = 0L,
    val totalOrdersCount: Int = 0,
    val totalPairsCount: Int = 0,
    val lockedById: String = "",
    val lockedByName: String = "",
    val lockedAtMillis: Long = System.currentTimeMillis()
)

data class OtherFinancialEntry(
    val id: String = "",
    val entryDateMillis: Long = System.currentTimeMillis(),
    val entryType: String = OtherFinancialType.OTHER_EXPENSE.name,
    val title: String = "",
    val notes: String? = null,
    val amountRp: Long = 0L,
    val createdById: String = "",
    val createdByName: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val typeEnum: OtherFinancialType get() = OtherFinancialType.safeFrom(entryType)
}
