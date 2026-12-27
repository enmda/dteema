package com.dteema.dteema;

import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class MultiDeviceLoginIntegrationTest extends IntegrationTestBase {

    @Test
    void secondLoginKeepsTheFirstOneActive() throws Exception {
        String name = registeredUser();
        String first = refreshTokenFrom(login(name, PASSWORD));
        String second = refreshTokenFrom(login(name, PASSWORD));

        assertThat(refresh(first).statusCode()).isEqualTo(200);
        assertThat(refresh(second).statusCode()).isEqualTo(200);
    }

    @Test
    void logoutOnlyEndsThatLogin() throws Exception {
        String name = registeredUser();
        String first = refreshTokenFrom(login(name, PASSWORD));
        String second = refreshTokenFrom(login(name, PASSWORD));

        assertThat(post("/api/auth/logout", refreshBody(first), null).statusCode()).isEqualTo(204);

        assertThat(refresh(first).statusCode()).isEqualTo(401);
        assertThat(refresh(second).statusCode()).isEqualTo(200);
    }

    @Test
    void simultaneousLoginsAllSucceedAndDoNotLockTheUserOut() throws Exception {
        String name = registeredUser();
        Callable<Integer> login = () -> login(name, PASSWORD).statusCode();

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            for (Future<Integer> status : pool.invokeAll(Collections.nCopies(10, login))) {
                statuses.add(status.get());
            }
        }

        assertThat(statuses).containsOnly(200);
        assertThat(login(name, PASSWORD).statusCode()).isEqualTo(200);
    }

    private String registeredUser() throws Exception {
        String name = uniqueName();
        register(name, name + "@example.com");
        return name;
    }

    private String refreshTokenFrom(HttpResponse<String> login) {
        return body(login).get("refreshToken").asString();
    }

    private HttpResponse<String> refresh(String token) throws Exception {
        return post("/api/auth/refresh", refreshBody(token), null);
    }

    private String refreshBody(String token) {
        return "{\"refreshToken\":\"%s\"}".formatted(token);
    }
}
