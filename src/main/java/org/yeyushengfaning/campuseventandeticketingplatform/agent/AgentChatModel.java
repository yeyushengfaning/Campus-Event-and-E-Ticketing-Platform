package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import java.util.List;

/**
 * 智能体对话模型的抽象，隔离 Spring AI ChatClient，便于测试时注入假模型。
 */
public interface AgentChatModel {

    /**
     * 以流式方式返回模型输出的文本增量。
     *
     * @param prompt 系统提示词、历史对话、当前用户消息与受控工具对象
     */
    reactor.core.publisher.Flux<String> stream(AgentChatPrompt prompt);

    record AgentChatPrompt(String systemPrompt, List<ChatTurn> history, String userMessage, Object tools) {
    }

    record ChatTurn(String role, String content) {
    }
}
