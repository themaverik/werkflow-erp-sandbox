package com.werkflow.business.inventory.repository;

import com.werkflow.business.hr.entity.OfficeLocation;
import com.werkflow.business.inventory.entity.AssetRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** H2 (PostgreSQL mode) check of the tenant-scoped finders behind F-4.1. */
@DataJpaTest
@ActiveProfiles("test")
class AssetRequestRepositoryTenantTest {

    @Autowired private AssetRequestRepository repository;
    @Autowired private TestEntityManager entityManager;

    @Test
    void finders_matchOnlyTheOwningTenant() {
        AssetRequest saved = entityManager.persistFlushFind(AssetRequest.builder()
            .tenantId("tenant-a").processInstanceId("proc-1").requesterUserId("u")
            .requesterName("n").requesterEmail("e@x.io").officeLocation(OfficeLocation.SEATTLE_US).build());

        assertThat(repository.findByTenantIdAndProcessInstanceId("tenant-a", "proc-1")).isPresent();
        assertThat(repository.findByTenantIdAndProcessInstanceId("tenant-b", "proc-1")).isEmpty();
        assertThat(repository.findByIdAndTenantId(saved.getId(), "tenant-b")).isEmpty();
        assertThat(repository.findByIdAndTenantId(saved.getId(), "tenant-a")).isPresent();
    }
}
