package mygit.service;

import mygit.algorithms.Hasher;
import mygit.core.Commit;
import mygit.core.Repository;
import mygit.core.StagingArea;
import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

public class WorkspaceService {
    private final Repository repository;
    private final RepositoryStorage storage;
    private final Hasher hasher;
    private final RepositoryService repositoryService;

    public WorkspaceService(Repository repository, RepositoryStorage storage,
                            Hasher hasher, RepositoryService repositoryService) {
        this.repository = repository;
        this.storage = storage;
        this.hasher = hasher;
        this.repositoryService = repositoryService;
    }

    public String add(String pathArg) {
        repositoryService.requireInitialized();
        String workingDir = repository.getWorkingDir();
        String relTarget = ".".equals(pathArg) ? "" : storage.normalizeAndValidateRelativePath(workingDir, pathArg);

        Commit headCommit = repository.getHeadCommit();
        AVLTree<String, TrackedFile> headFiles = headCommit != null ? headCommit.getFiles() : new AVLTree<>();
        StagingArea staging = repository.getStagingArea();

        boolean existsInWorking = relTarget.isEmpty() || storage.workingPathExists(workingDir, relTarget);
        boolean matchedAnyTracked = false;

        if (existsInWorking) {
            MyArrayList<String> workingFiles = storage.listWorkingFilesUnder(workingDir, relTarget);
            for (int i = 0; i < workingFiles.size(); i++) {
                String path = workingFiles.get(i);
                byte[] content = storage.readWorkingFileBytes(workingDir, path);
                String hash = hasher.hashBlob(content);
                TrackedFile headFile = headFiles.get(path);

                if (headFile != null && headFile.getHash().equals(hash)) {
                    if (staging.contains(path)) {
                        staging.remove(path);
                        storage.deleteStagedFile(workingDir, path);
                    }
                } else {
                    StagingArea.ChangeType type = (headFile == null)
                            ? StagingArea.ChangeType.ADDED
                            : StagingArea.ChangeType.MODIFIED;
                    storage.saveStagedFile(workingDir, path, content);
                    staging.addOrUpdate(new StagingArea.StagingEntry(path, type, hash));
                }
            }
        }

        // Check tracked files in HEAD that were deleted from working area under relTarget
        MyArrayList<TrackedFile> allHeadFiles = headFiles.inOrderValues();
        for (int i = 0; i < allHeadFiles.size(); i++) {
            String path = allHeadFiles.get(i).getPath();
            if (matchesPathScope(path, relTarget)) {
                matchedAnyTracked = true;
                if (!storage.workingPathExists(workingDir, path)) {
                    storage.deleteStagedFile(workingDir, path);
                    staging.addOrUpdate(new StagingArea.StagingEntry(path, StagingArea.ChangeType.DELETED, ""));
                }
            }
        }

        // Check staged ADDED files that were deleted from working area under relTarget
        MyArrayList<StagingArea.StagingEntry> stagedEntries = staging.getAllEntries();
        for (int i = 0; i < stagedEntries.size(); i++) {
            StagingArea.StagingEntry entry = stagedEntries.get(i);
            if (matchesPathScope(entry.getPath(), relTarget)) {
                matchedAnyTracked = true;
                if (entry.getChangeType() == StagingArea.ChangeType.ADDED
                        && !storage.workingPathExists(workingDir, entry.getPath())) {
                    staging.remove(entry.getPath());
                    storage.deleteStagedFile(workingDir, entry.getPath());
                }
            }
        }

        if (!existsInWorking && !matchedAnyTracked) {
            throw new RepositoryException("Path not found: " + pathArg);
        }

        storage.saveStagingIndex(workingDir, staging);
        return "Staged changes for '" + pathArg + "'.";
    }

    public String rm(String filePath) {
        repositoryService.requireInitialized();
        String workingDir = repository.getWorkingDir();
        String relPath = storage.normalizeAndValidateRelativePath(workingDir, filePath);
        if (relPath.isEmpty() || storage.isWorkingDirectory(workingDir, relPath)) {
            throw new RepositoryException("git rm requires a file path, not a directory.");
        }

        Commit headCommit = repository.getHeadCommit();
        boolean inHead = headCommit != null && headCommit.getFiles().contains(relPath);
        StagingArea staging = repository.getStagingArea();
        boolean inStaging = staging.contains(relPath);

        if (!inHead && !inStaging) {
            throw new RepositoryException("File is not tracked or staged: " + relPath);
        }

        if (storage.workingPathExists(workingDir, relPath)) {
            storage.deleteWorkingFile(workingDir, relPath);
        }

        storage.deleteStagedFile(workingDir, relPath);
        if (inHead) {
            staging.addOrUpdate(new StagingArea.StagingEntry(relPath, StagingArea.ChangeType.DELETED, ""));
        } else {
            staging.remove(relPath);
        }

        storage.saveStagingIndex(workingDir, staging);
        return "Removed '" + relPath + "'";
    }

