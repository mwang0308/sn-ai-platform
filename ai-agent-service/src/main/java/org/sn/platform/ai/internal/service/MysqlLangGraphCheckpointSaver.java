package org.sn.platform.ai.internal.service;

import java.util.LinkedList;
import java.util.List;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.checkpoint.AbstractCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.Checkpoint;
import org.bsc.langgraph4j.serializer.plain_text.jackson.JacksonCheckpointListSerializer;
import org.sn.platform.ai.internal.persistence.LangGraphCheckpointEntity;
import org.sn.platform.ai.internal.persistence.LangGraphCheckpointRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class MysqlLangGraphCheckpointSaver extends AbstractCheckpointSaver {

    private final LangGraphCheckpointRepository repository;
    private final JacksonCheckpointListSerializer checkpointsSerializer;

    public MysqlLangGraphCheckpointSaver(
            LangGraphCheckpointRepository repository,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.checkpointsSerializer = new JacksonCheckpointListSerializer(new ExpenseLangGraphService.ExpenseStateSerializer(objectMapper));
    }

    @Override
    protected LinkedList<Checkpoint> loadCheckpoints(RunnableConfig config) throws Exception {
        return repository.findById(threadId(config))
                .map(LangGraphCheckpointEntity::getCheckpointJson)
                .filter(json -> json != null && !json.isBlank())
                .map(this::read)
                .orElseGet(LinkedList::new);
    }

    @Override
    protected void insertedCheckpoint(RunnableConfig config, LinkedList<Checkpoint> checkpoints, Checkpoint checkpoint) throws Exception {
        save(config, checkpoints);
    }

    @Override
    protected void updatedCheckpoint(RunnableConfig config, LinkedList<Checkpoint> checkpoints, Checkpoint checkpoint) throws Exception {
        save(config, checkpoints);
    }

    @Override
    protected Tag releaseCheckpoints(RunnableConfig config, LinkedList<Checkpoint> checkpoints) throws Exception {
        String threadId = threadId(config);
        repository.findById(threadId).ifPresent(entity -> {
            try {
                entity.setReleasedJson(checkpointsSerializer.writeDataAsString(checkpoints));
                entity.setCheckpointJson("[]");
                repository.save(entity);
            } catch (Exception ex) {
                throw new IllegalStateException("保存 LangGraph 已释放 checkpoint 失败，threadId=" + threadId, ex);
            }
        });
        return new Tag(threadId, checkpoints == null ? List.of() : checkpoints);
    }

    public void delete(RunnableConfig config) {
        repository.deleteById(threadId(config));
    }

    private void save(RunnableConfig config, LinkedList<Checkpoint> checkpoints) throws Exception {
        String threadId = threadId(config);
        LangGraphCheckpointEntity entity = repository.findById(threadId).orElseGet(() -> {
            LangGraphCheckpointEntity item = new LangGraphCheckpointEntity();
            item.setThreadId(threadId);
            return item;
        });
        entity.setCheckpointJson(checkpointsSerializer.writeDataAsString(checkpoints));
        repository.save(entity);
    }

    private LinkedList<Checkpoint> read(String json) {
        try {
            return checkpointsSerializer.readDataFromString(json);
        } catch (Exception ex) {
            throw new IllegalStateException("读取 LangGraph checkpoint 失败", ex);
        }
    }
}
