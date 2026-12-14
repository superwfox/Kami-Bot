package com.kami.qqbot.BilibiliRelated;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BilibiliApiTest {

    @Test
    void computesStandardWbiMixinKeyAndSignature() {
        String img = "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png";
        String sub = "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png";
        String mixin = BilibiliApi.mixinKey(img, sub);
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin);

        Map<String, String> params = new LinkedHashMap<>();
        params.put("foo", "114");
        params.put("bar", "514");
        params.put("zab", "1919810!'()*");
        String signed = BilibiliApi.signWbiParams(params, mixin, 1702204169L);
        assertTrue(signed.startsWith("bar=514&foo=114&wts=1702204169&zab=1919810&w_rid="));
        assertEquals(32, signed.substring(signed.lastIndexOf('=') + 1).length());
    }

    @Test
    void returnsEmptyMixinKeyOnInvalidWbiUrls() {
        assertEquals("", BilibiliApi.mixinKey("", ""));
        assertEquals("", BilibiliApi.mixinKey("https://i0.hdslb.com/short.png", "https://i0.hdslb.com/short.png"));
    }

    @Test
    void extractsShortVideoAndBangumiLinksAndPagesCleanly() {
        String epShare = "【《罗小黑战记》 第45集预告 美好的暑假如此短暂-哔哩哔哩国创】https://b23.tv/ep7340797";
        assertTrue(BilibiliApi.containsVideoLink(epShare));
        BilibiliApi.ParsedLink epShort = BilibiliApi.findFirstLink(epShare);
        assertNotNull(epShort);
        assertEquals(BilibiliApi.TargetKind.SHORT_URL, epShort.kind);
        assertEquals("https://b23.tv/ep7340797", epShort.value);

        String biliHost = "bili2233.cn";
        String newDomainShare = "【测试视频-哔哩哔哩】 https://" + biliHost + "/AbC1234";
        assertTrue(BilibiliApi.containsVideoLink(newDomainShare));
        BilibiliApi.ParsedLink newDomainShort = BilibiliApi.findFirstLink(newDomainShare);
        assertNotNull(newDomainShort);
        assertEquals(BilibiliApi.TargetKind.SHORT_URL, newDomainShort.kind);
        assertEquals("https://" + biliHost + "/AbC1234", newDomainShort.value);

        BilibiliApi.ParsedLink upperNewDomain = BilibiliApi.findFirstLink("https://" + biliHost.toUpperCase() + "/ep7340797");
        assertNotNull(upperNewDomain);
        assertEquals(BilibiliApi.TargetKind.SHORT_URL, upperNewDomain.kind);
        assertEquals("https://" + biliHost + "/ep7340797", upperNewDomain.value);

        String directVideoShare = "【红警开局在对手家！捡了个大宝贝，三星天启直接一穿三了！】 "
                + "https://www.bilibili.com/video/BV17VyyzEE52/?share_source=copy_web&vd_source=a07eb80ca2f39d20f70eb96c2e21fcc5";
        assertTrue(BilibiliApi.containsVideoLink(directVideoShare));
        BilibiliApi.ParsedLink directVideo = BilibiliApi.findFirstLink(directVideoShare);
        assertNotNull(directVideo);
        assertEquals(BilibiliApi.TargetKind.VIDEO, directVideo.kind);
        assertEquals("BV17VyyzEE52", directVideo.value);
        assertEquals(1, directVideo.page);

        BilibiliApi.ParsedLink pagedVideo = BilibiliApi.findFirstLink(
                "看看分P https://m.bilibili.com/video/BV17VyyzEE52?p=3&vd_source=xyz");
        assertNotNull(pagedVideo);
        assertEquals(BilibiliApi.TargetKind.VIDEO, pagedVideo.kind);
        assertEquals(3, pagedVideo.page);

        BilibiliApi.ParsedLink directBangumi = BilibiliApi.findFirstLink(
                "https://www.bilibili.com/bangumi/play/ep7340797?from_spmid=666.25");
        assertNotNull(directBangumi);
        assertEquals(BilibiliApi.TargetKind.BANGUMI, directBangumi.kind);
        assertEquals("ep7340797", directBangumi.value);

        BilibiliApi.ParsedLink seasonBangumi = BilibiliApi.findFirstLink(
                "http://bilibili.com/bangumi/play/SS1733");
        assertNotNull(seasonBangumi);
        assertEquals(BilibiliApi.TargetKind.BANGUMI, seasonBangumi.kind);
        assertEquals("ss1733", seasonBangumi.value);
    }

    @Test
    void formatsBangumiWithOrWithoutUploaderProfileLink() {
        BilibiliVideo withUp = new BilibiliVideo(
                "《罗小黑战记》第45集预告 美好的暑假如此短暂",
                "https://i0.hdslb.com/bfs/archive/demo.jpg", 1920, 1080,
                "罗小黑战记", 5632230, 33723, 8297, 1801, 1691,
                "https://www.bilibili.com/bangumi/play/ep7340797");
        String mdWithUp = BilibiliMessageFormatter.markdown(withUp);
        assertTrue(mdWithUp.contains("> UP : [罗小黑战记](https://space.bilibili.com/5632230)"));
        assertTrue(mdWithUp.contains("## 赞：3.4w 评论：8.3k\n## 收藏：1.8k 分享：1.7k"));

        BilibiliVideo withoutUp = new BilibiliVideo(
                "路人女主的养成方法",
                "https://i0.hdslb.com/bfs/bangumi/demo.png", 960, 1280,
                "哔哩哔哩番剧", 0, 1014076, 95916, 156710, 94409,
                "https://www.bilibili.com/bangumi/play/ss1512");
        String mdWithoutUp = BilibiliMessageFormatter.markdown(withoutUp);
        assertTrue(mdWithoutUp.contains("> 出品 : 哔哩哔哩番剧"));
        assertFalse(mdWithoutUp.contains("space.bilibili.com/0"));

        assertEquals(
                "https://player.bilibili.com/player.html?episodeId=7340797&seasonId=1733&autoplay=1",
                BilibiliApi.bangumiPlayerUrl("ep7340797", "7340797", "1733"));
        assertEquals(
                "https://player.bilibili.com/player.html?episodeId=28637&seasonId=1512&autoplay=1",
                BilibiliApi.bangumiPlayerUrl("ss1512", "28637", "1512"));
        assertEquals(
                "https://player.bilibili.com/player.html?seasonId=999&autoplay=1",
                BilibiliApi.bangumiPlayerUrl("ss999", null, "999"));
    }
}
