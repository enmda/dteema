package com.dteema.dteema;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TimestampIntegrationTest extends IntegrationTestBase {

    @Test
    void createdPostReturnsItsTimestamps() throws Exception {
        HttpResponse<String> response = post("/api/socialmedia/posts", "{\"content\":\"hello\"}", newUserToken());

        assertThat(response.statusCode()).isEqualTo(201);
        assertIsTimestamp(body(response).get("createdAt"));
        assertIsTimestamp(body(response).get("updatedAt"));
    }

    @Test
    void chatMessageBroadcastReturnsItsTimestamp() throws Exception {
        String token = newUserToken();
        String sessionId = body(post("/api/chat/sessions", "", token)).get("sessionId").asString();
        CompletableFuture<String> received = new CompletableFuture<>();

        WebSocket socket = http.newWebSocketBuilder()
                .header("Authorization", "Bearer " + token)
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/chat/" + sessionId), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        received.complete(data.toString());
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        // The server registers the connection just after the handshake completes.
        Thread.sleep(300);
        socket.sendText("{\"content\":\"hello\"}", true).get(5, TimeUnit.SECONDS);

        JsonNode message = json.readTree(received.get(5, TimeUnit.SECONDS));
        assertThat(message.get("content").asString()).isEqualTo("hello");
        assertIsTimestamp(message.get("createdAt"));

        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
    }

    private void assertIsTimestamp(JsonNode value) {
        assertThat(value.isNull()).as("timestamp must not be null").isFalse();
        assertThat(LocalDateTime.parse(value.asString())).isBeforeOrEqualTo(LocalDateTime.now());
    }
}
