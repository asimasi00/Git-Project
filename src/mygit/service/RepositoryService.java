package mygit.service;

import mygit.core.Config;
import mygit.core.Repository;
import mygit.exception.RepositoryException;
import mygit.storage.RepositoryStorage;

import java.nio.file.Paths;

public class RepositoryService {
    private final Repository repository;
    private final RepositoryStorage storage;

    public RepositoryService(Repository repository, RepositoryStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public String init() {
        if (repository.isInitialized() || storage.repositoryExists(repository.getWorkingDir())) {
            throw new RepositoryException("Repository already initialized in " + repository.getWorkingDir());
        }
        storage.initRepository(repository.getWorkingDir());
        storage.loadRepository(repository);
        String mygitPath = Paths.get(repository.getWorkingDir()).toAbsolutePath().normalize().resolve(".mygit").toString();
        return "Initialized empty repository in " + mygitPath;
    }

    public String register(String name, String email) {
        requireInitialized();
        if (name == null || name.trim().isEmpty()) {
            throw new RepositoryException("Author name cannot be empty.");
        }
        if (email == null || !email.contains("@") || email.trim().length() < 3) {
            throw new RepositoryException("Invalid email address. Email must contain '@'.");
        }
        Config config = repository.getConfig();
        config.setUserName(name.trim());
        config.setUserEmail(email.trim());
        storage.saveConfig(repository.getWorkingDir(), config);
        return "Author set to " + config.getFormattedAuthor();
    }

    public void requireInitialized() {
        if (!repository.isInitialized()) {
            throw new RepositoryException("Not a mygit repository. Run 'git init' first.");
        }
    }

    public void requireNotDetached() {
        if (repository.isDetachedHead()) {
            throw new RepositoryException("Operation not allowed in Detached HEAD state.");
        }
    }

    public void requireNotMerging() {
        if (repository.isMerging()) {
            throw new RepositoryException("Merge in progress. Resolve conflicts or run 'git merge --abort' first.");
        }
    }

    public void requireAuthorConfigured() {
        if (!repository.getConfig().isAuthorConfigured()) {
            throw new RepositoryException("Author not configured. Run 'git register <name> <email>' first.");
        }
    }

    public void requireHasCommits() {
        if (repository.getHeadCommit() == null) {
            throw new RepositoryException("No commits yet in this repository.");
        }
    }
}
