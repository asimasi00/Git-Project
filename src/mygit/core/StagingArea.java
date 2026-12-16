package mygit.core;

import mygit.datastructures.AVLTree;
import mygit.datastructures.MyArrayList;

public class StagingArea {
    public enum ChangeType {
        ADDED,
        MODIFIED,
        DELETED
    }

    public static class StagingEntry {
        private final String path;
        private final ChangeType changeType;
        private final String hash;

        public StagingEntry(String path, ChangeType changeType, String hash) {
            this.path = path;
            this.changeType = changeType;
            this.hash = hash;
        }

        public String getPath() {
            return path;
        }

        public ChangeType getChangeType() {
            return changeType;
        }

        public String getHash() {
            return hash;
        }
    }

    private final AVLTree<String, StagingEntry> entries;

    public StagingArea() {
        this.entries = new AVLTree<>();
    }

    public void addOrUpdate(StagingEntry entry) {
        entries.insert(entry.getPath(), entry);
    }

    public void remove(String path) {
        entries.remove(path);
    }

    public StagingEntry get(String path) {
        return entries.get(path);
    }

    public boolean contains(String path) {
        return entries.contains(path);
    }

    public MyArrayList<StagingEntry> getAllEntries() {
        return entries.inOrderValues();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
