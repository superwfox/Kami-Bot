package com.kami.qqbot.GitHubRelated;

import com.kami.qqbot.Config;
import com.kami.qqbot.GitHubRelated.GitHubRepo.ActionStatus;
import com.kami.qqbot.GitHubRelated.GitHubRepo.ActionStatus.State;
import com.kami.qqbot.GitHubRelated.GitHubRepo.Contributor;
import com.kami.qqbot.GitHubRelated.GitHubRepo.LatestCommit;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GitHubCardRendererTest {

    @Test
    void switchesLightAndDarkThemeByBeijingHour() {
        assertFalse(GitHubCardRenderer.isNightTime(ZonedDateTime.of(2026, 11, 26, 6, 0, 0, 0, ZoneOffset.ofHours(8))));
        assertFalse(GitHubCardRenderer.isNightTime(ZonedDateTime.of(2026, 11, 26, 14, 30, 0, 0, ZoneOffset.ofHours(8))));
        assertTrue(GitHubCardRenderer.isNightTime(ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, ZoneOffset.ofHours(8))));
        assertTrue(GitHubCardRenderer.isNightTime(ZonedDateTime.of(2026, 11, 26, 3, 15, 0, 0, ZoneOffset.ofHours(8))));
    }

    @Test
    void rendersDayAndNightCardsAndSpecialReposWithoutError() throws Exception {
        Config cfg = new Config();
        cfg.assetDir = "public";
        cfg.renderScale = 2;

        BufferedImage avatar = solidAvatar(new Color(0x3B82F6));
        Map<String, BufferedImage> avatars = Map.of(
                "https://avatars.githubusercontent.com/u/1", avatar,
                "https://avatars.githubusercontent.com/u/2", solidAvatar(new Color(0x10B981))
        );

        GitHubRepo normalRepo = new GitHubRepo(
                "Kami-Official",
                "superwfox/Kami-Official",
                "https://github.com/superwfox/Kami-Official",
                "superwfox",
                "https://avatars.githubusercontent.com/u/1",
                "User",
                "QQ 官方机器人：支持泰坦陨落战绩卡、B站视频与主页解析、SynthID 水印检测，以及 GitHub 仓库昼夜卡片渲染与 README 预览。",
                1280, 14, true, 96,
                "Java", "MIT",
                false, null, false, false, false, false, true,
                List.of(
                        new Contributor("superwfox", "https://avatars.githubusercontent.com/u/1", 52),
                        new Contributor("alice", "https://avatars.githubusercontent.com/u/2", 18),
                        new Contributor("bob", null, 7),
                        new Contributor("carol", null, 5),
                        new Contributor("dave", null, 3),
                        new Contributor("eve", null, 1)
                ),
                new LatestCommit("b4c3964", "feat: add GitHub repo day/night card rendering", "2026-11-26T12:40:00Z"),
                new ActionStatus(State.PASSED, "Actions 通过"),
                """
                # Kami-Official
                <div align="center"><img src="https://example.com/a.png" /></div>
                [![Build](https://img.shields.io/badge/build-passing-green)](https://github.com)
                一个轻量的 QQ 官方机器人 🚀。示例：`https://github.com/<owner>/<repo>`
                ## 功能列表
                - 泰坦陨落战绩卡与排行榜
                - GitHub 仓库昼夜卡片与 README 预览
                ```sh
                mvn -B clean verify
                ```
                > 注意：请填写自己的 `config.yml`。
                """
        );

        byte[] dayPng = GitHubCardRenderer.render(
                cfg, normalRepo, avatars, ZonedDateTime.of(2026, 11, 26, 13, 0, 0, 0, ZoneOffset.ofHours(8)));
        byte[] nightPng = GitHubCardRenderer.render(
                cfg, normalRepo, avatars, ZonedDateTime.of(2026, 11, 26, 21, 30, 0, 0, ZoneOffset.ofHours(8)));

        BufferedImage dayImg = ImageIO.read(new ByteArrayInputStream(dayPng));
        BufferedImage nightImg = ImageIO.read(new ByteArrayInputStream(nightPng));
        assertEquals(1760, dayImg.getWidth());
        assertTrue(dayImg.getHeight() > 1000, "README 卡片应向下扩展高度");
        // 验证顶部最上方已去掉装饰条，白天为纯白、夜间为纯深色
        assertEquals(0xFFFFFF, dayImg.getRGB(40, 0) & 0xFFFFFF);
        assertEquals(0xFFFFFF, dayImg.getRGB(40, 40) & 0xFFFFFF);
        assertEquals(0x0D1117, nightImg.getRGB(40, 0) & 0xFFFFFF);
        assertEquals(0x0D1117, nightImg.getRGB(40, 40) & 0xFFFFFF);

        // 特殊仓库：Archived + Fork + Empty + Issues 关闭 + 无简介 + 无贡献者 + 无工作流
        GitHubRepo specialRepo = new GitHubRepo(
                "legacy-super-long-repository-name-for-layout-test",
                "org-example/legacy-super-long-repository-name-for-layout-test",
                "https://github.com/org-example/legacy-super-long-repository-name-for-layout-test",
                "org-example",
                null,
                "Organization",
                null,
                0, 0, false, 0,
                null, null,
                true, "upstream/core-repo", true, true, true, false,
                List.of(),
                null,
                new ActionStatus(State.NONE, "无工作流")
        );

        byte[] specialPng = GitHubCardRenderer.render(
                cfg, specialRepo, Map.of(), ZonedDateTime.of(2026, 11, 26, 22, 0, 0, 0, ZoneOffset.ofHours(8)));
        BufferedImage specialImg = ImageIO.read(new ByteArrayInputStream(specialPng));
        assertEquals(1760, specialImg.getWidth());
        assertEquals(1000, specialImg.getHeight());

        // 未创建的特殊个人仓库（owner/owner 不存在）
        GitHubRepo missingSpecial = new GitHubRepo(
                "superwfox", "superwfox/superwfox", "https://github.com/superwfox",
                "superwfox", "https://avatars.githubusercontent.com/u/1", "User", null,
                0, 0, false, 0, null, null, false, null,
                false, false, true, true, false,
                List.of(), null, new ActionStatus(State.NONE, "无工作流")
        );
        byte[] missingDay = GitHubCardRenderer.render(
                cfg, missingSpecial, avatars, ZonedDateTime.of(2026, 11, 26, 11, 0, 0, 0, ZoneOffset.ofHours(8)));
        byte[] missingNight = GitHubCardRenderer.render(
                cfg, missingSpecial, avatars, ZonedDateTime.of(2026, 11, 26, 22, 0, 0, 0, ZoneOffset.ofHours(8)));
        assertEquals(1760, ImageIO.read(new ByteArrayInputStream(missingDay)).getWidth());
        assertEquals(1760, ImageIO.read(new ByteArrayInputStream(missingNight)).getWidth());
    }

    private static BufferedImage solidAvatar(Color color) {
        BufferedImage img = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 48, 48);
        g.dispose();
        return img;
    }
}
