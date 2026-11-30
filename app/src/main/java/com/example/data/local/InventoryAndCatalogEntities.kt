package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.FinancialCategory
import com.example.data.InventoryItem
import com.example.data.InventoryMovement
import com.example.data.MasterServiceItem
import com.example.data.ServiceCode
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "service_catalog_items",
    indices = [Index("groupName"), Index("active")]
)
data class ServiceCatalogItemEntity(
    @PrimaryKey val catalogCode: String,
    val displayName: String,
    val groupName: String,
    val financialCategory: String,
    val workshopServiceCode: String,
    val defaultPosPriceRp: Long,
    val defaultDirectMaterialCostRp: Long,
    val linkedInventoryItemId: String?,
    val inventoryUsageQty: Int,
    val isAddon: Boolean,
    val active: Boolean,
    val sortOrder: Int,
    val updatedAt: Long
) {
    fun toDomain(): MasterServiceItem = MasterServiceItem(
        catalogCode = catalogCode,
        displayName = displayName,
        groupName = groupName,
        financialCategory = FinancialCategory.safeFrom(financialCategory),
        workshopServiceCode = ServiceCode.safeFrom(workshopServiceCode),
        defaultPosPriceRp = defaultPosPriceRp,
        defaultDirectMaterialCostRp = defaultDirectMaterialCostRp,
        isAddon = isAddon,
        linkedInventoryItemId = linkedInventoryItemId,
        inventoryUsageQty = inventoryUsageQty,
        active = active,
        sortOrder = sortOrder
    )
}

@Entity(
    tableName = "inventory_items",
    indices = [Index("category"), Index("active")]
)
data class InventoryItemEntity(
    @PrimaryKey val id: String,
    val skuCode: String,
    val name: String,
    val category: String,
    val unit: String,
    val currentStock: Long,
    val reorderLevel: Long,
    val reorderTargetQty: Long,
    val unitCostRp: Long,
    val supplierName: String?,
    val notes: String?,
    val active: Boolean,
    val updatedAt: Long
) {
    fun toDomain(): InventoryItem = InventoryItem(
        id = id,
        skuCode = skuCode,
        name = name,
        category = category,
        unit = unit,
        currentStock = currentStock,
        reorderLevel = reorderLevel,
        reorderTargetQty = reorderTargetQty,
        unitCostRp = unitCostRp,
        supplierName = supplierName,
        notes = notes,
        active = active,
        updatedAt = updatedAt
    )
}

@Entity(
    tableName = "inventory_movements",
    indices = [Index("itemId"), Index("createdAt")]
)
data class InventoryMovementEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val itemName: String,
    val movementType: String,
    val quantityDelta: Long,
    val stockBefore: Long,
    val stockAfter: Long,
    val unitCostRp: Long,
    val referenceOrderId: String?,
    val referenceOrderNumber: String?,
    val referenceShoeCode: String?,
    val notes: String?,
    val actorUid: String,
    val actorName: String,
    val createdAt: Long
) {
    fun toDomain(): InventoryMovement = InventoryMovement(
        id = id,
        itemId = itemId,
        itemName = itemName,
        movementType = movementType,
        quantityDelta = quantityDelta,
        stockBefore = stockBefore,
        stockAfter = stockAfter,
        unitCostRp = unitCostRp,
        referenceOrderId = referenceOrderId,
        referenceOrderNumber = referenceOrderNumber,
        referenceShoeCode = referenceShoeCode,
        notes = notes,
        actorUid = actorUid,
        actorName = actorName,
        createdAt = createdAt
    )
}

@Dao
interface InventoryAndCatalogDao {
    @Query("SELECT * FROM service_catalog_items ORDER BY sortOrder ASC, displayName ASC")
    fun observeCatalogItems(): Flow<List<ServiceCatalogItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogItems(items: List<ServiceCatalogItemEntity>)

    @Query("DELETE FROM service_catalog_items WHERE catalogCode IN (:codes)")
    suspend fun deleteCatalogItemsByIds(codes: List<String>)

    @Query("SELECT * FROM inventory_items ORDER BY category ASC, name ASC")
    fun observeInventoryItems(): Flow<List<InventoryItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInventoryItems(items: List<InventoryItemEntity>)

    @Query("DELETE FROM inventory_items WHERE id IN (:ids)")
    suspend fun deleteInventoryItemsByIds(ids: List<String>)

    @Query("SELECT * FROM inventory_movements ORDER BY createdAt DESC LIMIT 300")
    fun observeInventoryMovements(): Flow<List<InventoryMovementEntity>>

    @Query("SELECT * FROM inventory_movements ORDER BY createdAt ASC")
    suspend fun getAllInventoryMovementsOnce(): List<InventoryMovementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInventoryMovements(items: List<InventoryMovementEntity>)

    @Query("DELETE FROM inventory_movements WHERE id IN (:ids)")
    suspend fun deleteInventoryMovementsByIds(ids: List<String>)

    @Query("DELETE FROM service_catalog_items")
    suspend fun clearCatalogItems()

    @Query("DELETE FROM inventory_items")
    suspend fun clearInventoryItems()

    @Query("DELETE FROM inventory_movements")
    suspend fun clearInventoryMovements()
}
