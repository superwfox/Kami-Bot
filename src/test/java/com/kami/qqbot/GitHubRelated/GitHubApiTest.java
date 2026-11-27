package com.kami.qqbot.GitHubRelated;

import com.google.gson.JsonParser;
import com.kami.qqbot.GitHubRelated.GitHubRepo.ActionStatus.State;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class GitHubApiTest {

    @Test
    void extractsValidRepoLinksAndIgnoresReservedRoutes() {
        GitHubApi.RepoRef basic = GitHubApi.extractRepoRef("快来看看 https://github.com/superwfox/Kami-Official");
        assertNotNull(basic);
        assertEquals("superwfox", basic.owner());
        assertEquals("Kami-Official", basic.repo());

        GitHubApi.RepoRef withGitAndSubpath = GitHubApi.extractRepoRef(
                "源码在 https://github.com/vercel/next.js.git 和下面");
        assertNotNull(withGitAndSubpath);
        assertEquals("vercel", withGitAndSubpath.owner());
        assertEquals("next.js", withGitAndSubpath.repo());

        GitHubApi.RepoRef withBlob = GitHubApi.extractRepoRef(
                "(https://github.com/octocat/.github/blob/main/profile/README.md)");
        assertNotNull(withBlob);
        assertEquals("octocat", withBlob.owner());
        assertEquals(".github", withBlob.repo());

        // 跳过 settings 等保留路径，继续命中后面的真实仓库
        GitHubApi.RepoRef skipReserved = GitHubApi.extractRepoRef(
                "https://github.com/settings/tokens 和 https://github.com/openai/codex/issues/1");
        assertNotNull(skipReserved);
        assertEquals("openai", skipReserved.owner());
        assertEquals("codex", skipReserved.repo());
        assertFalse(skipReserved.profileTarget());

        // 用户主页链接映射到特殊个人仓库 owner/owner
        GitHubApi.RepoRef profile = GitHubApi.extractRepoRef("https://github.com/superwfox");
        assertNotNull(profile);
        assertEquals("superwfox", profile.owner());
        assertEquals("superwfox", profile.repo());
        assertTrue(profile.profileTarget());

        GitHubApi.RepoRef profileTab = GitHubApi.extractRepoRef("https://github.com/superwfox/?tab=repositories");
        assertNotNull(profileTab);
        assertEquals("superwfox", profileTab.owner());
        assertEquals("superwfox", profileTab.repo());
        assertTrue(profileTab.profileTarget());

        assertNull(GitHubApi.extractRepoRef("https://github.com/explore/topics"));
        assertNull(GitHubApi.extractRepoRef("https://github.com/orgs/google/repositories"));
        assertNull(GitHubApi.extractRepoRef("https://github.com/settings"));
    }

    @Test
    void resolvesActionsStatusAcrossSpecialCases() {
        assertEquals(State.NONE, GitHubApi.resolveActionStatus(null, "abc1234").state());
        assertEquals(State.NONE, GitHubApi.resolveActionStatus(
                JsonParser.parseString("{\"workflow_runs\":[]}").getAsJsonObject(), "abc1234").state());

        String multiSameSha = """
                {
                  "workflow_runs": [
                    {"head_sha": "abc1234def", "status": "completed", "conclusion": "success"},
                    {"head_sha": "abc1234def", "status": "completed", "conclusion": "failure"}
                  ]
                }
                """;
        assertEquals(State.FAILED, GitHubApi.resolveActionStatus(
                JsonParser.parseString(multiSameSha).getAsJsonObject(), "abc1234").state());

        String running = """
                {
                  "workflow_runs": [
                    {"head_sha": "abc1234def", "status": "in_progress", "conclusion": null},
                    {"head_sha": "old9999", "status": "completed", "conclusion": "failure"}
                  ]
                }
                """;
        assertEquals(State.RUNNING, GitHubApi.resolveActionStatus(
                JsonParser.parseString(running).getAsJsonObject(), "abc1234").state());

        String passed = """
                {
                  "workflow_runs": [
                    {"head_sha": "abc1234def", "status": "completed", "conclusion": "success"}
                  ]
                }
                """;
        assertEquals(State.PASSED, GitHubApi.resolveActionStatus(
                JsonParser.parseString(passed).getAsJsonObject(), "abc1234").state());
    }

    @Test
    void checksTrustedGitHubAvatarDomains() {
        assertTrue(GitHubApi.trustedAvatarUri(URI.create("https://avatars.githubusercontent.com/u/123?v=4&s=96")));
        assertTrue(GitHubApi.trustedAvatarUri(URI.create("https://github.com/identicons/octocat.png")));
        assertFalse(GitHubApi.trustedAvatarUri(URI.create("http://avatars.githubusercontent.com/u/123")));
        assertFalse(GitHubApi.trustedAvatarUri(URI.create("https://evilgithubusercontent.com/u/123")));
        assertFalse(GitHubApi.trustedAvatarUri(URI.create("https://example.com/a.png")));
    }
}
