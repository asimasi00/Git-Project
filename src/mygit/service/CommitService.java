package mygit.service;

import mygit.algorithms.Hasher;
import mygit.algorithms.LcaFinder;
import mygit.core.Branch;
import mygit.core.Commit;
import mygit.core.Repository;
import mygit.core.StagingArea;
import mygit.core.TrackedFile;
import mygit.datastructures.AVLTree;
import mygit.datastructures.BranchTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

public class CommitService {
    private final Repository repository;
    private final RepositoryStorage storage;
    private final Hasher hasher;
    private final LcaFinder lcaFinder;
    private final RepositoryService repositoryService;
    private final WorkspaceService workspaceService;

    public CommitService(Repository repository, RepositoryStorage storage, Hasher hasher,
                         LcaFinder lcaFinder, RepositoryService repositoryService,
                         WorkspaceService workspaceService) {
        this.repository = repository;
        this.storage = storage;
        this.hasher = hasher;
        this.lcaFinder = lcaFinder;
        this.repositoryService = repositoryService;
        this.workspaceService = workspaceService;
    }

    public String commit(String message) {
        repositoryService.requireInitialized();
        repositoryService.requireNotDetached();
        repositoryService.requireNotMerging();
        repositoryService.requireAuthorConfigured();

        if (message == null || message.trim().isEmpty()) {
            throw new RepositoryException("Commit message cannot be empty.");
        }

        StagingArea staging = repository.getStagingArea();
        if (staging.isEmpty()) {
            throw new RepositoryException("Nothing to commit (staging area is empty).");
        }

        Commit created = createCommitFromStaging(message.trim());
        return "[" + repository.getHeadRef() + " " + shortHash(created.getHash()) + "] " + created.getMessage();
    }

    public Commit createCommitFromStaging(String message) {
        String workingDir = repository.getWorkingDir();
        Commit parentCommit = repository.getHeadCommit();
        String parentHash = parentCommit != null ? parentCommit.getHash() : "";

        AVLTree<String, TrackedFile> newFiles = new AVLTree<>();
        if (parentCommit != null) {
            MyArrayList<TrackedFile> parentList = parentCommit.getFiles().inOrderValues();
            for (int i = 0; i < parentList.size(); i++) {
                TrackedFile pf = parentList.get(i);
                // Direct pointer to the commit containing the physical copy (no pointer chains)
                newFiles.insert(pf.getPath(), new TrackedFile(pf.getPath(), pf.getHash(), pf.getSourceCommitId(), false));
            }
        }

        StagingArea staging = repository.getStagingArea();
        MyArrayList<StagingArea.StagingEntry> stagedEntries = staging.getAllEntries();
        MyArrayList<StagingArea.StagingEntry> physicalCopies = new MyArrayList<>();

        for (int i = 0; i < stagedEntries.size(); i++) {
            StagingArea.StagingEntry entry = stagedEntries.get(i);
            if (entry.getChangeType() == StagingArea.ChangeType.DELETED) {
                newFiles.remove(entry.getPath());
            } else {
                TrackedFile tf = new TrackedFile(entry.getPath(), entry.getHash(), "", true);
                newFiles.insert(entry.getPath(), tf);
                physicalCopies.add(entry);
            }
        }

        String author = repository.getConfig().getFormattedAuthor();
        long timestamp = System.currentTimeMillis();
        String commitId = hasher.hashCommit(parentHash, author, timestamp, message, newFiles);

        for (int i = 0; i < physicalCopies.size(); i++) {
            StagingArea.StagingEntry entry = physicalCopies.get(i);
            TrackedFile tf = newFiles.get(entry.getPath());
            tf.setSourceCommitId(commitId);
            byte[] content = storage.readStagedFileBytes(workingDir, entry.getPath());
            storage.writeCommitFile(workingDir, commitId, entry.getPath(), content);
        }

        Commit newCommit = new Commit(commitId, parentHash, author, timestamp, message, newFiles);
        persistAndRegisterCommit(newCommit);

        staging.clear();
        storage.clearStagingFiles(workingDir);
        storage.saveStagingIndex(workingDir, staging);

        return newCommit;
    }

