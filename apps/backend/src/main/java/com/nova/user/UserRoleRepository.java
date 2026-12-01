package com.nova.user;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRole.UserRoleId> {
    @Query("SELECT r.id.roleName FROM UserRole r WHERE r.id.userId = :userId")
    List<String> findRoleNamesByUserId(@Param("userId") UUID userId);
}
