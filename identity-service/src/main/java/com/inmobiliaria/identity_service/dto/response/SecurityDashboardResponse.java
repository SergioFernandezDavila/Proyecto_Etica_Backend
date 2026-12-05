package com.inmobiliaria.identity_service.dto.response;

import com.inmobiliaria.identity_service.domain.AuditLog;
import java.util.List;

public record SecurityDashboardResponse(
    long totalUsers,
    long activeUsers,
    long inactiveUsers,
    long lockedAccounts,
    long expiredPasswords,
    long mfaEnabledUsers,
    long activeSessions,
    long failedLoginsLast24h,
    List<UserResponse> lockedUsers,
    List<AuditLog> recentSecurityEvents) {}
