package org.yeyushengfaning.campuseventandeticketingplatform.util;

/**
 * 极简 JSON 字段拼接工具，仅用于把内部摘要写成合法 JSON 字符串以及 SSE 事件载荷。
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    public static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    public static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return "";
        }
        String p = phone.strip();
        if (p.length() <= 4) {
            return "****";
        }
        if (p.length() <= 7) {
            return p.substring(0, 1) + "****" + p.substring(p.length() - 2);
        }
        return p.substring(0, 3) + "****" + p.substring(p.length() - 4);
    }

    public static String maskStudentNo(String studentNo) {
        if (studentNo == null || studentNo.isBlank()) {
            return "";
        }
        String s = studentNo.strip();
        if (s.length() <= 4) {
            return "****";
        }
        if (s.length() <= 8) {
            return s.substring(0, 2) + "****" + s.substring(s.length() - 2);
        }
        return s.substring(0, 4) + "********" + s.substring(s.length() - 2);
    }

    public static String maskName(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return "同学";
        }
        String n = nickname.strip();
        if (n.length() == 1) {
            return n;
        }
        return n.charAt(0) + "*".repeat(Math.min(n.length() - 1, 3));
    }
}
