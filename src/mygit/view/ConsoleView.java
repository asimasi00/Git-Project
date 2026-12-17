package mygit.view;

import mygit.exception.InvalidCommandException;
import mygit.exception.VcsException;
import mygit.service.BranchService;
import mygit.service.CommitService;
import mygit.service.HistoryService;
import mygit.service.MergeService;
import mygit.service.RemoteService;
import mygit.service.RepositoryService;
import mygit.service.WorkspaceService;

import java.util.Scanner;

public class ConsoleView {
    private final RepositoryService repositoryService;
    private final WorkspaceService workspaceService;
    private final CommitService commitService;
    private final HistoryService historyService;
    private final BranchService branchService;
    private final MergeService mergeService;
    private final RemoteService remoteService;

    public ConsoleView(RepositoryService repositoryService,
                       WorkspaceService workspaceService,
                       CommitService commitService,
                       HistoryService historyService,
                       BranchService branchService,
                       MergeService mergeService,
                       RemoteService remoteService) {
        this.repositoryService = repositoryService;
        this.workspaceService = workspaceService;
        this.commitService = commitService;
        this.historyService = historyService;
        this.branchService = branchService;
        this.mergeService = mergeService;
        this.remoteService = remoteService;
    }

    public void start() {
        Scanner scanner = new Scanner(System.in);
        System.out.println("Welcome to mygit CLI. Type 'help' for commands or 'exit' to quit.");

        while (true) {
            System.out.print("> ");
            if (!scanner.hasNextLine()) {
                break;
            }
            String line = scanner.nextLine().trim();
            if (line.isEmpty()) {
                continue;
            }

            try {
                String[] tokens = tokenize(line);
                if (tokens.length == 0) {
                    continue;
                }

                String first = tokens[0];
                if ("exit".equals(first)) {
                    System.out.println("Goodbye!");
                    break;
                }
                if ("help".equals(first)) {
                    printHelp();
                    continue;
                }

                if (!"git".equals(first)) {
                    throw new InvalidCommandException("Unknown command '" + first + "'. Commands must start with 'git', or use 'help' / 'exit'.");
                }
                if (tokens.length < 2) {
                    throw new InvalidCommandException("Incomplete git command. Type 'help' to see usage.");
                }

                String output = dispatchGitCommand(tokens);
                if (output != null && !output.isEmpty()) {
                    System.out.println(output);
                }
            } catch (VcsException e) {
                System.out.println("Error: " + e.getMessage());
            } catch (Exception e) {
                System.out.println("Unexpected error: " + e.getMessage());
            }
        }
    }

    private String dispatchGitCommand(String[] tokens) {
        String sub = tokens[1];
        return switch (sub) {
            case "init" -> {
                requireExactArgs(tokens, 2, "git init");
                yield repositoryService.init();
            }
            case "register" -> {
                requireExactArgs(tokens, 4, "git register <name> <email>");
                yield repositoryService.register(tokens[2], tokens[3]);
            }
            case "add" -> {
                requireExactArgs(tokens, 3, "git add <path | .>");
                yield workspaceService.add(tokens[2]);
            }
            case "rm" -> {
                requireExactArgs(tokens, 3, "git rm <file_path>");
                yield workspaceService.rm(tokens[2]);
            }
            case "ls-files" -> {
                requireExactArgs(tokens, 2, "git ls-files");
                yield workspaceService.lsFiles();
            }
            case "status" -> {
                requireExactArgs(tokens, 2, "git status");
                yield workspaceService.status();
            }
            case "commit" -> {
                if (tokens.length == 4 && "-m".equals(tokens[2])) {
                    yield commitService.commit(tokens[3]);
                }
                throw new InvalidCommandException("Usage: git commit -m \"<message>\"");
            }
            case "restore" -> {
                if (tokens.length == 3) {
                    yield workspaceService.restore(tokens[2], false);
                }
                if (tokens.length == 4 && "--staged".equals(tokens[2])) {
                    yield workspaceService.restore(tokens[3], true);
                }
                throw new InvalidCommandException("Usage: git restore [--staged] <file_path>");
            }
            case "log" -> {
                requireExactArgs(tokens, 2, "git log");
                yield historyService.log();
            }
            case "show" -> {
                requireExactArgs(tokens, 3, "git show <commit_id>");
                yield historyService.show(tokens[2]);
            }
            case "search" -> {
                requireExactArgs(tokens, 3, "git search \"<keyword>\"");
                yield historyService.search(tokens[2]);
            }
            case "remote" -> {
                requireExactArgs(tokens, 3, "git remote <remote_path>");
                yield remoteService.setRemote(tokens[2]);
            }
            case "clone" -> {
                requireExactArgs(tokens, 4, "git clone <remote_path> <local_path>");
                yield remoteService.cloneRepo(tokens[2], tokens[3]);
            }
            case "push" -> {
                requireExactArgs(tokens, 3, "git push <branch_name>");
                yield remoteService.push(tokens[2]);
            }
            case "pull" -> {
                requireExactArgs(tokens, 3, "git pull <branch_name>");
                yield remoteService.pull(tokens[2]);
            }
            case "branch" -> {
                if (tokens.length == 2) {
                    yield branchService.listBranches();
                }
                if (tokens.length == 3) {
                    yield branchService.createBranch(tokens[2]);
                }
                throw new InvalidCommandException("Usage: git branch [<branch_name>]");
            }
            case "checkout" -> {
                requireExactArgs(tokens, 3, "git checkout <branch_name | commit_id>");
                yield branchService.checkout(tokens[2]);
            }
            case "merge" -> {
                requireExactArgs(tokens, 3, "git merge <source_branch | --abort>");
                if ("--abort".equals(tokens[2])) {
                    yield mergeService.abortMerge();
                }
                yield mergeService.merge(tokens[2]);
            }
            case "conflict" -> {
                if (tokens.length == 6 && "resolve".equals(tokens[2]) && "--use".equals(tokens[4])) {
                    yield mergeService.resolveConflict(tokens[3], tokens[5]);
                }
                throw new InvalidCommandException("Usage: git conflict resolve <file_path> --use <ours | theirs | manual>");
            }
            case "revert" -> {
                requireExactArgs(tokens, 3, "git revert <commit_id>");
                yield commitService.revert(tokens[2]);
            }
            case "pull-request" -> handlePullRequest(tokens);
            default -> throw new InvalidCommandException("Unknown git command: 'git " + sub + "'. Type 'help' for usage.");
        };
    }

