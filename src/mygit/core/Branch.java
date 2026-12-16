package mygit.core;

public class Branch {
    private final String name;
    private String headCommitId;
    private final String parentBranchName;
    private final String forkCommitId;

    public Branch(String name, String headCommitId, String parentBranchName, String forkCommitId) {
        this.name = name;
        this.headCommitId = headCommitId;
        this.parentBranchName = parentBranchName;
        this.forkCommitId = forkCommitId;
    }

    public String getName() {
        return name;
    }

    public String getHeadCommitId() {
        return headCommitId;
    }

    public void setHeadCommitId(String headCommitId) {
        this.headCommitId = headCommitId;
    }

    public String getParentBranchName() {
        return parentBranchName;
    }

    public String getForkCommitId() {
        return forkCommitId;
    }
}
