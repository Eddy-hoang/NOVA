package com.nova.robot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "device_settings", schema = "core")
public class DeviceSettings {

    @Id
    @Column(name = "robot_id")
    private UUID robotId;

    @Column(name = "volume", nullable = false)
    private int volume = 65;

    @Column(name = "brightness", nullable = false)
    private int brightness = 80;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DeviceSettings() {}

    public DeviceSettings(UUID robotId, int volume, int brightness, Instant updatedAt) {
        this.robotId = robotId;
        this.volume = volume;
        this.brightness = brightness;
        this.updatedAt = updatedAt;
    }

    public UUID getRobotId() { return robotId; }
    public int getVolume() { return volume; }
    public int getBrightness() { return brightness; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void update(Integer volume, Integer brightness, Instant now) {
        if (volume != null) { this.volume = volume; }
        if (brightness != null) { this.brightness = brightness; }
        this.updatedAt = now;
    }
}
