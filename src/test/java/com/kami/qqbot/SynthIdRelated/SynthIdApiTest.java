package com.kami.qqbot.SynthIdRelated;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class SynthIdApiTest {

    @Test
    void detectsOnlySynthIdPositiveOutcome() throws Exception {
        assertTrue(SynthIdApi.detected(JsonParser.parseString(
                "{\"results\":[{\"type\":\"synthid\",\"outcome\":\"detected\"}]}").getAsJsonObject()));
        assertFalse(SynthIdApi.detected(JsonParser.parseString(
                "{\"results\":[{\"type\":\"synthid\",\"outcome\":\"not_detected\"}]}").getAsJsonObject()));
        assertFalse(SynthIdApi.detected(JsonParser.parseString(
                "{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"detected\"},{\"type\":\"synthid\",\"outcome\":\"not_detected\"}]}")
                .getAsJsonObject()));
        assertTrue(SynthIdApi.detected(JsonParser.parseString(
                "{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"not_detected\"},{\"type\":\"synthid\",\"outcome\":\"detected\"}]}")
                .getAsJsonObject()));
    }

    @Test
    void rejectsMalformedOrMissingSynthIdResults() {
        String[] badPayloads = {
                "{}",
                "{\"results\":[]}",
                "{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"detected\"}]}",
                "{\"results\":[{\"type\":\"synthid\",\"outcome\":\"unknown\"}]}",
                "{\"results\":[{\"type\":null,\"outcome\":\"detected\"}]}",
                "{\"results\":[{\"type\":\"synthid\",\"outcome\":null}]}"
        };
        for (String payload : badPayloads) {
            assertThrows(IOException.class,
                    () -> SynthIdApi.detected(JsonParser.parseString(payload).getAsJsonObject()),
                    "Expected IOException for payload: " + payload);
        }
        assertThrows(IOException.class, () -> SynthIdApi.detected(null));
    }

    @Test
    void validatesApiKeyWithoutLeakingSecret() {
        assertFalse(new SynthIdApi("").enabled());
        assertFalse(new SynthIdApi("   ").enabled());
        assertTrue(new SynthIdApi("  sk-test-valid-key  ").enabled());

        for (String bad : new String[]{"fake\nsecret", "bad key", "错误密钥"}) {
            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> new SynthIdApi(bad));
            assertFalse(ex.getMessage().contains(bad));
        }
    }

    @Test
    void checksTrustedQqImageCdnUris() {
        assertTrue(SynthIdApi.trustedImageUri(URI.create("https://multimedia.nt.qq.com.cn/download?x=1")));
        assertTrue(SynthIdApi.trustedImageUri(URI.create("https://gchat.qpic.cn/gchatpic_new/123")));
        assertTrue(SynthIdApi.trustedImageUri(URI.create("https://q.qlogo.cn/headimg_dl")));
        assertTrue(SynthIdApi.trustedImageUri(URI.create("https://img.qq.com:443/a.png")));

        assertFalse(SynthIdApi.trustedImageUri(URI.create("http://gchat.qpic.cn/a.png")));
        assertFalse(SynthIdApi.trustedImageUri(URI.create("https://evilqpic.cn/a.png")));
        assertFalse(SynthIdApi.trustedImageUri(URI.create("https://user@gchat.qpic.cn/a.png")));
        assertFalse(SynthIdApi.trustedImageUri(URI.create("https://gchat.qpic.cn:8443/a.png")));
        assertFalse(SynthIdApi.trustedImageUri(URI.create("https://example.com/a.png")));
        assertFalse(SynthIdApi.trustedImageUri(null));
    }

    @Test
    void detectsSupportedImageMimeSignatures() {
        assertEquals("image/png", SynthIdApi.imageMime(new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10}));
        assertEquals("image/jpeg", SynthIdApi.imageMime(new byte[]{(byte) 255, (byte) 216, (byte) 255, (byte) 224}));
        assertEquals("image/gif", SynthIdApi.imageMime("GIF89a...".getBytes()));
        assertEquals("image/gif", SynthIdApi.imageMime("GIF87a...".getBytes()));
        assertEquals("image/webp", SynthIdApi.imageMime("RIFF1234WEBP".getBytes()));

        assertNull(SynthIdApi.imageMime(new byte[]{1, 2, 3, 4}));
        assertNull(SynthIdApi.imageMime(null));
    }

    @Test
    void rejectsEmptyOrUnsupportedBytesBeforeNetwork() {
        SynthIdApi disabled = new SynthIdApi("");
        assertThrows(IOException.class, () -> disabled.detectBytes(new byte[]{1, 2, 3}));

        SynthIdApi api = new SynthIdApi("sk-test-valid-key");
        assertThrows(IOException.class, () -> api.detectBytes(null));
        assertThrows(IOException.class, () -> api.detectBytes(new byte[0]));
        assertThrows(IOException.class, () -> api.detectBytes(new byte[]{1, 2, 3, 4}));
    }
}
