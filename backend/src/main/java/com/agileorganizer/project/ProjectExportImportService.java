package com.agileorganizer.project;

import com.agileorganizer.audit.AuditLogService;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.*;
import com.agileorganizer.item.dto.BacklogItemResponse;
import com.agileorganizer.project.dto.ImportItemsResponse;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class ProjectExportImportService {

    private static final Set<Integer> VALID_STORY_POINTS = Set.of(1, 2, 3, 5, 8, 13);

    private final BacklogItemRepository backlogItemRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ProjectRepository projectRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    public ProjectExportImportService(BacklogItemRepository backlogItemRepository,
                                      ChecklistItemRepository checklistItemRepository,
                                      ProjectRepository projectRepository,
                                      TeamAccessGuard teamAccessGuard,
                                      AuditLogService auditLogService,
                                      ObjectMapper objectMapper) {
        this.backlogItemRepository = backlogItemRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.projectRepository = projectRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.auditLogService = auditLogService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public byte[] exportProject(UUID projectId, UUID userId, String format) {
        teamAccessGuard.requireProjectMembership(projectId, userId);
        List<BacklogItem> items = backlogItemRepository
                .findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);

        String normalized = format != null ? format.trim().toLowerCase(Locale.ROOT) : "json";
        if ("json".equals(normalized)) {
            List<BacklogItemResponse> responses = items.stream()
                    .map(item -> BacklogItemResponse.from(
                            item,
                            checklistItemRepository.countByItemId(item.getId()),
                            checklistItemRepository.countByItemIdAndIsCompletedTrue(item.getId()),
                            List.of(),
                            List.of()
                    ))
                    .toList();
            try {
                return objectMapper.writeValueAsBytes(responses);
            } catch (Exception ex) {
                throw new BusinessException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "INTERNAL_ERROR",
                        "No se pudo serializar la exportación JSON.",
                        "Inténtalo de nuevo más tarde."
                );
            }
        }
        if ("csv".equals(normalized)) {
            StringBuilder sb = new StringBuilder();
            sb.append("itemKey,title,description,type,status,storyPoints,priority,keywords,isBlocked,blockReason\n");
            for (BacklogItem item : items) {
                sb.append(csvEscape(item.getItemKey())).append(',')
                        .append(csvEscape(item.getTitle())).append(',')
                        .append(csvEscape(item.getDescription())).append(',')
                        .append(csvEscape(item.getType().name())).append(',')
                        .append(csvEscape(item.getStatus().name())).append(',')
                        .append(item.getStoryPoints() != null ? item.getStoryPoints() : "").append(',')
                        .append(csvEscape(item.getPriority().name())).append(',')
                        .append(csvEscape(item.getKeywords() != null ? String.join(";", item.getKeywords()) : "")).append(',')
                        .append(Boolean.TRUE.equals(item.getIsBlocked())).append(',')
                        .append(csvEscape(item.getBlockReason()))
                        .append('\n');
            }
            return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
        throw new BusinessException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Formato de exportación no soportado: '" + format + "'.",
                "Usa format=json o format=csv."
        );
    }

    @Transactional
    public ImportItemsResponse importProject(UUID projectId, UUID userId, String rawBody, String contentType) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectRole(
                projectId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        Project project = ctx.project();
        User actor = ctx.membership().getUser();

        if (rawBody == null || rawBody.isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El cuerpo de importación está vacío.",
                    "Envía un array JSON, un objeto { \"items\": [...] } o un CSV con cabecera."
            );
        }

        String trimmed = rawBody.trim();
        boolean isCsv = (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("csv"))
                || (!trimmed.startsWith("[") && !trimmed.startsWith("{"));

        List<ParsedRow> rows = isCsv ? parseCsv(trimmed) : parseJson(trimmed);
        if (rows.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "No se encontraron tareas válidas para importar.",
                    "Asegúrate de incluir al menos una fila con campo 'title'."
            );
        }

        List<BacklogItemResponse> createdResponses = new ArrayList<>();
        int seq = project.getItemSequence();
        for (ParsedRow row : rows) {
            if (row.title == null || row.title.isBlank()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Todas las tareas importadas deben tener un título (title) no vacío.",
                        "Revisa el archivo e inténtalo de nuevo."
                );
            }
            if (row.storyPoints != null && !VALID_STORY_POINTS.contains(row.storyPoints)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "storyPoints inválido en '" + row.title + "': " + row.storyPoints + ".",
                        "Usa valores Fibonacci válidos: 1, 2, 3, 5, 8 o 13."
                );
            }
            seq++;
            BacklogItem item = new BacklogItem();
            item.setProject(project);
            item.setItemKey(project.getProjectKey() + "-" + seq);
            item.setTitle(row.title.trim());
            item.setDescription(row.description);
            item.setType(row.type != null ? row.type : ItemType.TASK);
            item.setStatus(row.status != null ? row.status : ItemStatus.BACKLOG);
            item.setPriority(row.priority != null ? row.priority : Priority.MEDIUM);
            item.setStoryPoints(row.storyPoints);
            item.setKeywords(row.keywords != null ? row.keywords : List.of());
            item.setIsBlocked(Boolean.TRUE.equals(row.isBlocked));
            item.setBlockReason(row.blockReason);
            item.setPosition(seq);

            if (item.getStatus() == ItemStatus.IN_PROGRESS) {
                item.setStartedAt(Instant.now());
            } else if (item.getStatus() == ItemStatus.DONE) {
                Instant now = Instant.now();
                item.setStartedAt(now);
                item.setCompletedAt(now);
            }

            item = backlogItemRepository.saveAndFlush(item);
            auditLogService.log(project, item, null, actor, "status", null, item.getStatus().name());
            createdResponses.add(BacklogItemResponse.from(item, 0, 0, List.of(), List.of()));
        }

        project.setItemSequence(seq);
        projectRepository.save(project);

        return new ImportItemsResponse(createdResponses.size(), createdResponses);
    }

    private List<ParsedRow> parseJson(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode array = root.isArray() ? root : root.get("items");
            if (array == null || !array.isArray()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Formato JSON inválido para importación.",
                        "Envía un array JSON [...] o un objeto { \"items\": [...] }."
                );
            }
            List<ParsedRow> rows = new ArrayList<>();
            for (JsonNode node : array) {
                List<String> keywords = new ArrayList<>();
                if (node.has("keywords") && node.get("keywords").isArray()) {
                    for (JsonNode kw : node.get("keywords")) {
                        if (!kw.isNull() && !kw.asText().isBlank()) {
                            keywords.add(kw.asText().trim());
                        }
                    }
                }
                Integer sp = node.hasNonNull("storyPoints") ? node.get("storyPoints").asInt() : null;
                rows.add(new ParsedRow(
                        textOrNull(node, "title"),
                        textOrNull(node, "description"),
                        parseEnum(ItemType.class, textOrNull(node, "type"), "type"),
                        parseEnum(ItemStatus.class, textOrNull(node, "status"), "status"),
                        sp,
                        parseEnum(Priority.class, textOrNull(node, "priority"), "priority"),
                        keywords,
                        node.hasNonNull("isBlocked") && node.get("isBlocked").asBoolean(),
                        textOrNull(node, "blockReason")
                ));
            }
            return rows;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "No se pudo parsear el JSON de importación.",
                    "Verifica que la sintaxis JSON sea válida."
            );
        }
    }

    private List<ParsedRow> parseCsv(String csv) {
        String[] lines = csv.split("\\r?\\n");
        if (lines.length < 2) {
            return List.of();
        }
        List<String> headers = splitCsvLine(lines[0]).stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT))
                .toList();

        List<ParsedRow> rows = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            List<String> values = splitCsvLine(lines[i]);
            Map<String, String> map = new HashMap<>();
            for (int c = 0; c < headers.size() && c < values.size(); c++) {
                map.put(headers.get(c), values.get(c).trim());
            }
            String spStr = map.get("storypoints");
            Integer sp = null;
            if (spStr != null && !spStr.isEmpty()) {
                try {
                    sp = Integer.parseInt(spStr);
                } catch (NumberFormatException ex) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Valor numérico inválido en storyPoints: '" + spStr + "'.",
                            "Usa valores enteros Fibonacci: 1, 2, 3, 5, 8 o 13."
                    );
                }
            }
            String kwStr = map.get("keywords");
            List<String> keywords = (kwStr != null && !kwStr.isEmpty())
                    ? Arrays.stream(kwStr.split(";")).map(String::trim).filter(s -> !s.isEmpty()).toList()
                    : List.of();
            rows.add(new ParsedRow(
                    blankToNull(map.get("title")),
                    blankToNull(map.get("description")),
                    parseEnum(ItemType.class, blankToNull(map.get("type")), "type"),
                    parseEnum(ItemStatus.class, blankToNull(map.get("status")), "status"),
                    sp,
                    parseEnum(Priority.class, blankToNull(map.get("priority")), "priority"),
                    keywords,
                    Boolean.parseBoolean(map.getOrDefault("isblocked", "false")),
                    blankToNull(map.get("blockreason"))
            ));
        }
        return rows;
    }

    private List<String> splitCsvLine(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    result.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        result.add(current.toString());
        return result;
    }

    private String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private String textOrNull(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return null;
        }
        return blankToNull(node.get(field).asText());
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Valor inválido '" + raw + "' para el campo '" + fieldName + "'.",
                    "Valores permitidos: " + Arrays.toString(enumType.getEnumConstants())
            );
        }
    }

    private record ParsedRow(
            String title,
            String description,
            ItemType type,
            ItemStatus status,
            Integer storyPoints,
            Priority priority,
            List<String> keywords,
            Boolean isBlocked,
            String blockReason
    ) {
    }
}