    public String lsFiles() {
        repositoryService.requireInitialized();
        AVLTree<String, Boolean> tracked = new AVLTree<>();

        Commit headCommit = repository.getHeadCommit();
        if (headCommit != null) {
            MyArrayList<String> headPaths = headCommit.getFiles().inOrderKeys();
            for (int i = 0; i < headPaths.size(); i++) {
                tracked.insert(headPaths.get(i), Boolean.TRUE);
            }
        }

        MyArrayList<StagingArea.StagingEntry> staged = repository.getStagingArea().getAllEntries();
        for (int i = 0; i < staged.size(); i++) {
            StagingArea.StagingEntry entry = staged.get(i);
            if (entry.getChangeType() == StagingArea.ChangeType.DELETED) {
                tracked.remove(entry.getPath());
            } else {
                tracked.insert(entry.getPath(), Boolean.TRUE);
            }
        }

        MyArrayList<String> result = tracked.inOrderKeys();
        if (result.isEmpty()) {
            return "No tracked files.";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < result.size(); i++) {
            sb.append(result.get(i));
            if (i < result.size() - 1) sb.append("\n");
        }
        return sb.toString();
    }

    public String status() {
        repositoryService.requireInitialized();
        StatusReport report = computeStatus();
        StringBuilder sb = new StringBuilder();

        if (repository.isDetachedHead()) {
            sb.append("HEAD detached at ").append(shortHash(repository.getHeadRef())).append("\n");
        } else {
            sb.append("On branch ").append(repository.getHeadRef()).append("\n");
        }

        if (repository.isMerging()) {
            sb.append("Merge in progress (merging '")
                    .append(repository.getMergeState().getSourceBranch())
                    .append("' into '")
                    .append(repository.getMergeState().getTargetBranch())
                    .append("')\n");
            MyArrayList<String> conflicts = repository.getMergeState().getConflictedFiles();
            if (!conflicts.isEmpty()) {
                sb.append("Unresolved conflicts:\n");
                for (int i = 0; i < conflicts.size(); i++) {
                    sb.append("  both modified: ").append(conflicts.get(i)).append("\n");
                }
            }
        }

        if (!report.staged.isEmpty()) {
            sb.append("Staged:\n");
            for (int i = 0; i < report.staged.size(); i++) {
                StagingArea.StagingEntry entry = report.staged.get(i);
                String label = switch (entry.getChangeType()) {
                    case ADDED -> "new";
                    case MODIFIED -> "modified";
                    case DELETED -> "deleted";
                };
                sb.append("  ").append(label).append(": ").append(entry.getPath()).append("\n");
            }
        }

        if (!report.modified.isEmpty()) {
            sb.append("Modified (not staged):\n");
            for (int i = 0; i < report.modified.size(); i++) {
                sb.append("  ").append(report.modified.get(i)).append("\n");
            }
        }

        if (!report.deleted.isEmpty()) {
            sb.append("Deleted (not staged):\n");
            for (int i = 0; i < report.deleted.size(); i++) {
                sb.append("  ").append(report.deleted.get(i)).append("\n");
            }
        }

        if (!report.untracked.isEmpty()) {
            sb.append("Untracked:\n");
            for (int i = 0; i < report.untracked.size(); i++) {
                sb.append("  ").append(report.untracked.get(i)).append("\n");
            }
        }

        if (report.isClean() && !repository.isMerging()) {
            sb.append("Nothing to commit, working tree clean\n");
        }

        return sb.toString().trim();
    }

    public String restore(String filePath, boolean stagedOnly) {
        repositoryService.requireInitialized();
        String workingDir = repository.getWorkingDir();
        String relPath = storage.normalizeAndValidateRelativePath(workingDir, filePath);

        StagingArea staging = repository.getStagingArea();
        if (stagedOnly) {
            if (!staging.contains(relPath)) {
                throw new RepositoryException("File is not in staging area: " + relPath);
            }
            staging.remove(relPath);
            storage.deleteStagedFile(workingDir, relPath);
            storage.saveStagingIndex(workingDir, staging);
            return "Unstaged '" + relPath + "'";
        }

        StagingArea.StagingEntry stagedEntry = staging.get(relPath);
        if (stagedEntry != null && stagedEntry.getChangeType() != StagingArea.ChangeType.DELETED) {
            byte[] content = storage.readStagedFileBytes(workingDir, relPath);
            storage.writeWorkingFile(workingDir, relPath, content);
            return "Restored '" + relPath + "' from staging area.";
        }

        Commit headCommit = repository.getHeadCommit();
        if (headCommit != null) {
            TrackedFile headFile = headCommit.getFiles().get(relPath);
            if (headFile != null) {
                byte[] content = storage.readCommitFileBytes(workingDir, headFile.getSourceCommitId(), relPath);
                storage.writeWorkingFile(workingDir, relPath, content);
                return "Restored '" + relPath + "' from HEAD commit.";
            }
        }

        throw new RepositoryException("Cannot restore '" + relPath + "': not found in staging or HEAD commit.");
    }

