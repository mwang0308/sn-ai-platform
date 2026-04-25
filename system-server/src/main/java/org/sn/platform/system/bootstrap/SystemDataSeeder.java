package org.sn.platform.system.bootstrap;

import java.time.Instant;
import java.util.List;
import org.sn.platform.system.kb.persistence.KbDirectoryEntity;
import org.sn.platform.system.kb.persistence.KbDirectoryRepository;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyEntity;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class SystemDataSeeder implements CommandLineRunner {

    private final KbDirectoryRepository directoryRepo;
    private final KbRetrievalStrategyRepository strategyRepo;

    public SystemDataSeeder(KbDirectoryRepository directoryRepo, KbRetrievalStrategyRepository strategyRepo) {
        this.directoryRepo = directoryRepo;
        this.strategyRepo = strategyRepo;
    }

    @Override
    public void run(String... args) {
        seedDirectories();
        seedStrategies();
    }

    private void seedDirectories() {
        if (directoryRepo.count() > 0) {
            return;
        }
        Instant now = Instant.now();
        directoryRepo.saveAll(List.of(
                dir("dir-001", "制度手册", 12, "企业制度、员工手册、审批规范和组织管理文件。", now),
                dir("dir-002", "报账流程", 8, "差旅报销、日常费用报销、票据规范和财务审批说明。", now),
                dir("dir-003", "常见问题", 24, "覆盖日常咨询场景，用于高频问题沉淀与快速召回。", now)
        ));
    }

    private void seedStrategies() {
        if (strategyRepo.count() > 0) {
            return;
        }
        Instant now = Instant.now();

        strategyRepo.saveAll(List.of(
                strategy("GLOBAL_HYBRID", "混合检索", "全局默认", "GLOBAL", "global",
                        8, 30, 8, 0.62, true, true, true, true,
                        "稠密召回 + 关键词召回组合，用于制度和 FAQ 混合场景。",
                        "[\"Dense\",\"Sparse\",\"Rerank\"]", now),
                strategy("FAQ_PRECISE", "精准问答", "目录：常见问题", "DIRECTORY", "dir-003",
                        5, 15, 5, 0.76, false, false, true, false,
                        "面向高频标准问法，强调相似度阈值和召回速度。",
                        "[\"Threshold\",\"TopK\",\"FAQ\"]", now),
                strategy("EXPENSE_LONG_DOC", "长文档增强", "目录：报账流程", "DIRECTORY", "dir-002",
                        8, 40, 10, 0.58, true, true, true, true,
                        "更适合制度长文档，结合父子分片和上下文压缩。",
                        "[\"ParentChild\",\"Compress\",\"LongDoc\"]", now)
        ));
    }

    private static KbDirectoryEntity dir(String id, String name, int docCount, String desc, Instant now) {
        KbDirectoryEntity e = new KbDirectoryEntity();
        e.setId(id);
        e.setName(name);
        e.setDocCount(docCount);
        e.setDescription(desc);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        return e;
    }

    private static KbRetrievalStrategyEntity strategy(
            String code,
            String name,
            String scopeLabel,
            String scopeType,
            String scopeId,
            int recallTopK,
            int candidateTopK,
            int rerankTopN,
            double similarityThreshold,
            boolean enableQueryRewrite,
            boolean enableMultiQuery,
            boolean enableRerank,
            boolean enableCompress,
            String description,
            String tagsJson,
            Instant now
    ) {
        KbRetrievalStrategyEntity e = new KbRetrievalStrategyEntity();
        e.setStrategyCode(code);
        e.setName(name);
        e.setScopeLabel(scopeLabel);
        e.setScopeType(scopeType);
        e.setScopeId(scopeId);
        e.setRecallTopK(recallTopK);
        e.setCandidateTopK(candidateTopK);
        e.setRerankTopN(rerankTopN);
        e.setSimilarityThreshold(similarityThreshold);
        e.setEnableQueryRewrite(enableQueryRewrite);
        e.setEnableMultiQuery(enableMultiQuery);
        e.setEnableRerank(enableRerank);
        e.setEnableCompress(enableCompress);
        e.setDescription(description);
        e.setTagsJson(tagsJson);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        return e;
    }
}

