package com.cloudcare.service;

import com.cloudcare.config.DeepSeekProperties;
import com.cloudcare.dto.RagQueryResponse;
import com.cloudcare.dto.RagSource;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.input.Prompt;
import dev.langchain4j.model.input.PromptTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * RAG 知识增强问答服务（大模型幻觉治理）
 * <p>
 * 实现「向量检索 → 上下文注入 → 约束生成」的知识增强问答链路：
 * <ul>
 *   <li>向量检索：对用户问题做语义检索，召回知识库中最相关的知识片段（带相似度得分）</li>
 *   <li>上下文注入：将召回片段按 [1][2] 编号注入提示词，要求模型仅基于知识库内容作答</li>
 *   <li>幻觉治理：未命中相关知识（低于相似度阈值）时不调用大模型，直接返回兜底拒绝语，
 *       从源头杜绝编造；命中时强制「资料未提及即回答暂无资料」，并在响应中附带引用证据与得分</li>
 * </ul>
 */
@Slf4j
@Service
public class GcnRagService {

    private static final String NO_KNOWLEDGE_ANSWER =
            "抱歉，当前医疗知识库中暂无与该问题相关的资料。为了保障信息的准确性，我无法对这个问题给出回答。" +
            "您可以尝试询问常见慢性病、症状、用药等健康知识，或联系医护人员获取专业建议。";

    private static final PromptTemplate RAG_PROMPT = PromptTemplate.from(
            "你是 CloudCare 云护智慧医养平台的医疗健康知识助手。\n" +
            "你必须严格基于下方「知识库资料」中提供的内容回答用户问题，禁止编造、禁止凭经验补充资料中没有的信息。\n" +
            "回答规则：\n" +
            "1. 只使用资料中明确记载的信息；资料未提及的内容，明确回答「知识库中暂无相关资料」。\n" +
            "2. 涉及用药、剂量、治疗方案等信息时，在回答末尾提醒用户以医生意见为准，不要自行用药。\n" +
            "3. 如引用了资料，可在相应句末标注编号，如 [1][2]，编号对应下方资料列表。\n" +
            "4. 使用简洁、专业、口语化的中文回答，面向老年用户应通俗易懂。\n\n" +
            "知识库资料：\n{{context}}\n\n" +
            "用户问题：{{question}}"
    );

    @Autowired(required = false)
    private ChatLanguageModel chatLanguageModel;

    @Autowired
    private DeepSeekProperties deepSeekProperties;

    @Autowired
    private GcnKnowledgeIngestionService ingestionService;

    @Value("${langchain4j.rag.max-results:5}")
    private int maxResults;

    /**
     * RAG 知识增强问答
     *
     * @param question           用户问题
     * @param maxResultsOverride 检索条数覆盖值，为空使用配置默认值
     */
    public RagQueryResponse query(String question, Integer maxResultsOverride) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }

        // ========== 1. 向量检索：召回相关知识依据 ==========
        long start = System.currentTimeMillis();
        int max = (maxResultsOverride != null && maxResultsOverride > 0) ? maxResultsOverride : maxResults;
        List<RagSource> sources = ingestionService.search(question, max, null);
        long retrievalTimeMs = System.currentTimeMillis() - start;

        // ========== 2. 幻觉治理：未命中知识时直接拒绝回答，不调用大模型 ==========
        if (sources.isEmpty()) {
            log.info("RAG 未命中相关知识，拒绝生成回答。问题: {}", question);
            return new RagQueryResponse(
                    NO_KNOWLEDGE_ANSWER,
                    List.of(),
                    ingestionService.getIngestedDocumentCount(),
                    ingestionService.getKnowledgeBaseSize(),
                    false,
                    0.0,
                    retrievalTimeMs
            );
        }

        // ========== 3. 上下文注入：编号化知识片段注入提示词 ==========
        if (!deepSeekProperties.isConfigured() || chatLanguageModel == null) {
            throw new IllegalStateException("DeepSeek API Key 未配置，请设置环境变量 DEEPSEEK_API_KEY 或 application-local.yml");
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < sources.size(); i++) {
            context.append('[').append(i + 1).append("] ").append(sources.get(i).getText()).append('\n');
        }

        Prompt prompt = RAG_PROMPT.apply(Map.of(
                "context", context.toString(),
                "question", question
        ));

        List<ChatMessage> messages = List.of(
                SystemMessage.from("你是基于 CloudCare 医疗知识库的 RAG 问答助手，回答必须严格基于检索到的知识。"),
                UserMessage.from(prompt.text())
        );

        AiMessage aiMessage = chatLanguageModel.generate(messages).content();

        double bestScore = sources.get(0).getScore();
        log.info("RAG 问答完成，召回 {} 条知识，最佳相似度 {}，检索耗时 {}ms",
                sources.size(), String.format("%.4f", bestScore), retrievalTimeMs);

        return new RagQueryResponse(
                aiMessage.text(),
                sources,
                ingestionService.getIngestedDocumentCount(),
                ingestionService.getKnowledgeBaseSize(),
                true,
                bestScore,
                retrievalTimeMs
        );
    }
}
