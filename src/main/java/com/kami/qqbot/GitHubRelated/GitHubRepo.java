package com.kami.qqbot.GitHubRelated;

import java.util.List;

/** GitHub 仓库详情、贡献者、最新提交与 Actions 工作流状态快照。 */
public final class GitHubRepo {

    public static final class Contributor {
        private final String login;
        private final String avatarUrl;
        private final int contributions;

        public Contributor(String login, String avatarUrl, int contributions) {
            this.login = login;
            this.avatarUrl = avatarUrl;
            this.contributions = contributions;
        }

        public String login() { return login; }
        public String avatarUrl() { return avatarUrl; }
        public int contributions() { return contributions; }
    }

    public static final class LatestCommit {
        private final String sha;
        private final String message;
        private final String committedAt;

        public LatestCommit(String sha, String message, String committedAt) {
            this.sha = sha;
            this.message = message;
            this.committedAt = committedAt;
        }

        public String sha() { return sha; }
        public String message() { return message; }
        public String committedAt() { return committedAt; }
    }

    public static final class ActionStatus {
        public enum State {
            PASSED,
            FAILED,
            RUNNING,
            CANCELLED,
            NONE
        }

        private final State state;
        private final String label;

        public ActionStatus(State state, String label) {
            this.state = state;
            this.label = label;
        }

        public State state() { return state; }
        public String label() { return label; }
    }

    private final String name;
    private final String fullName;
    private final String htmlUrl;
    private final String ownerLogin;
    private final String ownerAvatarUrl;
    private final String ownerType;
    private final String description;
    private final long stars;
    private final long openIssues;
    private final boolean hasIssues;
    private final long forks;
    private final String language;
    private final String license;
    private final String defaultBranch;
    private final boolean fork;
    private final String parentFullName;
    private final boolean archived;
    private final boolean template;
    private final boolean empty;
    private final boolean missingSpecialRepo;
    private final boolean contributorsTruncated;
    private final List<Contributor> contributors;
    private final LatestCommit latestCommit;
    private final ActionStatus actionStatus;
    private final String readmeText;

    public GitHubRepo(
            String name,
            String fullName,
            String htmlUrl,
            String ownerLogin,
            String ownerAvatarUrl,
            String ownerType,
            String description,
            long stars,
            long openIssues,
            boolean hasIssues,
            long forks,
            String language,
            String license,
            boolean fork,
            String parentFullName,
            boolean archived,
            boolean template,
            boolean empty,
            boolean contributorsTruncated,
            List<Contributor> contributors,
            LatestCommit latestCommit,
            ActionStatus actionStatus) {
        this(name, fullName, htmlUrl, ownerLogin, ownerAvatarUrl, ownerType, description,
                stars, openIssues, hasIssues, forks, language, license, fork, parentFullName,
                archived, template, empty, false, contributorsTruncated, contributors, latestCommit, actionStatus, null);
    }

    public GitHubRepo(
            String name,
            String fullName,
            String htmlUrl,
            String ownerLogin,
            String ownerAvatarUrl,
            String ownerType,
            String description,
            long stars,
            long openIssues,
            boolean hasIssues,
            long forks,
            String language,
            String license,
            boolean fork,
            String parentFullName,
            boolean archived,
            boolean template,
            boolean empty,
            boolean missingSpecialRepo,
            boolean contributorsTruncated,
            List<Contributor> contributors,
            LatestCommit latestCommit,
            ActionStatus actionStatus) {
        this(name, fullName, htmlUrl, ownerLogin, ownerAvatarUrl, ownerType, description,
                stars, openIssues, hasIssues, forks, language, license, fork, parentFullName,
                archived, template, empty, missingSpecialRepo, contributorsTruncated, contributors,
                latestCommit, actionStatus, null);
    }

    public GitHubRepo(
            String name,
            String fullName,
            String htmlUrl,
            String ownerLogin,
            String ownerAvatarUrl,
            String ownerType,
            String description,
            long stars,
            long openIssues,
            boolean hasIssues,
            long forks,
            String language,
            String license,
            boolean fork,
            String parentFullName,
            boolean archived,
            boolean template,
            boolean empty,
            boolean missingSpecialRepo,
            boolean contributorsTruncated,
            List<Contributor> contributors,
            LatestCommit latestCommit,
            ActionStatus actionStatus,
            String readmeText) {
        this(name, fullName, htmlUrl, ownerLogin, ownerAvatarUrl, ownerType, description,
                stars, openIssues, hasIssues, forks, language, license, "main", fork, parentFullName,
                archived, template, empty, missingSpecialRepo, contributorsTruncated, contributors,
                latestCommit, actionStatus, readmeText);
    }

    public GitHubRepo(
            String name,
            String fullName,
            String htmlUrl,
            String ownerLogin,
            String ownerAvatarUrl,
            String ownerType,
            String description,
            long stars,
            long openIssues,
            boolean hasIssues,
            long forks,
            String language,
            String license,
            String defaultBranch,
            boolean fork,
            String parentFullName,
            boolean archived,
            boolean template,
            boolean empty,
            boolean missingSpecialRepo,
            boolean contributorsTruncated,
            List<Contributor> contributors,
            LatestCommit latestCommit,
            ActionStatus actionStatus,
            String readmeText) {
        this.name = name;
        this.fullName = fullName;
        this.htmlUrl = htmlUrl;
        this.ownerLogin = ownerLogin;
        this.ownerAvatarUrl = ownerAvatarUrl;
        this.ownerType = ownerType;
        this.description = description;
        this.stars = stars;
        this.openIssues = openIssues;
        this.hasIssues = hasIssues;
        this.forks = forks;
        this.language = language;
        this.license = license;
        this.defaultBranch = defaultBranch;
        this.fork = fork;
        this.parentFullName = parentFullName;
        this.archived = archived;
        this.template = template;
        this.empty = empty;
        this.missingSpecialRepo = missingSpecialRepo;
        this.contributorsTruncated = contributorsTruncated;
        this.contributors = List.copyOf(contributors);
        this.latestCommit = latestCommit;
        this.actionStatus = actionStatus;
        this.readmeText = readmeText;
    }

    public String name() { return name; }
    public String fullName() { return fullName; }
    public String htmlUrl() { return htmlUrl; }
    public String ownerLogin() { return ownerLogin; }
    public String ownerAvatarUrl() { return ownerAvatarUrl; }
    public String ownerType() { return ownerType; }
    public String description() { return description; }
    public long stars() { return stars; }
    public long openIssues() { return openIssues; }
    public boolean hasIssues() { return hasIssues; }
    public long forks() { return forks; }
    public String language() { return language; }
    public String license() { return license; }
    public String defaultBranch() { return defaultBranch; }
    public boolean fork() { return fork; }
    public String parentFullName() { return parentFullName; }
    public boolean archived() { return archived; }
    public boolean template() { return template; }
    public boolean empty() { return empty; }
    public boolean missingSpecialRepo() { return missingSpecialRepo; }
    public boolean profileRepo() { return ownerLogin != null && ownerLogin.equalsIgnoreCase(name); }
    public boolean orgMetaRepo() { return ".github".equalsIgnoreCase(name); }
    public boolean contributorsTruncated() { return contributorsTruncated; }
    public List<Contributor> contributors() { return contributors; }
    public LatestCommit latestCommit() { return latestCommit; }
    public ActionStatus actionStatus() { return actionStatus; }
    public String readmeText() { return readmeText; }
}
