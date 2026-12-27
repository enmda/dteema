package com.dteema.dteema;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class TimestampIntegrationTest extends IntegrationTestBase {

    @Test
    void createdPostReturnsItsTimestamps() throws Exception {
        HttpResponse<String> response = post("/api/socialmedia/posts", "{\"content\":\"hello\"}", newUserToken());

        assertThat(response.statusCode()).isEqualTo(201);
        assertIsTimestamp(body(response).get("createdAt"));
        assertIsTimestamp(body(response).get("updatedAt"));
    }

    private void assertIsTimestamp(JsonNode value) {
        assertThat(value.isNull()).as("timestamp must not be null").isFalse();
        assertThat(LocalDateTime.parse(value.asString())).isBeforeOrEqualTo(LocalDateTime.now());
    }
}
