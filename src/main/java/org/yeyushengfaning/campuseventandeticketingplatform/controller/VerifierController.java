package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.VerifierSessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.TicketService;

import java.util.List;

@Tag(name = "现场核验（核验员）")
@RestController
@RequestMapping("/api/verifier")
@PreAuthorize("hasRole('VERIFIER')")
@RequiredArgsConstructor
public class VerifierController {

    private final TicketService ticketService;

    @Operation(summary = "查询被分配到我名下的活动场次及核验进度")
    @GetMapping("/sessions")
    public ApiResponse<List<VerifierSessionView>> sessions() {
        return ApiResponse.ok(ticketService.listAssignedSessions(SecurityUtil.currentUserId()));
    }

    @Operation(summary = "扫码/票号核验电子票（重复核验返回 1006 且不覆盖首次记录）")
    @PostMapping("/checkin")
    public ApiResponse<CheckinResult> checkin(@Valid @RequestBody CheckinRequest req) {
        return ApiResponse.ok(ticketService.checkin(SecurityUtil.currentUserId(), req));
    }
}
