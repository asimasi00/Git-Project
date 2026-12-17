package mygit.service;

import mygit.algorithms.DiffEngine;
import mygit.algorithms.Hasher;
import mygit.algorithms.LcaFinder;
import mygit.core.Commit;
import mygit.core.Conflict;
import mygit.core.MergeState;
import mygit.core.Repository;
import mygit.core.StagingArea;
import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.ConflictException;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

public class MergeService {
    private final Repository repository;
    private final RepositoryStorage storage;
    private final Hasher hasher;
    private final DiffEngine diffEngine;
    private final LcaFinder lcaFinder;
    private final RepositoryService repositoryService;
    private final WorkspaceService workspaceService;
    private final CommitService commitService;

    public MergeService(Repository repository, RepositoryStorage storage, Hasher hasher,
                        DiffEngine diffEngine, LcaFinder lcaFinder,
                        RepositoryService repositoryService, WorkspaceService workspaceService,
                        CommitService commitService) {
        this.repository = repository;
        this.storage = storage;
        this.hasher = hasher;
        this.diffEngine = diffEngine;
        this.lcaFinder = lcaFinder;
        this.repositoryService = repositoryService;
        this.workspaceService = workspaceService;
        this.commitService = commitService;
    }

    public String merge(String sourceBranch) {
        repositoryService.requireInitialized();
        repositoryService.requireNotDetached();
        repositoryService.requireNotMerging();
        repositoryService.requireAuthorConfigured();
        repositoryService.requireHasCommits();

        if (!workspaceService.isWorkspaceClean()) {
            throw new RepositoryException("Working area and staging must be completely clean before merge.");
        }

        String targetBranch = repository.getHeadRef();
        if (targetBranch.equals(sourceBranch)) {
            throw new RepositoryException("Cannot merge a branch into itself.");
        }
        if (!repository.getRefTable().containsBranch(sourceBranch)) {
            throw new RepositoryException("Branch not found: " + sourceBranch);
        }

        String sourceHeadId = repository.getRefTable().get(sourceBranch);
        if (sourceHeadId == null || sourceHeadId.isEmpty()) {
            throw new RepositoryException("Source branch '" + sourceBranch + "' has no commits.");
        }

        Commit targetHead = repository.getHeadCommit();
        Commit sourceHead = repository.getCommitTree().get(sourceHeadId);
        Commit lca = lcaFinder.findLca(repository.getCommitTree(), targetHead.getHash(), sourceHead.getHash());

        if (lca == null) {
            throw new RepositoryException("No common ancestor found between '" + targetBranch + "' and '" + sourceBranch + "'.");
        }
        if (lca.getHash().equals(sourceHead.getHash())) {
            return "Already up to date.";
        }

        AVLTree<String, TrackedFile> baseFiles = lca.getFiles();
        AVLTree<String, TrackedFile> sourceFiles = sourceHead.getFiles();
        AVLTree<String, TrackedFile> targetFiles = targetHead.getFiles();

        // Step 1: Extract changes in source relative to LCA
        MyArrayList<SourceChange> sourceChanges = new MyArrayList<>();

        MyArrayList<TrackedFile> sourceList = sourceFiles.inOrderValues();
        for (int i = 0; i < sourceList.size(); i++) {
            TrackedFile sf = sourceList.get(i);
            TrackedFile bf = baseFiles.get(sf.getPath());
            if (bf == null) {
                sourceChanges.add(new SourceChange(sf.getPath(), StagingArea.ChangeType.ADDED, null, sf));
            } else if (!bf.getHash().equals(sf.getHash())) {
                sourceChanges.add(new SourceChange(sf.getPath(), StagingArea.ChangeType.MODIFIED, bf.getHash(), sf));
            }
        }

        MyArrayList<TrackedFile> baseList = baseFiles.inOrderValues();
        for (int i = 0; i < baseList.size(); i++) {
            TrackedFile bf = baseList.get(i);
            if (!sourceFiles.contains(bf.getPath())) {
                sourceChanges.add(new SourceChange(bf.getPath(), StagingArea.ChangeType.DELETED, bf.getHash(), null));
            }
        }

        // Step 2: Compare extracted changes against target (HEAD)
        String workingDir = repository.getWorkingDir();
        StagingArea staging = repository.getStagingArea();
        MyArrayList<String> conflictedFiles = new MyArrayList<>();

        for (int i = 0; i < sourceChanges.size(); i++) {
            SourceChange change = sourceChanges.get(i);
            TrackedFile tf = targetFiles.get(change.path);

            if (change.type == StagingArea.ChangeType.ADDED) {
                if (tf == null) {
                    applyAndStageFromCommit(change.sourceFile, StagingArea.ChangeType.ADDED);
                } else if (!tf.getHash().equals(change.sourceFile.getHash())) {
                    writeConflictToWorking(change.path, tf, change.sourceFile);
                    conflictedFiles.add(change.path);
                }
            } else if (change.type == StagingArea.ChangeType.MODIFIED) {
                if (tf != null && tf.getHash().equals(change.baseHash)) {
                    applyAndStageFromCommit(change.sourceFile, StagingArea.ChangeType.MODIFIED);
                } else if (tf != null && tf.getHash().equals(change.sourceFile.getHash())) {
                    // Both branches made the exact same change -> keep target as-is
                } else {
                    writeConflictToWorking(change.path, tf, change.sourceFile);
                    conflictedFiles.add(change.path);
                }
            } else if (change.type == StagingArea.ChangeType.DELETED) {
                if (tf != null && tf.getHash().equals(change.baseHash)) {
                    storage.deleteWorkingFile(workingDir, change.path);
                    storage.deleteStagedFile(workingDir, change.path);
                    staging.addOrUpdate(new StagingArea.StagingEntry(change.path, StagingArea.ChangeType.DELETED, ""));
                } else if (tf == null) {
                    // Deleted in both branches -> no conflict
                } else {
                    writeConflictToWorking(change.path, tf, null);
                    conflictedFiles.add(change.path);
                }
            }
        }

        storage.saveStagingIndex(workingDir, staging);

        if (!conflictedFiles.isEmpty()) {
            MergeState state = new MergeState(sourceBranch, targetBranch, lca.getHash(), sourceHead.getHash(), conflictedFiles);
            repository.setMergeState(state);
            storage.saveMergeState(workingDir, state);

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < conflictedFiles.size(); i++) {
                sb.append("CONFLICT: ").append(conflictedFiles.get(i)).append("\n");
            }
            sb.append("Merge stopped; resolve conflicts with \"git conflict resolve\"");
            return sb.toString();
        }

