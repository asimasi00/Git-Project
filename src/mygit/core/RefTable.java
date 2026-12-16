package mygit.core;

import mygit.datastructures.MyArrayList;
import mygit.datastructures.MyHashMap;

public class RefTable {
    private final MyHashMap<String, String> refs;

    public RefTable() {
        this.refs = new MyHashMap<>();
    }

    public void put(String branchName, String commitId) {
        refs.put(branchName, commitId);
    }

    public String get(String branchName) {
        return refs.get(branchName);
    }

    public boolean containsBranch(String branchName) {
        return refs.containsKey(branchName);
    }

    public MyArrayList<String> getAllBranchNames() {
        return refs.keys();
    }

    public int size() {
        return refs.size();
    }

    public void clear() {
        refs.clear();
    }
}