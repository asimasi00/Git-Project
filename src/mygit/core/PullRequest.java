package mygit.core;

public class PullRequest {
    public enum Status {
        OPEN,
        MERGED,
        REJECTED
    }

    private final int id;
    private final String sourceBranch;
    private final String targetBranch;
    private final String title;
    private Status status;
    private final long timestamp;

    public PullRequest(int id, String sourceBranch, String targetBranch, String title, Status status, long timestamp) {
        this.id = id;
        this.sourceBranch = sourceBranch;
        this.targetBranch = targetBranch;
        this.title = title;
        this.status = status;
        this.timestamp = timestamp;
    }

    public int getId() {
        return id;
    }

    public String getSourceBranch() {
        return sourceBranch;
    }

    public String getTargetBranch() {
        return targetBranch;
    }

    public String getTitle() {
        return title;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public long getTimestamp() {
        return timestamp;
    }
}