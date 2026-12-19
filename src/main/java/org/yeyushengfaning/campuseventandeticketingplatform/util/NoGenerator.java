package org.yeyushengfaning.campuseventandeticketingplatform.util;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 业务编号生成器：时间戳 + 随机数，保证在单实例和多实例下都足够唯一，并由数据库唯一键兜底。
 */
public final class NoGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyMMddHHmmss");

    private NoGenerator() {
    }

    public static String registrationNo() {
        return "REG" + LocalDateTime.now().format(TS) + digits(6);
    }

    public static String ticketNo() {
        return "TK" + LocalDateTime.now().format(TS) + digits(6);
    }

    public static String orderNo() {
        return "ORD" + LocalDateTime.now().format(TS) + digits(6);
    }

    public static String paymentNo() {
        return "PAY" + LocalDateTime.now().format(TS) + digits(6);
    }

    public static String refundNo() {
        return "RFD" + LocalDateTime.now().format(TS) + digits(6);
    }

    public static String conversationTitle(String message) {
        if (message == null || message.isBlank()) {
            return "新对话";
        }
        String trimmed = message.strip();
        return trimmed.length() <= 24 ? trimmed : trimmed.substring(0, 24) + "…";
    }

    private static String digits(int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }
}
