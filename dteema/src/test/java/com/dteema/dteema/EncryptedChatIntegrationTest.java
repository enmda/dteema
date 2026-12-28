package com.dteema.dteema;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

class EncryptedChatIntegrationTest extends IntegrationTestBase {

    @Test
    void messageReachesEveryOtherDeviceWithItsOwnCiphertext() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice aliceLaptop = extraDevice(alice);
        TestDevice bob = newUserDevice();
        String chat = chatBetween(alice, bob);
        aliceLaptop.connect(http, port, chat);
        waitUntilConnected();
        String messageId = UUID.randomUUID().toString();

        alice.send(message(messageId, envelope(bob, "Zm9yQm9i"), envelope(aliceLaptop, "Zm9yTGFwdG9w")));

        JsonNode sent = alice.next();
        assertThat(sent.get("type").asString()).isEqualTo("SENT");
        assertThat(sent.get("messageId").asString()).isEqualTo(messageId);
        assertThat(Instant.parse(sent.get("createdAt").asString()))
                .isCloseTo(Instant.now(), org.assertj.core.api.Assertions.within(Duration.ofMinutes(1)));

        JsonNode forBob = bob.next();
        assertThat(forBob.get("type").asString()).isEqualTo("MESSAGE");
        assertThat(forBob.get("envelope").get("ciphertext").asString()).isEqualTo("Zm9yQm9i");
        assertThat(forBob.get("envelope").get("senderDeviceId").asString()).isEqualTo(alice.id);
        assertThat(forBob.get("envelope").get("senderIdentityKey").asString()).isEqualTo(alice.identityKey);
        assertThat(aliceLaptop.next().get("envelope").get("ciphertext").asString()).isEqualTo("Zm9yTGFwdG9w");
        assertThat(alice.received.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void envelopesWaitForAnOfflineDeviceAndAreDeletedOnceAcknowledged() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        String chat = chatBetween(alice, bob);
        bob.socket.sendClose(1000, "offline").get(5, TimeUnit.SECONDS);

        alice.send(message(UUID.randomUUID().toString(), envelope(bob, "Zmlyc3Q=")));
        alice.next();
        alice.send(message(UUID.randomUUID().toString(), envelope(bob, "c2Vjb25k")));
        alice.next();

        JsonNode pending = pending(bob);
        assertThat(pending.size()).isEqualTo(2);
        assertThat(pending.get(0).get("ciphertext").asString()).isEqualTo("Zmlyc3Q=");
        assertThat(pending.get(0).get("sessionId").asString()).isEqualTo(chat);

        String ack = "{\"envelopeIds\":[\"%s\"]}".formatted(pending.get(0).get("id").asString());
        assertThat(post("/api/devices/" + bob.id + "/envelopes/ack", ack, alice.accessToken).statusCode()).isEqualTo(404);
        assertThat(post("/api/devices/" + alice.id + "/envelopes/ack", ack, alice.accessToken).statusCode()).isEqualTo(204);
        assertThat(pending(bob).size()).isEqualTo(2);

        assertThat(post("/api/devices/" + bob.id + "/envelopes/ack", ack, bob.accessToken).statusCode()).isEqualTo(204);
        assertThat(pending(bob).size()).isEqualTo(1);
        assertThat(get("/api/devices/" + bob.id + "/envelopes", alice.accessToken).statusCode()).isEqualTo(404);
    }

    @Test
    void messageThatSkipsADeviceIsRejectedAndNamesIt() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        TestDevice bobPhone = extraDevice(bob);
        TestDevice stranger = newUserDevice();
        chatBetween(alice, bob);

        alice.send(message(UUID.randomUUID().toString(), envelope(bob, "aGk="), envelope(stranger, "aGk=")));

