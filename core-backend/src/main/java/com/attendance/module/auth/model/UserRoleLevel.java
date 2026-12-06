package com.attendance.module.auth.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Entity
@Table(name = "user_roles")
@IdClass(UserRoleLevel.UserRoleKey.class)
@Getter
@Setter
@NoArgsConstructor
public class UserRoleLevel {
    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Id
    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "level", nullable = false)
    private Integer level = 0;

    public UserRoleLevel(Long userId, Long roleId, Integer level) {
        this.userId = userId;
        this.roleId = roleId;
        this.level = level != null ? level : 0;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class UserRoleKey implements Serializable {
        private Long userId;
        private Long roleId;
    }
}
