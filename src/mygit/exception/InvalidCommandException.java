package mygit.exception;

public class InvalidCommandException extends VcsException {
    public InvalidCommandException(String message) {
        super(message);
    }
}