        JsonNode error = alice.next();
        assertThat(error.get("type").asString()).isEqualTo("ERROR");
        assertThat(texts(error.get("missingDevices"))).containsExactly(bobPhone.id);
        assertThat(texts(error.get("unknownDevices"))).containsExactly(stranger.id);
        assertThat(pending(bob).size()).isZero();
        assertThat(pending(stranger).size()).isZero();
    }

    @Test
    void resendingTheSameMessageStoresItOnce() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        chatBetween(alice, bob);
        String message = message(UUID.randomUUID().toString(), envelope(bob, "aGk="));

        alice.send(message);
        JsonNode first = alice.next();
        alice.send(message);
        JsonNode second = alice.next();

        assertThat(second.get("type").asString()).isEqualTo("SENT");
        assertThat(second.get("createdAt")).isEqualTo(first.get("createdAt"));
        assertThat(pending(bob).size()).isEqualTo(1);
    }

    @Test
    void plainTextAndInvalidMessagesAreRejectedWithoutClosingTheConnection() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        chatBetween(alice, bob);

        for (String invalid : List.of(
                "{\"content\":\"hello\"}",
                "not json",
                "null",
                message(UUID.randomUUID().toString(), envelope(bob, "this is not encrypted")),
                message(UUID.randomUUID().toString(), envelope(bob, "aGk="), envelope(bob, "aGk=")))) {
            alice.send(invalid);
            assertThat(alice.next().get("type").asString()).as(invalid).isEqualTo("ERROR");
        }

        alice.send(message(UUID.randomUUID().toString(), envelope(bob, "aGk=")));
        assertThat(alice.next().get("type").asString()).isEqualTo("SENT");
    }

    @Test
    void largestAllowedMessageToEveryDeviceIsAccepted() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        TestDevice[] others = new TestDevice[9];
        for (int i = 0; i < 4; i++) {
            others[i] = extraDevice(alice);
            others[i + 4] = extraDevice(bob);
        }
        others[8] = bob;
        chatBetween(alice, bob);
        String ciphertext = "A".repeat(16384);

        alice.send(message(UUID.randomUUID().toString(), Arrays.stream(others)
                .map(device -> envelope(device, ciphertext))
                .toArray(String[]::new)));

        assertThat(alice.next().get("type").asString()).isEqualTo("SENT");
        assertThat(bob.next().get("envelope").get("ciphertext").asString()).isEqualTo(ciphertext);
    }

    @Test
    void messageIsRejectedUntilTheOtherPersonHasADevice() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice aliceLaptop = extraDevice(alice);
        alice.connect(http, port, newChat(alice));
        waitUntilConnected();

        alice.send(message(UUID.randomUUID().toString(), envelope(aliceLaptop, "aGk=")));

        assertThat(alice.next().get("message").asString()).isEqualTo("The other person has no device in this chat yet");
    }

    @Test
    void connectingWithSomeoneElsesDeviceIsRejected() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        String bobsDevice = bob.id;
        bob.id = alice.id;

        bob.connect(http, port, newChat(alice));

        assertThat(bob.next().get("message").asString()).isEqualTo("Device was not found");
        assertThat(bobsDevice).isNotEqualTo(alice.id);
    }

    @Test
    void eachPersonSeesOnlyTheirOwnChats() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        String shared = chatBetween(alice, bob);
        String onlyAlice = newChat(alice);

        assertThat(chatIds(alice)).containsExactly(onlyAlice, shared);
        assertThat(chatIds(bob)).containsExactly(shared);
        assertThat(chatIds(newUserDevice())).isEmpty();
        assertThat(get("/api/chat/sessions", null).statusCode()).isEqualTo(401);
    }

    @Test
    void eachOneTimeKeyIsHandedOutOnceThenTheFallbackKeyIsUsed() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        String chat = chatBetween(alice, bob);

        JsonNode first = claim(alice, chat, bob).get(0);
        JsonNode second = claim(alice, chat, bob).get(0);
        JsonNode third = claim(alice, chat, bob).get(0);

        assertThat(List.of(first.get("keyId").asString(), second.get("keyId").asString()))
                .containsExactlyInAnyOrder("key0", "key1");
        assertThat(first.get("fallback").asBoolean()).isFalse();
        assertThat(third.get("keyId").asString()).isEqualTo("fallback");
        assertThat(third.get("fallback").asBoolean()).isTrue();

        String moreKeys = "{\"oneTimeKeys\":[%s,%s]}".formatted(bob.signedKey("new"), bob.signedKey("new"));
        HttpResponse<String> upload = post("/api/devices/" + bob.id + "/keys", moreKeys, bob.accessToken);
        assertThat(body(upload).get("oneTimeKeyCount").asInt()).isEqualTo(1);
        assertThat(claim(alice, chat, bob).get(0).get("keyId").asString()).isEqualTo("new");
    }

    @Test
    void strangersCannotListOrClaimKeys() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        TestDevice stranger = newUserDevice();
        String chat = chatBetween(alice, bob);
        String claimPath = "/api/chat/sessions/" + chat + "/keys/claim";

        assertThat(get("/api/chat/sessions/" + chat + "/devices", stranger.accessToken).statusCode()).isEqualTo(403);
        assertThat(post(claimPath, deviceIds(bob), stranger.accessToken).statusCode()).isEqualTo(403);
        assertThat(post(claimPath, deviceIds(stranger), alice.accessToken).statusCode()).isEqualTo(404);
    }

    @Test
    void keysWithAWrongSignatureAreRejected() throws Exception {
        TestDevice alice = loggedInUser();
        TestDevice attacker = new TestDevice();
        String registration = alice.registration(0)
                .replace("\"oneTimeKeys\":[]", "\"oneTimeKeys\":[" + attacker.signedKey("forged") + "]");

        assertThat(post("/api/devices", registration, alice.accessToken).statusCode()).isEqualTo(400);
        assertThat(body(get("/api/devices", alice.accessToken)).size()).isZero();
    }

    @Test
    void removedDeviceIsLoggedOutAndCanNoLongerBeUsed() throws Exception {
        TestDevice alice = newUserDevice();
        TestDevice bob = newUserDevice();
        TestDevice bobPhone = extraDevice(bob);
        String chat = chatBetween(alice, bob);

        assertThat(delete("/api/devices/" + bobPhone.id, alice.accessToken).statusCode()).isEqualTo(404);
        assertThat(delete("/api/devices/" + bobPhone.id, bob.accessToken).statusCode()).isEqualTo(204);

        assertThat(refresh(bobPhone).statusCode()).isEqualTo(401);
        assertThat(refresh(bob).statusCode()).isEqualTo(200);
        assertThat(body(get("/api/chat/sessions/" + chat + "/devices", alice.accessToken)).size()).isEqualTo(2);
        assertThat(loginOnDevice(bobPhone).statusCode()).isEqualTo(404);
    }

    @Test
    void loggingInAgainOnADeviceKeepsItAndReplacesItsOldLogin() throws Exception {
        TestDevice alice = newUserDevice();

        HttpResponse<String> login = loginOnDevice(alice);

        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(refresh(alice).statusCode()).isEqualTo(401);
        assertThat(body(get("/api/devices", alice.accessToken)).size()).isEqualTo(1);
    }

    @Test
    void sixthDeviceIsRejected() throws Exception {
        TestDevice alice = newUserDevice();
        for (int i = 0; i < 4; i++) {
            extraDevice(alice);
        }
        TestDevice sixth = loggedIn(new TestDevice(), alice.username);

        assertThat(post("/api/devices", sixth.registration(0), sixth.accessToken).statusCode()).isEqualTo(409);
    }

    private TestDevice loggedInUser() throws Exception {
        String name = uniqueName();
        register(name, name + "@example.com");
        return loggedIn(new TestDevice(), name);
    }

    private TestDevice loggedIn(TestDevice device, String username) throws Exception {
        JsonNode login = body(login(username, PASSWORD));
        device.username = username;
        device.accessToken = login.get("accessToken").asString();
        device.refreshToken = login.get("refreshToken").asString();
        return device;
    }

    private TestDevice newUserDevice() throws Exception {
        return registered(loggedInUser());
    }

    private TestDevice extraDevice(TestDevice owner) throws Exception {
        return registered(loggedIn(new TestDevice(), owner.username));
    }

    private TestDevice registered(TestDevice device) throws Exception {
        HttpResponse<String> response = post("/api/devices", device.registration(2), device.accessToken);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        device.id = body(response).get("id").asString();
        return device;
    }

    private String newChat(TestDevice creator) throws Exception {
        return body(post("/api/chat/sessions", "", creator.accessToken)).get("sessionId").asString();
    }

    private List<String> chatIds(TestDevice device) throws Exception {
        JsonNode chats = body(get("/api/chat/sessions", device.accessToken));
        return StreamSupport.stream(chats.spliterator(), false).map(chat -> chat.get("sessionId").asString()).toList();
    }

    private String chatBetween(TestDevice first, TestDevice second) throws Exception {
        String chat = newChat(first);
        first.connect(http, port, chat);
        second.connect(http, port, chat);
        waitUntilConnected();
        return chat;
    }

    private void waitUntilConnected() throws InterruptedException {
        Thread.sleep(300);
    }

    private JsonNode pending(TestDevice device) throws Exception {
        return body(get("/api/devices/" + device.id + "/envelopes", device.accessToken));
    }

    private JsonNode claim(TestDevice claimer, String chat, TestDevice target) throws Exception {
        return body(post("/api/chat/sessions/" + chat + "/keys/claim", deviceIds(target), claimer.accessToken));
    }

    private HttpResponse<String> refresh(TestDevice device) throws Exception {
        return post("/api/auth/refresh", "{\"refreshToken\":\"%s\"}".formatted(device.refreshToken), null);
    }

    private HttpResponse<String> loginOnDevice(TestDevice device) throws Exception {
        return post("/api/auth/login", "{\"username\":\"%s\",\"password\":\"%s\",\"deviceId\":\"%s\"}"
                .formatted(device.username, PASSWORD, device.id), null);
    }

    private String deviceIds(TestDevice device) {
        return "{\"deviceIds\":[\"%s\"]}".formatted(device.id);
    }

    private String envelope(TestDevice recipient, String ciphertext) {
        return "{\"deviceId\":\"%s\",\"type\":0,\"ciphertext\":\"%s\"}".formatted(recipient.id, ciphertext);
    }

    private String message(String messageId, String... envelopes) {
        return Arrays.stream(envelopes)
                .collect(Collectors.joining(",", "{\"messageId\":\"" + messageId + "\",\"envelopes\":[", "]}"));
    }

    private List<String> texts(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asString).toList();
    }
}
