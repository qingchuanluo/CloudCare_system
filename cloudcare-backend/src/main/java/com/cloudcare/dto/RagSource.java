package com.cloudcare.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RAG 检索到的知识依据（证据），用于回答的可信度追溯与前端引用展示
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RagSource {

    /** 命中的知识片段文本 */
    private String text;

    /** 知识来源类型：Disease / Symptom / Medicine / MedicalKnowledge */
    private String nodeType;

    /** 知识条目名称（如疾病名、药名） */
    private String nodeName;

    /** 图谱节点 ID（图谱来源时存在） */
    private String nodeId;

    /** 向量相似度得分（越高越相关） */
    private double score;
}
