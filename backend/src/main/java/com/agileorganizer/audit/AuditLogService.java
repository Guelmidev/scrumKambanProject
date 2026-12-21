package com.agileorganizer.audit;

import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.project.Project;
import com.agileorganizer.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public AuditLog log(Project project, BacklogItem item, UUID sprintId, User actor,
                        String field, String oldValue, String newValue) {
        AuditLog entry = new AuditLog();
        entry.setProject(project);
        entry.setItem(item);
        entry.setSprintId(sprintId);
        entry.setActor(actor);
        entry.setField(field);
        entry.setOldValue(oldValue);
        entry.setNewValue(newValue);
        entry.setCreatedAt(Instant.now());
        return auditLogRepository.save(entry);
    }
}
