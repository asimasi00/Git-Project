package mygit.service;

import mygit.algorithms.LcaFinder;
import mygit.core.Branch;
import mygit.core.Commit;
import mygit.core.Config;
import mygit.core.PullRequest;
import mygit.core.Repository;
import mygit.datastructures.MyArrayList;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

public class RemoteService {
    private final Repository repository;
    private final RepositoryStorage storage;
    private final LcaFinder lcaFinder;
    private final RepositoryService repositoryService;
    private final WorkspaceService workspaceService;

    public RemoteService(Repository repository, RepositoryStorage storage, LcaFinder lcaFinder,
                         RepositoryService repositoryService, WorkspaceService workspaceService) {
        this.repository = repository;
        this.storage = storage;
        this.lcaFinder = lcaFinder;
        this.repositoryService = repositoryService;
        this.workspaceService = workspaceService;
    }

    public String setRemote(String remotePathArg) {
        repositoryService.requireInitialized();
        if (remotePathArg == null || remotePathArg.trim().isEmpty()) {
            throw new RepositoryException("Remote path cannot be empty.");
        }
        String resolvedPath = storage.resolveExternalPath(repository.getWorkingDir(), remotePathArg.trim());
        Config config = repository.getConfig();
        config.setRemotePath(resolvedPath);
        storage.saveConfig(repository.getWorkingDir(), config);
        return "Remote set to " + resolvedPath;
    }

    public String cloneRepo(String remotePathArg, String localPathArg) {
        String resolvedRemote = storage.resolveExternalPath(repository.getWorkingDir(), remotePathArg.trim());
        String resolvedLocal = storage.resolveExternalPath(repository.getWorkingDir(), localPathArg.trim());

        storage.cloneRepositoryFiles(resolvedRemote, resolvedLocal);

        repository.setWorkingDir(resolvedLocal);
        storage.loadRepository(repository);

        Commit mainHead = repository.getHeadCommit();
        if (mainHead != null) {
            workspaceService.loadCommitToWorkingArea(null, mainHead);
        }

        return "Cloned repository into " + resolvedLocal;
    }

    public String push(String branchName) {
        repositoryService.requireInitialized();
        repositoryService.requireNotMerging();
        String remotePath = requireRemotePath();

        if (!repository.getRefTable().containsBranch(branchName)) {
            throw new RepositoryException("Local branch not found: " + branchName);
        }
        String localHeadId = repository.getRefTable().get(branchName);
        if (localHeadId == null || localHeadId.isEmpty()) {
            throw new RepositoryException("Branch '" + branchName + "' has no commits to push.");
        }

        if (!storage.isRemoteInitialized(remotePath)) {
            storage.initRemoteRepository(remotePath);
        }

        Repository remoteRepo = storage.loadRemoteRepository(remotePath);
        String remoteHeadId = remoteRepo.getRefTable().get(branchName);

        if (remoteHeadId != null && !remoteHeadId.isEmpty()) {
            if (remoteHeadId.equals(localHeadId)) {
                return "Everything up-to-date.";
            }
            if (!lcaFinder.isAncestor(repository.getCommitTree(), remoteHeadId, localHeadId)) {
                throw new RepositoryException("Push rejected: remote branch '" + branchName + "' has new commits not present locally.");
            }
        }

        // Collect all commits missing in remote
        MyArrayList<String> commitsToCopy = new MyArrayList<>();
        String currentId = localHeadId;
        while (currentId != null && !currentId.isEmpty()) {
            if (remoteRepo.getCommitTree().contains(currentId)) {
                break;
            }
            commitsToCopy.add(currentId);
            Commit c = repository.getCommitTree().get(currentId);
            if (c == null) break;
            currentId = c.getParentHash();
        }

        for (int i = commitsToCopy.size() - 1; i >= 0; i--) {
            storage.copyCommitDirectory(repository.getWorkingDir(), remotePath, commitsToCopy.get(i));
        }

        Branch localBranch = storage.loadBranch(repository.getWorkingDir(), branchName);
        if (localBranch == null) {
            localBranch = new Branch(branchName, localHeadId, "", "");
        }
        storage.saveRemoteBranch(remotePath, localBranch);

        return "Pushed branch '" + branchName + "' (" + commitsToCopy.size() + " commit(s)) to remote.";
    }

