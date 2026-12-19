package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CancelRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.PayRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.PayResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RefundRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RefundResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegistrationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistResult;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.WaitlistService;

@Tag(name = "报名、订单支付、退票与候补（参与者）")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;
    private final WaitlistService waitlistService;

    @Operation(summary = "提交报名（免费票直接出票；付费票生成待支付订单并锁定名额）")
    @PostMapping("/registrations")
    public ApiResponse<RegisterResult> register(@Valid @RequestBody RegisterRequest req) {
        return ApiResponse.ok(registrationService.register(SecurityUtil.currentUserId(), req));
    }

    @Operation(summary = "我的报名列表（含报名状态、订单、电子票二维码、候补）")
    @GetMapping("/registrations/my")
    public ApiResponse<PageResult<RegistrationView>> myRegistrations(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(registrationService.listMyRegistrations(
                SecurityUtil.currentUserId(), status, EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "我的报名详情")
    @GetMapping("/registrations/{id}")
    public ApiResponse<RegistrationView> myRegistration(@PathVariable Long id) {
        return ApiResponse.ok(registrationService.getMyRegistration(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "取消报名（未核验且未开场的免费票，或未支付的待支付订单）")
    @PostMapping("/registrations/{id}/cancel")
    public ApiResponse<OperationResult> cancel(@PathVariable Long id,
                                               @RequestBody(required = false) CancelRequest req) {
        return ApiResponse.ok(registrationService.cancel(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "申请退票（未核验且未开场的已支付付费票，模拟退款成功后回补名额）")
    @PostMapping("/registrations/{id}/refund")
    public ApiResponse<RefundResult> refund(@PathVariable Long id,
                                            @RequestBody(required = false) RefundRequest req) {
        return ApiResponse.ok(registrationService.refund(SecurityUtil.currentUserId(), id,
                req == null ? null : req.reason()));
    }

    @Operation(summary = "模拟支付订单（幂等；已过期订单自动取消并释放名额）")
    @PostMapping("/orders/{orderNo}/pay")
    public ApiResponse<PayResult> pay(@PathVariable String orderNo,
                                      @RequestBody(required = false) PayRequest req) {
        return ApiResponse.ok(registrationService.pay(SecurityUtil.currentUserId(), orderNo,
                req == null ? null : req.idempotencyKey()));
    }

    @Operation(summary = "名额已满时加入候补队列")
    @PostMapping("/waitlist")
    public ApiResponse<WaitlistResult> joinWaitlist(@Valid @RequestBody WaitlistRequest req) {
        return ApiResponse.ok(waitlistService.join(SecurityUtil.currentUserId(), req));
    }

    @Operation(summary = "取消候补")
    @PostMapping("/waitlist/{id}/cancel")
    public ApiResponse<OperationResult> cancelWaitlist(@PathVariable Long id) {
        return ApiResponse.ok(waitlistService.cancel(SecurityUtil.currentUserId(), id));
    }
}
