package az.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.ArrayList;
import java.util.UUID;

@Component
public class AuditArchive {
    private final ObjectMapper objectMapper;
    private final Path directory;
    private final NavigableSet<EventReference> latestEvents = new TreeSet<>(NEWEST_FIRST);
    private final Map<String, NavigableSet<EventReference>> eventsByResource = new HashMap<>();

    @lombok.Value
    private static class EventReference {
        Instant occurredAt;
        Path file;
    }

    private static final Comparator<EventReference> NEWEST_FIRST =
            Comparator.comparing(EventReference::getOccurredAt).reversed().thenComparing(EventReference::getFile);

    public AuditArchive(ObjectMapper objectMapper, @Value("${audit.directory}") Path directory) throws IOException {
        this.objectMapper = objectMapper;
        this.directory = Files.createDirectories(directory);
        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                indexEvent(objectMapper.readTree(file.toFile()), file);
            }
        }
    }

    @KafkaListener(topics = "banking.audit.v1")
    public synchronized void archive(String payload) throws IOException {
        var event = objectMapper.readTree(payload);
        UUID eventId = UUID.fromString(event.path("eventId").asText());
        Path destination = directory.resolve(eventId + ".json");
        Instant.parse(event.path("occurredAt").asText());
        if (Files.exists(destination)) {
            if (!objectMapper.readTree(destination.toFile()).equals(event)) {
                throw new IOException("Conflicting payload for audit event " + eventId);
            }
            return;
        }

        // A crash during writing must never leave a partial receipt at its final path.
        Path temporaryFile = Files.createTempFile(directory, "audit-", ".tmp");
        try {
            Files.writeString(temporaryFile, payload);
            Files.move(temporaryFile, destination, StandardCopyOption.ATOMIC_MOVE);
            indexEvent(event, destination);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    private void indexEvent(JsonNode event, Path file) {
        var reference = new EventReference(Instant.parse(event.path("occurredAt").asText()), file);
        retainLatest(latestEvents, reference);
        if (event.hasNonNull("resourceId")) {
            var resourceEvents = eventsByResource.computeIfAbsent(event.get("resourceId").asText(),
                    resourceId -> new TreeSet<>(NEWEST_FIRST));
            retainLatest(resourceEvents, reference);
        }
    }

    private void retainLatest(NavigableSet<EventReference> events, EventReference reference) {
        events.add(reference);
        if (events.size() > 100) {
            events.pollLast();
        }
    }

    synchronized List<JsonNode> recentEvents(UUID resourceId) throws IOException {
        var references = resourceId == null ? latestEvents : eventsByResource.get(resourceId.toString());
        if (references == null) {
            return List.of();
        }
        List<JsonNode> events = new ArrayList<>(references.size());
        for (EventReference reference : references) {
            events.add(objectMapper.readTree(reference.getFile().toFile()));
        }
        return events;
    }
}
