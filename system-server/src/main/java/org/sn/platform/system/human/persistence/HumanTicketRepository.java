package org.sn.platform.system.human.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HumanTicketRepository extends JpaRepository<HumanTicketEntity, String> {
    List<HumanTicketEntity> findTop100ByOrderByCreatedAtDesc();
}

