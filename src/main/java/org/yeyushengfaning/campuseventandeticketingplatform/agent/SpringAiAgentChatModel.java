package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Spring AI ChatClient 的实现：DeepSeek 负责推理，工具由后端受控对象提供。
 */
@Component
public class SpringAiAgentChatModel implements AgentChatModel {

    private final ChatModel chatModel;

    public SpringAiAgentChatModel(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @Override
    public reactor.core.publisher.Flux<String> stream(AgentChatPrompt prompt) {
        ChatClient chatClient = ChatClient.builder(chatModel).build();
        List<Message> history = new ArrayList<>();
        if (prompt.history() != null) {
            for (ChatTurn turn : prompt.history()) {
                if ("assistant".equalsIgnoreCase(turn.role())) {
                    history.add(new AssistantMessage(turn.content()));
                } else if ("user".equalsIgnoreCase(turn.role())) {
                    history.add(new UserMessage(turn.content()));
                }
            }
        }
        ChatClient.ChatClientRequestSpec spec = chatClient.prompt()
                .system(prompt.systemPrompt())
                .messages(history)
                .user(prompt.userMessage());
        if (prompt.tools() != null) {
            spec = spec.tools(prompt.tools());
        }
        return spec.stream().content();
    }
}
