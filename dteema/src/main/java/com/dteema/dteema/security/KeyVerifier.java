package com.dteema.dteema.security;

import com.dteema.dteema.exception.ValidationException;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Rejects malformed or wrongly signed public keys early. Clients must still check signatures
 * themselves, because end-to-end encryption means not having to trust this server.
 */
@Component
public class KeyVerifier {

    private static final int KEY_LENGTH = 32;
    // Standard header that turns a raw 32-byte Ed25519 key into the X.509 format Java reads.
    private static final byte[] ED25519_X509_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

    public void requireValidKey(String key) {
        if (decode(key).length != KEY_LENGTH) {
            throw new ValidationException("Public keys must be 32 bytes, encoded as base64");
        }
    }

    public void requireValidSignature(String signingKey, String publicKey, String signature) {
        requireValidKey(signingKey);
        requireValidKey(publicKey);

        boolean valid;
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(toPublicKey(decode(signingKey)));
            verifier.update(publicKey.getBytes(StandardCharsets.UTF_8));
            valid = verifier.verify(decode(signature));
        } catch (GeneralSecurityException ex) {
            valid = false;
        }
        if (!valid) {
            throw new ValidationException("Key signature is not valid");
        }
    }

    private PublicKey toPublicKey(byte[] rawKey) throws GeneralSecurityException {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        encoded.writeBytes(ED25519_X509_PREFIX);
        encoded.writeBytes(rawKey);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded.toByteArray()));
    }

    private byte[] decode(String value) {
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Keys and signatures must be base64");
        }
    }
}
