package com.kami.qqbot;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kami.qqbot.BilibiliRelated.BilibiliApi;
import com.kami.qqbot.BilibiliRelated.BilibiliVideo;
import com.kami.qqbot.GitHubRelated.GitHubApi;
import com.kami.qqbot.GitHubRelated.GitHubRepo;
import com.kami.qqbot.SynthIdRelated.SynthIdApi;
import com.kami.qqbot.SynthIdRelated.SynthIdHandler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MessageHandlerTest {

    @Test
    void mixedImageAndTextCommandRunsBothWithoutSwallowingCommand() throws Exception {
        CountDownLatch bothDone = new CountDownLatch(2);
        List<String> sentTexts = new CopyOnWriteArrayList<>();

        Config cfg = baseConfig();
        AtomicInteger seq = new AtomicInteger(1);
        QQApi stubQq = new QQApi(cfg) {
            @Override
            public void sendText(String messagesPath, String content, String msgId, int msgSeq) {
                sentTexts.add(content);
                bothDone.countDown();
            }
        };

        SynthIdApi stubDetector = new SynthIdApi("sk-test-key") {
            @Override
            public boolean detect(String attachmentUrl) {
                return true;
            }
        };
        SynthIdHandler synthId = new SynthIdHandler(stubDetector, stubQq, seq);
        MessageHandler handler = new MessageHandler(stubQq, cfg, new TTDMApi(cfg), seq, synthId);

        JsonObject event = groupEvent("m-mixed", "g-1", "报时", "https://gchat.qpic.cn/test.png");
        handler.onEvent("GROUP_AT_MESSAGE_CREATE", event);

        assertTrue(bothDone.await(3, TimeUnit.SECONDS));
        assertTrue(sentTexts.stream().anyMatch(s -> s.contains("北京时间(UTC+8)")));
        assertTrue(sentTexts.stream().anyMatch("检测到SynthID水印⚠️"::equals));
    }

    @Test
    void disabledSynthIdStillAllowsMixedImageAndTextCommand() {
        List<String> markdownSent = new CopyOnWriteArrayList<>();
        Config cfg = baseConfig();
        QQApi stubQq = new QQApi(cfg) {
            @Override
            public void sendMarkdown(String messagesPath, JsonObject markdown, JsonObject keyboard,
                                     String msgId, int msgSeq) {
                markdownSent.add(markdown.get("content").getAsString());
            }
        };

        MessageHandler handler = new MessageHandler(stubQq, cfg);
        JsonObject event = groupEvent("m-help", "g-1", "命令大全", "https://gchat.qpic.cn/test.png");
        handler.onEvent("GROUP_AT_MESSAGE_CREATE", event);

        assertEquals(1, markdownSent.size());
        assertTrue(markdownSent.get(0).contains("KAMI 功能列表"));
        assertTrue(markdownSent.get(0).contains("SynthID"));
    }

    @Test
    void imageOnlyMessageDoesNotTriggerTextRepliesWhenDisabled() {
        List<String> sent = new CopyOnWriteArrayList<>();
        Config cfg = baseConfig();
        QQApi stubQq = new QQApi(cfg) {
            @Override
            public void sendText(String messagesPath, String content, String msgId, int msgSeq) {
                sent.add(content);
            }

            @Override
            public void sendMarkdown(String messagesPath, JsonObject markdown, JsonObject keyboard,
                                     String msgId, int msgSeq) {
                sent.add(markdown.toString());
            }
        };

        MessageHandler handler = new MessageHandler(stubQq, cfg);
        handler.onEvent("C2C_MESSAGE_CREATE", c2cEvent("m-img", "u-1", "", "https://gchat.qpic.cn/only.png"));
        assertTrue(sent.isEmpty());
    }

    @Test
    void rendersAndUploadsGitHubRepoCardOnRepoLink() {
        List<byte[]> uploadedPngs = new CopyOnWriteArrayList<>();
        List<String> sentMedia = new CopyOnWriteArrayList<>();
        Config cfg = baseConfig();
        QQApi stubQq = new QQApi(cfg) {
            @Override
            public String uploadMediaData(String filesPath, byte[] data, int fileType) {
                uploadedPngs.add(data);
                return "file-info-gh";
            }

            @Override
            public void sendMedia(String messagesPath, String fileInfo, String msgId, int msgSeq) {
                sentMedia.add(messagesPath + "|" + fileInfo + "|" + msgId);
            }
        };

        GitHubApi stubGh = new GitHubApi("") {
            @Override
            public FetchResult fetch(RepoRef ref) {
                GitHubRepo repo = new GitHubRepo(
                        ref.repo(), ref.fullName(), "https://github.com/" + ref.fullName(),
                        ref.owner(), null, "User", "demo repo",
                        42, 3, true, 5, "Java", "MIT",
                        false, null, false, false, false, false,
                        List.of(), null,
                        new GitHubRepo.ActionStatus(GitHubRepo.ActionStatus.State.PASSED, "Actions 通过"));
                return new FetchResult(repo, Map.of());
            }
        };

        AtomicInteger seq = new AtomicInteger(1);
        MessageHandler handler = new MessageHandler(
                stubQq, cfg, new TTDMApi(cfg), seq, new SynthIdHandler("", stubQq, seq), stubGh);
        handler.onEvent("GROUP_AT_MESSAGE_CREATE",
                groupEvent("m-gh", "g-1", "看看 https://github.com/superwfox/Kami-Official", null));

        assertEquals(1, uploadedPngs.size());
        assertTrue(uploadedPngs.get(0).length > 1000);
        assertEquals(List.of("/v2/groups/g-1/messages|file-info-gh|m-gh"), sentMedia);
    }

    @Test
    void parsesDirectBilibiliVideoAndShortBangumiUrls() {
        List<String> sentMarkdowns = new CopyOnWriteArrayList<>();
        List<String> sentButtons = new CopyOnWriteArrayList<>();
        Config cfg = baseConfig();
        QQApi stubQq = new QQApi(cfg) {
            @Override
            public void sendMarkdown(String messagesPath, JsonObject markdown, JsonObject keyboard,
                                     String msgId, int msgSeq) {
                sentMarkdowns.add(markdown.get("content").getAsString());
                sentButtons.add(keyboard.toString());
            }
        };

        BilibiliApi stubBili = new BilibiliApi() {
            @Override
            public BilibiliVideo parse(String content) {
                if (content.contains("ep7340797")) {
                    return new BilibiliVideo(
                            "《罗小黑战记》第45集预告 美好的暑假如此短暂",
                            "https://i0.hdslb.com/bfs/archive/ep.jpg", 1920, 1080,
                            "罗小黑战记", 5632230, 33723, 8297, 1801, 1691,
                            "https://player.bilibili.com/player.html?episodeId=7340797&seasonId=1733&autoplay=1");
                }
                return new BilibiliVideo(
                        "红警开局在对手家！捡了个大宝贝，三星天启直接一穿三了！",
                        "https://i0.hdslb.com/bfs/archive/bv.jpg", 1920, 1080,
                        "红警HBK08", 1629347259, 10082, 437, 628, 87,
                        "https://player.bilibili.com/player.html?bvid=BV17VyyzEE52&autoplay=1");
            }
        };

        AtomicInteger seq = new AtomicInteger(1);
        MessageHandler handler = new MessageHandler(
                stubQq, cfg, new TTDMApi(cfg), seq,
                new SynthIdHandler("", stubQq, seq), new GitHubApi(""), stubBili);

        handler.onEvent("GROUP_AT_MESSAGE_CREATE", groupEvent("m-bili-ep", "g-1",
                "【《罗小黑战记》 第45集预告 美好的暑假如此短暂-哔哩哔哩国创】https://b23.tv/ep7340797", null));
        handler.onEvent("C2C_MESSAGE_CREATE", c2cEvent("m-bili-bv", "u-1",
                "【红警开局在对手家！捡了个大宝贝，三星天启直接一穿三了！】 "
                        + "https://www.bilibili.com/video/BV17VyyzEE52/?share_source=copy_web&vd_source=a07eb80ca2f39d20f70eb96c2e21fcc5",
                null));

        assertEquals(2, sentMarkdowns.size());
        assertTrue(sentMarkdowns.get(0).contains("第45集预告"));
        assertTrue(sentButtons.get(0).contains("https://player.bilibili.com/player.html?episodeId=7340797&seasonId=1733&autoplay=1"));
        assertTrue(sentMarkdowns.get(1).contains("三星天启直接一穿三了"));
        assertTrue(sentButtons.get(1).contains("https://player.bilibili.com/player.html?bvid=BV17VyyzEE52&autoplay=1"));
    }

    private static Config baseConfig() {
        Config cfg = new Config();
        cfg.appId = "100";
        cfg.clientSecret = "secret";
        cfg.openaiApiKey = "";
        cfg.ttdmApiBase = "https://ttdm.space";
        cfg.assetDir = "public";
        cfg.renderScale = 2;
        return cfg;
    }

    private static JsonObject groupEvent(String id, String groupOpenid, String content, String imageUrl) {
        JsonObject d = new JsonObject();
        d.addProperty("id", id);
        d.addProperty("group_openid", groupOpenid);
        d.addProperty("content", content);
        JsonObject author = new JsonObject();
        author.addProperty("member_openid", "member-1");
        d.add("author", author);
        addAttachment(d, imageUrl);
        return d;
    }

    private static JsonObject c2cEvent(String id, String userOpenid, String content, String imageUrl) {
        JsonObject d = new JsonObject();
        d.addProperty("id", id);
        d.addProperty("content", content);
        JsonObject author = new JsonObject();
        author.addProperty("user_openid", userOpenid);
        d.add("author", author);
        addAttachment(d, imageUrl);
        return d;
    }

    private static void addAttachment(JsonObject d, String imageUrl) {
        if (imageUrl == null) return;
        JsonObject att = new JsonObject();
        att.addProperty("url", imageUrl);
        att.addProperty("content_type", "image/png");
        att.addProperty("filename", "pic.png");
        JsonArray arr = new JsonArray();
        arr.add(att);
        d.add("attachments", arr);
    }
}
