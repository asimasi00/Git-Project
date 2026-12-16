package mygit.core;

public class TrackedFile {
    private final String path;
    private final String hash;
    private String sourceCommitId;
    private final boolean physicalCopy;

    public TrackedFile(String path, String hash, String sourceCommitId, boolean physicalCopy) {
        this.path = path;
        this.hash = hash;
        this.sourceCommitId = sourceCommitId;
        this.physicalCopy = physicalCopy;
    }

    public String getPath() {
        return path;
    }

    public String getHash() {
        return hash;
    }

    public String getSourceCommitId() {
        return sourceCommitId;
    }

    public void setSourceCommitId(String sourceCommitId) {
        this.sourceCommitId = sourceCommitId;
    }

    public boolean isPhysicalCopy() {
        return physicalCopy;
    }
}