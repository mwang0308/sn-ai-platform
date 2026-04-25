package org.sn.platform.system.kb.persistence;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HotwordRecordRepository extends JpaRepository<HotwordRecordEntity, Long> {

    @Query("""
            select r.keyword as keyword, count(r.id) as cnt
            from HotwordRecordEntity r
            where r.recordDate = :date
            group by r.keyword
            order by count(r.id) desc
            """)
    java.util.List<HotwordCountRow> countByDate(@Param("date") LocalDate date);

    interface HotwordCountRow {
        String getKeyword();
        long getCnt();
    }
}

