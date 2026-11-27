package com.kami.qqbot.SynthIdRelated;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kami.qqbot.Config;
import com.kami.qqbot.QQApi;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SynthIdHandlerTest {

    @Test
    void repliesOncePerMessageOnPositiveAndDeduplicates() throws Exception {
        CountDownLatch sentLatch = new CountDownLatch(1);
        List<String> sentTexts = new CopyOnWriteArrayList<>();
        List<String> checkedUrls = new CopyOnWriteArrayList<>();

        QQApi stubQq = new QQApi(minimalConfig()) {
            @Override
            public void sendText(String messagesPath, String content, String msgId, int msgSeq) {
                sentTexts.add(messagesPath + "|" + msgId + "|" + msgSeq + "|" + content);
                sentLatch.countDown();
            }
        };

        SynthIdApi stubApi = new SynthIdApi("sk-test-key") {
            @Override
            public boolean detect(String attachmentUrl) {
                checkedUrls.add(attachmentUrl);
                return attachmentUrl.contains("hit");
            }
        };

        SynthIdHandler handler = new SynthIdHandler(stubApi, stubQq, new AtomicInteger(1));
        JsonObject msg = messageWithAttachments(
                attachment("https://gchat.qpic.cn/hit1.png", "image/png", "hit1.png"),
                attachment("https://gchat.qpic.cn/hit2.png", "image/png", "hit2.png"),
                attachment("https://gchat.qpic.cn/doc.pdf", "application/pdf", "doc.pdf")
        );

        assertTrue(handler.handle(msg, "/v2/groups/g1/messages", "m1"));
        assertTrue(sentLatch.await(3, TimeUnit.SECONDS));

        // 同一 msgId 再次投递应去重，不再触发第二次检测
        assertTrue(handler.handle(msg, "/v2/groups/g1/messages", "m1"));
        Thread.sleep(100);

        assertEquals(List.of("https://gchat.qpic.cn/hit1.png"), checkedUrls);
        assertEquals(List.of("/v2/groups/g1/messages|m1|1|检测到SynthID水印⚠️"), sentTexts);
    }

    @Test
    void suppressesNotificationOnNegativeOrError() throws Exception {
        CountDownLatch calls = new CountDownLatch(2);
        List<String> sentTexts = new CopyOnWriteArrayList<>();

        QQApi stubQq = new QQApi(minimalConfig()) {
            @Override
            public void sendText(String messagesPath, String content, String msgId, int msgSeq) {
                sentTexts.add(content);
            }
        };

        SynthIdApi stubApi = new SynthIdApi("sk-test-key") {
            @Override
            public boolean detect(String attachmentUrl) throws IOException {
                calls.countDown();
                if (attachmentUrl.contains("fail")) {
                    throw new IOException("SynthID HTTP 500");
                }
                return false;
            }
        };

        SynthIdHandler handler = new SynthIdHandler(stubApi, stubQq, new AtomicInteger(1));
        JsonObject msg = messageWithAttachments(
                attachment("https://gchat.qpic.cn/fail.jpg", "image/jpeg", "fail.jpg"),
                attachment("https://gchat.qpic.cn/clean.webp", "", "clean.webp")
        );

        assertTrue(handler.handle(msg, "/v2/users/u1/messages", "m2"));
        assertTrue(calls.await(3, TimeUnit.SECONDS));
        Thread.sleep(100);
        assertTrue(sentTexts.isEmpty());
    }

    @Test
    void returnsFalseWhenMessageHasNoImagesAndSkipsWhenDisabled() {
        QQApi stubQq = new QQApi(minimalConfig());
        SynthIdHandler disabled = new SynthIdHandler("", stubQq, new AtomicInteger(1));

        JsonObject textOnly = new JsonObject();
        assertFalse(disabled.handle(textOnly, "/v2/groups/g1/messages", "m3"));

        JsonObject withImage = messageWithAttachments(
                attachment("https://gchat.qpic.cn/a.png", "image/png", "a.png"));
        assertTrue(disabled.handle(withImage, "/v2/groups/g1/messages", "m4"));
    }

    private static Config minimalConfig() {
        Config c = new Config();
        c.appId = "100";
        c.clientSecret = "secret";
        c.openaiApiKey = "";
        c.assetDir = "public";
        return c;
    }

    private static JsonObject attachment(String url, String contentType, String filename) {
        JsonObject o = new JsonObject();
        o.addProperty("url", url);
        o.addProperty("content_type", contentType);
        o.addProperty("filename", filename);
        return o;
    }

    private static JsonObject messageWithAttachments(JsonObject... items) {
        JsonArray arr = new JsonArray();
        for (JsonObject item : items) {
            arr.add(item);
        }
        JsonObject msg = new JsonObject();
        msg.add("attachments", arr);
        return msg;
    }
}
