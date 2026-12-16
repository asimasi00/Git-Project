package mygit.service;

import mygit.core.Commit;
import mygit.core.Repository;
import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.BranchTree;
import mygit.datastructures.MyArrayList;
import mygit.datastructures.MyLinkedList;
import mygit.datastructures.MyPriorityQueue;
import mygit.exception.RepositoryException;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public class HistoryService {
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Repository repository;
    private final RepositoryService repositoryService;

    public HistoryService(Repository repository, RepositoryService repositoryService) {
        this.repository = repository;
        this.repositoryService = repositoryService;
    }

    public String log() {
        repositoryService.requireInitialized();
        Commit headCommit = repository.getHeadCommit();
        if (headCommit == null) {
            return "No commits yet";
        }

        StringBuilder sb = new StringBuilder();
        if (repository.isDetachedHead()) {
            String currentId = headCommit.getHash();
            while (currentId != null && !currentId.isEmpty()) {
                Commit c = repository.getCommitTree().get(currentId);
                if (c == null) break;
                appendCommitLog(sb, c);
                currentId = c.getParentHash();
            }
        } else {
            BranchTree.BranchNode<Commit> currentBranch = repository.getBranchTree().findBranch(repository.getHeadRef());
            String stopAtCommitId = null;

            while (currentBranch != null) {
                MyLinkedList.Node<Commit> cursor = currentBranch.getCommits().getTail();
                if (stopAtCommitId != null) {
                    while (cursor != null && !cursor.data.getHash().equals(stopAtCommitId)) {
                        cursor = cursor.prev;
                    }
                }

                while (cursor != null) {
                    appendCommitLog(sb, cursor.data);
                    cursor = cursor.prev;
                }

                stopAtCommitId = currentBranch.getForkCommitId();
                currentBranch = currentBranch.getParent();

                // If parent branch has no exclusive commits, climb up until we find the branch containing stopAtCommitId
                while (currentBranch != null && stopAtCommitId != null && !containsCommit(currentBranch, stopAtCommitId)) {
                    currentBranch = currentBranch.getParent();
                }
            }
        }

        return sb.toString().trim();
    }

    public String show(String commitId) {
        repositoryService.requireInitialized();
        repositoryService.requireHasCommits();

        Commit commit = repository.getCommitTree().get(commitId);
        if (commit == null) {
            throw new RepositoryException("Commit not found: " + commitId);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("commit ").append(commit.getHash()).append("\n");
        sb.append("Author: ").append(commit.getAuthor()).append("\n");
        sb.append("Date:   ").append(formatTime(commit.getTimestamp())).append("\n");
        if (commit.getParentHash() != null && !commit.getParentHash().isEmpty()) {
            sb.append("Parent: ").append(commit.getParentHash()).append("\n");
        }
        sb.append("\n    ").append(commit.getMessage()).append("\n\n");
        sb.append("Changed files:\n");

        Commit parent = (commit.getParentHash() == null || commit.getParentHash().isEmpty())
                ? null
                : repository.getCommitTree().get(commit.getParentHash());
        AVLTree<String, TrackedFile> parentFiles = parent != null ? parent.getFiles() : new AVLTree<>();

        boolean anyChange = false;
        MyArrayList<TrackedFile> files = commit.getFiles().inOrderValues();
        for (int i = 0; i < files.size(); i++) {
            TrackedFile tf = files.get(i);
            TrackedFile pf = parentFiles.get(tf.getPath());
            if (pf == null) {
                sb.append("  [ADDED]    ").append(tf.getPath()).append("\n");
                anyChange = true;
            } else if (!pf.getHash().equals(tf.getHash()) || tf.isPhysicalCopy()) {
                sb.append("  [MODIFIED] ").append(tf.getPath()).append("\n");
                anyChange = true;
            }
        }

        MyArrayList<TrackedFile> parentList = parentFiles.inOrderValues();
        for (int i = 0; i < parentList.size(); i++) {
            TrackedFile pf = parentList.get(i);
            if (!commit.getFiles().contains(pf.getPath())) {
                sb.append("  [DELETED]  ").append(pf.getPath()).append("\n");
                anyChange = true;
            }
        }

        if (!anyChange) {
            sb.append("  (no file changes)\n");
        }

        return sb.toString().trim();
    }

    public String search(String keyword) {
        repositoryService.requireInitialized();
        if (keyword == null || keyword.trim().isEmpty()) {
            throw new RepositoryException("Search keyword cannot be empty.");
        }

        String lowerKeyword = keyword.trim().toLowerCase();
        MyArrayList<Commit> allCommits = repository.getCommitTree().inOrderValues();
        MyPriorityQueue<SearchResult> pq = new MyPriorityQueue<>();

        for (int i = 0; i < allCommits.size(); i++) {
            Commit c = allCommits.get(i);
            int score = countOccurrences(c.getMessage().toLowerCase(), lowerKeyword);
            if (score > 0) {
                pq.insert(new SearchResult(c, score));
            }
        }

        if (pq.isEmpty()) {
            return "No commits found matching \"" + keyword + "\".";
        }

        StringBuilder sb = new StringBuilder();
        while (!pq.isEmpty()) {
            SearchResult res = pq.extractMax();
            Commit c = res.commit;
            sb.append("[score: ").append(res.score).append("] ")
                    .append(shortHash(c.getHash())).append("  ")
                    .append(formatTime(c.getTimestamp())).append("  ")
                    .append(c.getMessage()).append("\n");
        }
        return sb.toString().trim();
    }

    private boolean containsCommit(BranchTree.BranchNode<Commit> node, String commitId) {
        MyLinkedList.Node<Commit> cursor = node.getCommits().getTail();
        while (cursor != null) {
            if (cursor.data.getHash().equals(commitId)) {
                return true;
            }
            cursor = cursor.prev;
        }
        return false;
    }

    private void appendCommitLog(StringBuilder sb, Commit c) {
        sb.append("commit ").append(c.getHash())
                .append("  ").append(c.getAuthor())
                .append("  ").append(formatTime(c.getTimestamp())).append("\n")
                .append("    ").append(c.getMessage()).append("\n\n");
    }

    private int countOccurrences(String text, String sub) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) != -1) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    private String formatTime(long timestamp) {
        return TIME_FORMATTER.format(Instant.ofEpochMilli(timestamp));
    }

    private String shortHash(String hash) {
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }

    private static class SearchResult implements Comparable<SearchResult> {
        final Commit commit;
        final int score;

        SearchResult(Commit commit, int score) {
            this.commit = commit;
            this.score = score;
        }

        @Override
        public int compareTo(SearchResult other) {
            int cmp = Integer.compare(this.score, other.score);
            if (cmp != 0) return cmp;
            return Long.compare(this.commit.getTimestamp(), other.commit.getTimestamp());
        }
    }
}