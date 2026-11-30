package com.example

import com.example.data.CatalogInventoryResolver
import com.example.data.DefaultInventoryCatalog
import com.example.data.FinancialCategory
import com.example.data.InventoryItem
import com.example.data.MasterServiceItem
import com.example.data.NewShoeInput
import com.example.data.ReShoesMasterCatalog
import com.example.data.ServiceCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogAndInventoryLogicTest {

    @Test
    fun masterCatalog_containsAll35RequestedServicesVerbatim() {
        val expectedServices = listOf(
            "Deep Clean - Sepatu Warna Redup",
            "Deep Clean - Colourful",
            "Deep Clean - White Mesh",
            "Deep Clean - White Canvas",
            "Deep Clean - White Leather",
            "Deep Clean - Boots",
            "Unyellowing",
            "Reglue Total",
            "Reglue Minor",
            "Reglue Vulcanized",
            "Reglue Tapak",
            "Reglue 2 Layer",
            "Reglue 3 Layer",
            "Reglue 4 Layer",
            "Repaint",
            "Swap Sole",
            "Pickup and Delivery",
            "Express Surcharge",
            "Cleaning Membership (4 kunjungan/bulan)",
            "Multi-Pair Package (3 pasang)",
            "Periodic Maintenance",
            "B2B Shoe Care (kontrak)",
            "Reseller / Kemitraan Komunitas",
            "Sale of Shoe Care Product (Kit)",
            "Custom Sole - Muckboots",
            "Custom Sole - Vibram",
            "Custom Sole - Dreamstrike",
            "Custom Sole - Amplifoam",
            "Custom Sole - Ortuseight",
            "Custom Sole - Cloudfoam",
            "Custom Sole - Lokal",
            "Custom Tapak",
            "Custom Kulit - Sapi",
            "Custom Kulit - Domba",
            "Reglue Tapak Sendal"
        )

        val actualNames = ReShoesMasterCatalog.items.map { it.displayName }
        assertEquals(35, actualNames.size)
        expectedServices.forEach { expected ->
            assertTrue("Missing catalog service: $expected", expected in actualNames)
        }
    }

    @Test
    fun defaultInventory_containsAll13RequestedItemsVerbatim() {
        val expectedItems = listOf(
            "Custom Sole - Muckboots",
            "Custom Sole - Vibram",
            "Custom Sole - Dreamstrike",
            "Custom Sole - Amplifoam",
            "Custom Sole - Ortuseight",
            "Custom Sole - Cloudfoam",
            "Custom Sole - Lokal",
            "Custom Tapak",
            "Custom Kulit - Sapi",
            "Custom Kulit - Domba",
            "Tali Sepatu",
            "Strobel",
            "Insole"
        )

        val actualNames = DefaultInventoryCatalog.items.map { it.name }
        assertEquals(13, actualNames.size)
        expectedItems.forEach { expected ->
            assertTrue("Missing inventory item: $expected", expected in actualNames)
        }
    }

    @Test
    fun mergeCatalogItems_appliesManualMaterialCostOverrideForReglueMinor() {
        val baseReglueMinor = ReShoesMasterCatalog.items.first { it.displayName == "Reglue Minor" }
        val customOverride = baseReglueMinor.copy(
            defaultPosPriceRp = 55_000L,
            defaultDirectMaterialCostRp = 14_500L
        )
        val merged = CatalogInventoryResolver.mergeCatalogItems(listOf(customOverride))
        val updated = merged.first { it.catalogCode == baseReglueMinor.catalogCode }

        assertEquals(55_000L, updated.defaultPosPriceRp)
        assertEquals(14_500L, updated.defaultDirectMaterialCostRp)
        assertEquals(35, merged.size)
    }

    @Test
    fun aggregateOrderInventoryDeductions_autoDeductsVibramAndManualItems() {
        val vibramCatalog = ReShoesMasterCatalog.items.first { it.displayName == "Custom Sole - Vibram" }
        val shoes = listOf(
            NewShoeInput(
                brand = "Salomon",
                model = "XT-6",
                color = "Black",
                material = "Mesh",
                serviceCode = vibramCatalog.workshopServiceCode,
                initialConditionNotes = "",
                serviceCatalogCode = vibramCatalog.catalogCode,
                catalogDisplayName = vibramCatalog.displayName,
                financialCategory = vibramCatalog.financialCategory,
                posPriceRp = vibramCatalog.defaultPosPriceRp,
                directMaterialCostRp = vibramCatalog.defaultDirectMaterialCostRp
            ),
            NewShoeInput(
                brand = "Hoka",
                model = "Speedgoat",
                color = "Blue",
                material = "Mesh",
                serviceCode = ServiceCode.SWAP_SOLE,
                initialConditionNotes = "",
                serviceCatalogCode = "MANUAL_2",
                catalogDisplayName = "Ganti Sol Vibram Trail",
                financialCategory = FinancialCategory.REPAIR_STRUCTURAL,
                posPriceRp = 380_000L,
                directMaterialCostRp = 160_000L
            ),
            NewShoeInput(
                brand = "Nike",
                model = "AF1",
                color = "White",
                material = "Leather",
                serviceCode = ServiceCode.DEEP_CLEAN,
                initialConditionNotes = "",
                serviceCatalogCode = "DC_WHITE_LEATHER",
                catalogDisplayName = "Deep Clean - White Leather",
                financialCategory = FinancialCategory.DEEP_CLEANING,
                posPriceRp = 50_000L,
                directMaterialCostRp = 10_000L,
                linkedInventoryItemId = "INV_TALI_SEPATU",
                inventoryUsageQty = 1
            )
        )

        val deductions = CatalogInventoryResolver.aggregateOrderInventoryDeductions(
            shoes = shoes,
            catalogItems = ReShoesMasterCatalog.items
        )

        assertEquals(2, deductions["INV_CUSTOM_SOLE_VIBRAM"])
        assertEquals(1, deductions["INV_TALI_SEPATU"])
        assertEquals(2, deductions.size)
    }

    @Test
    fun inventoryReorderCalculations_identifyLowStockOutOfStockAndSuggestedRestock() {
        val safeItem = InventoryItem(
            id = "INV_1",
            skuCode = "SKU-1",
            name = "Custom Sole - Vibram",
            category = "Custom Sole",
            unit = "pasang",
            currentStock = 8L,
            reorderLevel = 3L,
            reorderTargetQty = 10L
        )
        val lowItem = safeItem.copy(currentStock = 3L)
        val emptyItem = safeItem.copy(currentStock = 0L)

        assertFalse(safeItem.needsReorder)
        assertFalse(safeItem.isOutOfStock)

        assertTrue(lowItem.needsReorder)
        assertFalse(lowItem.isOutOfStock)
        assertEquals(10L, lowItem.suggestedRestockQty)

        assertTrue(emptyItem.needsReorder)
        assertTrue(emptyItem.isOutOfStock)
        assertEquals(10L, emptyItem.suggestedRestockQty)
    }
}
