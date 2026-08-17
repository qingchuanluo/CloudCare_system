package com.cloudcare.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * RAG 知识增强问答响应
 * <p>
 * 大模型幻觉治理设计：
 * <ul>
 *   <li>回答仅基于检索到的知识库依据生成，未命中相关知识时不调用大模型、直接拒绝回答</li>
 *   <li>sources 返回引用证据（含相似度得分），支持回答可信度追溯</li>
 * </ul>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RagQueryResponse {

    /** 最终回答文本 */
    private String answer;

    /** 检索到的知识依据（引用证据），按相似度从高到低 */
    private List<RagSource> sources;

    /** 已向量化索引的知识图谱节点文档数 */
    private int documentCount;

    /** 知识库总文档数（图谱节点 + 内置医疗知识库） */
    private int knowledgeBaseSize;

    /** 是否检索到相关知识（false 表示知识库无匹配，回答为兜底拒绝语） */
    private boolean hasRelevantKnowledge;

    /** 最佳命中片段的相似度得分 */
    private double bestScore;

    /** 向量检索耗时（毫秒） */
    private long retrievalTimeMs;
}
