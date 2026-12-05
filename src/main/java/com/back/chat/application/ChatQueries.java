package com.back.chat.application;

import com.back.chat.api.ChatDto;
import com.back.chat.application.ChatPromptBuilder.Material;
import com.back.chat.api.ChatDto.DocumentState;
import com.back.chat.api.ChatDto.SourceRes;
import com.back.chat.query.ChatQueryMapper;
import com.back.chat.query.ChatQueryMapper.ChunkHit;
import com.back.chat.query.ChatQueryMapper.DocumentRow;
import com.back.chat.query.ChatQueryMapper.FileRow;
import com.back.group.api.GroupDto.RecordedUserRef;
import com.back.handover.application.DocumentContentCodec;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.ModuleCatalog;
import com.back.handover.domain.ModuleValues;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 챗봇 조회 공용 부품: 검색, 대화 기록, 출처 풀이. 질문(쓰기)과 기록 조회가 함께 쓴다.
 * <p>
 * 출처는 검색 메타데이터(자료 종류와 id)로만 저장하고, 이름·경로·모듈 제목은 읽을 때 붙인다 (정책 6.1 제4항).
 * 그래서 파일 이름을 바꾸면 바뀐 이름이 보이고, 휴지통으로 갔거나 참고 범위를 벗어난 자료는 빠진다.
 */
@Component
@RequiredArgsConstructor
public class ChatQueries {

    private final ChatQueryMapper mapper;
    private final DocumentContentCodec codec;
    private final JsonMapper jsonMapper;

    /** 저장하는 출처 하나: 자료를 가리키는 id만 */
    public record StoredSource(ChatDto.SourceType type, @Nullable Long itemId, @Nullable Integer page,
            @Nullable Long documentId, @Nullable String moduleId) {

        static StoredSource of(ChunkHit hit) {
            return "FILE".equals(hit.sourceType())
                    ? new StoredSource(ChatDto.SourceType.FILE, hit.itemId(), hit.page(), null, null)
                    : new StoredSource(ChatDto.SourceType.DOCUMENT, null, null, hit.documentId(), hit.moduleId());
        }

        /** 같은 파일이나 같은 모듈은 하나로 합친다 */
        String key() {
            return type == ChatDto.SourceType.FILE ? "F" + itemId : "D" + documentId + ":" + moduleId;
        }
    }

    public List<ChunkHit> search(long spaceId, float[] question, int limit) {
        return mapper.search(spaceId, VectorLiteral.of(question), limit);
    }

    /** 질문 벡터로 찾은 자료(프롬프트에 넣을 내용)와 저장할 출처. 검색 순위 순서다 */
    public record Retrieval(List<Material> materials, List<StoredSource> sources) {
    }

    /** 스페이스 안에서 가까운 조각을 찾아, 지금 참고 범위에 있는 자료만 프롬프트 자료로 만든다 */
    public Retrieval retrieve(long spaceId, float[] question, int limit) {
        List<ChunkHit> hits = search(spaceId, question, limit);
        List<StoredSource> sources = sourcesOf(hits);
        return new Retrieval(materials(hits, lookup(spaceId, sources)), sources);
    }

    /** 검색 순위 순서의 자료. 그 사이 참고 범위를 벗어난 자료는 뺀다 */
    private List<Material> materials(List<ChunkHit> hits, Resolved resolved) {
        List<Material> materials = new ArrayList<>();
        for (ChunkHit hit : hits) {
            if (hit.itemId() != null) {
                FileRow file = resolved.files().get(hit.itemId());
                if (file != null) {
                    materials.add(Material.file(file.path(), hit.page(), hit.content()));
                }
                continue;
            }
            DocumentRow document = resolved.documents().get(hit.documentId());
            String title = document == null ? null : moduleTitle(document, hit.moduleId());
            if (title == null) {
                continue;
            }
            materials.add("FROZEN".equals(document.status())
                    ? Material.frozen(document.frozenAt(), document.authorName(), title, hit.content())
                    : Material.draft(document.authorName(), title, hit.content()));
        }
        return materials;
    }

    /** 검색 순위 순서를 지키며 같은 자료를 합친다 */
    public List<StoredSource> sourcesOf(List<ChunkHit> hits) {
        Map<String, StoredSource> sources = new LinkedHashMap<>();
        for (ChunkHit hit : hits) {
            StoredSource source = StoredSource.of(hit);
            sources.putIfAbsent(source.key(), source);
        }
        return List.copyOf(sources.values());
    }

    public String toJson(List<StoredSource> sources) {
        ArrayNode array = jsonMapper.createArrayNode();
        for (StoredSource source : sources) {
            ObjectNode node = array.addObject();
            node.put("type", source.type().name());
            if (source.type() == ChatDto.SourceType.FILE) {
                node.put("itemId", source.itemId());
                if (source.page() != null) {
                    node.put("page", source.page());
                }
            } else {
                node.put("documentId", source.documentId());
                node.put("moduleId", source.moduleId());
            }
        }
        return jsonMapper.writeValueAsString(array);
    }

