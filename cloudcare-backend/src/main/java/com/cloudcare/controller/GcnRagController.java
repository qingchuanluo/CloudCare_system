package com.cloudcare.controller;

import com.cloudcare.common.Result;
import com.cloudcare.dto.RagQueryRequest;
import com.cloudcare.dto.RagQueryResponse;
import com.cloudcare.service.GcnKnowledgeIngestionService;
import com.cloudcare.service.GcnRagService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/knowledge-graph/rag")
@CrossOrigin(origins = "*")
public class GcnRagController {

    @Autowired
    private GcnRagService gcnRagService;

    @Autowired
    private GcnKnowledgeIngestionService ingestionService;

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

    @PostMapping("/reindex")
    public Result<Map<String, Object>> reindex() {
        try {
            int count = ingestionService.ingestGcnKnowledge();
            return Result.success(
                    Map.of("documentCount", count),
                    "GCN 知识图谱向量化重建成功"
            );
        } catch (Exception e) {
            return Result.error("向量化重建失败: " + e.getMessage());
        }
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(
                Map.of("documentCount", ingestionService.getIngestedDocumentCount()),
                "RAG 状态获取成功"
        );
    }
}
