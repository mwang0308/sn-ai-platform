package org.sn.platform.common.kb;

public final class FrontIndexConfigKeys {

    public static final String SOURCE_CHUNK_SIZE = "sourceChunkSize";
    public static final String SOURCE_CHUNK_OVERLAP = "sourceChunkOverlap";
    public static final String MIN_CHUNK_LENGTH = "minChunkLength";

    public static final String PARENT_CHUNK_SIZE = "parentChunkSize";
    public static final String PARENT_OVERLAP = "parentOverlap";
    public static final String CHILD_CHUNK_SIZE = "childChunkSize";
    public static final String CHILD_OVERLAP = "childOverlap";

    public static final String SUMMARY_SENTENCE_COUNT = "summarySentenceCount";
    public static final String HYPOTHETICAL_QUESTION_COUNT = "hypotheticalQuestionCount";
    public static final String METADATA_KEYWORD_COUNT = "metadataKeywordCount";
    public static final String VECTOR_RECALL_COUNT = "vectorRecallCount";

    private FrontIndexConfigKeys() {
    }
}
