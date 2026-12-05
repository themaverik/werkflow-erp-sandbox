package com.werkflow.business.inventory.service;

import com.werkflow.business.common.context.TenantContext;
import com.werkflow.business.hr.entity.OfficeLocation;
import com.werkflow.business.inventory.dto.AssetRequestDto;
import com.werkflow.business.inventory.entity.AssetCategory;
import com.werkflow.business.inventory.entity.AssetDefinition;
import com.werkflow.business.inventory.entity.AssetRequest;
import com.werkflow.business.inventory.entity.AssetRequestStatus;
import com.werkflow.business.inventory.repository.AssetCategoryRepository;
import com.werkflow.business.inventory.repository.AssetDefinitionRepository;
import com.werkflow.business.inventory.repository.AssetRequestRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AssetRequestService tenant scoping (F-4.1)")
class AssetRequestServiceTenantScopeTest {

    private static final String TENANT_A = "tenant-a";
    private static final String TENANT_B = "tenant-b";
    private static final String PROCESS_ID = "proc-of-tenant-a";

    @Mock private AssetRequestRepository requestRepository;
    @Mock private AssetDefinitionRepository definitionRepository;
    @Mock private AssetCategoryRepository categoryRepository;
    @Mock private TenantContext tenantContext;

    private AssetRequestService service;

    @BeforeEach
    void setUp() {
        service = new AssetRequestService(requestRepository, definitionRepository, categoryRepository, tenantContext);
        when(requestRepository.save(any(AssetRequest.class))).thenAnswer(i -> i.getArgument(0));
        // Unscoped lookups would leak tenant A's row to tenant B.
        AssetRequest tenantARequest = request(TENANT_A);
        when(requestRepository.findByProcessInstanceId(PROCESS_ID)).thenReturn(Optional.of(tenantARequest));
        when(requestRepository.findById(1L)).thenReturn(Optional.of(tenantARequest));
        when(requestRepository.findByTenantIdAndProcessInstanceId(TENANT_A, PROCESS_ID))
            .thenReturn(Optional.of(tenantARequest));
        when(requestRepository.findByIdAndTenantId(1L, TENANT_A)).thenReturn(Optional.of(tenantARequest));
    }

    private static AssetRequest request(String tenantId) {
        return AssetRequest.builder().id(1L).tenantId(tenantId).processInstanceId(PROCESS_ID)
            .requesterUserId("u").requesterName("n").requesterEmail("e@x.io")
            .officeLocation(OfficeLocation.SEATTLE_US).status(AssetRequestStatus.PENDING).build();
    }

    @Test
    @DisplayName("tenant B approve on tenant A's process id is not found")
    void approve_otherTenant_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        assertThatThrownBy(() -> service.approveRequest(PROCESS_ID, "approver"))
            .isInstanceOf(EntityNotFoundException.class);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("tenant B reject on tenant A's process id is not found")
    void reject_otherTenant_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        assertThatThrownBy(() -> service.rejectRequest(PROCESS_ID, "approver", "no"))
            .isInstanceOf(EntityNotFoundException.class);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("tenant B procurement on tenant A's process id is not found")
    void procurement_otherTenant_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        assertThatThrownBy(() -> service.initiateProcurement(PROCESS_ID))
            .isInstanceOf(EntityNotFoundException.class);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("tenant B get, link and process-variables on tenant A's request id are not found")
    void byId_otherTenant_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        assertThatThrownBy(() -> service.getRequestById(1L)).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> service.updateProcessInstanceId(1L, "p")).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> service.toProcessVariables(1L)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @DisplayName("owning tenant can still approve")
    void approve_ownTenant_succeeds() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_A);
        assertThat(service.approveRequest(PROCESS_ID, "approver").getStatus())
            .isEqualTo(AssetRequestStatus.APPROVED);
    }

    @Test
    @DisplayName("user listing is scoped to the caller's tenant")
    void byUser_usesTenantScopedQuery() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        when(requestRepository.findByTenantIdAndRequesterUserId(any(), any(), any()))
            .thenReturn(org.springframework.data.domain.Page.empty());
        service.getRequestsByUser("u", org.springframework.data.domain.Pageable.unpaged());
        verify(requestRepository).findByTenantIdAndRequesterUserId(
            TENANT_B, "u", org.springframework.data.domain.Pageable.unpaged());
    }

    @Test
    @DisplayName("create stamps the caller's tenant")
    void create_stampsTenant() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        service.createRequest(dto(null, null));
        ArgumentCaptor<AssetRequest> saved = ArgumentCaptor.forClass(AssetRequest.class);
        verify(requestRepository).save(saved.capture());
        assertThat(saved.getValue().getTenantId()).isEqualTo(TENANT_B);
    }

    @Test
    @DisplayName("create rejects another tenant's asset definition")
    void create_foreignDefinition_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        when(definitionRepository.findById(7L)).thenReturn(Optional.of(new AssetDefinition()));
        when(definitionRepository.findByIdAndTenantId(7L, TENANT_B)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createRequest(dto(7L, null)))
            .isInstanceOf(EntityNotFoundException.class);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("create rejects another tenant's asset category")
    void create_foreignCategory_notFound() {
        when(tenantContext.getTenantId()).thenReturn(TENANT_B);
        when(categoryRepository.findById(9L)).thenReturn(Optional.of(new AssetCategory()));
        when(categoryRepository.findByIdAndTenantId(9L, TENANT_B)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createRequest(dto(null, 9L)))
            .isInstanceOf(EntityNotFoundException.class);
        verify(requestRepository, never()).save(any());
    }

    private static AssetRequestDto dto(Long definitionId, Long categoryId) {
        return AssetRequestDto.builder().requesterUserId("u").requesterName("n").requesterEmail("e@x.io")
            .officeLocation(OfficeLocation.SEATTLE_US).assetDefinitionId(definitionId)
            .assetCategoryId(categoryId).quantity(1).build();
    }
}
