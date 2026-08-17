package com.cloudcare.service;

import com.cloudcare.dto.RagSource;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * RAG 知识库向量化与检索服务
 * <p>
 * 负责将 GCN 医疗知识图谱节点与内置医疗健康知识库统一向量化，构建向量索引；
 * 向量库支持持久化到本地文件（启动时优先加载，避免重复向量化），
 * 并提供带相似度得分的语义检索能力，供 RAG 问答注入上下文使用。
 */
@Slf4j
@Service
public class GcnKnowledgeIngestionService {

    @Autowired
    private GCNService gcnService;

    @Autowired
    private MedicalKnowledgeBaseService medicalKnowledgeBaseService;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Value("${langchain4j.rag.max-results:5}")
    private int maxResults;

    @Value("${langchain4j.rag.min-score:0.6}")
    private double minScore;

    @Value("${langchain4j.rag.auto-ingest-on-startup:true}")
    private boolean autoIngestOnStartup;

    /** 是否将内置医疗健康知识库并入向量索引 */
    @Value("${langchain4j.rag.include-medical-kb:true}")
    private boolean includeMedicalKb;

    /** 向量库持久化文件路径，为空则不持久化（纯内存） */
    @Value("${langchain4j.rag.store-path:data/rag-embedding-store.json}")
    private String storePath;

    private final AtomicReference<EmbeddingStore<TextSegment>> embeddingStoreRef =
            new AtomicReference<>(new InMemoryEmbeddingStore<>());

    /** 已向量化的知识图谱节点文档数 */
    private volatile int graphDocumentCount;

    /** 已向量化的内置医疗知识库文档数 */
    private volatile int kbDocumentCount;

    @PostConstruct
    public void init() {
        // 优先从本地文件加载向量库，避免每次启动重复向量化
        if (loadStoreFromFile()) {
            loadMetaFromFile();
            log.info("RAG 向量库从文件加载成功: {} (图谱文档 {}，医疗知识库文档 {})",
                    storePath, graphDocumentCount, kbDocumentCount);
            return;
        }
        if (autoIngestOnStartup) {
            try {
                ingestKnowledgeBase();
            } catch (Exception e) {
                log.warn("RAG 知识库向量化初始化失败，可通过 /knowledge-graph/rag/reindex 手动重建: {}", e.getMessage());
            }
        }
    }

    /**
     * 重建向量索引（图谱节点 + 内置医疗知识库），并持久化到本地文件
     *
     * @return 向量化文档总数
     */
    public synchronized int ingestKnowledgeBase() {
        List<Document> documents = new ArrayList<>();

        // 知识图谱节点（Neo4j 不可用时降级跳过，不影响内置知识库向量化）
        try {
            List<Document> graphDocs = gcnService.buildGcnDocuments();
            documents.addAll(graphDocs);
            graphDocumentCount = graphDocs.size();
        } catch (Exception e) {
            graphDocumentCount = 0;
            log.warn("GCN 知识图谱文档构建失败（Neo4j 可能未启动），仅向量化内置医疗知识库: {}", e.getMessage());
        }

        if (includeMedicalKb) {
            List<Document> kbDocs = medicalKnowledgeBaseService.buildKnowledgeDocuments();
            documents.addAll(kbDocs);
            kbDocumentCount = kbDocs.size();
        } else {
            kbDocumentCount = 0;
        }

        if (documents.isEmpty()) {
            log.warn("知识库为空，跳过向量化");
            graphDocumentCount = 0;
            kbDocumentCount = 0;
            return 0;
        }

        EmbeddingStore<TextSegment> newStore = new InMemoryEmbeddingStore<>();
        DocumentSplitter splitter = DocumentSplitters.recursive(500, 50);

        EmbeddingStoreIngestor ingestor = EmbeddingStoreIngestor.builder()
                .documentSplitter(splitter)
                .embeddingModel(embeddingModel)
                .embeddingStore(newStore)
                .build();

        ingestor.ingest(documents);
        embeddingStoreRef.set(newStore);
        persistStoreToFile();
        persistMetaToFile();

        log.info("RAG 知识库向量化完成，共 {} 个文档（图谱 {}，医疗知识库 {}）",
                documents.size(), graphDocumentCount, kbDocumentCount);
        return documents.size();
    }

