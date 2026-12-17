package mygit.storage;

import mygit.core.Branch;
import mygit.core.Commit;
import mygit.core.Config;
import mygit.core.MergeState;
import mygit.core.PullRequest;
import mygit.core.Repository;
import mygit.core.StagingArea;
import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.BST;
import mygit.datastructures.BranchTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.RepositoryException;
import mygit.exception.StorageException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

public class FileManager implements RepositoryStorage {

    public static final String MYGIT_DIR = ".mygit";
    private static final String HEAD_FILE = "HEAD";
    private static final String CONFIG_FILE = "config";
    private static final String MERGE_STATE_FILE = "MERGE_STATE";
    private static final String STAGING_DIR = "staging";
    private static final String STAGING_INDEX_FILE = "index.txt";
    private static final String STAGING_FILES_DIR = "files";
    private static final String REFS_HEADS_DIR = "refs/heads";
    private static final String COMMITS_DIR = "commits";
    private static final String PULL_REQUESTS_DIR = "pull-requests";

    private Path mygitRoot(String workingDir) {
        return Paths.get(workingDir).toAbsolutePath().normalize().resolve(MYGIT_DIR);
    }

    @Override
    public boolean repositoryExists(String workingDir) {
        Path root = mygitRoot(workingDir);
        return Files.isDirectory(root) && Files.exists(root.resolve(HEAD_FILE));
    }

    @Override
    public void initRepository(String workingDir) {
        Path root = mygitRoot(workingDir);
        try {
            Files.createDirectories(root.resolve(STAGING_DIR).resolve(STAGING_FILES_DIR));
            Files.createDirectories(root.resolve(REFS_HEADS_DIR));
            Files.createDirectories(root.resolve(COMMITS_DIR));

            saveHead(workingDir, "main", false);
            saveConfig(workingDir, new Config());
            saveBranch(workingDir, new Branch("main", "", "", ""));
            saveStagingIndex(workingDir, new StagingArea());
        } catch (IOException e) {
            throw new StorageException("Failed to initialize repository in " + workingDir, e);
        }
    }

    @Override
    public void loadRepository(Repository repository) {
        String workingDir = repository.getWorkingDir();
        repository.resetInMemory();

        if (!repositoryExists(workingDir)) {
            return;
        }

        repository.setInitialized(true);
        loadHead(workingDir, repository);
        repository.setConfig(loadConfig(workingDir));
        loadAllCommitsIntoBst(workingDir, repository.getCommitTree());
        rebuildBranchesAndRefs(workingDir, repository);
        loadStagingIndex(workingDir, repository.getStagingArea());
        repository.setMergeState(loadMergeState(workingDir));
    }

    private void loadHead(String workingDir, Repository repository) {
        Path headPath = mygitRoot(workingDir).resolve(HEAD_FILE);
        String content = readFileText(headPath).trim();
        if (content.startsWith("ref:")) {
            repository.setDetachedHead(false);
            repository.setHeadRef(content.substring(4).trim());
        } else {
            repository.setDetachedHead(true);
            repository.setHeadRef(content);
        }
    }

