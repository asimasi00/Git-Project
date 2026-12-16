package mygit.core;

public class Config {
    private String userName;
    private String userEmail;
    private String remotePath;

    public Config() {
    }

    public Config(String userName, String userEmail, String remotePath) {
        this.userName = userName;
        this.userEmail = userEmail;
        this.remotePath = remotePath;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public String getRemotePath() {
        return remotePath;
    }

    public void setRemotePath(String remotePath) {
        this.remotePath = remotePath;
    }

    public boolean isAuthorConfigured() {
        return userName != null && !userName.isEmpty()
                && userEmail != null && !userEmail.isEmpty();
    }

    public String getFormattedAuthor() {
        return userName + " <" + userEmail + ">";
    }

    public boolean hasRemote() {
        return remotePath != null && !remotePath.isEmpty();
    }
}