    public String revert(String commitId) {
        repositoryService.requireInitialized();
        repositoryService.requireNotDetached();
        repositoryService.requireNotMerging();
        repositoryService.requireAuthorConfigured();
        repositoryService.requireHasCommits();

        if (!workspaceService.isWorkspaceClean()) {
            throw new RepositoryException("Working area and staging must be completely clean before revert.");
        }

        Commit target = repository.getCommitTree().get(commitId);
        if (target == null) {
            throw new RepositoryException("Commit not found: " + commitId);
        }

        Commit headCommit = repository.getHeadCommit();
        if (!lcaFinder.isAncestor(repository.getCommitTree(), commitId, headCommit.getHash())) {
            throw new RepositoryException("Commit " + shortHash(commitId) + " is not in the history of the current branch.");
        }

        Commit targetParent = (target.getParentHash() == null || target.getParentHash().isEmpty())
                ? null
                : repository.getCommitTree().get(target.getParentHash());

        AVLTree<String, TrackedFile> targetFiles = target.getFiles();
        AVLTree<String, TrackedFile> parentFiles = targetParent != null ? targetParent.getFiles() : new AVLTree<>();
        AVLTree<String, TrackedFile> headFiles = headCommit.getFiles();

        MyArrayList<String> addedInTarget = new MyArrayList<>();
        MyArrayList<TrackedFile> modifiedToRestore = new MyArrayList<>();
        MyArrayList<TrackedFile> deletedToRecreate = new MyArrayList<>();

        // Check files in target vs parent
        MyArrayList<TrackedFile> targetList = targetFiles.inOrderValues();
        for (int i = 0; i < targetList.size(); i++) {
            TrackedFile tf = targetList.get(i);
            TrackedFile pf = parentFiles.get(tf.getPath());
            if (pf == null) {
                // Added in target -> must still exist with same hash in HEAD
                TrackedFile hf = headFiles.get(tf.getPath());
                if (hf == null || !hf.getHash().equals(tf.getHash())) {
                    throw new RepositoryException("Cannot revert: file '" + tf.getPath() + "' was modified or deleted in later commits.");
                }
                addedInTarget.add(tf.getPath());
            } else if (!pf.getHash().equals(tf.getHash())) {
                // Modified in target -> must still have same hash in HEAD
                TrackedFile hf = headFiles.get(tf.getPath());
                if (hf == null || !hf.getHash().equals(tf.getHash())) {
                    throw new RepositoryException("Cannot revert: file '" + tf.getPath() + "' was modified or deleted in later commits.");
                }
                modifiedToRestore.add(pf);
            }
        }

        // Check files deleted in target (in parent, not in target)
        MyArrayList<TrackedFile> parentList = parentFiles.inOrderValues();
        for (int i = 0; i < parentList.size(); i++) {
            TrackedFile pf = parentList.get(i);
            if (!targetFiles.contains(pf.getPath())) {
                // Must still be absent in HEAD
                if (headFiles.contains(pf.getPath())) {
                    throw new RepositoryException("Cannot revert: deleted file '" + pf.getPath() + "' was recreated in later commits.");
                }
                deletedToRecreate.add(pf);
            }
        }

        String workingDir = repository.getWorkingDir();
        AVLTree<String, TrackedFile> newFiles = new AVLTree<>();
        MyArrayList<TrackedFile> headList = headFiles.inOrderValues();
        for (int i = 0; i < headList.size(); i++) {
            TrackedFile hf = headList.get(i);
            newFiles.insert(hf.getPath(), new TrackedFile(hf.getPath(), hf.getHash(), hf.getSourceCommitId(), false));
        }

        for (int i = 0; i < addedInTarget.size(); i++) {
            String path = addedInTarget.get(i);
            newFiles.remove(path);
            storage.deleteWorkingFile(workingDir, path);
        }

        for (int i = 0; i < modifiedToRestore.size(); i++) {
            TrackedFile pf = modifiedToRestore.get(i);
            byte[] content = storage.readCommitFileBytes(workingDir, pf.getSourceCommitId(), pf.getPath());
            storage.writeWorkingFile(workingDir, pf.getPath(), content);
            newFiles.insert(pf.getPath(), new TrackedFile(pf.getPath(), pf.getHash(), pf.getSourceCommitId(), false));
        }

        for (int i = 0; i < deletedToRecreate.size(); i++) {
            TrackedFile pf = deletedToRecreate.get(i);
            byte[] content = storage.readCommitFileBytes(workingDir, pf.getSourceCommitId(), pf.getPath());
            storage.writeWorkingFile(workingDir, pf.getPath(), content);
            newFiles.insert(pf.getPath(), new TrackedFile(pf.getPath(), pf.getHash(), pf.getSourceCommitId(), false));
        }

        storage.cleanEmptyDirectories(workingDir);

        String revertMsg = "Revert \"" + target.getMessage() + "\"";
        String author = repository.getConfig().getFormattedAuthor();
        long timestamp = System.currentTimeMillis();
        String newCommitId = hasher.hashCommit(headCommit.getHash(), author, timestamp, revertMsg, newFiles);

        Commit revertCommit = new Commit(newCommitId, headCommit.getHash(), author, timestamp, revertMsg, newFiles);
        persistAndRegisterCommit(revertCommit);

        return "[" + repository.getHeadRef() + " " + shortHash(newCommitId) + "] " + revertMsg;
    }

    public void persistAndRegisterCommit(Commit newCommit) {
        String workingDir = repository.getWorkingDir();
        String branchName = repository.getHeadRef();

        storage.saveCommitMetadata(workingDir, newCommit);
        repository.getCommitTree().insert(newCommit.getHash(), newCommit);

        BranchTree.BranchNode<Commit> branchNode = repository.getBranchTree().findBranch(branchName);
        if (branchNode != null) {
            branchNode.addCommit(newCommit);
        }

        repository.getRefTable().put(branchName, newCommit.getHash());
        Branch existingBranch = storage.loadBranch(workingDir, branchName);
        String parentBranch = existingBranch != null ? existingBranch.getParentBranchName() : "";
        String forkCommitId = existingBranch != null ? existingBranch.getForkCommitId() : "";
        storage.saveBranch(workingDir, new Branch(branchName, newCommit.getHash(), parentBranch, forkCommitId));
    }

    private String shortHash(String hash) {
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }
}