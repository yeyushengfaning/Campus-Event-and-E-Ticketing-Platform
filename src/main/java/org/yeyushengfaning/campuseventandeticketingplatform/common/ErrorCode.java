package org.yeyushengfaning.campuseventandeticketingplatform.common;

import lombok.Getter;

@Getter
public enum ErrorCode {
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权执行该操作"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "业务状态冲突"),
    INTERNAL_ERROR(500, "服务器内部错误"),

    SOLD_OUT(1001, "名额已满，可加入候补队列"),
    DUPLICATE_REGISTRATION(1002, "已报名该场次，请勿重复报名"),
    TIME_CONFLICT(1003, "与已报名场次时间冲突"),
    LIMIT_EXCEEDED(1004, "超过该票种每人限购数量"),
    DEADLINE_PASSED(1005, "报名已截止"),
    ALREADY_CHECKED_IN(1006, "该票已核验，不能重复入场"),
    TICKET_INVALID(1007, "无效票或票码校验失败"),
    WRONG_SESSION(1008, "非本场次门票"),
    ORDER_EXPIRED(1009, "订单已过期"),
    ALREADY_PAID(1010, "订单已支付，请勿重复支付"),
    NOT_REFUNDABLE(1011, "当前状态不可退票"),
    NOT_CANCELLABLE(1012, "当前状态不可取消"),
    EVENT_NOT_AVAILABLE(1013, "活动不存在或未发布"),
    QUOTA_INVALID(1014, "名额设置不合法"),
    VENUE_CONFLICT(1015, "该场地在所选时间段已被占用"),
    WAITLIST_NOT_NEEDED(1016, "当前尚有余票，无需候补"),
    ALREADY_WAITLISTED(1017, "已在候补队列中"),
    PENDING_EXPIRED(1018, "确认操作已过期，请重新发起"),
    PENDING_PROCESSED(1019, "该确认已处理，请勿重复提交"),
    AI_NOT_CONFIGURED(1100, "AI 服务未配置（缺少 DEEPSEEK_API_KEY）"),
    AI_ERROR(1101, "AI 服务调用失败，请稍后重试"),
    FILE_INVALID(1200, "文件类型或大小不符合要求");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
