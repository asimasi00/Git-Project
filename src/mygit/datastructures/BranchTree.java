package mygit.datastructures;

public class BranchTree<T> {
    public static class BranchNode<T> {
        private final String branchName;
        private final BranchNode<T> parent;
        private final String forkCommitId;
        private final MyLinkedList<T> commits;
        private final MyArrayList<BranchNode<T>> children;

        public BranchNode(String branchName, BranchNode<T> parent, String forkCommitId) {
            this.branchName = branchName;
            this.parent = parent;
            this.forkCommitId = forkCommitId;
            this.commits = new MyLinkedList<>();
            this.children = new MyArrayList<>();
        }

        public String getBranchName() {
            return branchName;
        }

        public BranchNode<T> getParent() {
            return parent;
        }

        public String getForkCommitId() {
            return forkCommitId;
        }

        public MyLinkedList<T> getCommits() {
            return commits;
        }

        public MyArrayList<BranchNode<T>> getChildren() {
            return children;
        }

        public void addCommit(T commit) {
            commits.addLast(commit);
        }

        public void addChild(BranchNode<T> child) {
            children.add(child);
        }
    }

    private BranchNode<T> root;

    public BranchTree() {
        this.root = null;
    }

    public BranchNode<T> setRoot(String branchName) {
        this.root = new BranchNode<>(branchName, null, null);
        return this.root;
    }

    public BranchNode<T> getRoot() {
        return root;
    }

    public BranchNode<T> addBranch(String parentName, String newBranchName, String forkCommitId) {
        BranchNode<T> parentNode = findBranch(parentName);
        if (parentNode == null) return null;
        BranchNode<T> child = new BranchNode<>(newBranchName, parentNode, forkCommitId);
        parentNode.addChild(child);
        return child;
    }

    public BranchNode<T> findBranch(String branchName) {
        if (root == null || branchName == null) return null;
        return findBranchRec(root, branchName);
    }

    private BranchNode<T> findBranchRec(BranchNode<T> current, String branchName) {
        if (current.getBranchName().equals(branchName)) {
            return current;
        }
        MyArrayList<BranchNode<T>> children = current.getChildren();
        for (int i = 0; i < children.size(); i++) {
            BranchNode<T> found = findBranchRec(children.get(i), branchName);
            if (found != null) return found;
        }
        return null;
    }

    public boolean containsBranch(String branchName) {
        return findBranch(branchName) != null;
    }

    public MyArrayList<BranchNode<T>> getAllBranches() {
        MyArrayList<BranchNode<T>> result = new MyArrayList<>();
        collectBranches(root, result);
        return result;
    }

    private void collectBranches(BranchNode<T> current, MyArrayList<BranchNode<T>> result) {
        if (current == null) return;
        result.add(current);
        MyArrayList<BranchNode<T>> children = current.getChildren();
        for (int i = 0; i < children.size(); i++) {
            collectBranches(children.get(i), result);
        }
    }

    public void clear() {
        this.root = null;
    }
}