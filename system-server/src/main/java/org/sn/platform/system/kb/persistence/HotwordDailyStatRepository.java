package org.sn.platform.system.kb.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HotwordDailyStatRepository extends JpaRepository<HotwordDailyStatEntity, Long> {
    Optional<HotwordDailyStatEntity> findByStatDateAndKeyword(LocalDate statDate, String keyword);
    List<HotwordDailyStatEntity> findTop20ByStatDateOrderByCntDesc(LocalDate statDate);
}