        String mergeMsg = "Merge branch '" + sourceBranch + "' into '" + targetBranch + "'";
        Commit mergeCommit = commitService.createCommitFromStaging(mergeMsg);
        return "[" + targetBranch + " " + shortHash(mergeCommit.getHash()) + "] " + mergeMsg;
    }

    public String abortMerge() {
        repositoryService.requireInitialized();
        if (!repository.isMerging()) {
            throw new RepositoryException("No merge in progress to abort.");
        }

        String workingDir = repository.getWorkingDir();
        Commit headCommit = repository.getHeadCommit();

        // Remove all current working files and restore HEAD commit cleanly
        MyArrayList<String> currentWorking = storage.listAllWorkingFiles(workingDir);
        for (int i = 0; i < currentWorking.size(); i++) {
            storage.deleteWorkingFile(workingDir, currentWorking.get(i));
        }
        workspaceService.loadCommitToWorkingArea(null, headCommit);

        repository.getStagingArea().clear();
        storage.clearStagingFiles(workingDir);
        storage.saveStagingIndex(workingDir, repository.getStagingArea());

        repository.setMergeState(null);
        storage.deleteMergeState(workingDir);

        return "Merge aborted. Working area restored to HEAD.";
    }

    public String resolveConflict(String filePath, String strategy) {
        repositoryService.requireInitialized();
        if (!repository.isMerging()) {
            throw new RepositoryException("No merge in progress.");
        }

        String workingDir = repository.getWorkingDir();
        String relPath = storage.normalizeAndValidateRelativePath(workingDir, filePath);
        MergeState state = repository.getMergeState();

        if (!state.isConflicted(relPath)) {
            throw new RepositoryException("File is not in conflict: " + relPath);
        }

        Commit targetHead = repository.getHeadCommit();
        Commit sourceHead = repository.getCommitTree().get(state.getSourceHeadCommitId());
        TrackedFile oursFile = targetHead != null ? targetHead.getFiles().get(relPath) : null;
        TrackedFile theirsFile = sourceHead != null ? sourceHead.getFiles().get(relPath) : null;
        StagingArea staging = repository.getStagingArea();

        switch (strategy) {
            case "ours" -> {
                if (oursFile == null) {
                    storage.deleteWorkingFile(workingDir, relPath);
                    storage.deleteStagedFile(workingDir, relPath);
                    staging.remove(relPath);
                } else {
                    byte[] content = storage.readCommitFileBytes(workingDir, oursFile.getSourceCommitId(), relPath);
                    storage.writeWorkingFile(workingDir, relPath, content);
                    storage.deleteStagedFile(workingDir, relPath);
                    staging.remove(relPath);
                }
            }
            case "theirs" -> {
                if (theirsFile == null) {
                    storage.deleteWorkingFile(workingDir, relPath);
                    storage.deleteStagedFile(workingDir, relPath);
                    if (oursFile != null) {
                        staging.addOrUpdate(new StagingArea.StagingEntry(relPath, StagingArea.ChangeType.DELETED, ""));
                    } else {
                        staging.remove(relPath);
                    }
                } else {
                    StagingArea.ChangeType type = (oursFile == null)
                            ? StagingArea.ChangeType.ADDED
                            : StagingArea.ChangeType.MODIFIED;
                    applyAndStageFromCommit(theirsFile, type);
                }
            }
            case "manual" -> {
                if (!storage.workingPathExists(workingDir, relPath)) {
                    storage.deleteStagedFile(workingDir, relPath);
                    if (oursFile != null) {
                        staging.addOrUpdate(new StagingArea.StagingEntry(relPath, StagingArea.ChangeType.DELETED, ""));
                    } else {
                        staging.remove(relPath);
                    }
                } else {
                    String manualContent = storage.readWorkingFileString(workingDir, relPath);
                    if (diffEngine.hasConflictMarkers(manualContent)) {
                        throw new ConflictException("Conflict markers still remain in '" + relPath + "'. Remove them before resolving manually.");
                    }
                    byte[] bytes = storage.readWorkingFileBytes(workingDir, relPath);
                    String newHash = hasher.hashBlob(bytes);
                    if (oursFile != null && oursFile.getHash().equals(newHash)) {
                        staging.remove(relPath);
                        storage.deleteStagedFile(workingDir, relPath);
                    } else {
                        StagingArea.ChangeType type = (oursFile == null)
                                ? StagingArea.ChangeType.ADDED
                                : StagingArea.ChangeType.MODIFIED;
                        storage.saveStagedFile(workingDir, relPath, bytes);
                        staging.addOrUpdate(new StagingArea.StagingEntry(relPath, type, newHash));
                    }
                }
            }
            default -> throw new RepositoryException("Invalid strategy '" + strategy + "'. Use ours, theirs, or manual.");
        }

        storage.saveStagingIndex(workingDir, staging);
        state.removeConflictedFile(relPath);

        if (!state.hasRemainingConflicts()) {
            String mergeMsg = "Merge branch '" + state.getSourceBranch() + "' into '" + state.getTargetBranch() + "'";
            repository.setMergeState(null);
            storage.deleteMergeState(workingDir);
            Commit mergeCommit = commitService.createCommitFromStaging(mergeMsg);
            return "Resolved " + relPath + "\n[" + state.getTargetBranch() + " " + shortHash(mergeCommit.getHash()) + "] " + mergeMsg;
        }

        storage.saveMergeState(workingDir, state);
        return "Resolved " + relPath + " (" + state.getConflictedFiles().size() + " conflict(s) remaining)";
    }

    private void applyAndStageFromCommit(TrackedFile sourceFile, StagingArea.ChangeType type) {
        String workingDir = repository.getWorkingDir();
        byte[] content = storage.readCommitFileBytes(workingDir, sourceFile.getSourceCommitId(), sourceFile.getPath());
        storage.writeWorkingFile(workingDir, sourceFile.getPath(), content);
        storage.saveStagedFile(workingDir, sourceFile.getPath(), content);
        repository.getStagingArea().addOrUpdate(
                new StagingArea.StagingEntry(sourceFile.getPath(), type, sourceFile.getHash()));
    }

    private void writeConflictToWorking(String path, TrackedFile oursFile, TrackedFile theirsFile) {
        String workingDir = repository.getWorkingDir();
        String oursContent = oursFile == null ? "" : storage.readCommitFileString(workingDir, oursFile.getSourceCommitId(), path);
        String theirsContent = theirsFile == null ? "" : storage.readCommitFileString(workingDir, theirsFile.getSourceCommitId(), path);
        Conflict conflict = new Conflict(path, oursContent, theirsContent, oursFile == null, theirsFile == null);
        String mergedText = diffEngine.formatConflict(conflict);
        storage.writeWorkingFileString(workingDir, path, mergedText);
    }

    private String shortHash(String hash) {
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }

    private static class SourceChange {
        final String path;
        final StagingArea.ChangeType type;
        final String baseHash;
        final TrackedFile sourceFile;

        SourceChange(String path, StagingArea.ChangeType type, String baseHash, TrackedFile sourceFile) {
            this.path = path;
            this.type = type;
            this.baseHash = baseHash;
            this.sourceFile = sourceFile;
        }
    }
}