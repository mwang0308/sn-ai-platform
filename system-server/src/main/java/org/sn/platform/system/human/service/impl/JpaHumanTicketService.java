package org.sn.platform.system.human.service.impl;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.system.human.dto.CreateHumanTicketRequest;
import org.sn.platform.system.human.dto.HumanTicketDto;
import org.sn.platform.system.human.dto.HumanTicketStatus;
import org.sn.platform.system.human.persistence.HumanTicketEntity;
import org.sn.platform.system.human.persistence.HumanTicketRepository;
import org.sn.platform.system.human.service.HumanTicketService;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Primary
public class JpaHumanTicketService implements HumanTicketService {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final Logger log = LoggerFactory.getLogger(JpaHumanTicketService.class);

    private final HumanTicketRepository repo;

    public JpaHumanTicketService(HumanTicketRepository repo) {
        this.repo = repo;
    }

    @Override
    public List<HumanTicketDto> listTickets() {
        log.info("[HumanTicketService] 查询人工工单列表");
        return repo.findTop100ByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Override
    @Transactional
    public HumanTicketDto createTicket(CreateHumanTicketRequest request) {
        HumanTicketEntity e = new HumanTicketEntity();
        e.setTicketId("ticket-" + UUID.randomUUID().toString().substring(0, 8));
        e.setConversationId(request.conversationId());
        e.setUserId(request.userId());
        e.setQuestion(request.question());
        e.setStatus(HumanTicketStatus.WAITING_HUMAN.name());
        e.setAdvisorName(null);
        e.setCreatedAt(Instant.now());
        e.setAcceptedAt(null);
        e.setClosedAt(null);
        HumanTicketDto dto = toDto(repo.save(e));
        log.info("[HumanTicketService] 工单已创建 ticketId={} conversationId={} userId={} status={}",
                dto.ticketId(), dto.conversationId(), dto.userId(), dto.status());
        return dto;
    }

    @Override
    @Transactional
    public HumanTicketDto acceptTicket(String ticketId, String advisorName) {
        HumanTicketEntity e = repo.findById(ticketId).orElseThrow(() -> new IllegalArgumentException("Ticket not found: " + ticketId));
        e.setStatus(HumanTicketStatus.IN_PROGRESS.name());
        e.setAdvisorName(advisorName);
        e.setAcceptedAt(Instant.now());
        HumanTicketDto dto = toDto(repo.save(e));
        log.info("[HumanTicketService] 工单已接单 ticketId={} conversationId={} advisorName={} status={}",
                dto.ticketId(), dto.conversationId(), dto.advisorName(), dto.status());
        return dto;
    }

    @Override
    @Transactional
    public HumanTicketDto closeTicket(String ticketId, String advisorName) {
        HumanTicketEntity e = repo.findById(ticketId).orElseThrow(() -> new IllegalArgumentException("Ticket not found: " + ticketId));
        e.setStatus(HumanTicketStatus.CLOSED.name());
        if (e.getAdvisorName() == null || e.getAdvisorName().isBlank()) {
            e.setAdvisorName(advisorName);
        }
        e.setClosedAt(Instant.now());
        HumanTicketDto dto = toDto(repo.save(e));
        log.info("[HumanTicketService] 工单已结单 ticketId={} conversationId={} advisorName={} status={}",
                dto.ticketId(), dto.conversationId(), dto.advisorName(), dto.status());
        return dto;
    }

    private HumanTicketDto toDto(HumanTicketEntity e) {
        return new HumanTicketDto(
                e.getTicketId(),
                e.getConversationId(),
                e.getUserId(),
                e.getQuestion(),
                HumanTicketStatus.valueOf(e.getStatus()),
                e.getAdvisorName(),
                toLdt(e.getCreatedAt()),
                toLdt(e.getAcceptedAt()),
                toLdt(e.getClosedAt())
        );
    }

    private static LocalDateTime toLdt(Instant i) {
        return i == null ? null : LocalDateTime.ofInstant(i, ZONE);
    }
}