    public String pull(String branchName) {
        repositoryService.requireInitialized();
        repositoryService.requireNotMerging();
        String remotePath = requireRemotePath();

        if (!workspaceService.isWorkspaceClean()) {
            throw new RepositoryException("Working area and staging must be completely clean before pull.");
        }
        if (!storage.isRemoteInitialized(remotePath)) {
            throw new RepositoryException("Remote repository is not initialized at: " + remotePath);
        }

        Repository remoteRepo = storage.loadRemoteRepository(remotePath);
        String remoteHeadId = remoteRepo.getRefTable().get(branchName);
        if (remoteHeadId == null || remoteHeadId.isEmpty()) {
            throw new RepositoryException("Remote branch '" + branchName + "' not found or has no commits.");
        }

        String localHeadId = repository.getRefTable().get(branchName);
        if (localHeadId != null && !localHeadId.isEmpty()) {
            if (localHeadId.equals(remoteHeadId)) {
                return "Already up to date.";
            }
            if (!lcaFinder.isAncestor(remoteRepo.getCommitTree(), localHeadId, remoteHeadId)) {
                throw new RepositoryException("Pull rejected: local branch '" + branchName + "' has unpushed commits.");
            }
        }

        MyArrayList<String> commitsToCopy = new MyArrayList<>();
        String currentId = remoteHeadId;
        while (currentId != null && !currentId.isEmpty()) {
            if (repository.getCommitTree().contains(currentId)) {
                break;
            }
            commitsToCopy.add(currentId);
            Commit c = remoteRepo.getCommitTree().get(currentId);
            if (c == null) break;
            currentId = c.getParentHash();
        }

        for (int i = commitsToCopy.size() - 1; i >= 0; i--) {
            storage.copyCommitDirectory(remotePath, repository.getWorkingDir(), commitsToCopy.get(i));
        }

        Branch remoteBranch = storage.loadRemoteBranch(remotePath, branchName);
        Branch localBranch = storage.loadBranch(repository.getWorkingDir(), branchName);
        String parentBranch = localBranch != null ? localBranch.getParentBranchName()
                : (remoteBranch != null ? remoteBranch.getParentBranchName() : "");
        String forkCommit = localBranch != null ? localBranch.getForkCommitId()
                : (remoteBranch != null ? remoteBranch.getForkCommitId() : "");

        Commit oldActiveHead = (!repository.isDetachedHead() && branchName.equals(repository.getHeadRef()))
                ? repository.getHeadCommit()
                : null;

        storage.saveBranch(repository.getWorkingDir(), new Branch(branchName, remoteHeadId, parentBranch, forkCommit));
        storage.loadRepository(repository);

        if (!repository.isDetachedHead() && branchName.equals(repository.getHeadRef())) {
            Commit newActiveHead = repository.getHeadCommit();
            workspaceService.loadCommitToWorkingArea(oldActiveHead, newActiveHead);
        }

        return "Pulled branch '" + branchName + "' (" + commitsToCopy.size() + " new commit(s)).";
    }

    public String createPullRequest(String sourceBranch, String targetBranch, String title) {
        repositoryService.requireInitialized();
        String remotePath = requireRemotePath();
        if (!storage.isRemoteInitialized(remotePath)) {
            throw new RepositoryException("Remote repository is not initialized.");
        }
        if (sourceBranch.equals(targetBranch)) {
            throw new RepositoryException("Source and target branches must be different.");
        }
        if (title == null || title.trim().isEmpty()) {
            throw new RepositoryException("Pull request title cannot be empty.");
        }

        MyArrayList<PullRequest> existing = storage.loadPullRequests(remotePath);
        for (int i = 0; i < existing.size(); i++) {
            if (existing.get(i).getStatus() == PullRequest.Status.OPEN) {
                throw new RepositoryException("An OPEN pull request already exists (#" + existing.get(i).getId() + ").");
            }
        }

        Repository remoteRepo = storage.loadRemoteRepository(remotePath);
        String sourceHeadId = remoteRepo.getRefTable().get(sourceBranch);
        String targetHeadId = remoteRepo.getRefTable().get(targetBranch);

        if (sourceHeadId == null || sourceHeadId.isEmpty()) {
            throw new RepositoryException("Source branch '" + sourceBranch + "' is not pushed to remote.");
        }
        if (targetHeadId == null || targetHeadId.isEmpty()) {
            throw new RepositoryException("Target branch '" + targetBranch + "' is not pushed to remote.");
        }
        if (!lcaFinder.isAncestor(remoteRepo.getCommitTree(), targetHeadId, sourceHeadId)) {
            throw new RepositoryException("Pull request rejected: Fast-Forward condition is not met.");
        }

        int nextId = storage.getNextPullRequestId(remotePath);
        PullRequest pr = new PullRequest(nextId, sourceBranch, targetBranch, title.trim(),
                PullRequest.Status.OPEN, System.currentTimeMillis());
        storage.savePullRequest(remotePath, pr);

        return "Created Pull Request #" + nextId + ": " + pr.getTitle()
                + " (" + sourceBranch + " -> " + targetBranch + ")";
    }

