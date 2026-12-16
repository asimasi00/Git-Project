package mygit.core;

import mygit.datastructures.BST;
import mygit.datastructures.BranchTree;

public class Repository {
    private String workingDir;
    private boolean initialized;
    private String headRef;
    private boolean detachedHead;
    private Config config;
    private final RefTable refTable;
    private final BST<String, Commit> commitTree;
    private final BranchTree<Commit> branchTree;
    private final StagingArea stagingArea;
    private MergeState mergeState;

    public Repository(String workingDir) {
        this.workingDir = workingDir;
        this.initialized = false;
        this.headRef = null;
        this.detachedHead = false;
        this.config = new Config();
        this.refTable = new RefTable();
        this.commitTree = new BST<>();
        this.branchTree = new BranchTree<>();
        this.stagingArea = new StagingArea();
        this.mergeState = null;
    }

    public void resetInMemory() {
        this.initialized = false;
        this.headRef = null;
        this.detachedHead = false;
        this.config = new Config();
        this.refTable.clear();
        this.commitTree.clear();
        this.branchTree.clear();
        this.stagingArea.clear();
        this.mergeState = null;
    }

    public String getWorkingDir() {
        return workingDir;
    }

    public void setWorkingDir(String workingDir) {
        this.workingDir = workingDir;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public void setInitialized(boolean initialized) {
        this.initialized = initialized;
    }

    public String getHeadRef() {
        return headRef;
    }

    public void setHeadRef(String headRef) {
        this.headRef = headRef;
    }

    public boolean isDetachedHead() {
        return detachedHead;
    }

    public void setDetachedHead(boolean detachedHead) {
        this.detachedHead = detachedHead;
    }

    public Config getConfig() {
        return config;
    }

    public void setConfig(Config config) {
        this.config = config;
    }

    public RefTable getRefTable() {
        return refTable;
    }

    public BST<String, Commit> getCommitTree() {
        return commitTree;
    }

    public BranchTree<Commit> getBranchTree() {
        return branchTree;
    }

    public StagingArea getStagingArea() {
        return stagingArea;
    }

    public MergeState getMergeState() {
        return mergeState;
    }

    public void setMergeState(MergeState mergeState) {
        this.mergeState = mergeState;
    }

    public boolean isMerging() {
        return mergeState != null;
    }

    public String getHeadCommitId() {
        if (headRef == null || headRef.isEmpty()) {
            return null;
        }
        if (detachedHead) {
            return headRef;
        }
        return refTable.get(headRef);
    }

    public Commit getHeadCommit() {
        String id = getHeadCommitId();
        if (id == null || id.isEmpty()) {
            return null;
        }
        return commitTree.get(id);
    }
}