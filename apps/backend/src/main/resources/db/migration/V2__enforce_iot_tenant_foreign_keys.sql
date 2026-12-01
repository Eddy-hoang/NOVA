-- Fail atomically if existing rows refer to a device in another tenant.
ALTER TABLE core.iot_devices
    ADD CONSTRAINT uq_iot_devices_tenant_id UNIQUE (tenant_id, id);

ALTER TABLE core.device_commands
    ADD CONSTRAINT fk_device_commands_tenant_device
    FOREIGN KEY (tenant_id, device_id)
    REFERENCES core.iot_devices(tenant_id, id) ON DELETE CASCADE;

ALTER TABLE core.telemetry
    ADD CONSTRAINT fk_telemetry_tenant_device
    FOREIGN KEY (tenant_id, device_id)
    REFERENCES core.iot_devices(tenant_id, id) ON DELETE CASCADE;
