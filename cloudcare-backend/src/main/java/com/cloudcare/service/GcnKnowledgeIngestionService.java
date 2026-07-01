package com.cloudcare.service;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Service
public class GcnKnowledgeIngestionService {

    @Autowired
    private GCNService gcnService;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Value("${langchain4j.rag.max-results:5}")
    private int maxResults;

    @Value("${langchain4j.rag.min-score:0.6}")
    private double minScore;

    @Value("${langchain4j.rag.auto-ingest-on-startup:true}")
    private boolean autoIngestOnStartup;

    private final AtomicReference<EmbeddingStore<TextSegment>> embeddingStoreRef =
            new AtomicReference<>(new InMemoryEmbeddingStore<>());

    private volatile int ingestedDocumentCount;

    @PostConstruct
    public void init() {
        if (autoIngestOnStartup) {
            try {
                ingestGcnKnowledge();
            } catch (Exception e) {
                log.warn("GCN 知识图谱向量化初始化失败，可通过 /knowledge-graph/rag/reindex 手动重建: {}", e.getMessage());
            }
        }
    }

    public synchronized int ingestGcnKnowledge() {
        List<Document> documents = gcnService.buildGcnDocuments();
        if (documents.isEmpty()) {
            log.warn("GCN 知识图谱为空，跳过向量化");
            ingestedDocumentCount = 0;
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
        ingestedDocumentCount = documents.size();

        log.info("GCN 知识图谱向量化完成，共 {} 个节点文档", ingestedDocumentCount);
        return ingestedDocumentCount;
    }

    public ContentRetriever contentRetriever() {
        return EmbeddingStoreContentRetriever.builder()
                .embeddingStore(embeddingStoreRef.get())
                .embeddingModel(embeddingModel)
                .maxResults(maxResults)
                .minScore(minScore)
                .build();
    }

    public int getIngestedDocumentCount() {
        return ingestedDocumentCount;
    }

    @Async
    public void triggerReindexAsync() {
        try {
            ingestGcnKnowledge();
        } catch (Exception e) {
            log.warn("图谱变更后异步重建向量索引失败: {}", e.getMessage());
        }
    }
}
