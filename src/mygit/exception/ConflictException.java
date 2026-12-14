package mygit.exception;

public class ConflictException extends VcsException {
    public ConflictException(String message) {
        super(message);
    }
}