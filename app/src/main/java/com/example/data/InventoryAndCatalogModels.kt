package com.example.data

import java.util.Locale

enum class InventoryMovementType(val labelId: String) {
    STOCK_IN("Stok Masuk"),
    STOCK_OUT_ORDER("Keluar Otomatis (Order)"),
    STOCK_OUT_MANUAL("Stok Keluar Manual"),
    REORDER_RESTOCK("Reorder / Restock"),
    ADJUSTMENT("Penyesuaian Stok");

    companion object {
        fun safeFrom(raw: String?): InventoryMovementType =
            entries.firstOrNull { it.name == raw } ?: STOCK_IN
    }
}

data class InventoryItem(
    val id: String,
    val skuCode: String,
    val name: String,
    val category: String,
    val unit: String = "pasang",
    val currentStock: Long = 0L,
    val reorderLevel: Long = 2L,
    val reorderTargetQty: Long = 5L,
    val unitCostRp: Long = 0L,
    val supplierName: String? = null,
    val notes: String? = null,
    val active: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isOutOfStock: Boolean get() = active && currentStock <= 0L
    val needsReorder: Boolean get() = active && currentStock <= reorderLevel
    val suggestedRestockQty: Long
        get() = (reorderTargetQty - currentStock).coerceAtLeast(reorderTargetQty.coerceAtLeast(1L))
}

data class InventoryMovement(
    val id: String,
    val itemId: String,
    val itemName: String,
    val movementType: String,
    val quantityDelta: Long,
    val stockBefore: Long,
    val stockAfter: Long,
    val unitCostRp: Long = 0L,
    val referenceOrderId: String? = null,
    val referenceOrderNumber: String? = null,
    val referenceShoeCode: String? = null,
    val notes: String? = null,
    val actorUid: String = "",
    val actorName: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val typeEnum: InventoryMovementType get() = InventoryMovementType.safeFrom(movementType)
}

object DefaultInventoryCatalog {
    const val INV_CUSTOM_SOLE_MUCKBOOTS = "INV_CUSTOM_SOLE_MUCKBOOTS"
    const val INV_CUSTOM_SOLE_VIBRAM = "INV_CUSTOM_SOLE_VIBRAM"
    const val INV_CUSTOM_SOLE_DREAMSTRIKE = "INV_CUSTOM_SOLE_DREAMSTRIKE"
    const val INV_CUSTOM_SOLE_AMPLIFOAM = "INV_CUSTOM_SOLE_AMPLIFOAM"
    const val INV_CUSTOM_SOLE_ORTUSEIGHT = "INV_CUSTOM_SOLE_ORTUSEIGHT"
    const val INV_CUSTOM_SOLE_CLOUDFOAM = "INV_CUSTOM_SOLE_CLOUDFOAM"
    const val INV_CUSTOM_SOLE_LOKAL = "INV_CUSTOM_SOLE_LOKAL"
    const val INV_CUSTOM_TAPAK = "INV_CUSTOM_TAPAK"
    const val INV_CUSTOM_KULIT_SAPI = "INV_CUSTOM_KULIT_SAPI"
    const val INV_CUSTOM_KULIT_DOMBA = "INV_CUSTOM_KULIT_DOMBA"
    const val INV_TALI_SEPATU = "INV_TALI_SEPATU"
    const val INV_STROBEL = "INV_STROBEL"
    const val INV_INSOLE = "INV_INSOLE"

    val items: List<InventoryItem> = listOf(
        InventoryItem(INV_CUSTOM_SOLE_MUCKBOOTS, INV_CUSTOM_SOLE_MUCKBOOTS, "Custom Sole - Muckboots", "Custom Sole", "pasang", 0L, 2L, 5L, 130_000L),
        InventoryItem(INV_CUSTOM_SOLE_VIBRAM, INV_CUSTOM_SOLE_VIBRAM, "Custom Sole - Vibram", "Custom Sole", "pasang", 0L, 2L, 6L, 210_000L),
        InventoryItem(INV_CUSTOM_SOLE_DREAMSTRIKE, INV_CUSTOM_SOLE_DREAMSTRIKE, "Custom Sole - Dreamstrike", "Custom Sole", "pasang", 0L, 2L, 5L, 145_000L),
        InventoryItem(INV_CUSTOM_SOLE_AMPLIFOAM, INV_CUSTOM_SOLE_AMPLIFOAM, "Custom Sole - Amplifoam", "Custom Sole", "pasang", 0L, 2L, 5L, 125_000L),
        InventoryItem(INV_CUSTOM_SOLE_ORTUSEIGHT, INV_CUSTOM_SOLE_ORTUSEIGHT, "Custom Sole - Ortuseight", "Custom Sole", "pasang", 0L, 2L, 5L, 110_000L),
        InventoryItem(INV_CUSTOM_SOLE_CLOUDFOAM, INV_CUSTOM_SOLE_CLOUDFOAM, "Custom Sole - Cloudfoam", "Custom Sole", "pasang", 0L, 2L, 5L, 120_000L),
        InventoryItem(INV_CUSTOM_SOLE_LOKAL, INV_CUSTOM_SOLE_LOKAL, "Custom Sole - Lokal", "Custom Sole", "pasang", 0L, 3L, 8L, 80_000L),
        InventoryItem(INV_CUSTOM_TAPAK, INV_CUSTOM_TAPAK, "Custom Tapak", "Custom Sole", "pasang", 0L, 3L, 8L, 65_000L),
        InventoryItem(INV_CUSTOM_KULIT_SAPI, INV_CUSTOM_KULIT_SAPI, "Custom Kulit - Sapi", "Custom Kulit", "lembar", 0L, 2L, 5L, 95_000L),
        InventoryItem(INV_CUSTOM_KULIT_DOMBA, INV_CUSTOM_KULIT_DOMBA, "Custom Kulit - Domba", "Custom Kulit", "lembar", 0L, 2L, 5L, 110_000L),
        InventoryItem(INV_TALI_SEPATU, INV_TALI_SEPATU, "Tali Sepatu", "Komponen & Aksesoris", "pasang", 0L, 5L, 15L, 10_000L),
        InventoryItem(INV_STROBEL, INV_STROBEL, "Strobel", "Komponen & Aksesoris", "pasang", 0L, 5L, 15L, 15_000L),
        InventoryItem(INV_INSOLE, INV_INSOLE, "Insole", "Komponen & Aksesoris", "pasang", 0L, 5L, 15L, 20_000L)
    )

