package com.mrbean.backend.ingest.controller;

import com.mrbean.backend.config.MrbeanProperties;
import com.mrbean.backend.ingest.service.IngestService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

/**
 * Engine ingest contract, called automatically by phones (never by people). Base URL for phones:
 * http://HOST:PORT/mrbean. Binary bodies only; status codes are the ones HttpDeliveryAdapter classifies:
 * 401 = AUTH_REJECTED, 400/413 = whole batch rejected, 200 = per-item answers.
 */
@RestController
@RequestMapping("/mrbean/v1")
@RequiredArgsConstructor
public class IngestController {

    private final IngestService ingest;
    private final MrbeanProperties properties;

    @GetMapping("/health")
    public ResponseEntity<byte[]> health(
            @RequestParam(value = "nonce", required = false) String nonce,
            @RequestHeader(value = "X-MRBEAN-Lab-Token", required = false) String token)
            throws GeneralSecurityException {
        if (!authorized(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (nonce == null || !nonce.matches("[0-9a-f]{64}")) {
            return ResponseEntity.badRequest().build();
        }
        return binary(ingest.health(nonce));
    }

    @PostMapping("/records")
    public ResponseEntity<byte[]> records(
            HttpServletRequest request,
            @RequestHeader(value = "X-MRBEAN-Lab-Token", required = false) String token)
            throws IOException {
        if (!authorized(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        byte[] body;
        try {
            body = read(request.getInputStream(), IngestService.MAX_REQUEST_BYTES);
        } catch (IOException tooLarge) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }
        try {
            return binary(ingest.records(body, request.getRemoteAddr()));
        } catch (IngestService.MalformedBatchException malformed) {
            return ResponseEntity.badRequest().build();
        }
    }

    private boolean authorized(String token) {
        String expected = properties.getUploadToken();
        if (expected == null || expected.isEmpty()) {
            return true;
        }
        return token != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    private static ResponseEntity<byte[]> binary(byte[] body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).body(body);
    }

    private static byte[] read(InputStream input, int maximum) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        int n;
        while ((n = input.read(block)) != -1) {
            if (out.size() + n > maximum) {
                throw new IOException("TOO_LARGE");
            }
            out.write(block, 0, n);
        }
        return out.toByteArray();
    }
}
