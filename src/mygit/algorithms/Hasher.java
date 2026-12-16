package mygit.algorithms;

import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.VcsException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class Hasher {

    public String hashBlob(byte[] content) {
        byte[] safeContent = (content == null) ? new byte[0] : content;
        return computeSha1("blob", safeContent);
    }

    public String hashBlob(String content) {
        String safe = (content == null) ? "" : content;
        return hashBlob(safe.getBytes(StandardCharsets.UTF_8));
    }

    public String hashCommit(String parentHash, String author, long timestamp,
                             String message, AVLTree<String, TrackedFile> files) {
        StringBuilder payload = new StringBuilder();
        payload.append("parent:").append(parentHash == null ? "" : parentHash).append("\n");
        payload.append("author:").append(author == null ? "" : author).append("\n");
        payload.append("timestamp:").append(timestamp).append("\n");
        payload.append("message:").append(message == null ? "" : message).append("\n");

        if (files != null) {
            MyArrayList<TrackedFile> sortedFiles = files.inOrderValues();
            for (int i = 0; i < sortedFiles.size(); i++) {
                TrackedFile tf = sortedFiles.get(i);
                payload.append("file:")
                        .append(tf.getPath())
                        .append(":")
                        .append(tf.getHash())
                        .append("\n");
            }
        }

        byte[] payloadBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        return computeSha1("commit", payloadBytes);
    }

    private String computeSha1(String type, byte[] content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            String header = type + " " + content.length + "\0";
            md.update(header.getBytes(StandardCharsets.UTF_8));
            md.update(content);
            byte[] digest = md.digest();
            return bytesToHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new VcsException("SHA-1 algorithm is not available", e);
        }
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            int val = b & 0xFF;
            if (val < 16) {
                hex.append('0');
            }
            hex.append(Integer.toHexString(val));
        }
        return hex.toString();
    }
}