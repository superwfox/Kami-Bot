package com.kami.qqbot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigTest {

    @Test
    void loadsNumericAppIdAndOptionalOpenAiKey(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        Files.writeString(file, """
                appId: 1000123456
                clientSecret: "  test-secret  "
                openaiApiKey: ""
                sandbox: true
                """);

        Config c = Config.load(file.toString());
        assertEquals("1000123456", c.appId);
        assertEquals("test-secret", c.clientSecret);
        assertEquals("", c.openaiApiKey);
        assertTrue(c.sandbox);
        assertEquals("https://sandbox.api.sgroup.qq.com", c.apiBase());
    }

    @Test
    void failsClearlyWhenMissingFileOrSecrets(@TempDir Path dir) throws Exception {
        assertThrows(IllegalStateException.class, () -> Config.load(dir.resolve("missing.yml").toString()));

        Path blank = dir.resolve("blank.yml");
        Files.writeString(blank, "appId: \"\"\nclientSecret: \"\"\n");
        assertThrows(IllegalStateException.class, () -> Config.load(blank.toString()));
    }
}
