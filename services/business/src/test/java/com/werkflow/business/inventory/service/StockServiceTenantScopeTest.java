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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("StockService tenant scoping (F-4.2)")
class StockServiceTenantScopeTest {

    private static final String TENANT_A = "tenant-a";
    private static final String TENANT_B = "tenant-b";

    @Mock private AssetDefinitionRepository definitionRepository;
    @Mock private AssetInstanceRepository instanceRepository;
    @Mock private InventoryStockRepository stockRepository;
    @Mock private TenantContext tenantContext;

    private StockService service;

    @BeforeEach
    void setUp() {
        service = new StockService(definitionRepository, instanceRepository, stockRepository, tenantContext);
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
    }

    private static AssetDefinition definition(ItemType type) {
        AssetDefinition def = new AssetDefinition();
        def.setItemType(type);
        def.setName("Laptop");
        return def;
    }

    @Test
    @DisplayName("tenant B counts only its own available instances")
    void individual_countsOnlyCallerTenant() {
        when(definitionRepository.findByIdAndTenantId(5L, TENANT_B))
            .thenReturn(Optional.of(definition(ItemType.INDIVIDUAL)));
        when(instanceRepository.countByAssetDefinitionIdAndTenantIdAndStatus(5L, TENANT_B, "AVAILABLE"))
            .thenReturn(2L);
        // tenant A's instances: visible only through the unscoped count
        when(instanceRepository.countByAssetDefinitionIdAndStatus(5L, "AVAILABLE")).thenReturn(10L);
        when(definitionRepository.findById(5L)).thenReturn(Optional.of(definition(ItemType.INDIVIDUAL)));

        StockAvailabilityResponse r = service.checkAvailability(5L, 3, OfficeLocation.SEATTLE_US);

        assertThat(r.getTotalAvailable()).isEqualTo(2);
        assertThat(r.getInStock()).isFalse();
    }

    @Test
    @DisplayName("tenant A's definition id is not found for tenant B")
    void foreignDefinition_notFound() {
        when(definitionRepository.findById(5L)).thenReturn(Optional.of(definition(ItemType.INDIVIDUAL)));
        when(definitionRepository.findByIdAndTenantId(5L, TENANT_B)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkAvailability(5L, 1, OfficeLocation.SEATTLE_US))
            .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @DisplayName("BULK sum is reached only through the tenant-scoped definition")
    void bulk_sumRequiresOwnedDefinition() {
        when(definitionRepository.findByIdAndTenantId(6L, TENANT_B))
            .thenReturn(Optional.of(definition(ItemType.BULK)));
        when(stockRepository.sumAvailableByDefinition(6L)).thenReturn(4);

        StockAvailabilityResponse r = service.checkAvailability(6L, 4, OfficeLocation.SEATTLE_US);

        assertThat(r.getTotalAvailable()).isEqualTo(4);
        verify(definitionRepository).findByIdAndTenantId(6L, TENANT_B);
    }
}