    fun findById(id: String?): InventoryItem? =
        if (id.isNullOrBlank()) null else items.firstOrNull { it.id == id || it.skuCode == id }

    fun sanitizeCode(raw: String, prefix: String): String {
        val cleaned = raw.trim().uppercase(Locale.US)
            .replace(Regex("[^A-Z0-9]+"), "_")
            .trim('_')
            .take(48)
        return if (cleaned.isBlank()) "${prefix}_${System.currentTimeMillis() % 100000}" else "${prefix}_$cleaned"
    }
}

object CatalogInventoryResolver {
    fun mergeCatalogItems(cloudItems: List<MasterServiceItem>): List<MasterServiceItem> {
        val merged = linkedMapOf<String, MasterServiceItem>()
        ReShoesMasterCatalog.items.forEachIndexed { idx, item ->
            merged[item.catalogCode] = item.copy(sortOrder = if (item.sortOrder > 0) item.sortOrder else idx + 1)
        }
        cloudItems.forEach { cloud ->
            merged[cloud.catalogCode] = cloud
        }
        return merged.values
            .sortedWith(compareBy<MasterServiceItem> { it.sortOrder }.thenBy { it.displayName })
    }

    fun mergeInventoryItems(cloudItems: List<InventoryItem>): List<InventoryItem> {
        val merged = linkedMapOf<String, InventoryItem>()
        DefaultInventoryCatalog.items.forEach { item ->
            merged[item.id] = item
        }
        cloudItems.forEach { cloud ->
            merged[cloud.id] = cloud
        }
        return merged.values.toList()
    }

    /**
     * Resolves the linked Inventory item ID for a shoe input:
     * 1. Explicit linkedInventoryItemId on NewShoeInput (set when picking a catalog item or manual inventory material)
     * 2. Catalog item lookup by serviceCatalogCode
     * 3. Fallback name matching (e.g., manual service naming "Vibram", "Muckboots", "Kulit Sapi", etc.)
     */
    fun resolveInventoryItemIdForShoe(
        shoe: NewShoeInput,
        catalogItems: List<MasterServiceItem>
    ): String? {
        if (!shoe.linkedInventoryItemId.isNullOrBlank()) {
            return shoe.linkedInventoryItemId
        }
        val fromCatalog = catalogItems.firstOrNull { it.catalogCode == shoe.serviceCatalogCode }?.linkedInventoryItemId
        if (!fromCatalog.isNullOrBlank()) {
            return fromCatalog
        }
        val normalized = "${shoe.serviceCatalogCode} ${shoe.catalogDisplayName}".lowercase(Locale.US)
        return when {
            normalized.contains("muckboots") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_MUCKBOOTS
            normalized.contains("vibram") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_VIBRAM
            normalized.contains("dreamstrike") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_DREAMSTRIKE
            normalized.contains("amplifoam") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_AMPLIFOAM
            normalized.contains("ortuseight") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_ORTUSEIGHT
            normalized.contains("cloudfoam") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_CLOUDFOAM
            normalized.contains("custom sole") && normalized.contains("lokal") -> DefaultInventoryCatalog.INV_CUSTOM_SOLE_LOKAL
            normalized.contains("custom tapak") -> DefaultInventoryCatalog.INV_CUSTOM_TAPAK
            normalized.contains("kulit") && normalized.contains("sapi") -> DefaultInventoryCatalog.INV_CUSTOM_KULIT_SAPI
            normalized.contains("kulit") && normalized.contains("domba") -> DefaultInventoryCatalog.INV_CUSTOM_KULIT_DOMBA
            else -> null
        }
    }

    /**
     * Aggregates total inventory deduction quantities per inventoryItemId for an order's shoe list.
     */
    fun aggregateOrderInventoryDeductions(
        shoes: List<NewShoeInput>,
        catalogItems: List<MasterServiceItem>
    ): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        shoes.forEach { shoe ->
            val invId = resolveInventoryItemIdForShoe(shoe, catalogItems)
            if (!invId.isNullOrBlank()) {
                val qty = shoe.inventoryUsageQty.coerceAtLeast(1)
                result[invId] = (result[invId] ?: 0) + qty
            }
        }
        return result
    }
}
