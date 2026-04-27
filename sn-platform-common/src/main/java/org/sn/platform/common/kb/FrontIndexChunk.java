package org.sn.platform.common.kb;

/**
 * 前索引切片结果。
 */
public record FrontIndexChunk(
        String text,
        String chunkRole,
        String parentRef,
        Integer orderNo
) {
}
