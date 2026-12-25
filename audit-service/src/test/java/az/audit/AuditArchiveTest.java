package az.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditArchiveTest {
    @Test
    void replaySurvivesRestartAndCannotReplaceAnEvent(@TempDir Path directory) throws IOException {
        UUID eventId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T00:00:00Z","action":"LOGIN","outcome":"SUCCESS"}
                """.formatted(eventId);
        new AuditArchive(new ObjectMapper(), directory).archive(payload);
        var archive = new AuditArchive(new ObjectMapper(), directory);
        archive.archive(payload);
        assertThatThrownBy(() -> archive.archive(payload.replace("SUCCESS", "FAILED")))
                .isInstanceOf(IOException.class);
        assertThat(Files.readString(directory.resolve(eventId + ".json"))).isEqualTo(payload);
    }

    @Test
    void rebuildsResourceIndexAndLimitsResults(@TempDir Path directory) throws IOException {
        ObjectMapper objectMapper = new ObjectMapper();
        AuditArchive archive = new AuditArchive(objectMapper, directory);
        UUID resourceId = UUID.randomUUID();
        for (int index = 0; index < 102; index++) {
            archive.archive("""
                    {"eventId":"%s","resourceId":"%s","occurredAt":"%s"}
                    """.formatted(UUID.randomUUID(), resourceId, java.time.Instant.ofEpochSecond(index)));
        }
        var restartedArchive = new AuditArchive(objectMapper, directory);
        assertThat(restartedArchive.recentEvents(null)).hasSize(100);
        var recentEvents = restartedArchive.recentEvents(resourceId);
        assertThat(recentEvents).hasSize(100);
        assertThat(recentEvents.getLast().get("occurredAt").asText()).isEqualTo("1970-01-01T00:00:02Z");
    }
}
