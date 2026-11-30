package com.example.data.remote

import com.example.data.AppRole
import com.example.data.DefaultInventoryCatalog
import com.example.data.InventoryItem
import com.example.data.InventoryMovement
import com.example.data.InventoryMovementType
import com.example.data.MasterServiceItem
import com.example.data.PinAccount
import com.example.util.Formatters
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Cloud-first Firestore writes for customizable Master Service Catalog
 * (manual POS pricing, manual direct material cost per service, inventory SKU linking)
 * and Workshop Inventory (manual stock-in, manual stock-out, reorder restock, item CRUD).
 */
class FirestoreInventoryAndCatalogWrites(
    private val central: FirestoreCentralRepository
) {
    private val db = central.firestore
    private val auth = central.auth

    private fun compactMap(vararg pairs: Pair<String, Any?>): Map<String, Any> =
        buildMap {
            for ((k, v) in pairs) {
                if (v != null) put(k, v)
            }
        }

    suspend fun saveCatalogItem(
        actor: PinAccount,
        item: MasterServiceItem,
        isNew: Boolean
    ): Result<MasterServiceItem> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang berwenang mengatur katalog layanan."
            }
            val cleanName = item.displayName.trim().take(100)
            require(cleanName.length >= 2) { "Nama layanan minimal 2 karakter." }

            val cleanCode = item.catalogCode.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(64)
                .ifBlank { DefaultInventoryCatalog.sanitizeCode(cleanName, "SVC") }

            val cleanGroup = item.groupName.trim().ifBlank { "Deep Clean & Care" }.take(80)
            val cleanLinkedInv = item.linkedInventoryItemId?.trim()?.take(80)?.ifBlank { null }
            val usageQty = if (cleanLinkedInv != null) item.inventoryUsageQty.coerceIn(1, 100) else 0
            val priceRp = item.defaultPosPriceRp.coerceIn(0L, 100_000_000L)
            val materialRp = item.defaultDirectMaterialCostRp.coerceIn(0L, 100_000_000L)
            val sortOrder = item.sortOrder.coerceIn(0, 10_000)

            val docRef = db.collection("service_catalog_items").document(cleanCode)
            db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (snap.exists()) {
                    tx.update(
                        docRef,
                        buildMap<String, Any?> {
                            put("displayName", cleanName)
                            put("groupName", cleanGroup)
                            put("financialCategory", item.financialCategory.name)
                            put("workshopServiceCode", item.workshopServiceCode.name)
                            put("defaultPosPriceRp", priceRp)
                            put("defaultDirectMaterialCostRp", materialRp)
                            put("linkedInventoryItemId", cleanLinkedInv)
                            put("inventoryUsageQty", usageQty.toLong())
                            put("isAddon", item.isAddon)
                            put("active", item.active)
                            put("sortOrder", sortOrder.toLong())
                            put("updatedByUid", uid)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    )
                } else {
                    tx.set(
                        docRef,
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "catalogCode" to cleanCode,
                            "displayName" to cleanName,
                            "groupName" to cleanGroup,
                            "financialCategory" to item.financialCategory.name,
                            "workshopServiceCode" to item.workshopServiceCode.name,
                            "defaultPosPriceRp" to priceRp,
                            "defaultDirectMaterialCostRp" to materialRp,
                            "linkedInventoryItemId" to cleanLinkedInv,
                            "inventoryUsageQty" to usageQty.toLong(),
                            "isAddon" to item.isAddon,
                            "active" to item.active,
                            "sortOrder" to sortOrder.toLong(),
                            "updatedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = if (isNew) "CATALOG_SERVICE_CREATED" else "CATALOG_SERVICE_UPDATED",
                        entityType = "service_catalog_items",
                        entityId = cleanCode,
                        details = "Layanan $cleanName: Harga ${Formatters.formatRupiah(priceRp)}, Biaya Bahan ${Formatters.formatRupiah(materialRp)}" +
                            if (cleanLinkedInv != null) ", Link Stok: $cleanLinkedInv ($usageQty)" else ""
                    )
                )
            }.await()

            Result.success(
                item.copy(
                    catalogCode = cleanCode,
                    displayName = cleanName,
                    groupName = cleanGroup,
                    defaultPosPriceRp = priceRp,
                    defaultDirectMaterialCostRp = materialRp,
                    linkedInventoryItemId = cleanLinkedInv,
                    inventoryUsageQty = usageQty,
                    sortOrder = sortOrder
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "service_catalog_items/${item.catalogCode}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun deleteCatalogItem(
        actor: PinAccount,
        catalogCode: String,
        displayName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang dapat menghapus layanan katalog."
            }
            val batch = db.batch()
            batch.delete(db.collection("service_catalog_items").document(catalogCode))
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "CATALOG_SERVICE_DELETED",
                    entityType = "service_catalog_items",
                    entityId = catalogCode,
                    details = "Layanan katalog '$displayName' ($catalogCode) dihapus."
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.DELETE, "service_catalog_items/$catalogCode", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun saveInventoryItem(
        actor: PinAccount,
        item: InventoryItem,
        isNew: Boolean
    ): Result<InventoryItem> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang berwenang mengatur inventory."
            }
            val cleanName = item.name.trim().take(100)
            require(cleanName.length >= 2) { "Nama barang inventory minimal 2 karakter." }

            val cleanId = item.id.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(64)
                .ifBlank { DefaultInventoryCatalog.sanitizeCode(cleanName, "INV") }
            val cleanSku = item.skuCode.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(64)
                .ifBlank { cleanId }
            val cleanCategory = item.category.trim().ifBlank { "Custom Sole" }.take(60)
            val cleanUnit = item.unit.trim().ifBlank { "pasang" }.take(30)
            val cleanStock = item.currentStock.coerceIn(0L, 1_000_000L)
            val cleanReorderLevel = item.reorderLevel.coerceIn(0L, 100_000L)
            val cleanReorderTarget = item.reorderTargetQty.coerceIn(0L, 100_000L)
            val cleanUnitCost = item.unitCostRp.coerceIn(0L, 100_000_000L)
            val cleanSupplier = item.supplierName?.trim()?.take(100)?.ifBlank { null }
            val cleanNotes = item.notes?.trim()?.take(300)?.ifBlank { null }

            val docRef = db.collection("inventory_items").document(cleanId)
            db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (snap.exists()) {
                    tx.update(
                        docRef,
                        buildMap<String, Any?> {
                            put("name", cleanName)
                            put("category", cleanCategory)
                            put("unit", cleanUnit)
                            put("reorderLevel", cleanReorderLevel)
                            put("reorderTargetQty", cleanReorderTarget)
                            put("unitCostRp", cleanUnitCost)
                            put("supplierName", cleanSupplier)
                            put("notes", cleanNotes)
                            put("active", item.active)
                            put("updatedByUid", uid)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    )
                } else {
                    tx.set(
                        docRef,
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "skuCode" to cleanSku,
                            "name" to cleanName,
                            "category" to cleanCategory,
                            "unit" to cleanUnit,
                            "currentStock" to cleanStock,
                            "reorderLevel" to cleanReorderLevel,
                            "reorderTargetQty" to cleanReorderTarget,
                            "unitCostRp" to cleanUnitCost,
                            "supplierName" to cleanSupplier,
                            "notes" to cleanNotes,
                            "active" to item.active,
                            "updatedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (cleanStock > 0L) {
                        val movId = central.newCloudId("invmov")
                        tx.set(
                            db.collection("inventory_movements").document(movId),
                            compactMap(
                                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                                "itemId" to cleanId,
                                "itemName" to cleanName,
                                "movementType" to InventoryMovementType.STOCK_IN.name,
                                "quantityDelta" to cleanStock,
                                "stockBefore" to 0L,
                                "stockAfter" to cleanStock,
                                "unitCostRp" to cleanUnitCost,
                                "notes" to (cleanNotes ?: "Stok awal barang inventory"),
                                "actorUid" to uid,
                                "actorName" to actor.displayName.take(80),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = if (isNew) "INVENTORY_ITEM_CREATED" else "INVENTORY_ITEM_UPDATED",
                        entityType = "inventory_items",
                        entityId = cleanId,
                        details = "Inventory $cleanName ($cleanCategory): Min Reorder $cleanReorderLevel $cleanUnit, Target Restock $cleanReorderTarget, HPP ${Formatters.formatRupiah(cleanUnitCost)}"
                    )
                )
            }.await()

            Result.success(
                item.copy(
                    id = cleanId,
                    skuCode = cleanSku,
                    name = cleanName,
                    category = cleanCategory,
                    unit = cleanUnit,
                    currentStock = cleanStock,
                    reorderLevel = cleanReorderLevel,
                    reorderTargetQty = cleanReorderTarget,
                    unitCostRp = cleanUnitCost,
                    supplierName = cleanSupplier,
                    notes = cleanNotes
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "inventory_items/${item.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun recordStockMovement(
        actor: PinAccount,
        item: InventoryItem,
        movementType: InventoryMovementType,
        quantity: Long,
        unitCostRp: Long,
        supplierName: String?,
        notes: String?
    ): Result<InventoryMovement> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang berwenang mengubah stok inventory."
            }
            require(quantity in 1L..100_000L) {
                "Jumlah stok harus antara 1 sampai 100.000."
            }

            val delta = when (movementType) {
                InventoryMovementType.STOCK_IN,
                InventoryMovementType.REORDER_RESTOCK -> quantity
                InventoryMovementType.STOCK_OUT_MANUAL,
                InventoryMovementType.STOCK_OUT_ORDER -> -quantity
                InventoryMovementType.ADJUSTMENT -> quantity
            }
            val cleanUnitCost = unitCostRp.coerceIn(0L, 100_000_000L)
            val cleanSupplier = supplierName?.trim()?.take(100)?.ifBlank { null }
            val cleanNotes = notes?.trim()?.take(300)?.ifBlank { null }

            val docRef = db.collection("inventory_items").document(item.id)
            val movId = central.newCloudId("invmov")

            val resultMovement = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val stockBefore = if (snap.exists()) {
                    (snap.get("currentStock") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                } else {
                    item.currentStock.coerceAtLeast(0L)
                }
                val stockAfter = stockBefore + delta
                if (stockAfter < 0L) {
                    throw IllegalStateException(
                        "Stok ${item.name} tidak mencukupi (tersedia $stockBefore ${item.unit}, diminta keluar $quantity ${item.unit})."
                    )
                }
                if (stockAfter > 1_000_000L) {
                    throw IllegalStateException("Total stok melebihi batas maksimum.")
                }

                val effectiveCost = if (cleanUnitCost > 0L) {
                    cleanUnitCost
                } else {
                    (snap.get("unitCostRp") as? Number)?.toLong() ?: item.unitCostRp
                }

                if (snap.exists()) {
                    val updateMap = mutableMapOf<String, Any?>(
                        "currentStock" to stockAfter,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanUnitCost > 0L) updateMap["unitCostRp"] = cleanUnitCost
                    if (cleanSupplier != null) updateMap["supplierName"] = cleanSupplier
                    tx.update(docRef, updateMap)
                } else {
                    tx.set(
                        docRef,
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "skuCode" to item.skuCode.take(64),
                            "name" to item.name.take(100),
                            "category" to item.category.take(60),
                            "unit" to item.unit.take(30),
                            "currentStock" to stockAfter,
                            "reorderLevel" to item.reorderLevel.coerceIn(0L, 100_000L),
                            "reorderTargetQty" to item.reorderTargetQty.coerceIn(0L, 100_000L),
                            "unitCostRp" to effectiveCost.coerceIn(0L, 100_000_000L),
                            "supplierName" to (cleanSupplier ?: item.supplierName),
                            "notes" to item.notes,
                            "active" to item.active,
                            "updatedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    db.collection("inventory_movements").document(movId),
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "itemId" to item.id,
                        "itemName" to item.name.take(100),
                        "movementType" to movementType.name,
                        "quantityDelta" to delta,
                        "stockBefore" to stockBefore,
                        "stockAfter" to stockAfter,
                        "unitCostRp" to effectiveCost.coerceIn(0L, 100_000_000L),
                        "notes" to cleanNotes,
                        "actorUid" to uid,
                        "actorName" to actor.displayName.take(80),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val signStr = if (delta > 0) "+$delta" else "$delta"
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "INVENTORY_${movementType.name}",
                        entityType = "inventory_items",
                        entityId = item.id,
                        details = "${movementType.labelId} ${item.name}: $signStr ${item.unit} ($stockBefore → $stockAfter ${item.unit})" +
                            if (!cleanNotes.isNullOrBlank()) " • $cleanNotes" else ""
                    )
                )

                InventoryMovement(
                    id = movId,
                    itemId = item.id,
                    itemName = item.name,
                    movementType = movementType.name,
                    quantityDelta = delta,
                    stockBefore = stockBefore,
                    stockAfter = stockAfter,
                    unitCostRp = effectiveCost,
                    notes = cleanNotes,
                    actorUid = uid,
                    actorName = actor.displayName
                )
            }.await()

            Result.success(resultMovement)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "inventory_items/${item.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun deleteInventoryItem(
        actor: PinAccount,
        item: InventoryItem
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang dapat menghapus item inventory."
            }
            val batch = db.batch()
            batch.delete(db.collection("inventory_items").document(item.id))
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "INVENTORY_ITEM_DELETED",
                    entityType = "inventory_items",
                    entityId = item.id,
                    details = "Item inventory '${item.name}' (${item.skuCode}) dihapus."
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.DELETE, "inventory_items/${item.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }
}
