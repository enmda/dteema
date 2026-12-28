package com.dteema.dteema;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

class PostIntegrationTest extends IntegrationTestBase {

    @Test
    void postsNameTheirAuthor() throws Exception {
        String author = uniqueName();
        register(author, author + "@example.com");
        String token = body(login(author, PASSWORD)).get("accessToken").asString();

        JsonNode created = body(post("/api/socialmedia/posts", "{\"content\":\"hello\"}", token));
        assertThat(created.get("authorUsername").asString()).isEqualTo(author);

        JsonNode latest = body(get("/api/socialmedia/posts/feed?size=1", newUserToken())).get("content").get(0);
        assertThat(latest.get("id")).isEqualTo(created.get("id"));
        assertThat(latest.get("authorUsername").asString()).isEqualTo(author);
        assertThat(latest.has("author")).isFalse();
    }
}
