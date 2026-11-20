package com.werkflow.business.inventory.service;

import com.werkflow.business.common.context.TenantContext;
import com.werkflow.business.hr.entity.OfficeLocation;
import com.werkflow.business.inventory.dto.StockAvailabilityResponse;
import com.werkflow.business.inventory.entity.AssetDefinition;
import com.werkflow.business.inventory.entity.ItemType;
import com.werkflow.business.inventory.repository.AssetDefinitionRepository;
import com.werkflow.business.inventory.repository.AssetInstanceRepository;
import com.werkflow.business.inventory.repository.InventoryStockRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StockService {

    private final AssetDefinitionRepository assetDefinitionRepository;
    private final AssetInstanceRepository assetInstanceRepository;
    private final InventoryStockRepository inventoryStockRepository;
    private final TenantContext tenantContext;

    public StockAvailabilityResponse checkAvailability(Long assetDefinitionId, Integer quantity,
                                                        OfficeLocation officeLocation) {
        String tenantId = tenantContext.getTenantId();
        // BULK stock hangs off asset_definitions, so an owned definition scopes the sum below.
        AssetDefinition def = assetDefinitionRepository.findByIdAndTenantId(assetDefinitionId, tenantId)
            .orElseThrow(() -> new EntityNotFoundException("Asset definition not found: " + assetDefinitionId));

        if (def.getItemType() == ItemType.BULK) {
            Integer available = inventoryStockRepository.sumAvailableByDefinition(assetDefinitionId);
            available = available != null ? available : 0;
            return StockAvailabilityResponse.builder()
                .assetDefinitionId(assetDefinitionId)
                .assetName(def.getName())
                .sku(def.getSku())
                .itemType("BULK")
                .totalAvailable(available)
                .inStock(available >= quantity)
                .build();
        } else {
            long available = assetInstanceRepository.countByAssetDefinitionIdAndTenantIdAndStatus(
                assetDefinitionId, tenantId, "AVAILABLE");
            return StockAvailabilityResponse.builder()
                .assetDefinitionId(assetDefinitionId)
                .assetName(def.getName())
                .sku(def.getSku())
                .itemType("INDIVIDUAL")
                .totalAvailable((int) available)
                .inStock(available >= quantity)
                .build();
        }
    }
}
