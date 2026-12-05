-- V24: tenant-scope asset_requests. Existing rows are backfilled to 'default-tenant', as V21 did.
ALTER TABLE inventory_service.asset_requests
ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(255) NOT NULL DEFAULT 'default-tenant';

CREATE INDEX IF NOT EXISTS idx_asset_requests_tenant_process_instance
ON inventory_service.asset_requests(tenant_id, process_instance_id);
