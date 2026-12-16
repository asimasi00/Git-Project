package mygit.algorithms;

import mygit.core.Commit;
import mygit.datastructures.BST;
import mygit.datastructures.MyHashMap;

public class LcaFinder {

    public Commit findLca(BST<String, Commit> commitTree, String targetCommitId, String sourceCommitId) {
        if (commitTree == null || targetCommitId == null || sourceCommitId == null) {
            return null;
        }

        MyHashMap<String, Boolean> visited = new MyHashMap<>();
        String currentId = targetCommitId;
        while (currentId != null && !currentId.isEmpty()) {
            visited.put(currentId, Boolean.TRUE);
            Commit commit = commitTree.get(currentId);
            if (commit == null) {
                break;
            }
            currentId = commit.getParentHash();
        }

        currentId = sourceCommitId;
        while (currentId != null && !currentId.isEmpty()) {
            if (visited.containsKey(currentId)) {
                return commitTree.get(currentId);
            }
            Commit commit = commitTree.get(currentId);
            if (commit == null) {
                break;
            }
            currentId = commit.getParentHash();
        }

        return null;
    }

    public boolean isAncestor(BST<String, Commit> commitTree, String ancestorId, String descendantId) {
        if (commitTree == null || ancestorId == null || ancestorId.isEmpty()
                || descendantId == null || descendantId.isEmpty()) {
            return false;
        }

        String currentId = descendantId;
        while (currentId != null && !currentId.isEmpty()) {
            if (currentId.equals(ancestorId)) {
                return true;
            }
            Commit commit = commitTree.get(currentId);
            if (commit == null) {
                break;
            }
            currentId = commit.getParentHash();
        }
        return false;
    }
}