    public String listPullRequests() {
        repositoryService.requireInitialized();
        String remotePath = requireRemotePath();
        if (!storage.isRemoteInitialized(remotePath)) {
            return "No pull requests found.";
        }

        MyArrayList<PullRequest> list = storage.loadPullRequests(remotePath);
        if (list.isEmpty()) {
            return "No pull requests found.";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            PullRequest pr = list.get(i);
            sb.append("#").append(pr.getId())
                    .append(" [").append(pr.getStatus()).append("] ")
                    .append(pr.getTitle())
                    .append(" (").append(pr.getSourceBranch())
                    .append(" -> ").append(pr.getTargetBranch()).append(")");
            if (i < list.size() - 1) sb.append("\n");
        }
        return sb.toString();
    }

    public String rejectPullRequest(int id) {
        repositoryService.requireInitialized();
        String remotePath = requireRemotePath();
        PullRequest pr = findPullRequestById(remotePath, id);
        if (pr.getStatus() != PullRequest.Status.OPEN) {
            throw new RepositoryException("Pull request #" + id + " is not OPEN.");
        }
        pr.setStatus(PullRequest.Status.REJECTED);
        storage.savePullRequest(remotePath, pr);
        return "Rejected Pull Request #" + id;
    }

    public String acceptPullRequest(int id) {
        repositoryService.requireInitialized();
        String remotePath = requireRemotePath();
        PullRequest pr = findPullRequestById(remotePath, id);
        if (pr.getStatus() != PullRequest.Status.OPEN) {
            throw new RepositoryException("Pull request #" + id + " is not OPEN.");
        }

        Repository remoteRepo = storage.loadRemoteRepository(remotePath);
        String sourceHeadId = remoteRepo.getRefTable().get(pr.getSourceBranch());
        String targetHeadId = remoteRepo.getRefTable().get(pr.getTargetBranch());

        if (sourceHeadId == null || targetHeadId == null
                || !lcaFinder.isAncestor(remoteRepo.getCommitTree(), targetHeadId, sourceHeadId)) {
            throw new RepositoryException("Cannot accept Pull Request #" + id + ": Fast-Forward condition is no longer met.");
        }

        Branch targetBranchObj = storage.loadRemoteBranch(remotePath, pr.getTargetBranch());
        String parentBranch = targetBranchObj != null ? targetBranchObj.getParentBranchName() : "";
        String forkCommit = targetBranchObj != null ? targetBranchObj.getForkCommitId() : "";

        storage.saveRemoteBranch(remotePath, new Branch(pr.getTargetBranch(), sourceHeadId, parentBranch, forkCommit));
        pr.setStatus(PullRequest.Status.MERGED);
        storage.savePullRequest(remotePath, pr);

        return "Accepted and merged Pull Request #" + id + " (Fast-Forward).";
    }

    private PullRequest findPullRequestById(String remotePath, int id) {
        MyArrayList<PullRequest> list = storage.loadPullRequests(remotePath);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId() == id) {
                return list.get(i);
            }
        }
        throw new RepositoryException("Pull request not found: #" + id);
    }

    private String requireRemotePath() {
        if (!repository.getConfig().hasRemote()) {
            throw new RepositoryException("No remote configured. Run 'git remote <remote_path>' first.");
        }
        return repository.getConfig().getRemotePath();
    }
}