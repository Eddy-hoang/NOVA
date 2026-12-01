package com.nova.user;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "user_roles", schema = "core")
public class UserRole {

    @EmbeddedId
    private UserRoleId id;

    protected UserRole() {}

    public UserRole(UUID userId, String roleName) {
        this.id = new UserRoleId(userId, roleName);
    }

    public UUID getUserId() { return id.getUserId(); }
    public String getRoleName() { return id.getRoleName(); }

    @Embeddable
    public static class UserRoleId implements Serializable {
        @Column(name = "user_id", nullable = false)
        private UUID userId;

        @Column(name = "role_name", nullable = false, length = 40)
        private String roleName;

        protected UserRoleId() {}

        public UserRoleId(UUID userId, String roleName) {
            this.userId = userId;
            this.roleName = roleName;
        }

        public UUID getUserId() { return userId; }
        public String getRoleName() { return roleName; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UserRoleId that)) return false;
            return Objects.equals(userId, that.userId) && Objects.equals(roleName, that.roleName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, roleName);
        }
    }
}
