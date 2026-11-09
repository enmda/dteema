package com.dteema.dteema;

import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorStatusIntegrationTest extends IntegrationTestBase {

    @Test
    void malformedJsonReturns400() throws Exception {
        assertThat(post("/api/auth/register", "{not json", null).statusCode()).isEqualTo(400);
    }

    @Test
    void invalidIdInPathReturns400() throws Exception {
        HttpResponse<String> response = get("/api/chat/sessions/not-a-uuid/messages", newUserToken());

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void unknownRouteWithValidTokenReturns404() throws Exception {
        assertThat(get("/api/does-not-exist", newUserToken()).statusCode()).isEqualTo(404);
    }

    @Test
    void wrongHttpMethodWithValidTokenReturns405() throws Exception {
        assertThat(get("/api/chat/sessions", newUserToken()).statusCode()).isEqualTo(405);
    }

    @Test
    void missingChatSessionReturns404() throws Exception {
        String path = "/api/chat/sessions/" + UUID.randomUUID() + "/messages";

        assertThat(get(path, newUserToken()).statusCode()).isEqualTo(404);
    }

    @Test
    void readingAnotherUsersChatReturns403() throws Exception {
        String sessionId = body(post("/api/chat/sessions", "", newUserToken())).get("sessionId").asString();

        HttpResponse<String> response = get("/api/chat/sessions/" + sessionId + "/messages", newUserToken());

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void authenticationFailuresStillReturn401() throws Exception {
        String name = uniqueName();
        register(name, name + "@example.com");

        assertThat(login(name, "wrong-password").statusCode()).isEqualTo(401);
        assertThat(get("/api/socialmedia/posts/feed", null).statusCode()).isEqualTo(401);
        assertThat(get("/api/does-not-exist", null).statusCode()).isEqualTo(401);
        assertThat(get("/api/socialmedia/posts/feed", "invalid-token").statusCode()).isEqualTo(401);
    }
}