    public boolean isWorkspaceClean() {
        return computeStatus().isClean();
    }

    public void loadCommitToWorkingArea(Commit currentCommit, Commit targetCommit) {
        String workingDir = repository.getWorkingDir();
        if (currentCommit != null) {
            MyArrayList<String> currentPaths = currentCommit.getFiles().inOrderKeys();
            for (int i = 0; i < currentPaths.size(); i++) {
                storage.deleteWorkingFile(workingDir, currentPaths.get(i));
            }
        }

        if (targetCommit != null) {
            MyArrayList<TrackedFile> targetFiles = targetCommit.getFiles().inOrderValues();
            for (int i = 0; i < targetFiles.size(); i++) {
                TrackedFile tf = targetFiles.get(i);
                byte[] content = storage.readCommitFileBytes(workingDir, tf.getSourceCommitId(), tf.getPath());
                storage.writeWorkingFile(workingDir, tf.getPath(), content);
            }
        }
        storage.cleanEmptyDirectories(workingDir);
    }

    private StatusReport computeStatus() {
        String workingDir = repository.getWorkingDir();
        StatusReport report = new StatusReport();
        Commit headCommit = repository.getHeadCommit();
        AVLTree<String, TrackedFile> headFiles = headCommit != null ? headCommit.getFiles() : new AVLTree<>();
        StagingArea staging = repository.getStagingArea();

        MyArrayList<StagingArea.StagingEntry> stagedEntries = staging.getAllEntries();
        for (int i = 0; i < stagedEntries.size(); i++) {
            report.staged.add(stagedEntries.get(i));
        }

        // Build reference map (staged non-deleted overrides HEAD; staged DELETED is excluded)
        AVLTree<String, String> refHashes = new AVLTree<>();
        MyArrayList<TrackedFile> headList = headFiles.inOrderValues();
        for (int i = 0; i < headList.size(); i++) {
            TrackedFile tf = headList.get(i);
            refHashes.insert(tf.getPath(), tf.getHash());
        }
        for (int i = 0; i < stagedEntries.size(); i++) {
            StagingArea.StagingEntry entry = stagedEntries.get(i);
            if (entry.getChangeType() == StagingArea.ChangeType.DELETED) {
                refHashes.remove(entry.getPath());
            } else {
                refHashes.insert(entry.getPath(), entry.getHash());
            }
        }

        MyArrayList<String> workingFiles = storage.listAllWorkingFiles(workingDir);
        AVLTree<String, Boolean> workingSet = new AVLTree<>();
        for (int i = 0; i < workingFiles.size(); i++) {
            String path = workingFiles.get(i);
            workingSet.insert(path, Boolean.TRUE);

            String refHash = refHashes.get(path);
            if (refHash == null) {
                report.untracked.add(path);
            } else {
                String currentHash = hasher.hashBlob(storage.readWorkingFileBytes(workingDir, path));
                if (!currentHash.equals(refHash)) {
                    report.modified.add(path);
                }
            }
        }

        MyArrayList<String> refPaths = refHashes.inOrderKeys();
        for (int i = 0; i < refPaths.size(); i++) {
            String path = refPaths.get(i);
            if (!workingSet.contains(path)) {
                report.deleted.add(path);
            }
        }

        return report;
    }

    private boolean matchesPathScope(String filePath, String scope) {
        if (scope == null || scope.isEmpty()) {
            return true;
        }
        return filePath.equals(scope) || filePath.startsWith(scope + "/");
    }

    private String shortHash(String hash) {
        if (hash == null) return "";
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }

    private static class StatusReport {
        MyArrayList<StagingArea.StagingEntry> staged = new MyArrayList<>();
        MyArrayList<String> modified = new MyArrayList<>();
        MyArrayList<String> deleted = new MyArrayList<>();
        MyArrayList<String> untracked = new MyArrayList<>();

        boolean isClean() {
            return staged.isEmpty() && modified.isEmpty() && deleted.isEmpty() && untracked.isEmpty();
        }
    }
}