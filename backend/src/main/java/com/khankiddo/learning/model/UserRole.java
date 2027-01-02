package com.khankiddo.learning.model;

public final class UserRole {

    public static final String USER = "USER";
    public static final String ADMIN = "ADMIN";

    private UserRole() {
    }

    /** 仅 {@link #ADMIN} 保留为管理员，其余一律归一化为 {@link #USER}。 */
    public static String normalize(String role) {
        return ADMIN.equals(role) ? ADMIN : USER;
    }
}