    /**
     * 语义检索：返回带元数据与相似度得分的知识依据
     *
     * @param question          用户问题
     * @param maxResultsOverride 返回条数（为空使用配置默认值）
     * @param minScoreOverride   最低相似度阈值（为空使用配置默认值）
     */
    public List<RagSource> search(String question, Integer maxResultsOverride, Double minScoreOverride) {
        Embedding queryEmbedding = embeddingModel.embed(question).content();
        int max = (maxResultsOverride != null && maxResultsOverride > 0) ? maxResultsOverride : maxResults;
        double min = (minScoreOverride != null) ? minScoreOverride : minScore;

        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(max)
                .minScore(min)
                .build();

        EmbeddingSearchResult<TextSegment> result = embeddingStoreRef.get().search(request);
        List<EmbeddingMatch<TextSegment>> matches = new ArrayList<>(result.matches());
        matches.sort(Comparator.comparingDouble((EmbeddingMatch<TextSegment> m) -> m.score()).reversed());
        return matches.stream()
                .map(this::toRagSource)
                .collect(Collectors.toList());
    }

    private RagSource toRagSource(EmbeddingMatch<TextSegment> match) {
        TextSegment segment = match.embedded();
        return new RagSource(
                segment.text(),
                segment.metadata().getString("nodeType"),
                segment.metadata().getString("nodeName"),
                segment.metadata().getString("nodeId"),
                match.score()
        );
    }

    // ==================== 向量库持久化 ====================

    private boolean loadStoreFromFile() {
        if (storePath == null || storePath.isBlank()) {
            return false;
        }
        try {
            Path path = Paths.get(storePath);
            if (!Files.exists(path)) {
                return false;
            }
            InMemoryEmbeddingStore<TextSegment> loaded = InMemoryEmbeddingStore.fromFile(path);
            embeddingStoreRef.set(loaded);
            return true;
        } catch (Exception e) {
            log.warn("RAG 向量库文件加载失败，将重新向量化: {}", e.getMessage());
            return false;
        }
    }

    private void persistStoreToFile() {
        if (storePath == null || storePath.isBlank()) {
            return;
        }
        try {
            Path path = Paths.get(storePath);
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            ((InMemoryEmbeddingStore<TextSegment>) embeddingStoreRef.get()).serializeToFile(path);
            log.info("RAG 向量库已持久化: {}", storePath);
        } catch (Exception e) {
            log.warn("RAG 向量库持久化失败: {}", e.getMessage());
        }
    }

    /** 持久化文档计数元信息（向量库文件不包含计数，需单独保存） */
    private void persistMetaToFile() {
        if (storePath == null || storePath.isBlank()) {
            return;
        }
        try {
            Path metaPath = Paths.get(storePath + ".meta");
            Files.writeString(metaPath, graphDocumentCount + "," + kbDocumentCount);
        } catch (Exception e) {
            log.warn("RAG 向量库元信息持久化失败: {}", e.getMessage());
        }
    }

    private void loadMetaFromFile() {
        if (storePath == null || storePath.isBlank()) {
            return;
        }
        try {
            Path metaPath = Paths.get(storePath + ".meta");
            if (Files.exists(metaPath)) {
                String[] parts = Files.readString(metaPath).split(",");
                if (parts.length >= 2) {
                    graphDocumentCount = Integer.parseInt(parts[0].trim());
                    kbDocumentCount = Integer.parseInt(parts[1].trim());
                }
            }
        } catch (Exception e) {
            log.warn("RAG 向量库元信息加载失败: {}", e.getMessage());
        }
    }

    // ==================== 状态与兼容方法 ====================

    /** 图谱节点文档数（旧接口命名保留） */
    public int getIngestedDocumentCount() {
        return graphDocumentCount;
    }

    /** 知识库总文档数（图谱 + 内置医疗知识库） */
    public int getKnowledgeBaseSize() {
        return graphDocumentCount + kbDocumentCount;
    }

    @Async
    public void triggerReindexAsync() {
        try {
            ingestKnowledgeBase();
        } catch (Exception e) {
            log.warn("图谱变更后异步重建向量索引失败: {}", e.getMessage());
        }
    }
}
