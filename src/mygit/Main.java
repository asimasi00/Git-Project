package mygit;

import mygit.algorithms.DiffEngine;
import mygit.algorithms.Hasher;
import mygit.algorithms.LcaFinder;
import mygit.core.Repository;
import mygit.service.BranchService;
import mygit.service.CommitService;
import mygit.service.HistoryService;
import mygit.service.MergeService;
import mygit.service.RemoteService;
import mygit.service.RepositoryService;
import mygit.service.WorkspaceService;
import mygit.storage.FileManager;
import mygit.storage.RepositoryStorage;
import mygit.view.ConsoleView;

import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        String workingDir = (args.length > 0 && args[0] != null && !args[0].trim().isEmpty())
                ? Paths.get(args[0].trim()).toAbsolutePath().normalize().toString()
                : Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize().toString();

        Repository repository = new Repository(workingDir);
        RepositoryStorage storage = new FileManager();
        storage.loadRepository(repository);

        Hasher hasher = new Hasher();
        DiffEngine diffEngine = new DiffEngine();
        LcaFinder lcaFinder = new LcaFinder();

        RepositoryService repositoryService = new RepositoryService(repository, storage);
        WorkspaceService workspaceService = new WorkspaceService(repository, storage, hasher, repositoryService);
        CommitService commitService = new CommitService(repository, storage, hasher, lcaFinder, repositoryService, workspaceService);
        HistoryService historyService = new HistoryService(repository, repositoryService);
        BranchService branchService = new BranchService(repository, storage, repositoryService, workspaceService);
        MergeService mergeService = new MergeService(repository, storage, hasher, diffEngine, lcaFinder,
                repositoryService, workspaceService, commitService);
        RemoteService remoteService = new RemoteService(repository, storage, lcaFinder, repositoryService, workspaceService);

        ConsoleView view = new ConsoleView(
                repositoryService,
                workspaceService,
                commitService,
                historyService,
                branchService,
                mergeService,
                remoteService
        );
        view.start();
    }
}