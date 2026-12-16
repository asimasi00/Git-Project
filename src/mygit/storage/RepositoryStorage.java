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

    boolean isRepositoryInitialized(String workingDir);

    void initRepository(String workingDir);

    void loadRepository(Repository repo);

    void saveConfig(String workingDir, Config config);

    void saveHead(String workingDir, String headRef, boolean detached);

    void saveBranch(String workingDir, Branch branch);

    Branch loadBranch(String workingDir, String branchName);

    MyArrayList<Branch> loadAllBranches(String workingDir);

    void saveMergeState(String workingDir, MergeState state);

    void deleteMergeState(String workingDir);

    void saveStagingArea(String workingDir, StagingArea stagingArea);

    void copyToStaging(String workingDir, String relativePath);

    void writeContentToStaging(String workingDir, String relativePath, byte[] content);

    void removeStagedFile(String workingDir, String relativePath);

    void clearStagingFiles(String workingDir);

    byte[] readStagedFileBytes(String workingDir, String relativePath);

    String readStagedFileString(String workingDir, String relativePath);

    boolean stagedFileExists(String workingDir, String relativePath);

    void saveCommitMetadata(String workingDir, Commit commit);

    void writeCommitFile(String workingDir, String commitId, String relativePath, byte[] content);

    byte[] readCommitFileBytes(String workingDir, String sourceCommitId, String relativePath);

    String readCommitFileString(String workingDir, String sourceCommitId, String relativePath);

    String normalizeAndValidatePath(String workingDir, String inputPath);

    boolean workingFileExists(String workingDir, String relativePath);

    boolean isWorkingDirectory(String workingDir, String relativePath);

    byte[] readWorkingFileBytes(String workingDir, String relativePath);

    String readWorkingFileString(String workingDir, String relativePath);

    void writeWorkingFile(String workingDir, String relativePath, byte[] content);

    void writeWorkingFileString(String workingDir, String relativePath, String content);

    void deleteWorkingFile(String workingDir, String relativePath);

    MyArrayList<String> listAllWorkingFiles(String workingDir);

    MyArrayList<String> listWorkingFilesUnder(String workingDir, String relativeDir);

    void cleanEmptyDirectories(String workingDir);

    boolean isDirectoryMissingOrEmpty(String dirPath);

    boolean isRemoteInitialized(String remotePath);

    void initRemoteRepository(String remotePath);

    Repository loadRemoteRepository(String remotePath);

    void copyCommitToRepo(String srcWorkingDir, String dstWorkingDir, String commitId);

    void cloneRepositoryData(String remotePath, String localPath);

    MyArrayList<PullRequest> loadPullRequests(String remotePath);

    void savePullRequest(String remotePath, PullRequest pr);
}