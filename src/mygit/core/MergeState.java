package mygit.core;

import mygit.datastructures.MyArrayList;

public class MergeState {
    private final String sourceBranch;
    private final String targetBranch;
    private final String baseCommitId;
    private final String sourceHeadCommitId;
    private final MyArrayList<String> conflictedFiles;

    public MergeState(String sourceBranch, String targetBranch, String baseCommitId,
                      String sourceHeadCommitId, MyArrayList<String> conflictedFiles) {
        this.sourceBranch = sourceBranch;
        this.targetBranch = targetBranch;
        this.baseCommitId = baseCommitId;
        this.sourceHeadCommitId = sourceHeadCommitId;
        this.conflictedFiles = conflictedFiles != null ? conflictedFiles : new MyArrayList<>();
    }

    public String getSourceBranch() {
        return sourceBranch;
    }

    public String getTargetBranch() {
        return targetBranch;
    }

    public String getBaseCommitId() {
        return baseCommitId;
    }

    public String getSourceHeadCommitId() {
        return sourceHeadCommitId;
    }

    public MyArrayList<String> getConflictedFiles() {
        return conflictedFiles;
    }

    public boolean isConflicted(String path) {
        return conflictedFiles.contains(path);
    }

    public boolean removeConflictedFile(String path) {
        return conflictedFiles.remove(path);
    }

    public boolean hasRemainingConflicts() {
        return !conflictedFiles.isEmpty();
    }
}