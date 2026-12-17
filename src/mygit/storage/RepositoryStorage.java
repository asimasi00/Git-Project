package mygit.storage;

import mygit.core.Branch;
import mygit.core.Commit;
import mygit.core.Config;
import mygit.core.MergeState;
import mygit.core.PullRequest;
import mygit.core.Repository;
import mygit.core.StagingArea;
import mygit.datastructures.MyArrayList;

public interface RepositoryStorage {

    // --- Repository Lifecycle ---
    boolean repositoryExists(String workingDir);

    void initRepository(String workingDir);

    void loadRepository(Repository repository);

    // --- Metadata (Config, HEAD, MergeState) ---
    void saveConfig(String workingDir, Config config);

    void saveHead(String workingDir, String headRef, boolean detached);

    void saveMergeState(String workingDir, MergeState mergeState);

    void deleteMergeState(String workingDir);

    // --- Branches ---
    void saveBranch(String workingDir, Branch branch);

    Branch loadBranch(String workingDir, String branchName);

    MyArrayList<Branch> loadAllBranches(String workingDir);

    // --- Commits ---
    void saveCommitMetadata(String workingDir, Commit commit);

    void writeCommitFile(String workingDir, String commitId, String relativePath, byte[] content);

    byte[] readCommitFileBytes(String workingDir, String sourceCommitId, String relativePath);

    String readCommitFileString(String workingDir, String sourceCommitId, String relativePath);

    // --- Staging Area ---
    void saveStagingIndex(String workingDir, StagingArea stagingArea);

    void saveStagedFile(String workingDir, String relativePath, byte[] content);

    void deleteStagedFile(String workingDir, String relativePath);

    byte[] readStagedFileBytes(String workingDir, String relativePath);

    String readStagedFileString(String workingDir, String relativePath);

    void clearStagingFiles(String workingDir);

    // --- Working Area ---
    String normalizeAndValidateRelativePath(String workingDir, String userPath);

    boolean workingPathExists(String workingDir, String relativePath);

    boolean isWorkingDirectory(String workingDir, String relativePath);

    MyArrayList<String> listAllWorkingFiles(String workingDir);

    MyArrayList<String> listWorkingFilesUnder(String workingDir, String relativePath);

    byte[] readWorkingFileBytes(String workingDir, String relativePath);

    String readWorkingFileString(String workingDir, String relativePath);

    void writeWorkingFile(String workingDir, String relativePath, byte[] content);

    void writeWorkingFileString(String workingDir, String relativePath, String content);

    void deleteWorkingFile(String workingDir, String relativePath);

    void cleanEmptyDirectories(String workingDir);

    String resolveExternalPath(String baseDir, String targetPath);

    // --- Remote & Pull Requests ---
    boolean isRemoteInitialized(String remotePath);

    void initRemoteRepository(String remotePath);

    Repository loadRemoteRepository(String remotePath);

    void copyCommitDirectory(String sourceRoot, String targetRoot, String commitId);

    void saveRemoteBranch(String remotePath, Branch branch);

    Branch loadRemoteBranch(String remotePath, String branchName);

    void cloneRepositoryFiles(String remotePath, String localTargetPath);

    MyArrayList<PullRequest> loadPullRequests(String remotePath);

    void savePullRequest(String remotePath, PullRequest pr);

    int getNextPullRequestId(String remotePath);
}