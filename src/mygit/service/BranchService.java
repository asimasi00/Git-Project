package mygit.service;

import mygit.core.Branch;
import mygit.core.Commit;
import mygit.core.Repository;
import mygit.datastructures.BranchTree;
import mygit.datastructures.MyArrayList;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

public class BranchService {
    private final Repository repository;
    private final RepositoryStorage storage;
    private final RepositoryService repositoryService;
    private final WorkspaceService workspaceService;

    public BranchService(Repository repository, RepositoryStorage storage,
                         RepositoryService repositoryService, WorkspaceService workspaceService) {
        this.repository = repository;
        this.storage = storage;
        this.repositoryService = repositoryService;
        this.workspaceService = workspaceService;
    }

    public String listBranches() {
        repositoryService.requireInitialized();
        MyArrayList<BranchTree.BranchNode<Commit>> all = repository.getBranchTree().getAllBranches();
        if (all.isEmpty()) {
            return "No branches found.";
        }

        StringBuilder sb = new StringBuilder();
        String activeBranch = repository.isDetachedHead() ? null : repository.getHeadRef();
        for (int i = 0; i < all.size(); i++) {
            String name = all.get(i).getBranchName();
            if (name.equals(activeBranch)) {
                sb.append("* ").append(name);
            } else {
                sb.append("  ").append(name);
            }
            if (i < all.size() - 1) {
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    public String createBranch(String branchName) {
        repositoryService.requireInitialized();
        repositoryService.requireNotDetached();
        repositoryService.requireNotMerging();
        repositoryService.requireHasCommits();

        if (!isValidBranchName(branchName)) {
            throw new RepositoryException("Invalid branch name '" + branchName + "'. Only letters, digits, '-' and '_' are allowed.");
        }
        if (repository.getRefTable().containsBranch(branchName)) {
            throw new RepositoryException("Branch already exists: " + branchName);
        }

        String parentBranch = repository.getHeadRef();
        String headCommitId = repository.getHeadCommitId();

        repository.getBranchTree().addBranch(parentBranch, branchName, headCommitId);
        repository.getRefTable().put(branchName, headCommitId);
        storage.saveBranch(repository.getWorkingDir(), new Branch(branchName, headCommitId, parentBranch, headCommitId));

        return "Created branch '" + branchName + "' at " + shortHash(headCommitId);
    }

    public String checkout(String target) {
        repositoryService.requireInitialized();
        repositoryService.requireNotMerging();
        repositoryService.requireHasCommits();

        if (!workspaceService.isWorkspaceClean()) {
            throw new RepositoryException("Working area and staging must be completely clean before checkout.");
        }

        Commit currentCommit = repository.getHeadCommit();

        // Check if target is a branch name
        if (repository.getRefTable().containsBranch(target)) {
            String targetCommitId = repository.getRefTable().get(target);
            Commit targetCommit = (targetCommitId == null || targetCommitId.isEmpty())
                    ? null
                    : repository.getCommitTree().get(targetCommitId);

            workspaceService.loadCommitToWorkingArea(currentCommit, targetCommit);
            repository.setDetachedHead(false);
            repository.setHeadRef(target);
            storage.saveHead(repository.getWorkingDir(), target, false);
            return "Switched to branch '" + target + "'";
        }

        // Check if target is a commit ID
        Commit targetCommit = repository.getCommitTree().get(target);
        if (targetCommit != null) {
            workspaceService.loadCommitToWorkingArea(currentCommit, targetCommit);
            repository.setDetachedHead(true);
            repository.setHeadRef(targetCommit.getHash());
            storage.saveHead(repository.getWorkingDir(), targetCommit.getHash(), true);
            return "Note: switching to '" + shortHash(targetCommit.getHash()) + "' (Detached HEAD state).";
        }

        throw new RepositoryException("Branch or commit not found: " + target);
    }

    private boolean isValidBranchName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean valid = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_';
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    private String shortHash(String hash) {
        if (hash == null) return "";
        return hash.length() > 7 ? hash.substring(0, 7) : hash;
    }
}