package com.dteema.dteema;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** A client device with its own signing key. The other keys are random, as the server only stores them. */
class TestDevice {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    final KeyPair signingKeys;
    final String identityKey = randomKey();
    final BlockingQueue<JsonNode> received = new LinkedBlockingQueue<>();
    String username;
    String id;
    String accessToken;
    String refreshToken;
    WebSocket socket;

    TestDevice() throws Exception {
        signingKeys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    String signingKey() {
        byte[] encoded = signingKeys.getPublic().getEncoded();
        return base64(Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length));
    }

    String signedKey(String keyId) throws Exception {
        String key = randomKey();
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(signingKeys.getPrivate());
        signer.update(key.getBytes(StandardCharsets.UTF_8));
        return "{\"keyId\":\"%s\",\"publicKey\":\"%s\",\"signature\":\"%s\"}"
                .formatted(keyId, key, base64(signer.sign()));
    }

    String registration(int oneTimeKeys) throws Exception {
        return "{\"refreshToken\":\"%s\",\"name\":\"Test\",\"identityKey\":\"%s\",\"signingKey\":\"%s\",\"fallbackKey\":%s,\"oneTimeKeys\":%s}"
                .formatted(refreshToken, identityKey, signingKey(), signedKey("fallback"), signedKeys(oneTimeKeys));
    }

    String signedKeys(int count) {
        return IntStream.range(0, count).mapToObj(i -> {
            try {
                return signedKey("key" + i);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }).collect(Collectors.joining(",", "[", "]"));
    }

    void connect(HttpClient http, int port, String sessionId) throws Exception {
        URI uri = URI.create("ws://localhost:%d/ws/chat/%s?deviceId=%s&access_token=%s"
                .formatted(port, sessionId, id, accessToken));
        socket = http.newWebSocketBuilder().buildAsync(uri, new WebSocket.Listener() {
            private final StringBuilder text = new StringBuilder();

            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                text.append(data);
                if (last) {
                    received.add(JSON.readTree(text.toString()));
                    text.setLength(0);
                }
                webSocket.request(1);
                return null;
            }
        }).get(5, TimeUnit.SECONDS);
    }

    void send(String json) throws Exception {
        socket.sendText(json, true).get(5, TimeUnit.SECONDS);
    }

    JsonNode next() throws Exception {
        JsonNode message = received.poll(5, TimeUnit.SECONDS);
        if (message == null) {
            throw new AssertionError("Nothing was received within 5 seconds");
        }
        return message;
    }

    private static String randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return base64(key);
    }

    // Olm leaves out the base64 padding, so the tests do too.
    private static String base64(byte[] bytes) {
        return Base64.getEncoder().withoutPadding().encodeToString(bytes);
    }
}