    private Config loadConfig(String workingDir) {
        Config config = new Config();
        Path configPath = mygitRoot(workingDir).resolve(CONFIG_FILE);
        if (!Files.exists(configPath)) {
            return config;
        }
        String content = readFileText(configPath);
        String[] lines = splitLines(content);
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = unescape(line.substring(eq + 1));
            switch (key) {
                case "user.name" -> config.setUserName(val);
                case "user.email" -> config.setUserEmail(val);
                case "remote.path" -> config.setRemotePath(val);
            }
        }
        return config;
    }

    private void loadAllCommitsIntoBst(String workingDir, BST<String, Commit> commitTree) {
        File commitsFolder = mygitRoot(workingDir).resolve(COMMITS_DIR).toFile();
        File[] commitDirs = commitsFolder.listFiles();
        if (commitDirs == null) return;

        for (File dir : commitDirs) {
            if (!dir.isDirectory()) continue;
            File metaFile = new File(dir, "meta.txt");
            if (!metaFile.exists()) continue;
            Commit commit = loadSingleCommit(dir.toPath());
            if (commit != null) {
                commitTree.insert(commit.getHash(), commit);
            }
        }
    }

    private Commit loadSingleCommit(Path commitDir) {
        String metaContent = readFileText(commitDir.resolve("meta.txt"));
        String hash = "";
        String parentHash = "";
        String author = "";
        long timestamp = 0L;
        String message = "";

        String[] lines = splitLines(metaContent);
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = unescape(line.substring(eq + 1));
            switch (key) {
                case "hash" -> hash = val;
                case "parent" -> parentHash = val;
                case "author" -> author = val;
                case "timestamp" -> timestamp = Long.parseLong(val.trim());
                case "message" -> message = val;
            }
        }

        AVLTree<String, TrackedFile> files = new AVLTree<>();
        Path filesListPath = commitDir.resolve("files.txt");
        if (Files.exists(filesListPath)) {
            String filesContent = readFileText(filesListPath);
            String[] fileLines = splitLines(filesContent);
            for (String line : fileLines) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 4) continue;
                String path = unescape(parts[0]);
                String fileHash = unescape(parts[1]);
                String sourceCommitId = unescape(parts[2]);
                boolean physicalCopy = Boolean.parseBoolean(parts[3]);
                files.insert(path, new TrackedFile(path, fileHash, sourceCommitId, physicalCopy));
            }
        }

        return new Commit(hash, parentHash, author, timestamp, message, files);
    }

    private void rebuildBranchesAndRefs(String workingDir, Repository repository) {
        MyArrayList<Branch> branches = loadAllBranches(workingDir);
        if (branches.isEmpty()) return;

        for (int i = 0; i < branches.size(); i++) {
            Branch b = branches.get(i);
            String headId = (b.getHeadCommitId() == null || b.getHeadCommitId().isEmpty()) ? null : b.getHeadCommitId();
            repository.getRefTable().put(b.getName(), headId);
        }

        BranchTree<Commit> branchTree = repository.getBranchTree();
        MyArrayList<Branch> remaining = new MyArrayList<>();
        Branch rootBranch = null;

        for (int i = 0; i < branches.size(); i++) {
            Branch b = branches.get(i);
            if (b.getParentBranchName() == null || b.getParentBranchName().isEmpty()) {
                if (rootBranch == null || "main".equals(b.getName())) {
                    rootBranch = b;
                }
            } else {
                remaining.add(b);
            }
        }

        if (rootBranch == null) {
            rootBranch = branches.get(0);
            remaining.remove(rootBranch);
        }

        BranchTree.BranchNode<Commit> rootNode = branchTree.setRoot(rootBranch.getName());
        populateBranchCommits(rootNode, rootBranch, repository.getCommitTree());

        boolean progress = true;
        while (!remaining.isEmpty() && progress) {
            progress = false;
            for (int i = 0; i < remaining.size(); i++) {
                Branch b = remaining.get(i);
                if (branchTree.containsBranch(b.getParentBranchName())) {
                    String forkId = (b.getForkCommitId() == null || b.getForkCommitId().isEmpty()) ? null : b.getForkCommitId();
                    BranchTree.BranchNode<Commit> node = branchTree.addBranch(b.getParentBranchName(), b.getName(), forkId);
                    populateBranchCommits(node, b, repository.getCommitTree());
                    remaining.remove(i);
                    i--;
                    progress = true;
                }
            }
        }
    }

    private void populateBranchCommits(BranchTree.BranchNode<Commit> node, Branch branch, BST<String, Commit> commitTree) {
        String currentId = branch.getHeadCommitId();
        String forkId = branch.getForkCommitId();
        while (currentId != null && !currentId.isEmpty()) {
            if (forkId != null && !forkId.isEmpty() && currentId.equals(forkId)) {
                break;
            }
            Commit commit = commitTree.get(currentId);
            if (commit == null) {
                break;
            }
            node.getCommits().addFirst(commit);
            currentId = commit.getParentHash();
        }
    }

    private void loadStagingIndex(String workingDir, StagingArea stagingArea) {
        Path indexPath = mygitRoot(workingDir).resolve(STAGING_DIR).resolve(STAGING_INDEX_FILE);
        if (!Files.exists(indexPath)) return;

        String content = readFileText(indexPath);
        String[] lines = splitLines(content);
        for (String line : lines) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length < 3) continue;
            String path = unescape(parts[0]);
            StagingArea.ChangeType type = StagingArea.ChangeType.valueOf(parts[1]);
            String hash = unescape(parts[2]);
            stagingArea.addOrUpdate(new StagingArea.StagingEntry(path, type, hash));
        }
    }

    private MergeState loadMergeState(String workingDir) {
        Path mergeStatePath = mygitRoot(workingDir).resolve(MERGE_STATE_FILE);
        if (!Files.exists(mergeStatePath)) {
            return null;
        }
        String content = readFileText(mergeStatePath);
        String sourceBranch = "";
        String targetBranch = "";
        String baseCommitId = "";
        String sourceHeadCommitId = "";
        MyArrayList<String> conflictedFiles = new MyArrayList<>();

        String[] lines = splitLines(content);
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = unescape(line.substring(eq + 1));
            switch (key) {
                case "sourceBranch" -> sourceBranch = val;
                case "targetBranch" -> targetBranch = val;
                case "baseCommitId" -> baseCommitId = val;
                case "sourceHeadCommitId" -> sourceHeadCommitId = val;
                case "conflict" -> conflictedFiles.add(val);
            }
        }
        return new MergeState(sourceBranch, targetBranch, baseCommitId, sourceHeadCommitId, conflictedFiles);
    }

    @Override
    public void saveConfig(String workingDir, Config config) {
        StringBuilder sb = new StringBuilder();
        if (config.getUserName() != null) {
            sb.append("user.name=").append(escape(config.getUserName())).append("\n");
        }
        if (config.getUserEmail() != null) {
            sb.append("user.email=").append(escape(config.getUserEmail())).append("\n");
        }
        if (config.getRemotePath() != null) {
            sb.append("remote.path=").append(escape(config.getRemotePath())).append("\n");
        }
        writeFileText(mygitRoot(workingDir).resolve(CONFIG_FILE), sb.toString());
    }

    @Override
    public void saveHead(String workingDir, String headRef, boolean detached) {
        String content = detached ? headRef : ("ref: " + headRef);
        writeFileText(mygitRoot(workingDir).resolve(HEAD_FILE), content + "\n");
    }

    @Override
    public void saveMergeState(String workingDir, MergeState mergeState) {
        StringBuilder sb = new StringBuilder();
        sb.append("sourceBranch=").append(escape(mergeState.getSourceBranch())).append("\n");
        sb.append("targetBranch=").append(escape(mergeState.getTargetBranch())).append("\n");
        sb.append("baseCommitId=").append(escape(mergeState.getBaseCommitId())).append("\n");
        sb.append("sourceHeadCommitId=").append(escape(mergeState.getSourceHeadCommitId())).append("\n");
        MyArrayList<String> conflicts = mergeState.getConflictedFiles();
        for (int i = 0; i < conflicts.size(); i++) {
            sb.append("conflict=").append(escape(conflicts.get(i))).append("\n");
        }
        writeFileText(mygitRoot(workingDir).resolve(MERGE_STATE_FILE), sb.toString());
    }

    @Override
    public void deleteMergeState(String workingDir) {
        try {
            Files.deleteIfExists(mygitRoot(workingDir).resolve(MERGE_STATE_FILE));
        } catch (IOException e) {
            throw new StorageException("Failed to delete MERGE_STATE", e);
        }
    }

    @Override
    public void saveBranch(String workingDir, Branch branch) {
        Path branchPath = mygitRoot(workingDir).resolve(REFS_HEADS_DIR).resolve(branch.getName());
        StringBuilder sb = new StringBuilder();
        sb.append("name=").append(escape(branch.getName())).append("\n");
        sb.append("head=").append(escape(branch.getHeadCommitId() == null ? "" : branch.getHeadCommitId())).append("\n");
        sb.append("parent=").append(escape(branch.getParentBranchName() == null ? "" : branch.getParentBranchName())).append("\n");
        sb.append("fork=").append(escape(branch.getForkCommitId() == null ? "" : branch.getForkCommitId())).append("\n");
        writeFileText(branchPath, sb.toString());
    }

    @Override
    public Branch loadBranch(String workingDir, String branchName) {
        Path branchPath = mygitRoot(workingDir).resolve(REFS_HEADS_DIR).resolve(branchName);
        if (!Files.exists(branchPath)) {
            return null;
        }
        return parseBranchFile(branchPath, branchName);
    }

    @Override
    public MyArrayList<Branch> loadAllBranches(String workingDir) {
        MyArrayList<Branch> list = new MyArrayList<>();
        File headsDir = mygitRoot(workingDir).resolve(REFS_HEADS_DIR).toFile();
        File[] files = headsDir.listFiles();
        if (files == null) return list;

        for (File f : files) {
            if (f.isFile()) {
                list.add(parseBranchFile(f.toPath(), f.getName()));
            }
        }
        return list;
    }

    private Branch parseBranchFile(Path branchPath, String fallbackName) {
        String content = readFileText(branchPath);
        String name = fallbackName;
        String head = "";
        String parent = "";
        String fork = "";

        String[] lines = splitLines(content);
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = unescape(line.substring(eq + 1));
            switch (key) {
                case "name" -> name = val;
                case "head" -> head = val;
                case "parent" -> parent = val;
                case "fork" -> fork = val;
            }
        }
        return new Branch(name, head, parent, fork);
    }

    @Override
    public void saveCommitMetadata(String workingDir, Commit commit) {
        Path commitDir = mygitRoot(workingDir).resolve(COMMITS_DIR).resolve(commit.getHash());
        try {
            Files.createDirectories(commitDir.resolve("files"));
        } catch (IOException e) {
            throw new StorageException("Failed to create commit directory", e);
        }

        StringBuilder meta = new StringBuilder();
        meta.append("hash=").append(escape(commit.getHash())).append("\n");
        meta.append("parent=").append(escape(commit.getParentHash() == null ? "" : commit.getParentHash())).append("\n");
        meta.append("author=").append(escape(commit.getAuthor())).append("\n");
        meta.append("timestamp=").append(commit.getTimestamp()).append("\n");
        meta.append("message=").append(escape(commit.getMessage())).append("\n");
        writeFileText(commitDir.resolve("meta.txt"), meta.toString());

        StringBuilder filesList = new StringBuilder();
        MyArrayList<TrackedFile> tracked = commit.getFiles().inOrderValues();
        for (int i = 0; i < tracked.size(); i++) {
            TrackedFile tf = tracked.get(i);
            filesList.append(escape(tf.getPath())).append("\t")
                    .append(escape(tf.getHash())).append("\t")
                    .append(escape(tf.getSourceCommitId())).append("\t")
                    .append(tf.isPhysicalCopy()).append("\n");
        }
        writeFileText(commitDir.resolve("files.txt"), filesList.toString());
    }

    @Override
    public void writeCommitFile(String workingDir, String commitId, String relativePath, byte[] content) {
        Path target = mygitRoot(workingDir)
                .resolve(COMMITS_DIR)
                .resolve(commitId)
                .resolve("files")
                .resolve(relativePath);
        writeFileBytes(target, content);
    }

    @Override
    public byte[] readCommitFileBytes(String workingDir, String sourceCommitId, String relativePath) {
        Path source = mygitRoot(workingDir)
                .resolve(COMMITS_DIR)
                .resolve(sourceCommitId)
                .resolve("files")
                .resolve(relativePath);
        return readFileBytes(source);
    }

    @Override
    public String readCommitFileString(String workingDir, String sourceCommitId, String relativePath) {
        return new String(readCommitFileBytes(workingDir, sourceCommitId, relativePath), StandardCharsets.UTF_8);
    }

    @Override
    public void saveStagingIndex(String workingDir, StagingArea stagingArea) {
        StringBuilder sb = new StringBuilder();
        MyArrayList<StagingArea.StagingEntry> entries = stagingArea.getAllEntries();
        for (int i = 0; i < entries.size(); i++) {
            StagingArea.StagingEntry entry = entries.get(i);
            sb.append(escape(entry.getPath())).append("\t")
                    .append(entry.getChangeType().name()).append("\t")
                    .append(escape(entry.getHash() == null ? "" : entry.getHash())).append("\n");
        }
        Path indexPath = mygitRoot(workingDir).resolve(STAGING_DIR).resolve(STAGING_INDEX_FILE);
        writeFileText(indexPath, sb.toString());
    }

    @Override
    public void saveStagedFile(String workingDir, String relativePath, byte[] content) {
        Path target = mygitRoot(workingDir)
                .resolve(STAGING_DIR)
                .resolve(STAGING_FILES_DIR)
                .resolve(relativePath);
        writeFileBytes(target, content);
    }

    @Override
    public void deleteStagedFile(String workingDir, String relativePath) {
        Path stagingFilesRoot = mygitRoot(workingDir).resolve(STAGING_DIR).resolve(STAGING_FILES_DIR);
        Path target = stagingFilesRoot.resolve(relativePath);
        try {
            Files.deleteIfExists(target);
            deleteEmptyParentsUpTo(target.getParent(), stagingFilesRoot);
        } catch (IOException e) {
            throw new StorageException("Failed to delete staged file: " + relativePath, e);
        }
    }

    @Override
    public byte[] readStagedFileBytes(String workingDir, String relativePath) {
        Path target = mygitRoot(workingDir)
                .resolve(STAGING_DIR)
                .resolve(STAGING_FILES_DIR)
                .resolve(relativePath);
        return readFileBytes(target);
    }

    @Override
    public String readStagedFileString(String workingDir, String relativePath) {
        return new String(readStagedFileBytes(workingDir, relativePath), StandardCharsets.UTF_8);
    }

    @Override
    public void clearStagingFiles(String workingDir) {
        Path stagingFilesRoot = mygitRoot(workingDir).resolve(STAGING_DIR).resolve(STAGING_FILES_DIR);
        deleteDirectoryRecursively(stagingFilesRoot.toFile());
        try {
            Files.createDirectories(stagingFilesRoot);
        } catch (IOException e) {
            throw new StorageException("Failed to reset staging directory", e);
        }
    }

    @Override
    public String normalizeAndValidateRelativePath(String workingDir, String userPath) {
        if (userPath == null || userPath.trim().isEmpty()) {
            throw new RepositoryException("Path cannot be empty.");
        }
        String cleaned = userPath.trim().replace('\\', '/');
        Path root = Paths.get(workingDir).toAbsolutePath().normalize();
        Path resolved = root.resolve(cleaned).normalize();

        if (!resolved.startsWith(root)) {
            throw new RepositoryException("Path is outside the working area: " + userPath);
        }

        if (resolved.equals(root)) {
            return "";
        }

        String rel = root.relativize(resolved).toString().replace('\\', '/');
        if (rel.equals(MYGIT_DIR) || rel.startsWith(MYGIT_DIR + "/")) {
            throw new RepositoryException("Access to .mygit directory is forbidden.");
        }
        return rel;
    }

    @Override
    public boolean workingPathExists(String workingDir, String relativePath) {
        Path target = resolveWorkingPath(workingDir, relativePath);
        return Files.exists(target);
    }

    @Override
    public boolean isWorkingDirectory(String workingDir, String relativePath) {
        Path target = resolveWorkingPath(workingDir, relativePath);
        return Files.isDirectory(target);
    }

    @Override
    public MyArrayList<String> listAllWorkingFiles(String workingDir) {
        return listWorkingFilesUnder(workingDir, "");
    }

    @Override
    public MyArrayList<String> listWorkingFilesUnder(String workingDir, String relativePath) {
        Path root = Paths.get(workingDir).toAbsolutePath().normalize();
        Path start = relativePath.isEmpty() ? root : root.resolve(relativePath).normalize();
        AVLTree<String, Boolean> sortedPaths = new AVLTree<>();

        if (Files.isRegularFile(start)) {
            String rel = root.relativize(start).toString().replace('\\', '/');
            if (!rel.equals(MYGIT_DIR) && !rel.startsWith(MYGIT_DIR + "/")) {
                sortedPaths.insert(rel, Boolean.TRUE);
            }
        } else if (Files.isDirectory(start)) {
            collectFilesRecursively(root, start.toFile(), sortedPaths);
        }

        return sortedPaths.inOrderKeys();
    }

    private void collectFilesRecursively(Path root, File dir, AVLTree<String, Boolean> sortedPaths) {
        File[] children = dir.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (child.getName().equals(MYGIT_DIR)) {
                continue;
            }
            if (child.isDirectory()) {
                collectFilesRecursively(root, child, sortedPaths);
            } else if (child.isFile()) {
                String rel = root.relativize(child.toPath().toAbsolutePath().normalize())
                        .toString().replace('\\', '/');
                sortedPaths.insert(rel, Boolean.TRUE);
            }
        }
    }

    @Override
    public byte[] readWorkingFileBytes(String workingDir, String relativePath) {
        return readFileBytes(resolveWorkingPath(workingDir, relativePath));
    }

    @Override
    public String readWorkingFileString(String workingDir, String relativePath) {
        return new String(readWorkingFileBytes(workingDir, relativePath), StandardCharsets.UTF_8);
    }

    @Override
    public void writeWorkingFile(String workingDir, String relativePath, byte[] content) {
        writeFileBytes(resolveWorkingPath(workingDir, relativePath), content);
    }

    @Override
    public void writeWorkingFileString(String workingDir, String relativePath, String content) {
        writeWorkingFile(workingDir, relativePath, content.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void deleteWorkingFile(String workingDir, String relativePath) {
        Path root = Paths.get(workingDir).toAbsolutePath().normalize();
        Path target = resolveWorkingPath(workingDir, relativePath);
        try {
            Files.deleteIfExists(target);
            deleteEmptyParentsUpTo(target.getParent(), root);
        } catch (IOException e) {
            throw new StorageException("Failed to delete file: " + relativePath, e);
        }
    }

    @Override
    public void cleanEmptyDirectories(String workingDir) {
        File root = Paths.get(workingDir).toAbsolutePath().normalize().toFile();
        cleanEmptyDirsRec(root, true);
    }

    private boolean cleanEmptyDirsRec(File dir, boolean isRoot) {
        File[] children = dir.listFiles();
        if (children == null) return false;

        boolean empty = true;
        for (File child : children) {
            if (child.getName().equals(MYGIT_DIR)) {
                empty = false;
                continue;
            }
            if (child.isDirectory()) {
                boolean childEmpty = cleanEmptyDirsRec(child, false);
                if (!childEmpty) {
                    empty = false;
                }
            } else {
                empty = false;
            }
        }

        if (!isRoot && empty) {
            dir.delete();
        }
        return empty;
    }

    @Override
    public String resolveExternalPath(String baseDir, String targetPath) {
        Path base = Paths.get(baseDir).toAbsolutePath().normalize();
        return base.resolve(targetPath).toAbsolutePath().normalize().toString();
    }

    private Path resolveWorkingPath(String workingDir, String relativePath) {
        Path root = Paths.get(workingDir).toAbsolutePath().normalize();
        if (relativePath == null || relativePath.isEmpty()) {
            return root;
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new RepositoryException("Path escapes working directory: " + relativePath);
        }
        return resolved;
    }

    @Override
    public boolean isRemoteInitialized(String remotePath) {
        Path root = mygitRoot(remotePath);
        return Files.isDirectory(root)
                && Files.isDirectory(root.resolve(COMMITS_DIR))
                && Files.isDirectory(root.resolve(REFS_HEADS_DIR));
    }

    @Override
    public void initRemoteRepository(String remotePath) {
        Path root = mygitRoot(remotePath);
        try {
            Files.createDirectories(root.resolve(REFS_HEADS_DIR));
            Files.createDirectories(root.resolve(COMMITS_DIR));
            Files.createDirectories(root.resolve(PULL_REQUESTS_DIR));
            saveHead(remotePath, "main", false);
        } catch (IOException e) {
            throw new StorageException("Failed to initialize remote repository at " + remotePath, e);
        }
    }

    @Override
    public Repository loadRemoteRepository(String remotePath) {
        Repository remoteRepo = new Repository(remotePath);
        if (!isRemoteInitialized(remotePath)) {
            return remoteRepo;
        }
        remoteRepo.setInitialized(true);
        loadAllCommitsIntoBst(remotePath, remoteRepo.getCommitTree());
        rebuildBranchesAndRefs(remotePath, remoteRepo);
        return remoteRepo;
    }

    @Override
    public void copyCommitDirectory(String sourceRoot, String targetRoot, String commitId) {
        Path sourceDir = mygitRoot(sourceRoot).resolve(COMMITS_DIR).resolve(commitId);
        Path targetDir = mygitRoot(targetRoot).resolve(COMMITS_DIR).resolve(commitId);
        if (!Files.isDirectory(sourceDir)) {
            throw new StorageException("Commit directory not found: " + commitId);
        }
        copyDirectoryRecursively(sourceDir.toFile(), targetDir.toFile());
    }

    @Override
    public void saveRemoteBranch(String remotePath, Branch branch) {
        saveBranch(remotePath, branch);
    }

    @Override
    public Branch loadRemoteBranch(String remotePath, String branchName) {
        return loadBranch(remotePath, branchName);
    }

    @Override
    public void cloneRepositoryFiles(String remotePath, String localTargetPath) {
        Path remoteMygit = mygitRoot(remotePath);
        if (!Files.isDirectory(remoteMygit)) {
            throw new RepositoryException("Source repository does not exist at: " + remotePath);
        }

        File targetDir = Paths.get(localTargetPath).toAbsolutePath().normalize().toFile();
        if (targetDir.exists()) {
            if (!targetDir.isDirectory()) {
                throw new RepositoryException("Destination path exists and is not a directory: " + localTargetPath);
            }
            File[] existing = targetDir.listFiles();
            if (existing != null && existing.length > 0) {
                throw new RepositoryException("Destination directory is not empty: " + localTargetPath);
            }
        } else if (!targetDir.mkdirs()) {
            throw new StorageException("Failed to create destination directory: " + localTargetPath);
        }

        initRepository(localTargetPath);

        File remoteCommits = remoteMygit.resolve(COMMITS_DIR).toFile();
        if (remoteCommits.isDirectory()) {
            copyDirectoryRecursively(remoteCommits, mygitRoot(localTargetPath).resolve(COMMITS_DIR).toFile());
        }

        File remoteHeads = remoteMygit.resolve(REFS_HEADS_DIR).toFile();
        if (remoteHeads.isDirectory()) {
            copyDirectoryRecursively(remoteHeads, mygitRoot(localTargetPath).resolve(REFS_HEADS_DIR).toFile());
        }

        Config clonedConfig = new Config();
        clonedConfig.setRemotePath(Paths.get(remotePath).toAbsolutePath().normalize().toString());
        saveConfig(localTargetPath, clonedConfig);
        saveHead(localTargetPath, "main", false);
    }

    @Override
    public MyArrayList<PullRequest> loadPullRequests(String remotePath) {
        AVLTree<Integer, PullRequest> sorted = new AVLTree<>();
        File prDir = mygitRoot(remotePath).resolve(PULL_REQUESTS_DIR).toFile();
        File[] files = prDir.listFiles();
        if (files == null) {
            return new MyArrayList<>();
        }
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".txt")) continue;
            PullRequest pr = parsePullRequestFile(f.toPath());
            if (pr != null) {
                sorted.insert(pr.getId(), pr);
            }
        }
        return sorted.inOrderValues();
    }

    @Override
    public void savePullRequest(String remotePath, PullRequest pr) {
        Path prDir = mygitRoot(remotePath).resolve(PULL_REQUESTS_DIR);
        try {
            Files.createDirectories(prDir);
        } catch (IOException e) {
            throw new StorageException("Failed to create pull-requests directory", e);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("id=").append(pr.getId()).append("\n");
        sb.append("sourceBranch=").append(escape(pr.getSourceBranch())).append("\n");
        sb.append("targetBranch=").append(escape(pr.getTargetBranch())).append("\n");
        sb.append("title=").append(escape(pr.getTitle())).append("\n");
        sb.append("status=").append(pr.getStatus().name()).append("\n");
        sb.append("timestamp=").append(pr.getTimestamp()).append("\n");
        writeFileText(prDir.resolve(pr.getId() + ".txt"), sb.toString());
    }

    @Override
    public int getNextPullRequestId(String remotePath) {
        MyArrayList<PullRequest> existing = loadPullRequests(remotePath);
        int maxId = 0;
        for (int i = 0; i < existing.size(); i++) {
            if (existing.get(i).getId() > maxId) {
                maxId = existing.get(i).getId();
            }
        }
        return maxId + 1;
    }

    private PullRequest parsePullRequestFile(Path filePath) {
        String content = readFileText(filePath);
        int id = 0;
        String source = "";
        String target = "";
        String title = "";
        PullRequest.Status status = PullRequest.Status.OPEN;
        long timestamp = 0L;

        String[] lines = splitLines(content);
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = unescape(line.substring(eq + 1));
            switch (key) {
                case "id" -> id = Integer.parseInt(val.trim());
                case "sourceBranch" -> source = val;
                case "targetBranch" -> target = val;
                case "title" -> title = val;
                case "status" -> status = PullRequest.Status.valueOf(val.trim());
                case "timestamp" -> timestamp = Long.parseLong(val.trim());
            }
        }
        if (id == 0) return null;
        return new PullRequest(id, source, target, title, status, timestamp);
    }

    private void copyDirectoryRecursively(File source, File target) {
        if (source.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                throw new StorageException("Failed to create directory: " + target);
            }
            File[] children = source.listFiles();
            if (children != null) {
                for (File child : children) {
                    copyDirectoryRecursively(child, new File(target, child.getName()));
                }
            }
        } else {
            try {
                Path parent = target.toPath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new StorageException("Failed to copy file: " + source, e);
            }
        }
    }

    private void deleteDirectoryRecursively(File file) {
        if (!file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteDirectoryRecursively(child);
                }
            }
        }
        file.delete();
    }

    private void deleteEmptyParentsUpTo(Path current, Path stopDir) throws IOException {
        Path normalizedStop = stopDir.toAbsolutePath().normalize();
        Path cursor = current == null ? null : current.toAbsolutePath().normalize();
        while (cursor != null && !cursor.equals(normalizedStop) && cursor.startsWith(normalizedStop)) {
            File dir = cursor.toFile();
            if (dir.isDirectory()) {
                File[] children = dir.listFiles();
                if (children != null && children.length == 0) {
                    Files.deleteIfExists(cursor);
                    cursor = cursor.getParent();
                } else {
                    break;
                }
            } else {
                break;
            }
        }
    }

    private byte[] readFileBytes(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new StorageException("Failed to read file: " + path, e);
        }
    }

    private String readFileText(Path path) {
        return new String(readFileBytes(path), StandardCharsets.UTF_8);
    }

    private void writeFileBytes(Path path, byte[] bytes) {
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(path, bytes);
        } catch (IOException e) {
            throw new StorageException("Failed to write file: " + path, e);
        }
    }

    private void writeFileText(Path path, String text) {
        writeFileBytes(path, text.getBytes(StandardCharsets.UTF_8));
    }

    private String[] splitLines(String content) {
        if (content == null || content.isEmpty()) {
            return new String[0];
        }
        return content.split("\\r?\\n");
    }

    private String escape(String value) {
        if (value == null) return "";
        return value
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private String unescape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case '\\' -> sb.append('\\');
                    default -> {
                        sb.append('\\');
                        sb.append(next);
                    }
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}