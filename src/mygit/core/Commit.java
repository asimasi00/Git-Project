package mygit.core;

import mygit.datastructures.AVLTree;

public class Commit {
    private final String hash;
    private final String parentHash;
    private final String author;
    private final long timestamp;
    private final String message;
    private final AVLTree<String, TrackedFile> files;

    public Commit(String hash, String parentHash, String author, long timestamp, String message, AVLTree<String, TrackedFile> files) {
        this.hash = hash;
        this.parentHash = parentHash;
        this.author = author;
        this.timestamp = timestamp;
        this.message = message;
        this.files = files != null ? files : new AVLTree<>();
    }

    public String getHash() {
        return hash;
    }

    public String getParentHash() {
        return parentHash;
    }

    public String getAuthor() {
        return author;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getMessage() {
        return message;
    }

    public AVLTree<String, TrackedFile> getFiles() {
        return files;
    }
}