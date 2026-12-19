package org.yeyushengfaning.campuseventandeticketingplatform.security;

import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtil {

    private SecurityUtil() {
    }

    public static LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return user;
    }

    public static Long currentUserId() {
        return currentUser().id();
    }

    public static String currentRole() {
        return currentUser().role();
    }

    public static boolean hasRole(Enums.Role role) {
        return role.name().equals(currentRole());
    }

    public static void requireRole(Enums.Role... roles) {
        String current = currentRole();
        for (Enums.Role role : roles) {
            if (role.name().equals(current)) {
                return;
            }
        }
        throw new BizException(ErrorCode.FORBIDDEN);
    }
}
