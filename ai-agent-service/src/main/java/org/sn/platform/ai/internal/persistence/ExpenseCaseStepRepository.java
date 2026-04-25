package org.sn.platform.ai.internal.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseCaseStepRepository extends JpaRepository<ExpenseCaseStepEntity, Long> {
    List<ExpenseCaseStepEntity> findByCaseIdOrderByStepNoAsc(String caseId);
    long countByCaseId(String caseId);
}

