package com.nova.iot;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TelemetryRecordRepository extends JpaRepository<TelemetryRecord, UUID> {}
