package com.cloudcare.service;

import com.cloudcare.dto.RagQueryResponse;
import com.cloudcare.config.DeepSeekProperties;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.input.Prompt;
import dev.langchain4j.model.input.PromptTemplate;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GcnRagService {

    private static final PromptTemplate RAG_PROMPT = PromptTemplate.from(
            "你是 CloudCare 云护智慧医养平台的医疗健康知识助手。\n" +
            "请严格基于以下从 GCN 医疗知识图谱检索到的资料回答问题。\n" +
            "如果资料中没有相关信息，请明确说明「知识图谱中暂无相关资料」，不要编造。\n" +
            "回答请使用中文，简洁专业，涉及用药建议时提醒用户咨询医生。\n\n" +
            "检索到的知识图谱资料：\n{{context}}\n\n" +
            "用户问题：{{question}}"
    );

    @Autowired(required = false)
    private ChatLanguageModel chatLanguageModel;

    @Autowired
    private DeepSeekProperties deepSeekProperties;

    @Autowired
    private GcnKnowledgeIngestionService ingestionService;

    public RagQueryResponse query(String question, Integer maxResultsOverride) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        if (!deepSeekProperties.isConfigured() || chatLanguageModel == null) {
            throw new IllegalStateException("DeepSeek API Key 未配置，请设置环境变量 DEEPSEEK_API_KEY 或 application-local.yml");
        }

        ContentRetriever retriever = ingestionService.contentRetriever();
        List<Content> retrievedContents = retriever.retrieve(Query.from(question));

        if (maxResultsOverride != null && maxResultsOverride > 0 && retrievedContents.size() > maxResultsOverride) {
            retrievedContents = retrievedContents.subList(0, maxResultsOverride);
        }

        String context = retrievedContents.stream()
                .map(content -> content.textSegment().text())
                .collect(Collectors.joining("\n\n---\n\n"));

        Map<String, Object> variables = new HashMap<>();
        variables.put("context", context.isEmpty() ? "（无匹配资料）" : context);
        variables.put("question", question);

        Prompt prompt = RAG_PROMPT.apply(variables);
        List<ChatMessage> messages = List.of(
                SystemMessage.from("你是基于 GCN 医疗知识图谱的 RAG 助手。"),
                UserMessage.from(prompt.text())
        );

        AiMessage aiMessage = chatLanguageModel.generate(messages).content();
        List<String> sources = retrievedContents.stream()
                .map(content -> content.textSegment().text())
                .collect(Collectors.toList());

        return new RagQueryResponse(
                aiMessage.text(),
                sources,
                ingestionService.getIngestedDocumentCount()
        );
    }
}