    /** 저장된 출처를 읽는다. 형식을 알 수 없는 과거 데이터면 null (SRC-05) */
    public @Nullable List<StoredSource> fromJson(@Nullable String json) {
        if (json == null) {
            return null;
        }
        try {
            JsonNode array = jsonMapper.readTree(json);
            if (!array.isArray()) {
                return null;
            }
            List<StoredSource> sources = new ArrayList<>();
            for (JsonNode node : array) {
                ChatDto.SourceType type = ChatDto.SourceType.valueOf(node.get("type").asString());
                sources.add(type == ChatDto.SourceType.FILE
                        ? new StoredSource(type, node.get("itemId").asLong(),
                                node.hasNonNull("page") ? node.get("page").asInt() : null, null, null)
                        : new StoredSource(type, null, null, node.get("documentId").asLong(),
                                node.get("moduleId").asString()));
            }
            return sources;
        } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    /** 출처에 지금의 이름·경로·모듈 제목을 붙인다. 휴지통에 있거나 참고 범위 밖인 자료는 뺀다 */
    public List<SourceRes> resolve(long spaceId, List<StoredSource> sources) {
        return resolve(sources, lookup(spaceId, sources));
    }

    /** {@link #lookup}으로 미리 읽은 자료로 출처를 만든다 */
    public List<SourceRes> resolve(List<StoredSource> sources, Resolved resolved) {
        List<SourceRes> result = new ArrayList<>();
        for (StoredSource source : sources) {
            SourceRes res = source.type() == ChatDto.SourceType.FILE
                    ? fileSource(resolved.files().get(source.itemId()), source.page())
                    : moduleSource(resolved.documents().get(source.documentId()), source.moduleId());
            if (res != null) {
                result.add(res);
            }
        }
        return result;
    }

    /** 여러 메시지의 출처를 한 번에 조회해 붙인다 (메시지마다 다시 조회하지 않는다) */
    public Resolved lookup(long spaceId, Collection<StoredSource> sources) {
        List<Long> itemIds = sources.stream().map(StoredSource::itemId).filter(id -> id != null).distinct().toList();
        List<Long> documentIds = sources.stream().map(StoredSource::documentId).filter(id -> id != null)
                .distinct().toList();
        Map<Long, FileRow> files = itemIds.isEmpty() ? Map.of()
                : mapper.findLiveFiles(spaceId, itemIds).stream()
                        .collect(Collectors.toMap(FileRow::id, Function.identity()));
        Map<Long, DocumentRow> documents = documentIds.isEmpty() ? Map.of()
                : mapper.findScopedDocuments(spaceId, documentIds).stream()
                        .collect(Collectors.toMap(DocumentRow::id, Function.identity()));
        return new Resolved(files, documents);
    }

    public record Resolved(Map<Long, FileRow> files, Map<Long, DocumentRow> documents) {
    }

    public @Nullable SourceRes fileSource(@Nullable FileRow file, @Nullable Integer page) {
        return file == null ? null : SourceRes.file(file.id(), file.name(), file.path(), page);
    }

    public @Nullable SourceRes moduleSource(@Nullable DocumentRow document, @Nullable String moduleId) {
        if (document == null || moduleId == null) {
            return null;
        }
        String title = moduleTitle(document, moduleId);
        if (title == null) {
            return null;
        }
        DocumentState state = DocumentState.valueOf(document.status());
        return SourceRes.module(document.id(), moduleId, title, state,
                state == DocumentState.FROZEN ? document.frozenAt() : null,
                new RecordedUserRef(document.authorId(), document.authorName(), document.authorWithdrawn()));
    }

    /** 문서에 지금 있는 모듈의 제목. 제목 항목이 비었으면 모듈 이름. 모듈이 없어졌으면 null */
    public @Nullable String moduleTitle(DocumentRow document, String moduleId) {
        for (DocumentModule module : codec.fromJson(document.content())) {
            if (module.id().toString().equals(moduleId)) {
                ModuleCatalog.ModuleSpec spec = ModuleCatalog.spec(module.type());
                String title = ModuleValues.text(module.data(), spec.titleField().key());
                return title == null ? spec.label() : title;
            }
        }
        return null;
    }

    public List<ChatQueryMapper.MessageRow> messages(long spaceId, long userId, @Nullable Long cursor, int limit) {
        return mapper.findMessages(spaceId, userId, cursor, limit);
    }

    /** 자료 반영 상태 (정책 6.2 제2항) */
    public ChatDto.KnowledgeRes knowledge(long spaceId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (ChatQueryMapper.StatusCount count : mapper.countFileStatuses(spaceId)) {
            counts.put(count.status(), count.count());
        }
        ChatDto.FileCounts files = new ChatDto.FileCounts(counts.getOrDefault("DONE", 0L),
                counts.getOrDefault("PENDING", 0L), counts.getOrDefault("FAILED", 0L),
                counts.getOrDefault("UNSUPPORTED", 0L));
        List<ChatDto.ProblemRes> problems = mapper.findProblemFiles(spaceId).stream()
                .map(row -> {
                    ChatDto.KnowledgeStatus status = ChatDto.KnowledgeStatus.valueOf(row.status());
                    String errorCode = status == ChatDto.KnowledgeStatus.FAILED ? row.errorCode() : null;
                    return new ChatDto.ProblemRes(row.itemId(), row.name(), row.path(), status, errorCode,
                            KnowledgeMessages.of(status, errorCode));
                })
                .toList();
        List<ChatDto.DocumentStatusRes> documents = mapper.findDocumentStatuses(spaceId).stream()
                .map(row -> new ChatDto.DocumentStatusRes(row.documentId(), DocumentState.valueOf(row.state()),
                        ChatDto.KnowledgeStatus.valueOf(row.status())))
                .toList();
        return new ChatDto.KnowledgeRes(files, problems, documents);
    }
}
