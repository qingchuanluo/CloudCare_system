package com.cloudcare.controller;

import com.cloudcare.common.Result;
import com.cloudcare.dto.RagQueryRequest;
import com.cloudcare.dto.RagQueryResponse;
import com.cloudcare.dto.RagSource;
import com.cloudcare.service.GcnKnowledgeIngestionService;
import com.cloudcare.service.GcnRagService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * RAG 知识增强问答接口（大模型幻觉治理）
 * <p>
 * 提供知识增强问答、纯向量检索（证据预览，不调用大模型）、
 * 向量索引重建与知识库状态查询能力。
 */
@RestController
@RequestMapping("/knowledge-graph/rag")
@CrossOrigin(origins = "*")
public class GcnRagController {

    @Autowired
    private GcnRagService gcnRagService;

    @Autowired
    private GcnKnowledgeIngestionService ingestionService;

    /**
     * RAG 知识增强问答：向量检索 + 上下文注入 + 约束生成
     */
    @PostMapping("/query")
    public Result<RagQueryResponse> query(@RequestBody RagQueryRequest request) {
        try {
            RagQueryResponse response = gcnRagService.query(request.getQuestion(), request.getMaxResults());
            return Result.success(response, "RAG 问答成功");
        } catch (IllegalArgumentException e) {
            return Result.validateFailed(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("RAG 问答失败: " + e.getMessage());
        }
    }

    /**
     * 纯向量检索（不调用大模型）：返回检索到的知识依据与相似度得分，用于证据预览与可信度展示
     */
    @PostMapping("/search")
    public Result<Map<String, Object>> search(@RequestBody RagQueryRequest request) {
        try {
            if (request.getQuestion() == null || request.getQuestion().isBlank()) {
                return Result.validateFailed("问题不能为空");
            }
            List<RagSource> sources = ingestionService.search(
                    request.getQuestion(), request.getMaxResults(), null);
            return Result.success(Map.of(
                    "question", request.getQuestion(),
                    "sources", sources,
                    "knowledgeBaseSize", ingestionService.getKnowledgeBaseSize()
            ), "向量检索成功");
        } catch (Exception e) {
            return Result.error("向量检索失败: " + e.getMessage());
        }
    }

    /**
     * 重建向量索引（知识图谱节点 + 内置医疗健康知识库）
     */
    @PostMapping("/reindex")
    public Result<Map<String, Object>> reindex() {
        try {
            int count = ingestionService.ingestKnowledgeBase();
            return Result.success(
                    Map.of(
                            "documentCount", ingestionService.getIngestedDocumentCount(),
                            "knowledgeBaseSize", ingestionService.getKnowledgeBaseSize(),
                            "totalDocuments", count
                    ),
                    "知识库向量化重建成功"
            );
        } catch (Exception e) {
            return Result.error("向量化重建失败: " + e.getMessage());
        }
    }

    /**
     * RAG 知识库状态
     */
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(
                Map.of(
                        "documentCount", ingestionService.getIngestedDocumentCount(),
                        "knowledgeBaseSize", ingestionService.getKnowledgeBaseSize(),
                        "kbDocumentCount", ingestionService.getKnowledgeBaseSize() - ingestionService.getIngestedDocumentCount()
                ),
                "RAG 状态获取成功"
        );
    }
}
