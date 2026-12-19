package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ToolLogView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.AgentToolLog;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.AgentToolLogMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 智能体工具调用日志：记录工具名、参数摘要、结果摘要、耗时、成功与否，并对手机号等敏感信息脱敏。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentLogService {

    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    private final AgentToolLogMapper agentToolLogMapper;

    public void record(Long userId, Long conversationId, String toolName, String argumentsSummary,
                       String resultSummary, boolean success, long durationMs) {
        try {
            AgentToolLog logRow = new AgentToolLog();
            logRow.setUserId(userId);
            logRow.setConversationId(conversationId);
            logRow.setToolName(toolName);
            logRow.setArgumentsSummary(JsonUtil.truncate(mask(argumentsSummary), 950));
            logRow.setResultSummary(JsonUtil.truncate(mask(resultSummary), 1900));
            logRow.setSuccess(success ? 1 : 0);
            logRow.setDurationMs(durationMs);
            logRow.setCreatedAt(LocalDateTime.now());
            agentToolLogMapper.insert(logRow);
        } catch (Exception e) {
            // 日志失败不影响工具主流程
            log.warn("记录工具调用日志失败: {}", e.getMessage());
        }
    }

    public PageResult<ToolLogView> list(Long userId, int page, int size) {
        Page<AgentToolLog> p = agentToolLogMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<AgentToolLog>()
                        .eq(AgentToolLog::getUserId, userId)
                        .orderByDesc(AgentToolLog::getId));
        List<ToolLogView> views = p.getRecords().stream()
                .map(l -> new ToolLogView(l.getId(), l.getConversationId(), l.getToolName(),
                        l.getArgumentsSummary(), l.getResultSummary(),
                        l.getSuccess() != null && l.getSuccess() == 1,
                        l.getDurationMs() == null ? 0L : l.getDurationMs(), l.getCreatedAt()))
                .toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    private static String mask(String s) {
        if (s == null) {
            return "";
        }
        return PHONE.matcher(s).replaceAll(m -> m.group().substring(0, 3) + "****" + m.group().substring(7));
    }
}
