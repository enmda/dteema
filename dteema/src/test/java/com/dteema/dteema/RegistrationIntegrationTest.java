package com.dteema.dteema;

import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class RegistrationIntegrationTest extends IntegrationTestBase {

    @Test
    void duplicateUsernameIsRejectedRegardlessOfCase() throws Exception {
        String name = uniqueName();
        assertThat(register(name, name + "@example.com").statusCode()).isEqualTo(201);

        HttpResponse<String> duplicate = register(name.toUpperCase(), name + "-other@example.com");

        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(body(duplicate).get("error").asString()).isEqualTo("Username is already taken");
    }

    @Test
    void duplicateEmailIsRejectedRegardlessOfCase() throws Exception {
        String name = uniqueName();
        assertThat(register(name, name + "@example.com").statusCode()).isEqualTo(201);

        HttpResponse<String> duplicate = register(uniqueName(), name.toUpperCase() + "@EXAMPLE.COM");

        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(body(duplicate).get("error").asString()).isEqualTo("Email is already in use");
    }

    @Test
    void simultaneousSignUpsCreateOneAccountThatCanLogIn() throws Exception {
        String name = uniqueName();
        List<Callable<Integer>> signUps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String email = name + i + "@example.com";
            signUps.add(() -> register(name, email).statusCode());
        }

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            for (Future<Integer> status : pool.invokeAll(signUps)) {
                statuses.add(status.get());
            }
        }

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(login(name, PASSWORD).statusCode()).isEqualTo(200);
    }

    @Test
    void loginIgnoresUsernameCase() throws Exception {
        String name = uniqueName();
        register(name.toUpperCase(), name + "@example.com");

        assertThat(login(name, PASSWORD).statusCode()).isEqualTo(200);
    }

    @Test
    void usernameWithSpacesIsRejected() throws Exception {
        assertThat(register("has space", uniqueName() + "@example.com").statusCode()).isEqualTo(400);
    }
}
