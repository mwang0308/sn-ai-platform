package org.sn.platform.system.kb.storage;

import org.sn.platform.system.kb.persistence.KbDocumentFileEntity;

public interface DocumentFileStorage {

    StoredObject store(String documentId, String fileName, String contentType, byte[] content);

    byte[] load(KbDocumentFileEntity file);

    void delete(KbDocumentFileEntity file);

    record StoredObject(
            String bucket,
            String objectKey
    ) {
    }
}
