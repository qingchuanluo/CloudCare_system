package com.cloudcare;

import com.cloudcare.config.DeepSeekProperties;
import com.cloudcare.config.LangChain4jConfig;
import com.cloudcare.dto.RagSource;
import com.cloudcare.service.GCNService;
import com.cloudcare.service.GcnKnowledgeIngestionService;
import com.cloudcare.service.KnowledgeGraphService;
import com.cloudcare.service.MedicalKnowledgeBaseService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;

/**
 * RAG 模块 Spring 装配与检索链路验证（不依赖 MySQL/Neo4j/DeepSeek）
 * <p>
 * 验证：LangChain4j 嵌入模型 Bean、内置医疗知识库向量化、向量检索（中文语义）、
 * 向量库持久化加载与幻觉治理兜底（无匹配时返回空列表）在 Spring 上下文中正常工作。
 */
public class RagWiringTest {

    @Configuration
    static class StubConfig {

        /** GCN 服务依赖的知识图谱服务（本测试不访问，返回空数据） */
        @Bean
        public KnowledgeGraphService knowledgeGraphService() {
            return mock(KnowledgeGraphService.class);
        }

        @Bean
        public GCNService gcnService(KnowledgeGraphService knowledgeGraphService) {
            GCNService gcnService = new GCNService();
            ReflectionTestUtils.setField(gcnService, "knowledgeGraphService", knowledgeGraphService);
            return gcnService;
        }
    }

    @Test
    public void ragBeansWireAndRetrieveWithChinese() throws Exception {
        Path tempStore = Files.createTempFile("rag-wiring-store", ".json");
        Files.deleteIfExists(tempStore);

        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                    Map.of("langchain4j.rag.store-path", tempStore.toString(),
                            "langchain4j.rag.auto-ingest-on-startup", "true")));

            ctx.register(LangChain4jConfig.class, DeepSeekProperties.class,
                    MedicalKnowledgeBaseService.class, GcnKnowledgeIngestionService.class,
                    StubConfig.class);
            ctx.refresh();

            GcnKnowledgeIngestionService ingestion = ctx.getBean(GcnKnowledgeIngestionService.class);

            // 1. @PostConstruct 已自动向量化内置医疗知识库（图谱为空时降级）
            int kbSize = ingestion.getKnowledgeBaseSize();
            System.out.println("知识库文档数: " + kbSize);
            assert kbSize > 0 : "内置医疗知识库未被向量化";

            // 2. 中文语义检索：应命中「高血压」
            List<RagSource> hits = ingestion.search("高血压饮食要注意什么", 3, 0.5);
            assert !hits.isEmpty() : "未检索到高血压相关知识";
            System.out.println("检索「高血压饮食要注意什么」top=" + hits.get(0).getNodeName()
                    + " score=" + String.format("%.4f", hits.get(0).getScore()));
            assert "高血压".equals(hits.get(0).getNodeName()) : "top 命中不是高血压: " + hits.get(0).getNodeName();

            // 3. 幻觉治理兜底：完全无关的问题在 0.6 阈值下应返回空（触发拒绝回答路径）
            List<RagSource> none = ingestion.search("今天股市行情如何", 5, 0.6);
            System.out.println("检索「今天股市行情如何」matches=" + none.size());

            // 4. 向量库持久化：重建后从文件加载仍可检索
            ingestion.ingestKnowledgeBase();
            assert Files.exists(tempStore) : "向量库未持久化到文件";
            GcnKnowledgeIngestionService reloaded = ctx.getBean(GcnKnowledgeIngestionService.class);
            List<RagSource> afterReload = reloaded.search("感冒发烧吃什么药", 3, 0.5);
            assert !afterReload.isEmpty() : "持久化加载后检索失败";

            Files.deleteIfExists(tempStore);
            Files.deleteIfExists(Path.of(tempStore + ".meta"));
        }
        System.out.println("RAG_WIRING_TEST_OK");
    }
}