    private String handlePullRequest(String[] tokens) {
        if (tokens.length == 3 && "list".equals(tokens[2])) {
            return remoteService.listPullRequests();
        }
        if (tokens.length == 4 && "--accept".equals(tokens[2])) {
            return remoteService.acceptPullRequest(parseIntArg(tokens[3], "pull-request id"));
        }
        if (tokens.length == 4 && "--reject".equals(tokens[2])) {
            return remoteService.rejectPullRequest(parseIntArg(tokens[3], "pull-request id"));
        }
        if (tokens.length == 6 && "-m".equals(tokens[4])) {
            return remoteService.createPullRequest(tokens[2], tokens[3], tokens[5]);
        }
        throw new InvalidCommandException(
                "Usage:\n"
                        + "  git pull-request <source_branch> <target_branch> -m \"<title>\"\n"
                        + "  git pull-request list\n"
                        + "  git pull-request --accept <id>\n"
                        + "  git pull-request --reject <id>");
    }

    private int parseIntArg(String value, String fieldName) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new InvalidCommandException("Invalid " + fieldName + ": " + value);
        }
    }

    private void requireExactArgs(String[] tokens, int expected, String usage) {
        if (tokens.length != expected) {
            throw new InvalidCommandException("Invalid arguments. Usage: " + usage);
        }
    }

    private String[] tokenize(String line) {
        String[] result = new String[8];
        int count = 0;
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (!current.isEmpty()) {
                    if (count == result.length) {
                        result = growArray(result);
                    }
                    result[count++] = current.toString();
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (inQuotes) {
            throw new InvalidCommandException("Unclosed quotation mark in command.");
        }
        if (!current.isEmpty()) {
            if (count == result.length) {
                result = growArray(result);
            }
            result[count++] = current.toString();
        }

        String[] trimmed = new String[count];
        System.arraycopy(result, 0, trimmed, 0, count);
        return trimmed;
    }

    private String[] growArray(String[] oldArr) {
        String[] newArr = new String[oldArr.length * 2];
        System.arraycopy(oldArr, 0, newArr, 0, oldArr.length);
        return newArr;
    }

    private void printHelp() {
        System.out.println("""
                Available commands:
                  git init
                  git register <name> <email>
                  git add <path | .>
                  git rm <file_path>
                  git ls-files
                  git status
                  git commit -m "<message>"
                  git restore [--staged] <file_path>
                  git log
                  git show <commit_id>
                  git search "<keyword>"
                  git branch [<branch_name>]
                  git checkout <branch_name | commit_id>
                  git merge <source_branch>
                  git merge --abort
                  git conflict resolve <file_path> --use <ours | theirs | manual>
                  git revert <commit_id>
                  git remote <remote_path>
                  git clone <remote_path> <local_path>
                  git push <branch_name>
                  git pull <branch_name>
                  git pull-request <source> <target> -m "<title>"
                  git pull-request list
                  git pull-request --accept <id>
                  git pull-request --reject <id>
                  help
                  exit""");
    }
}