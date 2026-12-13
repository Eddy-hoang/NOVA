package com.nova.ota;

import com.nova.audit.AuditService;
import com.nova.common.AccessGuard;
import com.nova.common.ApiException;
import com.nova.ota.OtaDtos.CreateFirmwareReleaseRequest;
import com.nova.ota.OtaDtos.FirmwareReleaseDto;
import com.nova.ota.OtaDtos.FirmwareReleaseListResponse;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OtaService {

    private static final Set<String> ALLOWED_CHANNELS = Set.of("STABLE", "BETA", "CANARY");

    private final FirmwareReleaseRepository repository;
    private final AuditService auditService;
    private final AccessGuard accessGuard;

    public OtaService(
            FirmwareReleaseRepository repository,
            AuditService auditService,
            AccessGuard accessGuard) {
        this.repository = repository;
        this.auditService = auditService;
        this.accessGuard = accessGuard;
    }

    @Transactional(readOnly = true)
    public FirmwareReleaseListResponse listReleases(UUID tenantId) {
        List<FirmwareReleaseDto> items = repository.findByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .map(this::toDto)
                .toList();
        return new FirmwareReleaseListResponse(items);
    }

    @Transactional
    public FirmwareReleaseDto createRelease(
            UUID tenantId, UUID userId, CreateFirmwareReleaseRequest request) {
        String version = request.version().trim();
        if (repository.existsByTenantIdAndVersion(tenantId, version)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "OTA_VERSION_EXISTS",
                    "Firmware Version Exists",
                    "conflict",
                    "Firmware version '" + version + "' already exists in this tenant.");
        }
        String channel = request.channel() == null || request.channel().isBlank()
                ? "STABLE"
                : request.channel().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_CHANNELS.contains(channel)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "OTA_INVALID_CHANNEL",
                    "Invalid Release Channel",
                    "validation-error",
                    "Channel must be one of STABLE, BETA, CANARY.");
        }
        String url = request.downloadUrl().trim();
        if (!validDownloadUrl(url)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "OTA_INSECURE_URL",
                    "Insecure OTA Download URL",
                    "validation-error",
                    "OTA downloadUrl must use HTTPS (or http://localhost for local staging).");
        }

        FirmwareRelease entity = new FirmwareRelease();
        entity.setTenantId(tenantId);
        entity.setVersion(version);
        entity.setChannel(channel);
        entity.setSha256(request.sha256().toLowerCase(Locale.ROOT));
        entity.setBinarySizeBytes(request.binarySizeBytes());
        entity.setDownloadUrl(url);
        entity.setReleaseNotes(request.releaseNotes() == null ? "" : request.releaseNotes().trim());
        entity.setRollbackAllowed(request.rollbackAllowed() == null || request.rollbackAllowed());
        entity.setStatus("STAGED");

        FirmwareRelease saved = repository.save(entity);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "OTA_RELEASE_STAGED",
                "FIRMWARE_RELEASE",
                saved.getId(),
                "SUCCESS",
                Map.of("version", saved.getVersion(), "sha256", saved.getSha256()));
        return toDto(saved);
    }

    @Transactional
    public FirmwareReleaseDto rollbackRelease(UUID tenantId, UUID userId, UUID releaseId) {
        FirmwareRelease release = repository.findByIdAndTenantId(releaseId, tenantId)
                .orElseThrow(() -> accessGuard.denyOrNotFound(
                        repository.existsById(releaseId),
                        tenantId,
                        userId,
                        "OTA_RELEASE_ROLLBACK",
                        "FIRMWARE_RELEASE",
                        releaseId,
                        "OTA_RELEASE",
                        "Firmware release"));
        if (!release.isRollbackAllowed()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "OTA_ROLLBACK_DISABLED",
                    "Rollback Disabled",
                    "conflict",
                    "Rollback is disabled for this firmware release.");
        }
        release.setStatus("ROLLED_BACK");
        FirmwareRelease saved = repository.save(release);
        auditService.record(
                tenantId,
                userId,
                "USER",
                "OTA_RELEASE_ROLLED_BACK",
                "FIRMWARE_RELEASE",
                saved.getId(),
                "SUCCESS",
                Map.of("version", saved.getVersion()));
        return toDto(saved);
    }

    private static boolean validDownloadUrl(String value) {
        try {
            URI uri = new URI(value);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || ("http".equalsIgnoreCase(uri.getScheme())
                    && "localhost".equalsIgnoreCase(uri.getHost())));
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    private FirmwareReleaseDto toDto(FirmwareRelease r) {
        return new FirmwareReleaseDto(
                r.getId(),
                r.getVersion(),
                r.getChannel(),
                r.getSha256(),
                r.getBinarySizeBytes(),
                r.getDownloadUrl(),
                r.getReleaseNotes(),
                r.isRollbackAllowed(),
                r.getStatus(),
                r.getCreatedAt(),
                r.getUpdatedAt());
    }
}
